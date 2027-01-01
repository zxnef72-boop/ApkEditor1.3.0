package editor.app;

import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.MessageDigest;

/* Server kecil berhak shell, dijalankan app_process lewat adb. Hanya 127.0.0.1, wajib token. */
public class NshServer implements Runnable {
  static byte[] token;
  static String lib;
  final Socket s;

  NshServer(Socket s) { this.s = s; }

  public static void main(String[] args) throws Exception {
    String t = new BufferedReader(new InputStreamReader(System.in)).readLine();
    if (t == null || t.trim().length() < 32) {
      System.out.println("token tidak ada");
      return;
    }
    token = t.trim().getBytes("UTF-8");
    int port = Integer.parseInt(args[0]);
    lib = args[1];
    ServerSocket ss = new ServerSocket(port, 8, InetAddress.getByName("127.0.0.1"));
    System.out.println("NSH OK " + port);
    System.out.flush();
    while (true) new Thread(new NshServer(ss.accept())).start();
  }

  static String baris(InputStream in, int maks) throws IOException {
    StringBuilder b = new StringBuilder();
    int c;
    while ((c = in.read()) != '\n') {
      if (c < 0 || b.length() >= maks) throw new IOException("baris salah");
      b.append((char) c);
    }
    return b.toString();
  }

  static void ukuran(File f, String isi) throws IOException {
    File baru = new File(f.getPath() + ".baru");
    FileOutputStream o = new FileOutputStream(baru);
    o.write(isi.getBytes("UTF-8"));
    o.close();
    baru.renameTo(f);
  }

  public void run() {
    Process p = null;
    File sz = null;
    try {
      s.setSoTimeout(5000);
      final InputStream in = s.getInputStream();
      if (!MessageDigest.isEqual(token, baris(in, 128).getBytes("UTF-8"))) return;
      String minta = baris(in, 32);
      final boolean pty = minta.startsWith("pty ");
      ProcessBuilder pb;
      if (pty) {
        String[] u = minta.split(" ");
        int kolom = Integer.parseInt(u[1]), tinggi = Integer.parseInt(u[2]);
        sz = File.createTempFile("nsh", ".size", new File("/data/local/tmp"));
        ukuran(sz, kolom + " " + tinggi);
        s.setSoTimeout(0);
        pb = new ProcessBuilder(lib + "/libptyexec.so", sz.getPath(), "" + kolom, "" + tinggi, "/system/bin/sh");
        pb.environment().put("TERM", "xterm-256color");
        pb.environment().put("HOME", "/data/local/tmp");
        File rc = new File("/data/local/tmp/nsh.rc");
        ukuran(rc, ". /system/etc/mkshrc\nset +o emacs\n");
        pb.environment().put("ENV", rc.getPath());
      } else {
        int n = Integer.parseInt(minta);
        if (n < 0 || n > 65536) return;
        byte[] perintah = new byte[n];
        new DataInputStream(in).readFully(perintah);
        s.setSoTimeout(0);
        pb = new ProcessBuilder("/system/bin/sh", "-c", new String(perintah, "UTF-8"));
      }
      pb.redirectErrorStream(true);
      p = pb.start();
      final OutputStream masuk = p.getOutputStream();
      final File fsz = sz;
      Thread t = new Thread(new Runnable() {
        public void run() {
          byte[] b = new byte[4096];
          int r;
          try {
            if (pty) {
              DataInputStream d = new DataInputStream(in);
              int jenis;
              while ((jenis = d.read()) != -1) {
                byte[] isi = new byte[d.readUnsignedShort()];
                d.readFully(isi);
                if (jenis == 1) ukuran(fsz, new String(isi, "UTF-8"));
                else {
                  masuk.write(isi);
                  masuk.flush();
                }
              }
            } else {
              while ((r = in.read(b)) != -1) {
                masuk.write(b, 0, r);
                masuk.flush();
              }
            }
          } catch (IOException e) {
          }
          try { masuk.close(); } catch (IOException e) {}
        }
      });
      t.setDaemon(true);
      t.start();
      DataOutputStream keluar = new DataOutputStream(s.getOutputStream());
      InputStream hasil = p.getInputStream();
      byte[] b = new byte[8192];
      int r;
      while ((r = hasil.read(b)) != -1) {
        if (r == 0) continue;
        keluar.writeInt(r);
        keluar.write(b, 0, r);
        keluar.flush();
      }
      int kode = p.waitFor();
      keluar.writeInt(0);
      keluar.write(kode);
      keluar.flush();
    } catch (Exception e) {
    } finally {
      if (p != null) p.destroy();
      if (sz != null) sz.delete();
      try { s.close(); } catch (IOException e) {}
    }
  }
}
