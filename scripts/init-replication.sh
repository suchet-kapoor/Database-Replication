#!/usr/bin/env bash
#
# Bootstrap MySQL GTID replication for the DBPilot compose stack.
#
# The script is intentionally destructive for the replicas: it resets their
# replication metadata and reseeds them from a fresh primary snapshot. Run it
# against a stack you are willing to rebuild.
#
# Usage: bash scripts/init-replication.sh
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if [[ -f .env ]]; then
  set -a
  # shellcheck disable=SC1091
  source .env
  set +a
fi

: "${MYSQL_ROOT_PASSWORD:?MYSQL_ROOT_PASSWORD is required (set it in .env)}"
: "${REPLICATOR_PASSWORD:?REPLICATOR_PASSWORD is required (set it in .env)}"

PRIMARY="mysql-primary"
REPLICAS=("mysql-replica1" "mysql-replica2")

mysql_cmd() {
  local container="$1"
  shift
  docker compose exec -T "$container" mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" "$@"
}

mysqldump_cmd() {
  docker compose exec -T "$PRIMARY" mysqldump -uroot -p"${MYSQL_ROOT_PASSWORD}" \
    --single-transaction --set-gtid-purged=ON \
    --databases replication_test --routines --triggers --events
}

wait_ready() {
  local container="$1" i
  for i in $(seq 1 60); do
    if mysql_cmd "$container" -e "SELECT 1" >/dev/null 2>&1; then
      return 0
    fi
    sleep 2
  done
  echo "Timed out waiting for ${container}" >&2
  return 1
}

echo "==> Waiting for MySQL nodes"
for container in "$PRIMARY" "${REPLICAS[@]}"; do
  wait_ready "$container"
  echo "    ${container} ready"
done

echo "==> Configuring primary: replication user and demo schema"
mysql_cmd "$PRIMARY" <<SQL
CREATE USER IF NOT EXISTS 'replicator'@'%' IDENTIFIED BY '${REPLICATOR_PASSWORD}';
ALTER USER 'replicator'@'%' IDENTIFIED BY '${REPLICATOR_PASSWORD}';
GRANT REPLICATION SLAVE ON *.* TO 'replicator'@'%';
CREATE DATABASE IF NOT EXISTS replication_test;
CREATE TABLE IF NOT EXISTS replication_test.test_table (
  id INT NOT NULL PRIMARY KEY,
  name VARCHAR(50) DEFAULT NULL
) ENGINE=InnoDB;
INSERT INTO replication_test.test_table (id, name)
  VALUES (1, 'Suchet'), (2, 'Suresh') AS new
  ON DUPLICATE KEY UPDATE name = new.name;
SQL

echo "==> Seeding replicas from a primary snapshot"
DUMP_FILE="$(mktemp)"
trap 'rm -f "$DUMP_FILE"' EXIT
mysqldump_cmd > "$DUMP_FILE"

for replica in "${REPLICAS[@]}"; do
  echo "    reseeding ${replica}"
  mysql_cmd "$replica" -e "
    STOP REPLICA;
    SET GLOBAL super_read_only=OFF;
    SET GLOBAL read_only=OFF;
    RESET REPLICA ALL;"
  mysql_cmd "$replica" -e "RESET BINARY LOGS AND GTIDS;"
  mysql_cmd "$replica" < "$DUMP_FILE"
  mysql_cmd "$replica" -e "
    CHANGE REPLICATION SOURCE TO
      SOURCE_HOST='${PRIMARY}', SOURCE_PORT=3306,
      SOURCE_USER='replicator', SOURCE_PASSWORD='${REPLICATOR_PASSWORD}',
      SOURCE_AUTO_POSITION=1, GET_SOURCE_PUBLIC_KEY=1;
    SET GLOBAL read_only=ON;
    SET GLOBAL super_read_only=ON;
    START REPLICA;"
done

echo "==> Replication bootstrap complete. Run scripts/smoke-test.sh next."
