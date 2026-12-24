package editor.app;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import editor.app.NefDexStack.Kind;
import editor.app.NefDexStack.Value;

public final class NefDexInvokeTest {
  static NefDex.ClassInfo owner;
  static int passed, failed;

  public static void main(String[] args) throws Exception {
    owner = NefDex.parse(classBytes());

    ok("super init", frame(), null, 42, 183, 0, 12);
    ok("own putfield before super", frame(), null, 42, 4, 181, 0, 8);
    reject("undeclared putfield", "Diharapkan reference", frame(), 42, 4, 181, 0, 18);
    reject("virtual before super", "Diharapkan reference", frame(), 42, 182, 0, 15);
    ok("virtual after super", frame(), null, 42, 183, 0, 12, 42, 182, 0, 15);

    NefDexStack.Frame f = frame();
    Value u = Value.uninitialized("Ljava/lang/Object;", 0);
    f.push(u);
    f.push(u);
    ok("init replaces copies", f, Kind.REFERENCE, 183, 0, 12);

    f = frame();
    f.push(Value.uninitialized("LT;", 0));
    reject("init wrong class", "tidak cocok", f, 183, 0, 12);

    ok("invokestatic", frame(), Kind.INT, 4, 184, 0, 21);
    ok("invokeinterface", frame(), Kind.INT, 1, 4, 185, 0, 22, 2, 0);
    reject("wrong count", "Count", frame(), 1, 4, 185, 0, 22, 1, 0);
    reject("wrong arg type", "Tipe stack", frame(), 11, 184, 0, 21);
    reject("virtual on interface", "Tag member", frame(), 1, 4, 182, 0, 22);

    ok("new dup init", frame(), Kind.REFERENCE, 187, 0, 4, 89, 183, 0, 12);
    reject("virtual on new", "Diharapkan reference", frame(), 187, 0, 4, 182, 0, 15);
    ok("dup2 long", frame(), Kind.LONG, 9, 92);
    ok("dup_x2 over long", frame(), Kind.INT, 9, 4, 91);
    ok("dup2_x1 long", frame(), Kind.LONG, 4, 9, 93);
    ok("pop2 two ints", frame(), null, 4, 4, 88);
    ok("swap", frame(), Kind.FLOAT, 11, 4, 95);
    reject("dup long", "Category", frame(), 9, 89);
    reject("swap long", "category-1", frame(), 4, 9, 95);
    reject("pop long", "Category", frame(), 9, 87);

    ok("iaload", frame(), Kind.INT, 4, 188, 10, 3, 46);
    ok("iastore", frame(), null, 4, 188, 10, 3, 4, 79);
    ok("baload boolean", frame(), Kind.INT, 4, 188, 4, 3, 51);
    ok("aaload", frame(), Kind.REFERENCE, 4, 189, 0, 4, 3, 50);
    ok("aaload null", frame(), Kind.NULL, 1, 3, 50);
    ok("arraylength", frame(), Kind.INT, 4, 188, 10, 190);
    ok("instanceof", frame(), Kind.INT, 1, 193, 0, 4);
    ok("checkcast null", frame(), Kind.NULL, 1, 192, 0, 4);
    ok("monitorenter", frame(), null, 1, 194);
    reject("iaload on long[]", "Tipe array", frame(), 4, 188, 11, 3, 46);
    reject("aastore on int[]", "Tipe array", frame(), 4, 188, 10, 3, 1, 83);
    reject("iastore float", "Tipe stack", frame(), 4, 188, 10, 3, 11, 79);
    reject("arraylength on int", "Diharapkan reference", frame(), 4, 190);

    ok("invokedynamic", frame(), Kind.INT, 4, 186, 0, 23, 0, 0);
    reject("indy wrong arg", "Tipe stack", frame(), 11, 186, 0, 23, 0, 0);

    System.out.println("INVOKE TEST PASSED=" + passed + " FAILED=" + failed);
    if (failed != 0)
      System.exit(1);
  }

  static NefDex.Method method() {
    NefDex.Method m = new NefDex.Method();
    m.name = "<init>";
    m.descriptor = "()V";
    m.accessFlags = 1;
    m.maxStack = 8;
    m.maxLocals = 1;
    return m;
  }

  static NefDexStack.Frame frame() throws IOException {
    return NefDexStack.initialFrame(owner, method());
  }

  static void run(NefDexStack.Frame f, int[] code) throws IOException {
    byte[] b = new byte[code.length];
    for (int i = 0; i < code.length; i++)
      b[i] = (byte) code[i];
    for (NefDexDecoder.Instruction ins : NefDexDecoder.decode(b))
      NefDexTransfer.apply(owner, method(), f, ins);
  }

  static void ok(String name, NefDexStack.Frame f, Kind top, int... code) {
    try {
      run(f, code);
      if (top == null ? f.valueCount() != 0 : f.peek().kind != top)
        throw new IOException("stack salah: " + f);
      if (name.equals("super init") &&
          f.localValues().get(0).kind != Kind.REFERENCE)
        throw new IOException("this belum REFERENCE: " + f);
      passed++;
      System.out.println("PASS " + name);
    } catch (IOException e) {
      failed++;
      System.out.println("FAIL " + name + ": " + e.getMessage());
    }
  }

  static void reject(String name, String why, NefDexStack.Frame f, int... code) {
    try {
      run(f, code);
      failed++;
      System.out.println("FAIL " + name + ": seharusnya ditolak");
    } catch (IOException e) {
      if (String.valueOf(e.getMessage()).contains(why)) {
        passed++;
        System.out.println("PASS " + name);
      } else {
        failed++;
        System.out.println("FAIL " + name + ": " + e.getMessage());
      }
    }
  }

  static void utf(DataOutputStream o, String s) throws IOException {
    o.writeByte(1);
    o.writeUTF(s);
  }

  static void cls(DataOutputStream o, int name) throws IOException {
    o.writeByte(7);
    o.writeShort(name);
  }

  static void pair(DataOutputStream o, int tag, int a, int b) throws IOException {
    o.writeByte(tag);
    o.writeShort(a);
    o.writeShort(b);
  }

  static byte[] classBytes() throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    DataOutputStream o = new DataOutputStream(bytes);
    o.writeInt(0xCAFEBABE);
    o.writeShort(0);
    o.writeShort(52);
    o.writeShort(24);
    utf(o, "T");                    // 1
    cls(o, 1);                      // 2
    utf(o, "java/lang/Object");     // 3
    cls(o, 3);                      // 4
    utf(o, "f");                    // 5
    utf(o, "I");                    // 6
    pair(o, 12, 5, 6);              // 7
    pair(o, 9, 2, 7);               // 8
    utf(o, "<init>");               // 9
    utf(o, "()V");                  // 10
    pair(o, 12, 9, 10);             // 11
    pair(o, 10, 4, 11);             // 12
    utf(o, "g");                    // 13
    pair(o, 12, 13, 10);            // 14
    pair(o, 10, 2, 14);             // 15
    utf(o, "x");                    // 16
    pair(o, 12, 16, 6);             // 17
    pair(o, 9, 2, 17);              // 18
    utf(o, "(I)I");                 // 19
    pair(o, 12, 13, 19);            // 20
    pair(o, 10, 2, 20);             // 21
    pair(o, 11, 2, 20);             // 22
    pair(o, 18, 0, 20);             // 23
    for (int v : new int[] {0x21, 2, 4, 0, 1, 0, 5, 6, 0, 0, 0})
      o.writeShort(v);
    return bytes.toByteArray();
  }
}
