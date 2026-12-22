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

## Menjalankan GUI Java (Swing)

Buka file .java, lalu jalankan plugin "Jalankan file ini (Java Swing VNC)".
Nama kelas utama harus sama dengan nama file dan file tidak boleh memakai
baris package. Plugin "Demo Java Swing (VNC)" berisi contoh form siap pakai.
Kompilasi dan jendela pertama bisa butuh beberapa detik di proot.

## Build dari source

Source ada di folder `app/`. Build dilakukan di Termux:

    pkg install clang openjdk-17 aapt2 d8 apksigner zip
    cd app
    # taruh android.jar (platform 28 atau lebih baru) dan key.jks di folder ini
    export KS_PASS=password-keystore
    bash build.sh

Hasilnya `editor.apk`, juga disalin ke `/sdcard/`. Buat kunci sendiri dengan
`keytool -genkeypair -keystore key.jks -alias key -keyalg RSA -keysize 2048 -validity 10000`.
Jangan pernah meng-commit `key.jks`. Biner proot dan libtalloc di
`app/assets/pd` berasal dari proyek aslinya, lihat THIRD_PARTY.md.

## Catatan

- targetSdk 28, jadi untuk GitHub dan sideload, bukan Play Store.
- Gunakan kunci penandatanganan yang sama di tiap rilis, kalau
  tidak pengguna harus uninstall dulu saat update.
- Komponen pihak ketiga: proot (GPL) dan libtalloc (LGPL).
  Lisensi lengkap ada di THIRD_PARTY.md.

## Pasang plugin lewat apt

1. Install APK editor dari halaman Releases.
2. Buka terminal Ubuntu (proot) di editor, lalu pasang sertifikat CA
   (wajib sebelum menambah repo HTTPS dari GitHub):

~~~bash
apt update && apt install -y ca-certificates
~~~

3. Tambahkan repo apt, lalu pasang paketnya:

~~~bash
echo 'deb [trusted=yes] https://raw.githubusercontent.com/zxnef72-boop/ApkEditor1.3.0/main/apt ./' > /etc/apt/sources.list.d/apkeditor.list && apt update && apt install -y apkeditor
~~~

4. Di editor: menu > Muat ulang.

Catatan: repo apt ini belum ditandatangani GPG, dan plugin bawaan dengan nama sama akan ditimpa.
