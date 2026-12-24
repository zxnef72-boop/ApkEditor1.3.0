import editor.app.*;
import java.io.*;
import java.util.*;

public class NefDexStackResolverTest {

  static int classes;
  static int references;
  static int fields;
  static int methods;
  static int interfaces;
  static int failed;

  static void collect(File dir, List<File> files) {
    File[] children = dir.listFiles();

    if (children == null)
      return;

    for (File child : children) {
      if (child.isDirectory()) {
        collect(child, files);
      } else if (child.getName().endsWith(".class")) {
        files.add(child);
      }
    }
  }

  public static void main(String[] args) throws Exception {
    File root = new File(".nef-test/project-classes");

    List<File> files = new ArrayList<>();
    collect(root, files);

    for (File file : files) {
      NefDex.ClassInfo c = NefDex.read(file);
      classes++;

      for (int i = 1; i < c.constantPool.length; i++) {
        NefDex.ConstantPoolEntry entry = c.constantPool[i];

        if (entry == null ||
            (entry.tag != 9 &&
             entry.tag != 10 &&
             entry.tag != 11)) {
          continue;
        }

        try {
          NefDexStack.MemberRef ref =
              NefDexStack.resolveMemberRef(c, i);

          if (ref.isField())
            fields++;
          else if (ref.isInterfaceMethod())
            interfaces++;
          else if (ref.isMethod())
            methods++;

          if (ref.owner.length() == 0 ||
              ref.name.length() == 0 ||
              ref.descriptor.length() == 0) {
            throw new IOException("MemberRef kosong");
          }

          references++;

        } catch (Exception e) {
          failed++;
          System.out.println(
              "[FAIL] " + c.name + " CP#" + i +
              " : " + e.getMessage());
        }
      }
    }

    System.out.println("\n====== MEMBER REF TEST ======");
    System.out.println("CLASSES    : " + classes);
    System.out.println("REFERENCES : " + references);
    System.out.println("FIELDS     : " + fields);
    System.out.println("METHODS    : " + methods);
    System.out.println("INTERFACES : " + interfaces);
    System.out.println("FAILED     : " + failed);

    if (failed != 0)
      throw new AssertionError("MemberRef resolver gagal");
  }
}
