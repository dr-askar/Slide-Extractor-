#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/src/main/assets"
mkdir -p tessdata
for lang in eng ara; do
  target=tessdata/$lang.traineddata
  if [[ ! -s $target ]]; then
    curl -fsSL --retry 3 "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/4.1.0/$lang.traineddata" -o "$target.tmp"
    mv "$target.tmp" "$target"
  fi
done
sha256sum -c <<'HASH'
e3206d3dc87fd50c24a0fb9f01838615911d25168f4e64415244b67d2bb3e729  tessdata/ara.traineddata
7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2  tessdata/eng.traineddata
HASH
cp "${SLIDE_FONT:-/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf}" DejaVuSans.ttf
