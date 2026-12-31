#!/bin/sh
# Replays every migration on a throwaway Postgres (Docker), then checks the access rules. Never touches the real project.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
name=unison-db-test-$$
docker run -d --rm --name "$name" -e POSTGRES_PASSWORD=test postgres:17-alpine >/dev/null
trap 'docker stop "$name" >/dev/null' EXIT
sql() { docker exec -i "$name" psql -U postgres -v ON_ERROR_STOP=1 -qt; }
until docker exec "$name" pg_isready -q -U postgres -h 127.0.0.1; do sleep 0.5; done
sql < "$here/stub.sql"
for f in "$here"/../migrations/*.sql; do sql < "$f"; done
sql < "$here/friends.sql"
echo "all good"
