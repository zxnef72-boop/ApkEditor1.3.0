/* nefroot tahap 1: catat syscall dari sebuah program (arm64 dan x86_64) */
#include <elf.h>
#include <errno.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stddef.h>
#include <sys/ptrace.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/types.h>
#include <sys/uio.h>
#include <sys/user.h>
#include <sys/wait.h>
#include <unistd.h>
#include <fcntl.h>
#include <sys/socket.h>
#include <linux/netlink.h>
#include <limits.h>

static int catat; /* 1 kalau NEFROOT_LOG=1 */
#define CATAT(...) do { if (catat) fprintf(stderr, __VA_ARGS__); } while (0)

#if defined(__aarch64__)
typedef struct user_pt_regs Regs;
#define NOMOR(r) ((long) (r).regs[8])
#define ARG2(r) ((r).regs[1])
#define HASIL(r) ((r).regs[0])
#define SP(r) ((r).sp)
#define ARG1(r) ((r).regs[0])
#define ARG3(r) ((r).regs[2])
#define ARG4(r) ((r).regs[3])
#elif defined(__x86_64__)
typedef struct user_regs_struct Regs;
#define NOMOR(r) ((long) (r).orig_rax)
#define ARG2(r) ((r).rsi)
#define HASIL(r) ((r).rax)
#define SP(r) ((r).rsp)
#define ARG1(r) ((r).rdi)
#define ARG3(r) ((r).rdx)
#define ARG4(r) ((r).r10)
#else
#error "arsitektur belum didukung"
#endif

static const char *nama(long n) {
    switch (n) {
        case SYS_openat: return "openat";
        case SYS_close: return "close";
        case SYS_read: return "read";
        case SYS_write: return "write";
        case SYS_execve: return "execve";
        case SYS_getuid: return "getuid";
        case SYS_geteuid: return "geteuid";
        case SYS_mmap: return "mmap";
        case SYS_exit_group: return "exit_group";
        default: return "?";
    }
}

/* salin string dari memori program yang diawasi */
static void baca_teks(pid_t pid, unsigned long alamat, char *buf, size_t maks) {
    size_t i = 0;
    while (i + 1 < maks) {
        errno = 0;
        long kata = ptrace(PTRACE_PEEKDATA, pid, (void *) (alamat + i), NULL);
        if (errno) break;
        const char *c = (const char *) &kata;
        for (size_t j = 0; j < sizeof kata && i + 1 < maks; j++, i++) {
            buf[i] = c[j];
            if (!c[j]) return;
        }
    }
    buf[i] = 0;
}

struct proses { pid_t pid; int masuk, baru; long terakhir; int diganti; unsigned long asli, asli2; int nm, idx[2]; unsigned long simpan[2]; unsigned long a[5]; };
static struct proses tabel[256];

static struct proses *cari(pid_t pid) {
    struct proses *kosong = NULL;
    for (int i = 0; i < 256; i++) {
        if (tabel[i].pid == pid) return &tabel[i];
        if (!tabel[i].pid && !kosong) kosong = &tabel[i];
    }
    if (kosong) *kosong = (struct proses) {pid, 1, 1, -1};
    return kosong;
}

/* syscall yang jalurnya ada di argumen pertama */
static int jalur_di_arg1(long n) {
    return n == SYS_chdir || n == SYS_execve;
}

/* benar kalau jalur sama dengan awalan atau berada di dalamnya */
static int di_bawah(const char *jalur, const char *awalan) {
    size_t n = strlen(awalan);
    return !strncmp(jalur, awalan, n) && (!jalur[n] || jalur[n] == '/');
}

/* penyimpanan HP, disambungkan seperti -b /sdcard di proot */
static int penyimpanan(const char *j) {
    return di_bawah(j, "/sdcard") || di_bawah(j, "/storage");
}

static int sistem(const char *j) {
    return di_bawah(j, "/dev") || di_bawah(j, "/proc") || di_bawah(j, "/sys") || penyimpanan(j);
}

/* urai symlink per komponen di dalam rootfs; hasil berupa jalur tamu di tamu[512] */
static int urai(pid_t pid, const char *akar, int dirfd, const char *jalur, int ikuti,
                char *tamu, int *lompat) {
    char sisa[1024], baru[1024], hasil[512] = "", calon[512], hp[1536], t[512];
    int hitung = 0, n;
    *lompat = 0;
    if (jalur[0] == '/') {
        n = snprintf(sisa, sizeof sisa, "%s", di_bawah(jalur, akar) ? jalur + strlen(akar) : jalur);
    } else {
        char tautan[64], dasar[PATH_MAX], nyata[PATH_MAX];
        if (dirfd == AT_FDCWD) snprintf(tautan, sizeof tautan, "/proc/%d/cwd", pid);
        else snprintf(tautan, sizeof tautan, "/proc/%d/fd/%d", pid, dirfd);
        ssize_t d = readlink(tautan, dasar, sizeof dasar - 1);
        if (d < 0 || !realpath(akar, nyata)) return -1;
        dasar[d] = 0;
        if (!di_bawah(dasar, nyata)) return sistem(dasar) ? -1 : -3;
        n = snprintf(sisa, sizeof sisa, "%s/%s", dasar + strlen(nyata), jalur);
    }
    if (n < 0 || (size_t) n >= sizeof sisa) return -1;

    char *s = sisa;
    for (;;) {
        while (*s == '/') s++;
        if (!*s) break;
        size_t p = strcspn(s, "/");
        char *lanjut = s + p;
        if (!sistem(hasil) || penyimpanan(hasil)) {
            if (p == 1 && s[0] == '.') { s = lanjut; continue; }
            if (p == 2 && s[0] == '.' && s[1] == '.') {
                char *g = strrchr(hasil, '/');
                if (g) *g = 0;
                else *lompat = 1;
                s = lanjut;
                continue;
            }
        }
        n = snprintf(calon, sizeof calon, "%s/%.*s", hasil, (int) p, s);
        if (n < 0 || (size_t) n >= sizeof calon) return -1;
        if (!sistem(calon) && (*lanjut || ikuti)) {
            snprintf(hp, sizeof hp, "%s%s", akar, calon);
            ssize_t m = readlink(hp, t, sizeof t - 1);
            if (m >= 0) {
                t[m] = 0;
                if (++hitung > 40) return -1;
                /* target sudah berupa jalur asli di dalam rootfs: buang awalan akarnya */
                if (di_bawah(t, akar)) memmove(t, t + strlen(akar), strlen(t + strlen(akar)) + 1);
                if (t[0] == '/') { hasil[0] = 0; *lompat = 1; }
                n = snprintf(baru, sizeof baru, "%s%s", t, lanjut);
                if (n < 0 || (size_t) n >= sizeof baru) return -1;
                strcpy(sisa, baru);
                s = sisa;
                continue;
            }
        }
        strcpy(hasil, calon);
        s = lanjut;
    }
    size_t akhir = strlen(jalur);
    const char *garis = akhir > 1 && jalur[akhir - 1] == '/' && hasil[0] ? "/" : "";
    n = snprintf(tamu, 512, "%s%s", hasil[0] ? hasil : "/", garis);
    return n < 0 || n >= 512 ? -1 : 0;
}

/* apakah symlink di ujung jalur harus diikuti */
static int perlu_ikuti(Regs *r) {
    long n = NOMOR(*r);
    if (n == SYS_readlinkat) return 0;
    if (n == SYS_openat)
        return !(ARG3(*r) & O_NOFOLLOW) && (ARG3(*r) & (O_CREAT | O_EXCL)) != (O_CREAT | O_EXCL);
    if (n == SYS_newfstatat) return !(ARG4(*r) & AT_SYMLINK_NOFOLLOW);
#ifdef SYS_statx
    if (n == SYS_statx) return !(ARG3(*r) & AT_SYMLINK_NOFOLLOW);
#endif
#ifdef SYS_faccessat2
    if (n == SYS_faccessat2) return !(ARG4(*r) & AT_SYMLINK_NOFOLLOW);
#endif
    return 1;
}

/* 0 biarkan, 1 pakai jalur di keluar, -1 tidak bisa diterjemahkan dengan aman */
static int terjemah(pid_t pid, const char *akar, int dirfd, const char *jalur, int ikuti,
                    char *keluar, size_t maks) {
    char tamu[512];
    int lompat, mutlak = jalur[0] == '/';
    if (!*jalur || (mutlak && di_bawah(jalur, akar))) return 0;
    int h = urai(pid, akar, dirfd, jalur, ikuti, tamu, &lompat);
    if (h == -3) return -1;
    if (h != 0) return mutlak && !sistem(jalur) ? -1 : 0;
    if (!mutlak && !lompat) return 0;
    if (mutlak && sistem(tamu) && !strcmp(tamu, jalur)) return 0;
    int n = snprintf(keluar, maks, "%s%s", sistem(tamu) ? "" : akar, tamu);
    return n < 0 || (size_t) n >= maks ? -1 : 1;
}

/* kalau jalur diawali NEFROOT_DARI, ganti awalannya dengan NEFROOT_KE */
static void belokkan(pid_t pid, struct proses *p, Regs *r, struct iovec *io, const char *jalur) {
    const char *akar = getenv("NEFROOT_ROOT");
    const char *dari = getenv("NEFROOT_DARI"), *ke = getenv("NEFROOT_KE");
    size_t n = 0;
    const char *tuju = jalur;
    char tamu[1024];
    if (strlen(jalur) >= 511) return;
    if (akar && *akar) {
        /* semua jalur masuk ke rootfs, kecuali milik sistem */
        int dirfd = jalur_di_arg1(NOMOR(*r)) ? AT_FDCWD : (int) ARG1(*r);
        int t = terjemah(pid, akar, dirfd, jalur, perlu_ikuti(r), tamu, sizeof tamu);
        if (t == 0) return;
        if (t < 0 && jalur[0] != '/') {
            /* di luar rootfs: baca dibiarkan, buka untuk tulis ditolak */
            if (NOMOR(*r) == SYS_openat && (ARG3(*r) & (O_ACCMODE | O_CREAT | O_TRUNC))) {
                p->asli = ARG2(*r);
                ARG2(*r) = 0;
                if (ptrace(PTRACE_SETREGSET, pid, (void *) NT_PRSTATUS, io) == 0) p->diganti = 1;
            }
            return;
        }
        if (t < 0) snprintf(tamu, sizeof tamu, "%s%s", akar, jalur);
        ke = "";
        tuju = tamu;
    } else {
        if (!dari || !*dari || !ke || !di_bawah(jalur, dari)) return;
        n = strlen(dari);
    }

    long kata[128] = {0};
    int panjang = snprintf((char *) kata, sizeof kata, "%s%s", ke, tuju + n);
    if (panjang < 0 || (size_t) panjang >= sizeof kata) return;

    /* tulis jalur baru di bawah stack program */
    unsigned long alamat = (SP(*r) - 256 - sizeof kata) & ~15UL;
    for (size_t i = 0; i <= (size_t) panjang / sizeof(long); i++)
        if (ptrace(PTRACE_POKEDATA, pid, (void *) (alamat + i * sizeof(long)), (void *) kata[i]) < 0) return;

    /* chdir menaruh jalur di argumen pertama, yang lain di argumen kedua */
    int satu = jalur_di_arg1(NOMOR(*r));
    __typeof__(&ARG2(*r)) arg = satu ? &ARG1(*r) : &ARG2(*r);
    p->asli = *arg;
    *arg = alamat;
    if (ptrace(PTRACE_SETREGSET, pid, (void *) NT_PRSTATUS, io) == 0) {
        p->diganti = satu ? 2 : 1;
        CATAT("%d belok %s -> %s\n", pid, jalur, (char *) kata);
    }
}

/* syscall yang jalurnya ada di argumen kedua */
static int jalur_di_arg2(long n) {
    if (n == SYS_openat || n == SYS_faccessat || n == SYS_newfstatat ||
        n == SYS_readlinkat) return 1;
#ifdef SYS_statx
    if (n == SYS_statx) return 1;
#endif
#ifdef SYS_faccessat2
    if (n == SYS_faccessat2) return 1;
#endif
    return 0;
}

/* cari berkas di rootfs; symlink diurai di dalam rootfs */
static int cari_di_rootfs(pid_t pid, const char *akar, char *jalur, char *hp, size_t maks) {
    char tamu[512];
    int lompat;
    if (urai(pid, akar, AT_FDCWD, jalur, 1, tamu, &lompat) != 0) return 0;
    if (jalur[0] == '/' || lompat) strcpy(jalur, tamu);
    if (jalur[0] != '/') snprintf(hp, maks, "/proc/%d/cwd/%s", pid, jalur);
    else snprintf(hp, maks, "%s%s", sistem(jalur) ? "" : akar, jalur);
    return access(hp, F_OK) == 0;
}

/* syscall tulis dan xattr: nomor, argumen dirfd (-1 tanpa), argumen jalur,
   mode ikuti (0 tidak, 1 ya, 2 kecuali NOFOLLOW, 3 hanya FOLLOW), argumen flag */
struct op { long nr; int dfd, jalur, mode, flag; };
static const struct op daftar_tulis[] = {
    {SYS_mkdirat, 0, 1, 0, 0}, {SYS_mknodat, 0, 1, 0, 0}, {SYS_unlinkat, 0, 1, 0, 0},
    {SYS_symlinkat, 1, 2, 0, 0},
#ifdef SYS_renameat
    {SYS_renameat, 0, 1, 0, 0}, {SYS_renameat, 2, 3, 0, 0},
#endif
    {SYS_renameat2, 0, 1, 0, 0}, {SYS_renameat2, 2, 3, 0, 0},
    {SYS_linkat, 0, 1, 3, 4}, {SYS_linkat, 2, 3, 0, 0},
    {SYS_fchmodat, 0, 1, 1, 0},
#ifdef SYS_fchmodat2
    {SYS_fchmodat2, 0, 1, 2, 3},
#endif
    {SYS_fchownat, 0, 1, 2, 4}, {SYS_utimensat, 0, 1, 2, 3},
    {SYS_truncate, -1, 0, 1, 0}, {SYS_statfs, -1, 0, 1, 0},
    {SYS_setxattr, -1, 0, 1, 0}, {SYS_getxattr, -1, 0, 1, 0},
    {SYS_listxattr, -1, 0, 1, 0}, {SYS_removexattr, -1, 0, 1, 0},
    {SYS_lsetxattr, -1, 0, 0, 0}, {SYS_lgetxattr, -1, 0, 0, 0},
    {SYS_llistxattr, -1, 0, 0, 0}, {SYS_lremovexattr, -1, 0, 0, 0},
#ifdef SYS_mkdir
    {SYS_mkdir, -1, 0, 0, 0}, {SYS_rmdir, -1, 0, 0, 0}, {SYS_unlink, -1, 0, 0, 0},
    {SYS_rename, -1, 0, 0, 0}, {SYS_rename, -1, 1, 0, 0},
    {SYS_link, -1, 0, 0, 0}, {SYS_link, -1, 1, 0, 0}, {SYS_symlink, -1, 1, 0, 0},
    {SYS_chmod, -1, 0, 1, 0}, {SYS_chown, -1, 0, 1, 0}, {SYS_lchown, -1, 0, 0, 0},
#endif
};

static unsigned long long *argumen(Regs *r, int i) {
#if defined(__aarch64__)
    return (unsigned long long *) &r->regs[i];
#else
    unsigned long long *a[6] = {&r->rdi, &r->rsi, &r->rdx, &r->r10, &r->r8, &r->r9};
    return a[i];
#endif
}

static int belok_tulis(pid_t pid, struct proses *p, Regs *r, struct iovec *io, long nr) {
    const char *akar = getenv("NEFROOT_ROOT");
    if (!akar || !*akar) return 0;
    int ada = 0;
    p->nm = 0;
    for (size_t k = 0; k < sizeof daftar_tulis / sizeof *daftar_tulis; k++) {
        const struct op *o = &daftar_tulis[k];
        if (o->nr != nr) continue;
        ada = 1;
        unsigned long long *reg = argumen(r, o->jalur);
        if (!*reg) continue;
        char jalur[512];
        baca_teks(pid, *reg, jalur, sizeof jalur);
        int ikuti = o->mode == 1;
        if (o->mode == 2) ikuti = !(*argumen(r, o->flag) & AT_SYMLINK_NOFOLLOW);
        if (o->mode == 3) ikuti = !!(*argumen(r, o->flag) & AT_SYMLINK_FOLLOW);
        int dirfd = o->dfd < 0 ? AT_FDCWD : (int) *argumen(r, o->dfd);

        long kata[128] = {0};
        int t = strlen(jalur) >= 511 ? -1 :
                terjemah(pid, akar, dirfd, jalur, ikuti, (char *) kata, sizeof kata);
        if (t == 0) continue;

        /* gagal aman: penunjuk 0 membuat syscall ditolak, bukan mengenai berkas luar */
        unsigned long baru = 0;
        if (t == 1) {
            baru = (SP(*r) - 256 - (p->nm + 1) * sizeof kata) & ~15UL;
            for (size_t i = 0; i <= strlen((char *) kata) / sizeof(long); i++)
                if (ptrace(PTRACE_POKEDATA, pid, (void *) (baru + i * sizeof(long)), (void *) kata[i]) < 0) {
                    baru = 0;
                    break;
                }
        }
        p->idx[p->nm] = o->jalur;
        p->simpan[p->nm] = *reg;
        p->nm++;
        *reg = baru;
        CATAT("%d belok %s -> %s\n", pid, jalur, baru ? (char *) kata : "(ditolak)");
    }
    if (p->nm) {
        if (ptrace(PTRACE_SETREGSET, pid, (void *) NT_PRSTATUS, io) == 0) p->diganti = 4;
        else perror("setregset");
    }
    return ada;
}

/* kembalikan argumen setelah syscall; di arm64 argumen 0 sudah berisi hasil */
static void pulihkan(struct proses *p, Regs *r) {
    for (int i = 0; i < p->nm; i++) {
#ifdef __aarch64__
        if (p->idx[i] == 0) continue;
#endif
        *argumen(r, p->idx[i]) = p->simpan[i];
    }
}

/* baca PT_INTERP (program ELF) atau baris #! (skrip); hasil: 0 bukan, 1 ELF, 2 skrip */
static int periksa_berkas(const char *hp, char *interp, size_t maks, char *arg, size_t maks_arg) {
    int fd = open(hp, O_RDONLY), jenis = 0;
    if (fd < 0) return 0;
    char kepala[256] = {0};
    ssize_t baca = read(fd, kepala, sizeof kepala - 1);
    if (baca > 2 && kepala[0] == '#' && kepala[1] == '!') {
        char a[256] = {0}, b[256] = {0};
        kepala[strcspn(kepala, "\n")] = 0;
        if (sscanf(kepala + 2, " %255s %255[^\n]", a, b) >= 1) {
            snprintf(interp, maks, "%s", a);
            snprintf(arg, maks_arg, "%s", b);
            jenis = 2;
        }
    } else if (baca >= (ssize_t) sizeof(Elf64_Ehdr) && !memcmp(kepala, ELFMAG, SELFMAG)) {
        Elf64_Ehdr *e = (Elf64_Ehdr *) kepala;
        for (int i = 0; i < e->e_phnum; i++) {
            Elf64_Phdr ph;
            if (pread(fd, &ph, sizeof ph, e->e_phoff + i * sizeof ph) != sizeof ph) break;
            if (ph.p_type == PT_INTERP && ph.p_filesz < maks) {
                if (pread(fd, interp, ph.p_filesz, ph.p_offset) == (ssize_t) ph.p_filesz) {
                    interp[ph.p_filesz] = 0;
                    jenis = 1;
                }
                break;
            }
        }
    }
    close(fd);
    return jenis;
}

#define MAKS_ARG 500

/* execve program dinamis di rootfs: jalankan loader rootfs dengan program sebagai argumen */
static int lewat_loader(pid_t pid, struct proses *p, Regs *r, struct iovec *io, const char *asal) {
    const char *akar = getenv("NEFROOT_ROOT");
    if (!akar || !*akar || di_bawah(asal, "/proc") || di_bawah(asal, "/dev")) return 0;

    char prog[512], hp[1024], interp[512], opsi[256] = "", loader[1024];
    snprintf(prog, sizeof prog, "%s", asal);
    if (!cari_di_rootfs(pid, akar, prog, hp, sizeof hp)) return 0;
    int jenis = periksa_berkas(hp, interp, sizeof interp, opsi, sizeof opsi);
    if (!jenis) return 0;

    char skrip[512] = "", nama_interp[512] = "";
    if (jenis == 2) {
        /* skrip: yang dijalankan adalah interpreternya */
        snprintf(skrip, sizeof skrip, "%s", asal);
        snprintf(nama_interp, sizeof nama_interp, "%s", interp);
        snprintf(prog, sizeof prog, "%s", interp);
        char tanda[256];
        if (!cari_di_rootfs(pid, akar, prog, hp, sizeof hp)) return 0;
        if (periksa_berkas(hp, interp, sizeof interp, tanda, sizeof tanda) != 1) return 0;
    }
    char ld[512];
    snprintf(ld, sizeof ld, "%s", interp);
    if (!cari_di_rootfs(pid, akar, ld, loader, sizeof loader)) return 0;

    unsigned long lama[MAKS_ARG];
    int jumlah = 0;
    for (;;) {
        errno = 0;
        long v = ptrace(PTRACE_PEEKDATA, pid, (void *) (ARG2(*r) + jumlah * sizeof(long)), NULL);
        if (errno) return 0;
        if (!v) break;
        if (jumlah >= MAKS_ARG - 1) return 0;
        lama[jumlah++] = v;
    }

    /* susun argv baru: loader --argv0 nama program [opsi] [skrip] sisa argumen */
    const char *teks[6];
    int nt = 0;
    teks[nt++] = loader;
    teks[nt++] = "--argv0";
    int i_nama = nt;
    teks[nt++] = jenis == 2 ? nama_interp : NULL;
    teks[nt++] = prog;
    if (jenis == 2 && opsi[0]) teks[nt++] = opsi;
    if (jenis == 2) teks[nt++] = skrip;

    static long kata[MAKS_ARG + 1024];
    memset(kata, 0, sizeof kata);
    int n_ptr = nt + (jumlah > 1 ? jumlah - 1 : 0) + 1;
    size_t ukuran = n_ptr * sizeof(long) + 4096;
    if (ukuran > sizeof kata) return 0;
    unsigned long alamat = (SP(*r) - 512 - ukuran) & ~15UL;

    char *isi = (char *) (kata + n_ptr);
    size_t pakai = 0;
    for (int i = 0; i < nt; i++) {
        if (i == i_nama && jenis == 1 && jumlah > 0) { kata[i] = lama[0]; continue; }
        const char *t = teks[i] ? teks[i] : prog;
        size_t n = strlen(t) + 1;
        if (pakai + n > 4096) return 0;
        memcpy(isi + pakai, t, n);
        kata[i] = alamat + n_ptr * sizeof(long) + pakai;
        pakai += n;
    }
    for (int i = 1; i < jumlah; i++) kata[nt + i - 1] = lama[i];

    size_t total = (n_ptr * sizeof(long) + pakai + sizeof(long) - 1) / sizeof(long);
    for (size_t i = 0; i < total; i++)
        if (ptrace(PTRACE_POKEDATA, pid, (void *) (alamat + i * sizeof(long)), (void *) kata[i]) < 0) return 0;

    p->asli = ARG2(*r);
    p->asli2 = ARG1(*r);
    ARG1(*r) = kata[0];
    ARG2(*r) = alamat;
    if (ptrace(PTRACE_SETREGSET, pid, (void *) NT_PRSTATUS, io) != 0) return 0;
    p->diganti = 3;
    CATAT("%d loader %s\n", pid, prog);
    return 1;
}

/* setelah getcwd: ganti jalur asli HP dengan jalur di dalam rootfs */
static void betulkan_getcwd(pid_t pid, struct proses *p, Regs *r, struct iovec *io) {
    const char *akar = getenv("NEFROOT_ROOT");
    long hasil = (long) HASIL(*r);
    if (!akar || !*akar || (hasil < 0 && hasil != -ERANGE)) return;
    char tautan[64], asli[PATH_MAX];
    snprintf(tautan, sizeof tautan, "/proc/%d/cwd", pid);
    ssize_t n = readlink(tautan, asli, sizeof asli - 1);
    if (n < 0) return;
    asli[n] = 0;
    if (!di_bawah(asli, akar)) return;
    const char *tamu = asli[strlen(akar)] ? asli + strlen(akar) : "/";
    size_t panjang = strlen(tamu) + 1;
    if (panjang > p->asli2) {
        HASIL(*r) = -ERANGE;
    } else {
        for (size_t i = 0; i < panjang; i += sizeof(long)) {
            void *alamat = (void *) (p->asli + i);
            size_t sisa = panjang - i < sizeof(long) ? panjang - i : sizeof(long);
            long kata = 0;
            if (sisa < sizeof(long)) {
                errno = 0;
                kata = ptrace(PTRACE_PEEKDATA, pid, alamat, NULL);
                if (errno) return;
            }
            memcpy(&kata, tamu + i, sisa);
            if (ptrace(PTRACE_POKEDATA, pid, alamat, (void *) kata) < 0) return;
        }
        HASIL(*r) = panjang;
    }
    ptrace(PTRACE_SETREGSET, pid, (void *) NT_PRSTATUS, io);
}

/* syscall ganti identitas atau pemilik yang dipalsukan berhasil */
static int ganti_identitas(long n) {
    return n == SYS_setuid || n == SYS_setgid || n == SYS_setreuid || n == SYS_setregid ||
           n == SYS_setresuid || n == SYS_setresgid || n == SYS_setgroups;
}

static int ganti_pemilik(long n) {
#ifdef SYS_chown
    if (n == SYS_chown || n == SYS_lchown) return 1;
#endif
    return n == SYS_fchown || n == SYS_fchownat;
}

/* tulis 4 byte ke program; alamatnya kelipatan 4 */
static void tulis32(pid_t pid, unsigned long alamat, unsigned int nilai) {
    unsigned long dasar = alamat & ~7UL;
    errno = 0;
    long kata = ptrace(PTRACE_PEEKDATA, pid, (void *) dasar, NULL);
    if (errno) return;
    memcpy((char *) &kata + (alamat - dasar), &nilai, sizeof nilai);
    ptrace(PTRACE_POKEDATA, pid, (void *) dasar, (void *) kata);
}

/* pemilik asli (user aplikasi) tampil sebagai root */
static void jadikan_root(pid_t pid, unsigned long alamat, unsigned int asli) {
    unsigned long dasar = alamat & ~7UL;
    unsigned int nilai;
    errno = 0;
    long kata = ptrace(PTRACE_PEEKDATA, pid, (void *) dasar, NULL);
    if (errno) return;
    memcpy(&nilai, (char *) &kata + (alamat - dasar), sizeof nilai);
    if (nilai == asli) tulis32(pid, alamat, 0);
}

/* hard link tiruan: program seperti groupadd mengecek nlink == 2 */
struct kembar { dev_t dev; ino_t ino, ino_lain; char lain[PATH_MAX]; };
static struct kembar daftar_kembar[64];
static unsigned int nomor_kembar;

static void isi_kembar(const struct stat *diri, const struct stat *lain, const char *jalur_lain) {
    struct kembar *x = &daftar_kembar[nomor_kembar++ % 64];
    x->dev = diri->st_dev;
    x->ino = diri->st_ino;
    x->ino_lain = lain->st_ino;
    strcpy(x->lain, jalur_lain);
}

static void catat_kembar(const char *lama, const char *baru) {
    char a[PATH_MAX], b[PATH_MAX];
    struct stat sa, sb;
    if (lstat(lama, &sa) || !S_ISREG(sa.st_mode)) return;
    if (!realpath(lama, a) || !realpath(baru, b) || lstat(b, &sb)) return;
    isi_kembar(&sa, &sb, b);
    isi_kembar(&sb, &sa, a);
}

static void betulkan_nlink(pid_t pid, unsigned long buf) {
    struct stat s, l;
    long kata[(sizeof s + sizeof(long) - 1) / sizeof(long)];
    for (size_t i = 0; i < sizeof kata / sizeof *kata; i++) {
        errno = 0;
        kata[i] = ptrace(PTRACE_PEEKDATA, pid, (void *) (buf + i * sizeof(long)), NULL);
        if (errno) return;
    }
    memcpy(&s, kata, sizeof s);
    if (!S_ISREG(s.st_mode)) return;
    for (int i = 0; i < 64; i++) {
        struct kembar *x = &daftar_kembar[i];
        if (x->ino && x->ino == s.st_ino && x->dev == s.st_dev &&
            !lstat(x->lain, &l) && l.st_ino == x->ino_lain) {
            tulis32(pid, buf + offsetof(struct stat, st_nlink), 2);
            return;
        }
    }
}

static void palsukan(pid_t pid, struct proses *p, Regs *r, struct iovec *io) {
    long n = p->terakhir, hasil = (long) HASIL(*r);
    unsigned long buf = 0;
    size_t di_uid = offsetof(struct stat, st_uid), di_gid = offsetof(struct stat, st_gid);

    if (n == SYS_getgid || n == SYS_getegid || ganti_identitas(n) ||
        (ganti_pemilik(n) && hasil == -EPERM)) {
        HASIL(*r) = 0;
        ptrace(PTRACE_SETREGSET, pid, (void *) NT_PRSTATUS, io);
        return;
    }
    /* ukuran 1 ditolak kernel kalau grup aslinya lebih banyak, tetap dipalsukan */
    if (n == SYS_getgroups && (hasil >= 0 || (hasil == -EINVAL && (int) p->a[0] > 0))) {
        /* satu grup saja: root */
        if (p->a[0]) tulis32(pid, p->a[1], 0);
        HASIL(*r) = 1;
        ptrace(PTRACE_SETREGSET, pid, (void *) NT_PRSTATUS, io);
        return;
    }
    if (hasil != 0) return;
    if (n == SYS_getresuid || n == SYS_getresgid) {
        for (int i = 0; i < 3; i++) tulis32(pid, p->a[i], 0);
        return;
    }
    if (n == SYS_fstat) buf = p->a[1];
    if (n == SYS_newfstatat) buf = p->a[2];
#ifdef SYS_statx
    if (n == SYS_statx) {
        buf = p->a[4];
        di_uid = 20;
        di_gid = 24;
    }
#endif
    if (!buf) return;
    jadikan_root(pid, buf + di_uid, getuid());
    jadikan_root(pid, buf + di_gid, getgid());
    if (n == SYS_fstat || n == SYS_newfstatat) betulkan_nlink(pid, buf);
}

/* jalur yang dipakai kernel, dilihat dari proses nefroot */
static int jalur_kernel(pid_t pid, int dirfd, unsigned long alamat, char *hp, size_t maks) {
    char j[1024];
    baca_teks(pid, alamat, j, sizeof j);
    if (!*j) return -1;
    int n;
    if (j[0] == '/') n = snprintf(hp, maks, "%s", j);
    else if (dirfd == AT_FDCWD) n = snprintf(hp, maks, "/proc/%d/cwd/%s", pid, j);
    else n = snprintf(hp, maks, "/proc/%d/fd/%d/%s", pid, dirfd, j);
    return n < 0 || (size_t) n >= maks ? -1 : 0;
}

/* salin berkas biasa atau symlink; hasil 0 atau -errno */
static int salin(const char *lama, const char *baru) {
    struct stat s;
    if (lstat(lama, &s) < 0) return -errno;
    if (S_ISLNK(s.st_mode)) {
        char t[1024];
        ssize_t n = readlink(lama, t, sizeof t - 1);
        if (n < 0) return -errno;
        t[n] = 0;
        return symlink(t, baru) < 0 ? -errno : 0;
    }
    if (!S_ISREG(s.st_mode)) return -EPERM;
    int asal = open(lama, O_RDONLY);
    if (asal < 0) return -errno;
    int tujuan = open(baru, O_WRONLY | O_CREAT | O_EXCL, 0600);
    if (tujuan < 0) {
        int e = errno;
        close(asal);
        return -e;
    }
    char buf[65536];
    ssize_t n;
    int gagal = 0;
    while ((n = read(asal, buf, sizeof buf)) > 0)
        if (write(tujuan, buf, n) != n) {
            gagal = errno ? errno : EIO;
            break;
        }
    if (n < 0) gagal = errno;
    struct timespec waktu[2] = {s.st_atim, s.st_mtim};
    if (!gagal && (fchmod(tujuan, s.st_mode & 07777) < 0 || futimens(tujuan, waktu) < 0)) gagal = errno;
    close(asal);
    if (close(tujuan) < 0 && !gagal) gagal = errno;
    if (gagal) unlink(baru);
    return -gagal;
}

/* Android menolak hard link: ganti dengan salinan */
static void salin_link(pid_t pid, struct proses *p, Regs *r, struct iovec *io) {
    long hasil = (long) HASIL(*r);
    if (hasil != -EACCES && hasil != -EPERM) return;
    char lama[1200], baru[1200];
    if (jalur_kernel(pid, (int) p->a[0], *argumen(r, 1), lama, sizeof lama) ||
        jalur_kernel(pid, (int) p->a[2], *argumen(r, 3), baru, sizeof baru)) return;
    int h = salin(lama, baru);
    if (h == 0) catat_kembar(lama, baru);
    CATAT("%d belok link jadi salinan: %d\n", pid, h);
    HASIL(*r) = h;
    ptrace(PTRACE_SETREGSET, pid, (void *) NT_PRSTATUS, io);
}

int main(int argc, char **argv) {
    if (argc < 2) {
        fprintf(stderr, "pakai: %s program [argumen]\n", argv[0]);
        return 1;
    }
    /* akar dibuat mutlak dan bebas symlink, supaya cocok dengan /proc/pid/cwd */
    const char *akar = getenv("NEFROOT_ROOT");
    char nyata[PATH_MAX];
    if (akar && *akar) {
        if (!realpath(akar, nyata)) {
            perror("NEFROOT_ROOT");
            return 1;
        }
        setenv("NEFROOT_ROOT", nyata, 1);
    }
    const char *log = getenv("NEFROOT_LOG");
    catat = log && !strcmp(log, "1");
    pid_t pid = fork();
    if (pid < 0) {
        perror("fork");
        return 1;
    }
    if (pid == 0) {
        /* mulai dari dalam rootfs: HOME kalau ada, kalau tidak akarnya */
        char di[PATH_MAX];
        if (akar && *akar && (!getcwd(di, sizeof di) || !di_bawah(di, nyata))) {
            const char *rumah = getenv("HOME");
            snprintf(di, sizeof di, "%s%s", nyata, rumah && rumah[0] == '/' ? rumah : "");
            if (chdir(di) < 0 && chdir(nyata) < 0) {
                perror("chdir rootfs");
                _exit(126);
            }
        }
        if (ptrace(PTRACE_TRACEME, 0, NULL, NULL) < 0) {
            perror("ptrace");
            _exit(126);
        }
        raise(SIGSTOP);
        execvp(argv[1], argv + 1);
        perror("execvp");
        _exit(127);
    }

    int status, kode = 1;
    if (waitpid(pid, &status, 0) < 0 || !WIFSTOPPED(status)) return 1;
    ptrace(PTRACE_SETOPTIONS, pid, NULL,
           (void *) (PTRACE_O_TRACESYSGOOD | PTRACE_O_TRACEEXEC | PTRACE_O_EXITKILL |
                     PTRACE_O_TRACEFORK | PTRACE_O_TRACEVFORK | PTRACE_O_TRACECLONE));
    cari(pid)->baru = 0;
    ptrace(PTRACE_SYSCALL, pid, NULL, NULL);

    for (;;) {
        pid_t w = waitpid(-1, &status, __WALL);
        if (w < 0) break;
        if (WIFEXITED(status) || WIFSIGNALED(status)) {
            if (w == pid)
                kode = WIFEXITED(status) ? WEXITSTATUS(status) : 128 + WTERMSIG(status);
            struct proses *mati = cari(w);
            if (mati) mati->pid = 0;
            continue;
        }
        struct proses *p = cari(w);
        if (!p) { fprintf(stderr, "tabel proses penuh\n"); return 1; }
        int kirim = 0;
        if (WSTOPSIG(status) == (SIGTRAP | 0x80)) {
            Regs r;
            struct iovec io = {&r, sizeof r};
            if (ptrace(PTRACE_GETREGSET, w, (void *) NT_PRSTATUS, &io) == 0) {
                if (!p->masuk && p->terakhir == SYS_linkat) salin_link(w, p, &r, &io);
                if (p->masuk) {
                    long n = NOMOR(r);
                    p->terakhir = n;
                    /* audit kernel diblokir Android: jawab keluarga socket tidak didukung */
                    if (n == SYS_socket && (int) ARG1(r) == AF_NETLINK && (int) ARG3(r) == NETLINK_AUDIT) {
                        ARG1(r) = -1;
                        ptrace(PTRACE_SETREGSET, w, (void *) NT_PRSTATUS, &io);
                    }
                    for (int i = 0; i < 5; i++) p->a[i] = *argumen(&r, i);
                    if (n == SYS_getcwd) {
                        p->asli = ARG1(r);
                        p->asli2 = ARG2(r);
                    }
                    if (jalur_di_arg2(n) || jalur_di_arg1(n)) {
                        char jalur[512];
                        baca_teks(w, jalur_di_arg1(n) ? ARG1(r) : ARG2(r), jalur, sizeof jalur);
                        CATAT("%d [%ld] jalur %s\n", w, n, jalur);
                        if (!(n == SYS_execve && lewat_loader(w, p, &r, &io, jalur)))
                            belokkan(w, p, &r, &io, jalur);
                    } else if (!belok_tulis(w, p, &r, &io, n)) {
                        CATAT("%d [%ld] %s\n", w, n, nama(n));
                    }
                } else if (p->diganti == 4) {
                    pulihkan(p, &r);
                    ptrace(PTRACE_SETREGSET, w, (void *) NT_PRSTATUS, &io);
                    p->diganti = 0;
                } else if (p->diganti) {
                    if (p->diganti == 1) ARG2(r) = p->asli;
                    if (p->diganti == 3 && HASIL(r) != 0) {
                        ARG2(r) = p->asli;
#ifdef __x86_64__
                        ARG1(r) = p->asli2;
#endif
                    }
#ifdef __x86_64__
                    /* di arm64 argumen pertama sudah berisi hasil syscall */
                    if (p->diganti == 2 && !(p->terakhir == SYS_execve && HASIL(r) == 0))
                        ARG1(r) = p->asli;
#endif
                    ptrace(PTRACE_SETREGSET, w, (void *) NT_PRSTATUS, &io);
                    p->diganti = 0;
                } else if (p->terakhir == SYS_getcwd) {
                    betulkan_getcwd(w, p, &r, &io);
                } else if (p->terakhir == SYS_getuid || p->terakhir == SYS_geteuid) {
                    HASIL(r) = 0;
                    if (ptrace(PTRACE_SETREGSET, w, (void *) NT_PRSTATUS, &io) < 0)
                        perror("setregset");
                }
                if (!p->masuk) palsukan(w, p, &r, &io);
            }
            p->masuk = !p->masuk;
        } else if (WSTOPSIG(status) == SIGSYS) {
            /* ditolak seccomp: anggap syscall tidak ada, jangan matikan program */
            Regs r;
            struct iovec io = {&r, sizeof r};
            if (ptrace(PTRACE_GETREGSET, w, (void *) NT_PRSTATUS, &io) == 0) {
                int sukses = ganti_identitas(p->terakhir) || ganti_pemilik(p->terakhir);
                CATAT("%d seccomp menolak %ld, dijawab %s\n", w, p->terakhir,
                        sukses ? "berhasil" : "ENOSYS");
                HASIL(r) = sukses ? 0 : -ENOSYS;
                ptrace(PTRACE_SETREGSET, w, (void *) NT_PRSTATUS, &io);
            }
            p->masuk = 1;
            p->diganti = 0;
        } else if (status >> 16 == 0) {
            /* SIGSTOP pertama dari proses anak jangan diteruskan */
            if (!(p->baru && WSTOPSIG(status) == SIGSTOP)) kirim = WSTOPSIG(status);
        }
        p->baru = 0;
        ptrace(PTRACE_SYSCALL, w, NULL, (void *) (long) kirim);
    }
    return kode;
}
