package editor.app;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Terjemahan bytecode JVM ke IR berbasis register. */
public final class NefDexIr {

  private NefDexIr() {}

  public static final class Op {
    public final int offset;
    public final String name;
    public final int dest;
    public final int[] src;
    public final long literal;

    Op(int offset, String name, int dest, long literal, int... src) {
      this.offset = offset;
      this.name = name;
      this.dest = dest;
      this.literal = literal;
      this.src = src;
    }

    @Override
    public String toString() {
      return name + " d=" + dest + " s=" + java.util.Arrays.toString(src) +
          " #" + literal;
    }
  }

  public static List<Op> build(
      NefDex.ClassInfo owner,
      NefDex.Method method,
      NefDexAnalyzer.Result result) throws IOException {

    NefDexRegisters r = NefDexRegisters.of(owner, method);
    List<Op> out = new ArrayList<>();

    for (NefDexFlow.BasicBlock block : result.graph.blocks) {
      NefDexStack.Frame frame = result.input(block.id);
      if (frame == null)
        continue;

      for (NefDexFlow.Edge edge : result.graph.incoming(block.id)) {
        if (NefDexFlow.Edge.EXCEPTION.equals(edge.type)) {
          out.add(new Op(block.start, "move-exception", r.stack(0), 0));
          break;
        }
      }

      for (NefDexDecoder.Instruction ins : block.instructions) {
        NefDexStack.Frame before = frame.copy();
        NefDexTransfer.apply(owner, method, frame, ins);
        if (!translateMore(out, owner, r, ins, before, frame))
          translate(out, r, ins, before, frame);
      }
    }

    return out;
  }

  private static void translate(
      List<Op> out,
      NefDexRegisters r,
      NefDexDecoder.Instruction ins,
      NefDexStack.Frame before,
      NefDexStack.Frame after) throws IOException {

    int op = ins.opcode;
    int at = ins.offset;

    if (op == 0)
      return;

    if (op >= 1 && op <= 17) {
      NefDexStack.Value v = after.peek();
      long literal = 0;
      if (op >= 2 && op <= 8)
        literal = op - 3;
      else if (op == 9 || op == 10)
        literal = op - 9;
      else if (op >= 11 && op <= 13)
        literal = Float.floatToIntBits(op - 11);
      else if (op == 14 || op == 15)
        literal = Double.doubleToLongBits(op - 14);
      else if (op >= 16)
        literal = ins.operands[0];

      out.add(new Op(at, v.width() == 2 ? "const-wide" : "const",
          r.stack(after.slotCount() - v.width()), literal));
      return;
    }

    if (op >= 21 && op <= 45) {
      int index = op <= 25 ? ins.operands[0] : (op - 26) % 4;
      NefDexStack.Value v = after.peek();
      out.add(new Op(at, "move" + suffix(v),
          r.stack(after.slotCount() - v.width()), 0, r.local(index)));
      return;
    }

    if (op >= 54 && op <= 78) {
      int index = op <= 58 ? ins.operands[0] : (op - 59) % 4;
      NefDexStack.Value v = before.peek();
      out.add(new Op(at, "move" + suffix(v),
          r.local(index), 0, r.stack(after.slotCount())));
      return;
    }

    if (op >= 96 && op <= 115) {
      String[] names = {"add", "sub", "mul", "div", "rem"};
      String[] types = {"int", "long", "float", "double"};
      int width = after.peek().width();
      int a = r.stack(after.slotCount() - width);
      int b = r.stack(before.slotCount() - width);
      out.add(new Op(at,
          names[(op - 96) / 4] + "-" + types[(op - 96) % 4], a, 0, a, b));
      return;
    }

    if (op == 177) {
      out.add(new Op(at, "return-void", -1, 0));
      return;
    }

    if (op >= 172 && op <= 176) {
      NefDexStack.Value v = before.peek();
      out.add(new Op(at, "return" + suffix(v), -1, 0,
          r.stack(before.slotCount() - v.width())));
      return;
    }

    throw new IOException("IR belum mendukung: " + ins.name);
  }

  private static boolean translateMore(
      List<Op> out,
      NefDex.ClassInfo owner,
      NefDexRegisters r,
      NefDexDecoder.Instruction ins,
      NefDexStack.Frame before,
      NefDexStack.Frame after) throws IOException {

    int op = ins.opcode;
    int at = ins.offset;
    int in = before.slotCount();
    int now = after.slotCount();
    int cp = ins.operands.length >= 2
        ? (ins.operands[0] << 8) | ins.operands[1] : 0;

    if (op >= 18 && op <= 20) {
      NefDexStack.Value v = after.peek();
      out.add(new Op(at, "const-cp" + suffix(v), r.stack(now - v.width()),
          op == 18 ? ins.operands[0] : cp));
    } else if (op == 87 || op == 88) {
      return true;
    } else if (op >= 89 && op <= 94) {
      stackCopy(out, r, at, op, before);
    } else if (op == 95) {
      NefDexStack.Value top = before.peek();
      NefDexStack.Value low = before.values().get(before.valueCount() - 2);
      out.add(new Op(at, "move" + suffix(low), r.tempBase, 0, r.stack(in - 2)));
      out.add(new Op(at, "move" + suffix(top), r.stack(in - 2), 0,
          r.stack(in - 1)));
      out.add(new Op(at, "move" + suffix(low), r.stack(in - 1), 0,
          r.tempBase));
    } else if (op == 132) {
      int local = r.local(ins.operands[0]);
      out.add(new Op(at, "add-int/lit", local, ins.operands[1], local));
    } else if (op >= 153 && op <= 158 || op == 198 || op == 199) {
      String name = op == 198 ? "if-eqz" : op == 199 ? "if-nez"
          : new String[] {"eqz", "nez", "ltz", "gez", "gtz", "lez"}[op - 153];
      if (op < 198)
        name = "if-" + name;
      out.add(new Op(at, name, -1, ins.targets[0], r.stack(in - 1)));
    } else if (op >= 159 && op <= 166) {
      String[] names = {"eq", "ne", "lt", "ge", "gt", "le", "eq", "ne"};
      out.add(new Op(at, "if-" + names[op - 159], -1, ins.targets[0],
          r.stack(in - 2), r.stack(in - 1)));
    } else if (op == 167 || op == 200) {
      out.add(new Op(at, "goto", -1, ins.targets[0]));
    } else if (op == 178) {
      NefDexStack.Value v = after.peek();
      out.add(new Op(at, "sget" + suffix(v), r.stack(now - v.width()), cp));
    } else if (op == 179) {
      NefDexStack.Value v = before.peek();
      out.add(new Op(at, "sput" + suffix(v), -1, cp,
          r.stack(in - v.width())));
    } else if (op == 180) {
      NefDexStack.Value v = after.peek();
      out.add(new Op(at, "iget" + suffix(v), r.stack(now - v.width()), cp,
          r.stack(in - 1)));
    } else if (op == 181) {
      NefDexStack.Value v = before.peek();
      out.add(new Op(at, "iput" + suffix(v), -1, cp,
          r.stack(in - v.width()), r.stack(in - v.width() - 1)));
    } else if (op >= 182 && op <= 185) {
      NefDexStack.MemberRef member = NefDexStack.resolveMemberRef(owner, cp);
      int count = NefDexStack.parseMethodDescriptor(member.descriptor)
          .parameters.size() + (op == 184 ? 0 : 1);

      int first = before.valueCount() - count;
      int slot = 0;
      int[] args = new int[count];
      for (int i = 0; i < before.valueCount(); i++) {
        if (i >= first)
          args[i - first] = r.stack(slot);
        slot += before.values().get(i).width();
      }

      String kind = op == 182 ? "virtual" : op == 184 ? "static"
          : op == 185 ? "interface"
          : member.name.equals("<init>") || member.owner.equals(owner.name)
              ? "direct" : "super";
      out.add(new Op(at, "invoke-" + kind, -1, cp, args));

      if (!member.descriptor.endsWith(")V")) {
        NefDexStack.Value v = after.peek();
        out.add(new Op(at, "move-result" + suffix(v),
            r.stack(now - v.width()), 0));
      }
    } else if (op == 187) {
      out.add(new Op(at, "new-instance", r.stack(now - 1), cp));
    } else if (op == 191) {
      out.add(new Op(at, "throw", -1, 0, r.stack(in - 1)));
    } else {
      return translateRest(out, owner, r, ins, before, after);
    }

    return true;
  }

  private static boolean translateRest(
      List<Op> out,
      NefDex.ClassInfo owner,
      NefDexRegisters r,
      NefDexDecoder.Instruction ins,
      NefDexStack.Frame before,
      NefDexStack.Frame after) throws IOException {

    int op = ins.opcode;
    int at = ins.offset;
    int in = before.slotCount();
    int now = after.slotCount();
    int cp = ins.operands.length >= 2
        ? (ins.operands[0] << 8) | ins.operands[1] : 0;
    String[] types = {"int", "long", "float", "double"};

    if (op >= 46 && op <= 53) {
      NefDexStack.Value array = before.values().get(before.valueCount() - 2);
      out.add(new Op(at, "aget" + element(op - 46, array),
          r.stack(in - 2), 0, r.stack(in - 2), r.stack(in - 1)));
    } else if (op >= 79 && op <= 86) {
      int width = before.peek().width();
      NefDexStack.Value array = before.values().get(before.valueCount() - 3);
      out.add(new Op(at, "aput" + element(op - 79, array), -1, 0,
          r.stack(in - width), r.stack(in - width - 2),
          r.stack(in - width - 1)));
    } else if (op >= 116 && op <= 119) {
      int reg = r.stack(now - after.peek().width());
      out.add(new Op(at, "neg-" + types[op - 116], reg, 0, reg));
    } else if (op >= 120 && op <= 131) {
      String name = op < 126
          ? new String[] {"shl", "shr", "ushr"}[(op - 120) / 2]
          : new String[] {"and", "or", "xor"}[(op - 126) / 2];
      int a = r.stack(now - after.peek().width());
      int b = r.stack(in - before.peek().width());
      out.add(new Op(at, name + "-" + types[op & 1], a, 0, a, b));
    } else if (op >= 133 && op <= 147) {
      String[] names = {
        "int-to-long", "int-to-float", "int-to-double",
        "long-to-int", "long-to-float", "long-to-double",
        "float-to-int", "float-to-long", "float-to-double",
        "double-to-int", "double-to-long", "double-to-float",
        "int-to-byte", "int-to-char", "int-to-short"};
      out.add(new Op(at, names[op - 133],
          r.stack(now - after.peek().width()), 0,
          r.stack(in - before.peek().width())));
    } else if (op >= 148 && op <= 152) {
      String[] names = {"cmp-long", "cmpl-float", "cmpg-float",
        "cmpl-double", "cmpg-double"};
      int width = before.peek().width();
      out.add(new Op(at, names[op - 148], r.stack(now - 1), 0,
          r.stack(in - 2 * width), r.stack(in - width)));
    } else if (op == 170 || op == 171) {
      out.add(new Op(at, "switch", -1, at, r.stack(in - 1)));
    } else if (op == 186) {
      NefDexStack.MethodDescriptor type =
          NefDexStack.resolveInvokeDynamicDescriptor(owner, cp);
      int count = type.parameters.size();
      int[] args = new int[count];
      int slot = in;
      for (int i = count - 1; i >= 0; i--) {
        slot -= type.parameters.get(i).width;
        args[i] = r.stack(slot);
      }
      out.add(new Op(at, "indy", -1, cp, args));
      if (type.returnType.width != 0) {
        NefDexStack.Value v = after.peek();
        out.add(new Op(at, "move-result" + suffix(v),
            r.stack(now - v.width()), 0));
      }
    } else if (op == 188) {
      out.add(new Op(at, "new-array-prim", r.stack(in - 1), ins.operands[0],
          r.stack(in - 1)));
    } else if (op == 189 || op == 193) {
      out.add(new Op(at, op == 189 ? "new-array" : "instance-of",
          r.stack(in - 1), cp, r.stack(in - 1)));
    } else if (op == 190) {
      out.add(new Op(at, "array-length", r.stack(in - 1), 0,
          r.stack(in - 1)));
    } else if (op == 192) {
      out.add(new Op(at, "check-cast", r.stack(in - 1), cp,
          r.stack(in - 1)));
    } else if (op == 194 || op == 195) {
      out.add(new Op(at, op == 194 ? "monitor-enter" : "monitor-exit",
          -1, 0, r.stack(in - 1)));
    } else {
      return false;
    }

    return true;
  }

  private static String element(int type, NefDexStack.Value array) {
    if (type == 5)
      return "[Z".equals(array.descriptor) ? "-boolean" : "-byte";
    String[] names = {"", "-wide", "", "-wide", "-object", "", "-char", "-short"};
    return names[type];
  }

  /** dup dan variannya: geser ke atas dari nilai teratas, lalu salin. */
  private static void stackCopy(
      List<Op> out,
      NefDexRegisters r,
      int at,
      int op,
      NefDexStack.Frame before) {

    int n = op <= 91 ? 1 : 2;
    int m = op - (n == 1 ? 89 : 92);
    int base = before.slotCount() - n - m;
    int slot = before.slotCount();

    for (int i = before.valueCount() - 1; slot > base; i--) {
      NefDexStack.Value v = before.values().get(i);
      slot -= v.width();
      out.add(new Op(at, "move" + suffix(v), r.stack(slot + n), 0,
          r.stack(slot)));
    }

    if (m == 0)
      return;

    // Salin nilai teratas ke posisi paling bawah.
    int offset = 0;
    int i = before.valueCount();
    for (int width = 0; width < n; )
      width += before.values().get(--i).width();
    for (; i < before.valueCount(); i++) {
      NefDexStack.Value v = before.values().get(i);
      out.add(new Op(at, "move" + suffix(v), r.stack(base + offset), 0,
          r.stack(base + m + n + offset)));
      offset += v.width();
    }
  }

  private static String suffix(NefDexStack.Value v) {
    if (v.width() == 2)
      return "-wide";
    return v.isReferenceLike() ? "-object" : "";
  }
}
