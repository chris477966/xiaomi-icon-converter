#!/usr/bin/env bash
# Read-only preflight. This never runs adb, uninstalls, signs or publishes.
set -euo pipefail
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
tools=
for d in "${sdk:?Android SDK required}"/build-tools/*; do
  if [[ -x "$d/apksigner" && -x "$d/aapt2" ]]; then tools=$d; fi
done
: "${tools:?Android build tools required}"
identity=${XIAOMI_ICON_RELEASE_CERT_SHA256:-}
case ${3:-} in
  --release) [[ "$identity" =~ ^[0-9a-f]{64}$ ]] || { echo 'BLOCKED no pinned release identity'; exit 2; } ;;
  "") ;;
  *) exit 2 ;;
esac
inspect() {
  local badging certs
  certs=$("$tools/apksigner" verify --print-certs "$1")
  badging=$("$tools/aapt2" dump badging "$1")
  [[ "$badging" == "package: name='com.wikiglobal.iconconverter' "* ]] || { echo 'BLOCKED package'; exit 2; }
  code=$(sed -n "1s/.*versionCode='\([0-9]*\)'.*/\1/p" <<< "$badging")
  cert=$(awk '/^Signer #[0-9]+ certificate SHA-256 digest:/ {print $NF}' <<< "$certs")
  [[ "$code" =~ ^[0-9]+$ && "$cert" =~ ^[a-f0-9]{64}$ ]] || { echo 'BLOCKED ambiguous identity'; exit 2; }
  printf 'versionCode=%s certificate=%s\n' "$code" "$cert"
  shasum -a 256 "$1"
}
if [[ $1 == --fresh ]]; then
  [[ ${3:-} == --release ]] || exit 2
  oldCode=22
  oldCert=$identity
else
  inspect "${1:?installed APK required}"
  oldCode=$code
  oldCert=$cert
fi
inspect "${2:?candidate APK required}"
[[ "$cert" == "$oldCert" ]] || { echo 'BLOCKED incompatible signer. Do not uninstall.'; exit 3; }
(( code >= oldCode )) || { echo 'BLOCKED downgrade'; exit 4; }
if [[ ${3:-} == --release ]]; then
  [[ "$cert" == "$identity" ]] || { echo 'BLOCKED unexpected signing identity'; exit 3; }
  (( code > oldCode )) || { echo 'BLOCKED release version must increase'; exit 5; }
  badging=$("$tools/aapt2" dump badging "$2")
  if grep -q '^application-debuggable' <<< "$badging"; then echo 'BLOCKED debuggable release'; exit 6; fi
fi
echo 'Signing identity and version verified. Device installation still requires validation.'
