package nef;

public class Sw {
  static int dense(int k) {
    switch (k) {
      case 1: return 10;
      case 2: return 20;
      case 3: return 30;
      default: return -1;
    }
  }

  static int sparse(int k) {
    switch (k) {
      case -100: return 1;
      case 1000: return 2;
      default: return 0;
    }
  }

  static int name(String s) {
    switch (s) {
      case "bub": return 7;
      default: return 0;
    }
  }

  public static void main(String[] args) {
    for (int k = 0; k < 5; k++)
      System.out.println(dense(k));
    System.out.println(sparse(-100));
    System.out.println(sparse(1000));
    System.out.println(sparse(5));
    System.out.println(name("bub"));
    System.out.println(name("x"));
  }
}
