#!/usr/bin/env bash
# Backs up the database, then brings the service to the newest main; cron runs it every night
# (README.md). A new version has to start beside the old one before that is replaced: it
# migrates the database as it starts, and the old one keeps running if it fails.
set -euo pipefail
cd "$(dirname "$0")"
backups=/var/backups/constellate-events

log() { printf '==> %s %s\n' "$(date '+%F %H:%M')" "$*"; }
trap 'log "ERROR: stopped at line $LINENO of update.sh, see above"' ERR

# The first run makes the secrets. They stay in these two files and are never printed.
if [ ! -e service.env ]; then
  (umask 077
   password=$(openssl rand -hex 24)
   echo "POSTGRES_PASSWORD=$password" > db.env
   printf 'CONSTELLATE_EVENTS_DATABASE_PASSWORD=%s\nCONSTELLATE_EVENTS_FEED_TOKEN=%s\n' \
     "$password" "$(openssl rand -hex 32)" > service.env)
  log "Made db.env and service.env"
fi

# First, so that a correction arrives even when the compose.yaml here does not work. Without GitHub
# there is still a backup.
git pull -q --ff-only && pulled=yes || pulled=no

docker compose up -d --wait db
(umask 077; docker compose exec -T db pg_dump -U events -Fc events > "$backups/partial")
# Read back whole before it counts as a backup.
docker compose exec -T db pg_restore -f /dev/null < "$backups/partial"
mv "$backups/partial" "$backups/$(date +%F-%H%M%S).dump"
find "$backups" -name '*.dump' -mtime +60 -delete

[ $pulled = yes ] # if not, git says why at the top
# refs/deployed is the commit that runs. The checkout does not say: the last update may have failed.
if [ "$(git rev-parse HEAD)" = "$(git rev-parse -q --verify refs/deployed)" ]; then
  docker compose up -d --wait # what somebody stopped starts again
  log "Nothing changed"
  exit
fi

docker compose pull -q db
docker compose build -q --pull
docker compose run --rm -T --no-deps service sh -c '/app/bin/constellate-events &
  for i in $(seq 60); do sleep 1; curl -fs localhost:8080/events/health > /dev/null && exit; done
  exit 1'
docker compose up -d --wait --wait-timeout 120
git update-ref refs/deployed HEAD
docker image prune -f --filter label=com.docker.compose.project=constellate-events > /dev/null
docker builder prune -f --filter until=168h > /dev/null # Docker does not clear it by itself
log "Updated to $(git log -1 --format='%h %s')"
