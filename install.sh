#!/usr/bin/env bash
# Fixer Linux installer: download the latest native AppImage and register it.
#   curl -fsSL https://raw.githubusercontent.com/ismail-omani/fixer/main/install.sh | bash
#   ./install.sh
set -euo pipefail

APP="fixer"
REPO="ismail-omani/fixer"
DEST_DIR="$HOME/.local/opt/$APP"
DEST="$DEST_DIR/$APP.AppImage"
APPS_DIR="${XDG_DATA_HOME:-$HOME/.local/share}/applications"
DESKTOP_DIR="$HOME/Desktop"
if command -v xdg-user-dir >/dev/null 2>&1; then
    DESKTOP_DIR="$(xdg-user-dir DESKTOP 2>/dev/null || printf '%s' "$DESKTOP_DIR")"
fi

log()  { printf '\033[1;36m[Fixer]\033[0m %s\n' "$*"; }
ok()   { printf '\033[1;32m[ OK ]\033[0m %s\n' "$*"; }
fail() { printf '\033[1;31m[ОШИБКА]\033[0m %s\n' "$*" >&2; exit 1; }
gui() {
    if command -v zenity >/dev/null 2>&1 && [ -n "${DISPLAY:-}" ]; then
        zenity --info --title="Fixer" --text="$1" --width=420 2>/dev/null || true
    fi
}

log "Установщик нативного Linux-клиента"
log "Каталог установки: $DEST_DIR"
command -v curl >/dev/null 2>&1 || fail "нужен curl"
command -v python3 >/dev/null 2>&1 || fail "нужен python3"

log "Запрашиваю последний релиз $REPO…"
URL="$(curl -fsSL "https://api.github.com/repos/$REPO/releases/latest" | python3 -c '
import json, sys
release = json.load(sys.stdin)
version = release.get("tag_name", "").lstrip("v")
assets = [a for a in release.get("assets", []) if a.get("name", "").endswith(".AppImage") and "x86_64" in a.get("name", "")]
exact = [a for a in assets if version and version in a["name"]]
chosen = exact[0] if exact else (sorted(assets, key=lambda a: a.get("updated_at", ""))[-1] if assets else None)
if chosen:
    print(chosen["browser_download_url"])
')"
[ -n "$URL" ] || fail "в последнем релизе нет AppImage x86_64"
log "Скачиваю: $URL"

mkdir -p "$DEST_DIR"
TMP_DEST="$DEST.download.$$"
trap 'rm -f "$TMP_DEST"' EXIT
curl -fL --progress-bar -o "$TMP_DEST" "$URL"
mv "$TMP_DEST" "$DEST"
chmod +x "$DEST"
trap - EXIT
ok "AppImage установлен: $DEST"

ICON="$DEST_DIR/icon.png"
if [ ! -f "$ICON" ]; then
    TMP="$(mktemp -d)"
    if (cd "$TMP" && "$DEST" --appimage-extract >/dev/null 2>&1); then
        if [ -f "$TMP/squashfs-root/fixer.png" ]; then
            cp "$TMP/squashfs-root/fixer.png" "$ICON"
        fi
    fi
    rm -rf "$TMP"
fi

mkdir -p "$APPS_DIR"
cat > "$APPS_DIR/$APP.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=Fixer
Comment=Задания, исполнители и сообщения
Exec="$DEST"
Icon=$ICON
Categories=Network;Utility;
Terminal=false
StartupNotify=true
EOF
ok "Ярлык в списке приложений: $APPS_DIR/$APP.desktop"

if [ -d "$DESKTOP_DIR" ]; then
    cp "$APPS_DIR/$APP.desktop" "$DESKTOP_DIR/$APP.desktop"
    chmod +x "$DESKTOP_DIR/$APP.desktop"
    ok "Ярлык на рабочем столе: $DESKTOP_DIR/$APP.desktop"
fi
if command -v update-desktop-database >/dev/null 2>&1; then
    update-desktop-database "$APPS_DIR" >/dev/null 2>&1 || true
fi

ok "Установка завершена. Запуск: $DEST"
gui "Fixer установлен!\n\nЯрлык появился в списке приложений.\nЗапуск: $DEST"
