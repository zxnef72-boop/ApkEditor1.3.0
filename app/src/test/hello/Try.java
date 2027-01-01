package nef;

public class Try {
  static int pick(int k) {
    try {
      if (k == 0)
        throw new IllegalArgumentException();
      if (k == 1) {
        int[] a = new int[1];
        a[2] = 0;
      }
      return 10;
    } catch (IllegalArgumentException e) {
      return 20;
    } catch (RuntimeException e) {
      return 30;
    }
  }

  public static void main(String[] args) {
    int z = 0;
    try {
      System.out.println(1 / z);
    } catch (ArithmeticException e) {
      System.out.println("bagi nol");
    }
    try {
      try {
        throw new IllegalStateException("dalam");
      } finally {
        System.out.println("finally");
      }
    } catch (RuntimeException e) {
      System.out.println(e.getMessage());
    }
    for (int k = 0; k < 3; k++)
      System.out.println(pick(k));
    synchronized (Try.class) {
      System.out.println("kunci");
    }
  }
}
