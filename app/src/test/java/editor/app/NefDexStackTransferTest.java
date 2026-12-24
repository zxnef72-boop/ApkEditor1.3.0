import editor.app.NefDex;
import editor.app.NefDexStack;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public final class NefDexStackTransferTest {

  public static void main(String[] args) throws Exception {
    File root = new File(".nef-test/project-classes");

    int classes = 0;
    int dynamic = 0;
    int invokeDynamic = 0;
    int failed = 0;

    List<String> errors = new ArrayList<>();

    java.util.ArrayDeque<File> queue =
        new java.util.ArrayDeque<>();
    queue.add(root);

    while (!queue.isEmpty()) {
      File file = queue.removeFirst();

      File[] children = file.listFiles();
      if (children == null) continue;

      for (File child : children) {
        if (child.isDirectory()) {
          queue.add(child);
          continue;
        }

        if (!child.getName().endsWith(".class")) continue;

        try {
          NefDex.ClassInfo info = NefDex.read(child);
          classes++;

          for (int i = 1; i < info.constantPool.length; i++) {
            NefDex.ConstantPoolEntry entry =
                info.constantPool[i];

            if (entry == null) continue;

            if (entry.tag == 17) {
              NefDexStack.Type type =
                  NefDexStack.resolveDynamicConstantType(info, i);

              NefDexStack.valueFromType(type);
              dynamic++;
            }

            if (entry.tag == 18) {
              NefDexStack.MethodDescriptor descriptor =
                  NefDexStack.resolveInvokeDynamicDescriptor(info, i);

              if (descriptor == null)
                throw new Exception("Descriptor InvokeDynamic null");

              invokeDynamic++;
            }
          }
        } catch (Exception e) {
          failed++;
          errors.add(child.getPath() + ": " + e.getMessage());
        }
      }
    }

    // Test primitive dan reference values.
    NefDexStack.Frame frame = new NefDexStack.Frame(8);

    frame.push(NefDexStack.Value.of(NefDexStack.Kind.INT));
    NefDexStack.popInt(frame);

    frame.push(NefDexStack.Value.of(NefDexStack.Kind.FLOAT));
    NefDexStack.popFloat(frame);

    frame.push(NefDexStack.Value.of(NefDexStack.Kind.LONG));
    NefDexStack.popCategory2(frame);

    frame.push(NefDexStack.Value.of(NefDexStack.Kind.DOUBLE));
    NefDexStack.popDouble(frame);

    frame.push(NefDexStack.Value.reference("Ljava/lang/String;"));
    NefDexStack.popReference(frame);

    // Test null reference.
    frame.push(NefDexStack.Value.nullValue());
    NefDexStack.popReference(frame);

    // Test descriptor conversion.
    NefDexStack.Type arrayType =
        NefDexStack.parseFieldDescriptor("[[Ljava/lang/String;");

    NefDexStack.Value arrayValue =
        NefDexStack.valueFromType(arrayType);

    if (arrayValue.kind != NefDexStack.Kind.REFERENCE)
      throw new Exception("Array bukan reference");

    if (frame.slotCount() != 0)
      throw new Exception("Frame tidak kosong setelah test");

    System.out.println("====== TRANSFER-1 TEST ======");
    System.out.println("CLASSES        : " + classes);
    System.out.println("DYNAMIC        : " + dynamic);
    System.out.println("INVOKE DYNAMIC : " + invokeDynamic);
    System.out.println("STACK HELPERS  : PASS");
    System.out.println("ARRAY TYPE     : PASS");
    System.out.println("FAILED         : " + failed);

    for (String error : errors)
      System.out.println("ERROR: " + error);

    if (failed != 0)
      throw new Exception("Transfer-1 test gagal");
  }
}
