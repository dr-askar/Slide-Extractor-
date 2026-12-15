#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p libs src/main/assets/{tessdata,speech} src/androidTest/assets
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
fetch(){
  if [[ ! -s "$2" ]]; then curl -fsSL --retry 3 "$1" -o "$2.tmp"; mv "$2.tmp" "$2"; fi
}
for lang in eng ara deu fra spa tur; do
  case $lang in eng|ara|deu) pack=best;; *) pack=fast;; esac
  fetch "https://raw.githubusercontent.com/tesseract-ocr/tessdata_$pack/4.1.0/$lang.traineddata" "src/main/assets/tessdata/$lang.traineddata"
done
base=https://github.com/k2-fsa/sherpa-onnx/releases/download
fetch "$base/v1.12.20/sherpa-onnx-1.12.20.aar" libs/sherpa-onnx-1.12.20.aar
if [[ ! -s src/main/assets/speech/base-decoder.int8.onnx || ! -s src/androidTest/assets/voice.wav ]]; then
  fetch "$base/asr-models/sherpa-onnx-whisper-base.tar.bz2" "$tmp/model.tar.bz2"
  echo "911b2083efd7c0dca2ac3b358b75222660dc09fb716d64fbfc417ba6c99ff3de  $tmp/model.tar.bz2" | sha256sum -c
  tar xjf "$tmp/model.tar.bz2" -C "$tmp"
  cp "$tmp"/sherpa-onnx-whisper-base/{*.int8.onnx,base-tokens.txt} src/main/assets/speech/
  cp "$tmp"/sherpa-onnx-whisper-base/test_wavs/0.wav src/androidTest/assets/voice.wav
fi
cp "${SLIDE_FONT:-/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf}" src/main/assets/DejaVuSans.ttf
sha256sum -c models.sha256

# Pinned CPU-only llama.cpp. No inference weights or network client in this source bundle.
mkdir -p vendor
if [[ ! -f vendor/llama-1.1.1/.ready ]]; then
  fetch https://codeload.github.com/ggml-org/llama.cpp/tar.gz/refs/tags/v1.1.1 "$tmp/llama.tar.gz"
  echo "fc070bab744397dba8bff7caf1b14346ff6305418da6a456ac5b74e293e4ed7b  $tmp/llama.tar.gz" | sha256sum -c
  tar xzf "$tmp/llama.tar.gz" -C "$tmp"
  rm -rf vendor/llama-1.1.1
  mv "$tmp/llama.cpp-1.1.1" vendor/llama-1.1.1
  touch vendor/llama-1.1.1/.ready
fi
cp vendor/llama-1.1.1/LICENSE src/main/assets/llama-LICENSE
