package editor.app;

import java.io.File;

public final class NefGameDexTest {
  public static void main(String[] args) throws Exception {
    NefGame.nefDex(new File(args[0]), new File(args[1]));
    System.out.println("dex=" + new File(args[1]).length() + " byte");
  }
}
