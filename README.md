# DBPilot: Database Replication and High Availability

DBPilot is a MySQL high-availability project focused on GTID replication,
failure detection, manual failover, replica promotion, and database recovery.
The infrastructure is built with Docker Compose and MySQL 8.4. A Java / Spring
Boot management layer is the next development phase.

## Current Topology

The baseline in this repository is a single-writer topology: one primary and
two independent replicas.

| Instance         | Server ID | Host Port | Role     | Read-only |
| ---------------- | --------- | --------- | -------- | --------- |
| `mysql-primary`  | 1         | 3307      | Primary  | No        |
| `mysql-replica1` | 2         | 3308      | Replica  | Yes       |
| `mysql-replica2` | 3         | 3309      | Replica  | Yes       |

All nodes use GTID auto-positioning. The replicas are `read_only` and
`super_read_only`, and each has its own named volume.

The GTID UUID shown in examples (`3c6fdf6c-...`) is specific to one local
environment; a fresh stack gets different UUIDs.

## Repository Layout

```
.
├── docker-compose.yml          # primary + two replicas, healthchecks, env-based secrets
├── .env.example                # copy to .env; never commit .env
├── docs/
│   ├── architecture.md
│   ├── replication-setup.md
│   ├── failover-experiments.md
│   └── recovery-experiments.md
├── scripts/
│   ├── init-replication.sh     # bootstrap user, demo schema, snapshot, replicas
│   └── smoke-test.sh           # assert threads running and rows replicate
└── .github/workflows/ci.yml
```

## Quickstart

Prerequisites: Docker with Compose v2, and Git Bash (or a POSIX shell) for the
scripts.

```bash
cp .env.example .env
# edit .env and set local passwords
docker compose up -d --wait
bash scripts/init-replication.sh
bash scripts/smoke-test.sh
```

Verify manually:

```bash
docker exec -it mysql-primary mysql -uroot -p -e "SHOW REPLICA STATUS\G"
docker exec -it mysql-replica1 mysql -uroot -p -e "SHOW REPLICA STATUS\G"
docker exec -it mysql-replica2 mysql -uroot -p -e "SHOW REPLICA STATUS\G"
```

Both replicas should report `Replica_IO_Running: Yes`,
`Replica_SQL_Running: Yes`, and `Seconds_Behind_Source: 0`.

> Note: `init-replication.sh` reseeds the replicas and resets their replication
> metadata. It is meant for bootstrapping, not for a live cluster.

## Manual Failover in One Paragraph

Only one node may be writable at a time. Demote first, then promote: set
`super_read_only=ON` on the old primary, let the target replica catch up, then
set `read_only=OFF` on the target and repoint the other nodes at it. To fail
back, first make the old primary replicate **from** the promoted replica so it
receives the failover writes, wait until `gtid_executed` matches, then demote
the promoted replica and promote the old primary. Full commands and the real
incident notes are in [docs/failover-experiments.md](docs/failover-experiments.md)
and [docs/recovery-experiments.md](docs/recovery-experiments.md).

## Continuous Integration

`.github/workflows/ci.yml` runs on every pull request and on `main`:

1. **validate** — renders the Compose file and runs ShellCheck on `scripts/`.
2. **replication-smoke** — starts the stack, bootstraps replication, and runs
   the smoke test against real MySQL containers.

Merges to `main` are expected to go through a pull request with both checks
green and branch protection enabled.

## Security

- Passwords come from `.env` (git-ignored) or CI-local values.
- `.env.example` contains placeholders only.
- Never commit `.env`, database volumes, or dumps.
- The Compose file intentionally has no default password values; it fails fast
  when `MYSQL_ROOT_PASSWORD` is missing.

## Roadmap

1. Java / Spring Boot DBPilot Manager.
2. Database health monitoring and metrics APIs.
3. Primary failure detection.
4. Replica selection using GTID state.
5. Automated failover and failback.
6. Split-brain prevention and fencing.
7. Automated replica reconfiguration and recovery.
8. Failure-scenario and recovery test suite.
