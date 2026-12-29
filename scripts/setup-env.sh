#!/bin/sh
# Creates .env from .env.example with a random value for every secret. Never overwrites an existing .env.
set -eu
cd "$(dirname "$0")/.."
if [ -e .env ]; then
  echo ".env already exists, so nothing was changed."
  exit 0
fi
umask 077
while IFS= read -r line || [ -n "$line" ]; do
  case "$line" in
    *=change-me) echo "${line%change-me}$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')" ;;
    *) printf '%s\n' "$line" ;;
  esac
done < .env.example > .env
echo "Created .env. Your first sign-in is BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD in that file."
