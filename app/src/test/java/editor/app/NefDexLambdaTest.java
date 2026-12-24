package editor.app;

import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;

public final class NefDexLambdaTest {
  public static void main(String[] args) throws Exception {
    int ok = 0, bad = 0;
    for (Path f : Files.walk(Paths.get(args[0]))
        .filter(x -> x.toString().endsWith(".class"))
        .collect(Collectors.toList())) {
      try {
        NefDex.ClassInfo c = NefDex.read(f.toFile());
        List<NefDex.ClassInfo> all = NefDexDesugar.desugar(c);
        all.add(c);
        for (NefDex.ClassInfo x : all) {
          byte[] dex = NefDexWriter.write(x);
          File out = new File(args[1], x.name.replace('/', '.') + ".dex");
          Files.deleteIfExists(out.toPath());
          Files.write(out.toPath(), dex);
          out.setReadOnly();
        }
        ok++;
      } catch (Exception e) {
        bad++;
        System.out.println(f.getFileName() + ": " + e.getMessage());
      }
    }
    System.out.println("DESUGAR+WRITER: ok=" + ok + " gagal=" + bad);
  }
}
