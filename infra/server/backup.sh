#!/usr/bin/env bash
# Backs up ClassLink's data into /opt/classlink/backups.
#
#   sudo /opt/classlink/backup.sh                     every night at 02:30 (classlink-backup.timer):
#       db-<date>.sql.gz       the whole database (mysqldump, consistent while the app runs)
#       uploads-<date>.tar.gz  the class materials (the "uploads" Docker volume)
#       Kept for 14 days.
#   backup.sh --pre-deploy <commit>                   by deploy.sh before a new backend starts:
#       pre-deploy-<commit>.sql.gz   database only. The last 5 are kept.
#
# These stay on this server's disk. Copy them to your laptop now and then (backups/ is root-only, so
# this runs tar with sudo on the server and saves one file on the laptop; see the README):
#   ssh ubuntu@15.134.52.36 'sudo tar czf - -C /opt/classlink backups' > classlink-backups-$(date +%F).tar.gz

set -euo pipefail
source "$(dirname "$0")/common.sh"

mkdir -p "$BACKUPS"
chmod 700 "$BACKUPS"
stamp="$(date +%Y-%m-%d-%H%M)"

# mysqldump runs inside the mysql container, with the root password from that container's own
# environment, so the password never appears on a command line here.
dump_database() {
    local file="$1"
    compose exec -T mysql sh -c \
        'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -u root --single-transaction --routines --triggers --no-tablespaces --databases "$MYSQL_DATABASE"' \
        | gzip > "$file.part"
    mv "$file.part" "$file"
    chmod 600 "$file"
    log "Database backup: $file ($(du -h "$file" | cut -f1))"
}

if [ "${1:-}" = "--pre-deploy" ]; then
    dump_database "$BACKUPS/pre-deploy-${2:?commit missing}.sql.gz"
    # Keep the 5 newest pre-deploy backups
    ls -1t "$BACKUPS"/pre-deploy-*.sql.gz 2> /dev/null | tail -n +6 | xargs -r rm -f
    exit 0
fi

dump_database "$BACKUPS/db-$stamp.sql.gz"

# The uploads volume, read through a tiny throwaway container
docker run --rm -v "${PROJECT}_uploads:/data:ro" alpine:3 tar czf - -C /data . > "$BACKUPS/uploads-$stamp.tar.gz.part"
mv "$BACKUPS/uploads-$stamp.tar.gz.part" "$BACKUPS/uploads-$stamp.tar.gz"
chmod 600 "$BACKUPS/uploads-$stamp.tar.gz"
log "Uploads backup: $BACKUPS/uploads-$stamp.tar.gz ($(du -h "$BACKUPS/uploads-$stamp.tar.gz" | cut -f1))"

# Older than 14 days: delete
find "$BACKUPS" -maxdepth 1 \( -name 'db-*.sql.gz' -o -name 'uploads-*.tar.gz' \) -mtime +14 -delete
log "Backups on disk: $(du -sh "$BACKUPS" | cut -f1); free space: $(df -h --output=avail "$BACKUPS" | tail -n 1 | xargs)"
