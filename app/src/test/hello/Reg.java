package nef;

public class Reg {
  int f;
  long g;

  static long six(int a, int b, int c, int d, int e, long w) {
    return a + b + c + d + e + w;
  }

  public static void main(String[] args) {
    int a0 = 1, a1 = 2, a2 = 3, a3 = 4, a4 = 5, a5 = 6, a6 = 7, a7 = 8;
    int a8 = 9, a9 = 10, b0 = 11, b1 = 12, b2 = 13, b3 = 14, b4 = 15, b5 = 16;
    long w = 5000000000L;
    String s = "bub";
    Object x = s;
    Reg r = new Reg();
    r.f = b5;
    r.g = w;
    int[] arr = new int[a3];
    System.out.println(a0 + a1 + a2 + a3 + a4 + a5 + a6 + a7
        + a8 + a9 + b0 + b1 + b2 + b3 + b4 + b5);
    System.out.println(r.f);
    System.out.println(-r.g);
    System.out.println(arr.length);
    System.out.println((int) w);
    if (b4 < b5 && x == s && x instanceof String)
      System.out.println(s.length());
    System.out.println(six(b0, b1, b2, b3, b4, w));
  }
}
