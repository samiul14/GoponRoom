#!/bin/bash
# Manual APK build for GoponRoom (Gradle daemon loopback is broken on this VM).
# Firebase deps are the resolved set from PushDemo (out-deps/).
set -e
cd ~/workspace/goponroom-app
export JAVA_HOME=~/jdk
export PATH=$JAVA_HOME/bin:~/android-sdk/build-tools/35.0.0:$PATH
BT=~/android-sdk/build-tools/35.0.0
AJAR=~/android-sdk/platforms/android-35/android.jar
APP=app/src/main
WORK=out/apk-work
rm -rf $WORK && mkdir -p $WORK/classes $WORK/dex $WORK/gen $WORK/assets

KS=~/workspace/build/goponroom.keystore
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias goponroom -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass android -keypass android -dname "CN=Samiul GoponRoom, OU=Dev, O=Samiul, L=Dhaka, C=BD"
fi

# google-services.json is parsed at runtime by FirebaseSetup.
cp app/google-services.json $WORK/assets/google-services.json

$BT/aapt2 compile --dir $APP/res -o $WORK/app-res.zip

LIB_R=""
i=0
for d in out-deps/aarx/*/; do
  [ -d "$d/res" ] || continue
  if [ -n "$(find "$d/res" -type f | head -1)" ]; then
    $BT/aapt2 compile --dir "$d/res" -o $WORK/lib-res-$i.zip
    LIB_R="$LIB_R -R $WORK/lib-res-$i.zip"
    i=$((i+1))
  fi
done

EXTRA=""
for aar in out-deps/aar/*.aar; do
  pkg=$(unzip -p "$aar" AndroidManifest.xml | grep -o 'package="[^"]*"' | head -1 | cut -d'"' -f2)
  if [ -n "$pkg" ] && [ "$pkg" != "com.samiul.goponroom" ]; then
    EXTRA="$EXTRA --extra-packages $pkg"
  fi
done

$BT/aapt2 link -o $WORK/base.apk -I "$AJAR" --manifest $APP/AndroidManifest.xml \
  -R $WORK/app-res.zip $LIB_R -A $WORK/assets --auto-add-overlay \
  --java $WORK/gen $EXTRA \
  --version-code 20 --version-name 3.8 --min-sdk-version 26 --target-sdk-version 35

CP="$AJAR"
for j in $(cat out-deps/libjars.txt); do
  case "$j" in *kotlin-stdlib*) continue;; *) CP="$CP:$j";; esac
done

~/jdk/bin/javac -encoding UTF-8 -source 8 -target 8 -cp "$CP" -d $WORK/classes \
  $(find $APP/java -name '*.java') $(find $WORK/gen -name '*.java')
~/kotlin/kotlinc/bin/kotlinc -jvm-target 17 -cp "$CP:$WORK/classes" -d $WORK/classes \
  $(find $APP/java -name '*.kt')

DEX_INPUTS="$(find $WORK/classes -name '*.class') $HOME/kotlin/kotlinc/lib/kotlin-stdlib.jar"
for j in $(cat out-deps/libjars.txt); do
  case "$j" in *kotlin-stdlib*) continue;; *) DEX_INPUTS="$DEX_INPUTS $j";; esac
done
$BT/d8 --lib "$AJAR" --min-api 26 --output $WORK/dex $DEX_INPUTS

cd $WORK && ~/jdk/bin/jar uf base.apk -C dex classes.dex && cd ../..
$BT/zipalign -f 4 $WORK/base.apk $WORK/aligned.apk
$BT/apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out ~/workspace/your_files/GoponRoom.apk $WORK/aligned.apk

echo "=== VERIFY ==="
$BT/apksigner verify --verbose ~/workspace/your_files/GoponRoom.apk
$BT/aapt2 dump badging ~/workspace/your_files/GoponRoom.apk | head -12
ls -l ~/workspace/your_files/GoponRoom.apk
cd ~/workspace && rm -f your_files/GoponRoom-Project.zip && zip -r -q your_files/GoponRoom-Project.zip goponroom-app -x "goponroom-app/out/*" -x "goponroom-app/out-deps/*"
ls -l ~/workspace/your_files/GoponRoom-Project.zip
