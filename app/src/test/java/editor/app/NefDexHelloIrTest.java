package editor.app;

import java.io.File;

public final class NefDexHelloIrTest {
  public static void main(String[] args) throws Exception {
    NefDex.ClassInfo c = NefDex.read(new File(args[0]));
    for (NefDex.Method m : c.methods) {
      NefDexRegisters r = NefDexRegisters.of(c, m);
      System.out.println(c.name + "." + m.name + m.descriptor
          + " registers=" + r.registers + " ins=" + r.ins);
      for (NefDexIr.Op op : NefDexIr.build(c, m, NefDexAnalyzer.analyze(c, m)))
        System.out.println("  " + op.offset + ": " + op);
    }
  }
}
