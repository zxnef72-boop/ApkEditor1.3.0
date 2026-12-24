package editor.app;

import java.io.*;
import java.util.*;

public final class NefDex {
  private NefDex() {}

  public static final class ConstantPoolEntry {
    public final int tag;
    public Object value;
    public int a;
    public int b;
    public int referenceKind;

    ConstantPoolEntry(int tag) {
      this.tag = tag;
    }

    @Override
    public String toString() {
      return "tag=" + tag +
          ", value=" + value +
          ", a=" + a +
          ", b=" + b +
          ", referenceKind=" + referenceKind;
    }
  }

  public static final class FieldInfo {
    public int constantIndex;
    public int accessFlags;
    public String name;
    public String descriptor;
  }

  public static final class ExceptionHandler {
    public int startPc;
    public int endPc;
    public int handlerPc;
    public int catchType;
  }

  public static final class BootstrapMethod {
    public int methodHandleIndex;
    public final List<Integer> arguments = new ArrayList<>();
  }

  public static final class Method {
    public int accessFlags;
    public String name;
    public String descriptor;
    public int maxStack;
    public int maxLocals;
    public byte[] code;
    public final List<String> annotations = new ArrayList<>();

    public final List<ExceptionHandler> exceptionTable =
        new ArrayList<>();
  }

  public static final class ClassInfo {
    public int minor;
    public int major;
    public int accessFlags;

    public String name;
    public String superName;

    public ConstantPoolEntry[] constantPool;

    // Dipertahankan untuk kompatibilitas API parser sebelumnya.
    public final List<String> interfaces = new ArrayList<>();
    public final List<String> constants = new ArrayList<>();
    public final List<FieldInfo> fields = new ArrayList<>();
    public final List<Method> methods = new ArrayList<>();
    public final List<BootstrapMethod> bootstrapMethods =
        new ArrayList<>();
  }

  public static ClassInfo read(File file) throws IOException {
    return parse(readBytes(file));
  }

  private static byte[] readBytes(File file) throws IOException {
    if (file == null || !file.isFile())
      throw new IOException("File ClassFile tidak ditemukan");

    ByteArrayOutputStream out = new ByteArrayOutputStream();

    try (InputStream in = new FileInputStream(file)) {
      byte[] buffer = new byte[8192];

      for (int n; (n = in.read(buffer)) != -1;) {
        out.write(buffer, 0, n);
      }
    }

    return out.toByteArray();
  }

  public static ClassInfo parse(byte[] data) throws IOException {
    if (data == null)
      throw new IOException("Data ClassFile null");

    DataInputStream in = new DataInputStream(
        new ByteArrayInputStream(data));

    if (in.readInt() != 0xCAFEBABE)
      throw new IOException("Magic ClassFile tidak valid");

    ClassInfo c = new ClassInfo();

    c.minor = in.readUnsignedShort();
    c.major = in.readUnsignedShort();

    int count = in.readUnsignedShort();

    if (count < 1)
      throw new IOException("Constant pool count tidak valid");

    ConstantPoolEntry[] cp = readConstantPool(in, count);
    c.constantPool = cp;

    for (int i = 1; i < count; i++) {
      ConstantPoolEntry entry = cp[i];

      if (entry != null && entry.value != null)
        c.constants.add(i + ": " + entry.value);
    }

    c.accessFlags = in.readUnsignedShort();

    int thisClass = in.readUnsignedShort();
    int parent = in.readUnsignedShort();

    c.name = className(cp, thisClass);
    c.superName = parent == 0 ? "" : className(cp, parent);

    int interfaceCount = in.readUnsignedShort();

    for (int i = 0; i < interfaceCount; i++) {
      c.interfaces.add(className(cp, in.readUnsignedShort()));
    }

    readFields(in, cp, c);
    readMethods(in, cp, c);
    readClassAttributes(in, cp, c);

    if (in.available() != 0)
      throw new IOException(
          "Data tersisa setelah ClassFile: " + in.available());

    return c;
  }

  private static ConstantPoolEntry[] readConstantPool(
      DataInputStream in, int count) throws IOException {

    ConstantPoolEntry[] cp = new ConstantPoolEntry[count];

    for (int i = 1; i < count; i++) {
      int tag = in.readUnsignedByte();
      ConstantPoolEntry e = new ConstantPoolEntry(tag);

      cp[i] = e;

      switch (tag) {
        case 1:
          e.value = in.readUTF();
          break;

        case 3:
          e.value = in.readInt();
          break;

        case 4:
          e.value = Float.intBitsToFloat(in.readInt());
          break;

        case 5:
          e.value = in.readLong();

          if (i + 1 >= count)
            throw new IOException("Long constant pool melewati batas");

          i++;
          break;

        case 6:
          e.value = Double.longBitsToDouble(in.readLong());

          if (i + 1 >= count)
            throw new IOException("Double constant pool melewati batas");

          i++;
          break;

        case 7:
        case 8:
        case 16:
        case 19:
        case 20:
          e.a = in.readUnsignedShort();
          break;

        case 9:
        case 10:
        case 11:
        case 12:
        case 17:
        case 18:
          e.a = in.readUnsignedShort();
          e.b = in.readUnsignedShort();
          break;

        case 15:
          e.referenceKind = in.readUnsignedByte();
          e.a = in.readUnsignedShort();
          break;

        default:
          throw new IOException(
              "Constant Pool tag tidak dikenal: " + tag);
      }
    }

    return cp;
  }

  private static void readFields(
      DataInputStream in,
      ConstantPoolEntry[] cp,
      ClassInfo c) throws IOException {

    int count = in.readUnsignedShort();

    for (int i = 0; i < count; i++) {
      FieldInfo field = new FieldInfo();

      field.accessFlags = in.readUnsignedShort();
      field.name = utf(cp, in.readUnsignedShort());
      field.descriptor = utf(cp, in.readUnsignedShort());

      int attrs = in.readUnsignedShort();
      for (int a = 0; a < attrs; a++) {
        String name = utf(cp, in.readUnsignedShort());
        byte[] payload = readAttributePayload(in);
        if ("ConstantValue".equals(name))
          field.constantIndex = input(payload).readUnsignedShort();
      }

      c.fields.add(field);
    }
  }

  private static void readMethods(
      DataInputStream in,
      ConstantPoolEntry[] cp,
      ClassInfo c) throws IOException {

    int count = in.readUnsignedShort();

    for (int i = 0; i < count; i++) {
      Method method = new Method();

      method.accessFlags = in.readUnsignedShort();
      method.name = utf(cp, in.readUnsignedShort());
      method.descriptor = utf(cp, in.readUnsignedShort());

      int attrs = in.readUnsignedShort();

      for (int a = 0; a < attrs; a++) {
        String name = utf(cp, in.readUnsignedShort());
        byte[] payload = readAttributePayload(in);

        if ("RuntimeVisibleAnnotations".equals(name)) {
          DataInputStream notes = input(payload);
          int total = notes.readUnsignedShort();
          for (int k = 0; k < total; k++) {
            method.annotations.add(utf(cp, notes.readUnsignedShort()));
            if (notes.readUnsignedShort() != 0)
              throw new IOException("Annotation berparameter belum didukung");
          }
        }
        if ("Code".equals(name)) {
          readCode(payload, cp, method);
        }
      }

      c.methods.add(method);
    }
  }

  private static void readCode(
      byte[] payload,
      ConstantPoolEntry[] cp,
      Method method) throws IOException {

    DataInputStream in = input(payload);

    method.maxStack = in.readUnsignedShort();
    method.maxLocals = in.readUnsignedShort();

    long length = Integer.toUnsignedLong(in.readInt());

    if (length > in.available())
      throw new IOException("Ukuran bytecode tidak valid");

    method.code = new byte[(int) length];
    in.readFully(method.code);

    int exceptionCount = in.readUnsignedShort();

    for (int i = 0; i < exceptionCount; i++) {
      ExceptionHandler handler = new ExceptionHandler();

      handler.startPc = in.readUnsignedShort();
      handler.endPc = in.readUnsignedShort();
      handler.handlerPc = in.readUnsignedShort();
      handler.catchType = in.readUnsignedShort();

      method.exceptionTable.add(handler);
    }

    skipAttributes(in, cp);

    if (in.available() != 0)
      throw new IOException("Data Code attribute tidak habis dibaca");
  }

  private static void readClassAttributes(
      DataInputStream in,
      ConstantPoolEntry[] cp,
      ClassInfo c) throws IOException {

    int count = in.readUnsignedShort();

    for (int i = 0; i < count; i++) {
      String name = utf(cp, in.readUnsignedShort());
      byte[] payload = readAttributePayload(in);

      if ("BootstrapMethods".equals(name)) {
        readBootstrapMethods(payload, c);
      }
    }
  }

  private static void readBootstrapMethods(
      byte[] payload,
      ClassInfo c) throws IOException {

    DataInputStream in = input(payload);

    int count = in.readUnsignedShort();

    for (int i = 0; i < count; i++) {
      BootstrapMethod method = new BootstrapMethod();

      method.methodHandleIndex = in.readUnsignedShort();

      int argumentCount = in.readUnsignedShort();

      for (int a = 0; a < argumentCount; a++) {
        method.arguments.add(in.readUnsignedShort());
      }

      c.bootstrapMethods.add(method);
    }

    if (in.available() != 0)
      throw new IOException(
          "Ukuran BootstrapMethods tidak cocok");
  }

  private static void skipAttributes(
      DataInputStream in,
      ConstantPoolEntry[] cp) throws IOException {

    int count = in.readUnsignedShort();

    for (int i = 0; i < count; i++) {
      int nameIndex = in.readUnsignedShort();

      // Pastikan nama attribute merupakan CONSTANT_Utf8.
      utf(cp, nameIndex);

      readAttributePayload(in);
    }
  }

  private static byte[] readAttributePayload(
      DataInputStream in) throws IOException {

    long size = Integer.toUnsignedLong(in.readInt());

    if (size > in.available() || size > Integer.MAX_VALUE)
      throw new IOException("Ukuran attribute tidak valid");

    byte[] payload = new byte[(int) size];
    in.readFully(payload);

    return payload;
  }

  private static DataInputStream input(byte[] data) {
    return new DataInputStream(new ByteArrayInputStream(data));
  }

  private static ConstantPoolEntry entry(
      ConstantPoolEntry[] cp, int index, int tag)
      throws IOException {

    if (index <= 0 || index >= cp.length ||
        cp[index] == null || cp[index].tag != tag) {
      throw new IOException(
          "Referensi constant pool tidak valid: " + index +
          ", tag yang diharapkan " + tag);
    }

    return cp[index];
  }

  public static String utf(
      ConstantPoolEntry[] cp, int index) throws IOException {

    Object value = entry(cp, index, 1).value;
    return (String) value;
  }

  public static String className(
      ConstantPoolEntry[] cp, int index) throws IOException {

    ConstantPoolEntry e = entry(cp, index, 7);
    return utf(cp, e.a);
  }

  public static ConstantPoolEntry constant(
      ClassInfo c, int index) throws IOException {

    if (c == null || c.constantPool == null ||
        index <= 0 || index >= c.constantPool.length ||
        c.constantPool[index] == null) {
      throw new IOException(
          "Indeks constant pool tidak valid: " + index);
    }

    return c.constantPool[index];
  }

  public static String report(ClassInfo c) {
    StringBuilder s = new StringBuilder();

    s.append("CLASS: ").append(c.name).append('\n');
    s.append("VERSION: ")
        .append(c.major).append('.').append(c.minor).append('\n');
    s.append("ACCESS FLAGS: ")
        .append(String.format("0x%04X", c.accessFlags)).append('\n');
    s.append("SUPER: ").append(c.superName).append('\n');
    s.append("INTERFACES: ").append(c.interfaces).append('\n');
    s.append("FIELDS: ").append(c.fields.size()).append('\n');
    s.append("CONSTANTS: ").append(c.constants.size()).append('\n');
    s.append("BOOTSTRAP METHODS: ")
        .append(c.bootstrapMethods.size()).append('\n');

    for (Method m : c.methods) {
      s.append("\nMETHOD: ")
          .append(m.name).append(m.descriptor).append('\n');

      s.append("ACCESS FLAGS: ")
          .append(String.format("0x%04X", m.accessFlags)).append('\n');

      s.append("STACK: ").append(m.maxStack)
          .append(" LOCALS: ").append(m.maxLocals).append('\n');

      s.append("EXCEPTION HANDLERS: ")
          .append(m.exceptionTable.size()).append('\n');

      if (m.code == null) {
        s.append("NO CODE\n");
        continue;
      }

      s.append("BYTECODE: ")
          .append(m.code.length).append(" bytes\n");

      for (int i = 0; i < m.code.length; i++) {
        if (i % 16 == 0)
          s.append(String.format("%04X: ", i));

        s.append(String.format("%02X ", m.code[i] & 255));

        if (i % 16 == 15 || i == m.code.length - 1)
          s.append('\n');
      }
    }

    return s.toString();
  }
}
