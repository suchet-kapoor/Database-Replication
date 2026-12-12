# Replication Setup

## Prerequisites

- Docker with Compose v2 (`docker compose version`)
- Git Bash or another POSIX shell for `scripts/*.sh`
- `MYSQL_ROOT_PASSWORD` and `REPLICATOR_PASSWORD` in `.env`

```bash
cp .env.example .env
# edit .env
```

## Start the Stack

```bash
docker compose up -d --wait
```

`--wait` blocks until every container healthcheck passes. First boot initializes
the data directories, so this can take a minute.

## Bootstrap Replication

```bash
bash scripts/init-replication.sh
bash scripts/smoke-test.sh
```

What the script does:

1. Waits for all three nodes to accept SQL.
2. On the primary: creates or updates `replicator@%`, grants
   `REPLICATION SLAVE`, creates `replication_test.test_table`, and seeds two rows.
3. Takes a `mysqldump --set-gtid-purged=ON` snapshot of `replication_test`.
4. On each replica: stops replication, clears replication metadata with
   `RESET REPLICA ALL`, clears local GTIDs with `RESET BINARY LOGS AND GTIDS`,
   and imports the snapshot.
5. On each replica: configures `CHANGE REPLICATION SOURCE ... SOURCE_AUTO_POSITION=1`,
   restores `read_only`/`super_read_only`, and starts replication.

The script is destructive for replicas. Do not run it on a live cluster that
already has replica-local transactions you need to keep.

## Manual Equivalent

For a single replica, after importing a primary snapshot:

```sql
STOP REPLICA;
SET GLOBAL super_read_only=OFF;
SET GLOBAL read_only=OFF;
RESET REPLICA ALL;
RESET BINARY LOGS AND GTIDS;
-- import snapshot here
CHANGE REPLICATION SOURCE TO
  SOURCE_HOST='mysql-primary', SOURCE_PORT=3306,
  SOURCE_USER='replicator', SOURCE_PASSWORD='<password>',
  SOURCE_AUTO_POSITION=1, GET_SOURCE_PUBLIC_KEY=1;
SET GLOBAL read_only=ON;
SET GLOBAL super_read_only=ON;
START REPLICA;
```

## Verify

```sql
SHOW REPLICA STATUS\G
SELECT @@server_id, @@read_only, @@super_read_only, @@gtid_executed;
SELECT * FROM replication_test.test_table;
```

Expected: IO and SQL threads `Yes`, lag `0`, replicas `read_only=1` and
`super_read_only=1`, and identical `gtid_executed` sets.

End-to-end check:

```sql
-- on primary
INSERT INTO replication_test.test_table VALUES (100, 'probe');
-- on each replica
SELECT * FROM replication_test.test_table WHERE id = 100;
```

Add `GET_SOURCE_PUBLIC_KEY=1` when using `caching_sha2_password` without TLS;
otherwise the replica cannot authenticate to the primary.

## Troubleshooting

| Error | Cause | Fix |
| ----- | ----- | --- |
| `13117` "source and replica have equal MySQL server ids" | A replica's source points at itself (or another node with the same `server-id`) | Repoint the source to the real primary; ensure every node has a unique `server-id` |
| `1236` "source has purged binary logs" | Replica's GTID set is missing transactions the primary no longer has | Reseed the replica from a fresh snapshot |
| `1062` duplicate key during replication | Replica already has rows that the primary is now sending (divergent writes) | Reseed; do not skip blindly |
| `1045` access denied for `replicator` | Password mismatch between primary user and `CHANGE REPLICATION SOURCE` | `ALTER USER 'replicator'@'%'` on the primary and update the source config |
| IO thread `No`, SQL thread `Yes` | Network, DNS, auth, or server-id problem | Check `Last_IO_Error`, container DNS names, and `server-id` |
| SQL thread `No`, IO thread `Yes` | Apply error, malformed event, or duplicate data | Check `Last_SQL_Error`; usually reseed |

## Resetting the Whole Lab

```bash
docker compose down -v
docker compose up -d --wait
bash scripts/init-replication.sh
```

`-v` deletes the named volumes and therefore all lab data.
