#!/bin/sh
# Downloads the speech model into the app. It is too big for the code history.
set -eu
cd "$(dirname "$0")/.."
target=app/src/main/assets/model-en-us
[ -f "$target/uuid" ] && exit 0
tmp=$(mktemp -d)
curl -fsSL -o "$tmp/model.zip" https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip
echo "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498  $tmp/model.zip" | sha256sum -c -
unzip -q "$tmp/model.zip" -d "$tmp"
mkdir -p "$target"
cp -r "$tmp"/vosk-model-small-en-us-0.15/. "$target"
echo small-en-us-0.15 > "$target/uuid"
rm -r "$tmp"
