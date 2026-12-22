set -e
: "${KS_PASS:?isi dulu: export KS_PASS=password-keystore}"
cd "$(dirname "$0")"
[ -f android.jar ] || { echo "android.jar belum ada: salin dari Android SDK (platform 28 atau lebih baru)"; exit 1; }
[ -f key.jks ] || { echo "key.jks belum ada: buat dengan keytool -genkeypair"; exit 1; }
command -v clang >/dev/null || { echo "clang belum ada: pkg install clang"; exit 1; }
rm -rf obj classes.dex editor.apk lib
mkdir obj
mkdir -p lib/arm64-v8a
clang -O2 -o lib/arm64-v8a/libptyexec.so ptyexec.c
javac -source 8 -target 8 -classpath android.jar -d obj *.java
d8 --lib android.jar --min-api 24 --output . obj/editor/app/*.class
aapt2 compile --dir res -o res.zip
aapt2 link -I android.jar --manifest AndroidManifest.xml --min-sdk-version 24 --target-sdk-version 28 -A assets -o editor.apk res.zip
zip editor.apk classes.dex lib/arm64-v8a/libptyexec.so
apksigner sign --ks key.jks --ks-pass env:KS_PASS editor.apk
cp editor.apk /sdcard/
echo "SELESAI: /sdcard/editor.apk"
