package editor.app;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class Debian {
  static final String URL_ROOTFS = "https://raw.githubusercontent.com/debuerreotype/docker-debian-artifacts/dist-arm64v8/trixie/oci/blobs/rootfs.tar.gz";

  final File bin, rfs, arsip, tanda;

  final String nama;

  Debian(File pd) {
    this(pd, "debian", URL_ROOTFS);
  }

  final String url;

  Debian(File pd, String nama, String url) {
    this.nama = nama;
    this.url = url;
    bin = new File(pd, "bin");
    rfs = new File(pd, "rootfs-" + nama);
    arsip = new File(pd, nama + ".tar.gz");
    tanda = new File(rfs, ".siap");
  }

  private String shell() {
    return new File(rfs, "usr/bin/bash").exists() || new File(rfs, "bin/bash").exists() ? "/bin/bash" : "/bin/sh";
  }

  boolean siap() {
    return tanda.exists() && new File(bin, "proot").exists();
  }

  List<String> ekstrak(String libDir) {
    List<String> tar = Arrays.asList("/system/bin/tar", "-xzf", arsip.getAbsolutePath(), "-C", rfs.getAbsolutePath());
    File nef = new File(libDir, "libnefroot.so");
    List<String> cmd = new ArrayList<String>();
    if (!nef.exists() || new File("/sdcard/pakai_proot").exists())
      cmd.addAll(Arrays.asList(new File(bin, "proot").getAbsolutePath(), "--link2symlink", "-0"));
    else
      cmd.addAll(Arrays.asList("/system/bin/sh", "-c", "exec \"$0\" \"$@\"", nef.getAbsolutePath()));
    cmd.addAll(tar);
    return cmd;
  }

  List<String> masuk() {
    return new ArrayList<String>(Arrays.asList(new File(bin, "proot").getAbsolutePath(), "--link2symlink", "-0",
        "--kill-on-exit", "-r", rfs.getAbsolutePath(), "-b", "/dev", "-b", "/proc", "-b", "/sys", "-b", "/sdcard",
        "-w", "/root", "/usr/bin/env", "-i", "HOME=/root", "USER=root", "LANG=C.UTF-8", "TERM=xterm-256color",
        "COLORTERM=truecolor", "NMAP_UNPRIVILEGED=1", "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin", shell()));
  }

  List<String> masuk(String libDir) {
    File nef = new File(libDir, "libnefroot.so");
    List<String> lama = masuk();
    if (!nef.exists() || new File("/sdcard/pakai_proot").exists()) return lama;
    List<String> baru = new ArrayList<String>(Arrays.asList("/system/bin/env",
        "NEFROOT_ROOT=" + rfs.getAbsolutePath(), "HOME=/root", "/system/bin/sh", "-c", "exec \"$0\" \"$@\"", nef.getAbsolutePath()));
    baru.addAll(lama.subList(lama.indexOf("/usr/bin/env"), lama.size()));
    return baru;
  }

  void hias() throws IOException {
    File rc = new File(rfs, "root/.bashrc");
    rc.getParentFile().mkdirs();
    banner(rc);
    if (rc.exists() && new String(java.nio.file.Files.readAllBytes(rc.toPath()), "UTF-8").contains("# prompt-spasi")) return;
    FileOutputStream o = new FileOutputStream(rc, true);
    try {
      o.write(("\n# prompt-spasi\n"
          + "PS1='\\[\\e[1;34m\\]\\w\\[\\e[0m\\] $ '\n"
          + "alias ls='ls --color=auto'\n"
          + "alias grep='grep --color=auto'\n").getBytes("UTF-8"));
    } finally {
      o.close();
    }
  }

  private void banner(File rc) throws IOException {
    if (rc.exists() && new String(java.nio.file.Files.readAllBytes(rc.toPath()), "UTF-8").contains("# banner-nef")) return;
    FileOutputStream o = new FileOutputStream(rc, true);
    try {
      o.write("\n# banner-nef\nnef_banner() {\n  local os ram k i n logo info\n  os=$(. /etc/os-release 2>/dev/null; echo \"$PRETTY_NAME\")\n  k=$(uname -r)\n  ram=$(awk '/^MemTotal/{t=$2}/^MemAvailable/{a=$2}END{printf \"%d/%d MB\",(t-a)/1024,t/1024}' /proc/meminfo 2>/dev/null)\n  mapfile -t logo <<'LOGO'\n      oyddddddyo\n   oyddddddddddddyo\n oyddd   ddddd  dddyo\noydddd    dddd  ddddyo\noydddd  d  ddd  ddddyo\noydddd  dd  dd  ddddyo\noydddd  ddd  d  ddddyo\noydddd  dddd    ddddyo\n oyddd  ddddd   dddyo\n   oyddddddddddddyo\n      oyddddddyo\nLOGO\n  info=(\"\" \"nef@editor\" \"----------\" \"OS   ${os:0:30}\" \"Kern ${k:0:30}\" \"CPU  $(uname -m)\" \"RAM  $ram\" \"Sh   bash ${BASH_VERSION%%(*}\")\n  echo\n  for i in \"${!logo[@]}\"; do\n    printf '\\033[1;34m%-22s\\033[0m %s' \"${logo[i]}\" \"${info[i]}\"\n    if [ \"$i\" = 9 ]; then\n      for n in 1 2 3 4 5 6 7; do printf '\\033[4%sm   ' $n; done\n      printf '\\033[0m'\n    fi\n    echo\n  done\n  echo\n}\nnef_banner\n".getBytes("UTF-8"));
    } finally {
      o.close();
    }
  }

  void konfig() throws IOException {
    tulis("etc/resolv.conf", "nameserver 8.8.8.8\nnameserver 1.1.1.1\n");
    tulis("etc/hosts", "127.0.0.1 localhost\n::1 localhost\n");
    tulis("etc/apt/apt.conf.d/99proot", "APT::Sandbox::User \"root\";\nAcquire::ForceIPv4 \"true\";\n");
    new File(rfs, "sdcard").mkdirs();
    new File(rfs, "root").mkdirs();
    tanda.createNewFile();
  }

  private void tulis(String nama, String isi) throws IOException {
    File f = new File(rfs, nama);
    f.getParentFile().mkdirs();
    f.delete();
    FileOutputStream o = new FileOutputStream(f);
    try {
      o.write(isi.getBytes("UTF-8"));
    } finally {
      o.close();
    }
  }
}
