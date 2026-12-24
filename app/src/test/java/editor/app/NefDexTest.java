import editor.app.NefDex;
import java.io.File;

public class NefDexTest {
  public static void main(String[] args) throws Exception {
    NefDex.ClassInfo c = NefDex.read(
        new File(".nef-test/editor/app/NefDex.class"));
    System.out.println(NefDex.report(c));
  }
}
