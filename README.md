# Editor Kode Android

Editor kode native Java untuk Android, tanpa library. Fitur: tab,
highlighting, pohon file, terminal bawaan (Ubuntu via nefroot),
Build APK, dan sistem plugin.

## Syarat

- HP arm64 (arm64-v8a)
- Android 7.0 ke atas (minSdk 24)
- Internet untuk pemasangan Linux pertama kali
- Izin penyimpanan (diminta saat aplikasi dibuka)

## Pasang

1. Unduh editor.apk dari halaman Releases, lalu pasang manual.
2. Buka aplikasi, izinkan akses penyimpanan.
3. Menu tiga titik, pilih "Ubuntu". Ubuntu 24.04 (arm64)
   diunduh dan dipasang otomatis. Butuh ruang kosong dan koneksi.

## Debian

Menu tiga titik, pilih "Debian". Debian 13 (arm64) diunduh sekitar 50 MB
dan dipasang terpisah dari Ubuntu. Tanpa root, jadi tools yang butuh
raw socket tidak berjalan.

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
Kompilasi dan jendela pertama bisa butuh beberapa detik di nefroot.

## Struktur proyek

    app/src/main/java/editor/app/   source Java
    app/src/main/cpp/               ptyexec.c, nefroot.c, nsh.c
    app/src/main/res/               resource
    app/src/main/assets/            aset, template
    app/src/test/java/editor/app/   tes
    tools/                          alat bantu template dan ikon
    build.sh                        build APK

## Build dari source

Build dilakukan di Termux dari folder utama repo:

    pkg install clang openjdk-17 aapt2 apksigner zip
    export ANDROID_JAR=/path/android.jar
    export KS=/path/key.jks
    export KS_PASS=password-keystore
    bash build.sh

Hasilnya `build/editor.apk`. DEX dibuat oleh NefDex, bukan d8.
Jangan pernah meng-commit keystore.

## Catatan

- targetSdk 28, jadi untuk GitHub dan sideload, bukan Play Store.
- Gunakan kunci penandatanganan yang sama di tiap rilis, kalau
  tidak pengguna harus uninstall dulu saat update.
- Terminal Linux dijalankan dengan nefroot, buatan sendiri, tanpa proot.
  Komponen pihak ketiga ada di THIRD_PARTY.md.

## Pasang plugin lewat apt

1. Install APK editor dari halaman Releases.
2. Buka terminal Ubuntu (nefroot) di editor, lalu pasang sertifikat CA
   (wajib sebelum menambah repo HTTPS dari GitHub):

~~~bash
apt update && apt install -y ca-certificates curl
~~~

3. Tambahkan repo apt, lalu pasang paketnya:

~~~bash
mkdir -p /etc/apt/keyrings && curl -fsSL https://raw.githubusercontent.com/zxnef72-boop/ApkEditor1.3.0/main/apt/apkeditor.gpg -o /etc/apt/keyrings/apkeditor.gpg && echo 'deb [signed-by=/etc/apt/keyrings/apkeditor.gpg] https://raw.githubusercontent.com/zxnef72-boop/ApkEditor1.3.0/main/apt ./' > /etc/apt/sources.list.d/apkeditor.list && apt update && apt install -y apkeditor
~~~

4. Di editor: menu > Muat ulang.

Catatan: plugin bawaan dengan nama sama akan ditimpa.
