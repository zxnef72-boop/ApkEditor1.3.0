#define _GNU_SOURCE
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <errno.h>
#include <signal.h>
#include <poll.h>
#include <sys/ioctl.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <termios.h>

static long long mt_last = -1;

static void set_size(int fd, int cols, int rows) {
  struct winsize ws;
  memset(&ws, 0, sizeof ws);
  ws.ws_col = cols;
  ws.ws_row = rows;
  ioctl(fd, TIOCSWINSZ, &ws);
}

static void check_size(int fd, const char *path) {
  struct stat sb;
  int c, r;
  FILE *f;
  long long mt;
  if (stat(path, &sb) != 0) return;
  mt = (long long)sb.st_mtim.tv_sec * 1000000000LL + sb.st_mtim.tv_nsec;
  if (mt == mt_last) return;
  mt_last = mt;
  f = fopen(path, "r");
  if (!f) return;
  if (fscanf(f, "%d %d", &c, &r) == 2 && c > 0 && r > 0) set_size(fd, c, r);
  fclose(f);
}

static int wr_all(int fd, const char *b, int n) {
  while (n > 0) {
    int w = write(fd, b, n);
    if (w < 0) {
      if (errno == EINTR) continue;
      return -1;
    }
    b += w;
    n -= w;
  }
  return 0;
}

/* pemakaian: ptyexec FILE_UKURAN KOLOM BARIS perintah [arg...] */
int main(int argc, char **argv) {
  if (argc < 5) {
    fprintf(stderr, "pemakaian: ptyexec file kolom baris perintah...\n");
    return 2;
  }
  const char *szfile = argv[1];
  int cols = atoi(argv[2]), rows = atoi(argv[3]);

  int m = open("/dev/ptmx", O_RDWR | O_NOCTTY);
  if (m < 0) { perror("ptmx"); return 1; }
  if (grantpt(m) || unlockpt(m)) { perror("unlockpt"); return 1; }
  char *sn = ptsname(m);
  if (!sn) { perror("ptsname"); return 1; }
  char slave[128];
  strncpy(slave, sn, sizeof slave - 1);
  slave[sizeof slave - 1] = 0;
  set_size(m, cols, rows);

  pid_t pid = fork();
  if (pid < 0) { perror("fork"); return 1; }
  if (pid == 0) {
    close(m);
    signal(SIGHUP, SIG_DFL);
    setsid();
    int s = open(slave, O_RDWR);
    if (s < 0) _exit(126);
    ioctl(s, TIOCSCTTY, 0);
    dup2(s, 0);
    dup2(s, 1);
    dup2(s, 2);
    if (s > 2) close(s);
    execvp(argv[4], argv + 4);
    perror("exec");
    _exit(127);
  }

  signal(SIGPIPE, SIG_IGN);
  check_size(m, szfile);

  int in_open = 1;
  char buf[8192];
  for (;;) {
    check_size(m, szfile);
    struct pollfd p[2];
    p[0].fd = m;
    p[0].events = POLLIN;
    p[1].fd = in_open ? 0 : -1;
    p[1].events = POLLIN;
    int pr = poll(p, 2, 150);
    if (pr < 0) {
      if (errno == EINTR) continue;
      break;
    }
    if (pr == 0) continue;
    if (p[0].revents & (POLLIN | POLLHUP | POLLERR)) {
      int n = read(m, buf, sizeof buf);
      if (n <= 0) {
        if (n < 0 && (errno == EINTR || errno == EAGAIN)) continue;
        break;
      }
      if (wr_all(1, buf, n) < 0) break;
    }
    if (in_open && (p[1].revents & (POLLIN | POLLHUP))) {
      int n = read(0, buf, sizeof buf);
      if (n <= 0) {
        if (n < 0 && errno == EINTR) continue;
        in_open = 0;
        pid_t depan = tcgetpgrp(m);
        if (depan > 0) kill(-depan, SIGHUP);
        kill(pid, SIGHUP);
      } else if (wr_all(m, buf, n) < 0) break;
    }
  }
  int st = 0;
  waitpid(pid, &st, 0);
  return WIFEXITED(st) ? WEXITSTATUS(st) : 128 + WTERMSIG(st);
}
