#!/usr/bin/env bash
# Apply climate-display ESP-IDF patches under $IDF_PATH.
# Safe to re-run: skips when the RGB full-restart patch is already present.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
IDF_ROOT="${IDF_PATH:?Set IDF_PATH to the ESP-IDF tree (v5.5.5)}"
PATCH="$ROOT/patches/esp-idf-v5.5.5-rgb-full-restart.patch"
if [[ ! -f "$PATCH" ]]; then
  echo "missing $PATCH" >&2
  exit 1
fi
PANEL="$IDF_ROOT/components/esp_lcd/rgb/esp_lcd_panel_rgb.c"
if [[ ! -f "$PANEL" ]]; then
  echo "missing panel driver: $PANEL" >&2
  exit 1
fi
# Already applied (IDFGH-18722 full engine restart from try_restart).
if grep -q 'IDFGH-18722' "$PANEL" 2>/dev/null; then
  echo "RGB full-restart patch already applied in $IDF_ROOT"
  exit 0
fi
echo "Applying $(basename "$PATCH") to $IDF_ROOT"
patch -p1 -d "$IDF_ROOT" < "$PATCH"
echo "OK"
