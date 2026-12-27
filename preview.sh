#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

if [[ "${OS:-}" == "Windows_NT" ]] || [[ "$(uname -s 2>/dev/null || true)" == MINGW* ]] || [[ "$(uname -s 2>/dev/null || true)" == CYGWIN* ]]; then
    GRADLE="./gradlew.bat"
else
    GRADLE="./gradlew"
fi

mkdir -p previews
echo "==> Rendering Cupola OS Headless Dashboard Previews..."
"$GRADLE" testPublicDebugUnitTest --tests "com.cupolaos.launcher.preview.DashboardPreviewRendererTest" --rerun-tasks

EXPECTED=(
    "previews/1280x720_night.png"
    "previews/1280x720_day.png"
    "previews/1280x720_eclipse.png"
    "previews/1280x720_overspeed.png"
    "previews/1280x720_weather_alert.png"
    "previews/1280x720_offline_empty.png"
    "previews/1024x600_night.png"
    "previews/1920x720_night.png"
    "previews/720x1280_portrait.png"
)

for f in "${EXPECTED[@]}"; do
    if [[ ! -s "$f" ]]; then
        echo "ERROR: Missing or empty preview PNG: $f"
        exit 1
    fi
    SIZE_KB=$(( ($(wc -c < "$f" | tr -d '[:space:]') + 1023) / 1024 ))
    echo "  OK: $f (${SIZE_KB} KB)"
done

echo "==> All 9 preview PNGs rendered successfully."
