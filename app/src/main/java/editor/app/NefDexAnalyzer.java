package editor.app;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Queue;

/**
 * JVM bytecode data-flow analyzer.
 *
 * Menghitung input dan output Frame untuk setiap basic block
 * menggunakan worklist dan control-flow graph.
 */
public final class NefDexAnalyzer {

  private NefDexAnalyzer() {}

  public static final class Result {
    public final NefDexFlow.FlowGraph graph;
    public final NefDexStack.Frame[] inputFrames;
    public final NefDexStack.Frame[] outputFrames;
    public final int processedBlocks;
    public final int mergeCount;

    Result(
        NefDexFlow.FlowGraph graph,
        NefDexStack.Frame[] inputFrames,
        NefDexStack.Frame[] outputFrames,
        int processedBlocks,
        int mergeCount) {

      this.graph = graph;
      this.inputFrames = inputFrames;
      this.outputFrames = outputFrames;
      this.processedBlocks = processedBlocks;
      this.mergeCount = mergeCount;
    }

    public NefDexStack.Frame input(int blockId) {
      return inputFrames[blockId] == null
          ? null : inputFrames[blockId].copy();
    }

    public NefDexStack.Frame output(int blockId) {
      return outputFrames[blockId] == null
          ? null : outputFrames[blockId].copy();
    }

    public String report() {
      StringBuilder out = new StringBuilder();

      out.append("===== NEFDEX ANALYSIS =====\n");
      out.append("BLOCKS       : ")
          .append(graph.blocks.size()).append('\n');
      out.append("INSTRUCTIONS : ")
          .append(graph.instructionCount()).append('\n');
      out.append("PROCESSED    : ")
          .append(processedBlocks).append('\n');
      out.append("MERGES       : ")
          .append(mergeCount).append('\n');

      for (NefDexFlow.BasicBlock block : graph.blocks) {
        out.append('\n').append(block).append('\n');

        NefDexStack.Frame input = inputFrames[block.id];
        NefDexStack.Frame output = outputFrames[block.id];

        out.append("  IN : ")
            .append(input == null ? "<unreachable>" : input)
            .append('\n');

        out.append("  OUT: ")
            .append(output == null ? "<unprocessed>" : output)
            .append('\n');
      }

      return out.toString();
    }
  }

  public static Result analyze(
      NefDex.ClassInfo owner,
      NefDex.Method method) throws IOException {

    if (owner == null || method == null)
      throw new IOException("ClassInfo/Method null");

    NefDexFlow.FlowGraph graph =
        NefDexFlow.build(method);

    if (graph.blocks.isEmpty()) {
      return new Result(
          graph,
          new NefDexStack.Frame[0],
          new NefDexStack.Frame[0],
          0,
          0);
    }

    if (graph.hasLegacySubroutine)
      throw new IOException(
          "Analyzer belum mendukung JVM jsr/ret");

    int count = graph.blocks.size();

    NefDexStack.Frame[] inputs =
        new NefDexStack.Frame[count];

    NefDexStack.Frame[] outputs =
        new NefDexStack.Frame[count];

    boolean[] queued = new boolean[count];

    Queue<Integer> worklist = new ArrayDeque<>();

    int entry = graph.entryBlock;

    if (entry < 0 || entry >= count)
      throw new IOException("Entry block tidak valid: " + entry);

    inputs[entry] =
        NefDexStack.initialFrame(owner, method);

    worklist.add(entry);
    queued[entry] = true;

    int processed = 0;
    int merges = 0;

    while (!worklist.isEmpty()) {
      int blockId = worklist.remove();
      queued[blockId] = false;

      NefDexFlow.BasicBlock block =
          graph.blockById(blockId);

      if (block == null)
        throw new IOException(
            "Basic block tidak ditemukan: " + blockId);

      NefDexStack.Frame input = inputs[blockId];

      if (input == null)
        continue;

      NefDexStack.Frame output = input.copy();

      for (NefDexDecoder.Instruction ins :
           block.instructions) {

        // Exception bisa terjadi sebelum instruksi ini selesai.
        for (NefDexFlow.Edge edge : graph.outgoing(blockId)) {
          if (!NefDexFlow.Edge.EXCEPTION.equals(edge.type))
            continue;

          String caught = edge.catchType == 0
              ? "java/lang/Throwable"
              : NefDex.className(owner.constantPool, edge.catchType);

          NefDexStack.Frame thrown = output.copy();
          thrown.clear();
          thrown.push(NefDexStack.Value.reference("L" + caught + ";"));

          boolean changed = true;
          if (inputs[edge.to] == null) {
            inputs[edge.to] = thrown;
          } else {
            changed = inputs[edge.to].mergeFrom(thrown);
            merges++;
          }

          if (changed && !queued[edge.to]) {
            worklist.add(edge.to);
            queued[edge.to] = true;
          }
        }

        try {
          NefDexTransfer.apply(
              owner, method, output, ins);
        } catch (IOException error) {
          throw new IOException(
              "Analisis gagal pada " + block +
              ", offset=" + ins.offset +
              ", opcode=" + ins.name +
              ": " + error.getMessage(),
              error);
        }
      }

      if (outputs[blockId] == null)
        processed++;
      outputs[blockId] = output.copy();

      for (NefDexFlow.Edge edge :
           graph.outgoing(blockId)) {

        if (NefDexFlow.Edge.EXCEPTION.equals(edge.type))
          continue;

        int targetId = edge.to;

        if (targetId < 0 || targetId >= count)
          throw new IOException(
              "Edge memiliki target tidak valid: " + edge);

        if (inputs[targetId] == null) {
          inputs[targetId] = output.copy();

          if (!queued[targetId]) {
            worklist.add(targetId);
            queued[targetId] = true;
          }

        } else {
          boolean changed =
              inputs[targetId].mergeFrom(output);

          merges++;

          if (changed && !queued[targetId]) {
            worklist.add(targetId);
            queued[targetId] = true;
          }
        }
      }
    }

    return new Result(
        graph, inputs, outputs, processed, merges);
  }
}
