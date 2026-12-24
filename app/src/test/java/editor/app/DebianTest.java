package editor.app;

import java.io.File;
import java.nio.file.Files;

public class DebianTest {
  static void cek(boolean ok, String pesan) {
    if (!ok) throw new AssertionError(pesan);
  }

  public static void main(String[] args) throws Exception {
    File pd = Files.createTempDirectory("pd").toFile();
    Debian d = new Debian(pd);
    cek(!d.siap(), "belum dipasang");
    cek(d.rfs.getName().equals("rootfs-debian"), "folder harus terpisah");
    cek(d.masuk().contains(d.rfs.getAbsolutePath()), "masuk ke rootfs debian");
    cek(d.masuk().contains("NMAP_UNPRIVILEGED=1"), "nmap tanpa root");
    d.bin.mkdirs();
    new File(d.bin, "proot").createNewFile();
    cek(!d.siap(), "tanpa konfig belum siap");
    d.konfig();
    cek(d.siap(), "siap setelah konfig");
    d.hias();
    d.hias();
    String rc = new String(Files.readAllBytes(new File(d.rfs, "root/.bashrc").toPath()), "UTF-8");
    cek(rc.indexOf("# prompt-spasi") == rc.lastIndexOf("# prompt-spasi") && rc.contains("PS1="), "prompt sekali saja");
    cek(rc.contains("# banner-nef") && rc.indexOf("# banner-nef") == rc.lastIndexOf("# banner-nef"), "banner sekali saja");
    System.out.println("tes debian: lolos");
  }
}
