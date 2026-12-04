#!/usr/bin/env bash
# Builds the APK without the Android Gradle Plugin, using aapt2, kotlinc, dx, zipalign and apksigner.
# Normal development should use Android Studio / ./gradlew assembleDebug; this script exists for machines
# that cannot reach Google's Maven repository.
#
#   ANDROID_JAR=/path/to/android-32/android.jar KOTLIN_HOME=/path/to/kotlinc tools/build-offline.sh
#
# Use Kotlin 1.9.x here: the Kotlin 2.x standard library uses invokedynamic lambdas, which only D8
# (part of the Android Gradle Plugin) can rewrite for Android. dx cannot, and the app would crash.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_JAR:?set ANDROID_JAR to platforms/android-32/android.jar}"
: "${KOTLIN_HOME:?set KOTLIN_HOME to the kotlinc folder}"
DX=${DX:-dalvik-exchange}
OUT=build/offline
rm -rf "$OUT"; mkdir -p "$OUT"/{res,gen,classes,dex}
APP=app/src/main
VERSION_NAME=$(grep -o 'versionName = "[^"]*"' app/build.gradle.kts | cut -d'"' -f2)
VERSION_CODE=$(grep -o 'versionCode = [0-9]*' app/build.gradle.kts | grep -o '[0-9]*$')

echo "1/5 resources"
aapt2 compile --dir "$APP/res" -o "$OUT/res/res.zip"
# AGP takes the package from build.gradle.kts (namespace); aapt2 needs it in the manifest
sed 's|<manifest |<manifest package="com.guitarglasses" |' "$APP/AndroidManifest.xml" > "$OUT/AndroidManifest.xml"
aapt2 link -I "$ANDROID_JAR" --manifest "$OUT/AndroidManifest.xml" \
  --min-sdk-version 29 --target-sdk-version 32 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  -A "$APP/assets" --java "$OUT/gen" -o "$OUT/base.apk" "$OUT/res/res.zip" \
  --custom-package com.guitarglasses --auto-add-overlay

echo "2/5 compile"
javac -nowarn --release 8 -cp "$ANDROID_JAR" -d "$OUT/classes" $(find "$OUT/gen" -name '*.java') 2>/dev/null
"$KOTLIN_HOME/bin/kotlinc" -nowarn -jvm-target 1.8 -no-reflect -Xlambdas=class -Xsam-conversions=class -Xstring-concat=inline \
  -cp "$ANDROID_JAR:$OUT/classes" -d "$OUT/classes" $(find "$APP/java" -name '*.kt')

# dx can't desugar invokedynamic (Android has no LambdaMetafactory at runtime): make sure there is none
if find "$OUT/classes" -name '*.class' -exec javap -c -p {} + 2>/dev/null | grep -q invokedynamic; then
  echo "error: invokedynamic found in compiled classes" >&2; exit 1
fi

echo "3/5 dex"
mkdir -p "$OUT/stdlib" && (cd "$OUT/stdlib" && unzip -q -o "$KOTLIN_HOME/lib/kotlin-stdlib.jar" -x 'META-INF/*' && find . -name 'module-info.class' -delete)
"$DX" --dex --min-sdk-version=26 --output="$OUT/dex/classes.dex" "$OUT/classes" "$OUT/stdlib"

echo "4/5 package"
cp "$OUT/base.apk" "$OUT/unaligned.apk"
(cd "$OUT/dex" && zip -q -j ../unaligned.apk classes.dex)
zipalign -f -p 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"

echo "5/5 sign"
KS=${KEYSTORE:-$HOME/.android/guitar-glasses-debug.keystore}
if [ ! -f "$KS" ]; then
  mkdir -p "$(dirname "$KS")"
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias debug \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Guitar Glasses Debug" >/dev/null 2>&1
fi
apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --ks-key-alias debug \
  --out "$OUT/guitar-glasses-$VERSION_NAME.apk" "$OUT/aligned.apk"
apksigner verify "$OUT/guitar-glasses-$VERSION_NAME.apk"
echo "OK -> $OUT/guitar-glasses-$VERSION_NAME.apk"
