#!/usr/bin/env bash
set -Eeuo pipefail
umask 077

: "${FILE_STORAGE_ROOT:?Set FILE_STORAGE_ROOT to the mounted file-storage root}"
: "${BACKUP_ROOT:?Set BACKUP_ROOT to the approved encrypted backup mount}"

if [[ ! -d "$FILE_STORAGE_ROOT" || ! -r "$FILE_STORAGE_ROOT" ]]; then
  printf 'File storage backup stopped: source directory is missing or unreadable. Contact Platform Operations.\n' >&2
  exit 2
fi

stamp="$(date -u +%Y%m%dT%H%M%SZ)"
target="${BACKUP_ROOT%/}/files/${stamp}"
mkdir -p "$target"
chmod 700 "$target"

# Preserve numeric ownership, ACLs and extended attributes where the filesystem supports them.
tar --numeric-owner --acls --xattrs --one-file-system \
  -czf "$target/file-storage.tar.gz" -C "$FILE_STORAGE_ROOT" .
(
  cd "$target"
  sha256sum file-storage.tar.gz > SHA256SUMS
)
chmod 600 "$target"/*
printf 'File storage backup written: %s\n' "$target"
