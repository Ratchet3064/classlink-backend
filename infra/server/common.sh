#!/usr/bin/env bash
# Shared by the ClassLink server scripts (deploy.sh, backup.sh, restore.sh, admin.sh). Not run on its own.
# Everything lives in /opt/classlink (this script's folder):
#   docker-compose.yml   the services (from infra/docker-compose.prod.yml)
#   .env                 secrets and settings, never in git (from production.env.example)
#   versions.env         which release (git commit) of each image runs; written by deploy.sh
#   backups/             database and upload backups

# The variables below are used by the scripts that source this file
# shellcheck disable=SC2034
DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ENV_FILE="$DIR/.env"
VERSIONS="$DIR/versions.env"
BACKUPS="$DIR/backups"
PROJECT=classlink   # docker compose project: containers are classlink-backend-1 and so on

# One value from .env, e.g. env_value APP_BASE_DOMAIN (empty if missing)
env_value() {
    [ -f "$ENV_FILE" ] || return 0
    grep -E "^$1=" "$ENV_FILE" | tail -n 1 | cut -d= -f2- || true
}

REGISTRY="$(env_value REGISTRY)"
REGISTRY="${REGISTRY:-ghcr.io/ratchet3064}"
DOMAIN="$(env_value APP_BASE_DOMAIN)"
DOMAIN="${DOMAIN:-classlink.asell.me}"

# docker compose with ClassLink's files, e.g. "compose ps" or "compose logs backend"
compose() {
    docker compose -p "$PROJECT" -f "$DIR/docker-compose.yml" \
        --env-file "$ENV_FILE" --env-file "$VERSIONS" "$@"
}

log() {
    echo "$*"
}

# Waits until the site answers through nginx and HTTPS on this server, the way a visitor reaches it
# (curl --resolve sends the request to 127.0.0.1 but checks the real certificate).
# site_healthy <backend version or ""> <frontend version or ""> <seconds to wait>
# An empty version means "any version". Returns 0 when healthy, 1 after the time is up.
site_healthy() {
    local want_backend="$1" want_frontend="$2" seconds="$3"
    local url="https://$DOMAIN" end=$((SECONDS + seconds)) health version
    while [ "$SECONDS" -lt "$end" ]; do
        health="$(curl -fsS --max-time 5 --resolve "$DOMAIN:443:127.0.0.1" "$url/api/health" 2>/dev/null || true)"
        version="$(curl -fsS --max-time 5 --resolve "$DOMAIN:443:127.0.0.1" "$url/version.txt" 2>/dev/null || true)"
        if [[ "$health" == *'"status":"UP"'* ]] \
            && { [ -z "$want_backend" ] || [[ "$health" == *"\"version\":\"$want_backend\""* ]]; } \
            && { [ -z "$want_frontend" ] || [ "$version" = "$want_frontend" ]; }; then
            return 0
        fi
        sleep 5
    done
    return 1
}
