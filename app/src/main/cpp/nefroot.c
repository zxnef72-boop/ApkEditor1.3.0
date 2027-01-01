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
#include <sys/prctl.h>
#include <linux/audit.h>
#include <linux/filter.h>
#include <linux/seccomp.h>
#include <stddef.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <sys/xattr.h>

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

/* identitas palsu tiap proses; semua nol berarti root dengan satu grup */
#define MAKS_GRUP 32
struct identitas { unsigned int u[3], g[3], grup[MAKS_GRUP]; int jumlah; };

struct proses { pid_t pid; int masuk, baru; long terakhir; int diganti; unsigned long asli, asli2; int nm, idx[2]; unsigned long simpan[2]; unsigned long a[5]; struct identitas id; long jawab; char exe[512], exe_baru[512]; unsigned long ucred; unsigned int ucred_uid, ucred_gid; int lawan_fd; unsigned int lawan_pid; };
static struct proses tabel[256];

/* proses atau thread baru mewarisi identitas induknya */
static void warisi(struct proses *anak) {
    char jalur[64], baris[256];
    int tgid = 0, ppid = 0;
    snprintf(jalur, sizeof jalur, "/proc/%d/status", anak->pid);
    FILE *f = fopen(jalur, "r");
    if (!f) return;
    while (fgets(baris, sizeof baris, f)) {
        sscanf(baris, "Tgid: %d", &tgid);
        sscanf(baris, "PPid: %d", &ppid);
    }
    fclose(f);
    int induk = tgid && tgid != anak->pid ? tgid : ppid;
    for (int i = 0; i < 256; i++)
        if (induk && tabel[i].pid == induk) {
            anak->id = tabel[i].id;
            memcpy(anak->exe, tabel[i].exe, sizeof anak->exe);
            return;
        }
}

static struct proses *cari(pid_t pid) {
    struct proses *kosong = NULL;
    for (int i = 0; i < 256; i++) {
        if (tabel[i].pid == pid) return &tabel[i];
        if (!tabel[i].pid && !kosong) kosong = &tabel[i];
    }
    if (kosong) {
        *kosong = (struct proses) {pid, 1, 1, -1};
        kosong->id.jumlah = 1;
        warisi(kosong);
    }
    return kosong;
}

/* kalau jalurnya /proc/.../exe milik proses yang lewat loader, beri jalur program aslinya */
static const char *exe_milik(struct proses *p, const char *jalur) {
    int pid, ujung = 0;
    if (!strcmp(jalur, "/proc/self/exe") || !strcmp(jalur, "/proc/thread-self/exe"))
        return p->exe[0] ? p->exe : NULL;
    if (sscanf(jalur, "/proc/%d/exe%n", &pid, &ujung) == 1 && ujung && !jalur[ujung])
        for (int i = 0; i < 256; i++)
            if (tabel[i].pid == pid) return tabel[i].exe[0] ? tabel[i].exe : NULL;
    return NULL;
}

/* setelah readlinkat: ganti jalur loader dengan jalur program */
static void betulkan_exe(pid_t pid, struct proses *p, Regs *r, struct iovec *io) {
    if ((long) HASIL(*r) < 0) return;
    char jalur[512];
    baca_teks(pid, p->a[1], jalur, sizeof jalur);
    const char *exe = exe_milik(p, jalur);
    if (!exe) return;
    size_t n = strlen(exe);
    if (n > p->a[3]) n = p->a[3];
    for (size_t i = 0; i < n; i += sizeof(long)) {
        void *alamat = (void *) (p->a[2] + i);
        size_t sisa = n - i < sizeof(long) ? n - i : sizeof(long);
        long kata = 0;
        if (sisa < sizeof(long)) {
            errno = 0;
            kata = ptrace(PTRACE_PEEKDATA, pid, alamat, NULL);
            if (errno) return;
        }
        memcpy(&kata, exe + i, sisa);
        if (ptrace(PTRACE_POKEDATA, pid, alamat, (void *) kata) < 0) return;
    }
    HASIL(*r) = n;
    ptrace(PTRACE_SETREGSET, pid, (void *) NT_PRSTATUS, io);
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

/* folder HP yang disambungkan ke dalam rootfs lewat NEFROOT_BIND */
#define MAKS_IKAT 16
struct ikat { char hp[PATH_MAX], tamu[256]; };
static struct ikat ikatan[MAKS_IKAT];
static int jumlah_ikat;

static int titik_ikat(const char *tamu) {
    for (int i = 0; i < jumlah_ikat; i++)
        if (!strcmp(ikatan[i].tamu, tamu)) return 1;
    return 0;
}

/* sambungan yang memuat jalur ini; yang paling dalam menang */
static const struct ikat *cari_ikat(const char *jalur, int sisi_hp) {
    const struct ikat *pilih = NULL;
    size_t panjang = 0;
    for (int i = 0; i < jumlah_ikat; i++) {
        const char *a = sisi_hp ? ikatan[i].hp : ikatan[i].tamu;
        if (di_bawah(jalur, a) && strlen(a) > panjang) {
            pilih = &ikatan[i];
            panjang = strlen(a);
        }
    }
    return pilih;
}

/* jalur di dalam Debian menjadi jalur asli di HP */
static int ke_hp(const char *akar, const char *tamu, char *keluar, size_t maks) {
    const struct ikat *k = cari_ikat(tamu, 0);
    int n = k ? snprintf(keluar, maks, "%s%s", k->hp, tamu + strlen(k->tamu))
              : snprintf(keluar, maks, "%s%s", sistem(tamu) ? "" : akar, tamu);
    return n < 0 || (size_t) n >= maks ? -1 : 0;
}

static int baca_ikatan(const char *akar) {
    const char *isi = getenv("NEFROOT_BIND");
    if (!isi || !*isi || !akar) return 0;
    char *salinan = strdup(isi), *lanjut = NULL;
    if (!salinan) return -1;
    for (char *s = strtok_r(salinan, ",", &lanjut); s; s = strtok_r(NULL, ",", &lanjut)) {
        char *tamu = strchr(s, ':');
        if (tamu) *tamu++ = 0;
        else tamu = s;
        size_t n = strlen(tamu);
        while (n > 1 && tamu[n - 1] == '/') n--;
        struct ikat *k = &ikatan[jumlah_ikat];
        if (jumlah_ikat >= MAKS_IKAT || tamu[0] != '/' || n < 2 || n >= sizeof k->tamu) {
            fprintf(stderr, "NEFROOT_BIND: isian salah: %s\n", s);
            return -1;
        }
        memcpy(k->tamu, tamu, n);
        k->tamu[n] = 0;
        if (!realpath(s, k->hp)) {
            fprintf(stderr, "NEFROOT_BIND: %s: %s\n", s, strerror(errno));
            return -1;
        }
        char titik[PATH_MAX + 256];
        snprintf(titik, sizeof titik, "%s%s", akar, k->tamu);
        mkdir(titik, 0755); /* supaya kelihatan saat ls */
        jumlah_ikat++;
    }
    free(salinan);
    return 0;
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
        const struct ikat *k = cari_ikat(dasar, 1);
        if (k)
            n = snprintf(sisa, sizeof sisa, "%s%s/%s", k->tamu, dasar + strlen(k->hp), jalur);
        else if (di_bawah(dasar, nyata))
            n = snprintf(sisa, sizeof sisa, "%s/%s", dasar + strlen(nyata), jalur);
        else return sistem(dasar) ? -1 : -3;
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
                if (titik_ikat(hasil)) *lompat = 1;
                char *g = strrchr(hasil, '/');
                if (g) *g = 0;
                else *lompat = 1;
                s = lanjut;
                continue;
            }
        }
        n = snprintf(calon, sizeof calon, "%s/%.*s", hasil, (int) p, s);
        if (n < 0 || (size_t) n >= sizeof calon) return -1;
        if (titik_ikat(calon)) *lompat = 1;
        if ((!sistem(calon) || cari_ikat(calon, 0)) && (*lanjut || ikuti) &&
            ke_hp(akar, calon, hp, sizeof hp) == 0) {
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
    if (mutlak && sistem(tamu) && !cari_ikat(tamu, 0) && !strcmp(tamu, jalur)) return 0;
    return ke_hp(akar, tamu, keluar, maks) ? -1 : 1;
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
        if (t < 0 && ke_hp(akar, jalur, tamu, sizeof tamu)) return;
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
    else if (ke_hp(akar, jalur, hp, maks)) return 0;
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

/* bind/connect socket Unix bernama: alamatnya dibelokkan ke dalam rootfs.
 * Socket abstrak dan jaringan biasa dibiarkan. */
static void belokkan_soket(pid_t pid, struct proses *p, Regs *r, struct iovec *io) {
    const char *akar = getenv("NEFROOT_ROOT");
    size_t awal = offsetof(struct sockaddr_un, sun_path);
    size_t panjang = (size_t) *argumen(r, 2);
    unsigned long asal = *argumen(r, 1);
    if (!akar || !*akar || !asal || panjang <= awal || panjang > sizeof(struct sockaddr_un)) return;

    union { long kata[32]; struct sockaddr_un un; } s;
    memset(&s, 0, sizeof s);
    for (size_t i = 0; i * sizeof(long) < panjang; i++) {
        errno = 0;
        s.kata[i] = ptrace(PTRACE_PEEKDATA, pid, (void *) (asal + i * sizeof(long)), NULL);
        if (errno) return;
    }
    if (s.un.sun_family != AF_UNIX || !s.un.sun_path[0]) return;

    char jalur[sizeof s.un.sun_path + 1], hp[1024];
    size_t n = strnlen(s.un.sun_path, panjang - awal);
    memcpy(jalur, s.un.sun_path, n);
    jalur[n] = 0;
    int t = terjemah(pid, akar, AT_FDCWD, jalur, NOMOR(*r) == SYS_connect, hp, sizeof hp);
    if (t == 0) return;

    p->asli = asal;
    p->asli2 = panjang;
    p->jawab = t < 0 ? -EACCES : 0;
    if (t == 1 && strlen(hp) >= sizeof s.un.sun_path) p->jawab = -ENAMETOOLONG;

    if (p->jawab) {
        *argumen(r, 2) = 0; /* kernel menolak; kode galat dibetulkan setelahnya */
    } else {
        memset(&s, 0, sizeof s);
        s.un.sun_family = AF_UNIX;
        strcpy(s.un.sun_path, hp); /* panjangnya sudah diperiksa */
        unsigned long baru = (SP(*r) - 256 - sizeof s) & ~15UL;
        for (size_t i = 0; i < sizeof s / sizeof(long); i++)
            if (ptrace(PTRACE_POKEDATA, pid, (void *) (baru + i * sizeof(long)), (void *) s.kata[i]) < 0) return;
        *argumen(r, 1) = baru;
        size_t total = awal + strlen(hp) + 1;
        *argumen(r, 2) = total > sizeof(struct sockaddr_un) ? sizeof(struct sockaddr_un) : total;
    }
    if (ptrace(PTRACE_SETREGSET, pid, (void *) NT_PRSTATUS, io) == 0) {
        p->diganti = 5;
        CATAT("%d soket %s -> %s\n", pid, jalur, p->jawab ? "(ditolak)" : hp);
    }
}

static void tulis32(pid_t pid, unsigned long alamat, unsigned int nilai);
static int baca32(pid_t pid, unsigned long alamat, unsigned int *nilai);

/* kredensial socket Unix (dipakai D-Bus): kernel hanya menerima uid asli */
#ifndef SCM_CREDENTIALS
#define SCM_CREDENTIALS 2
#endif
#ifndef SO_PEERCRED
#define SO_PEERCRED 17
#endif
#ifndef SO_PEERGROUPS
#define SO_PEERGROUPS 59
#endif

static int baca_kata(pid_t pid, unsigned long alamat, unsigned long *nilai) {
    errno = 0;
    *nilai = ptrace(PTRACE_PEEKDATA, pid, (void *) alamat, NULL);
    return errno ? -1 : 0;
}

/* sebelum sendmsg: ganti uid/gid palsu di pesan dengan yang asli */
static void betulkan_kirim(pid_t pid, struct proses *p, Regs *r) {
    unsigned long msg = *argumen(r, 1), kendali, panjang;
    p->ucred = 0;
    if (!msg || baca_kata(pid, msg + offsetof(struct msghdr, msg_control), &kendali) ||
        baca_kata(pid, msg + offsetof(struct msghdr, msg_controllen), &panjang)) return;
    if (!kendali || panjang > 4096) return;
    for (unsigned long geser = 0; geser + sizeof(struct cmsghdr) <= panjang;) {
        unsigned long besar;
        unsigned int level, jenis;
        if (baca_kata(pid, kendali + geser, &besar) ||
            baca32(pid, kendali + geser + offsetof(struct cmsghdr, cmsg_level), &level) ||
            baca32(pid, kendali + geser + offsetof(struct cmsghdr, cmsg_type), &jenis)) return;
        if (besar < sizeof(struct cmsghdr) || besar > panjang - geser) return;
        if (level == SOL_SOCKET && jenis == SCM_CREDENTIALS && besar >= sizeof(struct cmsghdr) + 12) {
            unsigned long data = kendali + geser + sizeof(struct cmsghdr);
            if (baca32(pid, data + 4, &p->ucred_uid) || baca32(pid, data + 8, &p->ucred_gid)) return;
            tulis32(pid, data + 4, getuid());
            tulis32(pid, data + 8, getgid());
            p->ucred = data;
            p->diganti = 6;
            CATAT("%d sendmsg: ucred %u diganti asli\n", pid, p->ucred_uid);
            return;
        }
        geser += (besar + sizeof(long) - 1) & ~(sizeof(long) - 1);
    }
}

/* setelah getsockopt: lawan bicara tampil dengan identitas palsunya */
static void betulkan_peer(pid_t pid, struct proses *p, Regs *r) {
    if ((long) HASIL(*r) != 0 || (int) p->a[1] != SOL_SOCKET) return;
    int fd = (int) p->a[0], opsi = (int) p->a[2];
    if (opsi != SO_PEERCRED && opsi != SO_PEERGROUPS) return;

    /* PEERGROUPS tidak memberi pid: pakai pid dari PEERCRED sebelumnya di fd yang sama */
    unsigned int lawan = 0, uid = 0, panjang;
    unsigned long buf = p->a[3];
    if (baca32(pid, p->a[4], &panjang)) return;
    if (opsi == SO_PEERCRED) {
        if (panjang < 12 || baca32(pid, buf, &lawan) || baca32(pid, buf + 4, &uid)) return;
        struct identitas *d = NULL;
        for (int i = 0; i < 256; i++)
            if (lawan && tabel[i].pid == (pid_t) lawan) d = &tabel[i].id;
        if (d) {
            tulis32(pid, buf + 4, d->u[1]);
            tulis32(pid, buf + 8, d->g[1]);
        } else if (uid == getuid()) {
            /* proses dari sesi nefroot lain: anggap root, sama seperti pemilik berkas */
            tulis32(pid, buf + 4, 0);
            tulis32(pid, buf + 8, 0);
        }
        p->lawan_fd = fd;
        p->lawan_pid = lawan;
    } else {
        struct identitas *d = NULL;
        for (int i = 0; i < 256; i++)
            if (p->lawan_fd == fd && p->lawan_pid && tabel[i].pid == (pid_t) p->lawan_pid)
                d = &tabel[i].id;
        int jumlah = d ? d->jumlah : 1;
        if (panjang < jumlah * 4u) return;
        for (int i = 0; i < jumlah; i++) tulis32(pid, buf + i * 4, d ? d->grup[i] : 0);
        tulis32(pid, p->a[4], jumlah * 4);
    }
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

#define MAKS_ARG 16384

/* execve program dinamis di rootfs: jalankan loader rootfs dengan program sebagai argumen */
/* kernel memberi nama proses (comm) dari nama berkas yang di-exec: jalankan loader
   lewat symlink bernama programnya. Gagal apa pun: pakai loader langsung. */
static const char *tautan_nama(const char *akar, const char *loader, const char *asal) {
    static char taut[PATH_MAX];
    char kini[PATH_MAX];
    const char *nm = strrchr(asal, '/');
    nm = nm ? nm + 1 : asal;
    if (!*nm || !strcmp(nm, ".") || !strcmp(nm, "..")) return loader;
    int n = snprintf(taut, sizeof taut, "%s.nama", akar);
    if (n < 0 || (size_t) n >= sizeof taut) return loader;
    if (mkdir(taut, 0700) < 0 && errno != EEXIST) return loader;
    int m = snprintf(taut + n, sizeof taut - n, "/%s", nm);
    if (m < 0 || (size_t) m >= sizeof taut - n) return loader;
    if (symlink(loader, taut) == 0) return taut;
    if (errno != EEXIST) return loader;
    ssize_t k = readlink(taut, kini, sizeof kini - 1);
    if (k < 0) return loader;
    kini[k] = 0;
    return strcmp(kini, loader) ? loader : taut;
}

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

    static unsigned long lama[MAKS_ARG];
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
    teks[nt++] = tautan_nama(akar, loader, asal);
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
    char penuh[512];
    int lompat;
    if (urai(pid, akar, AT_FDCWD, prog, 1, penuh, &lompat) == 0) strcpy(p->exe_baru, penuh);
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
    const struct ikat *k = cari_ikat(asli, 1);
    char gabung[PATH_MAX + 256];
    const char *tamu = gabung;
    if (k)
        snprintf(gabung, sizeof gabung, "%s%s", k->tamu, asli + strlen(k->hp));
    else if (di_bawah(asli, akar))
        tamu = asli[strlen(akar)] ? asli + strlen(akar) : "/";
    else return;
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

static int baca32(pid_t pid, unsigned long alamat, unsigned int *nilai) {
    unsigned long dasar = alamat & ~7UL;
    errno = 0;
    long kata = ptrace(PTRACE_PEEKDATA, pid, (void *) dasar, NULL);
    if (errno) return -1;
    memcpy(nilai, (char *) &kata + (alamat - dasar), sizeof *nilai);
    return 0;
}

static int salah_satu(unsigned int x, const unsigned int *id) {
    return x == id[0] || x == id[1] || x == id[2];
}

/* tiru aturan kernel untuk set*id; hasil 0 atau -errno */
static long atur_identitas(pid_t pid, struct proses *p) {
    long n = p->terakhir;
    struct identitas *d = &p->id;
    int root = d->u[1] == 0;
    const unsigned int kosong = (unsigned int) -1;
    unsigned int a = p->a[0], b = p->a[1], c = p->a[2];

    if (n == SYS_setgroups) {
        int jumlah = (int) p->a[0];
        unsigned int grup[MAKS_GRUP];
        if (!root) return -EPERM;
        if (jumlah < 0 || jumlah > 65536) return -EINVAL;
        if (jumlah > MAKS_GRUP) jumlah = MAKS_GRUP;
        for (int i = 0; i < jumlah; i++)
            if (baca32(pid, p->a[1] + i * 4, &grup[i])) return -EFAULT;
        memcpy(d->grup, grup, jumlah * sizeof *grup);
        d->jumlah = jumlah;
        return 0;
    }

    unsigned int *id = (n == SYS_setuid || n == SYS_setreuid || n == SYS_setresuid) ? d->u : d->g;
    if (n == SYS_setuid || n == SYS_setgid) {
        if (root) id[0] = id[1] = id[2] = a;
        else if (a == id[0] || a == id[2]) id[1] = a;
        else return -EPERM;
    } else if (n == SYS_setreuid || n == SYS_setregid) {
        if (!root && ((a != kosong && a != id[0] && a != id[1]) ||
                      (b != kosong && !salah_satu(b, id)))) return -EPERM;
        unsigned int lama = id[0];
        if (a != kosong) id[0] = a;
        if (b != kosong) id[1] = b;
        if (a != kosong || (b != kosong && b != lama)) id[2] = id[1];
    } else {
        unsigned int baru[3] = {a, b, c};
        for (int i = 0; i < 3; i++)
            if (!root && baru[i] != kosong && !salah_satu(baru[i], id)) return -EPERM;
        for (int i = 0; i < 3; i++)
            if (baru[i] != kosong) id[i] = baru[i];
    }
    return 0;
}

static int jalur_kernel(pid_t pid, int dirfd, unsigned long alamat, char *hp, size_t maks);

/* pemilik hasil chown diingat di atribut berkas, supaya bertahan antar sesi */
#define ATRIBUT_MILIK "user.nefroot.milik"
#ifndef AT_EMPTY_PATH
#define AT_EMPTY_PATH 0x1000
#endif

static int baca_milik(const char *hp, int ikuti, unsigned int *milik) {
    ssize_t n = ikuti ? getxattr(hp, ATRIBUT_MILIK, milik, 8) : lgetxattr(hp, ATRIBUT_MILIK, milik, 8);
    return n == 8;
}

/* -1 berarti tidak diubah, seperti chown asli */
static void simpan_milik(const char *hp, int ikuti, unsigned int uid, unsigned int gid) {
    struct stat s;
    unsigned int milik[2] = {0, 0};
    if (ikuti ? stat(hp, &s) : lstat(hp, &s)) return;
    if (S_ISLNK(s.st_mode)) return;
    baca_milik(hp, ikuti, milik);
    if (uid != (unsigned int) -1) milik[0] = uid;
    if (gid != (unsigned int) -1) milik[1] = gid;
    /* atribut user butuh izin tulis: pinjam sebentar untuk berkas baca-saja */
    int pinjam = !(s.st_mode & S_IWUSR) && !chmod(hp, (s.st_mode & 07777) | S_IWUSR);
    int h = ikuti ? setxattr(hp, ATRIBUT_MILIK, milik, sizeof milik, 0)
                  : lsetxattr(hp, ATRIBUT_MILIK, milik, sizeof milik, 0);
    if (h) CATAT("milik %s gagal disimpan: %s\n", hp, strerror(errno));
    if (pinjam) chmod(hp, s.st_mode & 07777);
}

/* jalur berkas yang kena stat atau chown; dipanggil sebelum argumen dikembalikan */
static int sasaran(pid_t pid, struct proses *p, Regs *r, char *hp, size_t maks, int *ikuti) {
    long n = p->terakhir;
    int flag = 0, di = 1;
    *ikuti = 1;
    if (n == SYS_fstat || n == SYS_fchown) {
        snprintf(hp, maks, "/proc/%d/fd/%d", pid, (int) p->a[0]);
        return 1;
    }
#ifdef SYS_chown
    if (n == SYS_chown || n == SYS_lchown) {
        *ikuti = n == SYS_chown;
        return !jalur_kernel(pid, AT_FDCWD, *argumen(r, 0), hp, maks);
    }
#endif
    if (n == SYS_newfstatat) flag = (int) p->a[3];
    else if (n == SYS_fchownat) flag = (int) p->a[4];
#ifdef SYS_statx
    else if (n == SYS_statx) flag = (int) p->a[2];
#endif
    else return 0;
    char awal[2];
    baca_teks(pid, *argumen(r, di), awal, sizeof awal);
    if (!*argumen(r, di) || !awal[0]) {
        if (!(flag & AT_EMPTY_PATH)) return 0;
        if ((int) p->a[0] == AT_FDCWD) snprintf(hp, maks, "/proc/%d/cwd", pid);
        else snprintf(hp, maks, "/proc/%d/fd/%d", pid, (int) p->a[0]);
        return 1;
    }
    *ikuti = !(flag & AT_SYMLINK_NOFOLLOW);
    return !jalur_kernel(pid, (int) p->a[0], *argumen(r, di), hp, maks);
}

static void catat_milik(long n, const struct proses *p, const char *hp, int ikuti) {
    int i = n == SYS_fchownat ? 2 : 1;
    simpan_milik(hp, ikuti, (unsigned int) p->a[i], (unsigned int) p->a[i + 1]);
}

static void palsukan(pid_t pid, struct proses *p, Regs *r, struct iovec *io, const char *hp, int ikuti) {
    long n = p->terakhir, hasil = (long) HASIL(*r);
    unsigned long buf = 0;
    size_t di_uid = offsetof(struct stat, st_uid), di_gid = offsetof(struct stat, st_gid);

    struct identitas *d = &p->id;
    long jawab = -1;
    if (n == SYS_getuid) jawab = d->u[0];
    else if (n == SYS_geteuid) jawab = d->u[1];
    else if (n == SYS_getgid) jawab = d->g[0];
    else if (n == SYS_getegid) jawab = d->g[1];
    if (jawab >= 0 || ganti_identitas(n)) {
        if (jawab < 0) jawab = p->jawab = atur_identitas(pid, p);
        HASIL(*r) = jawab;
        ptrace(PTRACE_SETREGSET, pid, (void *) NT_PRSTATUS, io);
        return;
    }
    if (ganti_pemilik(n) && (hasil == 0 || hasil == -EPERM)) {
        if (hp) catat_milik(n, p, hp, ikuti);
        HASIL(*r) = 0;
        ptrace(PTRACE_SETREGSET, pid, (void *) NT_PRSTATUS, io);
        return;
    }
    if (n == SYS_getgroups) {
        int muat = (int) p->a[0];
        long h = d->jumlah;
        if (muat < 0 || (muat && muat < d->jumlah)) h = -EINVAL;
        else if (muat)
            for (int i = 0; i < d->jumlah; i++) tulis32(pid, p->a[1] + i * 4, d->grup[i]);
        HASIL(*r) = h;
        ptrace(PTRACE_SETREGSET, pid, (void *) NT_PRSTATUS, io);
        return;
    }
    if (hasil != 0) return;
    if (n == SYS_getresuid || n == SYS_getresgid) {
        unsigned int *id = n == SYS_getresuid ? d->u : d->g;
        for (int i = 0; i < 3; i++) tulis32(pid, p->a[i], id[i]);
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
    unsigned int milik[2], asli;
    if (hp && baca_milik(hp, ikuti, milik) && !baca32(pid, buf + di_uid, &asli) && asli == getuid()) {
        tulis32(pid, buf + di_uid, milik[0]);
        tulis32(pid, buf + di_gid, milik[1]);
    } else {
        jadikan_root(pid, buf + di_uid, getuid());
        jadikan_root(pid, buf + di_gid, getgid());
    }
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

static int pakai_seccomp; /* mati kalau NEFROOT_SECCOMP=0 */

#if defined(__aarch64__)
#define ARSITEKTUR AUDIT_ARCH_AARCH64
#else
#define ARSITEKTUR AUDIT_ARCH_X86_64
#endif

/* daftar syscall yang harus dilihat nefroot; sisanya langsung jalan di kernel */
static int pasang_saringan(void) {
    static const long dasar[] = {
        SYS_chdir, SYS_execve, SYS_openat, SYS_faccessat, SYS_newfstatat, SYS_readlinkat,
#ifdef SYS_statx
        SYS_statx,
#endif
#ifdef SYS_faccessat2
        SYS_faccessat2,
#endif
#ifdef SYS_chown
        SYS_chown, SYS_lchown,
#endif
        SYS_fchown, SYS_fchownat, SYS_fstat, SYS_getcwd, SYS_socket, SYS_bind, SYS_connect,
        SYS_sendmsg, SYS_getsockopt,
        SYS_getuid, SYS_geteuid, SYS_getgid, SYS_getegid, SYS_getresuid, SYS_getresgid,
        SYS_getgroups, SYS_setuid, SYS_setgid, SYS_setreuid, SYS_setregid,
        SYS_setresuid, SYS_setresgid, SYS_setgroups,
    };
    size_t nd = sizeof dasar / sizeof *dasar, nt = sizeof daftar_tulis / sizeof *daftar_tulis;
    static struct sock_filter f[512];
    int n = 0;
    f[n++] = (struct sock_filter) BPF_STMT(BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, arch));
    f[n++] = (struct sock_filter) BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K, ARSITEKTUR, 1, 0);
    f[n++] = (struct sock_filter) BPF_STMT(BPF_RET | BPF_K, SECCOMP_RET_ERRNO | ENOSYS);
    f[n++] = (struct sock_filter) BPF_STMT(BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, nr));
    for (size_t i = 0; i < nd + nt; i++) {
        long nr = i < nd ? dasar[i] : daftar_tulis[i - nd].nr;
        f[n++] = (struct sock_filter) BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K, (unsigned int) nr, 0, 1);
        f[n++] = (struct sock_filter) BPF_STMT(BPF_RET | BPF_K, SECCOMP_RET_TRACE);
    }
    f[n++] = (struct sock_filter) BPF_STMT(BPF_RET | BPF_K, SECCOMP_RET_ALLOW);
    struct sock_fprog prog = {(unsigned short) n, f};
    if (prctl(PR_SET_NO_NEW_PRIVS, 1, 0, 0, 0)) return -1;
    return prctl(PR_SET_SECCOMP, SECCOMP_MODE_FILTER, &prog);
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
    if (akar && *akar && baca_ikatan(nyata)) return 1;
    const char *log = getenv("NEFROOT_LOG");
    catat = log && !strcmp(log, "1");
    const char *saring = getenv("NEFROOT_SECCOMP");
    pakai_seccomp = !saring || strcmp(saring, "0");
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
        if (pakai_seccomp && pasang_saringan()) {
            perror("seccomp (coba NEFROOT_SECCOMP=0)");
            _exit(126);
        }
        execvp(argv[1], argv + 1);
        perror("execvp");
        _exit(127);
    }

    int status, kode = 1;
    if (waitpid(pid, &status, 0) < 0 || !WIFSTOPPED(status)) return 1;
    ptrace(PTRACE_SETOPTIONS, pid, NULL,
           (void *) (PTRACE_O_TRACESYSGOOD | PTRACE_O_TRACEEXEC | PTRACE_O_EXITKILL |
                     PTRACE_O_TRACEFORK | PTRACE_O_TRACEVFORK | PTRACE_O_TRACECLONE |
                     (pakai_seccomp ? (long) PTRACE_O_TRACESECCOMP : 0L)));
    cari(pid)->baru = 0;
    ptrace(pakai_seccomp ? PTRACE_CONT : PTRACE_SYSCALL, pid, NULL, NULL);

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
        if (WSTOPSIG(status) == (SIGTRAP | 0x80) || status >> 16 == PTRACE_EVENT_SECCOMP) {
            Regs r;
            struct iovec io = {&r, sizeof r};
            if (ptrace(PTRACE_GETREGSET, w, (void *) NT_PRSTATUS, &io) == 0) {
                if (!p->masuk && p->terakhir == SYS_linkat) salin_link(w, p, &r, &io);
                if (p->masuk) {
                    long n = NOMOR(r);
                    p->terakhir = n;
                    p->jawab = 0;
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
                        if (n == SYS_execve) p->exe_baru[0] = 0;
                        const char *exe = n != SYS_readlinkat && perlu_ikuti(&r) ? exe_milik(p, jalur) : NULL;
                        if (exe) snprintf(jalur, sizeof jalur, "%s", exe);
                        if (!(n == SYS_execve && lewat_loader(w, p, &r, &io, jalur)))
                            belokkan(w, p, &r, &io, jalur);
                    } else if (n == SYS_bind || n == SYS_connect) {
                        belokkan_soket(w, p, &r, &io);
                    } else if (n == SYS_sendmsg) {
                        betulkan_kirim(w, p, &r);
                    } else if (!belok_tulis(w, p, &r, &io, n)) {
                        CATAT("%d [%ld] %s\n", w, n, nama(n));
                    }
                }
                char sasar[1200];
                int ikuti = 1, ada = 0;
                if (!p->masuk) ada = sasaran(w, p, &r, sasar, sizeof sasar, &ikuti);
                if (p->masuk) {
                } else if (p->diganti == 4) {
                    pulihkan(p, &r);
                    ptrace(PTRACE_SETREGSET, w, (void *) NT_PRSTATUS, &io);
                    p->diganti = 0;
                } else if (p->diganti == 6) {
                    tulis32(w, p->ucred + 4, p->ucred_uid);
                    tulis32(w, p->ucred + 8, p->ucred_gid);
                    p->diganti = 0;
                } else if (p->diganti == 5) {
                    *argumen(&r, 1) = p->asli;
                    *argumen(&r, 2) = p->asli2;
                    if (p->jawab) HASIL(r) = p->jawab;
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
                }
                if (!p->masuk && p->terakhir == SYS_readlinkat) betulkan_exe(w, p, &r, &io);
                if (!p->masuk && p->terakhir == SYS_getsockopt) betulkan_peer(w, p, &r);
                if (!p->masuk) palsukan(w, p, &r, &io, ada ? sasar : NULL, ikuti);
            }
            p->masuk = !p->masuk;
        } else if (WSTOPSIG(status) == SIGSYS) {
            /* ditolak seccomp: anggap syscall tidak ada, jangan matikan program */
            Regs r;
            struct iovec io = {&r, sizeof r};
            if (ptrace(PTRACE_GETREGSET, w, (void *) NT_PRSTATUS, &io) == 0) {
                /* syscall yang ditolak Android tidak lewat saringan kita: catat di sini */
                siginfo_t si;
                if (pakai_seccomp && ptrace(PTRACE_GETSIGINFO, w, NULL, &si) == 0) {
                    p->terakhir = si.si_syscall;
                    for (int i = 0; i < 5; i++) p->a[i] = *argumen(&r, i);
                    p->jawab = 0;
                }
                if (p->terakhir == SYS_accept) {
                    /* Android cuma mengizinkan accept4: mundur satu instruksi, ulangi */
#ifdef __aarch64__
                    r.pc -= 4;
                    r.regs[8] = SYS_accept4;
#else
                    r.rip -= 2;
                    r.rax = SYS_accept4;
#endif
                    *argumen(&r, 3) = 0;
                    ptrace(PTRACE_SETREGSET, w, (void *) NT_PRSTATUS, &io);
                    CATAT("%d accept diulang sebagai accept4\n", w);
                } else {
                int sukses = ganti_identitas(p->terakhir) || ganti_pemilik(p->terakhir);
                /* sshd mengurung proses login di /run/sshd: anggap berhasil, hanya jalur itu */
                if (p->terakhir == SYS_chroot) {
                    char kurung[64];
                    baca_teks(w, p->a[0], kurung, sizeof kurung);
                    if (!strcmp(kurung, "/run/sshd")) sukses = 1;
                }
                CATAT("%d seccomp menolak %ld, dijawab %s\n", w, p->terakhir,
                        sukses ? "berhasil" : "ENOSYS");
                /* kalau stop keluar belum lewat, identitas diatur di sini */
                if ((pakai_seccomp || !p->masuk) && ganti_identitas(p->terakhir)) p->jawab = atur_identitas(w, p);
                HASIL(r) = ganti_identitas(p->terakhir) ? p->jawab : sukses ? 0 : -ENOSYS;
                ptrace(PTRACE_SETREGSET, w, (void *) NT_PRSTATUS, &io);
                }
            }
            p->masuk = 1;
            p->diganti = 0;
        } else if (status >> 16 == PTRACE_EVENT_EXEC) {
            /* exec berhasil; kalau yang exec sebuah thread, pid-nya berganti jadi pid utama */
            unsigned long lama = w;
            ptrace(PTRACE_GETEVENTMSG, w, NULL, &lama);
            struct proses *asal = cari((pid_t) lama);
            if (asal) memmove(p->exe, asal->exe_baru, sizeof p->exe);
        } else if (status >> 16 == 0) {
            /* SIGSTOP pertama dari proses anak jangan diteruskan */
            if (!(p->baru && WSTOPSIG(status) == SIGSTOP)) kirim = WSTOPSIG(status);
        }
        p->baru = 0;
        /* dengan saringan, stop keluar cuma diminta kalau ada syscall yang ditunggu */
        ptrace(pakai_seccomp && p->masuk ? PTRACE_CONT : PTRACE_SYSCALL, w, NULL, (void *) (long) kirim);
    }
    return kode;
}
