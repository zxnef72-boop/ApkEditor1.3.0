package nef;

public class Const {
  public static final int I = -123456;
  public static final long L = -5000000000L;
  public static final float F = 1.5f;
  public static final double D = -2.25;
  public static final boolean Z = true;
  public static final byte B = -5;
  public static Object N;
  public static final short S = -300;
  public static final char C = 'Z';
  public static final String T = "halo bub";

  public static void main(String[] args) throws Exception {
    String[] names = {"I", "L", "F", "D", "Z", "B", "N", "S", "C", "T"};
    for (String n : names)
      System.out.println(Const.class.getDeclaredField(n).get(null));
  }
}
