package editor.app;

import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;

public final class NefDexPoolTest {
  public static void main(String[] args) throws Exception {
    NefDexPool h = new NefDexPool();
    h.addType("Lnef/Hello;");
    h.addMethod("Lnef/Hello;", "main", "([Ljava/lang/String;)V");
    h.addMethod("Ljava/io/PrintStream;", "println", "(Ljava/lang/String;)V");
    h.addField("Ljava/lang/System;", "out", "Ljava/io/PrintStream;");
    check(h.methods.first().get(1).equals("println"), "urutan method");
    check(h.protos.first().equals("(Ljava/lang/String;)V"), "urutan proto");
    check(NefDexPool.shorty("(I[IJ)Ljava/lang/String;").equals("LILJ"),
        "shorty");

    NefDexPool p = new NefDexPool();
    int classes = 0;
    for (Path f : Files.walk(Paths.get(args[0]))
        .filter(x -> x.toString().endsWith(".class"))
        .collect(Collectors.toList())) {
      p.addClass(NefDex.read(f.toFile()));
      classes++;
    }
    check(p.types.size() < 65536 && p.methods.size() < 65536 &&
        p.fields.size() < 65536 && p.protos.size() < 65536, "batas 64K");

    System.out.println("POOL TEST OK: classes=" + classes +
        " strings=" + p.strings.size() + " types=" + p.types.size() +
        " protos=" + p.protos.size() + " fields=" + p.fields.size() +
        " methods=" + p.methods.size());
  }

  static void check(boolean ok, String name) {
    if (!ok)
      throw new RuntimeException("FAIL " + name);
  }
}
