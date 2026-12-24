package editor.app;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.Adler32;

/** Encoder + writer DEX 035, satu class (tahap awal). */
public final class NefDexWriter {
  private final ByteBuffer b =
      ByteBuffer.allocate(1 << 24).order(ByteOrder.LITTLE_ENDIAN);
  private NefDex.ClassInfo c;
  private final List<NefDex.ClassInfo> classes;
  private final List<String> strings, types, protos;
  private final List<List<String>> fields, methods;

  private NefDexWriter(List<NefDex.ClassInfo> input) throws IOException {
    NefDexPool p = new NefDexPool();
    Map<String, NefDex.ClassInfo> all = new LinkedHashMap<>();
    for (NefDex.ClassInfo x : input) {
      if (x.superName.isEmpty())
        throw new IOException("Class tanpa super belum didukung: " + x.name);
      if (all.put(x.name, x) != null)
        throw new IOException("Class dobel: " + x.name);
      p.addClass(x);
    }
    classes = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (NefDex.ClassInfo x : all.values())
      order(x, all, seen);
    strings = new ArrayList<>(p.strings);
    types = new ArrayList<>(p.types);
    protos = new ArrayList<>(p.protos);
    fields = new ArrayList<>(p.fields);
    methods = new ArrayList<>(p.methods);
  }

  /** Superclass dan interface harus muncul lebih dulu di class_defs. */
  private void order(NefDex.ClassInfo x, Map<String, NefDex.ClassInfo> all,
      Set<String> seen) {
    if (x == null || !seen.add(x.name))
      return;
    order(all.get(x.superName), all, seen);
    for (String i : x.interfaces)
      order(all.get(i), all, seen);
    classes.add(x);
  }

  public static byte[] write(NefDex.ClassInfo c) throws Exception {
    return write(Collections.singletonList(c));
  }

  public static byte[] write(List<NefDex.ClassInfo> list) throws Exception {
    return new NefDexWriter(list).build();
  }

  private static <T> int idx(List<T> list, T item) throws IOException {
    int i = list.indexOf(item);
    if (i < 0 || i > 65535)
      throw new IOException("Indeks pool tidak valid: " + item);
    return i;
  }

  private byte[] build() throws Exception {
    int count = classes.size();
    int stringIds = 0x70;
    int typeIds = stringIds + strings.size() * 4;
    int protoIds = typeIds + types.size() * 4;
    int fieldIds = protoIds + protos.size() * 12;
    int methodIds = fieldIds + fields.size() * 8;
    int classDefs = methodIds + methods.size() * 8;
    int data = classDefs + 32 * count;
    b.position(data);

    List<TreeMap<Integer, Integer>> directs = new ArrayList<>();
    List<TreeMap<Integer, Integer>> virtuals = new ArrayList<>();
    Map<Integer, Integer> flags = new HashMap<>();
    int codeCount = 0, firstCode = 0;
    for (NefDex.ClassInfo x : classes) {
      c = x;
      TreeMap<Integer, Integer> direct = new TreeMap<>();
      TreeMap<Integer, Integer> virtual = new TreeMap<>();
      for (NefDex.Method m : c.methods) {
        int id = idx(methods,
            Arrays.asList(NefDexPool.type(c.name), m.name, m.descriptor));
        if ((m.accessFlags & 0x20) != 0)
          throw new IOException("synchronized belum didukung: " + c.name);
        if ((c.accessFlags & 0x200) != 0 && m.code != null
            && !m.name.equals("<clinit>"))
          throw new IOException("Method default/static interface belum didukung");
        int off = 0;
        if (m.code != null) {
          align();
          off = b.position();
          if (codeCount++ == 0)
            firstCode = off;
          code(m);
        }
        boolean init = m.name.startsWith("<");
        flags.put(id, m.accessFlags | (init ? 0x10000 : 0));
        (init || (m.accessFlags & 0x000a) != 0 ? direct : virtual).put(id, off);
      }
      directs.add(direct);
      virtuals.add(virtual);
    }

    Map<String, Integer> lists = new LinkedHashMap<>();
    int[] params = new int[protos.size()];
    for (int i = 0; i < params.length; i++) {
      List<String> names = new ArrayList<>();
      for (NefDexStack.Type t :
          NefDexStack.parseMethodDescriptor(protos.get(i)).parameters)
        names.add(t.descriptor);
      params[i] = typeList(lists, names);
    }
    int[] interfaces = new int[count];
    for (int i = 0; i < count; i++) {
      List<String> names = new ArrayList<>();
      for (String name : classes.get(i).interfaces)
        names.add(NefDexPool.type(name));
      interfaces[i] = typeList(lists, names);
    }

    int[] str = new int[strings.size()];
    for (int i = 0; i < str.length; i++) {
      str[i] = b.position();
      uleb(strings.get(i).length());
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      new DataOutputStream(out).writeUTF(strings.get(i));
      byte[] utf = out.toByteArray();
      b.put(utf, 2, utf.length - 2).put((byte) 0);
    }

    int[] classData = new int[count];
    for (int i = 0; i < count; i++) {
      c = classes.get(i);
      TreeMap<Integer, Integer> statics = new TreeMap<>();
      TreeMap<Integer, Integer> instances = new TreeMap<>();
      for (NefDex.FieldInfo f : c.fields) {
        int id = idx(fields,
            Arrays.asList(NefDexPool.type(c.name), f.name, f.descriptor));
        ((f.accessFlags & 0x0008) != 0 ? statics : instances).put(id, f.accessFlags);
      }
      classData[i] = b.position();
      uleb(statics.size());
      uleb(instances.size());
      uleb(directs.get(i).size());
      uleb(virtuals.get(i).size());
      for (TreeMap<Integer, Integer> group : Arrays.asList(statics, instances)) {
        int last = 0;
        for (Map.Entry<Integer, Integer> e : group.entrySet()) {
          uleb(e.getKey() - last);
          last = e.getKey();
          uleb(e.getValue());
        }
      }
      for (TreeMap<Integer, Integer> group :
          Arrays.asList(directs.get(i), virtuals.get(i))) {
        int last = 0;
        for (Map.Entry<Integer, Integer> e : group.entrySet()) {
          uleb(e.getKey() - last);
          last = e.getKey();
          uleb(flags.get(last));
          uleb(e.getValue());
        }
      }
    }

    int[] values = new int[count];
    int valueCount = 0, firstValue = 0;
    for (int i = 0; i < count; i++) {
      c = classes.get(i);
      TreeMap<Integer, NefDex.FieldInfo> ordered = new TreeMap<>();
      for (NefDex.FieldInfo f : c.fields)
        if ((f.accessFlags & 0x0008) != 0)
          ordered.put(idx(fields, Arrays.asList(
              NefDexPool.type(c.name), f.name, f.descriptor)), f);
      List<NefDex.FieldInfo> list = new ArrayList<>(ordered.values());
      int used = 0;
      for (int k = 0; k < list.size(); k++)
        if (list.get(k).constantIndex != 0)
          used = k + 1;
      if (used == 0)
        continue;
      values[i] = b.position();
      if (valueCount++ == 0)
        firstValue = values[i];
      uleb(used);
      for (NefDex.FieldInfo f : list.subList(0, used))
        value(f);
    }

    Map<String, Integer> notes = new LinkedHashMap<>();
    for (NefDex.ClassInfo x : classes)
      for (NefDex.Method m : x.methods)
        for (String a : m.annotations)
          if (!notes.containsKey(a)) {
            notes.put(a, b.position());
            b.put((byte) 1);
            uleb(idx(types, a));
            uleb(0);
          }
    Map<List<Integer>, Integer> sets = new LinkedHashMap<>();
    List<TreeMap<Integer, List<Integer>>> marked = new ArrayList<>();
    for (NefDex.ClassInfo x : classes) {
      TreeMap<Integer, List<Integer>> found = new TreeMap<>();
      for (NefDex.Method m : x.methods) {
        if (m.annotations.isEmpty())
          continue;
        TreeMap<Integer, Integer> byType = new TreeMap<>();
        for (String a : m.annotations)
          byType.put(idx(types, a), notes.get(a));
        List<Integer> set = new ArrayList<>(byType.values());
        if (!sets.containsKey(set)) {
          align();
          sets.put(set, b.position());
          u4(set.size());
          for (int off : set)
            u4(off);
        }
        found.put(idx(methods, Arrays.asList(
            NefDexPool.type(x.name), m.name, m.descriptor)), set);
      }
      marked.add(found);
    }
    int[] directory = new int[count];
    int dirCount = 0, firstDir = 0;
    for (int i = 0; i < count; i++) {
      if (marked.get(i).isEmpty())
        continue;
      align();
      directory[i] = b.position();
      if (dirCount++ == 0)
        firstDir = directory[i];
      u4(0, 0, marked.get(i).size(), 0);
      for (Map.Entry<Integer, List<Integer>> e : marked.get(i).entrySet())
        u4(e.getKey(), sets.get(e.getValue()));
    }

    align();
    int map = b.position();
    int[][] items = {{0, 1, 0},
        {1, strings.size(), stringIds}, {2, types.size(), typeIds},
        {3, protos.size(), protoIds}, {4, fields.size(), fieldIds},
        {5, methods.size(), methodIds}, {6, count, classDefs},
        {0x2001, codeCount, firstCode},
        {0x1001, lists.size(), lists.isEmpty() ? 0 : lists.values().iterator().next()},
        {0x2002, str.length, str[0]}, {0x2000, count, classData[0]},
        {0x2005, valueCount, firstValue},
        {0x2004, notes.size(), notes.isEmpty() ? 0 : notes.values().iterator().next()},
        {0x1003, sets.size(), sets.isEmpty() ? 0 : sets.values().iterator().next()},
        {0x2006, dirCount, firstDir}, {0x1000, 1, map}};
    int n = 0;
    for (int[] e : items)
      if (e[1] > 0)
        n++;
    u4(n);
    for (int[] e : items)
      if (e[1] > 0) {
        u2(e[0], 0);
        u4(e[1], e[2]);
      }
    int size = b.position();

    b.position(stringIds);
    for (int off : str)
      u4(off);
    for (String t : types)
      u4(idx(strings, t));
    for (int i = 0; i < protos.size(); i++)
      u4(idx(strings, NefDexPool.shorty(protos.get(i))),
          idx(types, NefDexStack.parseMethodDescriptor(protos.get(i)).returnType.descriptor),
          params[i]);
    for (List<String> f : fields) {
      u2(idx(types, f.get(0)), idx(types, f.get(2)));
      u4(idx(strings, f.get(1)));
    }
    for (List<String> m : methods) {
      u2(idx(types, m.get(0)), idx(protos, m.get(2)));
      u4(idx(strings, m.get(1)));
    }
    for (int i = 0; i < count; i++) {
      NefDex.ClassInfo x = classes.get(i);
      u4(idx(types, NefDexPool.type(x.name)), x.accessFlags & ~0x20,
          idx(types, NefDexPool.type(x.superName)), interfaces[i], -1, directory[i],
          classData[i], values[i]);
    }

    b.position(0);
    b.put("dex\n035\0".getBytes("US-ASCII"));
    b.position(32);
    u4(size, 0x70, 0x12345678, 0, 0, map,
        strings.size(), stringIds, types.size(), typeIds,
        protos.size(), protos.isEmpty() ? 0 : protoIds,
        fields.size(), fields.isEmpty() ? 0 : fieldIds,
        methods.size(), methods.isEmpty() ? 0 : methodIds,
        count, classDefs, size - data, data);

    MessageDigest sha = MessageDigest.getInstance("SHA-1");
    sha.update(b.array(), 32, size - 32);
    b.position(12);
    b.put(sha.digest());
    Adler32 sum = new Adler32();
    sum.update(b.array(), 12, size - 12);
    b.putInt(8, (int) sum.getValue());
    return Arrays.copyOf(b.array(), size);
  }

  private int typeList(Map<String, Integer> lists, List<String> names)
      throws IOException {
    if (names.isEmpty())
      return 0;
    String key = String.join("", names);
    Integer off = lists.get(key);
    if (off == null) {
      align();
      off = b.position();
      u4(names.size());
      for (String name : names)
        u2(idx(types, name));
      lists.put(key, off);
    }
    return off;
  }

  private void code(NefDex.Method m) throws IOException {
    NefDexRegisters r = NefDexRegisters.of(c, m);
    List<Integer> u = new ArrayList<>();

    List<NefDexIr.Op> ops =
        NefDexIr.build(c, m, NefDexAnalyzer.analyze(c, m));
    int shift = 0;
    if (r.registers > 16) {
      shift = 4;
      for (NefDexIr.Op o : ops)
        if (o.name.startsWith("invoke-"))
          shift = Math.max(shift, 1 + NefDexStack.parseMethodDescriptor(
              NefDexStack.resolveMemberRef(c, (int) o.literal).descriptor)
              .parameterSlots());
    }

    int reg = 0;
    if ((m.accessFlags & 0x0008) == 0) {
      move(u, 0x08, shift + reg, shift + r.registers - r.ins);
      reg++;
    }
    for (NefDexStack.Type t :
        NefDexStack.parseMethodDescriptor(m.descriptor).parameters) {
      char k = t.descriptor.charAt(0);
      int op = t.width == 2 ? 0x05 : k == 'L' || k == '[' ? 0x08 : 0x02;
      move(u, op, shift + reg, shift + r.registers - r.ins + reg);
      reg += t.width;
    }

    TreeMap<Integer, Integer> at = new TreeMap<>();
    List<int[]> fix = new ArrayList<>();
    List<String> binops = Arrays.asList("add-int", "sub-int", "mul-int",
        "div-int", "rem-int", "and-int", "or-int", "xor-int", "shl-int",
        "shr-int", "ushr-int");
    List<String> ifs = Arrays.asList("eq", "ne", "lt", "ge", "gt", "le");
    List<int[]> switches = new ArrayList<>();
    int outs = 0;
    for (NefDexIr.Op o : ops) {
      if (!at.containsKey(o.offset))
        at.put(o.offset, u.size());
      int cp = (int) o.literal;
      List<Integer> back = new ArrayList<>();
      if (shift > 0)
        o = lower(u, m, o, shift, back);
      if (o.name.equals("move-object")) {
        move(u, 0x08, o.dest, o.src[0]);
      } else if (o.name.equals("return-void")) {
        u.add(0x0e);
      } else if (o.name.startsWith("invoke-")) {
        NefDexStack.MemberRef ref = NefDexStack.resolveMemberRef(c, cp);
        List<Integer> regs = new ArrayList<>();
        int i = 0;
        if (!o.name.equals("invoke-static"))
          regs.add(o.src[i++]);
        for (NefDexStack.Type t :
            NefDexStack.parseMethodDescriptor(ref.descriptor).parameters) {
          regs.add(o.src[i]);
          if (t.width == 2)
            regs.add(o.src[i] + 1);
          i++;
        }
        int kind = Arrays.asList("invoke-virtual", "invoke-super",
            "invoke-direct", "invoke-static", "invoke-interface")
            .indexOf(o.name);
        int id = idx(methods, Arrays.asList(
            NefDexPool.type(ref.owner), ref.name, ref.descriptor));
        outs = Math.max(outs, regs.size());
        boolean range = regs.size() > 5;
        for (int x : regs)
          range |= x > 15;
        if (range) {
          for (int k = 0; k < regs.size(); k++)
            if (regs.get(k) != regs.get(0) + k)
              throw new IOException("Register invoke/range tidak berurutan");
          u.add((0x74 + kind) | byteReg(regs.size()) << 8);
          u.add(id);
          u.add(regs.get(0));
        } else {
          int[] a = new int[5];
          for (int k = 0; k < regs.size(); k++)
            a[k] = regs.get(k);
          u.add((0x6e + kind) | a[4] << 8 | regs.size() << 12);
          u.add(id);
          u.add(a[0] | a[1] << 4 | a[2] << 8 | a[3] << 12);
        }
      } else if (o.name.equals("const")) {
        u.add(0x14 | byteReg(o.dest) << 8);
        u.add(cp & 0xffff);
        u.add(cp >>> 16);
      } else if (o.name.equals("move")) {
        move(u, 0x02, o.dest, o.src[0]);
      } else if (binops.contains(o.name)) {
        u.add((0x90 + binops.indexOf(o.name)) | byteReg(o.dest) << 8);
        u.add(byteReg(o.src[0]) | byteReg(o.src[1]) << 8);
      } else if (o.name.equals("add-int/lit")) {
        if (cp < -128 || cp > 127)
          throw new IOException("Literal di luar 8 bit: " + cp);
        u.add(0xd8 | byteReg(o.dest) << 8);
        u.add(byteReg(o.src[0]) | (cp & 255) << 8);
      } else if (o.name.equals("goto")) {
        fix.add(new int[] {u.size(), u.size() + 1, cp, 32});
        u.add(0x2a);
        u.add(0);
        u.add(0);
      } else if (o.name.equals("switch")) {
        NefDexDecoder.Instruction sw = null;
        for (NefDexDecoder.Instruction x : NefDexDecoder.decode(m.code))
          if (x.offset == cp)
            sw = x;
        switches.add(new int[] {u.size(), cp});
        u.add(0x2c | byteReg(o.src[0]) << 8);
        u.add(0);
        u.add(0);
        fix.add(new int[] {u.size(), u.size() + 1, sw.targets[0], 32});
        u.add(0x2a);
        u.add(0);
        u.add(0);
      } else if (o.name.startsWith("if-")) {
        int k = ifs.indexOf(o.name.substring(3, 5));
        fix.add(new int[] {u.size(), u.size() + 1, cp, 16});
        if (o.src.length == 1) {
          u.add((0x38 + k) | byteReg(o.src[0]) << 8);
        } else {
          if (o.src[0] > 15 || o.src[1] > 15)
            throw new IOException("Register if di atas v15 belum didukung");
          u.add((0x32 + k) | o.src[0] << 8 | o.src[1] << 12);
        }
        u.add(0);
      } else if (o.name.startsWith("sget") || o.name.startsWith("sput")
          || o.name.startsWith("iget") || o.name.startsWith("iput")) {
        NefDexStack.MemberRef f = NefDexStack.resolveMemberRef(c, cp);
        int id = idx(fields, Arrays.asList(
            NefDexPool.type(f.owner), f.name, f.descriptor));
        char d = f.descriptor.charAt(0);
        int kind = d == 'J' || d == 'D' ? 1 : d == 'L' || d == '[' ? 2
            : d == 'Z' ? 3 : d == 'B' ? 4 : d == 'C' ? 5 : d == 'S' ? 6 : 0;
        boolean put = o.name.substring(1).startsWith("put");
        int value = put ? o.src[0] : o.dest;
        if (o.name.charAt(0) == 's') {
          u.add((put ? 0x67 : 0x60) + kind | byteReg(value) << 8);
        } else {
          int obj = put ? o.src[1] : o.src[0];
          if (value > 15 || obj > 15)
            throw new IOException("Register iget/iput di atas v15 belum didukung");
          u.add((put ? 0x59 : 0x52) + kind | value << 8 | obj << 12);
        }
        u.add(id);
      } else if (o.name.equals("move-result")) {
        u.add(0x0a | byteReg(o.dest) << 8);
      } else if (o.name.equals("move-result-object")) {
        u.add(0x0c | byteReg(o.dest) << 8);
      } else if (o.name.equals("return")) {
        u.add(0x0f | byteReg(o.src[0]) << 8);
      } else if (o.name.equals("return-object")) {
        u.add(0x11 | byteReg(o.src[0]) << 8);
      } else if (o.name.equals("new-instance")) {
        u.add(0x22 | byteReg(o.dest) << 8);
        u.add(idx(types, NefDexPool.type(
            NefDex.className(c.constantPool, cp))));
      } else {
        if (!more(u, o))
          throw new IOException("Encoder belum mendukung: " + o.name);
      }
      if (!back.isEmpty())
        move(u, back.get(0), back.get(1), back.get(2));
    }

    for (int[] f : fix) {
      Map.Entry<Integer, Integer> t = at.ceilingEntry(f[2]);
      if (t == null)
        throw new IOException("Target branch tidak ada: " + f[2]);
      int delta = t.getValue() - f[0];
      if (f[3] == 16) {
        if (delta == 0 || delta != (short) delta)
          throw new IOException("Offset if tidak valid: " + delta);
        u.set(f[1], delta & 0xffff);
      } else {
        u.set(f[1], delta & 0xffff);
        u.set(f[1] + 1, delta >>> 16);
      }
    }

    for (int[] w : switches) {
      NefDexDecoder.Instruction sw = null;
      for (NefDexDecoder.Instruction x : NefDexDecoder.decode(m.code))
        if (x.offset == w[1])
          sw = x;
      boolean table = sw.opcode == 170;
      int n = sw.targets.length - 1;
      if ((u.size() & 1) != 0)
        u.add(0);
      int delta = u.size() - w[0];
      u.set(w[0] + 1, delta & 0xffff);
      u.set(w[0] + 2, delta >>> 16);
      u.add(0x0200);
      u.add(n);
      for (int i = 0; i < n; i++) {
        int key = table ? sw.operands[1] + i : sw.operands[2 + i * 2];
        u.add(key & 0xffff);
        u.add(key >>> 16);
      }
      for (int i = 0; i < n; i++) {
        int d = address(at, sw.targets[i + 1], u.size()) - w[0];
        u.add(d & 0xffff);
        u.add(d >>> 16);
      }
    }

    TreeSet<Integer> cuts = new TreeSet<>();
    for (NefDex.ExceptionHandler h : m.exceptionTable) {
      cuts.add(h.startPc);
      cuts.add(h.endPc);
    }
    List<int[]> tries = new ArrayList<>();
    List<LinkedHashMap<Integer, Integer>> handlers = new ArrayList<>();
    for (Integer from : cuts) {
      Integer to = cuts.higher(from);
      if (to == null)
        break;
      LinkedHashMap<Integer, Integer> found = new LinkedHashMap<>();
      for (NefDex.ExceptionHandler h : m.exceptionTable) {
        if (h.startPc > from || h.endPc < to)
          continue;
        int type = h.catchType == 0 ? -1 : idx(types,
            NefDexPool.type(NefDex.className(c.constantPool, h.catchType)));
        found.putIfAbsent(type, address(at, h.handlerPc, u.size()));
        if (type == -1)
          break;
      }
      int start = address(at, from, u.size());
      int end = address(at, to, u.size());
      if (found.isEmpty() || start == end)
        continue;
      int h = handlers.indexOf(found);
      if (h < 0) {
        h = handlers.size();
        handlers.add(found);
      }
      tries.add(new int[] {start, end - start, h});
    }

    u2(r.registers + shift, r.ins, outs, tries.size());
    u4(0, u.size());
    for (int x : u)
      u2(x);
    if (tries.isEmpty())
      return;

    align();
    int table = b.position();
    int list = table + tries.size() * 8;
    b.position(list);
    uleb(handlers.size());
    int[] offsets = new int[handlers.size()];
    for (int i = 0; i < offsets.length; i++) {
      offsets[i] = b.position() - list;
      Map<Integer, Integer> map = handlers.get(i);
      Integer all = map.get(-1);
      int typed = map.size() - (all == null ? 0 : 1);
      sleb(all == null ? typed : -typed);
      for (Map.Entry<Integer, Integer> e : map.entrySet())
        if (e.getKey() != -1) {
          uleb(e.getKey());
          uleb(e.getValue());
        }
      if (all != null)
        uleb(all);
    }
    int end = b.position();
    b.position(table);
    for (int[] t : tries) {
      u4(t[0]);
      u2(t[1], offsets[t[2]]);
    }
    b.position(end);
  }

  private boolean more(List<Integer> u, NefDexIr.Op o) throws IOException {
    String n = o.name;
    int cp = (int) o.literal;
    List<String> unary = Arrays.asList("neg-int", "", "neg-long", "", "neg-float",
        "neg-double", "int-to-long", "int-to-float", "int-to-double",
        "long-to-int", "long-to-float", "long-to-double", "float-to-int",
        "float-to-long", "float-to-double", "double-to-int", "double-to-long",
        "double-to-float", "int-to-byte", "int-to-char", "int-to-short");
    List<String> binary = new ArrayList<>();
    for (String t : new String[] {"-int", "-long"})
      for (String x : "add sub mul div rem and or xor shl shr ushr".split(" "))
        binary.add(x + t);
    for (String t : new String[] {"-float", "-double"})
      for (String x : "add sub mul div rem".split(" "))
        binary.add(x + t);
    List<String> cmps = Arrays.asList("cmpl-float", "cmpg-float",
        "cmpl-double", "cmpg-double", "cmp-long");
    List<String> elems = Arrays.asList("", "-wide", "-object", "-boolean",
        "-byte", "-char", "-short");

    if (n.startsWith("const-cp")) {
      NefDex.ConstantPoolEntry e = NefDex.constant(c, cp);
      if (e.tag == 8 || e.tag == 7) {
        u.add((e.tag == 8 ? 0x1a : 0x1c) | byteReg(o.dest) << 8);
        u.add(e.tag == 8 ? idx(strings, NefDex.utf(c.constantPool, e.a))
            : idx(types, NefDexPool.type(NefDex.className(c.constantPool, cp))));
      } else if (e.tag == 3 || e.tag == 4) {
        int v = e.tag == 3 ? (Integer) e.value
            : Float.floatToRawIntBits((Float) e.value);
        literal(u, 0x14, o.dest, v, 2);
      } else if (e.tag == 5 || e.tag == 6) {
        long v = e.tag == 5 ? (Long) e.value
            : Double.doubleToRawLongBits((Double) e.value);
        literal(u, 0x18, o.dest, v, 4);
      } else {
        throw new IOException("ldc tag belum didukung: " + e.tag);
      }
    } else if (n.equals("const-wide")) {
      literal(u, 0x18, o.dest, o.literal, 4);
    } else if (n.equals("move-wide")) {
      move(u, 0x05, o.dest, o.src[0]);
    } else if (n.equals("move-result-wide")) {
      u.add(0x0b | byteReg(o.dest) << 8);
    } else if (n.equals("return-wide")) {
      u.add(0x10 | byteReg(o.src[0]) << 8);
    } else if (n.equals("move-exception")) {
      u.add(0x0d | byteReg(o.dest) << 8);
    } else if (n.equals("monitor-enter") || n.equals("monitor-exit")) {
      u.add((n.equals("monitor-enter") ? 0x1d : 0x1e) | byteReg(o.src[0]) << 8);
    } else if (n.equals("throw")) {
      u.add(0x27 | byteReg(o.src[0]) << 8);
    } else if (unary.contains(n)) {
      u.add((0x7b + unary.indexOf(n)) | nib(o.dest) << 8 | nib(o.src[0]) << 12);
    } else if (binary.contains(n) || cmps.contains(n)) {
      int op = binary.contains(n) ? 0x90 + binary.indexOf(n)
          : 0x2d + cmps.indexOf(n);
      u.add(op | byteReg(o.dest) << 8);
      u.add(byteReg(o.src[0]) | byteReg(o.src[1]) << 8);
    } else if (n.equals("array-length")) {
      u.add(0x21 | nib(o.dest) << 8 | nib(o.src[0]) << 12);
    } else if (n.startsWith("aget") || n.startsWith("aput")) {
      boolean get = n.startsWith("aget");
      int kind = elems.indexOf(n.substring(4));
      u.add(((get ? 0x44 : 0x4b) + kind)
          | byteReg(get ? o.dest : o.src[0]) << 8);
      u.add(byteReg(o.src[get ? 0 : 1]) | byteReg(o.src[get ? 1 : 2]) << 8);
    } else if (n.equals("new-array") || n.equals("new-array-prim")
        || n.equals("instance-of")) {
      String type = n.equals("new-array-prim")
          ? "[" + "ZCFDBSIJ".charAt(cp - 4)
          : NefDexPool.type(NefDex.className(c.constantPool, cp));
      if (n.equals("new-array"))
        type = "[" + type;
      u.add((n.equals("instance-of") ? 0x20 : 0x23)
          | nib(o.dest) << 8 | nib(o.src[0]) << 12);
      u.add(idx(types, type));
    } else if (n.equals("check-cast")) {
      u.add(0x1f | byteReg(o.dest) << 8);
      u.add(idx(types, NefDexPool.type(NefDex.className(c.constantPool, cp))));
    } else {
      return false;
    }
    return true;
  }

  private static void literal(List<Integer> u, int op, int dest, long v, int units)
      throws IOException {
    u.add(op | byteReg(dest) << 8);
    for (int i = 0; i < units; i++)
      u.add((int) (v >>> (16 * i)) & 0xffff);
  }

  private static int nib(int reg) throws IOException {
    if (reg < 0 || reg > 15)
      throw new IOException("Register di atas v15 belum didukung");
    return reg;
  }

  private static int address(TreeMap<Integer, Integer> at, int pc, int end) {
    Map.Entry<Integer, Integer> e = at.ceilingEntry(pc);
    return e == null ? end : e.getValue();
  }

  private void sleb(int v) {
    while (v < -64 || v > 63) {
      b.put((byte) (v & 127 | 128));
      v >>= 7;
    }
    b.put((byte) (v & 127));
  }

  private NefDexIr.Op lower(List<Integer> u, NefDex.Method m, NefDexIr.Op o,
      int shift, List<Integer> back) throws IOException {
    String n = o.name;
    int d = o.dest < 0 ? -1 : o.dest + shift;
    int[] s = o.src.clone();
    for (int i = 0; i < s.length; i++)
      s[i] += shift;

    if (n.startsWith("invoke-")) {
      NefDexStack.MemberRef ref =
          NefDexStack.resolveMemberRef(c, (int) o.literal);
      List<String> kinds = new ArrayList<>();
      if (!n.equals("invoke-static"))
        kinds.add("L");
      for (NefDexStack.Type t :
          NefDexStack.parseMethodDescriptor(ref.descriptor).parameters)
        kinds.add(t.descriptor);
      int slot = 0;
      for (int i = 0; i < s.length; i++) {
        move(u, moveOp(kinds.get(i)), slot, s[i]);
        s[i] = slot;
        slot += moveOp(kinds.get(i)) == 0x05 ? 2 : 1;
      }
    } else if (n.startsWith("if-") && s.length == 2) {
      int code = m.code[o.offset] & 255;
      int op = code == 165 || code == 166 ? 0x08 : 0x02;
      for (int i = 0; i < 2; i++) {
        move(u, op, i, s[i]);
        s[i] = i;
      }
    } else if (n.startsWith("iget") || n.startsWith("iput")) {
      String type = NefDexStack.resolveMemberRef(c, (int) o.literal).descriptor;
      boolean put = n.startsWith("iput");
      int obj = put ? 1 : 0;
      move(u, 0x08, 2, s[obj]);
      s[obj] = 2;
      if (put) {
        move(u, moveOp(type), 0, s[0]);
        s[0] = 0;
      } else {
        back.addAll(Arrays.asList(moveOp(type), d, 0));
        d = 0;
      }
    } else if (n.startsWith("neg-") || n.contains("-to-")) {
      boolean wideIn = n.startsWith("long-to") || n.startsWith("double-to")
          || n.equals("neg-long") || n.equals("neg-double");
      boolean wideOut = n.endsWith("to-long") || n.endsWith("to-double")
          || n.equals("neg-long") || n.equals("neg-double");
      move(u, wideIn ? 0x05 : 0x02, 0, s[0]);
      s[0] = 0;
      back.addAll(Arrays.asList(wideOut ? 0x05 : 0x02, d, 0));
      d = 0;
    } else if (n.equals("array-length") || n.equals("instance-of")
        || n.startsWith("new-array")) {
      boolean array = n.startsWith("new-array");
      move(u, array ? 0x02 : 0x08, 0, s[0]);
      s[0] = 0;
      back.addAll(Arrays.asList(array ? 0x08 : 0x02, d, 0));
      d = 0;
    }
    return new NefDexIr.Op(o.offset, n, d, o.literal, s);
  }

  private static int moveOp(String type) {
    char k = type.charAt(0);
    return k == 'J' || k == 'D' ? 0x05 : k == 'L' || k == '[' ? 0x08 : 0x02;
  }

  private void value(NefDex.FieldInfo f) throws IOException {
    char d = f.descriptor.charAt(0);
    NefDex.ConstantPoolEntry e = f.constantIndex == 0
        ? null : NefDex.constant(c, f.constantIndex);
    if (d == 'L' || d == '[') {
      if (e == null) {
        b.put((byte) 0x1e);
      } else {
        b.put((byte) 0x77);
        b.putInt(idx(strings, NefDex.utf(c.constantPool, e.a)));
      }
      return;
    }
    long v = 0;
    if (e != null)
      v = d == 'F' ? Float.floatToRawIntBits((Float) e.value)
          : d == 'D' ? Double.doubleToRawLongBits((Double) e.value)
          : ((Number) e.value).longValue();
    if (d == 'Z') {
      b.put((byte) (v != 0 ? 0x3f : 0x1f));
      return;
    }
    int k = "BSCIJFD".indexOf(d);
    int[] codes = {0x00, 0x02, 0x03, 0x04, 0x06, 0x10, 0x11};
    int[] sizes = {1, 2, 2, 4, 8, 4, 8};
    b.put((byte) ((sizes[k] - 1) << 5 | codes[k]));
    for (int i = 0; i < sizes[k]; i++)
      b.put((byte) (v >>> (8 * i)));
  }

  private static int byteReg(int reg) throws IOException {
    if (reg < 0 || reg > 255)
      throw new IOException("Register di atas v255 belum didukung: " + reg);
    return reg;
  }

  private static void move(List<Integer> u, int op, int dest, int src)
      throws IOException {
    u.add(op | byteReg(dest) << 8);
    u.add(src);
  }

  private void u2(int... v) {
    for (int x : v)
      b.putShort((short) x);
  }

  private void u4(int... v) {
    for (int x : v)
      b.putInt(x);
  }

  private void uleb(int v) {
    while ((v >>> 7) != 0) {
      b.put((byte) (v & 127 | 128));
      v >>>= 7;
    }
    b.put((byte) v);
  }

  private void align() {
    while (b.position() % 4 != 0)
      b.put((byte) 0);
  }
}
