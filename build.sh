#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

if [[ "${OS:-}" == "Windows_NT" ]] || [[ "$(uname -s 2>/dev/null || true)" == MINGW* ]] || [[ "$(uname -s 2>/dev/null || true)" == CYGWIN* ]]; then
    GRADLE="./gradlew.bat"
else
    GRADLE="./gradlew"
fi

echo "==> Building Parallel Release APKs (Public F-Droid + Personal Eon) & Running Android Lint..."
"$GRADLE" assemblePublicRelease assemblePersonalRelease lintPublicRelease lintPersonalRelease --stacktrace

MAX_BYTES=1572864
check_apk() {
    local label="$1"
    local apk_path="$2"
    if [[ ! -f "$apk_path" ]]; then
        echo "ERROR: $label APK not found at $apk_path"
        exit 1
    fi
    local size_bytes
    size_bytes=$(wc -c < "$apk_path" | tr -d '[:space:]')
    local size_kb=$(( (size_bytes + 1023) / 1024 ))
    echo "==> [$label] $apk_path — ${size_bytes} bytes (${size_kb} KB)"
    if (( size_bytes >= MAX_BYTES )); then
        echo "FAIL: $label APK (${size_kb} KB) exceeds 1.5 MB (${MAX_BYTES} bytes) budget gate!"
        exit 1
    fi
    echo "PASS: $label APK (${size_kb} KB) is under the 1.5 MB budget gate."
}

check_apk "PUBLIC (F-Droid)" "app/build/outputs/apk/public/release/app-public-release.apk"
check_apk "PERSONAL (Eon)" "app/build/outputs/apk/personal/release/app-personal-release.apk"
