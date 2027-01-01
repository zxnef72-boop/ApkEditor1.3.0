#!/usr/bin/env bash
set -e
cd "$(dirname "$0")"
: "${KS_PASS:?set KS_PASS}"
export KS_PASS
KS=${KS:-$HOME/editor/key.jks}
JAR=${ANDROID_JAR:-$HOME/editor/android.jar}
S=app/src/main
T=app/src/test/java/editor/app
O=build
rm -rf $O
mkdir -p $O/obj $O/test $O/lib/arm64-v8a
J=$S/java/editor/app
javac -Xlint:-options -source 8 -target 8 -d $O/test $J/NefDex{,Decoder,Flow,Stack,Transfer,Analyzer,Registers,Ir,Pool,Writer,Desugar}.java $T/NefDexAllTest.java
clang -O2 -o $O/lib/arm64-v8a/libptyexec.so $S/cpp/ptyexec.c
clang -O2 -o $O/lib/arm64-v8a/libnefroot.so $S/cpp/nefroot.c
clang -O2 -o $O/lib/arm64-v8a/libnsh.so $S/cpp/nsh.c
javac -source 8 -target 8 -classpath "$JAR" -d $O/obj $J/*.java
java -cp $O/test editor.app.NefDexAllTest $O/obj $O/classes.dex
aapt2 compile --dir $S/res -o $O/res.zip
aapt2 link -I "$JAR" --manifest $S/AndroidManifest.xml --min-sdk-version 24 --target-sdk-version 28 -A $S/assets -o $O/editor.apk $O/res.zip
(cd $O && zip editor.apk classes.dex lib/arm64-v8a/libptyexec.so lib/arm64-v8a/libnefroot.so lib/arm64-v8a/libnsh.so)
apksigner sign --ks "$KS" --ks-pass env:KS_PASS $O/editor.apk
apksigner verify $O/editor.apk
echo "SELESAI: $O/editor.apk"
