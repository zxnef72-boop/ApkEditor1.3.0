package editor.app;

import java.io.IOException;
import java.util.*;

public final class NefDexFlow {

  private NefDexFlow() {}

  public static final class BasicBlock {
    public final int id;
    public final int start;
    public final int end;
    public final List<NefDexDecoder.Instruction> instructions =
        new ArrayList<>();

    public boolean legacySubroutine;

    BasicBlock(int id, int start, int end) {
      this.id = id;
      this.start = start;
      this.end = end;
    }

    public NefDexDecoder.Instruction last() {
      return instructions.isEmpty()
          ? null : instructions.get(instructions.size() - 1);
    }

    @Override
    public String toString() {
      return "B" + id + "[" + start + ".." + end + ")";
    }
  }

  public static final class Edge {
    public static final String FALLTHROUGH = "FALLTHROUGH";
    public static final String CONDITIONAL = "CONDITIONAL";
    public static final String GOTO = "GOTO";
    public static final String SWITCH = "SWITCH";
    public static final String JSR = "JSR";
    public static final String EXCEPTION = "EXCEPTION";

    public final int from;
    public final int to;
    public final String type;

    public final int exceptionIndex;
    public final int catchType;

    Edge(int from, int to, String type) {
      this(from, to, type, -1, 0);
    }

    Edge(int from, int to, String type,
         int exceptionIndex, int catchType) {
      this.from = from;
      this.to = to;
      this.type = type;
      this.exceptionIndex = exceptionIndex;
      this.catchType = catchType;
    }

    @Override
    public String toString() {
      return "B" + from + " -> B" + to + " [" + type + "]";
    }
  }

  public static final class FlowGraph {
    public final int codeLength;
    public final List<BasicBlock> blocks = new ArrayList<>();
    public final List<Edge> edges = new ArrayList<>();

    public int entryBlock = -1;

    // JVM jsr/ret memerlukan analisis subroutine khusus.
    public boolean hasLegacySubroutine;

    private final Map<Integer, BasicBlock> byOffset =
        new LinkedHashMap<>();

    FlowGraph(int codeLength) {
      this.codeLength = codeLength;
    }

    public BasicBlock blockAt(int offset) {
      return byOffset.get(offset);
    }

    public BasicBlock blockById(int id) {
      if (id < 0 || id >= blocks.size())
        return null;
      return blocks.get(id);
    }

    public List<Edge> outgoing(int blockId) {
      List<Edge> result = new ArrayList<>();

      for (Edge edge : edges) {
        if (edge.from == blockId)
          result.add(edge);
      }

      return result;
    }

    public List<Edge> incoming(int blockId) {
      List<Edge> result = new ArrayList<>();

      for (Edge edge : edges) {
        if (edge.to == blockId)
          result.add(edge);
      }

      return result;
    }

    public int instructionCount() {
      int count = 0;

      for (BasicBlock block : blocks)
        count += block.instructions.size();

      return count;
    }

    public String report() {
      StringBuilder s = new StringBuilder();

      s.append("CODE LENGTH: ").append(codeLength).append('\n');
      s.append("BLOCKS: ").append(blocks.size()).append('\n');
      s.append("EDGES: ").append(edges.size()).append('\n');
      s.append("ENTRY: B").append(entryBlock).append('\n');
      s.append("LEGACY SUBROUTINE: ")
          .append(hasLegacySubroutine).append('\n');

      for (BasicBlock block : blocks) {
        s.append('\n')
            .append(block)
            .append(" instructions=")
            .append(block.instructions.size());

        if (block.legacySubroutine)
          s.append(" LEGACY");

        s.append('\n');

        for (NefDexDecoder.Instruction ins :
             block.instructions) {
          s.append("  ").append(ins).append('\n');
        }

        for (Edge edge : outgoing(block.id)) {
          s.append("  -> B")
              .append(edge.to)
              .append(" [")
              .append(edge.type)
              .append("]\n");
        }
      }

      return s.toString();
    }
  }

  public static FlowGraph build(NefDex.Method method)
      throws IOException {

    if (method == null)
      throw new IOException("Method null");

    if (method.code == null)
      throw new IOException("Method tidak memiliki Code attribute");

    return build(method.code, method.exceptionTable);
  }

  public static FlowGraph build(byte[] code)
      throws IOException {
    return build(code, Collections
        .<NefDex.ExceptionHandler>emptyList());
  }

  public static FlowGraph build(
      byte[] code,
      List<NefDex.ExceptionHandler> handlers)
      throws IOException {

    if (code == null)
      throw new IOException("Bytecode null");

    if (handlers == null)
      throw new IOException("Exception table null");

    List<NefDexDecoder.Instruction> instructions =
        NefDexDecoder.decode(code);

    FlowGraph graph = new FlowGraph(code.length);

    if (instructions.isEmpty()) {
      if (!handlers.isEmpty())
        throw new IOException(
            "Exception handler ditemukan pada method kosong");
      return graph;
    }

    Map<Integer, NefDexDecoder.Instruction> instructionAt =
        new HashMap<>();

    TreeSet<Integer> leaders = new TreeSet<>();

    leaders.add(0);

    for (NefDexDecoder.Instruction ins : instructions) {
      instructionAt.put(ins.offset, ins);

      int next = ins.offset + ins.length;

      for (int target : ins.targets)
        leaders.add(target);

      if (isBlockTerminator(ins) && next < code.length)
        leaders.add(next);
    }

    validateHandlers(code.length, instructionAt, handlers);

    for (NefDex.ExceptionHandler handler : handlers) {
      leaders.add(handler.startPc);
      leaders.add(handler.handlerPc);

      if (handler.endPc < code.length)
        leaders.add(handler.endPc);
    }

    List<Integer> starts = new ArrayList<>(leaders);

    for (int i = 0; i < starts.size(); i++) {
      int start = starts.get(i);
      int end = i + 1 < starts.size()
          ? starts.get(i + 1) : code.length;

      if (!instructionAt.containsKey(start))
        throw new IOException(
            "Basic block bukan awal instruksi: " + start);

      BasicBlock block = new BasicBlock(
          graph.blocks.size(), start, end);

      graph.blocks.add(block);

      // Map setiap offset awal instruksi ke block pemiliknya.
      graph.byOffset.put(start, block);
    }

    // Masukkan instruksi ke dalam block.
    int blockIndex = 0;

    for (NefDexDecoder.Instruction ins : instructions) {
      while (blockIndex + 1 < graph.blocks.size() &&
             ins.offset >= graph.blocks.get(blockIndex).end) {
        blockIndex++;
      }

      BasicBlock block = graph.blocks.get(blockIndex);

      if (ins.offset < block.start || ins.offset >= block.end)
        throw new IOException(
            "Instruksi berada di luar basic block: " + ins.offset);

      block.instructions.add(ins);

      if (isLegacySubroutineInstruction(ins)) {
        block.legacySubroutine = true;
        graph.hasLegacySubroutine = true;
      }
    }

    graph.entryBlock = graph.blocks.get(0).id;

    // Bangun control-flow edges.
    for (BasicBlock block : graph.blocks) {
      NefDexDecoder.Instruction last = block.last();

      if (last == null)
        throw new IOException("Basic block kosong: " + block.id);

      int op = last.opcode;
      int next = last.offset + last.length;

      if (isConditional(op)) {
        addTargets(graph, block, last,
            Edge.CONDITIONAL);

        addFallthrough(graph, block, next);

      } else if (op == 167 || op == 200) {
        addTargets(graph, block, last, Edge.GOTO);

      } else if (op == 170 || op == 171) {
        addTargets(graph, block, last, Edge.SWITCH);

      } else if (op == 168 || op == 201) {
        // jsr melompat ke subroutine dan menyimpan return address.
        addTargets(graph, block, last, Edge.JSR);

      } else if (isRet(last)) {
        // ret memiliki target dinamis dari returnAddress local.
        graph.hasLegacySubroutine = true;

      } else if (isReturn(op) || op == 191) {
        // return dan athrow tidak memiliki successor normal.

      } else {
        addFallthrough(graph, block, next);
      }
    }

    // Exception edges: setiap block yang beririsan dengan
    // protected range dapat berpindah ke handler terkait.
    for (int h = 0; h < handlers.size(); h++) {
      NefDex.ExceptionHandler handler = handlers.get(h);
      BasicBlock target = graph.blockAt(handler.handlerPc);

      for (BasicBlock block : graph.blocks) {
        if (block.start >= handler.startPc &&
            block.end <= handler.endPc) {

          graph.edges.add(new Edge(
              block.id,
              target.id,
              Edge.EXCEPTION,
              h,
              handler.catchType));
        }
      }
    }

    return graph;
  }

  private static void validateHandlers(
      int codeLength,
      Map<Integer, NefDexDecoder.Instruction> instructionAt,
      List<NefDex.ExceptionHandler> handlers)
      throws IOException {

    for (int i = 0; i < handlers.size(); i++) {
      NefDex.ExceptionHandler h = handlers.get(i);

      if (h.startPc < 0 ||
          h.startPc >= h.endPc ||
          h.endPc > codeLength) {
        throw new IOException(
            "Exception range tidak valid pada entry " + i);
      }

      if (!instructionAt.containsKey(h.startPc))
        throw new IOException(
            "Exception start bukan batas instruksi: " + h.startPc);

      if (h.endPc != codeLength &&
          !instructionAt.containsKey(h.endPc)) {
        throw new IOException(
            "Exception end bukan batas instruksi: " + h.endPc);
      }

      if (!instructionAt.containsKey(h.handlerPc))
        throw new IOException(
            "Handler bukan batas instruksi: " + h.handlerPc);
    }
  }

  private static void addTargets(
      FlowGraph graph,
      BasicBlock from,
      NefDexDecoder.Instruction ins,
      String type) throws IOException {

    if (ins.targets.length == 0)
      throw new IOException(
          "Instruksi branch tidak memiliki target: " + ins.offset);

    for (int offset : ins.targets) {
      BasicBlock target = graph.blockAt(offset);

      if (target == null)
        throw new IOException(
            "Target tidak memiliki basic block: " + offset);

      graph.edges.add(new Edge(from.id, target.id, type));
    }
  }

  private static void addFallthrough(
      FlowGraph graph,
      BasicBlock from,
      int next) throws IOException {

    if (next >= graph.codeLength)
      return;

    BasicBlock target = graph.blockAt(next);

    if (target == null)
      throw new IOException(
          "Fallthrough tidak memiliki basic block: " + next);

    graph.edges.add(new Edge(
        from.id, target.id, Edge.FALLTHROUGH));
  }

  private static boolean isConditional(int op) {
    return (op >= 153 && op <= 166) ||
        op == 198 || op == 199;
  }

  private static boolean isReturn(int op) {
    return op >= 172 && op <= 177;
  }

  private static boolean isRet(
      NefDexDecoder.Instruction ins) {

    return ins.opcode == 169 ||
        (ins.opcode == 196 &&
         ins.operands.length > 0 &&
         ins.operands[0] == 169);
  }

  private static boolean isLegacySubroutineInstruction(
      NefDexDecoder.Instruction ins) {

    return ins.opcode == 168 ||
        ins.opcode == 201 ||
        isRet(ins);
  }

  private static boolean isBlockTerminator(
      NefDexDecoder.Instruction ins) {

    int op = ins.opcode;

    return isConditional(op) ||
        op == 167 || op == 168 ||
        op == 170 || op == 171 ||
        op == 172 || op == 173 ||
        op == 174 || op == 175 ||
        op == 176 || op == 177 ||
        op == 191 ||
        op == 200 || op == 201 ||
        isRet(ins);
  }
}
