#!/usr/bin/env bash
set -euo pipefail
mkdir -p src/androidTest/assets
ffmpeg -y -loglevel error -f lavfi -i "color=white:size=960x540:rate=15:d=9" -vf "drawtext=fontfile=src/main/assets/DejaVuSans.ttf:text='Retina Lecture':fontsize=65:x=40:y=40:fontcolor=black,drawtext=fontfile=src/main/assets/DejaVuSans.ttf:text='Glaucoma':fontsize=65:x=40:y=190:fontcolor=black:enable='gte(t,3)',drawtext=fontfile=src/main/assets/DejaVuSans.ttf:text='IOP 18 mmHg':fontsize=65:x=40:y=330:fontcolor=black:enable='gte(t,6)'" -c:v libx264 -pix_fmt yuv420p src/androidTest/assets/lecture.mp4
ffmpeg -y -loglevel error -i src/androidTest/assets/voice.wav -ar 48000 -ac 2 -c:a aac -b:a 128k src/androidTest/assets/zoom.m4a
# Exercise the standalone installer and file-backed recognizer in Android tests.
# The transfer is test-only. Never bundle the optional model in the main APK.
if [[ "${TEST_SMALL:-${GITHUB_ACTIONS:-false}}" == true ]]; then
  bash small-pack.sh
  cp build/Whisper-Small-Offline.zip src/androidTest/assets/
fi
# A dark multilingual slide with an Arabic line that page-level OCR can skip.
face="drawtext=fontfile=src/main/assets/DejaVuSans.ttf:fontsize=46:fontcolor=0xd5d9dc:x=(w-text_w)/2"
ffmpeg -v error -y -f lavfi -i "color=c=0x252832:s=1320x690:d=1:r=1" -vf "$face:text='العين اليمنى وفحص الشبكية':text_shaping=1:y=70,$face:text='ضغط العين قبل الفحص':text_shaping=1:y=180,$face:text='Retinal nerve fiber layer':y=290,$face:text='IOP 18 mmHg     OCT     RNFL':y=400,$face:text='Netzhaut und Makula':y=510" -frames:v 1 -threads 1 src/androidTest/assets/mixed.png
if [[ "${GITHUB_ACTIONS:-false}" == true ]]; then
  printf "CI only" >src/androidTest/assets/ci-emulator
fi
