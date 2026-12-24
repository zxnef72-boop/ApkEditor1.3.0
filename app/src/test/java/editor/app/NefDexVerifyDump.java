package editor.app;

import java.io.File;
import java.nio.file.*;
import java.util.stream.Collectors;

public final class NefDexVerifyDump {
  public static void main(String[] args) throws Exception {
    int n = 0;
    for (Path f : Files.walk(Paths.get(args[0]))
        .filter(x -> x.toString().endsWith(".class"))
        .collect(Collectors.toList())) {
      try {
        NefDex.ClassInfo c = NefDex.read(f.toFile());
        byte[] dex = NefDexWriter.write(c);
        File out = new File(args[1], c.name.replace('/', '.') + ".dex");
        Files.write(out.toPath(), dex);
        out.setReadOnly();
        n++;
      } catch (Exception e) {
        // sudah dihitung di test corpus
      }
    }
    System.out.println("DEX corpus: " + n);
  }
}
