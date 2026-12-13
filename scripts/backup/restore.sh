#!/usr/bin/env bash
# Puts a backup back. REPLACES everything in the database; uploaded files are added to the folder.
#   docker compose stop app
#   docker compose run --rm restore                    lists the backups
#   docker compose run --rm restore <backup name>
#   docker compose start app
set -euo pipefail
umask 077

if [ $# -ne 1 ]; then
    echo "Backups:"
    find /backups -mindepth 1 -maxdepth 1 -type d -name 'chequetrack-20*' -printf '  %f\n' | sort
    echo "Restore one with: docker compose run --rm restore <backup name>"
    exit 0
fi

from=/backups/$1
if [[ ! $1 =~ ^chequetrack-[0-9_-]+$ ]] || [ ! -f "$from/database.dump" ] || [ ! -f "$from/attachments.tar.gz" ]; then
    echo "No complete backup called '$1'. Run without a name to see the list."
    exit 1
fi
others=$(psql -Atc "select count(*) from pg_stat_activity where datname = current_database() and pid <> pg_backend_pid()")
if [ "$others" != 0 ]; then
    echo "The database is in use. Stop the app first: docker compose stop app"
    exit 1
fi
# read both files completely before changing anything
sql=$(mktemp)
pg_restore --no-owner --file="$sql" "$from/database.dump"
tar -tzf "$from/attachments.tar.gz" > /dev/null

read -r -p "This replaces ALL current ChequeTrack data with $1. Type yes to go on: " answer
[ "$answer" = yes ] || { echo "Nothing was changed."; exit 1; }

# one transaction: either the whole backup is back, or the database stays as it was
psql --quiet --single-transaction --set ON_ERROR_STOP=1 --output=/dev/null \
    --command "SET client_min_messages = warning; DROP SCHEMA public CASCADE; CREATE SCHEMA public;
               ALTER SCHEMA public OWNER TO pg_database_owner; GRANT USAGE ON SCHEMA public TO PUBLIC;
               COMMENT ON SCHEMA public IS 'standard public schema'" \
    --file "$sql"
tar -C /data/attachments -xzpf "$from/attachments.tar.gz"
echo "Restored $1. Start the app again: docker compose start app"
