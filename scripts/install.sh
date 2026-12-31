#!/usr/bin/env bash
# Install the APK on the adb-connected phone and pre-fill server/token/project.
# Token is read from ~/.config/vikunja-float/token (chmod 600), never committed.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEV="${ADB_SERIAL:-$(adb devices | awk 'NR>1 && $2=="device" {print $1; exit}')}"
APK="$ROOT/build/vikunja-float.apk"
TOKEN_FILE="${VIKUNJA_TOKEN_FILE:-$HOME/.config/vikunja-float/token}"
SERVER="${SERVER:?set SERVER=https://your-vikunja.example}"
PROJECT="${PROJECT:-1}"

if [ -z "$DEV" ]; then echo "No adb device connected"; exit 1; fi
TOKEN="$(cat "$TOKEN_FILE")"
[ -n "$TOKEN" ] || { echo "empty token file"; exit 1; }

adb -s "$DEV" install -r "$APK"
adb -s "$DEV" shell appops set io.github.yzzs.vikunjafloat SYSTEM_ALERT_WINDOW allow || true
adb -s "$DEV" shell am start -n io.github.yzzs.vikunjafloat/.MainActivity \
  --es server "$SERVER" --es token "$TOKEN" --ei project "$PROJECT" --es projectTitle Inbox
echo "Installed. In the app: tap '验证并加载项目' → pick project → '开启悬浮球'."
