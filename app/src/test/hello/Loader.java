package nef;

import java.io.File;

public class Loader {
  public static void main(String[] args) {
    int ok = 0;
    int bad = 0;
    for (String file : new File(args[0]).list()) {
      String name = file.substring(0, file.length() - 4);
      try {
        Class.forName(name);
        ok++;
      } catch (Throwable t) {
        bad++;
        Throwable c = t;
        while (c.getCause() != null)
          c = c.getCause();
        System.out.println(name + ": " + c);
      }
    }
    System.out.println("VERIFY: ok=" + ok + " gagal=" + bad);
  }
}
