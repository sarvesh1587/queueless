#!/bin/sh
# Creates .env from .env.example with a random value for every secret. In an existing .env it only adds the settings
# that a newer version introduced, and never changes a value that is already there.
set -eu
cd "$(dirname "$0")/.."
umask 077
fill() {
  while IFS= read -r line || [ -n "$line" ]; do
    case "$line" in
      *=change-me) echo "${line%change-me}$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')" ;;
      *) printf '%s\n' "$line" ;;
    esac
  done
}
if [ ! -e .env ]; then
  fill < .env.example > .env
  echo "Created .env. Your first sign-in is BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD in that file."
  exit 0
fi
missing=$(grep -E '^[A-Z_]+=' .env.example | while IFS= read -r line; do
  grep -q "^${line%%=*}=" .env || printf '%s\n' "$line"
done)
if [ -z "$missing" ]; then
  echo ".env already has every setting, so nothing was changed."
else
  # The last line of the file may lack its line end.
  { echo; printf '%s\n' "$missing" | fill; } >> .env
  echo "Added to .env: $(printf '%s\n' "$missing" | cut -d= -f1 | tr '\n' ' ')"
fi
