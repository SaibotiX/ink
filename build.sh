#!/bin/bash
# Builds canvas/ into canvas/build/canvas.apk using only .toolchain (see setup.sh). "./build.sh install" also puts it on the device.
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")"
T=${INK_TOOLCHAIN:-$PWD/.toolchain}; [ -d $T/jdk ] || { echo "run ./setup.sh first"; exit 1; }; export JAVA_HOME=$T/jdk PATH=$T/jdk/bin:$PATH JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$T/tmp -Duser.home=$T/tmp -XX:-UsePerfData"
BT=$T/bt/android-15; AJ=$T/platform/android-35/android.jar; B=canvas/build
mkdir -p $T/tmp $B/classes $B/dex
exec 2> >(grep -v JAVA_TOOL_OPTIONS >&2)
LIBS=$(find $T/x -name classes.jar | grep -vE '/(support-|animated-vector|appcompat|databinding|viewbinding|easyperm|profileinst)'; find $T/onyx -name '*.jar' | grep -vE 'databinding|support-|stdlib-(common|jdk)|coroutines-core-1\.4|annotations-13|listenable')
if [ ! -f $T/libs/classes.dex ]; then
  mkdir -p $T/libs; java -cp $BT/lib/d8.jar com.android.tools.r8.D8 --release --min-api 29 --lib $AJ --output $T/libs $LIBS 2>&1 | grep -vi warning | tail -20
fi
# Claude over the network: Anthropic's SDK is 55 MB, so only what Wire.java uses of it is kept, in a file of its own that the app opens when it needs it.
# Takes two minutes, and only after a change to Wire.java or the SDK
if [ canvas/wire/Wire.java -nt $T/libs/wire.jar ]; then
  echo "shrinking the Anthropic SDK..."; W=$T/tmp/wire; SDK=$(find $T/anthropic -name '*.jar'); rm -rf $W; mkdir -p $W
  javac -encoding UTF-8 -nowarn -source 11 -target 11 -Xlint:-options -cp "$AJ:$(echo $SDK | tr ' ' ':')" -d $W/classes canvas/wire/Wire.java; (cd $W/classes && zip -qr ../in.jar .)
  printf -- '-dontobfuscate\n-dontwarn **\n-keep class ink.canvas.Wire { *; }\n' > $W/keep.pro
  java -Xmx3g -cp $BT/lib/d8.jar com.android.tools.r8.R8 --release --min-api 29 --lib $AJ --pg-conf $W/keep.pro --output $W/wire.jar $W/in.jar $SDK 2> >(grep -v '^Warning: Resource' >&2)
  zip -qd $W/wire.jar 'META-INF/maven/*' 'META-INF/native-image/*' 'META-INF/proguard/*' 'META-INF/com.android.tools/*'; mv $W/wire.jar $T/libs/wire.jar; rm -rf $W
fi
rm -rf $B/classes/* $B/dex/* $B/apk; mkdir -p $B/apk/lib/arm64-v8a $B/apk/assets
cp $T/libs/wire.jar $B/apk/assets/; tar czf $B/apk/assets/project.tgz ink CLAUDE.md README.md tools/render.py canvas/src # what the one in Termux works with, always of the same day as the app
javac -nowarn -source 11 -target 11 -Xlint:-options -cp "$AJ:$(echo $LIBS | tr ' ' ':')" -d $B/classes $(find canvas/src -name '*.java')
java -cp $BT/lib/d8.jar com.android.tools.r8.D8 --release --min-api 29 --lib $AJ $(printf -- '--classpath %s ' $LIBS) --output $B/dex $(find $B/classes -name '*.class')
$BT/aapt2 link -o $B/base.apk -I $AJ --manifest canvas/AndroidManifest.xml $([ -d canvas/assets ] && echo -A canvas/assets)
cp $B/dex/classes.dex $B/apk/classes.dex; i=2; for d in $T/libs/classes*.dex; do cp $d $B/apk/classes$i.dex; i=$((i+1)); done
for so in $T/x/*/jni/arm64-v8a/*.so; do t=$B/apk/lib/arm64-v8a/$(basename $so); if [ ! -f $t ] || [ $(stat -c%s $so) -gt $(stat -c%s $t) ]; then cp $so $t; fi; done
(cd $B/apk && zip -qr ../base.apk .)
$BT/zipalign -f 4 $B/base.apk $B/aligned.apk
[ -f $T/debug.jks ] || keytool -genkeypair -keystore $T/debug.jks -storepass android -keypass android -alias d -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Canvas" 
java -jar $BT/lib/apksigner.jar sign --ks $T/debug.jks --ks-pass pass:android --out $B/canvas.apk $B/aligned.apk
ls -la $B/canvas.apk
if [ "${1:-}" = install ]; then adb ${INK_DEVICE:+-s $INK_DEVICE} install -r $B/canvas.apk; fi
