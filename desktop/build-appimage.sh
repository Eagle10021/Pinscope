#!/usr/bin/env bash
# Builds dist/Pinscope-<version>-x86_64.AppImage
#
# Needs
#   - a JDK 21 or newer for Gradle (JAVA_HOME)
#   - a JDK that has jpackage (PINSCOPE_JDK; defaults to the one jpackage on the PATH belongs to)
#   - appimagetool (https://github.com/AppImage/appimagetool) on the PATH, or APPIMAGETOOL=/path/to/it
#
# APPDIR_ONLY=1 stops after build/AppDir is assembled, which can be started with build/AppDir/AppRun.
set -euo pipefail
cd "$(dirname "$0")"

if [ -z "${PINSCOPE_JDK:-}" ]; then
  jp="$(command -v jpackage || true)"
  [ -n "$jp" ] && PINSCOPE_JDK="$(dirname "$(dirname "$(readlink -f "$jp")")")"
fi
: "${PINSCOPE_JDK:?set PINSCOPE_JDK to a JDK that includes jpackage}"
export PINSCOPE_JDK
export JAVA_HOME="${JAVA_HOME:-$PINSCOPE_JDK}"

VERSION="$(sed -n 's/.*packageVersion = "\(.*\)".*/\1/p' build.gradle.kts | head -1)"
./gradlew --no-daemon createDistributable

APP=build/compose/binaries/main/app/Pinscope
DIR=build/AppDir
rm -rf "$DIR"
mkdir -p "$DIR/usr"
cp -r "$APP" "$DIR/usr/pinscope"
cp packaging/pinscope.png "$DIR/pinscope.png"
ln -s pinscope.png "$DIR/.DirIcon"

cat > "$DIR/pinscope.desktop" <<DESKTOP
[Desktop Entry]
Type=Application
Name=Pinscope
Comment=Arduino Mega pin reference, serial bench, simulator and Node-RED link
Exec=pinscope
Icon=pinscope
StartupWMClass=Pinscope
Categories=Development;Electronics;
Terminal=false
DESKTOP

cat > "$DIR/AppRun" <<'RUN'
#!/bin/sh
HERE="$(dirname "$(readlink -f "$0")")"
exec "$HERE/usr/pinscope/bin/Pinscope" "$@"
RUN
chmod +x "$DIR/AppRun"

if [ "${APPDIR_ONLY:-}" = "1" ]; then
  echo "Assembled $DIR (start it with $DIR/AppRun)"
  exit 0
fi

TOOL="${APPIMAGETOOL:-$(command -v appimagetool || true)}"
: "${TOOL:?appimagetool was not found. Install it or set APPIMAGETOOL=/path/to/appimagetool}"

mkdir -p dist
# --appimage-extract-and-run lets appimagetool work where FUSE is not available
ARCH=x86_64 "$TOOL" --appimage-extract-and-run "$DIR" "dist/Pinscope-$VERSION-x86_64.AppImage"
echo "Built dist/Pinscope-$VERSION-x86_64.AppImage"
