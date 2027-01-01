package nef;

public class Sync {
  int n;

  synchronized int tambah(int x) {
    n += x;
    System.out.println(Thread.holdsLock(this));
    return n;
  }

  static synchronized long kali(long a, long b) {
    System.out.println(Thread.holdsLock(Sync.class));
    return a * b;
  }

  synchronized void gagal() {
    throw new IllegalStateException("bocor");
  }

  int blok(int x) {
    synchronized (this) {
      System.out.println(Thread.holdsLock(this));
      return x + 1;
    }
  }

  public static void main(String[] args) {
    Sync s = new Sync();
    System.out.println(s.tambah(5));
    System.out.println(kali(3000000000L, 2));
    System.out.println(s.blok(1));
    try {
      s.gagal();
    } catch (IllegalStateException e) {
      System.out.println(e.getMessage());
    }
    System.out.println(Thread.holdsLock(s));
  }
}
