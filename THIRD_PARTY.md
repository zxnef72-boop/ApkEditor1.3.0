# Komponen pihak ketiga

Aplikasi ini menyertakan atau memakai komponen berikut. Kode editor itu sendiri
bukan bagian dari komponen di bawah.

| Komponen | Lisensi | Sumber |
|----------|---------|--------|
| Debian 13 (trixie) rootfs | Beragam per paket, lihat /usr/share/doc/*/copyright | https://github.com/debuerreotype/docker-debian-artifacts |
| adb (Android platform-tools) | Apache-2.0 | paket android-tools Termux, https://github.com/termux/termux-packages |
| Abseil | Apache-2.0 | https://github.com/abseil/abseil-cpp |
| Protocol Buffers, utf8_range | BSD-3-Clause, MIT | https://github.com/protocolbuffers/protobuf |
| Brotli | MIT | https://github.com/google/brotli |
| fmt | MIT | https://github.com/fmtlib/fmt |
| LZ4 (library) | BSD-2-Clause | https://github.com/lz4/lz4 |
| Zstandard | BSD-3-Clause | https://github.com/facebook/zstd |
| zlib | Zlib | https://zlib.net |
| libc++ (LLVM) | Apache-2.0 dengan LLVM exception | https://libcxx.llvm.org |

Biner adb dan library pendukungnya ikut di dalam APK (assets/pd/adb)
dan tidak disimpan di repo ini.

Ubuntu, serta paket apt (python3, xvfb, x11vnc, novnc, websockify, openbox,
JDK) tidak dibundel di APK atau repo ini. Semuanya diunduh pengguna dari
repositori Ubuntu saat menjalankan Terminal Linux dan setup.sh, dan tunduk
pada lisensinya masing-masing.

Terminal Debian dan Ubuntu dijalankan dengan nefroot, buatan sendiri.
