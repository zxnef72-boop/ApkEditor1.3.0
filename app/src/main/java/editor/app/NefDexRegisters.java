package editor.app;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Pemetaan slot JVM ke register DEX. */
public final class NefDexRegisters {

  public static final int TEMPS = 2;

  public static final class Move {
    public final int dest;
    public final int src;
    public final NefDexStack.Kind kind;

    Move(int dest, int src, NefDexStack.Kind kind) {
      this.dest = dest;
      this.src = src;
      this.kind = kind;
    }
  }

  public final int registers;
  public final int ins;
  public final int stackBase;
  public final int tempBase;
  public final List<Move> entryMoves = new ArrayList<>();

  private NefDexRegisters(int maxLocals, int maxStack, int ins) {
    this.ins = ins;
    this.stackBase = maxLocals;
    this.tempBase = maxLocals + maxStack;
    this.registers = tempBase + TEMPS;
  }

  public int local(int slot) {
    return slot;
  }

  public int stack(int slot) {
    return stackBase + slot;
  }

  public static NefDexRegisters of(
      NefDex.ClassInfo owner, NefDex.Method method) throws IOException {

    int ins = NefDexStack.parseMethodDescriptor(method.descriptor)
        .parameterSlots();
    if ((method.accessFlags & 0x0008) == 0)
      ins++;

    if (ins > method.maxLocals)
      throw new IOException("Parameter melebihi maxLocals: " + method.name);

    NefDexRegisters r =
        new NefDexRegisters(method.maxLocals, method.maxStack, ins);
    if (r.registers > 65535)
      throw new IOException("Register DEX terlalu banyak: " + r.registers);

    List<NefDexStack.Value> locals =
        NefDexStack.initialFrame(owner, method).localValues();

    for (int i = 0; i < ins; i++) {
      NefDexStack.Kind kind = locals.get(i).kind;
      if (kind != NefDexStack.Kind.WIDE_TAIL)
        r.entryMoves.add(new Move(i, r.registers - ins + i, kind));
    }

    return r;
  }
}
