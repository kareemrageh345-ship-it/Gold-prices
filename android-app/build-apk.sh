#!/usr/bin/env bash
# بناء APK «نبض الدهب» دون Gradle: aapt2 + javac + d8 + zipalign + apksigner
# يتطلب: JDK 17 وAndroid SDK (platform 34 + build-tools 34) في ~/workspace/tools/android
set -euo pipefail
cd "$(dirname "$0")"

TOOLS="${ANDROID_TOOLS:-$HOME/workspace/tools/android}"
export JAVA_HOME="${JAVA_HOME:-$TOOLS/jdk-17.0.21.1+2}"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_SDK_ROOT:-$TOOLS/sdk}"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
APP=app/src/main
OUT=build
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

# 1) الأصول: نسخة العميل المصدّرة من المساحة نفسها حرفيًا (../web)
# مدمجة جوّه التطبيق: الواجهة والخطوط المحلية والأيقونات الزجاجية.
rm -rf "$APP/assets/web"
mkdir -p "$APP/assets"
cp -r ../web "$APP/assets/web"

# 2) الموارد وR.java
"$BT/aapt2" compile --dir "$APP/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$ANDROID_JAR" \
  --manifest "$APP/AndroidManifest.xml" \
  --java "$OUT/gen" -A "$APP/assets" "$OUT/res.zip"

# 3) ترجمة Java ثم تحويلها Dex
find "$APP/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 \
  -bootclasspath "$ANDROID_JAR" -d "$OUT/classes" @"$OUT/sources.txt"
"$BT/d8" --lib "$ANDROID_JAR" --min-api 24 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

# 4) إدخال Dex، محاذاة، توقيع بمفتاح تطوير محلي (تجريبي، لا يُرفع أبدًا)
cd "$OUT/dex" && zip -q ../unsigned.apk classes.dex && cd ../..
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

KEYSTORE="${KEYSTORE:-$HOME/workspace/projects/nabd-al-dahab/android-app/keystore/dev.keystore}"
mkdir -p "$(dirname "$KEYSTORE")"
if [ ! -f "$KEYSTORE" ]; then
  PASS="$(head -c 24 /dev/urandom | base64 | tr -d '/+=' | head -c 24)"
  printf '%s' "$PASS" > "$(dirname "$KEYSTORE")/dev.pass"
  chmod 600 "$(dirname "$KEYSTORE")/dev.pass"
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KEYSTORE" -alias nabd-dev \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$PASS" -keypass "$PASS" \
    -dname "CN=Nabd Al-Dahab Dev, O=Nabd, C=EG" >/dev/null
fi
PASS="$(cat "$(dirname "$KEYSTORE")/dev.pass")"
mkdir -p "$HOME/workspace/your_files"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-key-alias nabd-dev \
  --ks-pass "pass:$PASS" --key-pass "pass:$PASS" \
  --out "$HOME/workspace/your_files/nabd-al-dahab.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$HOME/workspace/your_files/nabd-al-dahab.apk"
ls -lh "$HOME/workspace/your_files/nabd-al-dahab.apk"
