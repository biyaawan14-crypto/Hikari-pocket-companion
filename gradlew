#!/usr/bin/env sh
# Minimal gradlew fallback for environments without Gradle wrapper jar.
# Prefer system gradle if wrapper jar is not present.
DIR="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
WRAPPER_JAR="$DIR/gradle/wrapper/gradle-wrapper.jar"
if [ -f "$WRAPPER_JAR" ]; then
  exec java -jar "$WRAPPER_JAR" "$@"
fi
if command -v gradle >/dev/null 2>&1; then
  exec gradle "$@"
fi
echo "Gradle wrapper jar not found and system gradle not installed." >&2
exit 1
