import os, shutil, subprocess, sys

VERSI = '1.0.0'
SRC = os.path.expanduser('~/netra-ai')
BIN = os.path.join(SRC, 'netra-linux')
P = 'paket/netra-ai'
LIB = P + '/usr/lib/netra-ai'

if not os.path.isfile('mkrepo.sh'):
    sys.exit('BATAL: jalankan di folder ~/repo')
if not os.path.isfile(BIN):
    sys.exit('BATAL: netra-linux belum ada di ~/netra-ai')

# hanya file yang ada di git, supaya config.json (API key) tidak ikut
daftar = subprocess.check_output(['git', '-C', SRC, 'ls-files'], text=True).splitlines()
FOLDER = ('templates/', 'lua/', 'lua-rules/', 'tutorials/', 'osint-templates/', 'plugins/')
pilih = [f for f in daftar if f.startswith(FOLDER) or ('/' not in f and f.endswith('.lua'))]

shutil.rmtree(P, ignore_errors=True)
os.makedirs(P + '/DEBIAN')
os.makedirs(P + '/usr/bin')
os.makedirs(LIB)
shutil.copyfile(BIN, LIB + '/netra-ai')
for f in pilih:
    tujuan = os.path.join(LIB, f)
    os.makedirs(os.path.dirname(tujuan), exist_ok=True)
    shutil.copyfile(os.path.join(SRC, f), tujuan)

def tulis(path, isi):
    with open(path, 'w') as h:
        h.write(isi)

tulis(P + '/DEBIAN/control',
      'Package: netra-ai\nVersion: %s\nArchitecture: arm64\n'
      'Maintainer: NefZx <zxnef72-boop@users.noreply.github.com>\n'
      'Depends: ca-certificates\n'
      'Description: Netra CLI, toolkit terminal dengan AI, plugin Lua, dan builder\n' % VERSI)
tulis(P + '/DEBIAN/postinst', '#!/bin/sh\nchmod 755 /usr/lib/netra-ai/netra-ai\n')
tulis(P + '/usr/bin/netra-ai', '#!/bin/sh\nexec /usr/lib/netra-ai/netra-ai "$@"\n')

baris = 'paket/netra-ai/usr/lib/'
lama = open('.gitignore').read() if os.path.exists('.gitignore') else ''
if baris not in lama.splitlines():
    tulis('.gitignore', lama + ('' if lama.endswith('\n') or not lama else '\n') + baris + '\n')
print('SELESAI: paket netra-ai %s, %d file data' % (VERSI, len(pilih)))
