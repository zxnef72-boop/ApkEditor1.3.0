package editor.app;

public class IkonMenuTest {
  public static void main(String[] args) {
    String[] menu = {"File baru di sini", "Folder baru di sini", "Jadikan root drawer", "Ganti nama",
        "Duplikat", "Salin", "Potong", "Tempel di sini", "Salin path", "Hapus"};
    java.util.HashSet<Integer> ada = new java.util.HashSet<>();
    for (String s : menu) {
      int i = IkonMenu.untuk(s);
      if (i == Ikon.FILE || !ada.add(i)) {
        System.out.println("GAGAL " + s);
        System.exit(1);
      }
    }
    System.out.println("tes ikon menu: lolos");
  }
}
