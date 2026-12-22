#!/bin/bash
set -e
cd "$(dirname "$0")"
V=${1:-1.3.0}
T=$(mktemp -d)
mkdir -p "$T/DEBIAN" "$T/usr/share/apkeditor" apt
grep -vE '^apt ' setup.sh > "$T/usr/share/apkeditor/setup.sh"
python3 - "$T/usr/share/apkeditor/setup.sh" << 'PY'
import sys
p = sys.argv[1]
s = open(p, encoding="utf-8").read()
for a, b in (("x11vnc -display", "x11vnc -localhost -display"),
             ("/usr/share/novnc 6080", "/usr/share/novnc 127.0.0.1:6080")):
    assert s.count(a) == 2, "anchor gagal: " + a
    s = s.replace(a, b)
open(p, "w", encoding="utf-8").write(s)
PY
cat > "$T/DEBIAN/control" << CTL
Package: apkeditor
Version: $V
Architecture: all
Maintainer: zxnef72-boop <zxnef72-boop@users.noreply.github.com>
Depends: xvfb, x11vnc, novnc, websockify, python3-tk, python3-pygame, openbox, default-jdk
Description: Plugin dan alat GUI untuk ApkEditor
CTL
cat > "$T/DEBIAN/postinst" << 'POST'
#!/bin/sh
set -e
bash /usr/share/apkeditor/setup.sh
POST
chmod 755 "$T" "$T/DEBIAN" "$T/DEBIAN/postinst"
rm -f apt/*.deb
F=apkeditor_${V}_all.deb
dpkg-deb --root-owner-group -Zxz --build "$T" "apt/$F"
cd apt
{
  dpkg-deb -f "$F"
  echo "Filename: ./$F"
  echo "Size: $(stat -c %s "$F")"
  echo "SHA256: $(sha256sum "$F" | cut -d' ' -f1)"
  echo
} > Packages
{
  echo "Date: $(LC_ALL=C date -Ru)"
  echo "SHA256:"
  echo " $(sha256sum Packages | cut -d' ' -f1) $(stat -c %s Packages) Packages"
} > Release
rm -rf "$T"
echo "SELESAI: apt/$F"
