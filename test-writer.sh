#!/usr/bin/env bash
# Run only on a fresh CI emulator. Never attach a user's device or files.
set -euo pipefail
[[ "${TEST_WRITER:-}" == "true" ]] || exit 0
[[ "${GITHUB_ACTIONS:-}" == "true" && "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == "1" ]]
mkdir -p build/qa
app=pro.slide.extract.notebook
model=$(mktemp)
trap 'rm -f "$model"' EXIT
curl -fLsS --retry 3 --max-time 300 'https://huggingface.co/unsloth/Qwen3-1.7B-GGUF/resolve/d7f544eead698dbd1f15126ef60b45a1e1933222/Qwen3-1.7B-Q4_K_M.gguf?download=true' -o "$model"
echo "b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897  $model" | sha256sum -c
adb install -r -t build/outputs/apk/debug/*.apk
adb install -r -t build/outputs/apk/androidTest/debug/*.apk
adb shell run-as "$app" mkdir -p files
adb shell -T "run-as $app sh -c 'cat > files/test-writer.gguf'" < "$model"
curl -fLsS --retry 3 --max-time 300 'https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/f6d5376be1edb4d416d56da11e5397a961aca8ae/Qwen3.5-2B-Q4_K_M.gguf?download=true' -o "$model"
echo "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223  $model" | sha256sum -c
adb shell -T "run-as $app sh -c 'cat > files/test-next.gguf'" < "$model"
adb shell am instrument -w -e class pro.slide.LocalModelTest -e writer true "$app.test/androidx.test.runner.AndroidJUnitRunner" | tee build/writer-result.txt
adb logcat -d -s PickerTest:I
for name in Picker Verified Models Library Study Compact; do
   if ! adb shell run-as "$app" ls "cache/$name.png" >/dev/null; then continue; fi
   adb exec-out run-as "$app" cat "cache/$name.png" > "build/qa/$name.png"
   test -s "build/qa/$name.png"
done
grep -q 'OK (1 test)' build/writer-result.txt
for name in Picker Verified Models Library Study Compact; do test -s "build/qa/$name.png"; done
