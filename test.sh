#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

if [[ "${OS:-}" == "Windows_NT" ]] || [[ "$(uname -s 2>/dev/null || true)" == MINGW* ]] || [[ "$(uname -s 2>/dev/null || true)" == CYGWIN* ]]; then
    GRADLE="./gradlew.bat"
else
    GRADLE="./gradlew"
fi

echo "==> Running Cupola OS Core Unit Tests..."
"$GRADLE" testPublicDebugUnitTest --tests "com.cupolaos.launcher.unit.*" --rerun-tasks
echo "==> Unit tests passed 100%."
