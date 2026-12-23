#!/usr/bin/env bash
# Puts a backup back: REPLACES the live database (and, if given, the uploaded files) with the backup.
#
#   sudo /opt/classlink/restore.sh /opt/classlink/backups/db-2027-01-10-0230.sql.gz
#   sudo /opt/classlink/restore.sh /opt/classlink/backups/db-2027-01-10-0230.sql.gz \
#                                  /opt/classlink/backups/uploads-2027-01-10-0230.tar.gz
#
# Steps: ask for confirmation -> stop the backend -> recreate the database from the backup ->
# replace the uploads (if given) -> start the backend -> wait until the site is healthy.

set -euo pipefail
source "$(dirname "$0")/common.sh"

db_file="${1:-}"
uploads_file="${2:-}"
if [ -z "$db_file" ] || [ ! -f "$db_file" ]; then
    echo "Usage: sudo $0 <db-....sql.gz> [<uploads-....tar.gz>]"
    echo "Backups: $(ls -1t "$BACKUPS" 2> /dev/null | head -n 6 | xargs)"
    exit 1
fi
if [ -n "$uploads_file" ] && [ ! -f "$uploads_file" ]; then
    echo "No such file: $uploads_file"
    exit 1
fi

echo "This REPLACES all ClassLink data on $DOMAIN with:"
echo "  database: $db_file"
[ -n "$uploads_file" ] && echo "  uploads:  $uploads_file"
read -r -p "Type $DOMAIN to continue: " answer
[ "$answer" = "$DOMAIN" ] || { echo "Cancelled."; exit 1; }

log "Stopping the backend"
compose stop backend

log "Recreating the database from $db_file"
compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -u root -e "
    DROP DATABASE IF EXISTS \`$MYSQL_DATABASE\`;
    CREATE DATABASE \`$MYSQL_DATABASE\`;
    GRANT ALL PRIVILEGES ON \`$MYSQL_DATABASE\`.* TO \`$MYSQL_USER\`@\`%\`;"'
gunzip -c "$db_file" | compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -u root'

if [ -n "$uploads_file" ]; then
    log "Replacing the uploads with $uploads_file"
    docker run --rm -i -v "${PROJECT}_uploads:/data" alpine:3 \
        sh -c 'find /data -mindepth 1 -delete && tar xzf - -C /data' < "$uploads_file"
fi

log "Starting the backend"
compose up -d backend
if site_healthy "" "" 300; then
    log "Restored. https://$DOMAIN is up."
else
    log "The backend did not become healthy. Look at: sudo docker logs classlink-backend-1"
    exit 1
fi
