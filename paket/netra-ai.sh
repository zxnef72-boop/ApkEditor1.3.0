#!/bin/sh
# Susun folder paket netra-ai. Pakai: sh paket/netra-ai.sh && bash mkrepo.sh
set -e
VERSI=1.0.0
SRC="$HOME/netra-ai"
cd "$(dirname "$0")/.."
P=paket/netra-ai
LIB=$P/usr/lib/netra-ai

[ -f mkrepo.sh ] || { echo "BATAL: mkrepo.sh tidak ketemu"; exit 1; }
[ -f "$SRC/netra-linux" ] || { echo "BATAL: netra-linux belum di-build"; exit 1; }
# hanya file yang ada di git, supaya config.json (API key) tidak ikut
DAFTAR=$(git -C "$SRC" ls-files)

rm -rf "$P"
mkdir -p "$P/DEBIAN" "$P/usr/bin" "$LIB"
cp "$SRC/netra-linux" "$LIB/netra-ai"

LIBABS="$PWD/$LIB"
printf '%s\n' "$DAFTAR" | while IFS= read -r f; do
  case "$f" in
    templates/*|lua/*|lua-rules/*|tutorials/*|osint-templates/*|plugins/*) ;;
    */*) continue ;;
    *.lua) ;;
    *) continue ;;
  esac
  (cd "$SRC" && cp --parents "$f" "$LIBABS/")
done

cat > "$P/DEBIAN/control" <<ISI
Package: netra-ai
Version: $VERSI
Architecture: arm64
Maintainer: NefZx <zxnef72-boop@users.noreply.github.com>
Depends: ca-certificates
Description: Netra CLI, toolkit terminal dengan AI, plugin Lua, dan builder
ISI
printf '#!/bin/sh\nchmod 755 /usr/lib/netra-ai/netra-ai\n' > "$P/DEBIAN/postinst"
printf '#!/bin/sh\nexec /usr/lib/netra-ai/netra-ai "$@"\n' > "$P/usr/bin/netra-ai"

grep -qx 'paket/netra-ai/usr/lib/' .gitignore 2>/dev/null || echo 'paket/netra-ai/usr/lib/' >> .gitignore
echo "SELESAI: paket netra-ai $VERSI"
