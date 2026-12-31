#!/usr/bin/env bash
# بناء AAB «نبض الدهب» لرفع Google Play دون Gradle:
# aapt2 (proto-format) + javac + d8 + bundletool + jarsigner
# يكتشف JDK وAndroid SDK تلقائيًا (JAVA_HOME / ANDROID_SDK_ROOT / ANDROID_HOME /
# /opt/android-sdk / ~/workspace/tools/android) وكل المسارات نسبية لمكان السكربت.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
APP="$SCRIPT_DIR/app/src/main"
WEB="$SCRIPT_DIR/../web"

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
JAR="$SDK/platforms/android-36/android.jar"
if [ ! -x "$BT/aapt2" ] || [ ! -f "$JAR" ]; then
  echo "مطلوب build-tools;36.0.0 وplatforms;android-36 داخل $SDK" >&2
  exit 1
fi

BUNDLETOOL="${BUNDLETOOL:-/tmp/bundletool.jar}"
if [ ! -f "$BUNDLETOOL" ]; then
  echo "bundletool مش موجود في $BUNDLETOOL — اضبط BUNDLETOOL على مسار bundletool.jar." >&2
  exit 1
fi

SIGN_DIR="${NABD_SIGN_DIR:-$HOME/workspace/private/nabd-al-dahab-signing}"
if [ ! -f "$SIGN_DIR/nabd-release.keystore" ] || [ ! -f "$SIGN_DIR/keystore.pass" ]; then
  echo "مفتاح التوقيع مش موجود برّه المستودع: وقفت بدل ما أولّد مفتاح جديد يكسر التحديثات." >&2
  exit 1
fi

AAB_OUT="${NABD_AAB_OUT:-$HOME/workspace/your_files/nabd-al-dahab.aab}"
mkdir -p "$(dirname "$AAB_OUT")"

WORK="${NABD_AAB_WORK:-/tmp/nabd-aab}"
case "$WORK" in
  ""|"/"|"$HOME"|"$SCRIPT_DIR"|"$WEB")
    echo "NABD_AAB_WORK غير آمن: $WORK" >&2
    exit 1
    ;;
esac
cleanup() {
  rm -rf "$WORK"
}
trap cleanup EXIT

rm -rf "$WORK"
mkdir -p "$WORK/gen" "$WORK/classes" "$WORK/dex" "$WORK/assets"
cp -r "$WEB" "$WORK/assets/web"
"$BT/aapt2" compile --dir "$APP/res" -o "$WORK/res.zip"
"$BT/aapt2" link --proto-format -o "$WORK/base.apk" -I "$JAR" \
  --manifest "$APP/AndroidManifest.xml" --java "$WORK/gen" \
  -A "$WORK/assets" "$WORK/res.zip"
find "$APP/java" "$WORK/gen" -name '*.java' > "$WORK/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 \
  -bootclasspath "$JAR" -d "$WORK/classes" @"$WORK/sources.txt"
CLASSES=()
while IFS= read -r -d '' class_file; do
  CLASSES+=("$class_file")
done < <(find "$WORK/classes" -name '*.class' -print0)
"$BT/d8" --lib "$JAR" --min-api 24 --output "$WORK/dex" "${CLASSES[@]}"
(cd "$WORK/dex" && zip -q ../base.apk classes.dex)

# bundletool expects module zip: manifest/, dex/, assets/, res/, resources.pb
mkdir -p "$WORK/module_raw"
unzip -q -o "$WORK/base.apk" -d "$WORK/module_raw"
rm -rf "$WORK/module"
mkdir -p "$WORK/module/manifest" "$WORK/module/dex"
cp "$WORK/module_raw/AndroidManifest.xml" "$WORK/module/manifest/"
cp "$WORK/module_raw/classes.dex" "$WORK/module/dex/"
cp "$WORK/module_raw/resources.pb" "$WORK/module/"
cp -r "$WORK/module_raw/res" "$WORK/module/res"
cp -r "$WORK/module_raw/assets" "$WORK/module/assets"
(cd "$WORK/module" && zip -qr ../base.zip .)

# تجميع وتوقيع AAB بمفتاح صاحب التطبيق (خارج المستودع تمامًا)
"$JAVA_HOME/bin/java" -jar "$BUNDLETOOL" build-bundle \
  --modules="$WORK/base.zip" --output="$AAB_OUT" --overwrite
"$JAVA_HOME/bin/jarsigner" -keystore "$SIGN_DIR/nabd-release.keystore" \
  -storepass:file "$SIGN_DIR/keystore.pass" \
  -keypass:file "$SIGN_DIR/keystore.pass" "$AAB_OUT" nabd-release >/dev/null
"$JAVA_HOME/bin/jarsigner" -verify "$AAB_OUT" | head -2
"$JAVA_HOME/bin/java" -jar "$BUNDLETOOL" validate --bundle="$AAB_OUT" >/dev/null \
  && echo AAB_VALID
ls -lh "$AAB_OUT"
