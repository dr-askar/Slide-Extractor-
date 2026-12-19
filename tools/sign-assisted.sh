#!/usr/bin/env bash
# Run only on a trusted signing host. Never commit signing material.
set -euo pipefail
umask 077
: "${SLIDE_SIGN_DIR:?Set SLIDE_SIGN_DIR to the private signing directory}"
: "${ANDROID_BUILD_TOOLS:?Set ANDROID_BUILD_TOOLS to the Android build-tools directory}"
in=${1:?Unsigned APK}
out=${2:?Destination APK}
previous=${3:-}
tools="$ANDROID_BUILD_TOOLS"
key="$SLIDE_SIGN_DIR/SlideExtract-Release.p12"
pass="$SLIDE_SIGN_DIR/SlideExtract-Recovery.txt"
expected=c054b7d7e426414d825525f1601d63707bf0c2a2c7462ba64edc35778565181b
pkg=pro.slide.extract.notebook.stable
test ! -e "$out" || { echo "Destination already exists" >&2; exit 1; }
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
version(){
  "$tools/aapt" dump badging "$1" > "$tmp/meta"
  grep -q "^package: name='$pkg' " "$tmp/meta" || return 1
  grep -q "uses-permission: name='android.permission.INTERNET'" "$tmp/meta" || return 1
  if grep -q "^application-debuggable" "$tmp/meta"; then return 1; fi
  sed -n "s/^package: name='[^']*' versionCode='\\([0-9]*\\)'.*/\\1/p" "$tmp/meta"
}
verify(){
  "$tools/apksigner" verify --print-certs "$1" > "$tmp/signer"
  grep -Fxq "Signer #1 certificate SHA-256 digest: $expected" "$tmp/signer"
  test "$(grep -c 'certificate SHA-256 digest:' "$tmp/signer")" = 1
}
v=$(version "$in")
[[ "$v" =~ ^[0-9]+$ ]]
if [[ -n "$previous" ]]; then
  verify "$previous"
  old=$(version "$previous")
  [[ "$old" =~ ^[0-9]+$ && "$v" -gt "$old" ]] || { echo "Increase versionCode" >&2; exit 1; }
elif [[ "$v" != 27 ]]; then
  echo "Pass the prior stable APK for update verification" >&2; exit 1
fi
"$tools/zipalign" -c -P 16 4 "$in"
"$tools/apksigner" sign --ks "$key" --ks-type PKCS12 --ks-key-alias slideextract --ks-pass "file:$pass" --v4-signing-enabled false --out "$tmp/out.apk" "$in"
verify "$tmp/out.apk"
test "$(version "$tmp/out.apk")" = "$v"
mv "$tmp/out.apk" "$out"
echo "Verified $pkg versionCode $v"
