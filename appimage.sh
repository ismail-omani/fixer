#!/usr/bin/env bash
# Build the native Fixer Compose Desktop client as a self-contained AppImage.
set -euo pipefail

DIR="$(cd -- "$(dirname -- "$(readlink -f -- "${BASH_SOURCE[0]}")")" && pwd)"
VERSION="$(grep -oP 'packageVersion\s*=\s*"\K[^"]+' "$DIR/linux/build.gradle.kts")"
VERSION="${VERSION:-1.0.0}"
TOOLS="$DIR/dist/tools"
APPIMAGETOOL="${APPIMAGETOOL:-$TOOLS/appimagetool-x86_64.AppImage}"
APPDIR="$DIR/dist/appdir/fixer.AppDir"
OUT="$DIR/dist/fixer-$VERSION-x86_64.AppImage"
SRC="$DIR/linux/build/compose/binaries/main/app/fixer"

chmod +x "$DIR/linux/gradlew"
echo "==> Native distribution with bundled JRE"
"$DIR/linux/gradlew" -p "$DIR/linux" --no-daemon :createDistributable --console=plain

[ -d "$SRC/bin" ] || { echo "Distribution not found: $SRC" >&2; exit 1; }
[ -d "$SRC/lib" ] || { echo "Distribution libraries not found: $SRC/lib" >&2; exit 1; }

echo "==> AppDir"
rm -rf "$DIR/dist/appdir"
mkdir -p "$APPDIR" "$TOOLS"
cp -a "$SRC/bin" "$SRC/lib" "$APPDIR/"
cp "$DIR/linux/src/main/resources/icon.png" "$APPDIR/fixer.png"
ln -sf fixer.png "$APPDIR/.DirIcon"

cat > "$APPDIR/AppRun" <<'EOF'
#!/bin/sh
APPDIR="$(dirname "$(readlink -f "$0")")"
export FIXER_HOME="${FIXER_HOME:-${XDG_DATA_HOME:-$HOME/.local/share}/fixer}"
mkdir -p "$FIXER_HOME"
exec "$APPDIR/bin/fixer" "$@"
EOF
chmod +x "$APPDIR/AppRun"

cat > "$APPDIR/fixer.desktop" <<'EOF'
[Desktop Entry]
Type=Application
Name=Fixer
Comment=Задания, исполнители и сообщения
Exec=fixer
Icon=fixer
Categories=Network;Utility;
Terminal=false
StartupNotify=true
EOF

if [ ! -x "$APPIMAGETOOL" ]; then
    echo "==> Downloading appimagetool"
    curl -fL --max-time 300 -o "$APPIMAGETOOL" \
        https://github.com/AppImage/appimagetool/releases/download/continuous/appimagetool-x86_64.AppImage
    chmod +x "$APPIMAGETOOL"
fi

echo "==> Packaging $OUT"
APPIMAGE_EXTRACT_AND_RUN=1 "$APPIMAGETOOL" "$APPDIR" "$OUT"
ls -lh "$OUT"
