# Komponen pihak ketiga

Aplikasi ini menyertakan atau memakai komponen berikut. Kode editor itu sendiri
bukan bagian dari komponen di bawah.

| Komponen | Lisensi | Sumber |
|----------|---------|--------|
| proot | GPL-2.0-or-later | https://github.com/proot-me/proot |
| Debian 13 (trixie) rootfs | Beragam per paket, lihat /usr/share/doc/*/copyright | https://github.com/debuerreotype/docker-debian-artifacts |
| libtalloc | LGPL-3.0-or-later | https://talloc.samba.org |

Teks lisensi lengkap:

- GPL-2.0: https://www.gnu.org/licenses/old-licenses/gpl-2.0.txt
- LGPL-3.0: https://www.gnu.org/licenses/lgpl-3.0.txt

Ubuntu, serta paket apt (python3, xvfb, x11vnc, novnc, websockify, openbox,
JDK) tidak dibundel di APK atau repo ini. Semuanya diunduh pengguna dari
repositori Ubuntu saat menjalankan Terminal Linux dan setup.sh, dan tunduk
pada lisensinya masing-masing.

Terminal Debian dan Ubuntu dijalankan dengan nefroot, buatan sendiri. proot masih disertakan untuk mengekstrak rootfs dan sebagai cadangan.
