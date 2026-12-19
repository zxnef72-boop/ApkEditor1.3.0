# Editor Kode Android

Editor kode native Java untuk Android, tanpa library. Fitur: tab,
highlighting, pohon file, terminal bawaan (Ubuntu via proot),
Build APK, dan sistem plugin.

## Syarat

- HP arm64 (arm64-v8a)
- Android 7.0 ke atas (minSdk 24)
- Internet untuk pemasangan Linux pertama kali
- Izin penyimpanan (diminta saat aplikasi dibuka)

## Pasang

1. Unduh editor.apk dari halaman Releases, lalu pasang manual.
2. Buka aplikasi, izinkan akses penyimpanan.
3. Menu tiga titik, pilih "Terminal Linux". Ubuntu 24.04 (arm64)
   diunduh dan dipasang otomatis. Butuh ruang kosong dan koneksi.

## Pasang paket GUI dan plugin

Di terminal Linux aplikasi, jalankan:

    apt update && apt install -y curl
    curl -fsSL https://raw.githubusercontent.com/zxnef72-boop/ApkEditor1.3.0/main/setup.sh -o setup.sh
    bash setup.sh

Lalu di editor: menu tiga titik, pilih "Muat ulang". Plugin
"Jalankan file ini (GUI VNC)" muncul di daftar plugin.

## Menjalankan GUI Python

Buka file .py (tkinter atau pygame), lalu jalankan plugin
"Jalankan file ini (GUI VNC)". Jendela tampil di panel Pratinjau.
Menutup panel menghentikan server otomatis.

## Catatan

- targetSdk 28, jadi untuk GitHub dan sideload, bukan Play Store.
- Gunakan kunci penandatanganan yang sama di tiap rilis, kalau
  tidak pengguna harus uninstall dulu saat update.
- Komponen pihak ketiga: proot (GPL) dan libtalloc (LGPL).
  Tulis lisensi lengkapnya di repo ini.
