package editor.app;

import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;

public final class NefDexWriterCorpusTest {
  public static void main(String[] args) throws Exception {
    Map<String, Integer> errors = new TreeMap<>();
    int ok = 0, total = 0;
    for (Path f : Files.walk(Paths.get(args[0]))
        .filter(x -> x.toString().endsWith(".class"))
        .collect(Collectors.toList())) {
      total++;
      try {
        NefDexWriter.write(NefDex.read(f.toFile()));
        ok++;
      } catch (Exception e) {
        String key = e.getClass().getSimpleName() + ": " + e.getMessage();
        errors.merge(key, 1, Integer::sum);
      }
    }
    for (Map.Entry<String, Integer> e : errors.entrySet())
      System.out.println(e.getValue() + "x " + e.getKey());
    System.out.println("WRITER CORPUS: ok=" + ok + " gagal=" + (total - ok));
  }
}
