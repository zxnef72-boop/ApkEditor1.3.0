public class NefDexAnalyzerSample {

  public static int choose(int value) {
    if (value > 0) {
      return 10;
    }
    return 20;
  }

  public static int loop(int count) {
    int result = 0;

    while (count > 0) {
      result += count;
      count--;
    }

    return result;
  }
}
