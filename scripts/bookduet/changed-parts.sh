#!/usr/bin/env bash
# Prints which parts changed since commit $1, as app=true|false and server=true|false.
# Without a commit, or when the checks themselves changed, both are true.
set -euo pipefail
cd "$(dirname "$0")/../.."

app=false
server=false
if [ -z "${1:-}" ]; then
  app=true
  server=true
else
  # Apart from the loop, so that a failure stops the script. Renames count as both paths.
  files=$(git -c core.quotePath=false diff --name-only --no-renames "$1...HEAD")
  while IFS= read -r file; do
    case "$file" in
      .github/* | scripts/bookduet/*) app=true; server=true ;;
      android/*) app=true ;;
      # What the tests of both sides use.
      docs/bookduet/api/* | docs/bookduet/rules/*) app=true; server=true ;;
      docs/bookduet/screens/*) app=true ;;
      "" | docs/* | *.md) ;;
      *) server=true ;;
    esac
  done <<< "$files"
fi
echo "app=$app"
echo "server=$server"
