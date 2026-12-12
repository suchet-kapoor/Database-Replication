# Recovery Experiments

This document covers bringing a divergent or broken node back into the cluster:
reseding, verifying GTID convergence, and the rules that prevent a second
split-brain.

## When a Reseed Is Required

Reseed a replica when any of these is true:

- `Last_SQL_Error` reports a duplicate key or a missing row (`1062`, `1032`).
- The replica has GTIDs that the primary does not have (replica-local writes).
- The primary has purged transactions the replica still needs (`1236`).
- The replica's source points at the wrong host or a node with the same
  `server-id` (`13117`).

Repointing without reseeding is only safe when the replica's `gtid_executed` is
a subset of the primary's and the data has not diverged.

## Checking for Divergence

```sql
-- on every node
SELECT @@server_id, @@read_only, @@super_read_only, @@gtid_executed;
SHOW REPLICA STATUS\G
```

Healthy means: one writable node, every replica's `gtid_executed` equals the
primary's, IO and SQL threads are `Yes`, and lag is `0`.

A GTID set comparison is the authoritative check. If a node has a transaction
UUID that the primary does not have, that node accepted writes while it should
not have, and the data must be reconciled.

## Reseed Procedure

The repository automates this in `scripts/init-replication.sh`. The manual form
is:

```bash
# 1. Snapshot the primary
docker exec mysql-primary mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" \
  --single-transaction --set-gtid-purged=ON \
  --databases replication_test --routines --triggers --events > /tmp/seed.sql

# 2. Reset the replica
docker exec -it mysql-replica1 mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -e "
  STOP REPLICA;
  SET GLOBAL super_read_only=OFF;
  SET GLOBAL read_only=OFF;
  RESET REPLICA ALL;
  RESET BINARY LOGS AND GTIDS;"

# 3. Import the snapshot (the dump sets gtid_purged for us)
docker exec -i mysql-replica1 mysql -uroot -p"$MYSQL_ROOT_PASSWORD" < /tmp/seed.sql

# 4. Point it at the primary and fence it again
docker exec -it mysql-replica1 mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -e "
  CHANGE REPLICATION SOURCE TO
    SOURCE_HOST='mysql-primary', SOURCE_PORT=3306,
    SOURCE_USER='replicator', SOURCE_PASSWORD='$REPLICATOR_PASSWORD',
    SOURCE_AUTO_POSITION=1, GET_SOURCE_PUBLIC_KEY=1;
  SET GLOBAL read_only=ON;
  SET GLOBAL super_read_only=ON;
  START REPLICA;"
```

`RESET BINARY LOGS AND GTIDS` is the MySQL 8.4 replacement for `RESET MASTER`.
It requires the replica to be stopped and it erases the replica's local binary
logs and GTID history, so the snapshot's `gtid_purged` can be applied cleanly.

## Failback Without Data Loss

The order is the important part:

1. Demote the old primary (`super_read_only=ON`) so it stops taking writes.
2. Make the old primary replicate from the promoted node.
3. Wait until `WAIT_FOR_EXECUTED_GTID_SET` returns `0` and the lag is zero.
4. Demote the promoted node.
5. Promote the old primary (`super_read_only=OFF`, `read_only=OFF`).
6. Repoint the remaining replicas at the old primary.

Never promote the old primary before it has applied the failover writes. Doing
so produces two writable nodes with different transaction histories.

## Split-Brain Prevention Checklist

- Exactly one node has `read_only=0`.
- Every replica's `Source_Host` resolves to the current primary, not to itself
  or another replica.
- `server-id` values are unique across all nodes.
- `gtid_executed` matches on every node before promotion.
- A demoted node is fenced with `super_read_only=ON`, not only `read_only=ON`.
- Application write endpoints are moved as part of the promotion, not left
  pointing at the old primary.

## Restart Behaviour

The Compose file starts both replicas with `--read-only=ON`. `super_read_only`
cannot be a startup flag on a fresh volume because the MySQL entrypoint must be
able to set the root password; the bootstrap script applies it after
replication is configured.

Consequences:

- A runtime promotion (`SET GLOBAL read_only=OFF`) is not persistent. If a
  promoted replica restarts, it comes back read-only and must be promoted
  again, or the compose command for that service must be changed while it holds
  the primary role.
- After a restart, a replica comes back with `read_only=ON` but without
  `super_read_only`. Re-apply the fence:

  ```sql
  SET GLOBAL super_read_only = ON;
  ```

Replication source configuration is stored in `mysql.slave_master_info` and does
survive a container restart.
