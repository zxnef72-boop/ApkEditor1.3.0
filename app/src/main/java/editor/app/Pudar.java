package editor.app;

final class Pudar {
  static int[] hitung(long ms, int jumlah, int jeda) {
    long t = ms % ((long) jumlah * jeda);
    int a = (int) (t / jeda);
    return new int[] {a, (a + 1) % jumlah, (int) (t % jeda * 255 / jeda)};
  }
}
