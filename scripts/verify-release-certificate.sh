#!/usr/bin/env bash
set -euo pipefail
apk=$1
expected=539d347f2bd92d387376e0ca903f4b303c4c1b6f69aed5a060b1ef9c76b579bd
apksigner="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/34.0.0/apksigner"
report=$($apksigner verify --print-certs "$apk")
actual=$(sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p' <<< "$report")
if [[ "$actual" != "$expected" ]]; then
  printf 'Release certificate mismatch. Expected %s; got %s\n' "$expected" "$actual" >&2
  exit 1
fi
printf 'Verified release certificate SHA-256: %s\n' "$actual"
