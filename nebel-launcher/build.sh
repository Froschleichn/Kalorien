#!/usr/bin/env bash
# Baut build/nebel-launcher.apk ohne Android SDK, nur mit Ubuntu-Paketen:
#   apt-get install aapt dalvik-exchange zipalign apksigner zip openjdk-21-jdk-headless
# Signatur: KEYSTORE (Pfad) und KEYSTORE_PASSWORD. Ohne Angabe wird lokal ein Schluessel erzeugt.
# Fuer Updates ueber eine installierte Version muss es immer derselbe Schluessel sein.
set -euo pipefail
cd "$(dirname "$0")"
VERSION_CODE=1
VERSION_NAME=1.0
FRAMEWORK=13-robolectric-9030017   # neuere Tabellen kann das aapt2 aus Ubuntu nicht lesen
JAR="build/android-$FRAMEWORK.jar"
mkdir -p build
if [ ! -s "$JAR" ]; then
  curl -fL --retry 3 --retry-all-errors -o "$JAR.part" \
    "https://repo1.maven.org/maven2/org/robolectric/android-all/$FRAMEWORK/android-all-$FRAMEWORK.jar"
  mv "$JAR.part" "$JAR"
fi
rm -rf build/gen build/classes
mkdir -p build/gen build/classes

aapt2 compile --dir res -o build/res.zip
aapt2 link -I "$JAR" --manifest AndroidManifest.xml --java build/gen \
  --min-sdk-version 26 --target-sdk-version 35 \
  --version-code $VERSION_CODE --version-name $VERSION_NAME \
  -o build/unsigned.apk build/res.zip
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$JAR" -d build/classes \
  $(find src build/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=build/classes.dex build/classes
(cd build && zip -q unsigned.apk classes.dex)
zipalign -f 4 build/unsigned.apk build/aligned.apk

export KEYSTORE_PASSWORD="${KEYSTORE_PASSWORD:-nebel-lokal}"
KEYSTORE="${KEYSTORE:-build/nebel.keystore}"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storetype PKCS12 -storepass:env KEYSTORE_PASSWORD \
    -alias nebel -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Nebel Launcher"
fi
apksigner sign --ks "$KEYSTORE" --ks-pass env:KEYSTORE_PASSWORD \
  --out build/nebel-launcher.apk build/aligned.apk
apksigner verify build/nebel-launcher.apk
ls -la build/nebel-launcher.apk
