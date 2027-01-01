#!/bin/bash
set -e
cd "$(dirname "$0")"
KUNCI="ApkEditor Repo"
export GPG_TTY=$(tty || true)

command -v gpg >/dev/null || { echo "BATAL: gpg belum ada (pkg install gnupg)"; exit 1; }
if ! gpg --list-secret-keys "$KUNCI" >/dev/null 2>&1; then
  echo "Membuat kunci GPG, isi passphrase dan jangan sampai lupa"
  gpg --quick-generate-key "$KUNCI <zxnef72-boop@users.noreply.github.com>" ed25519 sign never
fi

mkdir -p apt
for p in paket/*/; do
  [ -f "$p/DEBIAN/control" ] || continue
  T=$(mktemp -d)
  cp -r "$p." "$T/"
  find "$T" -type d -exec chmod 755 {} +
  find "$T" -type f -exec chmod 644 {} +
  for x in usr/bin usr/sbin usr/games; do
    [ -d "$T/$x" ] && find "$T/$x" -type f -exec chmod 755 {} +
  done
  for x in preinst postinst prerm postrm; do
    [ -f "$T/DEBIAN/$x" ] && chmod 755 "$T/DEBIAN/$x"
  done
  N=$(grep '^Package:' "$T/DEBIAN/control" | awk '{print $2}')
  V=$(grep '^Version:' "$T/DEBIAN/control" | awk '{print $2}')
  A=$(grep '^Architecture:' "$T/DEBIAN/control" | awk '{print $2}')
  [ -n "$N" ] && [ -n "$V" ] && [ -n "$A" ] || { echo "BATAL: control tidak lengkap di $p"; exit 1; }
  rm -f apt/"${N}"_*.deb
  dpkg-deb --root-owner-group -Zxz --build "$T" "apt/${N}_${V}_${A}.deb"
  rm -rf "$T"
done

cd apt
: > Packages
for f in *.deb; do
  {
    dpkg-deb -f "$f"
    echo "Filename: ./$f"
    echo "Size: $(stat -c %s "$f")"
    echo "SHA256: $(sha256sum "$f" | cut -d' ' -f1)"
    echo
  } >> Packages
done
gzip -9nkf Packages
{
  echo "Origin: ApkEditor"
  echo "Label: ApkEditor"
  echo "Date: $(LC_ALL=C date -Ru)"
  echo "SHA256:"
  for f in Packages Packages.gz; do
    echo " $(sha256sum $f | cut -d' ' -f1) $(stat -c %s $f) $f"
  done
} > Release
rm -f InRelease Release.gpg
gpg --local-user "$KUNCI" --digest-algo SHA256 --clearsign -o InRelease Release
gpg --local-user "$KUNCI" --digest-algo SHA256 --detach-sign --armor -o Release.gpg Release
gpg --export "$KUNCI" > apkeditor.gpg
echo "SELESAI: $(grep -c '^Package:' Packages) paket di apt/"
