package editor.app;

import java.io.File;
import java.io.FileOutputStream;

public class TempelTest {
  static int gagal;

  static void cek(String nama, boolean ok) {
    System.out.println((ok ? "lolos " : "GAGAL ") + nama);
    if (!ok) gagal++;
  }

  static void tulis(File f, String s) throws Exception {
    FileOutputStream o = new FileOutputStream(f);
    o.write(s.getBytes("UTF-8"));
    o.close();
  }

  public static void main(String[] args) throws Exception {
    File r = new File(".nef-test/tmp-tempel").getAbsoluteFile();
    Tempel.hapus(r);
    File a = new File(r, "a"), sub = new File(a, "sub"), b = new File(r, "b"), c = new File(r, "c");
    sub.mkdirs();
    b.mkdirs();
    c.mkdirs();
    tulis(new File(sub, "x.txt"), "halo");

    cek("salin folder", Tempel.tempel(a, b, false) == null
        && new File(b, "a/sub/x.txt").length() == 4 && a.exists());
    tulis(new File(b, "a/sub/x.txt"), "beda isi");
    cek("tolak timpa", Tempel.tempel(a, b, false) != null
        && new File(b, "a/sub/x.txt").length() == 8);
    cek("tolak timpa saat potong", Tempel.tempel(a, b, true) != null && a.exists());
    cek("tolak ke diri sendiri", Tempel.tempel(a, a, false) != null);
    cek("tolak ke anaknya", Tempel.tempel(a, sub, true) != null && sub.exists());
    cek("potong folder", Tempel.tempel(a, c, true) == null
        && !a.exists() && new File(c, "a/sub/x.txt").length() == 4);
    File x = new File(c, "a/sub/x.txt");
    cek("salin file", Tempel.tempel(x, r, false) == null && new File(r, "x.txt").length() == 4);

    Runtime.getRuntime().exec(new String[] {"ln", "-s", x.getPath(), new File(c, "a/link").getPath()}).waitFor();
    cek("tolak salin symlink", Tempel.tempel(new File(c, "a"), r, false) != null
        && !new File(r, "a").exists());

    Tempel.hapus(r);
    System.out.println(gagal == 0 ? "tes tempel: lolos" : "tes tempel: " + gagal + " gagal");
  }
}
