import editor.app.NefDex;
import editor.app.NefDexDecoder;

import java.io.File;
import java.util.ArrayDeque;
import java.util.List;

public final class NefDexOpcodeInventory {

  public static void main(String[] args) throws Exception {
    int[] counts = new int[256];
    int methods = 0;
    int instructions = 0;
    int failed = 0;

    ArrayDeque<File> queue = new ArrayDeque<>();
    queue.add(new File(".nef-test/project-classes"));

    while (!queue.isEmpty()) {
      File dir = queue.removeFirst();
      File[] files = dir.listFiles();

      if (files == null) continue;

      for (File file : files) {
        if (file.isDirectory()) {
          queue.add(file);
          continue;
        }

        if (!file.getName().endsWith(".class")) continue;

        NefDex.ClassInfo info = NefDex.read(file);

        for (NefDex.Method method : info.methods) {
          if (method.code == null || method.code.length == 0)
            continue;

          methods++;

          try {
            List<NefDexDecoder.Instruction> decoded =
                NefDexDecoder.decode(method.code);

            for (NefDexDecoder.Instruction ins : decoded) {
              counts[ins.opcode]++;
              instructions++;
            }
          } catch (Exception e) {
            failed++;
            System.out.println(
                "FAILED " + file + " " +
                method.name + method.descriptor +
                ": " + e.getMessage());
          }
        }
      }
    }

    int used = 0;

    System.out.println("====== OPCODE INVENTORY ======");

    for (int i = 0; i < counts.length; i++) {
      if (counts[i] == 0) continue;

      used++;
      System.out.printf(
          "%3d : %7d%n", i, counts[i]);
    }

    System.out.println("CLASSES       : " +
        countClasses());
    System.out.println("METHODS       : " + methods);
    System.out.println("INSTRUCTIONS  : " + instructions);
    System.out.println("UNIQUE OPCODES: " + used);
    System.out.println("FAILED        : " + failed);
  }

  private static int countClasses() {
    int count = 0;
    ArrayDeque<File> queue = new ArrayDeque<>();
    queue.add(new File(".nef-test/project-classes"));

    while (!queue.isEmpty()) {
      File dir = queue.removeFirst();
      File[] files = dir.listFiles();
      if (files == null) continue;

      for (File file : files) {
        if (file.isDirectory()) queue.add(file);
        else if (file.getName().endsWith(".class")) count++;
      }
    }

    return count;
  }
}
