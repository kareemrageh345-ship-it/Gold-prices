#!/usr/bin/env bash
set -euo pipefail
export JAVA_HOME=$HOME/workspace/tools/android/jdk-17.0.21.1+2
export PATH=$JAVA_HOME/bin:$PATH
SDK=$HOME/workspace/tools/android/sdk
BT=$SDK/build-tools/36.0.0
JAR=$SDK/platforms/android-36/android.jar
APP=$HOME/workspace/projects/nabd-al-dahab/android-app/app/src/main
WEB=$HOME/workspace/projects/nabd-al-dahab/web
WORK=${NABD_AAB_WORK:-/tmp/nabd-aab}; rm -rf $WORK; mkdir -p $WORK/gen $WORK/classes $WORK/dex $WORK/assets
cp -r $WEB $WORK/assets/web
$BT/aapt2 compile --dir $APP/res -o $WORK/res.zip
$BT/aapt2 link --proto-format -o $WORK/base.apk -I $JAR --manifest $APP/AndroidManifest.xml --java $WORK/gen -A $WORK/assets $WORK/res.zip
find $APP/java $WORK/gen -name '*.java' > $WORK/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $JAR -d $WORK/classes @$WORK/sources.txt
$BT/d8 --lib $JAR --min-api 24 --output $WORK/dex $(find $WORK/classes -name '*.class')
cd $WORK/dex && zip -q ../base.apk classes.dex && cd $WORK
# bundletool expects module zip: manifest/, dex/, assets/, res/, resources.pb
mkdir -p $WORK/module
cd $WORK && unzip -q -o base.apk -d module_raw && ls module_raw

# تجميع وحدة base وتوقيع AAB بمفتاح صاحب التطبيق
rm -rf $WORK/module; mkdir -p $WORK/module/manifest $WORK/module/dex
cp $WORK/module_raw/AndroidManifest.xml $WORK/module/manifest/
cp $WORK/module_raw/classes.dex $WORK/module/dex/
cp $WORK/module_raw/resources.pb $WORK/module/
cp -r $WORK/module_raw/res $WORK/module/res
cp -r $WORK/module_raw/assets $WORK/module/assets
(cd $WORK/module && zip -qr ../base.zip .)
AAB_OUT="${NABD_AAB_OUT:-$HOME/workspace/your_files/nabd-al-dahab.aab}"
BUNDLETOOL="${BUNDLETOOL:-/tmp/bundletool.jar}"
java -jar "$BUNDLETOOL" build-bundle --modules=$WORK/base.zip --output="$AAB_OUT" --overwrite
SIGN_DIR="${NABD_SIGN_DIR:-$HOME/workspace/private/nabd-al-dahab-signing}"
jarsigner -keystore "$SIGN_DIR/nabd-release.keystore" -storepass:file "$SIGN_DIR/keystore.pass" -keypass:file "$SIGN_DIR/keystore.pass" "$AAB_OUT" nabd-release >/dev/null
jarsigner -verify "$AAB_OUT" | head -2
java -jar "$BUNDLETOOL" validate --bundle="$AAB_OUT" >/dev/null && echo AAB_VALID
ls -lh "$AAB_OUT"
