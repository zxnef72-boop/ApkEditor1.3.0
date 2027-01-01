package nef;

import java.lang.annotation.*;

public class Ann {
  @Retention(RetentionPolicy.RUNTIME)
  @interface Tanda {}

  @Tanda public void ada() {}

  public void kosong() {}

  public static void main(String[] args) throws Exception {
    System.out.println(Ann.class.getMethod("ada").isAnnotationPresent(Tanda.class));
    System.out.println(Ann.class.getMethod("kosong").isAnnotationPresent(Tanda.class));
  }
}
