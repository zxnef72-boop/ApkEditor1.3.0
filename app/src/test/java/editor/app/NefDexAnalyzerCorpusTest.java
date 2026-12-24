import editor.app.NefDex;
import editor.app.NefDexAnalyzer;

import java.io.File;
import java.util.Map;
import java.util.TreeMap;

public class NefDexAnalyzerCorpusTest {

  static int classes;
  static int methods;
  static int passed;
  static int failed;
  static int skipped;

  static Map<String, Integer> failures =
      new TreeMap<>();

  static int printedFailures;

  public static void main(String[] args) throws Exception {
    File root = new File(args[0]);

    if (!root.isDirectory())
      throw new Exception("Folder tidak ditemukan: " + root);

    scan(root);

    System.out.println("\n===== NEFDEX CORPUS ANALYSIS =====");
    System.out.println("CLASSES       : " + classes);
    System.out.println("METHODS       : " + methods);
    System.out.println("PASSED        : " + passed);
    System.out.println("FAILED        : " + failed);
    System.out.println("SKIPPED       : " + skipped);

    System.out.println("\n===== FAILURE CATEGORIES =====");

    for (Map.Entry<String, Integer> entry :
         failures.entrySet()) {
      System.out.println(
          entry.getValue() + " : " + entry.getKey());
    }

    if (failed > 0) {
      System.out.println("\n===== FIRST FAILURES =====");
      System.out.println(
          "(Maksimal 25 contoh)");

      // Contoh kegagalan dicetak selama proses scan.
    }
  }

  static void scan(File directory) {
    File[] files = directory.listFiles();

    if (files == null)
      return;

    for (File file : files) {
      if (file.isDirectory()) {
        scan(file);
        continue;
      }

      if (!file.getName().endsWith(".class"))
        continue;

      try {
        analyzeClass(file);
      } catch (Exception error) {
        failed++;
        String reason = "CLASS: " + error.getMessage();
        failures.put(reason,
            failures.containsKey(reason)
                ? failures.get(reason) + 1 : 1);
      }
    }
  }

  static void analyzeClass(File file) throws Exception {
    NefDex.ClassInfo owner = NefDex.read(file);
    classes++;

    for (NefDex.Method method : owner.methods) {
      if (method.code == null) {
        skipped++;
        continue;
      }

      methods++;

      try {
        NefDexAnalyzer.Result result =
            NefDexAnalyzer.analyze(owner, method);

        if (result.processedBlocks != result.graph.blocks.size()) {
          throw new Exception(
              "Block tidak seluruhnya diproses: " +
              result.processedBlocks + "/" +
              result.graph.blocks.size());
        }

        passed++;

      } catch (Exception error) {
        failed++;

        String message = error.getMessage();
        if (message == null)
          message = error.getClass().getSimpleName();

        String reason = message;

        failures.put(reason,
            failures.containsKey(reason)
                ? failures.get(reason) + 1 : 1);

        if (printedFailures < 25) {
          System.out.println(
              "FAIL " + owner.name + "." +
              method.name + method.descriptor);
          System.out.println("     " + message);
          printedFailures++;
        }
      }
    }
  }
}
