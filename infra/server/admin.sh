#!/usr/bin/env bash
# The platform owner's tool for junk sign-ups. Runs on the server only.
#
#   sudo /opt/classlink/admin.sh list            every institute, with its users and students
#   sudo /opt/classlink/admin.sh delete <slug>   delete one institute and ALL its data, for good
#
# It calls the backend's admin API on 127.0.0.1:8080 (not reachable from the internet; nginx also
# blocks it) with the APP_ADMIN_TOKEN from .env. Demo institutes can't be deleted.

set -euo pipefail
source "$(dirname "$0")/common.sh"

TOKEN="$(env_value APP_ADMIN_TOKEN)"
[ -n "$TOKEN" ] || { echo "APP_ADMIN_TOKEN is not set in $ENV_FILE"; exit 1; }

# Calls the admin API and prints the body; the last line is the HTTP status.
# The token goes to curl on stdin (-H @-), so it never shows in the process list.
api() {
    local method="$1" path="$2"
    printf 'X-Admin-Token: %s\n' "$TOKEN" | curl -sS -X "$method" -H @- -H "Host: $DOMAIN" \
        -w '\n%{http_code}' "http://127.0.0.1:8080/api/platform/admin/$path"
}

# The "message" of an error answer, e.g. {"status":409,"message":"..."}
message_of() {
    python3 -c 'import json, sys; print(json.loads(sys.stdin.read() or "{}").get("message", ""))' 2> /dev/null || true
}

list() {
    local response status
    response="$(api GET institutes)"
    status="$(echo "$response" | tail -n 1)"
    [ "$status" = "200" ] || { echo "Failed ($status): $(echo "$response" | sed '$d' | message_of)"; exit 1; }
    # Print the JSON list as a table (python3 comes with Ubuntu)
    ROWS="$(echo "$response" | sed '$d')" python3 - << 'PY'
import json, os
rows = json.loads(os.environ["ROWS"])
line = "{:<24} {:<32} {:<17} {:>5} {:>8}  {}"
print(line.format("SLUG", "NAME", "CREATED", "USERS", "STUDENTS", "NOTE"))
for r in rows:
    note = "demo" if r["demo"] else ("inactive" if not r["active"] else "")
    created = r["createdAt"][:16].replace("T", " ")
    print(line.format(r["slug"], r["name"][:32], created, r["users"], r["students"], note))
print(len(rows), "institutes")
PY
}

delete() {
    local slug="$1" answer response status
    echo "This deletes the institute '$slug' at https://$slug.$DOMAIN with ALL its data and files. It can't be undone"
    echo "(except by restoring a backup of the whole site)."
    read -r -p "Type the address ($slug) again to delete it: " answer
    response="$(api DELETE "institutes/$slug?confirm=$answer")"
    status="$(echo "$response" | tail -n 1)"
    if [ "$status" = "204" ]; then
        echo "Deleted $slug."
    else
        echo "Not deleted ($status): $(echo "$response" | sed '$d' | message_of)"
        exit 1
    fi
}

case "${1:-}" in
    list) list ;;
    delete) delete "${2:?Usage: admin.sh delete <slug>}" ;;
    *) echo "Usage: sudo $0 list | delete <slug>"; exit 1 ;;
esac
