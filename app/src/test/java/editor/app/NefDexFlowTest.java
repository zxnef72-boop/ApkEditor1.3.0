import editor.app.*;
import java.io.*;
import java.util.*;

public class NefDexFlowTest {

  static int classes;
  static int methods;
  static int blocks;
  static int edges;
  static int instructions;
  static int failed;
  static int legacy;

  public static void main(String[] args) throws Exception {
    File root = new File(".nef-test/project-classes");

    List<File> files = new ArrayList<>();
    collect(root, files);

    for (File file : files) {
      NefDex.ClassInfo c = NefDex.read(file);
      classes++;

      for (NefDex.Method method : c.methods) {
        if (method.code == null)
          continue;

        methods++;

        try {
          NefDexFlow.FlowGraph graph =
              NefDexFlow.build(method);

          blocks += graph.blocks.size();
          edges += graph.edges.size();
          instructions += graph.instructionCount();

          if (graph.hasLegacySubroutine)
            legacy++;

          if (graph.instructionCount() == 0 &&
              method.code.length != 0) {
            throw new IOException(
                "Bytecode tidak masuk ke basic block");
          }

        } catch (Exception e) {
          failed++;

          System.out.println(
              "\nFAILED: " + c.name + "." +
              method.name + method.descriptor);

          System.out.println(e.getMessage());
        }
      }
    }

    System.out.println("\n========== FLOW TEST ==========");
    System.out.println("CLASSES      : " + classes);
    System.out.println("METHODS      : " + methods);
    System.out.println("INSTRUCTIONS : " + instructions);
    System.out.println("BLOCKS       : " + blocks);
    System.out.println("EDGES        : " + edges);
    System.out.println("LEGACY       : " + legacy);
    System.out.println("FAILED       : " + failed);
  }

  static void collect(File dir, List<File> files) {
    File[] list = dir.listFiles();

    if (list == null)
      return;

    for (File file : list) {
      if (file.isDirectory()) {
        collect(file, files);
      } else if (file.getName().endsWith(".class")) {
        files.add(file);
      }
    }
  }
}
