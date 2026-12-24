package editor.app;

import java.util.Arrays;

public class PudarTest {
  static void cek(long ms, int a, int b, int alfa) {
    int[] h = Pudar.hitung(ms, 9, 500);
    if (!Arrays.equals(h, new int[] {a, b, alfa})) {
      System.out.println("GAGAL " + ms + " " + Arrays.toString(h));
      System.exit(1);
    }
  }

  public static void main(String[] args) {
    cek(0, 0, 1, 0);
    cek(250, 0, 1, 127);
    cek(500, 1, 2, 0);
    cek(4499, 8, 0, 254);
    cek(4500, 0, 1, 0);
    System.out.println("tes pudar: lolos");
  }
}
