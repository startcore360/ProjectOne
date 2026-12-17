#!/usr/bin/env bash
# Restore a logical backup into a throwaway database only. Never run against production.
set -euo pipefail
umask 077

: "${BACKUP_FILE:?Set BACKUP_FILE to the selected logical backup}"
: "${RESTORE_TARGET_DB:?Set RESTORE_TARGET_DB to a new throwaway database name}"
: "${PRODUCTION_DB_NAME:?Set PRODUCTION_DB_NAME so the script can reject it}"
: "${RESTORE_DRILL_APPROVED:?Set RESTORE_DRILL_APPROVED=YES after approval}"
[[ "$RESTORE_DRILL_APPROVED" == "YES" ]] || { echo "Restore drill approval is required; contact the database owner." >&2; exit 2; }
[[ "$RESTORE_TARGET_DB" == edu360_restore_drill_* ]] || { echo "Target must start with edu360_restore_drill_; choose a throwaway database." >&2; exit 2; }
[[ "$RESTORE_TARGET_DB" != "$PRODUCTION_DB_NAME" ]] || { echo "Refusing to restore into the production database." >&2; exit 2; }
test -s "$BACKUP_FILE" || { echo "Backup file is missing or empty; contact the backup owner." >&2; exit 2; }
command -v pg_restore >/dev/null 2>&1 || { echo "pg_restore is required; contact the database owner." >&2; exit 127; }
command -v createdb >/dev/null 2>&1 || { echo "createdb is required; contact the database owner." >&2; exit 127; }

if [[ -f "$BACKUP_FILE.sha256" ]]; then
  sha256sum --check "$BACKUP_FILE.sha256"
else
  echo "Backup checksum file is required for a restore drill." >&2
  exit 2
fi

# createdb fails if the target already exists; never drop or overwrite an existing database.
createdb "$RESTORE_TARGET_DB"
pg_restore --exit-on-error --no-owner --no-acl --dbname="$RESTORE_TARGET_DB" "$BACKUP_FILE"
printf 'Restore written to throwaway database %s. Validation and cleanup remain manual.\n' "$RESTORE_TARGET_DB"
