#!/usr/bin/env bash
# Daily logical backup. PITR/WAL archiving is a separate PostgreSQL/hosting responsibility.
set -euo pipefail
umask 077

: "${PGDATABASE:?Set PGDATABASE to the database to back up}"
: "${BACKUP_DIR:?Set BACKUP_DIR to the protected backup destination}"
command -v pg_dump >/dev/null 2>&1 || { echo "pg_dump is required; contact the database owner." >&2; exit 127; }
command -v sha256sum >/dev/null 2>&1 || { echo "sha256sum is required; contact the database owner." >&2; exit 127; }

mkdir -p -- "$BACKUP_DIR"
stamp="$(date -u +%Y%m%dT%H%M%SZ)"
safe_db="$(printf '%s' "$PGDATABASE" | tr -c 'A-Za-z0-9_.-' '_')"
backup="$BACKUP_DIR/${safe_db}_${stamp}.dump"
partial="$backup.partial"

cleanup() { rm -f -- "$partial"; }
trap cleanup EXIT

# Do not enable shell tracing: connection secrets must never appear in logs.
pg_dump --format=custom --no-owner --no-acl --file="$partial"
test -s "$partial"
mv -- "$partial" "$backup"
sha256sum "$backup" > "$backup.sha256"
chmod 600 "$backup" "$backup.sha256"
printf 'Backup written: %s\n' "$(basename "$backup")"
printf 'Checksum written: %s.sha256\n' "$(basename "$backup")"
printf 'PITR note: this file alone does not meet a 15-minute RPO; verify WAL archiving separately.\n'
