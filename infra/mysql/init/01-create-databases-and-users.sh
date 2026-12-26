#!/bin/bash
# Runs ONCE, the first time the MySQL data volume is created (docker-entrypoint-initdb.d).
# Creates one database and one dedicated user per service. Each user can only touch its own database,
# so "never query another service's database" is enforced by permissions, not just discipline.
#
# Passwords come from the container environment (DB_PASSWORD_<NAME>), set from .env by docker-compose.yml.
# To change passwords later, run: docker compose down -v   (this deletes all data) and start again.
set -euo pipefail

SERVICES="user job analysis company resume approval application tracking notification scheduler skeleton"

for svc in $SERVICES; do
  var="DB_PASSWORD_$(echo "$svc" | tr '[:lower:]' '[:upper:]')"
  pass="${!var:-}"
  if [ -z "$pass" ]; then
    echo "ERROR: environment variable $var is not set" >&2
    exit 1
  fi
  mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" <<SQL
CREATE DATABASE IF NOT EXISTS \`${svc}_db\` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS '${svc}_user'@'%' IDENTIFIED BY '${pass}';
GRANT ALL PRIVILEGES ON \`${svc}_db\`.* TO '${svc}_user'@'%';
SQL
  echo "created ${svc}_db and ${svc}_user"
done

mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" -e "FLUSH PRIVILEGES;"
