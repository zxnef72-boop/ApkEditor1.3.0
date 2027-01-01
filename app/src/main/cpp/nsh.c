/* nsh: klien server shell lokal. Pakai: nsh [perintah...] */
#include <arpa/inet.h>
#include <netinet/in.h>
#include <poll.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <termios.h>
#include <unistd.h>

static int tulis(int fd, const void *p, size_t n) {
  const char *c = p;
  while (n) {
    ssize_t w = write(fd, c, n);
    if (w <= 0) return -1;
    c += w;
    n -= (size_t)w;
  }
  return 0;
}

static int baca(int fd, void *p, size_t n) {
  char *c = p;
  while (n) {
    ssize_t r = read(fd, c, n);
    if (r <= 0) return -1;
    c += r;
    n -= (size_t)r;
  }
  return 0;
}

/* 0..255 = kode keluar, -1 = sambungan putus, -2 = lanjut */
static int terima(int s, char *buf, size_t maks) {
  unsigned char len[4];
  if (baca(s, len, 4)) return -1;
  size_t l = ((size_t)len[0] << 24) | ((size_t)len[1] << 16) | ((size_t)len[2] << 8) | len[3];
  if (l == 0) {
    unsigned char kode;
    if (baca(s, &kode, 1)) return -1;
    return kode;
  }
  while (l) {
    size_t m = l < maks ? l : maks;
    if (baca(s, buf, m) || tulis(1, buf, m)) return -1;
    l -= m;
  }
  return -2;
}

static int kirim(int s, int jenis, const char *p, size_t n) {
  unsigned char h[3] = {(unsigned char)jenis, (unsigned char)(n >> 8), (unsigned char)n};
  return tulis(s, h, 3) || tulis(s, p, n);
}

static int interaktif(int s, const char *token) {
  char buf[8192];
  struct winsize w, lama_w;
  struct termios lama, mentah;
  memset(&w, 0, sizeof w);
  ioctl(0, TIOCGWINSZ, &w);
  if (!w.ws_col || !w.ws_row) { w.ws_col = 80; w.ws_row = 24; }
  lama_w = w;
  int h = snprintf(buf, sizeof buf, "%s\npty %d %d\n", token, w.ws_col, w.ws_row);
  if (tulis(s, buf, (size_t)h) || tcgetattr(0, &lama)) return 1;
  mentah = lama;
  cfmakeraw(&mentah);
  tcsetattr(0, TCSANOW, &mentah);
  struct pollfd p[2] = {{s, POLLIN, 0}, {0, POLLIN, 0}};
  int hasil = -1;
  for (;;) {
    if (poll(p, 2, 300) < 0) break;
    if (!ioctl(0, TIOCGWINSZ, &w) && w.ws_col && w.ws_row && (w.ws_col != lama_w.ws_col || w.ws_row != lama_w.ws_row)) {
      lama_w = w;
      int u = snprintf(buf, sizeof buf, "%d %d", w.ws_col, w.ws_row);
      if (kirim(s, 1, buf, (size_t)u)) break;
    }
    if (p[1].revents) {
      ssize_t r = read(0, buf, sizeof buf);
      if (r <= 0 || kirim(s, 0, buf, (size_t)r)) break;
    }
    if (p[0].revents) {
      int k = terima(s, buf, sizeof buf);
      if (k != -2) { hasil = k; break; }
    }
  }
  tcsetattr(0, TCSANOW, &lama);
  if (hasil >= 0) return hasil;
  fprintf(stderr, "nsh: sambungan ditolak atau putus, tekan Start lagi\n");
  return 1;
}

int main(int argc, char **argv) {
  static char cmd[65536], buf[8192];
  char path[1024], token[128];
  int port;
  size_t n = 0;
  const char *home = getenv("HOME");
  snprintf(path, sizeof path, "%s/nsh.conf", home ? home : ".");
  FILE *f = fopen(path, "r");
  if (!f || fscanf(f, "%d %127s", &port, token) != 2) {
    fprintf(stderr, "nsh: server belum dinyalakan, tekan Start di layar ADB\n");
    return 127;
  }
  fclose(f);
  for (int i = 1; i < argc; i++) {
    size_t l = strlen(argv[i]);
    if (n + l + 2 > sizeof cmd) {
      fprintf(stderr, "nsh: perintah terlalu panjang\n");
      return 2;
    }
    if (i > 1) cmd[n++] = ' ';
    memcpy(cmd + n, argv[i], l);
    n += l;
  }
  if (argc == 1) {
    memcpy(cmd, "sh", 2);
    n = 2;
  }
  signal(SIGPIPE, SIG_IGN);
  int s = socket(AF_INET, SOCK_STREAM, 0);
  struct sockaddr_in a;
  memset(&a, 0, sizeof a);
  a.sin_family = AF_INET;
  a.sin_port = htons((unsigned short)port);
  a.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
  if (s < 0 || connect(s, (struct sockaddr *)&a, sizeof a) < 0) {
    fprintf(stderr, "nsh: server mati, tekan Start di layar ADB\n");
    return 127;
  }
  if (argc == 1 && isatty(0) && isatty(1)) return interaktif(s, token);
  int h = snprintf(buf, sizeof buf, "%s\n%zu\n", token, n);
  if (tulis(s, buf, (size_t)h) || tulis(s, cmd, n)) return 1;
  struct pollfd p[2] = {{s, POLLIN, 0}, {0, POLLIN, 0}};
  for (;;) {
    if (poll(p, 2, -1) < 0) return 1;
    if (p[1].revents) {
      ssize_t r = read(0, buf, sizeof buf);
      if (r <= 0 || tulis(s, buf, (size_t)r)) {
        shutdown(s, SHUT_WR);
        p[1].fd = -1;
      }
    }
    if (p[0].revents) {
      int k = terima(s, buf, sizeof buf);
      if (k >= 0) return k;
      if (k == -1) break;
    }
  }
  fprintf(stderr, "nsh: sambungan ditolak atau putus, tekan Start lagi\n");
  return 1;
}
