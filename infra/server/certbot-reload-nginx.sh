#!/bin/sh
# certbot runs this after it renewed a certificate (installed by install.sh into
# /etc/letsencrypt/renewal-hooks/deploy/). nginx reloads and serves the new certificate; no downtime.
container="$(docker ps --quiet --filter label=com.docker.compose.project=classlink --filter label=com.docker.compose.service=nginx)"
if [ -n "$container" ]; then
    docker exec "$container" nginx -s reload
fi
