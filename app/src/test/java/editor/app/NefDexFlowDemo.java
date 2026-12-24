import editor.app.*;
import java.io.*;

public class NefDexFlowDemo {
  public static void main(String[] args) throws Exception {
    File file = new File(args[0]);

    NefDex.ClassInfo c = NefDex.read(file);

    for (NefDex.Method method : c.methods) {
      if (method.name.equals(args[1]) &&
          method.code != null) {

        NefDexFlow.FlowGraph graph =
            NefDexFlow.build(method);

        System.out.println(
            "METHOD: " + method.name + method.descriptor);

        System.out.println(graph.report());
        return;
      }
    }

    System.out.println("Method tidak ditemukan");
  }
}
