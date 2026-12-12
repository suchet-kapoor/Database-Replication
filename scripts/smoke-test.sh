#!/usr/bin/env bash
#
# End-to-end replication smoke test.
#
# Verifies that both replicas are read-only, their replication threads are
# running, and a row written on the primary reaches both replicas.
#
# Usage: bash scripts/smoke-test.sh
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

PRIMARY="mysql-primary"
REPLICAS=("mysql-replica1" "mysql-replica2")
MARKER_ID=99

mysql_cmd() {
  local container="$1"
  shift
  docker compose exec -T "$container" mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" "$@"
}

echo "==> Asserting replicas are read-only and replicating"
for replica in "${REPLICAS[@]}"; do
  read_only="$(mysql_cmd "$replica" -N -B -e "SELECT @@read_only, @@super_read_only;")"
  if [[ "$read_only" != $'1\t1' ]]; then
    echo "FAIL: ${replica} is not read-only/super-read-only (got: ${read_only})" >&2
    exit 1
  fi

  io_state="$(mysql_cmd "$replica" -N -B -e "SELECT SERVICE_STATE FROM performance_schema.replication_connection_status;")"
  sql_state="$(mysql_cmd "$replica" -N -B -e "SELECT SERVICE_STATE FROM performance_schema.replication_applier_status;")"
  if [[ "$io_state" != "ON" || "$sql_state" != "ON" ]]; then
    echo "FAIL: ${replica} replication threads not running (IO=${io_state}, SQL=${sql_state})" >&2
    exit 1
  fi
  echo "    ${replica}: read-only=1, IO=ON, SQL=ON"
done

echo "==> Writing marker row on primary"
mysql_cmd "$PRIMARY" -e "
  INSERT INTO replication_test.test_table (id, name)
    VALUES (${MARKER_ID}, 'ci-smoke') AS new
    ON DUPLICATE KEY UPDATE name = new.name;"

echo "==> Waiting for marker row on replicas"
replicated=0
for _ in $(seq 1 30); do
  replicated=1
  for replica in "${REPLICAS[@]}"; do
    count="$(mysql_cmd "$replica" -N -B -e "SELECT COUNT(*) FROM replication_test.test_table WHERE id=${MARKER_ID};")"
    if [[ "$count" != "1" ]]; then
      replicated=0
    fi
  done
  if [[ "$replicated" == "1" ]]; then
    break
  fi
  sleep 1
done

if [[ "$replicated" != "1" ]]; then
  echo "FAIL: marker row did not replicate to every replica" >&2
  exit 1
fi
echo "    marker row present on every replica"

echo "==> Cleaning up marker row"
mysql_cmd "$PRIMARY" -e "DELETE FROM replication_test.test_table WHERE id=${MARKER_ID};"

echo "==> Smoke test passed"
