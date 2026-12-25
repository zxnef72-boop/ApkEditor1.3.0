package editor.app;

import java.io.*;
import java.util.*;

public final class NefGame {
  public static final String TOOLCHAIN = "/sdcard/EditorToolchain";

  public static Map<String, byte[]> compile(File proj, File work) throws IOException, InterruptedException {
    if (!new File(proj, "Main.java").isFile()) throw new IOException("Main.java tidak ada di " + proj);
    wipe(work);
    File tc = new File(work, "tc"), cls = new File(work, "kelas"), dex = new File(work, "dex");
    if (!tc.mkdirs() || !cls.mkdirs() || !dex.mkdirs()) throw new IOException("tidak bisa membuat " + work);
    File android = salin("android.jar", tc), ecj = salin("ecj.jar", tc), d8 = salin("d8.jar", tc);

    List<String> javac = new ArrayList<>(Arrays.asList("-proc:none", "-source", "1.8", "-target", "1.8", "-nowarn",
        "-encoding", "UTF-8", "-bootclasspath", android.getPath(), "-d", cls.getPath()));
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
    jalan(work, ecj, "org.eclipse.jdt.internal.compiler.batch.Main", javac);

    List<String> arg = new ArrayList<>(Arrays.asList("--min-api", "24", "--lib", android.getPath(),
        "--output", dex.getPath()));
    cari(cls, ".class", arg, true);
    arg.addAll(jars);
    if (new File(TOOLCHAIN, "pakai-nefdex").exists()) {
      for (String j : jars) bongkar(new File(j), cls);
      nefDex(cls, new File(dex, "classes.dex"));
    } else jalan(work, d8, "com.android.tools.r8.D8", arg);

    Map<String, byte[]> hasil = new LinkedHashMap<>();
    for (File f : isi(dex)) hasil.put(f.getName(), baca(f));
    if (hasil.isEmpty()) throw new IOException("d8 tidak menghasilkan dex");
    File assets = new File(proj, "assets"), lib = new File(proj, "lib");
    if (assets.isDirectory()) pohon(assets, "assets/", hasil);
    if (lib.isDirectory()) pohon(lib, "lib/", hasil);
    return hasil;
  }

  static void bongkar(File jar, File ke) throws IOException {
    try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(jar)) {
      for (java.util.zip.ZipEntry e : Collections.list(z.entries())) {
        String n = e.getName();
        if (!n.endsWith(".class") || n.startsWith("META-INF/") || n.endsWith("module-info.class")) continue;
        File f = new File(ke, n);
        if (!f.getCanonicalPath().startsWith(ke.getCanonicalPath() + "/")) throw new IOException("nama jar aneh: " + n);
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
    List<NefDex.ClassInfo> semua = new ArrayList<>();
    for (String f : daftar) {
      NefDex.ClassInfo c = NefDex.read(new File(f));
      semua.addAll(NefDexDesugar.desugar(c));
      semua.add(c);
    }
    try (FileOutputStream o = new FileOutputStream(out)) {
      o.write(NefDexWriter.write(semua));
    } catch (IOException e) {
      throw e;
    } catch (Exception e) {
      throw new IOException("NefDex gagal: " + e, e);
    }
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
          + log.substring(0, Math.min(log.length(), 3000)));
    }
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

  private static void pohon(File d, String awalan, Map<String, byte[]> ke) throws IOException {
    for (File f : isi(d)) {
      if (f.isDirectory()) pohon(f, awalan + f.getName() + "/", ke);
      else if (!f.getName().contains(".bak")) ke.put(awalan + f.getName(), baca(f));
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
