#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
dest=app/src/main/assets/pose_landmarker_lite.task
mkdir -p "$(dirname "$dest")"
tmp="$(mktemp "$(dirname "$dest")/pose.XXXXXX")"
trap 'rm -f "$tmp"' EXIT
curl --fail --location --retry 3 --connect-timeout 20 --max-time 180 \
  https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task \
  --output "$tmp"
python3 - "$tmp" <<'PY'
import os, sys, zipfile
p = sys.argv[1]
assert os.path.getsize(p) > 1000000, "Invalid model size"
with zipfile.ZipFile(p) as z:
    assert z.testzip() is None, "Damaged model archive"
    assert any(n.endswith(".tflite") for n in z.namelist()), "Missing TFLite model"
PY
mv "$tmp" "$dest"
sha256sum "$dest"
