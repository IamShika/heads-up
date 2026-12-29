#!/bin/sh
# Downloads the speech model and the face model into the app. They are too big for the code history.
set -eu
cd "$(dirname "$0")/.."
assets=app/src/main/assets
tmp=$(mktemp -d)
if [ ! -f "$assets/model-en-us/uuid" ]; then
    curl -fsSL -o "$tmp/model.zip" https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip
    echo "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498  $tmp/model.zip" | sha256sum -c -
    unzip -q "$tmp/model.zip" -d "$tmp"
    mkdir -p "$assets/model-en-us"
    cp -r "$tmp"/vosk-model-small-en-us-0.15/. "$assets/model-en-us"
    echo small-en-us-0.15 > "$assets/model-en-us/uuid"
fi
if [ ! -f "$assets/face_landmarker.task" ]; then
    curl -fsSL -o "$tmp/face.task" https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task
    echo "64184e229b263107bc2b804c6625db1341ff2bb731874b0bcc2fe6544e0bc9ff  $tmp/face.task" | sha256sum -c -
    cp "$tmp/face.task" "$assets/face_landmarker.task"
fi
rm -r "$tmp"
