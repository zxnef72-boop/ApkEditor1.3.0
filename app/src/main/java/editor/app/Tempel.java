package editor.app;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

final class Tempel {
  static String tempel(File asal, File ke, boolean potong) {
    File t = new File(ke, asal.getName());
    try {
      if (!asal.exists()) return "Sumber sudah tidak ada";
      if (!ke.isDirectory()) return "Tujuan bukan folder";
      if (ada(t)) return "Nama sudah ada di tujuan";
      if (asal.isDirectory() && !tautan(asal)) {
        String a = asal.getCanonicalPath();
        String k = ke.getCanonicalPath();
        if (k.equals(a) || k.startsWith(a + "/")) return "Tidak bisa tempel folder ke dalam dirinya sendiri";
      }
      if (potong && asal.renameTo(t)) return null;
      if (adaTautan(asal)) return "Berisi symlink, tidak bisa disalin";
      if (!(asal.isDirectory() ? t.mkdir() : t.createNewFile())) return "Gagal membuat " + t.getName();
    } catch (IOException e) {
      return "Gagal: " + e.getMessage();
    }
    try {
      isi(asal, t);
    } catch (IOException e) {
      hapus(t);
      return "Gagal menyalin: " + e.getMessage();
    }
    if (potong && !hapus(asal)) return "Tersalin, tapi sumber gagal dihapus";
    return null;
  }

  static boolean ada(File f) {
    if (f.exists()) return true;
    String[] n = f.getParentFile().list();
    if (n != null) for (String s : n) if (s.equals(f.getName())) return true;
    return false;
  }

  static boolean tautan(File f) throws IOException {
    File a = f.getAbsoluteFile();
    File g = new File(a.getParentFile().getCanonicalFile(), a.getName());
    return !g.getCanonicalPath().equals(g.getPath());
  }

  static boolean adaTautan(File f) throws IOException {
    if (tautan(f)) return true;
    if (!f.isDirectory()) return false;
    File[] k = f.listFiles();
    if (k == null) throw new IOException("tidak bisa membaca " + f.getName());
    for (File x : k) if (adaTautan(x)) return true;
    return false;
  }

  static void isi(File a, File b) throws IOException {
    if (a.isDirectory()) {
      File[] k = a.listFiles();
      if (k == null) throw new IOException("tidak bisa membaca " + a.getName());
      for (File x : k) {
        File y = new File(b, x.getName());
        if (x.isDirectory() && !y.mkdir()) throw new IOException("tidak bisa membuat " + y.getName());
        isi(x, y);
      }
      return;
    }
    try (FileInputStream in = new FileInputStream(a); FileOutputStream o = new FileOutputStream(b)) {
      byte[] buf = new byte[65536];
      int n;
      while ((n = in.read(buf)) != -1) o.write(buf, 0, n);
    }
  }

  static boolean hapus(File f) {
    try {
      if (f.isDirectory() && !tautan(f)) {
        File[] k = f.listFiles();
        if (k != null) for (File x : k) hapus(x);
      }
    } catch (IOException e) {
      return false;
    }
    return f.delete();
  }
}
