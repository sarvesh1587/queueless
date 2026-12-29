#!/bin/sh
# Checks a running stack from outside: the page loads, and the first admin can sign in through nginx.
set -eu
cd "$(dirname "$0")/.."
# An .env saved on Windows can end its lines with a carriage return.
value() { sed -n "s/^$1=//p" .env | tr -d '\r'; }
base="http://localhost:$(value WEB_PORT)"
jar=$(mktemp)
trap 'rm -f "$jar"' EXIT

curl -fsS "$base/" | grep -q '<div id="root">'
curl -fsS -c "$jar" "$base/api/v1/auth/csrf"
csrf=$(awk '$6 == "XSRF-TOKEN" { print $7 }' "$jar")
printf '{"email":"%s","password":"%s"}' "$(value BOOTSTRAP_ADMIN_EMAIL)" "$(value BOOTSTRAP_ADMIN_PASSWORD)" |
  curl -fsS -b "$jar" -c "$jar" -H 'Content-Type: application/json' -H "X-XSRF-TOKEN: $csrf" \
    --data-binary @- "$base/api/v1/auth/login"
curl -fsS -b "$jar" "$base/api/v1/me" | grep -q '"role":"SUPER_ADMIN"'
echo "Smoke test passed: the page loads and the first admin can sign in."
