#!/usr/bin/env bash
# بناء APK «نبض الدهب» دون Gradle: aapt2 + javac + d8 + zipalign + apksigner
# يكتشف JDK وAndroid SDK تلقائيًا (ANDROID_SDK_ROOT / ANDROID_HOME / /opt/android-sdk / ~/workspace/tools/android)
set -euo pipefail
cd "$(dirname "$0")"

TOOLS="${ANDROID_TOOLS:-$HOME/workspace/tools/android}"
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
  export JAVA_HOME
elif [ -x "$TOOLS/jdk-17.0.21.1+2/bin/javac" ]; then
  export JAVA_HOME="$TOOLS/jdk-17.0.21.1+2"
elif command -v javac >/dev/null 2>&1; then
  export JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")"
else
  echo "لم يتم العثور على JDK (javac). اضبط JAVA_HOME أو ثبّت JDK 17/21." >&2
  exit 1
fi
export PATH="$JAVA_HOME/bin:$PATH"

if [ -n "${ANDROID_SDK_ROOT:-}" ] && [ -d "$ANDROID_SDK_ROOT" ]; then
  SDK="$ANDROID_SDK_ROOT"
elif [ -n "${ANDROID_HOME:-}" ] && [ -d "$ANDROID_HOME" ]; then
  SDK="$ANDROID_HOME"
elif [ -d "$TOOLS/sdk" ]; then
  SDK="$TOOLS/sdk"
elif [ -d "/opt/android-sdk" ]; then
  SDK="/opt/android-sdk"
else
  echo "لم يتم العثور على Android SDK. اضبط ANDROID_SDK_ROOT." >&2
  exit 1
fi

BT="$SDK/build-tools/36.0.0"
ANDROID_JAR="$SDK/platforms/android-36/android.jar"
if [ ! -x "$BT/aapt2" ] || [ ! -f "$ANDROID_JAR" ]; then
  echo "مطلوب build-tools;36.0.0 وplatforms;android-36 داخل $SDK" >&2
  exit 1
fi

APP=app/src/main
OUT=build
TMP_ASSETS="$APP/assets/web"
cleanup() {
  rm -rf "$TMP_ASSETS"
}
trap cleanup EXIT

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

# 1) نسخ نسخة الويب مؤقتًا (تُحذف تلقائيًا بعد البناء عبر trap)
rm -rf "$TMP_ASSETS"
mkdir -p "$APP/assets"
cp -r ../web "$TMP_ASSETS"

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

# 4) إدخال Dex والمحاذاة
cd "$OUT/dex" && zip -q ../unsigned.apk classes.dex && cd ../..
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

APK_OUT="${NABD_APK_OUT:-$HOME/workspace/your_files/nabd-al-dahab.apk}"
mkdir -p "$(dirname "$APK_OUT")"

if [ "${NABD_UNSIGNED:-}" = "1" ]; then
  cp "$OUT/aligned.apk" "$APK_OUT"
  echo "تم بناء APK غير موقّع للتحقق: $APK_OUT"
  exit 0
fi

# 5) التوقيع بمفتاح الإصدار الخاص بصاحب التطبيق (خارج المستودع تمامًا)
SIGN_DIR="${NABD_SIGN_DIR:-$HOME/workspace/private/nabd-al-dahab-signing}"
KEYSTORE="$SIGN_DIR/nabd-release.keystore"
mkdir -p "$SIGN_DIR"
chmod 700 "$SIGN_DIR"
if [ ! -f "$KEYSTORE" ] && [ "${NABD_ALLOW_NEW_KEY:-}" != "1" ]; then
  echo "مفتاح التوقيع مش موجود: وقفت بدل ما أولّد مفتاح جديد يكسر التحديثات. لو ده أول بناء فعلًا شغّل NABD_ALLOW_NEW_KEY=1 (أو NABD_UNSIGNED=1 للتحقق فقط)." >&2
  exit 1
fi
if [ ! -f "$KEYSTORE" ]; then
  PASS="$(head -c 36 /dev/urandom | base64 | tr -d '/+=' | head -c 36)"
  printf '%s' "$PASS" > "$SIGN_DIR/keystore.pass"
  chmod 600 "$SIGN_DIR/keystore.pass"
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KEYSTORE" \
    -alias nabd-release -keyalg RSA -keysize 4096 -validity 10000 \
    -storepass "$PASS" -keypass "$PASS" \
    -dname "CN=Karim Rageh, O=Nabd Al-Dahab, C=EG" >/dev/null
  chmod 600 "$KEYSTORE"
fi
PASS="$(cat "$SIGN_DIR/keystore.pass")"
"$BT/apksigner" sign --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --ks "$KEYSTORE" --ks-key-alias nabd-release \
  --ks-pass "pass:$PASS" --key-pass "pass:$PASS" \
  --out "$APK_OUT" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$APK_OUT"
ls -lh "$APK_OUT"
