set -e
cd ~/editor
[ -f android.jar ] || cp ~/halo/android.jar .
for t in html blank; do
  rm -rf tpl/obj/$t
  mkdir -p tpl/obj/$t assets/tpl/$t/res/drawable
  javac -source 8 -target 8 -classpath android.jar -d tpl/obj/$t tpl/$t/*.java
  d8 --lib android.jar --min-api 24 --output tpl/obj/$t $(find tpl/obj/$t -name '*.class')
  cp tpl/obj/$t/classes.dex assets/tpl/$t/classes.dex
  cp tpl/$t/AndroidManifest.xml assets/tpl/$t/AndroidManifest.xml
  cp res/drawable/icon.png assets/tpl/$t/res/drawable/icon.png
done
mkdir -p assets/tpl/html/assets
cp tpl/html/index.html assets/tpl/html/assets/index.html
echo "TEMPLATE OK"
