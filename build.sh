#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

if [[ "${OS:-}" == "Windows_NT" ]] || [[ "$(uname -s 2>/dev/null || true)" == MINGW* ]] || [[ "$(uname -s 2>/dev/null || true)" == CYGWIN* ]]; then
    GRADLE="./gradlew.bat"
else
    GRADLE="./gradlew"
fi

VERSION="1.0.1"
PUBLIC_APK_NAME="cupola-os-v${VERSION}-universal-release.apk"
PERSONAL_APK_NAME="cupola-os-v${VERSION}-eon-universal-release.apk"
PUBLIC_APK="app/build/outputs/apk/public/release/${PUBLIC_APK_NAME}"
PERSONAL_APK="app/build/outputs/apk/personal/release/${PERSONAL_APK_NAME}"

echo "==> Building Parallel Release APKs (Public F-Droid + Personal Eon) & Running Android Lint..."
"$GRADLE" assemblePublicRelease assemblePersonalRelease lintPublicRelease lintPersonalRelease --stacktrace

MAX_BYTES=1572864
sha256_file() {
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum "$1" | awk '{print $1}'
    else
        python -c "import hashlib,sys; print(hashlib.sha256(open(sys.argv[1],'rb').read()).hexdigest())" "$1"
    fi
}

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
    local hash
    hash=$(sha256_file "$apk_path")
    echo "==> [$label] $apk_path — ${size_bytes} bytes (${size_kb} KB) | SHA256: ${hash}"
    if (( size_bytes >= MAX_BYTES )); then
        echo "FAIL: $label APK (${size_kb} KB) exceeds 1.5 MB (${MAX_BYTES} bytes) budget gate!"
        exit 1
    fi
    echo "PASS: $label APK (${size_kb} KB) is under the 1.5 MB budget gate."
}

check_apk "PUBLIC (F-Droid)" "$PUBLIC_APK"
check_apk "PERSONAL (Eon)" "$PERSONAL_APK"

# Stage ONLY the public APK and public checksum into website/public/
mkdir -p website/public/assets website/public/download
rm -f website/public/assets/cupola-os-v*.apk
cp "$PUBLIC_APK" "website/public/assets/${PUBLIC_APK_NAME}"
PUBLIC_HASH=$(sha256_file "$PUBLIC_APK")
printf "%s  %s\n" "$PUBLIC_HASH" "$PUBLIC_APK_NAME" > website/public/download/checksums.txt
echo "==> Staged public APK and checksums.txt into website/public/"
