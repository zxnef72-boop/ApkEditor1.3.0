package editor.app;

import java.io.IOException;

/**
 * JVM operand-stack transfer semantics.
 *
 * Menangani transfer nilai operand stack dan local variables
 * berdasarkan opcode JVM yang sudah diimplementasikan.
 */
public final class NefDexTransfer {

  private NefDexTransfer() {}

  private static final NefDexStack.Kind INT =
      NefDexStack.Kind.INT;
  private static final NefDexStack.Kind FLOAT =
      NefDexStack.Kind.FLOAT;
  private static final NefDexStack.Kind LONG =
      NefDexStack.Kind.LONG;
  private static final NefDexStack.Kind DOUBLE =
      NefDexStack.Kind.DOUBLE;
  private static final NefDexStack.Kind REFERENCE =
      NefDexStack.Kind.REFERENCE;

  public static void apply(
      NefDex.ClassInfo owner,
      NefDex.Method method,
      NefDexStack.Frame frame,
      NefDexDecoder.Instruction ins)
      throws IOException {

    if (owner == null || method == null ||
        frame == null || ins == null) {
      throw new IOException("Argumen transfer null");
    }

    int op = ins.opcode;

    // nop
    if (op == 0)
      return;

    // Constants
    if (op >= 1 && op <= 20) {
      transferConstant(owner, frame, ins);
      return;
    }

    // Explicit local loads
    if (op >= 21 && op <= 25) {
      transferLoad(method, frame, op, operand(ins, 0));
      return;
    }

    // Implicit local loads: xload_0 .. xload_3
    if (op >= 26 && op <= 45) {
      int group = (op - 26) / 4;
      int index = (op - 26) % 4;
      transferLoad(method, frame, 21 + group, index);
      return;
    }

    // Explicit local stores
    if (op >= 54 && op <= 58) {
      transferStore(method, frame, op, operand(ins, 0));
      return;
    }

    // Implicit local stores: xstore_0 .. xstore_3
    if (op >= 59 && op <= 78) {
      int group = (op - 59) / 4;
      int index = (op - 59) % 4;
      transferStore(method, frame, 54 + group, index);
      return;
    }

    // Arithmetic: add, sub, mul, div, rem
    if (op >= 96 && op <= 115) {
      transferArithmetic(frame, op);
      return;
    }

    // Negation
    if (op >= 116 && op <= 119) {
      NefDexStack.Kind kind = kindForNumericGroup(op - 116);
      NefDexStack.popKind(frame, kind);
      frame.push(NefDexStack.Value.of(kind));
      return;
    }

    // Shifts
    if (op >= 120 && op <= 125) {
      transferShift(frame, op);
      return;
    }

    // Bitwise operations
    if (op >= 126 && op <= 131) {
      transferBitwise(frame, op);
      return;
    }

    // iinc
    if (op == 132) {
      int index = operand(ins, 0);
      checkLocal(method, index, 1);
      frame.incrementLocal(index);
      return;
    }

    // Type conversions
    if (op >= 133 && op <= 147) {
      transferConversion(frame, op);
      return;
    }

    // Numeric comparisons
    if (op >= 148 && op <= 152) {
      transferComparison(frame, op);
      return;
    }

    // Field access: getstatic, putstatic, getfield, putfield
    if (op >= 178 && op <= 181) {
      transferField(owner, frame, ins);
      return;
    }

    // Control flow and return instructions
    if ((op >= 153 && op <= 177) ||
        op == 191 ||
        (op >= 198 && op <= 201) ||
        op == 170 || op == 171) {
      transferControl(frame, ins);
      return;
    }

    // invokevirtual, invokespecial, invokestatic, invokeinterface
    if (op >= 182 && op <= 185) {
      transferInvoke(owner, frame, ins);
      return;
    }

    // pop, dup, swap
    if (op >= 87 && op <= 95) {
      transferStackOp(frame, ins);
      return;
    }

    // new
    if (op == 187) {
      transferNew(owner, frame, ins);
      return;
    }

    // array, checkcast, instanceof, monitor
    if ((op >= 46 && op <= 53) || (op >= 79 && op <= 86) ||
        (op >= 188 && op <= 190) || (op >= 192 && op <= 195)) {
      transferObject(owner, frame, ins);
      return;
    }

    // invokedynamic
    if (op == 186) {
      transferInvokeDynamic(owner, frame, ins);
      return;
    }

    // wide
    if (op == 196) {
      transferWide(method, frame, ins);
      return;
    }

    throw unsupported(ins);
  }

  private static void transferConstant(
      NefDex.ClassInfo owner,
      NefDexStack.Frame frame,
      NefDexDecoder.Instruction ins)
      throws IOException {

    int op = ins.opcode;

    if (op == 1) {
      frame.push(NefDexStack.Value.nullValue());
      return;
    }

    if (op >= 2 && op <= 8) {
      push(frame, INT);
      return;
    }

    if (op == 9 || op == 10) {
      push(frame, LONG);
      return;
    }

    if (op >= 11 && op <= 13) {
      push(frame, FLOAT);
      return;
    }

    if (op == 14 || op == 15) {
      push(frame, DOUBLE);
      return;
    }

    if (op == 16 || op == 17) {
      push(frame, INT);
      return;
    }

    if (op == 18 || op == 19 || op == 20) {
      int index;

      if (op == 18) {
        index = operand(ins, 0);
      } else {
        index = (operand(ins, 0) << 8) |
            operand(ins, 1);
      }

      transferLdc(owner, frame, op, index);
      return;
    }

    throw unsupported(ins);
  }

  private static void transferLdc(
      NefDex.ClassInfo owner,
      NefDexStack.Frame frame,
      int opcode,
      int index)
      throws IOException {

    NefDex.ConstantPoolEntry entry =
        NefDex.constant(owner, index);

    NefDexStack.Value value;

    switch (entry.tag) {
      case 3:
        value = NefDexStack.Value.of(INT);
        break;

      case 4:
        value = NefDexStack.Value.of(FLOAT);
        break;

      case 5:
        value = NefDexStack.Value.of(LONG);
        break;

      case 6:
        value = NefDexStack.Value.of(DOUBLE);
        break;

      case 7:
        value = NefDexStack.Value.reference(
            "Ljava/lang/Class;");
        break;

      case 8:
        value = NefDexStack.Value.reference(
            "Ljava/lang/String;");
        break;

      case 15:
        value = NefDexStack.Value.reference(
            "Ljava/lang/invoke/MethodHandle;");
        break;

      case 16:
        value = NefDexStack.Value.reference(
            "Ljava/lang/invoke/MethodType;");
        break;

      case 17:
        value = NefDexStack.valueFromType(
            NefDexStack.resolveDynamicConstantType(
                owner, index));
        break;

      default:
        throw new IOException(
            "Constant pool tag tidak didukung ldc: " +
            entry.tag + " pada index " + index);
    }

    boolean category2 = value.width() == 2;

    if (opcode == 20 && !category2) {
      throw new IOException(
          "ldc2_w membutuhkan category-2, ditemukan " +
          value);
    }

    if (opcode != 20 && category2) {
      throw new IOException(
          "ldc/ldc_w tidak boleh memuat category-2: " +
          value);
    }

    frame.push(value);
  }

  private static void transferLoad(
      NefDex.Method method,
      NefDexStack.Frame frame,
      int opcode,
      int index)
      throws IOException {

    NefDexStack.Kind kind;

    switch (opcode) {
      case 21: kind = INT; break;
      case 22: kind = LONG; break;
      case 23: kind = FLOAT; break;
      case 24: kind = DOUBLE; break;
      case 25: kind = REFERENCE; break;
      default:
        throw new IOException(
            "Opcode load tidak dikenal: " + opcode);
    }

    int width = kind == LONG || kind == DOUBLE ? 2 : 1;
    checkLocal(method, index, width);

    NefDexStack.Value value =
        frame.loadLocal(index, kind);

    frame.push(value);
  }

  private static void transferStore(
      NefDex.Method method,
      NefDexStack.Frame frame,
      int opcode,
      int index)
      throws IOException {

    NefDexStack.Kind kind;

    switch (opcode) {
      case 54: kind = INT; break;
      case 55: kind = LONG; break;
      case 56: kind = FLOAT; break;
      case 57: kind = DOUBLE; break;
      case 58: kind = null; break;
      default:
        throw new IOException(
            "Opcode store tidak dikenal: " + opcode);
    }

    int width = kind == LONG || kind == DOUBLE ? 2 : 1;
    checkLocal(method, index, width);

    NefDexStack.Value value;

    if (kind != null) {
      value = NefDexStack.popKind(frame, kind);
    } else {
      value = frame.pop();

      if (!value.isReferenceLike() &&
          value.kind != NefDexStack.Kind.RETURN_ADDRESS) {
        throw new IOException(
            "astore membutuhkan reference atau return address, " +
            "ditemukan " + value);
      }
    }

    frame.storeLocal(index, value);
  }

  private static void transferArithmetic(
      NefDexStack.Frame frame, int opcode)
      throws IOException {

    int group = (opcode - 96) % 4;
    NefDexStack.Kind kind = kindForNumericGroup(group);

    NefDexStack.popKind(frame, kind);
    NefDexStack.popKind(frame, kind);
    push(frame, kind);
  }

  private static void transferShift(
      NefDexStack.Frame frame, int opcode)
      throws IOException {

    boolean isLong = (opcode & 1) == 1;

    NefDexStack.popInt(frame);
    NefDexStack.popKind(frame, isLong ? LONG : INT);
    push(frame, isLong ? LONG : INT);
  }

  private static void transferBitwise(
      NefDexStack.Frame frame, int opcode)
      throws IOException {

    boolean isLong = (opcode & 1) == 1;
    NefDexStack.Kind kind = isLong ? LONG : INT;

    NefDexStack.popKind(frame, kind);
    NefDexStack.popKind(frame, kind);
    push(frame, kind);
  }

  private static void transferConversion(
      NefDexStack.Frame frame, int opcode)
      throws IOException {

    NefDexStack.Kind from;
    NefDexStack.Kind to;

    switch (opcode) {
      case 133: from = INT;    to = LONG;   break;
      case 134: from = INT;    to = FLOAT;  break;
      case 135: from = INT;    to = DOUBLE; break;
      case 136: from = LONG;   to = INT;    break;
      case 137: from = LONG;   to = FLOAT;  break;
      case 138: from = LONG;   to = DOUBLE; break;
      case 139: from = FLOAT;  to = INT;    break;
      case 140: from = FLOAT;  to = LONG;   break;
      case 141: from = FLOAT;  to = DOUBLE; break;
      case 142: from = DOUBLE; to = INT;    break;
      case 143: from = DOUBLE; to = LONG;   break;
      case 144: from = DOUBLE; to = FLOAT;  break;
      case 145:
      case 146:
      case 147:
        from = INT;
        to = INT;
        break;
      default:
        throw new IOException(
            "Opcode conversion tidak dikenal: " + opcode);
    }

    NefDexStack.popKind(frame, from);
    push(frame, to);
  }

  private static void transferComparison(
      NefDexStack.Frame frame, int opcode)
      throws IOException {

    NefDexStack.Kind kind;

    if (opcode == 148)
      kind = LONG;
    else if (opcode == 149 || opcode == 150)
      kind = FLOAT;
    else
      kind = DOUBLE;

    NefDexStack.popKind(frame, kind);
    NefDexStack.popKind(frame, kind);
    push(frame, INT);
  }

  /**
   * Transfer semantics untuk branch, switch, dan return.
   * Pemilihan target cabang dilakukan oleh CFG, bukan transfer.
   */
  /**
   * Transfer semantics untuk akses field JVM.
   *
   * getstatic : push field value
   * putstatic : pop field value
   * getfield  : pop objectref, push field value
   * putfield  : pop field value, lalu objectref
   */
  private static void transferField(
      NefDex.ClassInfo owner,
      NefDexStack.Frame frame,
      NefDexDecoder.Instruction ins)
      throws IOException {

    int opcode = ins.opcode;
    int cpIndex = constantPoolIndex(ins);

    NefDexStack.MemberRef member =
        NefDexStack.resolveMemberRef(owner, cpIndex);

    if (!member.isField()) {
      throw new IOException(
          "Field opcode membutuhkan CONSTANT_Fieldref: " +
          member);
    }

    NefDexStack.Type fieldType =
        NefDexStack.parseFieldDescriptor(member.descriptor);

    switch (opcode) {
      case 178: // getstatic
        NefDexStack.pushType(frame, fieldType);
        return;

      case 179: // putstatic
        popFieldValue(frame, fieldType);
        return;

      case 180: // getfield
        NefDexStack.popReference(frame);
        NefDexStack.pushType(frame, fieldType);
        return;

      case 181: // putfield
        popFieldValue(frame, fieldType);
        if (isOwnFieldOnUninitializedThis(owner, frame, member))
          frame.pop();
        else
          NefDexStack.popReference(frame);
        return;

      default:
        throw unsupported(ins);
    }
  }

  /**
   * Memvalidasi dan mengambil nilai field sesuai descriptor.
   */
  private static void transferInvoke(
      NefDex.ClassInfo owner,
      NefDexStack.Frame frame,
      NefDexDecoder.Instruction ins)
      throws IOException {

    int op = ins.opcode;
    NefDexStack.MemberRef member =
        NefDexStack.resolveMemberRef(owner, constantPoolIndex(ins));

    boolean tagOk = member.isMethod();
    if (op == 182)
      tagOk = tagOk && !member.isInterfaceMethod();
    if (op == 185)
      tagOk = member.isInterfaceMethod();
    if (!tagOk)
      throw new IOException(
          "Tag member tidak cocok untuk " + ins.name + ": " + member);

    boolean init = member.name.equals("<init>");
    if (member.name.startsWith("<") && !(init && op == 183))
      throw new IOException("Pemanggilan tidak valid: " + member);

    NefDexStack.MethodDescriptor type =
        NefDexStack.parseMethodDescriptor(member.descriptor);

    if (init && type.returnType.width != 0)
      throw new IOException("<init> harus void: " + member);

    if (op == 185 && operand(ins, 2) != type.parameterSlots() + 1)
      throw new IOException("Count invokeinterface salah: " + member);

    for (int i = type.parameters.size() - 1; i >= 0; i--)
      popFieldValue(frame, type.parameters.get(i));

    if (init) {
      NefDexStack.Value target = frame.pop();
      if (target.kind != NefDexStack.Kind.UNINITIALIZED)
        throw new IOException(
            "<init> butuh objek UNINITIALIZED, ditemukan " + target);

      if (target.allocationOffset >= 0 &&
          !target.descriptor.equals("L" + member.owner + ";"))
        throw new IOException(
            "Class <init> tidak cocok dengan objek new: " + member);

      frame.initialize(target,
          NefDexStack.Value.reference(target.descriptor));
    } else if (op != 184) {
      NefDexStack.popReference(frame);
    }

    if (type.returnType.width != 0)
      NefDexStack.pushType(frame, type.returnType);
  }

  /** JVM mengizinkan putfield field milik class sendiri sebelum super(). */
  private static boolean isOwnFieldOnUninitializedThis(
      NefDex.ClassInfo owner,
      NefDexStack.Frame frame,
      NefDexStack.MemberRef member)
      throws IOException {

    NefDexStack.Value target = frame.peek();
    if (target.kind != NefDexStack.Kind.UNINITIALIZED ||
        target.allocationOffset != -1 ||
        !member.owner.equals(owner.name))
      return false;

    for (NefDex.FieldInfo field : owner.fields) {
      if (field.name.equals(member.name) &&
          field.descriptor.equals(member.descriptor))
        return true;
    }
    return false;
  }

  private static void transferNew(
      NefDex.ClassInfo owner,
      NefDexStack.Frame frame,
      NefDexDecoder.Instruction ins)
      throws IOException {

    int index = constantPoolIndex(ins);
    if (NefDex.constant(owner, index).tag != 7)
      throw new IOException("new butuh CONSTANT_Class: " + index);

    String name = NefDex.className(owner.constantPool, index);
    if (name.startsWith("["))
      throw new IOException("new tidak boleh untuk array: " + name);

    NefDexStack.Value value =
        NefDexStack.Value.uninitialized("L" + name + ";", ins.offset);

    if (frame.values().contains(value))
      throw new IOException("Objek new lama masih di stack: " + value);

    // Salinan lama di locals tidak boleh dipakai lagi.
    frame.initialize(value, NefDexStack.Value.top());
    frame.push(value);
  }

  private static void transferStackOp(
      NefDexStack.Frame frame,
      NefDexDecoder.Instruction ins)
      throws IOException {

    int op = ins.opcode;

    if (op == 87 || op == 88) {
      popGroup(frame, op - 86);
      return;
    }

    if (op == 95) {
      NefDexStack.Value a = NefDexStack.popCategory1(frame);
      NefDexStack.Value b = NefDexStack.popCategory1(frame);
      frame.push(a);
      frame.push(b);
      return;
    }

    // dup, dup_x1, dup_x2, dup2, dup2_x1, dup2_x2
    int size = op <= 91 ? 1 : 2;
    int skip = op - (size == 1 ? 89 : 92);

    java.util.List<NefDexStack.Value> top = popGroup(frame, size);
    java.util.List<NefDexStack.Value> under = popGroup(frame, skip);

    pushAll(frame, top);
    pushAll(frame, under);
    pushAll(frame, top);
  }

  /** Ambil nilai selebar tepat "slots" slot, urut dari bawah ke atas. */
  private static java.util.List<NefDexStack.Value> popGroup(
      NefDexStack.Frame frame, int slots)
      throws IOException {

    java.util.LinkedList<NefDexStack.Value> group =
        new java.util.LinkedList<>();

    while (slots > 0) {
      NefDexStack.Value value = frame.pop();
      slots -= value.width();
      if (slots < 0)
        throw new IOException("Category stack tidak valid: " + value);
      group.addFirst(value);
    }

    return group;
  }

  private static void pushAll(
      NefDexStack.Frame frame,
      java.util.List<NefDexStack.Value> group)
      throws IOException {

    for (NefDexStack.Value value : group)
      frame.push(value);
  }

  private static void transferObject(
      NefDex.ClassInfo owner,
      NefDexStack.Frame frame,
      NefDexDecoder.Instruction ins)
      throws IOException {

    int op = ins.opcode;

    if (op >= 46 && op <= 53) {
      NefDexStack.popInt(frame);
      NefDexStack.Value array = popArray(frame, op - 46);

      if (op != 50) {
        push(frame, elementKind(op - 46));
      } else if (array.kind == NefDexStack.Kind.NULL) {
        frame.push(NefDexStack.Value.nullValue());
      } else {
        frame.push(NefDexStack.Value.reference(
            array.descriptor.substring(1)));
      }
      return;
    }

    if (op >= 79 && op <= 86) {
      if (op == 83)
        NefDexStack.popReference(frame);
      else
        NefDexStack.popKind(frame, elementKind(op - 79));
      NefDexStack.popInt(frame);
      popArray(frame, op - 79);
      return;
    }

    if (op == 188) {
      int atype = operand(ins, 0);
      if (atype < 4 || atype > 11)
        throw new IOException("atype newarray tidak valid: " + atype);
      NefDexStack.popInt(frame);
      frame.push(NefDexStack.Value.reference(
          "[" + "ZCFDBSIJ".charAt(atype - 4)));
      return;
    }

    if (op == 190) {
      NefDexStack.Value array = NefDexStack.popReference(frame);
      if (array.kind != NefDexStack.Kind.NULL &&
          !array.descriptor.startsWith("["))
        throw new IOException("Tipe array tidak cocok: " + array);
      push(frame, INT);
      return;
    }

    if (op == 194 || op == 195) {
      NefDexStack.popReference(frame);
      return;
    }

    // anewarray, checkcast, instanceof
    int index = constantPoolIndex(ins);
    if (NefDex.constant(owner, index).tag != 7)
      throw new IOException("Butuh CONSTANT_Class: " + index);

    String name = NefDex.className(owner.constantPool, index);
    String descriptor = name.startsWith("[") ? name : "L" + name + ";";

    if (op == 189) {
      NefDexStack.popInt(frame);
      frame.push(NefDexStack.Value.reference("[" + descriptor));
      return;
    }

    NefDexStack.Value value = NefDexStack.popReference(frame);

    if (op == 193)
      push(frame, INT);
    else if (value.kind == NefDexStack.Kind.NULL)
      frame.push(value);
    else
      frame.push(NefDexStack.Value.reference(descriptor));
  }

  /** Urutan tipe: int long float double reference byte char short. */
  private static NefDexStack.Kind elementKind(int type) {
    switch (type) {
      case 1: return LONG;
      case 2: return FLOAT;
      case 3: return DOUBLE;
      case 4: return REFERENCE;
      default: return INT;
    }
  }

  private static NefDexStack.Value popArray(
      NefDexStack.Frame frame, int type)
      throws IOException {

    NefDexStack.Value array = NefDexStack.popReference(frame);
    if (array.kind == NefDexStack.Kind.NULL)
      return array;

    String d = array.descriptor;
    boolean ok;
    if (type == 4)
      ok = d.startsWith("[L") || d.startsWith("[[");
    else if (type == 5)
      ok = d.equals("[B") || d.equals("[Z");
    else
      ok = d.equals("[" + "IJFD??CS".charAt(type));

    if (!ok)
      throw new IOException("Tipe array tidak cocok: " + array);
    return array;
  }

  private static void transferInvokeDynamic(
      NefDex.ClassInfo owner,
      NefDexStack.Frame frame,
      NefDexDecoder.Instruction ins)
      throws IOException {

    NefDexStack.MethodDescriptor type =
        NefDexStack.resolveInvokeDynamicDescriptor(
            owner, constantPoolIndex(ins));

    for (int i = type.parameters.size() - 1; i >= 0; i--)
      popFieldValue(frame, type.parameters.get(i));

    if (type.returnType.width != 0)
      NefDexStack.pushType(frame, type.returnType);
  }

  private static void popFieldValue(
      NefDexStack.Frame frame,
      NefDexStack.Type type)
      throws IOException {

    if (type.kind == NefDexStack.Kind.REFERENCE) {
      NefDexStack.popReference(frame);
      return;
    }

    NefDexStack.popKind(frame, type.kind);
  }

  private static void transferControl(
      NefDexStack.Frame frame,
      NefDexDecoder.Instruction ins)
      throws IOException {

    int op = ins.opcode;

    // ifeq .. ifle
    if (op >= 153 && op <= 158) {
      NefDexStack.popInt(frame);
      return;
    }

    // if_icmpeq .. if_icmple
    if (op >= 159 && op <= 164) {
      NefDexStack.popInt(frame);
      NefDexStack.popInt(frame);
      return;
    }

    // if_acmpeq / if_acmpne
    if (op == 165 || op == 166) {
      NefDexStack.popReference(frame);
      NefDexStack.popReference(frame);
      return;
    }

    // goto / goto_w
    if (op == 167 || op == 200)
      return;

    // jsr / jsr_w / ret memerlukan analisis subroutine khusus.
    if (op == 168 || op == 169 || op == 201)
      throw new IOException(
          "Legacy subroutine belum didukung: " + ins.name);

    // tableswitch / lookupswitch
    if (op == 170 || op == 171) {
      NefDexStack.popInt(frame);
      return;
    }

    // Return instructions
    switch (op) {
      case 172:
        NefDexStack.popInt(frame);
        return;

      case 173:
        NefDexStack.popLong(frame);
        return;

      case 174:
        NefDexStack.popFloat(frame);
        return;

      case 175:
        NefDexStack.popDouble(frame);
        return;

      case 176:
        NefDexStack.popReference(frame);
        return;

      case 177:
        return;

      case 191:
        NefDexStack.popReference(frame);
        return;

      case 198:
      case 199:
        NefDexStack.popReference(frame);
        return;

      default:
        throw unsupported(ins);
    }
  }

  private static void transferWide(
      NefDex.Method method,
      NefDexStack.Frame frame,
      NefDexDecoder.Instruction ins)
      throws IOException {

    int modified = operand(ins, 0);
    int index = operand(ins, 1);

    if (modified >= 21 && modified <= 25) {
      transferLoad(method, frame, modified, index);
      return;
    }

    if (modified >= 54 && modified <= 58) {
      transferStore(method, frame, modified, index);
      return;
    }

    if (modified == 132) {
      checkLocal(method, index, 1);
      frame.incrementLocal(index);
      return;
    }

    throw new IOException(
        "Opcode wide tidak didukung: " + modified);
  }

  private static NefDexStack.Kind kindForNumericGroup(
      int group) throws IOException {

    switch (group) {
      case 0: return INT;
      case 1: return LONG;
      case 2: return FLOAT;
      case 3: return DOUBLE;
      default:
        throw new IOException(
            "Grup numerik tidak valid: " + group);
    }
  }

  private static void checkLocal(
      NefDex.Method method,
      int index,
      int width)
      throws IOException {

    if (index < 0 || width < 1 ||
        index > method.maxLocals - width) {
      throw new IOException(
          "Indeks local di luar maxLocals: index=" +
          index + ", width=" + width +
          ", maxLocals=" + method.maxLocals);
    }
  }

  /**
   * Membaca indeks constant pool dari operand u2 JVM.
   * Format: indexbyte1, indexbyte2.
   */
  private static int constantPoolIndex(
      NefDexDecoder.Instruction ins)
      throws IOException {

    int high = operand(ins, 0);
    int low = operand(ins, 1);

    return (high << 8) | low;
  }

  private static int operand(
      NefDexDecoder.Instruction ins, int index)
      throws IOException {

    if (ins.operands == null ||
        index < 0 || index >= ins.operands.length) {
      throw new IOException(
          "Operand instruksi tidak tersedia: " +
          ins.name + " operand=" + index);
    }

    return ins.operands[index];
  }

  private static void push(
      NefDexStack.Frame frame,
      NefDexStack.Kind kind)
      throws IOException {
    frame.push(NefDexStack.Value.of(kind));
  }

  private static IOException unsupported(
      NefDexDecoder.Instruction ins) {
    return new IOException(
        "Transfer opcode belum didukung: " +
        ins.name + " (" + ins.opcode + ")");
  }
}
