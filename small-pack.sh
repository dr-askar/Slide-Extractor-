#!/usr/bin/env bash
# Build the optional pack on a computer. Installation never contacts a server.
set -euo pipefail
cd "$(dirname "$0")"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
curl -fsSL --retry 3 https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-small.tar.bz2 -o "$tmp/model.tar.bz2"
echo "486a46afbb7ba798507190ffe02fea2dd726049af212e774537efac6afb210a6  $tmp/model.tar.bz2" | sha256sum -c
tar xjf "$tmp/model.tar.bz2" -C "$tmp"
mkdir -p build
zip -q -j -3 "$tmp/Whisper-Small-Offline.zip" "$tmp"/sherpa-onnx-whisper-small/{*.int8.onnx,*tokens.txt} src/main/assets/Whisper-LICENSE
mv "$tmp/Whisper-Small-Offline.zip" build/
