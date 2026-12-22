#!/bin/bash
# Fetches everything build.sh needs into .toolchain (JDK, Android build tools, Onyx pen SDK). Nothing is installed outside this folder.
# Downloading the Android tools means accepting their licence: https://developer.android.com/studio/terms
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")"
T=${INK_TOOLCHAIN:-$PWD/.toolchain}; mkdir -p $T/{dl,jdk,bt,platform,onyx,x}
G=https://dl.google.com/android/repository
get() { # url file sum-tool checksum
  echo "$4  $T/dl/$2" | $3 -c --status 2>/dev/null || curl -fL --retry 3 -# -o $T/dl/$2 "$1"
  echo "$4  $T/dl/$2" | $3 -c
}
get 'https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/OpenJDK17U-jdk_x64_linux_hotspot_17.0.21.1_2.tar.gz' jdk.tgz sha256sum 0b0ac5eab6db6abaec68c9913bcddb31321e5da411c45073d520d9c125e6f7b4
get $G/build-tools_r35.0.1_linux.zip bt.zip sha1sum e009a9b188cfeb1d2b4c318ab5cb4f1ddc368861
get $G/platform-35_r02.zip pf.zip sha1sum 0bb560a90a7a2cbd0dd8348224d518b638fe7949
tar xzf $T/dl/jdk.tgz -C $T/jdk --strip-components=1 --exclude='*/legal'   # legal/ is symlinks, which exFAT cannot hold
unzip -qo $T/dl/bt.zip -d $T/bt; unzip -qo $T/dl/pf.zip -d $T/platform
python3 tools/resolve.py $T/onyx; mkdir -p $T/anthropic; python3 tools/resolve.py $T/anthropic com.anthropic:anthropic-java:3.26.0
for f in $T/onyx/*.aar; do n=$(basename $f .aar); mkdir -p $T/x/$n; unzip -qo $f -d $T/x/$n; done
# LuaJIT, for running Yomu here (Debian and Ubuntu only); -x complains about symlinks on exFAT, the files are there
mkdir -p $T/lua/deb; (cd $T/lua/deb; apt-get download luajit libluajit-5.1-2 libluajit-5.1-common; for d in *.deb; do dpkg -x $d .. 2>/dev/null || true; done)
cp $T/lua/usr/lib/*/libluajit-5.1.so.2.1.* $T/lua/libluajit-5.1.so.2; rm -rf $T/lua/deb
rm -rf $T/dl
echo "ready: ./build.sh install"
