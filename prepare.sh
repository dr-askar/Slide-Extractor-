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
if [[ ! -s src/main/assets/speech/tiny-decoder.int8.onnx || ! -s src/androidTest/assets/voice.wav ]]; then
  fetch "$base/asr-models/sherpa-onnx-whisper-tiny.tar.bz2" "$tmp/model.tar.bz2"
  echo "c46116994e539aa165266d96b325252728429c12535eb9d8b6a2b10f129e66b1  $tmp/model.tar.bz2" | sha256sum -c
  tar xjf "$tmp/model.tar.bz2" -C "$tmp"
  cp "$tmp"/sherpa-onnx-whisper-tiny/{*.int8.onnx,tiny-tokens.txt} src/main/assets/speech/
  cp "$tmp"/sherpa-onnx-whisper-tiny/test_wavs/0.wav src/androidTest/assets/voice.wav
fi
cp "${SLIDE_FONT:-/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf}" src/main/assets/DejaVuSans.ttf
sha256sum -c models.sha256
