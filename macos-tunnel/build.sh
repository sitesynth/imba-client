#!/bin/bash
# Builds the IMBA macOS system tunnel and assembles the Developer ID .app / .dmg around the jpackage app.
#
#   build.sh native              hev-socks5-tunnel + the extension binary + libimbatun.dylib   (host arch)
#   build.sh assemble            IMBA.app = jpackage app + extension bundle + dylib + profiles
#   build.sh sign                codesign everything inside-out (hardened runtime, entitlements)
#   build.sh dmg                 IMBA-<ver>-macos-<arch>.dmg (signed)
#   build.sh notarize            notarytool submit --wait + stapler staple on the dmg
#   build.sh all                 native assemble sign dmg notarize
#
# Environment (nothing secret is ever printed):
#   APP_SRC          jpackage app: YPtun/desktopApp/build/compose/binaries/main-release/app/IMBA.app
#   OUT              work/output dir                                (default: ./build)
#   VERSION, BUILD   marketing / build number; BUILD must grow for a system extension to be replaced
#   TEAM_ID          Apple Team ID                                  (default: 8XQ8MX34PH)
#   SIGN_IDENTITY    "Developer ID Application: ... (TEAMID)" or its hash; "-" = ad-hoc (local layout check
#                    only: ad-hoc builds carry NO Network Extension entitlements and cannot install the tunnel)
#   PROFILE_APP, PROFILE_TUNNEL   paths to the Developer ID .provisionprofile files for live.imba.mac / .tunnel
#   NOTARY_KEY_PATH, NOTARY_KEY_ID, NOTARY_ISSUER   App Store Connect API key (.p8) for notarytool
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/.." && pwd)"
OUT="${OUT:-$HERE/build}"
TEAM_ID="${TEAM_ID:-8XQ8MX34PH}"
VERSION="${VERSION:-$(sed -n 's/^olcbox\.version=//p' "$REPO/YPtun/gradle.properties" | head -1)}"
BUILD="${BUILD:-$(sed -n 's/^olcbox\.versionCode=//p' "$REPO/YPtun/gradle.properties" | head -1)}"
VERSION="${VERSION:-1.0.0}"; BUILD="${BUILD:-1}"
ARCH="$(uname -m)"; [ "$ARCH" = "x86_64" ] && ARCH_NAME=x64 || ARCH_NAME=arm64
APP_ID="live.imba.mac"
EXT_ID="live.imba.mac.tunnel"
HEV_SRC="$REPO/YPtun/androidApp/src/main/jni/hev-socks5-tunnel"
APP="$OUT/IMBA.app"
EXT="$APP/Contents/Library/SystemExtensions/$EXT_ID.systemextension"
DMG="$OUT/IMBA-$VERSION-macos-$ARCH_NAME.dmg"
MIN_MACOS="12.0"

log() { printf '\n==> %s\n' "$*"; }

# Command Line Tools (no Xcode) ship two modulemaps that both define SwiftBridging, which breaks every
# `import Foundation`. Redirect one to an empty file; a no-op on a normal Xcode toolchain.
swift_flags() {
  local clt=/Library/Developer/CommandLineTools/usr/include/swift
  if [ -f "$clt/module.modulemap" ] && [ -f "$clt/bridging.modulemap" ] \
     && [[ "$(xcode-select -p)" == /Library/Developer/CommandLineTools* ]]; then
    : > "$OUT/empty.modulemap"
    printf '{"version":0,"roots":[{"type":"file","name":"%s/bridging.modulemap","external-contents":"%s/empty.modulemap"}]}' \
      "$clt" "$OUT" > "$OUT/vfs.yaml"
    echo "-vfsoverlay $OUT/vfs.yaml -Xcc -ivfsoverlay -Xcc $OUT/vfs.yaml"
  fi
}

build_native() {
  mkdir -p "$OUT/native"
  log "hev-socks5-tunnel ($ARCH)"
  rm -rf "$OUT/hev"; cp -R "$HEV_SRC" "$OUT/hev"      # build in a copy: the source tree stays clean
  ( cd "$OUT/hev"
    make PP="xcrun --sdk macosx clang" CC="xcrun --sdk macosx clang" \
         CFLAGS="-arch $ARCH -mmacosx-version-min=$MIN_MACOS" \
         LFLAGS="-arch $ARCH -mmacosx-version-min=$MIN_MACOS" static >/dev/null
    libtool -static -o "$OUT/native/libhev.a" bin/libhev-socks5-tunnel.a third-part/lwip/bin/liblwip.a \
      third-part/yaml/bin/libyaml.a third-part/hev-task-system/bin/libhev-task-system.a 2>/dev/null )

  log "system extension binary"
  clang -c -O2 -arch "$ARCH" -mmacosx-version-min=$MIN_MACOS "$HERE/Sources/CHelpers/imba_utun.c" -o "$OUT/native/imba_utun.o"
  # shellcheck disable=SC2046
  swiftc -O -module-name ImbaTunnel -target "$ARCH-apple-macos$MIN_MACOS" -o "$OUT/native/$EXT_ID" \
    "$HERE"/Sources/ImbaTunnelExt/*.swift "$OUT/native/imba_utun.o" "$OUT/native/libhev.a" \
    -import-objc-header "$HERE/Sources/CHelpers/bridge.h" -Xcc -I"$HERE/Sources/CHelpers" -Xcc -I"$OUT/hev/include" \
    $(swift_flags) -framework NetworkExtension -framework Foundation

  log "libimbatun.dylib"
  # shellcheck disable=SC2046
  swiftc -O -emit-library -module-name ImbaTun -target "$ARCH-apple-macos$MIN_MACOS" -o "$OUT/native/libimbatun.dylib" \
    "$HERE"/Sources/ImbaTunLib/*.swift $(swift_flags) \
    -framework NetworkExtension -framework SystemExtensions -framework Foundation \
    -Xlinker -install_name -Xlinker @rpath/libimbatun.dylib
  file "$OUT/native/$EXT_ID" "$OUT/native/libimbatun.dylib"
}

fill() { sed -e "s/@TEAM@/$TEAM_ID/g" -e "s/@VERSION@/$VERSION/g" -e "s/@BUILD@/$BUILD/g" "$1" > "$2"; }

assemble() {
  [ -d "${APP_SRC:-}" ] || { echo "APP_SRC must point at the jpackage IMBA.app"; exit 1; }
  [ -f "$OUT/native/libimbatun.dylib" ] || { echo "run 'build.sh native' first"; exit 1; }
  log "assembling $APP"
  rm -rf "$APP"; mkdir -p "$OUT"; cp -R "$APP_SRC" "$APP"

  # The app's identity must match the provisioning profile / entitlements: live.imba.mac.
  local plist="$APP/Contents/Info.plist"
  /usr/libexec/PlistBuddy -c "Set :CFBundleIdentifier $APP_ID" "$plist"
  /usr/libexec/PlistBuddy -c "Set :LSMinimumSystemVersion $MIN_MACOS" "$plist" 2>/dev/null \
    || /usr/libexec/PlistBuddy -c "Add :LSMinimumSystemVersion string $MIN_MACOS" "$plist"

  mkdir -p "$EXT/Contents/MacOS" "$APP/Contents/Frameworks"
  fill "$HERE/Resources/ext-Info.plist" "$EXT/Contents/Info.plist"
  cp "$OUT/native/$EXT_ID" "$EXT/Contents/MacOS/$EXT_ID"
  cp "$OUT/native/libimbatun.dylib" "$APP/Contents/Frameworks/libimbatun.dylib"

  if [ "${SIGN_IDENTITY:--}" != "-" ]; then
    [ -f "${PROFILE_APP:-}" ] && [ -f "${PROFILE_TUNNEL:-}" ] || { echo "PROFILE_APP / PROFILE_TUNNEL are required for a real signature"; exit 1; }
    cp "$PROFILE_APP" "$APP/Contents/embedded.provisionprofile"
    cp "$PROFILE_TUNNEL" "$EXT/Contents/embedded.provisionprofile"
  fi
}

is_macho() { file -b "$1" | grep -q 'Mach-O'; }

sign_jars() {
  # Sign native Mach-O binaries embedded inside JAR files in the app bundle.
  # JARs are ZIPs; Apple's notarizer inspects them and rejects unsigned Mach-O inside.
  local id="$1"; shift; local opts=("$@")
  local tmp="$OUT/jar-sign-tmp"
  while IFS= read -r -d '' jar; do
    local natives
    natives=$(unzip -l "$jar" 2>/dev/null | awk '{print $4}' | grep -E '\.(dylib|jnilib|so)$|darwin-[^/]+/[^/]+$' | grep -v '/$') || true
    # Also match plain executables without extension in darwin- directories
    local more
    more=$(unzip -l "$jar" 2>/dev/null | awk '{print $4}' | grep -E 'darwin-[a-z0-9_-]+/[^/]+$' | grep -v '\.' | grep -v '/$') || true
    local all_natives
    all_natives=$(printf '%s\n%s\n' "$natives" "$more" | grep -v '^$' | sort -u) || true
    [ -z "$all_natives" ] && continue
    local need_sign=()
    while IFS= read -r entry; do
      rm -rf "$tmp"; mkdir -p "$tmp"
      unzip -q "$jar" "$entry" -d "$tmp" 2>/dev/null || continue
      local f="$tmp/$entry"
      is_macho "$f" && need_sign+=("$entry")
    done <<< "$all_natives"
    [ "${#need_sign[@]}" -eq 0 ] && continue
    log "re-signing JAR natives in $(basename "$jar") (${#need_sign[@]} files)"
    rm -rf "$tmp"; mkdir -p "$tmp"
    # Extract only the native files we need to sign
    for entry in "${need_sign[@]}"; do
      unzip -q "$jar" "$entry" -d "$tmp" 2>/dev/null || true
    done
    # Sign each one
    for entry in "${need_sign[@]}"; do
      local f="$tmp/$entry"
      [ -f "$f" ] && codesign "${opts[@]}" --entitlements "$HERE/Resources/jvm.entitlements" -s "$id" "$f"
    done
    # Update the JAR in-place with the newly signed files
    ( cd "$tmp" && zip -q "$jar" "${need_sign[@]}" )
  done < <(find "$APP/Contents/app" -name '*.jar' -type f -print0 2>/dev/null)
  rm -rf "$tmp"
}

sign() {
  local id="${SIGN_IDENTITY:--}" opts=(--force --timestamp --options runtime)
  [ "$id" = "-" ] && opts=(--force)
  fill "$HERE/Resources/app.entitlements" "$OUT/app.entitlements"
  fill "$HERE/Resources/ext.entitlements" "$OUT/ext.entitlements"
  log "signing native binaries inside JARs"
  [ "$id" != "-" ] && sign_jars "$id" "${opts[@]}"
  log "signing nested code"
  # Every Mach-O inside the app except the launcher and the extension: JVM, runtime libs, bundled natives.
  while IFS= read -r -d '' f; do
    case "$f" in "$APP/Contents/MacOS/"*|"$EXT"/*) continue;; esac
    is_macho "$f" && codesign "${opts[@]}" --entitlements "$HERE/Resources/jvm.entitlements" -s "$id" "$f"
  done < <(find "$APP/Contents" -type f -print0)
  [ -f "$APP/Contents/runtime/Contents/Info.plist" ] && codesign "${opts[@]}" --entitlements "$HERE/Resources/jvm.entitlements" -s "$id" "$APP/Contents/runtime"

  log "signing the system extension"
  if [ "$id" = "-" ]; then
    codesign "${opts[@]}" -s "$id" "$EXT"
  else
    codesign "${opts[@]}" --entitlements "$OUT/ext.entitlements" -s "$id" "$EXT"
  fi

  log "signing the app"
  if [ "$id" = "-" ]; then
    codesign "${opts[@]}" --entitlements "$HERE/Resources/jvm.entitlements" -s "$id" "$APP"
  else
    codesign "${opts[@]}" --entitlements "$OUT/app.entitlements" -s "$id" "$APP"
  fi
  codesign --verify --deep --strict --verbose=2 "$APP"
  codesign -d --entitlements :- "$APP" 2>/dev/null | head -30 || true
}

make_dmg() {
  log "dmg $DMG"
  local stage="$OUT/dmg-stage"
  rm -rf "$stage" "$DMG"; mkdir -p "$stage"
  cp -R "$APP" "$stage/IMBA.app"; ln -s /Applications "$stage/Applications"
  hdiutil create -volname "IMBA" -srcfolder "$stage" -fs HFS+ -format UDZO -ov "$DMG" >/dev/null
  [ "${SIGN_IDENTITY:--}" != "-" ] && codesign --force --timestamp -s "$SIGN_IDENTITY" "$DMG"
  return 0
}

notarize() {
  [ -f "${NOTARY_KEY_PATH:-}" ] || { echo "NOTARY_KEY_PATH/ID/ISSUER are required"; exit 1; }
  log "notarizing (this waits for Apple)"
  xcrun notarytool submit "$DMG" --key "$NOTARY_KEY_PATH" --key-id "$NOTARY_KEY_ID" --issuer "$NOTARY_ISSUER" --wait
  xcrun stapler staple "$DMG"
  xcrun stapler validate "$DMG"
}

mkdir -p "$OUT"
case "${1:-}" in
  native)   build_native ;;
  assemble) assemble ;;
  sign)     sign ;;
  dmg)      make_dmg ;;
  notarize) notarize ;;
  all)      build_native; assemble; sign; make_dmg; notarize ;;
  *) sed -n '2,12p' "$0"; exit 2 ;;
esac
