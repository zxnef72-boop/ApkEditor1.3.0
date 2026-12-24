import editor.app.NefDex;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

public class NefDexBatchTest {
  public static void main(String[] args) throws Exception {
    File root = new File(".nef-test/project-classes");
    int total = 0;
    int ok = 0;
    int failed = 0;

    try (Stream<Path> paths = Files.walk(root.toPath())) {
      java.util.Iterator<Path> it = paths
          .filter(p -> p.toString().endsWith(".class"))
          .iterator();

      while (it.hasNext()) {
        File file = it.next().toFile();
        total++;

        try {
          NefDex.ClassInfo info = NefDex.read(file);
          ok++;
          System.out.println("[OK]   " + info.name
              + " | methods=" + info.methods.size());
        } catch (Exception e) {
          failed++;
          System.out.println("[FAIL] " + file);
          System.out.println("       " + e);
        }
      }
    }

    System.out.println("\n===== RESULT =====");
    System.out.println("TOTAL : " + total);
    System.out.println("OK    : " + ok);
    System.out.println("FAILED: " + failed);

    if (failed != 0) System.exit(1);
  }
}
