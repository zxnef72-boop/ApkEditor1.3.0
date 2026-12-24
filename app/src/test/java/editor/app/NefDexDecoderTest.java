import editor.app.NefDex;
import editor.app.NefDexDecoder;
import java.io.File;
import java.util.*;

public class NefDexDecoderTest {
  public static void main(String[] args) throws Exception {
    File root = new File(".nef-test/project-classes");
    List<File> files = new ArrayList<>();
    collect(root, files);

    int classes = 0, methods = 0;
    int instructions = 0, failed = 0;

    for (File file : files) {
      String name = file.getPath()
          .substring(root.getPath().length() + 1)
          .replace(File.separatorChar, '/');

      NefDex.ClassInfo info = NefDex.read(file);
      boolean classFailed = false;

      for (NefDex.Method method : info.methods) {
        if (method.code == null) continue;
        methods++;

        try {
          instructions +=
              NefDexDecoder.decode(method.code).size();
        } catch (Exception e) {
          failed++;
          classFailed = true;

          System.out.println("FAIL " + name);
          System.out.println("  METHOD: " +
              method.name + method.descriptor);
          System.out.println("  ERROR : " + e.getMessage());

          int offset = extractOffset(e.getMessage());
          if (offset >= 0) {
            int from = Math.max(0, offset - 12);
            int to = Math.min(method.code.length, offset + 16);

            StringBuilder hex = new StringBuilder();
            for (int i = from; i < to; i++) {
              hex.append(String.format("%02X ",
                  method.code[i] & 255));
            }

            System.out.println("  BYTES : " + hex);
          }
        }
      }

      if (!classFailed) classes++;
    }

    System.out.println();
    System.out.println("CLASSES      : " + classes);
    System.out.println("METHODS      : " + methods);
    System.out.println("INSTRUCTIONS : " + instructions);
    System.out.println("FAILED       : " + failed);

    if (failed != 0) System.exit(1);
  }

  private static int extractOffset(String message) {
    try {
      String prefix = "Bytecode offset ";
      int start = message.indexOf(prefix);
      if (start < 0) return -1;
      start += prefix.length();
      int end = message.indexOf(':', start);
      return Integer.parseInt(message.substring(start, end));
    } catch (Exception e) {
      return -1;
    }
  }

  private static void collect(File dir, List<File> out) {
    File[] files = dir.listFiles();
    if (files == null) return;

    for (File f : files) {
      if (f.isDirectory()) collect(f, out);
      else if (f.getName().endsWith(".class")) out.add(f);
    }
  }
}
