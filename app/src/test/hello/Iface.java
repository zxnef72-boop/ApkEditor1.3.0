package nef;

interface Shape {
  int area(int s);
}

class Base {
  int hi() {
    return 1;
  }
}

public class Iface extends Base implements Shape {
  public int area(int s) {
    return s * s;
  }

  int hi() {
    return super.hi() + 10;
  }

  static int six(int a, int b, int c, int d, int e, int f) {
    return a + b + c + d + e + f;
  }

  public static void main(String[] args) {
    Shape s = new Iface();
    System.out.println(s.area(4));
    System.out.println(new Iface().hi());
    System.out.println(six(1, 2, 3, 4, 5, 6));
  }
}
