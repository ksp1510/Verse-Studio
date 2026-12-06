#!/usr/bin/env bash
# Restores a backup made by backup.sh. By default into a scratch database on this computer,
# for a restore drill; restoring over the real database needs --live and a typed confirmation.
#
#   deploy/restore.sh                      latest backup → local database verse_restore_drill
#   deploy/restore.sh <file or s3://…>     that backup instead of the latest
#   deploy/restore.sh --into my_copy …     a different scratch database name
#   deploy/restore.sh --live …             over verse_studio at VERSE_RESTORE_MONGODB_URI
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

target_uri="${VERSE_RESTORE_MONGODB_URI:-mongodb://localhost:27017}"
source_db="${VERSE_BACKUP_SOURCE_DB:-verse_studio}"
into="verse_restore_drill"; live=false; backup=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    --into) into="$2"; shift 2 ;;
    --live) live=true; into="$source_db"; shift ;;
    -h|--help) sed -n 2,9p "$0"; exit 0 ;;
    *) backup="$1"; shift ;;
  esac
done

need() { command -v "$1" >/dev/null || { echo "Missing $1: $2" >&2; exit 1; }; }
# Reading backups needs a profile that can list and download them (the backup key can't).
[[ -n "${VERSE_RESTORE_AWS_PROFILE:-}" ]] && export AWS_PROFILE="$VERSE_RESTORE_AWS_PROFILE"

need mongorestore "install the MongoDB Database Tools"
need gpg "install GnuPG"

if [[ -z "$backup" ]]; then
  : "${VERSE_BACKUP_DEST:?give a backup file, or set VERSE_BACKUP_DEST in deploy/.env.backup}"
  if [[ "$VERSE_BACKUP_DEST" == s3://* ]]; then
    need aws "install the AWS CLI"
    latest=$(aws s3 ls "${VERSE_BACKUP_DEST%/}/" | awk '{print $4}' | grep '^verse-studio-.*\.gpg$' | sort | tail -1)
    backup="${VERSE_BACKUP_DEST%/}/$latest"
  else
    latest=$(ls "$VERSE_BACKUP_DEST" | grep '^verse-studio-.*\.gpg$' | sort | tail -1)
    backup="$VERSE_BACKUP_DEST/$latest"
  fi
  [[ -n "$latest" ]] || { echo "No backups found in $VERSE_BACKUP_DEST." >&2; exit 1; }
fi
[[ "$into" == "$source_db" && "$live" != true ]] && { echo "Restoring over $source_db needs --live." >&2; exit 1; }

echo "Backup: $backup"
echo "Into:   database '$into' at ${target_uri%%@*}$([[ "$target_uri" == *@* ]] && echo '@…')"
if [[ "$live" == true ]]; then
  echo "This REPLACES every collection in '$into' with the backup. Take a fresh backup first."
  read -r -p "Type the database name to continue: " answer
  [[ "$answer" == "$into" ]] || { echo "Cancelled."; exit 1; }
fi

work="$(mktemp -d)"; trap 'rm -rf "$work"' EXIT
chmod 700 "$work"
if [[ "$backup" == s3://* ]]; then
  need aws "install the AWS CLI"
  aws s3 cp "$backup" "$work/backup.gpg" --only-show-errors; file="$work/backup.gpg"
else
  file="$backup"
fi
printf 'uri: "%s"\n' "$target_uri" > "$work/mongo.yml"

# gpg asks for the backup key's passphrase here.
gpg --decrypt --quiet "$file" \
  | mongorestore --config "$work/mongo.yml" --archive --gzip --drop \
      --nsFrom "$source_db.*" --nsTo "$into.*" 2> "$work/restore.log" \
  || { cat "$work/restore.log" >&2; echo "Restore failed." >&2; exit 1; }
grep -E 'document\(s\) restored successfully' "$work/restore.log" | sed 's/^.*\t//' || true
echo "Restored into '$into'."
[[ "$live" == true ]] || echo "Point a local API at it to check: VERSE_MONGODB_URI=mongodb://localhost:27017/$into"
