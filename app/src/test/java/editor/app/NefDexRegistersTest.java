package editor.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Collectors;

public final class NefDexRegistersTest {
  public static void main(String[] args) throws Exception {
    NefDex.ClassInfo t = new NefDex.ClassInfo();
    t.name = "T";
    NefDex.Method m = new NefDex.Method();
    m.name = "m";
    m.descriptor = "(IJ)V";
    m.accessFlags = 8;
    m.maxStack = 2;
    m.maxLocals = 4;

    NefDexRegisters r = NefDexRegisters.of(t, m);
    check(r.registers == 8 && r.ins == 3 && r.stack(0) == 4, "layout");
    check(r.entryMoves.size() == 2, "jumlah move");
    check(r.entryMoves.get(1).dest == 1 && r.entryMoves.get(1).src == 6 &&
        r.entryMoves.get(1).kind == NefDexStack.Kind.LONG, "move long");

    int methods = 0, big = 0;
    for (Path p : Files.walk(Paths.get(args[0]))
        .filter(x -> x.toString().endsWith(".class"))
        .collect(Collectors.toList())) {
      NefDex.ClassInfo c = NefDex.read(p.toFile());
      for (NefDex.Method method : c.methods) {
        if (method.code == null)
          continue;
        NefDexRegisters x = NefDexRegisters.of(c, method);
        for (NefDexRegisters.Move move : x.entryMoves)
          check(move.dest < move.src && move.src < x.registers, "move corpus");
        methods++;
        if (x.registers > 16)
          big++;
      }
    }
    System.out.println("REGISTER TEST OK: methods=" + methods +
        " lebihDari16=" + big);
  }

  static void check(boolean ok, String name) {
    if (!ok)
      throw new RuntimeException("FAIL " + name);
  }
}
