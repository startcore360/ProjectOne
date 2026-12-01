#!/usr/bin/env bash
# Snapshot a mounted file-storage tree. Object-storage buckets need provider-native versioning/replication.
set -euo pipefail
umask 077

: "${STORAGE_ROOT:?Set STORAGE_ROOT to the mounted file-storage root}"
: "${BACKUP_DIR:?Set BACKUP_DIR to the protected backup destination}"
command -v tar >/dev/null 2>&1 || { echo "tar is required; contact the storage owner." >&2; exit 127; }
command -v sha256sum >/dev/null 2>&1 || { echo "sha256sum is required; contact the storage owner." >&2; exit 127; }
test -d "$STORAGE_ROOT" || { echo "The configured storage root is not a directory; contact the storage owner." >&2; exit 2; }

mkdir -p -- "$BACKUP_DIR"
stamp="$(date -u +%Y%m%dT%H%M%SZ)"
archive="$BACKUP_DIR/file-storage-${stamp}.tar.gz"
partial="$archive.partial"
cleanup() { rm -f -- "$partial"; }
trap cleanup EXIT

# Archive relative paths and metadata. Do not print file names or contents.
tar --numeric-owner --acls --xattrs -C "$STORAGE_ROOT" -czf "$partial" .
test -s "$partial"
mv -- "$partial" "$archive"
sha256sum "$archive" > "$archive.sha256"
chmod 600 "$archive" "$archive.sha256"
printf 'File-storage backup written: %s\n' "$(basename "$archive")"
printf 'Confirm this snapshot is paired with the matching database recovery point.\n'
