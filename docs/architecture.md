# Architecture

## Components

```
                       writes
                         |
                         v
              +---------------------+
              |   mysql-primary     |
              |   server-id=1       |
              |   host port 3307    |
              |   read_only=OFF     |
              +----------+----------+
                         |
              GTID binlog replication
                 /               \
                v                 v
   +---------------------+  +---------------------+
   |  mysql-replica1     |  |  mysql-replica2     |
   |  server-id=2        |  |  server-id=3        |
   |  host port 3308     |  |  host port 3309     |
   |  read_only=ON       |  |  read_only=ON       |
   +---------------------+  +---------------------+
        volume: replica1-data   volume: replica2-data
```

Volumes: `primary-data`, `replica1-data`, `replica2-data`. The Compose project
is pinned with `name: dbpilot`, so volume names are stable regardless of the
checkout directory.

## MySQL Server Configuration

Every node:

- `gtid-mode=ON`
- `enforce-gtid-consistency=ON`
- `binlog-format=ROW`
- `log-bin=mysql-bin`
- unique `server-id`

Replicas additionally:

- `relay-log=relay-bin`
- `log-replica-updates=ON`
- `read-only=ON` as a startup flag

`read-only` still lets users with `SUPER` write, so `super_read_only` is the
real write fence. The startup flag is only `read_only` because the MySQL
entrypoint must be able to set the root password on a fresh volume; the
bootstrap script applies `super_read_only=ON` once replication is configured.
A demotion that only sets `read_only=ON` is not a fence.

## Replication Flow

1. A client writes to the primary.
2. The primary commits the transaction and records it in its binary log with a
   GTID.
3. Each replica's IO thread pulls the binary log events.
4. Each replica's SQL thread applies them to its relay log and data files.
5. `gtid_executed` grows identically on every node while replication is healthy.

There are no replication filters: all databases replicate.

## Connectivity

Replication uses the Compose network and container DNS names
(`mysql-primary:3306`). The `replicator` user is created by
`scripts/init-replication.sh` with `REPLICATION SLAVE` on `*.*`.

Host ports (`3307`-`3309`) are for operators and clients, not for replication.

## Health Signals

| Signal | Healthy value |
| ------ | ------------- |
| `SHOW REPLICA STATUS` -> `Replica_IO_Running` | `Yes` |
| `SHOW REPLICA STATUS` -> `Replica_SQL_Running` | `Yes` |
| `Seconds_Behind_Source` | `0` |
| `Last_IO_Errno` / `Last_SQL_Errno` | `0` |
| `gtid_executed` on replica | equal to primary |
| `@@read_only`, `@@super_read_only` on replica | `1`, `1` |

`performance_schema.replication_connection_status` and
`replication_applier_status` expose the same state as `SERVICE_STATE`, which is
what the smoke test uses.

## Design Boundaries

This repository currently implements the infrastructure and manual procedures.
Automated detection, fencing, promotion, and recovery are planned for the Java
manager. Until then, an operator is responsible for making sure exactly one node
is writable.
