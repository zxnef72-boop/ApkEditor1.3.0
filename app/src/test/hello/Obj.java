package nef;

public class Obj {
  static int total = 5;
  int value;
  boolean flag;

  static int twice(int x) {
    return x * 2;
  }

  static String label() {
    return "hasil";
  }

  int bump(int n) {
    value += n;
    flag = true;
    return value;
  }

  public static void main(String[] args) {
    Obj o = new Obj();
    o.bump(7);
    total += twice(o.bump(3));
    System.out.println(label());
    if (o.flag)
      System.out.println(total);
  }
}
