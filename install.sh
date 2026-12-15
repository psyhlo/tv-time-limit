#!/usr/bin/env bash
set -euo pipefail

# TV Limit — Easy Wi-Fi ADB Installer for Android TV
# Usage: ./install.sh <TV_IP> [path/to/TVLimit.apk]

TV_IP="${1:-}"
APK_PATH="${2:-$(cd "$(dirname "$0")" && pwd)/TVLimit.apk}"

if [ -z "$TV_IP" ]; then
  read -r -p "Enter your Android TV IP address (e.g. 192.168.1.50): " TV_IP
fi

if [ -z "$TV_IP" ]; then
  echo "Error: TV IP address is required."
  exit 1
fi

if ! command -v adb >/dev/null 2>&1; then
  echo "Error: 'adb' is not installed. Install Android Platform Tools first."
  exit 1
fi

if [ ! -f "$APK_PATH" ]; then
  echo "Error: APK not found at '$APK_PATH'."
  echo "Download TVLimit.apk from GitHub Releases or run ./build.sh first."
  exit 1
fi

TARGET="${TV_IP}:5555"
echo "[1/5] Connecting to $TARGET..."
echo "      (If a confirmation popup appears on your TV, select OK / Always allow.)"
adb connect "$TARGET" || true
sleep 2

if ! adb devices | grep -qE "^${TARGET}[[:space:]]+device$"; then
  echo "Waiting for authorization on TV... Press Enter after clicking OK on the TV."
  read -r
  adb connect "$TARGET" || true
fi

echo "[2/5] Installing TVLimit.apk..."
adb -s "$TARGET" install -r "$APK_PATH"

echo "[3/5] Granting overlay & usage access permissions..."
adb -s "$TARGET" shell appops set com.tvlimit.app SYSTEM_ALERT_WINDOW allow
adb -s "$TARGET" shell appops set com.tvlimit.app GET_USAGE_STATS allow

echo "[4/5] Adding TV Limit to battery optimization whitelist (for reliable auto-start)..."
adb -s "$TARGET" shell dumpsys deviceidle whitelist +com.tvlimit.app

echo "[5/5] Launching TV Limit..."
adb -s "$TARGET" shell am start -n com.tvlimit.app/.MainActivity

echo ""
echo "Done! Default PIN is 1234 — please change it immediately in Settings."
echo "Web Control Panel (PIN-protected): http://${TV_IP}:8888"
echo "You can now turn off USB Debugging on your TV."
