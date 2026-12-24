package editor.app;

import java.io.IOException;
import java.util.*;

/** Tabel ID DEX: string, type, proto, field, method (terurut). */
public final class NefDexPool {

  public final TreeSet<String> strings = new TreeSet<>();
  public final TreeSet<String> types = new TreeSet<>();
  public final TreeSet<String> protos = new TreeSet<>(NefDexPool::compareProto);
  public final TreeSet<List<String>> fields = new TreeSet<>((a, b) -> {
    int c = a.get(0).compareTo(b.get(0));
    if (c == 0)
      c = a.get(1).compareTo(b.get(1));
    return c != 0 ? c : a.get(2).compareTo(b.get(2));
  });
  public final TreeSet<List<String>> methods = new TreeSet<>((a, b) -> {
    int c = a.get(0).compareTo(b.get(0));
    if (c == 0)
      c = a.get(1).compareTo(b.get(1));
    return c != 0 ? c : compareProto(a.get(2), b.get(2));
  });

  private static int compareProto(String a, String b) {
    try {
      NefDexStack.MethodDescriptor x = NefDexStack.parseMethodDescriptor(a);
      NefDexStack.MethodDescriptor y = NefDexStack.parseMethodDescriptor(b);
      int c = x.returnType.descriptor.compareTo(y.returnType.descriptor);
      int n = Math.min(x.parameters.size(), y.parameters.size());
      for (int i = 0; c == 0 && i < n; i++)
        c = x.parameters.get(i).descriptor.compareTo(
            y.parameters.get(i).descriptor);
      return c != 0 ? c : x.parameters.size() - y.parameters.size();
    } catch (IOException e) {
      throw new IllegalArgumentException(e);
    }
  }

  public static String type(String internalName) {
    return internalName.startsWith("[")
        ? internalName : "L" + internalName + ";";
  }

  public static String shorty(String descriptor) throws IOException {
    NefDexStack.MethodDescriptor d =
        NefDexStack.parseMethodDescriptor(descriptor);
    StringBuilder s = new StringBuilder();
    s.append(shortChar(d.returnType.descriptor));
    for (NefDexStack.Type t : d.parameters)
      s.append(shortChar(t.descriptor));
    return s.toString();
  }

  private static char shortChar(String d) {
    return d.charAt(0) == '[' ? 'L' : d.charAt(0);
  }

  public void addType(String descriptor) {
    types.add(descriptor);
    strings.add(descriptor);
  }

  public void addProto(String descriptor) throws IOException {
    NefDexStack.MethodDescriptor d =
        NefDexStack.parseMethodDescriptor(descriptor);
    addType(d.returnType.descriptor);
    for (NefDexStack.Type t : d.parameters)
      addType(t.descriptor);
    strings.add(shorty(descriptor));
    protos.add(descriptor);
  }

  public void addField(String owner, String name, String descriptor) {
    addType(owner);
    addType(descriptor);
    strings.add(name);
    fields.add(Arrays.asList(owner, name, descriptor));
  }

  public void addMethod(String owner, String name, String descriptor)
      throws IOException {
    addType(owner);
    addProto(descriptor);
    strings.add(name);
    methods.add(Arrays.asList(owner, name, descriptor));
  }

  public void addClass(NefDex.ClassInfo c) throws IOException {
    String self = type(c.name);
    addType(self);
    if (!c.superName.isEmpty())
      addType(type(c.superName));
    for (String i : c.interfaces)
      addType(type(i));
    for (NefDex.FieldInfo f : c.fields)
      addField(self, f.name, f.descriptor);

    for (int i = 1; i < c.constantPool.length; i++) {
      NefDex.ConstantPoolEntry e = c.constantPool[i];
      if (e == null)
        continue;
      if (e.tag == 7) {
        addType(type(NefDex.className(c.constantPool, i)));
      } else if (e.tag == 8) {
        strings.add(NefDex.utf(c.constantPool, e.a));
      } else if (e.tag >= 9 && e.tag <= 11) {
        NefDexStack.MemberRef m = NefDexStack.resolveMemberRef(c, i);
        if (m.isField())
          addField(type(m.owner), m.name, m.descriptor);
        else
          addMethod(type(m.owner), m.name, m.descriptor);
      }
    }

    for (NefDex.Method m : c.methods) {
      addMethod(self, m.name, m.descriptor);
      for (String a : m.annotations)
        addType(a);
      if (m.code == null)
        continue;
      for (NefDexDecoder.Instruction ins : NefDexDecoder.decode(m.code)) {
        if (ins.opcode == 188) {
          addType("[" + "ZCFDBSIJ".charAt(ins.operands[0] - 4));
        } else if (ins.opcode == 189) {
          int index = (ins.operands[0] << 8) | ins.operands[1];
          addType("[" + type(NefDex.className(c.constantPool, index)));
        }
      }
    }
  }
}
