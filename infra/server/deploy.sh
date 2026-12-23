#!/usr/bin/env bash
# Deploys a new ClassLink release, if there is one. Run every minute by classlink-deploy.timer.
#
# GitHub Actions never logs in to this server: it only publishes images to GHCR and tags the newest
# release ":prod". This script fetches them:
#   1. Pull the three ":prod" images and read which git commit each was built from (an image label).
#   2. Nothing new? Stop. Otherwise back up the database first (if the backend changes), write the new
#      commits into versions.env, and start the new containers.
#   3. Check the site through nginx and HTTPS. Not healthy within 5 minutes? Go back to the previous
#      versions, and remember the failed commit so it isn't tried again.
#
# Usage:  sudo /opt/classlink/deploy.sh                    what the timer runs
#         sudo /opt/classlink/deploy.sh --check            before going live: is everything in place?
#         sudo /opt/classlink/deploy.sh --apply-settings   after editing .env: restart what uses it
# Logs:   journalctl -u classlink-deploy

set -euo pipefail
source "$(dirname "$0")/common.sh"

SERVICES=(backend frontend nginx)
FAILED="$DIR/failed-releases"   # "<service> <commit>" per line: releases that failed the health check

# ---- deploy.sh --check: everything needed before setting DEPLOY_ENABLED ----
check() {
    local problems=0 key value
    problem() { echo "  PROBLEM: $*"; problems=$((problems + 1)); }
    echo "Checking /opt/classlink for $DOMAIN"
    if [ ! -f "$ENV_FILE" ]; then
        problem ".env is missing (copy production.env.example, see the README)"
    else
        [ "$(stat -c %a "$ENV_FILE")" = "600" ] || problem ".env should be readable by root only: sudo chmod 600 $ENV_FILE"
        for key in MYSQL_DATABASE MYSQL_USER MYSQL_PASSWORD MYSQL_ROOT_PASSWORD JWT_SECRET APP_BASE_DOMAIN APP_ADMIN_TOKEN; do
            value="$(env_value "$key")"
            if [ -z "$value" ] || [[ "$value" == change-me* ]]; then
                problem "$key is not set in .env"
            fi
        done
        [ "$(env_value APP_DEMO_DATA)" = "true" ] || echo "  note: APP_DEMO_DATA is not true (no Vertex/Prism demo)"
        [ -n "$(env_value ANTHROPIC_API_KEY)" ] || echo "  note: ANTHROPIC_API_KEY is empty (the AI buttons will say AI is not set up)"
    fi
    local cert=/etc/letsencrypt/live/classlink/fullchain.pem
    if [ -f "$cert" ]; then
        echo "  certificate: $(openssl x509 -in "$cert" -noout -enddate) ($(openssl x509 -in "$cert" -noout -ext subjectAltName | tail -n 1 | xargs))"
    else
        problem "no certificate at $cert (run certbot, see the README)"
    fi
    [ -n "$(swapon --show=NAME --noheadings)" ] || problem "no swap (run prepare.sh)"
    if [ -f "$ENV_FILE" ]; then
        local tmp
        tmp="$(mktemp)"
        printf 'BACKEND_TAG=check\nFRONTEND_TAG=check\nNGINX_TAG=check\n' > "$tmp"
        docker compose -p "$PROJECT" -f "$DIR/docker-compose.yml" --env-file "$ENV_FILE" --env-file "$tmp" \
            config --quiet || problem "docker-compose.yml or .env is not valid"
        rm -f "$tmp"
    fi
    if command -v systemctl > /dev/null && [ -d /run/systemd/system ]; then
        systemctl is-active --quiet classlink-deploy.timer || problem "classlink-deploy.timer is not running (run install.sh)"
        systemctl is-active --quiet classlink-backup.timer || problem "classlink-backup.timer is not running (run install.sh)"
    fi
    if [ "$problems" -eq 0 ]; then
        echo "ready"
    else
        echo "$problems problem(s): fix them before setting DEPLOY_ENABLED"
        return 1
    fi
}

if [ "${1:-}" = "--check" ]; then
    check
    exit $?
fi

# ---- the deploy itself ----

# Only one run at a time (a slow deploy can take longer than the 1-minute timer)
exec 9> "$DIR/.deploy.lock"
flock -n 9 || exit 0

[ -f "$ENV_FILE" ] || { log "No .env yet: nothing to deploy"; exit 0; }

# After a change to .env: docker compose recreates the containers whose settings changed
if [ "${1:-}" = "--apply-settings" ]; then
    [ -f "$VERSIONS" ] || { log "Nothing is deployed yet"; exit 1; }
    compose up -d --quiet-pull
    if site_healthy "" "" 300; then log "Settings applied, https://$DOMAIN is up"; exit 0; fi
    log "The site did not become healthy: sudo docker logs classlink-backend-1"
    exit 1
fi
[ -f /etc/letsencrypt/live/classlink/fullchain.pem ] || { log "No certificate yet: nothing to deploy"; exit 0; }

# The commit a service runs now (from versions.env), e.g. running backend
running() {
    local key
    key="$(echo "$1" | tr '[:lower:]' '[:upper:]')_TAG"
    [ -f "$VERSIONS" ] && grep -E "^$key=" "$VERSIONS" | cut -d= -f2 || true
}

declare -A NEW
for service in "${SERVICES[@]}"; do
    image="$REGISTRY/classlink-$service"
    if ! docker pull --quiet "$image:prod" > /dev/null 2>&1; then
        log "No release of classlink-$service yet (waiting for GitHub Actions, or GHCR can't be reached)"
        exit 0
    fi
    commit="$(docker image inspect --format '{{ index .Config.Labels "org.opencontainers.image.revision" }}' "$image:prod")"
    [ -n "$commit" ] || { log "classlink-$service:prod has no revision label: not deploying it"; exit 1; }
    # Also tag it by commit, so versions.env can name it and an older one stays available for rollback
    docker tag "$image:prod" "$image:$commit"
    if grep -qxF "$service $commit" "$FAILED" 2> /dev/null; then
        NEW[$service]="$(running "$service")"   # this release failed before: keep what runs now
    else
        NEW[$service]="$commit"
    fi
done

changed=()
for service in "${SERVICES[@]}"; do
    if [ -n "${NEW[$service]}" ] && [ "${NEW[$service]}" != "$(running "$service")" ]; then
        changed+=("$service")
    fi
done
[ "${#changed[@]}" -gt 0 ] || exit 0   # nothing new: the normal case, quietly

log "New release: ${changed[*]} (backend ${NEW[backend]:0:7}, frontend ${NEW[frontend]:0:7}, nginx ${NEW[nginx]:0:7})"
started=$SECONDS

# Back up the database before a new backend starts: its migrations (Flyway) only go forward
if [[ " ${changed[*]} " == *" backend "* ]] && [ -f "$VERSIONS" ] && [ -n "$(compose ps -q mysql 2> /dev/null)" ]; then
    "$DIR/backup.sh" --pre-deploy "${NEW[backend]}" || { log "Backup failed: not deploying"; exit 1; }
fi

[ -f "$VERSIONS" ] && cp "$VERSIONS" "$VERSIONS.prev"
printf 'BACKEND_TAG=%s\nFRONTEND_TAG=%s\nNGINX_TAG=%s\n' "${NEW[backend]}" "${NEW[frontend]}" "${NEW[nginx]}" > "$VERSIONS"
compose up -d --remove-orphans --quiet-pull

if site_healthy "${NEW[backend]}" "${NEW[frontend]}" 300; then
    log "Deployed in $((SECONDS - started)) s: https://$DOMAIN runs backend ${NEW[backend]:0:7}, frontend ${NEW[frontend]:0:7}, nginx ${NEW[nginx]:0:7}"
    docker image prune --all --force --filter "until=168h" > /dev/null   # images unused for a week
    exit 0
fi

# ---- not healthy: roll back ----
log "The new release did not become healthy within 5 minutes. Last backend log lines:"
compose logs --no-color --tail 40 backend || true
for service in "${changed[@]}"; do
    echo "$service ${NEW[$service]}" >> "$FAILED"
done
if [ ! -f "$VERSIONS.prev" ]; then
    log "FAILED: this was the first release, so there is nothing to roll back to. Fix it and release again."
    exit 1
fi
cp "$VERSIONS.prev" "$VERSIONS"
compose up -d --remove-orphans --quiet-pull
if site_healthy "$(running backend)" "$(running frontend)" 300; then
    log "ROLLED BACK to backend $(running backend | cut -c1-7), frontend $(running frontend | cut -c1-7), nginx $(running nginx | cut -c1-7). The failed release won't be tried again."
else
    log "ROLLBACK FAILED TOO. If the new backend changed the database, restore the backup taken before it:"
    log "  sudo $DIR/restore.sh $BACKUPS/pre-deploy-${NEW[backend]}.sql.gz"
fi
exit 1
