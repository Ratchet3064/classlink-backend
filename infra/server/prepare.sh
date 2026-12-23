#!/usr/bin/env bash
# One-time preparation of a small (2 GB RAM) server: a 2 GB swap file, used only when memory runs out.
# Safe to run again.
#
#   sudo ~/classlink-backend/infra/server/prepare.sh

set -euo pipefail
[ "$(id -u)" = "0" ] || { echo "Run it with sudo"; exit 1; }

if grep -qx /swapfile <<< "$(swapon --show=NAME --noheadings)"; then
    echo "Swap file already on"
else
    fallocate -l 2G /swapfile
    chmod 600 /swapfile
    mkswap /swapfile
    swapon /swapfile
    grep -q '^/swapfile ' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab   # on after reboots too
    echo "Swap file on: 2 GB"
fi

# Use swap only when really needed: keep the app and database in RAM as long as possible
echo 'vm.swappiness=10' > /etc/sysctl.d/99-classlink.conf
sysctl --quiet --load /etc/sysctl.d/99-classlink.conf
free -h
