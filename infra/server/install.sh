#!/usr/bin/env bash
# Installs (or updates) ClassLink's server files from this git checkout. Safe to run again.
#
#   sudo ~/classlink-backend/infra/server/install.sh
#
# Later, when infra/ changes on main:  cd ~/classlink-backend && git pull && sudo infra/server/install.sh
# It never touches .env (your secrets), versions.env, backups or the Docker volumes.

set -euo pipefail
[ "$(id -u)" = "0" ] || { echo "Run it with sudo"; exit 1; }

SRC="$(cd "$(dirname "$0")" && pwd)"   # infra/server in the git checkout
DIR=/opt/classlink

install -d -m 755 "$DIR"
install -d -m 700 "$DIR/backups"
install -m 644 "$SRC/../docker-compose.prod.yml" "$DIR/docker-compose.yml"
for script in common.sh deploy.sh backup.sh restore.sh admin.sh; do
    install -m 750 "$SRC/$script" "$DIR/$script"
done
install -m 644 "$SRC/production.env.example" "$DIR/production.env.example"
echo "Installed the compose file and scripts in $DIR"

# After certbot renews the certificate, nginx must load the new one
install -d -m 755 /etc/letsencrypt/renewal-hooks/deploy
install -m 755 "$SRC/certbot-reload-nginx.sh" /etc/letsencrypt/renewal-hooks/deploy/classlink-reload-nginx.sh
echo "Installed the certificate renewal hook"

if command -v systemctl > /dev/null && [ -d /run/systemd/system ]; then
    install -m 644 "$SRC"/systemd/classlink-*.service "$SRC"/systemd/classlink-*.timer /etc/systemd/system/
    systemctl daemon-reload
    systemctl enable --now classlink-deploy.timer classlink-backup.timer
    echo "Timers on: deploy every minute, backup every night at 02:30 (Sri Lanka time)"
else
    echo "No systemd here: timers not installed (run deploy.sh and backup.sh by hand)"
fi

if [ ! -f "$DIR/.env" ]; then
    echo
    echo "Next: create $DIR/.env from $DIR/production.env.example (see the README), then run"
    echo "  sudo $DIR/deploy.sh --check"
fi
