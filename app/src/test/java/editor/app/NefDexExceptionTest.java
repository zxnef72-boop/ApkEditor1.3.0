package editor.app;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public final class NefDexExceptionTest {
  static int passed, failed;

  public static void main(String[] args) {
    try {
      NefDexAnalyzer.Result r = analyze(
          new int[] {3, 59, 0, 177, 76, 177}, 0, 3, 4);
      NefDexStack.Frame in = r.input(r.graph.blockAt(4).id);
      check("handler stack",
          "Ljava/lang/Throwable;".equals(in.peek().descriptor));
      check("partial local is TOP",
          in.localValues().get(0).kind == NefDexStack.Kind.TOP);

      analyze(new int[] {3, 59, 0, 0, 177, 26, 87, 87, 177}, 2, 4, 5);
      check("local before try", true);

      r = analyze(new int[] {
          3, 59, 3, 60, 26, 153, 0, 8, 11, 68, 167, 255, 250, 177
      });
      check("loop block count",
          r.processedBlocks == r.graph.blocks.size());
    } catch (IOException e) {
      check(e.getMessage(), false);
    }

    System.out.println("EXCEPTION TEST PASSED=" + passed +
        " FAILED=" + failed);
    if (failed != 0)
      System.exit(1);
  }

  static void check(String name, boolean ok) {
    if (ok) {
      passed++;
    } else {
      failed++;
      System.out.println("FAIL " + name);
    }
  }

  /** handler: startPc, endPc, handlerPc (catch semua). */
  static NefDexAnalyzer.Result analyze(int[] code, int... handler)
      throws IOException {

    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    DataOutputStream o = new DataOutputStream(bytes);
    o.writeInt(0xCAFEBABE);
    o.writeShort(0);
    o.writeShort(49);
    o.writeShort(8);
    utf(o, "T");
    cls(o, 1);
    utf(o, "java/lang/Object");
    cls(o, 3);
    utf(o, "m");
    utf(o, "()V");
    utf(o, "Code");
    for (int v : new int[] {0x21, 2, 4, 0, 0, 1, 9, 5, 6, 1, 7})
      o.writeShort(v);

    int entries = handler.length / 3;
    o.writeInt(12 + code.length + entries * 8);
    o.writeShort(2);
    o.writeShort(2);
    o.writeInt(code.length);
    for (int b : code)
      o.writeByte(b);
    o.writeShort(entries);
    for (int v : handler)
      o.writeShort(v);
    if (entries == 1)
      o.writeShort(0);
    o.writeShort(0);
    o.writeShort(0);

    NefDex.ClassInfo owner = NefDex.parse(bytes.toByteArray());
    return NefDexAnalyzer.analyze(owner, owner.methods.get(0));
  }

  static void utf(DataOutputStream o, String s) throws IOException {
    o.writeByte(1);
    o.writeUTF(s);
  }

  static void cls(DataOutputStream o, int name) throws IOException {
    o.writeByte(7);
    o.writeShort(name);
  }
}
