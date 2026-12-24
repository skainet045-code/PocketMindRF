#!/usr/bin/env sh
# Bootstrap until CI generates the official Gradle Wrapper JAR and scripts.
set -eu
APP_HOME=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
WRAPPER_JAR="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"
if [ -f "$WRAPPER_JAR" ]; then
  exec java -classpath "$WRAPPER_JAR" org.gradle.wrapper.GradleWrapperMain "$@"
fi
VERSION=8.11.1
GRADLE_HOME="${GRADLE_USER_HOME:-$HOME/.gradle}/pocketmind-bootstrap/gradle-$VERSION"
if [ ! -x "$GRADLE_HOME/bin/gradle" ]; then
  CACHE="${TMPDIR:-/tmp}/pocketmind-gradle-$VERSION.zip"
  mkdir -p "$(dirname "$GRADLE_HOME")"
  curl -fL "https://services.gradle.org/distributions/gradle-$VERSION-bin.zip" -o "$CACHE"
  unzip -q -o "$CACHE" -d "$(dirname "$GRADLE_HOME")"
fi
exec "$GRADLE_HOME/bin/gradle" "$@"
