#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"

if [ ! -f "target/object-detection.jar" ]; then
    echo "Building the app..."
    ./mvnw -q -DskipTests package
fi

exec "${JAVA_HOME:+$JAVA_HOME/bin/}java" \
    --enable-native-access=ALL-UNNAMED \
    -Dfile.encoding=UTF-8 \
    -jar target/object-detection.jar
