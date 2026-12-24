package editor.app;

final class IkonMenu {
  static int untuk(String s) {
    switch (s) {
      case "File baru di sini": return Ikon.FILE_BARU;
      case "Folder baru di sini": return Ikon.FOLDER_BARU;
      case "Jadikan root drawer": return Ikon.BUKA;
      case "Ganti nama": return Ikon.PENSIL;
      case "Duplikat": return Ikon.DUPLIKAT;
      case "Salin": return Ikon.SALIN;
      case "Potong": return Ikon.POTONG;
      case "Tempel di sini": return Ikon.TEMPEL;
      case "Salin path": return Ikon.JALUR;
      case "Hapus": return Ikon.HAPUS;
      default: return Ikon.FILE;
    }
  }
}
