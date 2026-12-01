#!/usr/bin/env bash
set -Eeuo pipefail
umask 077

: "${POSTGRES_BACKUP_FILE:?Set POSTGRES_BACKUP_FILE to a custom-format dump}"
: "${POSTGRES_CHECKSUM_FILE:?Set POSTGRES_CHECKSUM_FILE to the backup SHA256SUMS manifest}"
: "${RESTORE_TEST_DATABASE:?Set a throwaway database name ending in _restore_test}"
: "${PGHOST:?Set PGHOST for the isolated restore instance}"
: "${PGPORT:=5432}"
: "${PGUSER:?Set PGUSER from the secrets manager}"
: "${PGPASSWORD:?Set PGPASSWORD from the secrets manager}"

case "$RESTORE_TEST_DATABASE" in
  *_restore_test) ;;
  *) printf 'Refusing restore: target database name must end in _restore_test.\n' >&2; exit 2 ;;
esac

(cd "$(dirname "$POSTGRES_BACKUP_FILE")" && sha256sum --check "$POSTGRES_CHECKSUM_FILE")
pg_restore --list "$POSTGRES_BACKUP_FILE" >/dev/null
createdb "$RESTORE_TEST_DATABASE"
pg_restore --exit-on-error --no-owner --no-privileges \
  --dbname="$RESTORE_TEST_DATABASE" "$POSTGRES_BACKUP_FILE"

table_count="$(PGDATABASE="$RESTORE_TEST_DATABASE" psql --no-psqlrc --tuples-only --no-align \
  --set=ON_ERROR_STOP=1 --command="SELECT count(*) FROM information_schema.tables WHERE table_schema='app'")"
if [[ ! "$table_count" =~ ^[0-9]+$ || "$table_count" -lt 1 ]]; then
  printf 'Restore verification failed: expected application tables were not restored. Contact Database Operations.\n' >&2
  exit 3
fi
printf 'Database restore verification passed: %s application tables found in the throwaway database.\n' "$table_count"

if [[ -n "${FILE_STORAGE_ARCHIVE:-}" ]]; then
  : "${RESTORE_TEST_FILE_STORAGE_ROOT:?Set RESTORE_TEST_FILE_STORAGE_ROOT to an empty throwaway directory}"
  case "$RESTORE_TEST_FILE_STORAGE_ROOT" in
    *restore-test*) ;;
    *) printf 'Refusing file restore: target path must include restore-test.\n' >&2; exit 2 ;;
  esac
  mkdir -p "$RESTORE_TEST_FILE_STORAGE_ROOT"
  if [[ -n "$(find "$RESTORE_TEST_FILE_STORAGE_ROOT" -mindepth 1 -maxdepth 1 -print -quit)" ]]; then
    printf 'Refusing file restore: throwaway target directory must be empty.\n' >&2
    exit 2
  fi
  : "${FILE_STORAGE_CHECKSUM_FILE:?Set FILE_STORAGE_CHECKSUM_FILE to the file archive SHA256SUMS manifest}"
  (cd "$(dirname "$FILE_STORAGE_ARCHIVE")" && sha256sum --check "$FILE_STORAGE_CHECKSUM_FILE")
  tar --extract --gzip --file="$FILE_STORAGE_ARCHIVE" \
    --directory="$RESTORE_TEST_FILE_STORAGE_ROOT" --numeric-owner --same-permissions
  printf 'File storage archive extracted to the throwaway restore-test directory. Review checksums and object counts before sign-off.\n'
fi

printf 'Restore drill is not complete until application smoke checks, tenant isolation checks, and measured RTO are recorded. Do not point the application at this database.\n'
