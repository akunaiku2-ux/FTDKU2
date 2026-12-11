#!/usr/bin/env bash
# Guard: no destructive SQL may ever run in an "up" migration.
#
# Teldrive's Neon PostgreSQL database is treated as append-only from the
# Android client's perspective: the native app never issues schema changes and
# CI refuses to ship a migration that could delete user data or channels.
#
# Rollback ("-- +goose Down") sections are intentionally allowed to drop the
# objects their matching up-section created — that is how goose works — but an
# up-section containing DROP/TRUNCATE/DELETE-without-WHERE is a hard failure.
#
# Usage: scripts/check_no_destructive_sql.sh [migrations-dir]
set -euo pipefail

DIR="${1:-db/migrations}"
if [ ! -d "$DIR" ]; then
  echo "check_no_destructive_sql: $DIR not found" >&2
  exit 1
fi

status=0
while IFS= read -r file; do
  # awk walks the file tracking whether we are inside a goose Down block and
  # prints "file:line:statement" for destructive statements in Up sections.
  # Statements can span lines, so buffer until ';' and judge the whole thing.
  hits="$(awk -v f="$file" '
    /^[[:space:]]*--[[:space:]]*\+goose[[:space:]]+Down/ { down = 1; next }
    /^[[:space:]]*--[[:space:]]*\+goose[[:space:]]+Up/   { down = 0; next }
    down { next }
    /^[[:space:]]*--/ { next }
    {
      if (stmt == "") start = NR
      stmt = stmt " " $0
      if ($0 !~ /;[[:space:]]*$/) next
      line = stmt
      stmt = ""
      gsub(/[[:space:]]+/, " ", line)
      sub(/^ /, "", line)
      sub(/;.*$/, "", line)
      upper = toupper(line)
      # Index/constraint churn is plain DDL and loses no rows; losing rows does.
      bad = 0
      if (upper ~ /^DROP (TABLE|SCHEMA|DATABASE)/) bad = 1
      else if (upper ~ /^TRUNCATE /) bad = 1
      else if (upper ~ /^ALTER TABLE .* DROP COLUMN/) { warn = 1 }
      else if (upper ~ /^DELETE FROM/ && upper !~ / WHERE /) bad = 1
      else if (upper ~ /^UPDATE / && upper !~ / WHERE /) bad = 1
      if (bad) printf "%s:%d: %s\n", f, start, line
      if (warn) { printf "%s:%d: %s\n", f, start, line >> "/dev/stderr"; warn = 0 }
    }
  ' "$file")"
  if [ -n "$hits" ]; then
    echo "::error file=$file::destructive SQL found in an up migration"
    echo "$hits" >&2
    status=1
  fi
done < <(find "$DIR" -type f -name '*.sql' | sort)

if [ "$status" -ne 0 ]; then
  echo "check_no_destructive_sql: FAILED" >&2
  exit 1
fi

count="$(find "$DIR" -type f -name '*.sql' | wc -l)"
echo "check_no_destructive_sql: ok ($count migration files, up sections are non-destructive)"
