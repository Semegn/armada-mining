#!/bin/bash
# Builds the app and signs it with Armada Mining's own key, ready for other people's phones.
# The first time, it also makes that key. The password is asked for here and stored nowhere.
set -euo pipefail
cd "$(dirname "$0")/.."

KEY="${ARMADA_KEY:-$HOME/Armada Mining signing key/armada-mining.p12}"
NAME="armada-mining"         # the key's name inside that file
RECORD="signing-key.sha256"  # the key's fingerprint: public, and kept in git so that the same key is used every time
BUILT="app/build/outputs/apk/release/app-release.apk"
UNCHECKED="release/.unchecked.apk"

say() { printf '%s\n' "$@"; }
stop() { printf '%s\n' "" "$@" >&2; exit 1; }
ask() { printf '%s' "$1"; IFS= read -rs PASSWORD; printf '\n'; }

[ -t 0 ] || stop "Please run this in a terminal window, because it asks for a password."
trap 'stty echo; rm -f "$UNCHECKED"' EXIT

SDK="$(sed -n 's/^sdk\.dir=//p' local.properties 2>/dev/null || true)"
TOOLS="${SDK:-${ANDROID_HOME:-}}/build-tools/$(sed -n 's/.*buildToolsVersion = "\(.*\)".*/\1/p' app/build.gradle.kts)"
[ -e "$TOOLS/lib/apksigner.jar" ] || stop "The Android build tools are missing: $TOOLS"
signer() { java --enable-native-access=ALL-UNNAMED -jar "$TOOLS/lib/apksigner.jar" "$@"; }

make_key() {
  say "The app has no signing key yet. This makes one:" "  $KEY" "" \
    "Choose a password for it, with at least 12 characters. Nothing shows while you type." \
    "Save it in a safe place, such as a password manager. Nobody can recover it," \
    "and without it you can't send updates to phones that have the app." ""
  local first
  while :; do
    ask "New password: "; first="$PASSWORD"
    if [ ${#first} -lt 12 ]; then say "That is shorter than 12 characters. Please try a longer one."; continue; fi
    if printf '%s' "$first" | LC_ALL=C grep -q '[^ -~]'; then say "Please use only English letters, digits and signs."; continue; fi
    ask "The same password again: "
    [ "$PASSWORD" = "$first" ] && break
    say "The two are different. Please start again."
  done
  say "" "Making the key…"
  (
    umask 077
    mkdir -p "$(dirname "$KEY")"
    rm -f "$KEY.new"
    KEY_PASSWORD="$PASSWORD" keytool -genkeypair -keystore "$KEY.new" -storetype PKCS12 -storepass:env KEY_PASSWORD \
      -alias "$NAME" -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Armada Mining" 2>/dev/null
    mv "$KEY.new" "$KEY"
  ) || stop "The key could not be made. Nothing was changed."
}

open_key() {
  local try
  for try in 1 2 3; do
    ask "Password of the signing key: "
    if [ -n "$PASSWORD" ] && KEY_PASSWORD="$PASSWORD" keytool -list -keystore "$KEY" -storepass:env KEY_PASSWORD >/dev/null 2>&1; then return; fi
    say "That is not the right password."
  done
  stop "Stopped after three tries. Nothing was changed."
}

NEW=""
if [ -e "$KEY" ]; then
  open_key
elif [ -e "$RECORD" ]; then
  stop "The app's signing key is not on this computer. Copy your backup of it to:" "  $KEY"
else
  make_key
  NEW=yes
fi

say "" "Building the app. This can take a minute…"
./gradlew :app:assembleRelease --no-daemon --console=plain -q

mkdir -p release
KEY_PASSWORD="$PASSWORD" signer sign --ks "$KEY" --ks-key-alias "$NAME" --ks-pass env:KEY_PASSWORD \
  --v4-signing-enabled false --out "$UNCHECKED" "$BUILT"
PASSWORD=""

SIGNED="$(signer verify --print-certs "$UNCHECKED" | sed -n 's/.*certificate SHA-256 digest: //p' | sort -u)"
[ -e "$RECORD" ] || say "$SIGNED" > "$RECORD"
[ "$SIGNED" = "$(cat "$RECORD")" ] || stop "This is not the key the app was signed with before, so phones would refuse the update." \
  "Put the right key here and try again:" "  $KEY"

VERSION="$("$TOOLS/aapt2" dump badging "$BUILT" | sed -n "s/.*versionName='\([^']*\)'.*/\1/p")"
FINISHED="release/ArmadaMining-$VERSION.apk"
mv "$UNCHECKED" "$FINISHED"

say "" "Done. This is the file for people's phones:" "  $PWD/$FINISHED"
if [ -n "$NEW" ]; then
  say "" "Now copy the folder with the key to a second safe place, such as a USB drive:" "  $(dirname "$KEY")"
fi
