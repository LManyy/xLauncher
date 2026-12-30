#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

# shellcheck source=./android-env.sh
source "${SCRIPT_DIR}/android-env.sh"

cd "${PROJECT_ROOT}"
echo "[INFO] 开始构建 XLauncher Debug APK..."
gradle :app:assembleDebug --no-daemon "$@"

APK_SOURCE="${PROJECT_ROOT}/app/build/outputs/apk/debug/app-debug.apk"
APK_TARGET="${PROJECT_ROOT}/dist/XLauncher-debug.apk"

install -Dm644 "${APK_SOURCE}" "${APK_TARGET}"
echo "[INFO] 构建完成，APK 已输出至: ${APK_TARGET}"
