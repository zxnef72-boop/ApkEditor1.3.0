package editor.app;

import java.io.*;
import java.util.*;

/** Lambda (LambdaMetafactory) menjadi class biasa sebelum diubah ke DEX. */
public final class NefDexDesugar {

  private final List<byte[]> pool = new ArrayList<>();

  /** Mengubah c di tempat; hasilnya daftar class lambda tambahan. */
  public static List<NefDex.ClassInfo> desugar(NefDex.ClassInfo c)
      throws IOException {
    List<NefDex.ClassInfo> extra = new ArrayList<>();
    for (NefDex.Method m : new ArrayList<>(c.methods)) {
      if (m.code == null)
        continue;
      for (NefDexDecoder.Instruction ins : NefDexDecoder.decode(m.code)) {
        if (ins.opcode == 197) {
          multiArray(c, m, ins.offset);
          continue;
        }
        if (ins.opcode != 186)
          continue;
        String name = c.name + "$$NefLambda$" + extra.size();
        NefDex.ConstantPoolEntry indy = NefDex.constant(c,
            ins.operands[0] << 8 | ins.operands[1]);
        NefDex.ConstantPoolEntry nat = NefDex.constant(c, indy.b);
        NefDex.BootstrapMethod boot = c.bootstrapMethods.get(indy.a);
        NefDexStack.MemberRef factory = NefDexStack.resolveMemberRef(c,
            NefDex.constant(c, boot.methodHandleIndex).a);
        if (!factory.name.equals("metafactory"))
          throw new IOException("Bootstrap belum didukung: " + factory.name);
        String captured = NefDex.utf(c.constantPool, nat.b);
        extra.add(NefDex.parse(new NefDexDesugar().make(c, name,
            NefDex.utf(c.constantPool, nat.a), captured, boot)));
        int ref = addMethodRef(c, name, "create", captured);
        m.code[ins.offset] = (byte) 184;
        m.code[ins.offset + 1] = (byte) (ref >> 8);
        m.code[ins.offset + 2] = (byte) ref;
        m.code[ins.offset + 3] = 0;
        m.code[ins.offset + 4] = 0;
      }
    }
    for (NefDex.Method m : new ArrayList<>(c.methods))
      if ((m.accessFlags & 0x20) != 0 && m.code != null)
        unsync(c, m);
    return extra;
  }

  /** multianewarray menjadi panggilan method bantu (4 byte tetap 4 byte). */
  private static void multiArray(NefDex.ClassInfo c, NefDex.Method from, int at)
      throws IOException {
    int index = (from.code[at + 1] & 255) << 8 | (from.code[at + 2] & 255);
    int dims = from.code[at + 3] & 255;
    String type = NefDex.className(c.constantPool, index);
    String elem = type.substring(dims);
    int atype = "ZCFDBSIJ".indexOf(elem.charAt(0));
    int elemRef = atype >= 0 ? 0
        : add(c, 7, null, add(c, 1, internal(elem), 0, 0), 0);
    int getClass = addMethodRef(c, "java/lang/Object", "getClass",
        "()Ljava/lang/Class;");
    int component = addMethodRef(c, "java/lang/Class", "getComponentType",
        "()Ljava/lang/Class;");
    int create = addMethodRef(c, "java/lang/reflect/Array", "newInstance",
        "(Ljava/lang/Class;[I)Ljava/lang/Object;");

    NefDex.Method m = new NefDex.Method();
    m.accessFlags = 0x1009;
    m.name = "nef$array$" + c.methods.size();
    StringBuilder desc = new StringBuilder("(");
    for (int i = 0; i < dims; i++)
      desc.append('I');
    m.descriptor = desc.append(')').append(type).toString();
    m.maxLocals = dims;
    m.maxStack = 6;
    m.code = bytes(o -> {
      o.writeByte(3);
      if (atype >= 0) {
        o.writeByte(188);
        o.writeByte(atype + 4);
      } else {
        o.writeByte(189);
        o.writeShort(elemRef);
      }
      o.writeByte(182);
      o.writeShort(getClass);
      o.writeByte(182);
      o.writeShort(component);
      o.writeByte(16);
      o.writeByte(dims);
      o.writeByte(188);
      o.writeByte(10);
      for (int i = 0; i < dims; i++) {
        o.writeByte(89);
        o.writeByte(16);
        o.writeByte(i);
        o.writeByte(21);
        o.writeByte(i);
        o.writeByte(79);
      }
      o.writeByte(184);
      o.writeShort(create);
      o.writeByte(192);
      o.writeShort(index);
      o.writeByte(176);
    });
    c.methods.add(m);

    int ref = addMethodRef(c, c.name, m.name, m.descriptor);
    from.code[at] = (byte) 184;
    from.code[at + 1] = (byte) (ref >> 8);
    from.code[at + 2] = (byte) ref;
    from.code[at + 3] = 0;
  }

  /** Method synchronized menjadi pembungkus monitor-enter/exit. */
  private static void unsync(NefDex.ClassInfo c, NefDex.Method body)
      throws IOException {
    boolean isStatic = (body.accessFlags & 8) != 0;
    List<String> args = params(body.descriptor);
    String out = result(body.descriptor);
    int slots = isStatic ? 0 : 1;
    for (String d : args)
      slots += width(d);
    final int lock = slots;

    NefDex.Method w = new NefDex.Method();
    w.accessFlags = body.accessFlags & ~0x20;
    w.name = body.name;
    w.descriptor = body.descriptor;
    w.annotations.addAll(body.annotations);
    w.maxLocals = lock + 1;
    w.maxStack = lock + 4;
    body.annotations.clear();
    body.name = "nef$sync$" + body.name;
    body.accessFlags = body.accessFlags & ~0x25 | 0x1002;

    int self = add(c, 7, null, add(c, 1, c.name, 0, 0), 0);
    int getClass = addMethodRef(c, "java/lang/Object", "getClass",
        "()Ljava/lang/Class;");
    int component = addMethodRef(c, "java/lang/Class", "getComponentType",
        "()Ljava/lang/Class;");
    int ref = addMethodRef(c, c.name, body.name, body.descriptor);
    NefDex.ExceptionHandler e = new NefDex.ExceptionHandler();

    w.code = bytes(o -> {
      if (isStatic) {
        o.writeByte(3);
        o.writeByte(189);
        o.writeShort(self);
        o.writeByte(182);
        o.writeShort(getClass);
        o.writeByte(182);
        o.writeShort(component);
      } else {
        o.writeByte(42);
      }
      o.writeByte(89);
      o.writeByte(58);
      o.writeByte(lock);
      o.writeByte(194);
      e.startPc = o.size();
      int slot = 0;
      if (!isStatic) {
        o.writeByte(42);
        slot = 1;
      }
      for (String d : args) {
        load(o, d, slot);
        slot += width(d);
      }
      o.writeByte(isStatic ? 184 : 183);
      o.writeShort(ref);
      e.endPc = o.size();
      o.writeByte(25);
      o.writeByte(lock);
      o.writeByte(195);
      o.writeByte(out.equals("V") ? 177 : 172 + kind(out));
      e.handlerPc = o.size();
      o.writeByte(25);
      o.writeByte(lock);
      o.writeByte(195);
      o.writeByte(191);
    });
    w.exceptionTable.add(e);
    c.methods.add(w);
  }

  private static int add(NefDex.ClassInfo c, int tag, Object value, int a, int b) {
    int i = c.constantPool.length;
    c.constantPool = Arrays.copyOf(c.constantPool, i + 1);
    NefDex.ConstantPoolEntry e = new NefDex.ConstantPoolEntry(tag);
    e.value = value;
    e.a = a;
    e.b = b;
    c.constantPool[i] = e;
    return i;
  }

  private static int addMethodRef(NefDex.ClassInfo c, String owner,
      String name, String descriptor) {
    int type = add(c, 7, null, add(c, 1, owner, 0, 0), 0);
    int nat = add(c, 12, null, add(c, 1, name, 0, 0),
        add(c, 1, descriptor, 0, 0));
    return add(c, 10, null, type, nat);
  }

  /** Jembatan publik ke method private yang dipakai sebagai method reference. */
  private static String accessor(NefDex.ClassInfo c, NefDex.Method target)
      throws IOException {
    String name = "access$nef$" + target.name;
    for (NefDex.Method m : c.methods)
      if (m.name.equals(name) && m.descriptor.equals(target.descriptor))
        return name;
    boolean isStatic = (target.accessFlags & 8) != 0;
    int ref = addMethodRef(c, c.name, target.name, target.descriptor);
    List<String> args = params(target.descriptor);
    int slots = isStatic ? 0 : 1;
    for (String d : args)
      slots += width(d);
    String out = result(target.descriptor);

    NefDex.Method m = new NefDex.Method();
    m.accessFlags = isStatic ? 0x1009 : 0x1001;
    m.name = name;
    m.descriptor = target.descriptor;
    m.maxLocals = slots;
    m.maxStack = slots + 2;
    m.code = bytes(o -> {
      int slot = 0;
      if (!isStatic) {
        o.writeByte(42);
        slot = 1;
      }
      for (String d : args) {
        load(o, d, slot);
        slot += width(d);
      }
      o.writeByte(isStatic ? 184 : 183);
      o.writeShort(ref);
      o.writeByte(out.equals("V") ? 177 : 172 + kind(out));
    });
    c.methods.add(m);
    return name;
  }

  private interface Body {
    void write(DataOutputStream out) throws IOException;
  }

  private static byte[] bytes(Body body) throws IOException {
    ByteArrayOutputStream b = new ByteArrayOutputStream();
    body.write(new DataOutputStream(b));
    return b.toByteArray();
  }

  private int entry(byte[] data) {
    for (int i = 0; i < pool.size(); i++)
      if (Arrays.equals(pool.get(i), data))
        return i + 1;
    pool.add(data);
    return pool.size();
  }

  private int utf(String s) throws IOException {
    return entry(bytes(o -> {
      o.writeByte(1);
      o.writeUTF(s);
    }));
  }

  private int type(String name) throws IOException {
    int n = utf(name);
    return entry(bytes(o -> {
      o.writeByte(7);
      o.writeShort(n);
    }));
  }

  private int member(int tag, String owner, String name, String desc)
      throws IOException {
    int t = type(owner);
    int n = utf(name);
    int d = utf(desc);
    int nat = entry(bytes(o -> {
      o.writeByte(12);
      o.writeShort(n);
      o.writeShort(d);
    }));
    return entry(bytes(o -> {
      o.writeByte(tag);
      o.writeShort(t);
      o.writeShort(nat);
    }));
  }

  private static int width(String d) {
    return d.equals("J") || d.equals("D") ? 2 : 1;
  }

  private static int kind(String d) {
    switch (d.charAt(0)) {
      case 'J': return 1;
      case 'F': return 2;
      case 'D': return 3;
      case 'L': case '[': return 4;
      default: return 0;
    }
  }

  private static void load(DataOutputStream o, String d, int slot)
      throws IOException {
    o.writeByte(21 + kind(d));
    o.writeByte(slot);
  }

  private static String internal(String d) {
    return d.charAt(0) == 'L' ? d.substring(1, d.length() - 1) : d;
  }

  private static List<String> params(String desc) throws IOException {
    List<String> out = new ArrayList<>();
    for (NefDexStack.Type t : NefDexStack.parseMethodDescriptor(desc).parameters)
      out.add(t.descriptor);
    return out;
  }

  private static String result(String desc) throws IOException {
    return NefDexStack.parseMethodDescriptor(desc).returnType.descriptor;
  }

  private static void same(String from, String to) throws IOException {
    boolean refs = kind(from) == 4 && kind(to) == 4;
    if (!refs && !from.equals(to))
      throw new IOException("Adaptasi tipe lambda belum didukung: "
          + from + " ke " + to);
  }

  private byte[] make(NefDex.ClassInfo c, String self, String samName,
      String factory, NefDex.BootstrapMethod boot) throws IOException {
    String iface = internal(result(factory));
    List<String> captured = params(factory);
    String sam = NefDex.utf(c.constantPool,
        NefDex.constant(c, boot.arguments.get(0)).a);
    NefDex.ConstantPoolEntry handle = NefDex.constant(c, boot.arguments.get(1));
    String actual = NefDex.utf(c.constantPool,
        NefDex.constant(c, boot.arguments.get(2)).a);
    NefDexStack.MemberRef impl = NefDexStack.resolveMemberRef(c, handle.a);
    int refKind = handle.referenceKind;

    NefDex.Method hidden = null;
    if (impl.owner.equals(c.name))
      for (NefDex.Method m : c.methods)
        if (m.name.equals(impl.name) && m.descriptor.equals(impl.descriptor)
            && (m.accessFlags & 2) != 0)
          hidden = m;
    String implName = impl.name;
    if (hidden != null) {
      if (hidden.name.startsWith("lambda$"))
        hidden.accessFlags = hidden.accessFlags & ~2 | 1;
      else
        implName = accessor(c, hidden);
      if (refKind == 7)
        refKind = 5;
    }
    final String called = implName;
    if (refKind != 5 && refKind != 6 && refKind != 9)
      throw new IOException("Method handle belum didukung: " + refKind);

    List<String> fields = new ArrayList<>();
    for (int i = 0; i < captured.size(); i++)
      fields.add(captured.get(i));
    String init = factory.substring(0, factory.indexOf(')') + 1) + "V";

    int slots = 0;
    for (String d : captured)
      slots += width(d);
    int captureSlots = slots;

    byte[] ctor = bytes(o -> {
      o.writeByte(42);
      o.writeByte(183);
      o.writeShort(member(10, "java/lang/Object", "<init>", "()V"));
      int slot = 1;
      for (int i = 0; i < fields.size(); i++) {
        o.writeByte(42);
        load(o, fields.get(i), slot);
        o.writeByte(181);
        o.writeShort(member(9, self, "f" + i, fields.get(i)));
        slot += width(fields.get(i));
      }
      o.writeByte(177);
    });

    byte[] create = bytes(o -> {
      o.writeByte(187);
      o.writeShort(type(self));
      o.writeByte(89);
      int slot = 0;
      for (String d : fields) {
        load(o, d, slot);
        slot += width(d);
      }
      o.writeByte(183);
      o.writeShort(member(10, self, "<init>", init));
      o.writeByte(176);
    });

    List<String> target = new ArrayList<>(params(impl.descriptor));
    if (refKind != 6)
      target.add(0, "L" + impl.owner + ";");
    List<String> given = params(sam);
    List<String> wanted = params(actual);
    String from = result(impl.descriptor);
    String to = result(sam);

    final int invoke = refKind;
    byte[] call = bytes(o -> {
      int at = 0;
      for (int i = 0; i < fields.size(); i++) {
        o.writeByte(42);
        o.writeByte(180);
        o.writeShort(member(9, self, "f" + i, fields.get(i)));
        same(fields.get(i), target.get(at++));
      }
      int slot = 1;
      for (int i = 0; i < given.size(); i++) {
        load(o, given.get(i), slot);
        slot += width(given.get(i));
        String want = target.get(at++);
        same(wanted.get(i), want);
        if (kind(want) == 4 && !given.get(i).equals(want)) {
          o.writeByte(192);
          o.writeShort(type(internal(want)));
        }
      }
      o.writeByte(invoke == 5 ? 182 : invoke == 6 ? 184 : 185);
      o.writeShort(member(invoke == 9 ? 11 : 10,
          impl.owner, called, impl.descriptor));
      if (invoke == 9) {
        int count = 1;
        for (String d : params(impl.descriptor))
          count += width(d);
        o.writeByte(count);
        o.writeByte(0);
      }
      if (to.equals("V")) {
        if (!from.equals("V"))
          o.writeByte(width(from) == 2 ? 88 : 87);
        o.writeByte(177);
      } else {
        same(from, to);
        o.writeByte(172 + kind(to));
      }
    });

    int samSlots = 1;
    for (String d : given)
      samSlots += width(d);
    int stack = captureSlots + samSlots + 4;

    byte[][] methods = {
        method(0, "<init>", init, stack, 1 + captureSlots, ctor),
        method(8, "create", factory, stack, captureSlots, create),
        method(1, samName, sam, stack, samSlots, call)};
    byte[] fieldBytes = bytes(o -> {
      for (int i = 0; i < fields.size(); i++) {
        o.writeShort(0x10);
        o.writeShort(utf("f" + i));
        o.writeShort(utf(fields.get(i)));
        o.writeShort(0);
      }
    });
    int thisClass = type(self);
    int superClass = type("java/lang/Object");
    int ifaceClass = type(iface);

    return bytes(o -> {
      o.writeInt(0xCAFEBABE);
      o.writeInt(52);
      o.writeShort(pool.size() + 1);
      for (byte[] e : pool)
        o.write(e);
      o.writeShort(0x1030);
      o.writeShort(thisClass);
      o.writeShort(superClass);
      o.writeShort(1);
      o.writeShort(ifaceClass);
      o.writeShort(fields.size());
      o.write(fieldBytes);
      o.writeShort(methods.length);
      for (byte[] m : methods)
        o.write(m);
      o.writeShort(0);
    });
  }

  private byte[] method(int flags, String name, String desc, int stack,
      int locals, byte[] code) throws IOException {
    int n = utf(name);
    int d = utf(desc);
    int attr = utf("Code");
    return bytes(o -> {
      o.writeShort(flags);
      o.writeShort(n);
      o.writeShort(d);
      o.writeShort(1);
      o.writeShort(attr);
      o.writeInt(12 + code.length);
      o.writeShort(stack);
      o.writeShort(locals);
      o.writeInt(code.length);
      o.write(code);
      o.writeInt(0);
    });
  }
}
