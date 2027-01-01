package editor.app;

import java.io.*;
import java.nio.file.Files;
import java.util.zip.*;

public final class DobelTest {
  public static void main(String[] args) throws Exception {
    File dir = Files.createTempDirectory("dobel").toFile();
    File jar = new File(dir, "a.jar"), out = new File(dir, "cls");
    try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(jar))) {
      z.putNextEntry(new ZipEntry("nef/A.class"));
      z.write(1);
    }
    NefGame.bongkar(jar, out);
    try {
      NefGame.bongkar(jar, out);
    } catch (IOException e) {
      if (!e.getMessage().startsWith("Class dobel: nef/A.class")) throw e;
      System.out.println("DOBEL OK");
      return;
    }
    throw new AssertionError("class dobel lolos");
  }
}
