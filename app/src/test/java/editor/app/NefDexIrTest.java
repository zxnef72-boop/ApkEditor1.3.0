package editor.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

public final class NefDexIrTest {
  static void expect(NefDex.ClassInfo owner, int[] code, String... want)
      throws Exception {
    NefDex.Method m = NefDexInvokeTest.method();
    byte[] b = new byte[code.length];
    for (int i = 0; i < code.length; i++)
      b[i] = (byte) code[i];
    NefDexFlow.FlowGraph g = NefDexFlow.build(b);
    NefDexStack.Frame[] in = new NefDexStack.Frame[g.blocks.size()];
    in[0] = NefDexStack.initialFrame(owner, m);
    List<NefDexIr.Op> ops = NefDexIr.build(owner, m,
        new NefDexAnalyzer.Result(g, in, in, 0, 0));
    String got = ops.toString();
    String expected = java.util.Arrays.toString(want);
    if (!got.equals(expected))
      throw new RuntimeException("FAIL " + got);
  }

  public static void main(String[] args) throws Exception {
    NefDex.ClassInfo t = new NefDex.ClassInfo();
    t.name = "T";
    NefDex.Method m = new NefDex.Method();
    m.name = "m";
    m.descriptor = "()V";
    m.accessFlags = 8;
    m.maxStack = 2;
    m.maxLocals = 2;

    List<NefDexIr.Op> ops = NefDexIr.build(t, m,
        NefDexExceptionTest.analyze(new int[] {4, 5, 96, 59, 26, 172}));
    String[] want = {
      "const d=2 s=[] #1", "const d=3 s=[] #2", "add-int d=2 s=[2, 3] #0",
      "move d=0 s=[2] #0", "move d=2 s=[0] #0", "return d=-1 s=[2] #0"
    };
    if (ops.size() != want.length)
      throw new RuntimeException("FAIL jumlah " + ops);
    for (int i = 0; i < want.length; i++)
      if (!ops.get(i).toString().equals(want[i]))
        throw new RuntimeException("FAIL " + ops.get(i));

    NefDex.ClassInfo k = NefDex.parse(NefDexInvokeTest.classBytes());
    expect(k, new int[] {42, 183, 0, 12, 187, 0, 4, 89, 183, 0, 12, 87,
        42, 180, 0, 8, 87, 4, 184, 0, 21, 87, 177},
        "move-object d=1 s=[0] #0", "invoke-direct d=-1 s=[1] #12",
        "new-instance d=1 s=[] #4", "move-object d=2 s=[1] #0",
        "invoke-direct d=-1 s=[2] #12", "move-object d=1 s=[0] #0",
        "iget d=1 s=[1] #8", "const d=1 s=[] #1",
        "invoke-static d=-1 s=[1] #21", "move-result d=1 s=[] #0",
        "return-void d=-1 s=[] #0");
    expect(k, new int[] {4, 5, 90, 177},
        "const d=1 s=[] #1", "const d=2 s=[] #2", "move d=3 s=[2] #0",
        "move d=2 s=[1] #0", "move d=1 s=[3] #0", "return-void d=-1 s=[] #0");

    expect(k, new int[] {4, 188, 10, 3, 46, 145, 87, 177},
        "const d=1 s=[] #1", "new-array-prim d=1 s=[1] #10",
        "const d=2 s=[] #0", "aget d=1 s=[1, 2] #0",
        "int-to-byte d=1 s=[1] #0", "return-void d=-1 s=[] #0");
    expect(k, new int[] {4, 188, 11, 3, 9, 80, 177},
        "const d=1 s=[] #1", "new-array-prim d=1 s=[1] #11",
        "const d=2 s=[] #0", "const-wide d=3 s=[] #0",
        "aput-wide d=-1 s=[3, 1, 2] #0", "return-void d=-1 s=[] #0");
    expect(k, new int[] {9, 10, 148, 177},
        "const-wide d=1 s=[] #0", "const-wide d=3 s=[] #1",
        "cmp-long d=1 s=[1, 3] #0", "return-void d=-1 s=[] #0");
    expect(k, new int[] {1, 192, 0, 4, 193, 0, 4, 5, 120, 177},
        "const d=1 s=[] #0", "check-cast d=1 s=[1] #4",
        "instance-of d=1 s=[1] #4", "const d=2 s=[] #2",
        "shl-int d=1 s=[1, 2] #0", "return-void d=-1 s=[] #0");
    expect(k, new int[] {4, 186, 0, 23, 0, 0, 177},
        "const d=1 s=[] #1", "indy d=-1 s=[1] #23",
        "move-result d=1 s=[] #0", "return-void d=-1 s=[] #0");

    int ok = 0, not = 0;
    Map<String, Integer> missing = new TreeMap<>();
    for (Path p : Files.walk(Paths.get(args[0]))
        .filter(x -> x.toString().endsWith(".class"))
        .collect(Collectors.toList())) {
      NefDex.ClassInfo c = NefDex.read(p.toFile());
      for (NefDex.Method method : c.methods) {
        if (method.code == null)
          continue;
        try {
          NefDexIr.build(c, method, NefDexAnalyzer.analyze(c, method));
          ok++;
        } catch (java.io.IOException e) {
          not++;
          missing.merge(e.getMessage(), 1, Integer::sum);
        }
      }
    }
    System.out.println("IR TEST OK: lengkap=" + ok + " belum=" + not);
    missing.entrySet().stream()
        .sorted((a, b) -> b.getValue() - a.getValue())
        .limit(8)
        .forEach(e -> System.out.println(e.getValue() + " : " + e.getKey()));
  }
}
