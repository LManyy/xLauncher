#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
TOOLCHAINS_ROOT="${XLAUNCHER_TOOLCHAINS_ROOT:-$(cd "${PROJECT_ROOT}/../Toolchains" && pwd)}"

export JAVA_HOME="${TOOLCHAINS_ROOT}/jdk/temurin-25.0.5.1+2-linux-x64"
export ANDROID_HOME="${TOOLCHAINS_ROOT}/android-sdk/sdk-linux-x64"
export ANDROID_SDK_ROOT="${ANDROID_HOME}"
export GRADLE_HOME="${TOOLCHAINS_ROOT}/gradle/gradle-9.8.1"

export GRADLE_USER_HOME="${PROJECT_ROOT}/.cache/gradle"
export GRADLE_RO_DEP_CACHE="${TOOLCHAINS_ROOT}/caches/gradle/gradle-9.8.1"
export ANDROID_USER_HOME="${PROJECT_ROOT}/.cache/android-user"
export ANDROID_AVD_HOME="${PROJECT_ROOT}/.cache/android-avd"
export TMPDIR="${PROJECT_ROOT}/.tmp"
export TMP="${TMPDIR}"
export TEMP="${TMPDIR}"

mkdir -p \
  "${GRADLE_USER_HOME}" \
  "${ANDROID_USER_HOME}" \
  "${ANDROID_AVD_HOME}" \
  "${PROJECT_ROOT}/.cache/java-home" \
  "${TMPDIR}"

export GRADLE_OPTS="-XX:-UsePerfData -Djava.io.tmpdir=${TMPDIR} -Duser.home=${PROJECT_ROOT}/.cache/java-home"
export PATH="${JAVA_HOME}/bin:${GRADLE_HOME}/bin:${ANDROID_HOME}/platform-tools:${PATH}"
