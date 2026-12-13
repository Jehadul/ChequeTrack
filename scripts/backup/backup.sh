#!/usr/bin/env bash
# Daily backup of the database and the uploaded files (the "backup" service in docker-compose.yml).
#   backup.sh          run forever, one backup a day at BACKUP_TIME
#   backup.sh now      one backup right now
#   backup.sh check    succeeds when the newest backup is less than 26 hours old (container health check)
# Each backup is a folder /backups/chequetrack-<date>_<time> with database.dump and attachments.tar.gz.
set -uo pipefail
umask 077

DIR=/backups
TIME=${BACKUP_TIME:-02:00}
KEEP=${BACKUP_KEEP_DAYS:-14}

log() { echo "$(date '+%Y-%m-%d %H:%M:%S') $*"; }

[[ $TIME =~ ^([01][0-9]|2[0-3]):[0-5][0-9]$ ]] || { log "BACKUP_TIME must be like 02:00, not '$TIME'"; exit 1; }
[[ $KEEP =~ ^[1-9][0-9]*$ ]] || { log "BACKUP_KEEP_DAYS must be a whole number from 1, not '$KEEP'"; exit 1; }

recent() { # is there a finished backup younger than $1 minutes?
    [ -n "$(find "$DIR" -mindepth 1 -maxdepth 1 -type d -name 'chequetrack-20*' -mmin "-$1" -print -quit)" ]
}

backup() {
    local name work
    exec 9> /tmp/backup.lock
    flock -w 3600 9 || { log "Another backup is still running"; return 1; }
    name=chequetrack-$(date +%Y-%m-%d_%H%M%S)
    work=$DIR/.incomplete
    # Database first: uploaded files are never deleted, so every file the dump mentions is still there afterwards.
    # The folder gets its final name only when everything, including reading the dump back, has worked.
    if rm -rf "$work" && mkdir "$work" \
            && pg_dump --format=custom --file="$work/database.dump" \
            && pg_restore --list "$work/database.dump" > /dev/null \
            && tar -C /data/attachments -czf "$work/attachments.tar.gz" . \
            && mv "$work" "$DIR/$name" && touch "$DIR/$name"; then
        log "Backup $name done ($(du -sh "$DIR/$name" | cut -f1))"
        # old ones go only after a good new one
        find "$DIR" -mindepth 1 -maxdepth 1 -type d -name 'chequetrack-20*' -mmin "+$((KEEP * 1440))" \
            -exec rm -rf {} + && return 0
        log "Could not remove old backups"
        return 0
    fi
    log "BACKUP FAILED"
    return 1
}

case ${1:-daily} in
    now) backup ;;
    check) recent 1560 ;;
    daily)
        log "Daily backup at $TIME ($(date +%Z)), kept for $KEEP days"
        # on a new installation, wait until the app has created its tables: an empty backup helps nobody
        until [ "$(psql -Atc "select to_regclass('public.app_user') is not null" 2> /dev/null)" = t ]; do
            sleep 10
        done
        # catch up after a first start or a night the server was off
        recent 1440 || (backup)
        while true; do
            next=$(date -d "today $TIME" +%s)
            now=$(date +%s)
            [ "$next" -gt "$now" ] || next=$(date -d "tomorrow $TIME" +%s)
            sleep $((next - now))
            # try again a few times, e.g. when the database is just restarting
            for wait in 300 900 3600 0; do
                (backup) && break
                sleep "$wait"
            done
        done
        ;;
    *) log "Unknown command '$1'"; exit 1 ;;
esac
