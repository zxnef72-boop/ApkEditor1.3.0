package editor.app;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * JVM bytecode decoder.
 * Input: raw Code attribute byte array.
 * Output: decoded instructions with byte offsets and branch targets.
 */
public final class NefDexDecoder {

  private NefDexDecoder() {}

  private static final String[] NAMES = (
      "nop aconst_null iconst_m1 iconst_0 iconst_1 iconst_2 iconst_3 iconst_4 iconst_5 " +
      "lconst_0 lconst_1 fconst_0 fconst_1 fconst_2 dconst_0 dconst_1 " +
      "bipush sipush ldc ldc_w ldc2_w " +
      "iload lload fload dload aload " +
      "iload_0 iload_1 iload_2 iload_3 " +
      "lload_0 lload_1 lload_2 lload_3 " +
      "fload_0 fload_1 fload_2 fload_3 " +
      "dload_0 dload_1 dload_2 dload_3 " +
      "aload_0 aload_1 aload_2 aload_3 " +
      "iaload laload faload daload aaload baload caload saload " +
      "istore lstore fstore dstore astore " +
      "istore_0 istore_1 istore_2 istore_3 " +
      "lstore_0 lstore_1 lstore_2 lstore_3 " +
      "fstore_0 fstore_1 fstore_2 fstore_3 " +
      "dstore_0 dstore_1 dstore_2 dstore_3 " +
      "astore_0 astore_1 astore_2 astore_3 " +
      "iastore lastore fastore dastore aastore bastore castore sastore " +
      "pop pop2 dup dup_x1 dup_x2 dup2 dup2_x1 dup2_x2 swap " +
      "iadd ladd fadd dadd isub lsub fsub dsub imul lmul fmul dmul " +
      "idiv ldiv fdiv ddiv irem lrem frem drem ineg lneg fneg dneg " +
      "ishl lshl ishr lshr iushr lushr iand land ior lor ixor lxor " +
      "iinc i2l i2f i2d l2i l2f l2d f2i f2l f2d d2i d2l d2f " +
      "i2b i2c i2s lcmp fcmpl fcmpg dcmpl dcmpg " +
      "ifeq ifne iflt ifge ifgt ifle " +
      "if_icmpeq if_icmpne if_icmplt if_icmpge if_icmpgt if_icmple " +
      "if_acmpeq if_acmpne goto jsr ret tableswitch lookupswitch " +
      "ireturn lreturn freturn dreturn areturn return " +
      "getstatic putstatic getfield putfield " +
      "invokevirtual invokespecial invokestatic invokeinterface invokedynamic " +
      "new newarray anewarray arraylength athrow checkcast instanceof monitorenter monitorexit " +
      "wide multianewarray ifnull ifnonnull goto_w jsr_w"
  ).split(" ");

  public static final class Instruction {
    public final int offset;
    public final int opcode;
    public final String name;
    public final int length;
    public final int[] operands;
    public final int[] targets;

    Instruction(int offset, int opcode, int length,
                int[] operands, int[] targets) {
      this.offset = offset;
      this.opcode = opcode;
      this.name = NAMES[opcode];
      this.length = length;
      this.operands = operands;
      this.targets = targets;
    }

    @Override
    public String toString() {
      StringBuilder s = new StringBuilder();
      s.append(String.format("%04X: %-16s", offset, name));

      if (operands.length > 0) {
        s.append(" operands=");
        s.append(java.util.Arrays.toString(operands));
      }

      if (targets.length > 0) {
        s.append(" targets=");
        s.append(java.util.Arrays.toString(targets));
      }

      return s.toString();
    }
  }

  public static List<Instruction> decode(byte[] code)
      throws IOException {

    if (code == null)
      throw new IOException("Bytecode null");

    List<Instruction> result = new ArrayList<>();
    boolean[] boundaries = new boolean[code.length + 1];

    int pc = 0;

    while (pc < code.length) {
      int start = pc;
      boundaries[start] = true;

      int op = u1(code, pc++);
      if (op >= NAMES.length || NAMES[op] == null)
        throw error(start, "Opcode tidak dikenal: " + op);

      int[] operands = new int[0];
      int[] targets = new int[0];

      if (op == 170) {
        // tableswitch: padding aligns the first 32-bit value.
        while ((pc & 3) != 0)
          pc = checkedAdvance(code, pc, 1, start);

        int def = s4(code, pc);
        pc += 4;

        int low = s4(code, pc);
        pc += 4;

        int high = s4(code, pc);
        pc += 4;

        long count = (long) high - low + 1;
        if (count < 0 || count > (code.length / 4L))
          throw error(start, "Rentang tableswitch tidak valid");

        require(code, pc, count * 4L, start);

        operands = new int[(int) count + 3];
        targets = new int[(int) count + 1];

        operands[0] = def;
        operands[1] = low;
        operands[2] = high;
        targets[0] = start + def;

        for (int i = 0; i < count; i++) {
          int delta = s4(code, pc);
          pc += 4;
          operands[i + 3] = delta;
          targets[i + 1] = start + delta;
        }

      } else if (op == 171) {
        // lookupswitch
        while ((pc & 3) != 0)
          pc = checkedAdvance(code, pc, 1, start);

        int def = s4(code, pc);
        pc += 4;

        int pairs = s4(code, pc);
        pc += 4;

        if (pairs < 0 || pairs > code.length / 8)
          throw error(start, "Jumlah lookupswitch tidak valid");

        require(code, pc, (long) pairs * 8L, start);

        operands = new int[2 + pairs * 2];
        targets = new int[pairs + 1];

        operands[0] = def;
        operands[1] = pairs;
        targets[0] = start + def;

        for (int i = 0; i < pairs; i++) {
          int key = s4(code, pc);
          int delta = s4(code, pc + 4);
          pc += 8;

          operands[2 + i * 2] = key;
          operands[3 + i * 2] = delta;
          targets[i + 1] = start + delta;
        }

      } else if (op == 196) {
        // wide
        require(code, pc, 1, start);
        int modified = u1(code, pc++);

        if (modified == 132) {
          require(code, pc, 4, start);
          int index = u2(code, pc);
          int amount = s2(code, pc + 2);
          pc += 4;
          operands = new int[] { modified, index, amount };
        } else if (modified >= 21 && modified <= 25 ||
                   modified >= 54 && modified <= 58 ||
                   modified == 169) {
          require(code, pc, 2, start);
          int index = u2(code, pc);
          pc += 2;
          operands = new int[] { modified, index };
        } else {
          throw error(start, "Opcode tidak valid setelah wide: " + modified);
        }

      } else {
        int length = fixedLength(op);
        if (length < 1)
          throw error(start, "Opcode belum didukung: " + NAMES[op]);

        int extra = length - 1;
        require(code, pc, extra, start);

        if (extra > 0) {
          operands = new int[extra];

          for (int i = 0; i < extra; i++)
            operands[i] = u1(code, pc + i);

          // Signed operands.
          if (op == 16)
            operands[0] = (byte) operands[0];
          else if (op == 17) {
            operands[0] = s2(code, pc);
            operands = new int[] { operands[0] };
          } else if (op == 132) {
            operands[1] = (byte) operands[1];
          }

          // 16-bit conditional branches and goto/jsr.
          if (op >= 153 && op <= 168 ||
              op == 198 || op == 199) {
            int delta = s2(code, pc);
            targets = new int[] { start + delta };
            operands = new int[] { delta };
          }

          // 32-bit branches.
          if (op == 200 || op == 201) {
            int delta = s4(code, pc);
            targets = new int[] { start + delta };
            operands = new int[] { delta };
          }

          // invokeinterface: indexbyte1, indexbyte2, count, zero.
          if (op == 185) {
            if (operands[2] == 0 || operands[3] != 0)
              throw error(start, "Operand invokeinterface tidak valid");
          }

          // invokedynamic: indexbyte1, indexbyte2, zero, zero.
          if (op == 186) {
            if (operands[2] != 0 || operands[3] != 0)
              throw error(start, "Operand invokedynamic tidak valid");
          }
        }

        pc += extra;
      }

      if (pc <= start || pc > code.length)
        throw error(start, "Panjang instruksi tidak valid");

      result.add(new Instruction(
          start, op, pc - start, operands, targets));
    }

    boundaries[code.length] = true;

    // Every branch must point to an actual instruction boundary.
    for (Instruction ins : result) {
      for (int target : ins.targets) {
        if (target < 0 || target >= code.length ||
            !boundaries[target]) {
          throw error(ins.offset,
              "Target branch bukan batas instruksi: " + target);
        }
      }
    }

    return result;
  }

  private static int fixedLength(int op) {
    if (op >= 0 && op <= 15) return 1;
    if (op == 16 || op == 18) return 2;
    if (op == 17 || op == 19 || op == 20) return 3;

    if (op >= 21 && op <= 25) return 2;

    if (op >= 26 && op <= 53) return 1;
    if (op >= 54 && op <= 58) return 2;
    if (op >= 59 && op <= 131) return 1;

    if (op == 132) return 3;
    if (op >= 133 && op <= 152) return 1;

    if (op >= 153 && op <= 168) return 3;
    if (op == 169) return 2;

    if (op >= 172 && op <= 177) return 1;
    if (op >= 178 && op <= 184) return 3;
    if (op == 185 || op == 186) return 5;
    if (op == 187) return 3;
    if (op == 188) return 2;
    if (op == 189) return 3;
    if (op == 190 || op == 191 ||
        op == 194 || op == 195) return 1;
    if (op == 192 || op == 193) return 3;
    if (op == 197) return 4;
    if (op == 198 || op == 199) return 3;
    if (op == 200 || op == 201) return 5;

    return -1;
  }

  private static int u1(byte[] b, int p) throws IOException {
    require(b, p, 1, p);
    return b[p] & 255;
  }

  private static int u2(byte[] b, int p) throws IOException {
    require(b, p, 2, p);
    return (b[p] & 255) << 8 | (b[p + 1] & 255);
  }

  private static int s2(byte[] b, int p) throws IOException {
    return (short) u2(b, p);
  }

  private static int s4(byte[] b, int p) throws IOException {
    require(b, p, 4, p);
    return (b[p] & 255) << 24 |
           (b[p + 1] & 255) << 16 |
           (b[p + 2] & 255) << 8 |
           (b[p + 3] & 255);
  }

  private static int checkedAdvance(
      byte[] code, int pc, int amount, int start)
      throws IOException {
    require(code, pc, amount, start);
    return pc + amount;
  }

  private static void require(
      byte[] code, int offset, long amount, int start)
      throws IOException {
    if (offset < 0 || amount < 0 ||
        (long) offset + amount > code.length) {
      throw error(start, "Bytecode terpotong atau operand melewati batas");
    }
  }

  private static IOException error(int offset, String message) {
    return new IOException(
        "Bytecode offset " + offset + ": " + message);
  }
}
