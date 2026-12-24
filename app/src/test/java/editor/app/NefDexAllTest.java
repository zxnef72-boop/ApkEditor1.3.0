package editor.app;

import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;

public final class NefDexAllTest {
  public static void main(String[] args) throws Exception {
    List<NefDex.ClassInfo> all = new ArrayList<>();
    for (Path f : Files.walk(Paths.get(args[0]))
        .filter(x -> x.toString().endsWith(".class"))
        .collect(Collectors.toList())) {
      NefDex.ClassInfo c = NefDex.read(f.toFile());
      all.addAll(NefDexDesugar.desugar(c));
      all.add(c);
    }
    int notes = 0;
    for (NefDex.ClassInfo c : all)
      for (NefDex.Method m : c.methods)
        notes += m.annotations.size();
    System.out.println("anotasi=" + notes);
    byte[] dex = NefDexWriter.write(all);
    File out = new File(args[1]);
    Files.deleteIfExists(out.toPath());
    Files.write(out.toPath(), dex);
    out.setReadOnly();
    System.out.println("DEX gabungan: " + all.size() + " class, "
        + dex.length + " byte");
  }
}
