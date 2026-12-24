package editor.app;

import java.io.File;
import java.io.IOException;
import java.util.List;

public final class NefDexTransferTest {

  static int passed;
  static int failed;

  public static void main(String[] args) throws Exception {
    NefDex.ClassInfo owner = NefDex.read(
        findClass(new File(".nef-test/project-classes")));
    currentOwner = owner;

    test("integer arithmetic", new int[] {
        4, 5, 96
    }, NefDexStack.Kind.INT, 1, 0);

    test("long arithmetic", new int[] {
        9, 10, 97
    }, NefDexStack.Kind.LONG, 1, 0);

    test("float arithmetic", new int[] {
        11, 12, 98
    }, NefDexStack.Kind.FLOAT, 1, 0);

    test("double arithmetic", new int[] {
        14, 15, 99
    }, NefDexStack.Kind.DOUBLE, 1, 0);

    test("integer subtraction", new int[] {
        4, 5, 100
    }, NefDexStack.Kind.INT, 1, 0);

    test("integer multiplication", new int[] {
        4, 5, 104
    }, NefDexStack.Kind.INT, 1, 0);

    test("integer division", new int[] {
        4, 5, 108
    }, NefDexStack.Kind.INT, 1, 0);

    test("integer remainder", new int[] {
        4, 5, 112
    }, NefDexStack.Kind.INT, 1, 0);

    test("integer negation", new int[] {
        4, 116
    }, NefDexStack.Kind.INT, 1, 0);

    test("integer shift", new int[] {
        4, 5, 120
    }, NefDexStack.Kind.INT, 1, 0);

    test("long shift", new int[] {
        9, 5, 121
    }, NefDexStack.Kind.LONG, 1, 0);

    test("integer bitwise", new int[] {
        4, 5, 126
    }, NefDexStack.Kind.INT, 1, 0);

    test("long bitwise", new int[] {
        9, 10, 127
    }, NefDexStack.Kind.LONG, 1, 0);

    test("int to long", new int[] {
        4, 133
    }, NefDexStack.Kind.LONG, 1, 0);

    test("long to double", new int[] {
        9, 138
    }, NefDexStack.Kind.DOUBLE, 1, 0);

    test("double to int", new int[] {
        14, 142
    }, NefDexStack.Kind.INT, 1, 0);

    test("int compare", new int[] {
        9, 10, 148
    }, NefDexStack.Kind.INT, 1, 0);

    test("bipush", new int[] {
        16, 7
    }, NefDexStack.Kind.INT, 1, 0);

    test("sipush", new int[] {
        17, 1, 44
    }, NefDexStack.Kind.INT, 1, 0);

    test("int local store-load-store", new int[] {
        3, 59, 26, 60
    }, null, 0, 2);

    test("long local store-load-store", new int[] {
        9, 63, 30, 65
    }, null, 0, 4);

    test("float local store-load-store", new int[] {
        11, 67, 34, 68
    }, null, 0, 2);

    test("double local store-load-store", new int[] {
        14, 71, 38, 73
    }, null, 0, 4);

    test("reference local store-load-store", new int[] {
        1, 75, 42, 76
    }, null, 0, 2);

    test("wide integer store-load", new int[] {
        3, 196, 54, 1, 0,
        196, 21, 1, 0
    }, NefDexStack.Kind.INT, 1, 257);

    test("wide iinc initialized local", new int[] {
        3, 196, 54, 1, 0,
        196, 132, 1, 0, 0, 2,
        196, 21, 1, 0
    }, NefDexStack.Kind.INT, 1, 257);

    expectFailure("stack underflow", new int[] {
        3, 96
    }, 0);

    expectFailure("wrong arithmetic type", new int[] {
        9, 96
    }, 0);

    expectFailure("local out of bounds", new int[] {
        26
    }, 0);

    expectFailure("uninitialized local load", new int[] {
        26
    }, 1);

    expectFailure("iinc uninitialized local", new int[] {
        132, 0, 1
    }, 1);

    expectFailure("wrong local type", new int[] {
        11, 67, 26
    }, 1);

    System.out.println();
    System.out.println("====== TRANSFER TEST ======");
    System.out.println("PASSED : " + passed);
    System.out.println("FAILED : " + failed);

    if (failed != 0)
      throw new Exception("Transfer test gagal");
  }

  static void test(
      String name,
      int[] bytes,
      NefDexStack.Kind expected,
      int expectedValues,
      int maxLocals) throws Exception {

    try {
      NefDex.Method method = method(maxLocals);
      NefDexStack.Frame frame =
          new NefDexStack.Frame(16, maxLocals);

      List<NefDexDecoder.Instruction> instructions =
          NefDexDecoder.decode(toBytes(bytes));

      NefDex.ClassInfo owner = currentOwner;

      for (NefDexDecoder.Instruction ins : instructions) {
        NefDexTransfer.apply(owner, method, frame, ins);
      }

      if (frame.valueCount() != expectedValues)
        throw new Exception("Jumlah stack salah: " + frame);

      if (expected != null &&
          (frame.valueCount() != 1 ||
           frame.peek().kind != expected))
        throw new Exception("Tipe stack salah: " + frame);

      passed++;
      System.out.println("PASS " + name);

    } catch (Exception e) {
      failed++;
      System.out.println("FAIL " + name + ": " + e.getMessage());
    }
  }

  static NefDex.ClassInfo currentOwner;

  static void expectFailure(
      String name, int[] bytes, int maxLocals)
      throws Exception {

    try {
      NefDex.Method method = method(maxLocals);
      NefDexStack.Frame frame = new NefDexStack.Frame(16);

      List<NefDexDecoder.Instruction> instructions =
          NefDexDecoder.decode(toBytes(bytes));

      for (NefDexDecoder.Instruction ins : instructions) {
        NefDexTransfer.apply(currentOwner, method, frame, ins);
      }

      failed++;
      System.out.println("FAIL " + name + ": seharusnya ditolak");

    } catch (IOException expected) {
      passed++;
      System.out.println("PASS " + name);
    }
  }

  static NefDex.Method method(int maxLocals) {
    NefDex.Method method = new NefDex.Method();
    method.maxLocals = maxLocals;
    method.maxStack = 16;
    return method;
  }

  static byte[] toBytes(int[] values) {
    byte[] result = new byte[values.length];

    for (int i = 0; i < values.length; i++)
      result[i] = (byte) values[i];

    return result;
  }

  static File findClass(File root) throws Exception {
    File[] files = root.listFiles();

    if (files == null)
      throw new Exception("Folder test tidak ditemukan");

    for (File file : files) {
      if (file.isDirectory()) {
        try {
          return findClass(file);
        } catch (Exception ignored) {}
      }

      if (file.isFile() && file.getName().endsWith(".class"))
        return file;
    }

    throw new Exception("Tidak ada class untuk pengujian");
  }
}
