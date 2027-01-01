package editor.app;

import java.io.*;
import java.util.*;

public final class NefGame {
  public static final String TOOLCHAIN = "/sdcard/EditorToolchain";

  public static Map<String, byte[]> compile(File proj, File work) throws IOException, InterruptedException {
    return compile(proj, work, null);
  }

  public static Map<String, byte[]> compile(File proj, File work, Map<String, File> besar) throws IOException, InterruptedException {
    if (!new File(proj, "Main.java").isFile()) throw new IOException("Main.java tidak ada di " + proj);
    String paket = paketMain(new File(proj, "Main.java"));
    wipe(work);
    File tc = new File(work, "tc"), cls = new File(work, "kelas"), dex = new File(work, "dex");
    if (!tc.mkdirs() || !cls.mkdirs() || !dex.mkdirs()) throw new IOException("tidak bisa membuat " + work);
    boolean nefdex = pakaiNefDex();
    File android = salin("android.jar", tc), ecj = salin("ecj.jar", tc), d8 = nefdex ? null : salin("d8.jar", tc), stub = salin("lambda-stubs.jar", tc);

    List<String> javac = new ArrayList<>(Arrays.asList("-proc:none", "-source", "1.8", "-target", "1.8", "-nowarn",
        "-encoding", "UTF-8", "-bootclasspath", android.getPath() + ":" + stub.getPath(), "-d", cls.getPath()));
    List<String> jars = new ArrayList<>();
    cari(new File(proj, "libs"), ".jar", jars, false);
    if (!jars.isEmpty()) {
      StringBuilder cp = new StringBuilder();
      for (String j : jars) {
        if (cp.length() > 0) cp.append(':');
        cp.append(j);
      }
      javac.add("-classpath");
      javac.add(cp.toString());
    }
    cari(proj, ".java", javac, false);
    cari(new File(proj, "src"), ".java", javac, true);
    jalan(work, ecj, "org.eclipse.jdt.internal.compiler.batch.Main", javac);
    if (!new File(cls, paket.replace('.', '/') + "/Main.class").isFile())
      throw new IOException("class " + paket + ".Main tidak ada, di Main.java harus ada class Main");
    utama = paket + ".Main";

    List<String> arg = new ArrayList<>(Arrays.asList("--min-api", "24", "--lib", android.getPath(),
        "--output", dex.getPath()));
    cari(cls, ".class", arg, true);
    arg.addAll(jars);
    if (nefdex) {
      for (String j : jars) bongkar(new File(j), cls);
      nefDex(cls, new File(dex, "classes.dex"));
    } else jalan(work, d8, "com.android.tools.r8.D8", arg);

    Map<String, byte[]> hasil = new LinkedHashMap<>();
    for (File f : isi(dex)) hasil.put(f.getName(), baca(f));
    if (hasil.isEmpty()) throw new IOException(backend + " tidak menghasilkan dex");
    File assets = new File(proj, "assets"), lib = new File(proj, "lib");
    if (assets.isDirectory()) pohon(assets, "assets/", hasil, besar);
    if (lib.isDirectory()) pohon(lib, "lib/", hasil, besar);
    return hasil;
  }

  static void bongkar(File jar, File ke) throws IOException {
    try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(jar)) {
      for (java.util.zip.ZipEntry e : Collections.list(z.entries())) {
        String n = e.getName();
        if (!n.endsWith(".class") || n.startsWith("META-INF/") || n.endsWith("module-info.class")) continue;
        File f = new File(ke, n);
        if (!f.getCanonicalPath().startsWith(ke.getCanonicalPath() + "/")) throw new IOException("nama jar aneh: " + n);
        if (f.exists()) throw new IOException("Class dobel: " + n + " (dari jar " + jar.getName() + ")");
        f.getParentFile().mkdirs();
        try (InputStream in = z.getInputStream(e); OutputStream o = new FileOutputStream(f)) {
          o.write(NefApk.bytes(in));
        }
      }
    }
  }

  static void nefDex(File cls, File out) throws IOException {
    List<String> daftar = new ArrayList<>();
    cari(cls, ".class", daftar, true);
    Collections.sort(daftar);
    File uji = new File(TOOLCHAIN, "batas-dex");
    int batas = uji.isFile() ? Integer.parseInt(new String(baca(uji), "UTF-8").trim()) : 65535;
    java.util.Set<String> nama = new java.util.HashSet<>();
    List<NefDex.ClassInfo> isiDex = new ArrayList<>();
    NefDexPool pool = new NefDexPool();
    int nomor = 1;
    for (String f : daftar) {
      NefDex.ClassInfo c = NefDex.read(new File(f));
      List<NefDex.ClassInfo> baru = new ArrayList<>(NefDexDesugar.desugar(c));
      baru.add(c);
      for (NefDex.ClassInfo x : baru) {
        if (!nama.add(x.name)) throw new IOException("Class dobel: " + x.name);
        pool.addClass(x);
        if (!isiDex.isEmpty() && penuh(pool, batas)) {
          tulisDex(isiDex, out, nomor++);
          isiDex = new ArrayList<>();
          pool = new NefDexPool();
          pool.addClass(x);
        }
        isiDex.add(x);
      }
    }
    tulisDex(isiDex, out, nomor);
  }

  private static boolean penuh(NefDexPool p, int batas) {
    return p.strings.size() > batas || p.types.size() > batas || p.protos.size() > batas
        || p.fields.size() > batas || p.methods.size() > batas;
  }

  private static void tulisDex(List<NefDex.ClassInfo> isiDex, File out, int nomor) throws IOException {
    File f = nomor == 1 ? out : new File(out.getParentFile(), "classes" + nomor + ".dex");
    try (FileOutputStream o = new FileOutputStream(f)) {
      o.write(NefDexWriter.write(isiDex));
    } catch (IOException e) {
      throw e;
    } catch (Exception e) {
      throw new IOException("NefDex gagal: " + e, e);
    }
  }

  public static volatile String backend = "";
  public static volatile String utama = "";

  static String paketMain(File f) throws IOException {
    String s = new String(baca(f), "UTF-8").replaceAll("(?s)/\\*.*?\\*/|//[^\n]*", " ");
    java.util.regex.Matcher m = java.util.regex.Pattern
        .compile("(?m)^\\uFEFF?\\s*package\\s+([A-Za-z_][A-Za-z0-9_.]*)\\s*;").matcher(s);
    if (!m.find()) throw new IOException("Main.java harus punya baris package, contoh: package game;");
    return m.group(1);
  }

  private static boolean pakaiNefDex() throws IOException {
    File f = new File(TOOLCHAIN, "pakai-nefdex");
    String s = f.exists() ? new String(baca(f), "UTF-8").trim() : "d8";
    if (!s.equals("nefdex") && !s.equals("d8"))
      throw new IOException("Isi " + f + " harus nefdex atau d8, sekarang: '" + s + "'");
    backend = s.equals("nefdex") ? "NefDex" : "D8";
    return s.equals("nefdex");
  }

  private static File salin(String nama, File ke) throws IOException {
    File asal = new File(TOOLCHAIN, nama), tujuan = new File(ke, nama);
    if (!asal.isFile()) throw new IOException("tidak ada: " + asal);
    try (OutputStream o = new FileOutputStream(tujuan)) {
      o.write(baca(asal));
    }
    if (!tujuan.setReadOnly()) throw new IOException("gagal read-only: " + tujuan);
    return tujuan;
  }

  private static void jalan(File dir, File jar, String main, List<String> args)
      throws IOException, InterruptedException {
    List<String> c = new ArrayList<>(Arrays.asList("/system/bin/app_process", "/system/bin", main));
    c.addAll(args);
    ProcessBuilder pb = new ProcessBuilder(c).redirectErrorStream(true).directory(dir);
    pb.environment().put("CLASSPATH", jar.getPath());
    Process p = pb.start();
    String log;
    try (InputStream in = p.getInputStream()) {
      log = new String(NefApk.bytes(in), "UTF-8");
    }
    int code = p.waitFor();
    if (code != 0) {
      throw new IOException(jar.getName() + " gagal (" + code + ")\n"
          + potong(log, new File(TOOLCHAIN, "build-error.log")));
    }
  }

  static String potong(String log, File ke) {
    String catatan;
    try (OutputStream o = new FileOutputStream(ke)) {
      o.write(log.getBytes("UTF-8"));
      catatan = "Log lengkap: " + ke;
    } catch (IOException e) {
      catatan = "Log lengkap gagal disimpan: " + e.getMessage();
    }
    return catatan + "\n" + log.substring(0, Math.min(log.length(), 3000));
  }

  private static File[] isi(File d) {
    File[] f = d.listFiles();
    if (f == null) return new File[0];
    Arrays.sort(f);
    return f;
  }

  private static void cari(File d, String ext, List<String> ke, boolean dalam) {
    for (File f : isi(d)) {
      if (f.isDirectory()) {
        if (dalam) cari(f, ext, ke, true);
      } else if (f.getName().endsWith(ext)) ke.add(f.getPath());
    }
  }

  private static void pohon(File d, String awalan, Map<String, byte[]> ke, Map<String, File> besar) throws IOException {
    for (File f : isi(d)) {
      if (f.isDirectory()) pohon(f, awalan + f.getName() + "/", ke, besar);
      else if (!f.getName().contains(".bak")) {
        if (besar == null) ke.put(awalan + f.getName(), baca(f));
        else besar.put(awalan + f.getName(), f);
      }
    }
  }

  private static byte[] baca(File f) throws IOException {
    try (InputStream in = new FileInputStream(f)) {
      return NefApk.bytes(in);
    }
  }

  private static void wipe(File d) {
    for (File f : isi(d)) wipe(f);
    d.delete();
  }
}
