#!/bin/sh
set -eu
psql --username "$POSTGRES_USER" --dbname postgres --set=ON_ERROR_STOP=1 --set=pass="$DB_PASSWORD" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', name, :'pass')
FROM (VALUES ('identity'),('catalog'),('shopping'),('orders'),('payments'),('notifications'),('support'),('assistance'),('platform')) AS roles(name)
\gexec
SELECT format('CREATE DATABASE %I OWNER %I', name || '_db', name)
FROM (VALUES ('identity'),('catalog'),('shopping'),('orders'),('payments'),('notifications'),('support'),('assistance'),('platform')) AS roles(name)
\gexec
SQL
