package nef;

public class Misc {
  static void wide() {
    long big = 10000000000L;
    long x = big * 3 - 1;
    System.out.println(x >> 1);
    if (x > big)
      System.out.println(1);
  }

  static void dbl() {
    double d = 2.5;
    d = -d * 4;
    System.out.println(d);
    if (d < 0)
      System.out.println(2);
  }

  static void flt() {
    float f = 1.5f;
    int n = 100000;
    System.out.println(f + n);
  }

  static void arrays() {
    int[] a = new int[3];
    a[0] = 7;
    int k = 200;
    a[1] = (byte) k;
    a[2] = a.length;
    System.out.println(a[0] + a[1] + a[2]);
    byte[] b = new byte[1];
    b[0] = (byte) 130;
    System.out.println(b[0]);
    char[] c = {'A'};
    System.out.println((char) (c[0] + 1));
  }

  static void refs() {
    String[] names = new String[2];
    names[1] = "bub";
    Object o = names[1];
    System.out.println(names[1]);
    if (o instanceof String)
      System.out.println(((String) o).length());
    System.out.println(Misc.class.getSimpleName());
  }

  static void must(boolean ok) {
    if (!ok)
      throw new RuntimeException("gagal");
  }

  public static void main(String[] args) {
    wide();
    dbl();
    flt();
    arrays();
    refs();
    must(true);
  }
}
