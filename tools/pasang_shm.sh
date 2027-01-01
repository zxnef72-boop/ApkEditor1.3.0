#!/bin/sh
# pasang libnefshm (shared memory SysV tiruan). Jalankan di terminal Debian APK.
batal(){ echo "BATAL: $1"; exit 1; }
command -v gcc >/dev/null || batal "gcc belum ada: apt install -y gcc libc6-dev"
T=$(mktemp -d) || batal "mktemp"
cat > $T/shm.c <<'AKHIR_SHM'
/* shm.c - tiruan shared memory SysV (shmget/shmat/shmdt/shmctl) memakai file + mmap.
 * gcc -O2 -Wall -shared -fPIC -o libnefshm.so shm.c */
#define _GNU_SOURCE
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/file.h>
#include <sys/ipc.h>
#include <sys/mman.h>
#include <sys/shm.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>

#define DIRSHM "/var/tmp/nefshm"

struct meta { key_t key; size_t size; int mode; uid_t uid; gid_t gid; pid_t cpid; int hapus; time_t dibuat; };

static void jalur(char *buf, int id, const char *akhiran) { sprintf(buf, DIRSHM "/%d%s", id, akhiran); }

static int kunci(void) {
    if (mkdir(DIRSHM, 0777) == 0) chmod(DIRSHM, 01777);
    int fd = open(DIRSHM "/kunci", O_RDWR | O_CREAT | O_CLOEXEC, 0666);
    if (fd < 0) return -1;
    fchmod(fd, 0666);
    while (flock(fd, LOCK_EX) < 0)
        if (errno != EINTR) { close(fd); return -1; }
    return fd;
}

static void lepas(int fd) { int e = errno; flock(fd, LOCK_UN); close(fd); errno = e; }

static int baca(int id, struct meta *m) {
    char p[64]; jalur(p, id, ".m");
    int fd = open(p, O_RDONLY | O_CLOEXEC);
    if (fd < 0) return -1;
    int ok = read(fd, m, sizeof *m) == sizeof *m;
    close(fd);
    return ok ? 0 : -1;
}

static int tulis(int id, const struct meta *m) {
    char p[64]; jalur(p, id, ".m");
    int fd = open(p, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0666);
    if (fd < 0) return -1;
    fchmod(fd, 0666);
    int ok = write(fd, m, sizeof *m) == sizeof *m;
    close(fd);
    return ok ? 0 : -1;
}

/* jumlah attach dihitung langsung dari /proc, jadi proses yang mati tidak nyangkut */
static unsigned long hitung_nattch(int id) {
    char p[64], baris[4600];
    struct stat st;
    unsigned long n = 0;
    jalur(p, id, "");
    if (stat(p, &st)) return 0;
    DIR *d = opendir("/proc");
    if (!d) return 0;
    struct dirent *e;
    while ((e = readdir(d))) {
        if (e->d_name[0] < '1' || e->d_name[0] > '9') continue;
        char m[300]; snprintf(m, sizeof m, "/proc/%s/maps", e->d_name);
        FILE *f = fopen(m, "re");
        if (!f) continue;
        while (fgets(baris, sizeof baris, f)) {
            unsigned long long off, ino;
            if (sscanf(baris, "%*x-%*x %*s %llx %*s %llu", &off, &ino) == 2 &&
                off == 0 && ino == (unsigned long long) st.st_ino && strstr(baris, "/nefshm/")) n++;
        }
        fclose(f);
    }
    closedir(d);
    return n;
}

static void buang(int id) {
    char p[64];
    jalur(p, id, ""); unlink(p);
    jalur(p, id, ".m"); unlink(p);
}

/* cari segmen dengan key ini; sekalian bersihkan segmen terhapus yang sudah kosong */
static int cari(key_t key) {
    DIR *d = opendir(DIRSHM);
    if (!d) return -1;
    struct dirent *e;
    int hasil = -1;
    while ((e = readdir(d))) {
        int id; char ekor;
        struct meta m;
        if (sscanf(e->d_name, "%d.%c", &id, &ekor) != 2 || ekor != 'm' || baca(id, &m)) continue;
        if (m.hapus) { if (!hitung_nattch(id)) buang(id); }
        else if (key != IPC_PRIVATE && m.key == key) hasil = id;
    }
    closedir(d);
    return hasil;
}

int shmget(key_t key, size_t size, int flg) {
    int k = kunci();
    if (k < 0) return -1;
    struct meta m;
    int id = cari(key);
    if (id >= 0) {
        if (baca(id, &m)) { errno = EIDRM; id = -1; }
        else if ((flg & IPC_CREAT) && (flg & IPC_EXCL)) { errno = EEXIST; id = -1; }
        else if (size > m.size) { errno = EINVAL; id = -1; }
        goto selesai;
    }
    if (key != IPC_PRIVATE && !(flg & IPC_CREAT)) { errno = ENOENT; goto selesai; }
    if (size == 0) { errno = EINVAL; goto selesai; }

    int nomor = 0;
    if (pread(k, &nomor, sizeof nomor, 0) != sizeof nomor) nomor = 0;
    nomor = nomor >= 0x7ffffffe || nomor < 0 ? 1 : nomor + 1;
    if (pwrite(k, &nomor, sizeof nomor, 0) != sizeof nomor) goto selesai;

    char p[64]; jalur(p, nomor, "");
    int fd = open(p, O_RDWR | O_CREAT | O_TRUNC | O_CLOEXEC, 0666);
    if (fd < 0) goto selesai;
    fchmod(fd, 0666);
    size_t hal = sysconf(_SC_PAGESIZE);
    int err = posix_fallocate(fd, 0, (size + hal - 1) / hal * hal); /* penuh = ENOSPC, bukan SIGBUS nanti */
    close(fd);
    memset(&m, 0, sizeof m);
    m.key = key; m.size = size; m.mode = flg & 0777; m.uid = geteuid(); m.gid = getegid();
    m.cpid = getpid(); m.dibuat = time(NULL);
    if (err || tulis(nomor, &m)) { int e = err ? err : errno; buang(nomor); errno = e; goto selesai; }
    id = nomor;
selesai:
    lepas(k);
    return id;
}

void *shmat(int id, const void *alamat, int flg) {
    int k = kunci();
    if (k < 0) return (void *) -1;
    struct meta m;
    void *h = (void *) -1;
    char p[64]; jalur(p, id, "");
    if (baca(id, &m)) { errno = EINVAL; goto selesai; }
    int fd = open(p, (flg & SHM_RDONLY ? O_RDONLY : O_RDWR) | O_CLOEXEC);
    if (fd < 0) goto selesai;
    void *a = (void *) alamat;
    if (a && (flg & SHM_RND)) a = (void *) ((unsigned long) a & ~((unsigned long) SHMLBA - 1));
    int flag = MAP_SHARED;
    if (a) flag |= flg & SHM_REMAP ? MAP_FIXED : MAP_FIXED_NOREPLACE;
    h = mmap(a, m.size, PROT_READ | (flg & SHM_RDONLY ? 0 : PROT_WRITE), flag, fd, 0);
    if (h == MAP_FAILED) { h = (void *) -1; if (errno == EEXIST) errno = EINVAL; }
    close(fd);
selesai:
    lepas(k);
    return h;
}

int shmdt(const void *alamat) {
    FILE *f = fopen("/proc/self/maps", "re");
    if (!f) return -1;
    char baris[4600];
    unsigned long a, b;
    unsigned long long off;
    size_t panjang = 0;
    while (fgets(baris, sizeof baris, f))
        if (sscanf(baris, "%lx-%lx %*s %llx", &a, &b, &off) == 3 &&
            a == (unsigned long) alamat && off == 0 && strstr(baris, "/nefshm/")) { panjang = b - a; break; }
    fclose(f);
    if (!panjang) { errno = EINVAL; return -1; }
    return munmap((void *) alamat, panjang);
}

int shmctl(int id, int cmd, struct shmid_ds *buf) {
    int k = kunci();
    if (k < 0) return -1;
    struct meta m;
    int h = -1;
    if (baca(id, &m)) { errno = EINVAL; goto selesai; }
    if (cmd == IPC_STAT) {
        memset(buf, 0, sizeof *buf);
        buf->shm_perm.__key = m.hapus ? IPC_PRIVATE : m.key;
        buf->shm_perm.uid = buf->shm_perm.cuid = m.uid;
        buf->shm_perm.gid = buf->shm_perm.cgid = m.gid;
        buf->shm_perm.mode = m.mode;
        buf->shm_segsz = m.size;
        buf->shm_cpid = m.cpid;
        buf->shm_ctime = m.dibuat;
        buf->shm_nattch = hitung_nattch(id);
        h = 0;
    } else if (cmd == IPC_RMID) {
        m.hapus = 1;
        if (!hitung_nattch(id)) { buang(id); h = 0; }
        else h = tulis(id, &m);
    } else if (cmd == IPC_SET) {
        m.uid = buf->shm_perm.uid; m.gid = buf->shm_perm.gid; m.mode = buf->shm_perm.mode & 0777;
        h = tulis(id, &m);
    } else errno = EINVAL;
selesai:
    lepas(k);
    return h;
}
AKHIR_SHM
cat > $T/t.c <<'AKHIR_TES'
#include <assert.h>
#include <errno.h>
#include <signal.h>
#include <stdio.h>
#include <string.h>
#include <sys/shm.h>
#include <sys/wait.h>
#include <unistd.h>
static int n(int id){struct shmid_ds d;assert(!shmctl(id,IPC_STAT,&d));return d.shm_nattch;}
int main(void){ key_t k=getpid()+1000000;
 int id=shmget(k,56,IPC_CREAT|IPC_EXCL|0600); assert(id>=0);
 assert(shmget(k,56,IPC_CREAT|IPC_EXCL|0600)<0&&errno==EEXIST);
 assert(shmget(k+1,56,0)<0&&errno==ENOENT);
 assert(shmget(k,0,0)==id);
 char*p=shmat(id,0,0); assert(p!=(void*)-1); assert(n(id)==1);
 int pp[2];pipe(pp); pid_t a=fork(); if(!a){strcpy(p,"anak");write(pp[1],"x",1);pause();}
 char x;read(pp[0],&x,1); assert(!strcmp(p,"anak")); assert(n(id)==2);
 kill(a,SIGKILL);waitpid(a,0,0); assert(n(id)==1);
 assert(!shmctl(id,IPC_RMID,0)); assert(shmget(k,0,0)<0); assert(n(id)==1);
 assert(!shmdt(p)); shmget(k+1,1,0); struct shmid_ds d; assert(shmctl(id,IPC_STAT,&d)<0);
 puts("SEMUA LULUS");}
AKHIR_TES
gcc -O2 -Wall -shared -fPIC -o $T/libnefshm.so $T/shm.c || batal "compile shm.c"
gcc -o $T/t $T/t.c || batal "compile tes"
LD_PRELOAD=$T/libnefshm.so $T/t || batal "tes gagal, tidak ada yang dipasang"
mkdir -p /usr/local/lib
cp $T/libnefshm.so /usr/local/lib/libnefshm.so.baru && mv /usr/local/lib/libnefshm.so.baru /usr/local/lib/libnefshm.so || batal "salin library"
grep -qx /usr/local/lib/libnefshm.so /etc/ld.so.preload 2>/dev/null || echo /usr/local/lib/libnefshm.so >> /etc/ld.so.preload
rm -rf $T
echo SELESAI
