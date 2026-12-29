#!/usr/bin/env bash
# The only way to run Gradle here: tools and caches on drive D, one build at a time, never when memory is short.
# Usage: ./build.sh :app:testDebugUnitTest      PROJECT=/d/tools/work/voice ./build.sh ... builds another copy.
set -euo pipefail
export JAVA_HOME="${JAVA_HOME:-/c/Program Files/Android/Android Studio/jbr}"
export ANDROID_HOME="D:/tools/android-sdk" GRADLE_USER_HOME="D:/tools/gradle-home" ANDROID_USER_HOME="D:/tools/android-home"
export TMP="D:/tools/tmp" TEMP="D:/tools/tmp" JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=D:/tools/tmp"
cd "${PROJECT:-$(dirname "$0")}"

lock=/d/tools/tmp/voice-build.lock
for _ in $(seq 540); do mkdir "$lock" 2>/dev/null && got=1 && break; sleep 1; done
[ -n "${got:-}" ] || { echo "Another build has held $lock for 9 minutes."; exit 75; }
trap 'rmdir "$lock"' EXIT

# Windows' own figure; /proc/meminfo counts unused page file that other programs have already reserved.
free_mb=$(powershell.exe -NoProfile -Command '[int]((Get-CimInstance Win32_OperatingSystem).FreeVirtualMemory/1KB)' | tr -d '\r')
[ "$free_mb" -ge 2500 ] || { echo "Only $free_mb MB of memory can still be used; a build needs 2500. Close something first."; exit 75; }

/d/tools/gradle-9.6.0/bin/gradle --console=plain "$@"
