package editor.app;

import java.io.File;
import java.nio.file.*;

public final class NefDexWriterTest {
  public static void main(String[] args) throws Exception {
    byte[] dex = NefDexWriter.write(NefDex.read(new File(args[0])));
    Path out = Paths.get(args[1]);
    Files.deleteIfExists(out);
    Files.write(out, dex);
    out.toFile().setReadOnly();
    System.out.println("DEX ditulis: " + dex.length + " byte");
  }
}
