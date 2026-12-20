#!/bin/sh
set -eu
umask 077

: "${MONGODB_URI:?Export the existing MONGODB_URI before taking a source snapshot}"
command -v mongodump >/dev/null 2>&1 || { echo "mongodump is required (MongoDB Database Tools)." >&2; exit 2; }

script_dir=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
repo_dir=$(CDPATH= cd -- "$script_dir/../.." && pwd)
snapshot_root=${1:-"$repo_dir/migration/snapshots"}
stamp=$(date -u '+%Y%m%dT%H%M%SZ')
snapshot_dir="$snapshot_root/$stamp"

mkdir -p "$snapshot_root"
if ! mkdir "$snapshot_dir" 2>/dev/null; then
  echo "Snapshot destination already exists: $snapshot_dir" >&2
  exit 2
fi
chmod 700 "$snapshot_dir"

archive="$snapshot_dir/mongodb.archive.gz"
config="$snapshot_dir/mongodump.yml"
cleanup() { rm -f "$config"; }
trap cleanup EXIT HUP INT TERM
python3 - "$config" <<'PY'
import json
import os
import sys

with open(sys.argv[1], "w", encoding="utf-8") as config:
    config.write("uri: " + json.dumps(os.environ["MONGODB_URI"]) + "\n")
os.chmod(sys.argv[1], 0o600)
PY
echo "Creating read-only MongoDB database snapshot at $snapshot_dir"
if ! mongodump --config="$config" --archive="$archive" --gzip; then
  rm -f "$archive"
  rmdir "$snapshot_dir" 2>/dev/null || true
  echo "MongoDB snapshot failed; no partial archive was kept." >&2
  exit 1
fi
chmod 600 "$archive"

if command -v shasum >/dev/null 2>&1; then
  shasum -a 256 "$archive" | awk '{print $1 "  mongodb.archive.gz"}' > "$snapshot_dir/SHA256SUMS"
else
  sha256sum "$archive" | awk '{print $1 "  mongodb.archive.gz"}' > "$snapshot_dir/SHA256SUMS"
fi
chmod 600 "$snapshot_dir/SHA256SUMS"
echo "Snapshot and checksum created. The source database was not modified."
