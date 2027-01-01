package nef;

public class Def {
  interface Sapa {
    static int kuadrat(int x) {
      return x * x;
    }

    default String sapa() {
      return "halo " + nama();
    }

    String nama();
  }

  static class Biasa implements Sapa {
    public String nama() {
      return "bub";
    }
  }

  static class Heboh implements Sapa {
    public String nama() {
      return "bub";
    }

    @Override public String sapa() {
      return Sapa.super.sapa() + "!";
    }
  }

  public static void main(String[] args) {
    System.out.println(Sapa.kuadrat(7));
    Sapa a = new Biasa();
    Sapa b = new Heboh();
    System.out.println(a.sapa());
    System.out.println(b.sapa());
  }
}
