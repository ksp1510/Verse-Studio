#!/usr/bin/env bash
# Backs up the Verse Studio database: mongodump → gzip → gpg (public key) → S3 or a local folder.
# Setup and usage: deploy/README.md. Settings come from deploy/.env.backup (never committed).
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
# Settings from deploy/.env.backup; anything already set on the command line wins.
if [[ -f "$here/.env.backup" ]]; then
  while IFS= read -r line || [[ -n "$line" ]]; do
    [[ "$line" =~ ^[[:space:]]*(#|$) ]] && continue
    key="${line%%=*}"
    [[ -z "${!key+x}" ]] && export "$line"
  done < "$here/.env.backup"
fi

: "${VERSE_BACKUP_MONGODB_URI:?set it in deploy/.env.backup (the Atlas URI, ending in /verse_studio)}"
: "${VERSE_BACKUP_DEST:?set it in deploy/.env.backup (s3://bucket/folder, or a local folder)}"
: "${VERSE_BACKUP_GPG_RECIPIENT:?set it in deploy/.env.backup (the email or ID of the backup key)}"

need() { command -v "$1" >/dev/null || { echo "Missing $1: $2" >&2; exit 1; }; }
# Upload with the upload-only key, not your everyday AWS profile.
[[ -n "${VERSE_BACKUP_AWS_PROFILE:-}" ]] && export AWS_PROFILE="$VERSE_BACKUP_AWS_PROFILE"

need mongodump "install the MongoDB Database Tools"
need gpg "install GnuPG"
[[ "$VERSE_BACKUP_DEST" == s3://* ]] && need aws "install the AWS CLI"
gpg --batch --list-keys "$VERSE_BACKUP_GPG_RECIPIENT" >/dev/null 2>&1 \
  || { echo "No gpg key for '$VERSE_BACKUP_GPG_RECIPIENT' (see deploy/README.md)." >&2; exit 1; }

work="$(mktemp -d)"; trap 'rm -rf "$work"' EXIT
chmod 700 "$work"
# The URI holds the database password: pass it in a private file, not on the command line.
printf 'uri: "%s"\n' "$VERSE_BACKUP_MONGODB_URI" > "$work/mongo.yml"

name="verse-studio-$(date -u +%Y%m%dT%H%M%SZ).archive.gz.gpg"
echo "Dumping the database…"
mongodump --config "$work/mongo.yml" --archive --gzip 2> "$work/dump.log" \
  | gpg --batch --yes --trust-model always --encrypt --recipient "$VERSE_BACKUP_GPG_RECIPIENT" --output "$work/$name" \
  || { cat "$work/dump.log" >&2; echo "Backup failed." >&2; exit 1; }

cols=$(grep -c 'done dumping' "$work/dump.log" || true)
[[ "$cols" -gt 0 ]] || { cat "$work/dump.log" >&2; echo "Nothing was dumped: check the database name at the end of the URI." >&2; exit 1; }
docs=$(grep -oE '\([0-9]+ documents?\)' "$work/dump.log" | tr -dc '0-9\n' | awk '{s+=$1} END {print s+0}')
size=$(du -h "$work/$name" | cut -f1)

if [[ "$VERSE_BACKUP_DEST" == s3://* ]]; then
  aws s3 cp "$work/$name" "${VERSE_BACKUP_DEST%/}/$name" --only-show-errors
else
  mkdir -p "$VERSE_BACKUP_DEST"; cp "$work/$name" "$VERSE_BACKUP_DEST/"
fi
echo "Backed up $cols collections ($docs documents, $size encrypted) to ${VERSE_BACKUP_DEST%/}/$name"
