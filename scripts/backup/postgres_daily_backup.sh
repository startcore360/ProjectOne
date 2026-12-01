#!/usr/bin/env bash
set -Eeuo pipefail
umask 077

: "${BACKUP_ROOT:?Set BACKUP_ROOT to the approved encrypted backup mount}"
: "${PGHOST:?Set PGHOST from the secrets manager}"
: "${PGPORT:=5432}"
: "${PGDATABASE:?Set PGDATABASE from the secrets manager}"
: "${PGUSER:?Set PGUSER from the secrets manager}"
: "${PGPASSWORD:?Set PGPASSWORD from the secrets manager}"

stamp="$(date -u +%Y%m%dT%H%M%SZ)"
target="${BACKUP_ROOT%/}/postgres/${PGDATABASE}/${stamp}"
mkdir -p "$target"
chmod 700 "$target"

# Logical daily recovery point. This does NOT replace continuous WAL archiving for PITR.
pg_dump --format=custom --no-owner --no-privileges --file="$target/database.dump"
pg_dumpall --globals-only --no-role-passwords --file="$target/roles.sql"

{
  printf 'backup_utc=%s\n' "$stamp"
  printf 'database=%s\n' "$PGDATABASE"
  psql --no-psqlrc --tuples-only --no-align --command="SELECT current_setting('server_version')"
} > "$target/metadata.txt"

(
  cd "$target"
  sha256sum database.dump roles.sql metadata.txt > SHA256SUMS
)
chmod 600 "$target"/*
printf 'PostgreSQL logical backup written: %s\n' "$target"
printf 'PITR depends on separately configured continuous WAL archiving; verify archive freshness and retention with the database owner.\n'
