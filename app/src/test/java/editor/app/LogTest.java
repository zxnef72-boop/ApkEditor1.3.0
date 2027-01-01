package editor.app;

import java.io.File;

public final class LogTest {
  public static void main(String[] args) throws Exception {
    File f = File.createTempFile("build", ".log");
    String log = new String(new char[5000]).replace('\0', 'x');
    String hasil = NefGame.potong(log, f);
    if (f.length() != 5000 || !hasil.startsWith("Log lengkap: " + f) || hasil.length() > 3200)
      throw new AssertionError("log salah");
    System.out.println("LOG OK");
  }
}
