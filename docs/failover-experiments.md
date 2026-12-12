# Failover Experiments

These notes record what actually happened during the manual failover lab, not an
idealized version of it. The incident is useful because it produced the two
failure modes that a manager must detect: a replica following the wrong source
and a split-brain write period.

## Objective

Promote a replica manually, keep serving writes, then bring the original primary
back without losing the transactions written during the failover window.

## What Happened

1. The original primary was stopped and its replicas began reporting connection
   failures.
2. A replica was promoted by disabling `read_only`/`super_read_only` and was
   verified writable.
3. Test rows `3 ishi` and `4 Rishi` were written on the promoted node.
4. The original primary was restarted and promoted back, and the promoted
   replica was made read-only again.
5. Replication did not recover cleanly.

The observed state was:

| Node | Role | Data | GTID | Problem |
| ---- | ---- | ---- | ---- | ------- |
| `mysql-primary` | writable | rows 1, 2, 5 | `...:1-17` | missing rows 3, 4 |
| `mysql-replica1` | supposedly replica | rows 1-4 | own UUID `:1-11` | source was **itself** |
| `mysql-replica2` | replica | rows 1-4 | own UUID `:1-2` | chained behind the broken replica1 |

Two distinct faults:

### Fault 1: replica pointed at itself

`mysql-replica1` had `Source_Host: mysql-replica1` and `Source_Server_Id: 2`,
which is its own `server_id`. The IO thread stopped immediately:

```
Last_IO_Errno: 13117
Last_IO_Error: Fatal error: The replica I/O thread stops because source and
replica have equal MySQL server ids; these ids must be different for replication
to work.
```

With the IO thread dead, `mysql-replica2` (which followed `mysql-replica1`) was
also frozen even though its own threads reported `Yes` and lag `0`.

### Fault 2: split-brain writes

Rows 3 and 4 existed only on the replicas; row 5 existed only on the original
primary. Both sides had unique GTIDs. Simply repointing the replicas at the
primary would have kept the divergence, and inserting rows 3/4 on the primary
would have produced `1062` duplicate-key errors on the replicas because they
already held those rows.

## Resolution

1. Merged the missing rows into the primary (rows 3 and 4).
2. Took a fresh primary snapshot with `mysqldump --set-gtid-purged=ON`.
3. On each replica: `STOP REPLICA`, `RESET REPLICA ALL`,
   `RESET BINARY LOGS AND GTIDS`, imported the snapshot.
4. Repointed both replicas **directly** at `mysql-primary` with
   `SOURCE_AUTO_POSITION=1`.
5. Restored `read_only=ON` and `super_read_only=ON` on both replicas.
6. Verified propagated writes and, after a container restart, that the roles
   survived.

## Manual Failover Runbook

Order matters: demote first, promote second, repoint third.

### Promote a replica

```sql
-- 1. On the current primary: stop accepting writes
SET GLOBAL super_read_only = ON;
SELECT @@gtid_executed;   -- record the final set

-- 2. On the target replica: confirm it has caught up, then promote
SHOW REPLICA STATUS\G     -- lag 0, no errors
STOP REPLICA;
SET GLOBAL super_read_only = OFF;
SET GLOBAL read_only = OFF;

-- 3. On every other replica: follow the new primary
STOP REPLICA;
CHANGE REPLICATION SOURCE TO
  SOURCE_HOST='<new-primary>', SOURCE_PORT=3306,
  SOURCE_USER='replicator', SOURCE_PASSWORD='<password>',
  SOURCE_AUTO_POSITION=1, GET_SOURCE_PUBLIC_KEY=1;
START REPLICA;
```

### Fail back

```sql
-- 1. Make the old primary a replica of the promoted node, so it receives
--    the failover writes. It must be read-only while it catches up.
SET GLOBAL super_read_only = ON;
CHANGE REPLICATION SOURCE TO
  SOURCE_HOST='<promoted-node>', SOURCE_PORT=3306,
  SOURCE_USER='replicator', SOURCE_PASSWORD='<password>',
  SOURCE_AUTO_POSITION=1, GET_SOURCE_PUBLIC_KEY=1;
START REPLICA;

-- 2. Wait for convergence
SHOW REPLICA STATUS\G                                  -- lag 0
SELECT WAIT_FOR_EXECUTED_GTID_SET('<promoted gtid set>', 60);

-- 3. Demote the promoted node
SET GLOBAL super_read_only = ON;

-- 4. Promote the old primary
STOP REPLICA;
SET GLOBAL super_read_only = OFF;
SET GLOBAL read_only = OFF;

-- 5. Repoint the remaining nodes at the old primary
```

## Lessons

- A replica's source must never be itself; `server-id` must be unique.
- `Replica_IO_Running: Yes` on a downstream replica does not mean the upstream
  node is healthy.
- `read_only=ON` does not stop `SUPER` users; use `super_read_only=ON`.
- After any failover with writes on the promoted node, the old primary must
  replicate from it (or be reseeded) before failback.
- Compare `gtid_executed` on every node before treating a topology as healthy.
