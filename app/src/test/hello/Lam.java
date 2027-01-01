package nef;

import java.util.Comparator;

public class Lam {
  interface Get { int get(); }
  interface Op { int apply(int x); }
  interface Say { void say(String s); }

  int k = 7;

  static int twice(int x) {
    return x * 2;
  }

  public static void main(String[] args) {
    Runnable r = () -> System.out.println("jalan");
    r.run();
    int n = 5;
    long w = 10;
    String s = "bub";
    Runnable c = () -> System.out.println(s + (n + w));
    c.run();
    Lam o = new Lam();
    o.show();
    Comparator<String> len = (a, b) -> a.length() - b.length();
    System.out.println(len.compare("aaa", "a"));
    Comparator<String> abc = String::compareTo;
    System.out.println(abc.compare("a", "b"));
    Op op = Lam::twice;
    System.out.println(op.apply(21));
    Say say = System.out::println;
    say.say("halo");
  }

  private void putar() {
    k++;
    System.out.println(k);
  }

  private static int tambah(int x) {
    return x + 1;
  }

  void show() {
    Get g = () -> k * 2;
    System.out.println(g.get());
    Runnable p = this::putar;
    p.run();
    putar();
    Runnable q = this::putar;
    q.run();
    Op t = Lam::tambah;
    System.out.println(t.apply(1));
  }
}
