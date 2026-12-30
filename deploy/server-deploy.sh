#!/bin/sh
# Builds and starts this release on the server. Run by deploy/aws.sh; safe to run again.
#   sudo deploy/server-deploy.sh queueless-demo.duckdns.org
set -eu
umask 077
host=${1:?Usage: server-deploy.sh <host name>}
base=${QUEUELESS_HOME:-/opt/queueless}
cd "$(dirname "$0")/.."

# One .env for all releases. It holds the only copy of the passwords, so no release may replace it.
env="$base/.env"
new=no
[ -e "$env" ] || new=yes
ln -sfn "$env" .env
sh scripts/setup-env.sh > /dev/null

put() { # put NAME VALUE: sets one line of .env. Values here never contain "|" or "&".
  if grep -q "^$1=" "$env"; then sed -i "s|^$1=.*|$1=$2|" "$env"; else echo "$1=$2" >> "$env"; fi
}
if [ "$new" = yes ]; then
  put API_DOCS_ENABLED false
  put BACKEND_MEMORY 768m
  # The sample hospital is the demo. Its password is random here and is meant to be given to interviewers.
  put SAMPLE_DATA_PASSWORD "$(od -An -N8 -tx1 /dev/urandom | tr -d ' \n')"
fi
put SITE_HOST "$host"
put PUBLIC_URL "https://$host"
put COOKIE_SECURE true

compose() { docker compose -f compose.yaml -f deploy/compose.aws.yaml "$@"; }

if [ -n "$(compose ps -q --status running postgres)" ]; then
  mkdir -p "$base/backups"
  backup="$base/backups/$(date -u +%Y%m%dT%H%M%SZ).dump"
  compose exec -T postgres sh -c 'pg_dump -U postgres -Fc "$POSTGRES_DB"' > "$backup.part"
  mv "$backup.part" "$backup"
  echo "Database saved to $backup"
  ls -1t "$base"/backups/*.dump | tail -n +6 | xargs -r rm -f
fi

# One after the other: both at once need more memory than a small server has.
compose build backend
compose build frontend
compose up -d --no-build --remove-orphans --wait --wait-timeout 600

echo "Waiting for https://$host"
tries=0
until curl -fsS ${CURL_OPTIONS:-} -o /dev/null "https://$host/healthz"; do
  tries=$((tries + 1))
  if [ "$tries" -ge 24 ]; then
    echo "The application runs, but HTTPS does not answer yet. Certificate messages:" >&2
    compose logs --no-color --tail 20 caddy >&2
    exit 1
  fi
  sleep 5
done

# Old images and build cache would fill the disk after a few deployments.
docker image prune -f > /dev/null
docker builder prune -f --max-used-space 3GB > /dev/null
echo "QueueLess is live at https://$host"
