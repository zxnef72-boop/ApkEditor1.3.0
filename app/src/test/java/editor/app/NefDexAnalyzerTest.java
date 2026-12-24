import editor.app.NefDex;
import editor.app.NefDexAnalyzer;
import java.io.File;

public class NefDexAnalyzerTest {

  public static void main(String[] args) throws Exception {
    NefDex.ClassInfo owner =
        NefDex.read(new File(args[0]));

    int passed = 0;
    int failed = 0;

    String[] targets = {"choose", "loop"};

    for (String name : targets) {
      try {
        NefDex.Method selected = null;

        for (NefDex.Method method : owner.methods) {
          if (method.name.equals(name)) {
            selected = method;
            break;
          }
        }

        if (selected == null)
          throw new Exception("Method tidak ditemukan: " + name);

        NefDexAnalyzer.Result result =
            NefDexAnalyzer.analyze(owner, selected);

        if (result.processedBlocks == 0)
          throw new Exception("Tidak ada block diproses");

        System.out.println("\nPASS: " + name);
        System.out.println(result.report());

        passed++;

      } catch (Exception error) {
        System.out.println("\nFAIL: " + name);
        error.printStackTrace(System.out);
        failed++;
      }
    }

    System.out.println("\n===== ANALYZER TEST =====");
    System.out.println("PASSED: " + passed);
    System.out.println("FAILED: " + failed);

    if (failed > 0)
      throw new RuntimeException("Analyzer test gagal");
  }
}
