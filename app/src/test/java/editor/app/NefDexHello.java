import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.Adler32;

public final class NefDexHello {
  static ByteBuffer b = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);

  public static void main(String[] args) throws Exception {
    String[] s = {"Ljava/io/PrintStream;", "Ljava/lang/Object;",
        "Ljava/lang/String;", "Ljava/lang/System;", "Lnef/Hello;",
        "NefDex OK", "V", "VL", "[Ljava/lang/String;", "main", "out",
        "println"};
    Arrays.sort(s);
    List<String> l = Arrays.asList(s);
    String[] t = {"Ljava/io/PrintStream;", "Ljava/lang/Object;",
        "Ljava/lang/String;", "Ljava/lang/System;", "Lnef/Hello;", "V",
        "[Ljava/lang/String;"};

    int stringIds = 0x70;
    int typeIds = stringIds + s.length * 4;
    int protoIds = typeIds + t.length * 4;
    int fieldIds = protoIds + 2 * 12;
    int methodIds = fieldIds + 8;
    int classDefs = methodIds + 2 * 8;
    int data = classDefs + 32;
    b.position(data);

    int code = b.position();
    u2(3, 1, 2, 0);
    u4(0, 8);
    u2(0x0062, 0);
    u2(0x011a, l.indexOf("NefDex OK"));
    u2(0x206e, 0, 0x0010);
    u2(0x000e);

    align();
    int list0 = b.position();
    u4(1);
    u2(2);
    align();
    int list1 = b.position();
    u4(1);
    u2(6);

    int[] str = new int[s.length];
    for (int i = 0; i < s.length; i++) {
      str[i] = b.position();
      uleb(s[i].length());
      b.put(s[i].getBytes("US-ASCII")).put((byte) 0);
    }

    int classData = b.position();
    uleb(0);
    uleb(0);
    uleb(1);
    uleb(0);
    uleb(1);
    uleb(9);
    uleb(code);

    align();
    int map = b.position();
    int[][] m = {{0, 1, 0}, {1, s.length, stringIds}, {2, t.length, typeIds},
        {3, 2, protoIds}, {4, 1, fieldIds}, {5, 2, methodIds},
        {6, 1, classDefs}, {0x2001, 1, code}, {0x1001, 2, list0},
        {0x2002, s.length, str[0]}, {0x2000, 1, classData},
        {0x1000, 1, map}};
    u4(m.length);
    for (int[] e : m) {
      u2(e[0], 0);
      u4(e[1], e[2]);
    }
    int size = b.position();

    b.position(stringIds);
    for (int off : str)
      u4(off);
    for (String type : t)
      u4(l.indexOf(type));
    u4(l.indexOf("VL"), 5, list0);
    u4(l.indexOf("VL"), 5, list1);
    u2(3, 0);
    u4(l.indexOf("out"));
    u2(0, 0);
    u4(l.indexOf("println"));
    u2(4, 1);
    u4(l.indexOf("main"));
    u4(4, 1, 1, 0, -1, 0, classData, 0);

    b.position(0);
    b.put("dex\n035\0".getBytes("US-ASCII"));
    b.position(32);
    u4(size, 0x70, 0x12345678, 0, 0, map, s.length, stringIds, t.length,
        typeIds, 2, protoIds, 1, fieldIds, 2, methodIds, 1, classDefs,
        size - data, data);

    MessageDigest sha = MessageDigest.getInstance("SHA-1");
    sha.update(b.array(), 32, size - 32);
    b.position(12);
    b.put(sha.digest());
    Adler32 sum = new Adler32();
    sum.update(b.array(), 12, size - 12);
    b.putInt(8, (int) sum.getValue());

    Path out = Paths.get(args[0]);
    Files.deleteIfExists(out);
    Files.write(out, Arrays.copyOf(b.array(), size));
    System.out.println("DEX ditulis: " + size + " byte");
  }

  static void u2(int... v) {
    for (int x : v)
      b.putShort((short) x);
  }

  static void u4(int... v) {
    for (int x : v)
      b.putInt(x);
  }

  static void uleb(int v) {
    while (v > 127) {
      b.put((byte) (v & 127 | 128));
      v >>>= 7;
    }
    b.put((byte) v);
  }

  static void align() {
    while (b.position() % 4 != 0)
      b.put((byte) 0);
  }
}
