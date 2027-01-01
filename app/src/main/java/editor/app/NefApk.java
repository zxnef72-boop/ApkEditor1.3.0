package editor.app;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.GeneralSecurityException;
import java.util.*;
import java.util.zip.*;

public final class NefApk {
  private static final int ATTR_VERSION_CODE = 0x0101021b;

  public static void build(InputStream base, Map<String, byte[]> files, String pkg, String label,
      String vname, int vcode, NefSign signer, File out) throws IOException, GeneralSecurityException {
    build(base, files, pkg, label, vname, vcode, null, signer, out);
  }

  public static void build(InputStream base, Map<String, byte[]> files, String pkg, String label,
      String vname, int vcode, String activity, NefSign signer, File out)
      throws IOException, GeneralSecurityException {
    build(base, files, new LinkedHashMap<String, File>(), pkg, label, vname, vcode, activity, signer, out);
  }

  public static void build(InputStream base, Map<String, byte[]> files, Map<String, File> disk,
      String pkg, String label, String vname, int vcode, String activity, NefSign signer, File out)
      throws IOException, GeneralSecurityException {
    Map<String, byte[]> all = new LinkedHashMap<>();
    try (ZipInputStream in = new ZipInputStream(base)) {
      for (ZipEntry e; (e = in.getNextEntry()) != null; ) all.put(e.getName(), bytes(in));
    }
    Map<String, String> names = new HashMap<>();
    names.put("x.pkg.x", pkg);
    names.put("__LABEL__", label);
    names.put("__VNAME__", vname);
    if (activity != null) names.put("tpl.blank.BlankMain", activity);
    all.put("AndroidManifest.xml", manifest(all.get("AndroidManifest.xml"), names, vcode));
    all.putAll(files);
    all.keySet().removeAll(disk.keySet());
    File tmp = new File(out.getPath() + ".tmp");
    try {
      zip(all, disk, tmp);
      signer.sign(tmp, out);
    } finally {
      tmp.delete();
    }
  }

  static byte[] manifest(byte[] xml, Map<String, String> names, int vcode) throws IOException {
    ByteBuffer in = ByteBuffer.wrap(xml).order(ByteOrder.LITTLE_ENDIAN);
    int pool = 8, poolSize = in.getInt(pool + 4), count = in.getInt(pool + 8);
    if (in.getShort(pool) != 1 || in.getInt(pool + 12) != 0) throw new IOException("manifest tidak didukung");
    boolean utf8 = (in.getInt(pool + 16) & 0x100) != 0;
    int start = pool + in.getInt(pool + 20);

    ByteArrayOutputStream data = new ByteArrayOutputStream();
    ByteBuffer offsets = le(count * 4);
    for (int i = 0; i < count; i++) {
      int p = start + in.getInt(pool + 28 + i * 4);
      String s;
      if (utf8) {
        p += (xml[p] & 0x80) != 0 ? 2 : 1;
        int n = xml[p++] & 0xff;
        if ((n & 0x80) != 0) n = (n & 0x7f) << 8 | xml[p++] & 0xff;
        s = new String(xml, p, n, "UTF-8");
      } else {
        s = new String(xml, p + 2, (in.getShort(p) & 0x7fff) * 2, "UTF-16LE");
      }
      if (names.containsKey(s)) s = names.get(s);
      if (s.length() > 0x7fff) throw new IOException("teks terlalu panjang");
      offsets.putInt(data.size());
      data.write(le(2).putShort((short) s.length()).array());
      data.write(s.getBytes("UTF-16LE"));
      data.write(new byte[2]);
    }
    while (data.size() % 4 != 0) data.write(0);

    int head = 28 + count * 4;
    byte[] rest = Arrays.copyOfRange(xml, pool + poolSize, xml.length);
    patchVersion(rest, vcode);
    ByteBuffer out = le(8 + head + data.size() + rest.length);
    out.putShort((short) 3).putShort((short) 8).putInt(out.capacity());
    out.putShort((short) 1).putShort((short) 28).putInt(head + data.size()).putInt(count)
        .putInt(0).putInt(0).putInt(head).putInt(0);
    out.put(offsets.array()).put(data.toByteArray()).put(rest);
    return out.array();
  }

  private static void patchVersion(byte[] chunks, int vcode) {
    ByteBuffer b = ByteBuffer.wrap(chunks).order(ByteOrder.LITTLE_ENDIAN);
    int[] ids = new int[0];
    for (int p = 0; p < chunks.length; p += b.getInt(p + 4)) {
      int type = b.getShort(p);
      if (type == 0x180) {
        ids = new int[(b.getInt(p + 4) - 8) / 4];
        for (int i = 0; i < ids.length; i++) ids[i] = b.getInt(p + 8 + i * 4);
      } else if (type == 0x102) {
        int attr = p + 16 + b.getShort(p + 24), size = b.getShort(p + 26), n = b.getShort(p + 28);
        for (int i = 0; i < n; i++, attr += size) {
          int name = b.getInt(attr + 4);
          if (name < ids.length && ids[name] == ATTR_VERSION_CODE) b.putInt(attr + 16, vcode);
        }
      }
    }
  }

  private static void zip(Map<String, byte[]> files, Map<String, File> disk, File out) throws IOException {
    try (Count c = new Count(new FileOutputStream(out)); ZipOutputStream z = new ZipOutputStream(c)) {
      for (Map.Entry<String, byte[]> f : files.entrySet()) {
        ZipEntry e = new ZipEntry(f.getKey());
        byte[] data = f.getValue();
        if (f.getKey().equals("resources.arsc")) {
          CRC32 crc = new CRC32();
          crc.update(data);
          e.setMethod(ZipEntry.STORED);
          e.setSize(data.length);
          e.setCompressedSize(data.length);
          e.setCrc(crc.getValue());
          z.flush();
          int pad = (int) ((4 - (c.n + 30 + f.getKey().length()) % 4) % 4);
          byte[] extra = new byte[4 + pad];
          extra[0] = 0x35;
          extra[1] = (byte) 0xd9;
          extra[2] = (byte) pad;
          e.setExtra(extra);
        }
        z.putNextEntry(e);
        z.write(data);
        z.closeEntry();
      }
      byte[] buf = new byte[65536];
      for (Map.Entry<String, File> f : disk.entrySet()) {
        z.putNextEntry(new ZipEntry(f.getKey()));
        try (InputStream in = new FileInputStream(f.getValue())) {
          for (int n; (n = in.read(buf)) != -1; ) z.write(buf, 0, n);
        }
        z.closeEntry();
      }
    }
  }

  public static byte[] bytes(InputStream in) throws IOException {
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    byte[] b = new byte[65536];
    for (int n; (n = in.read(b)) != -1; ) o.write(b, 0, n);
    return o.toByteArray();
  }

  private static ByteBuffer le(int n) {
    return ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN);
  }

  private static final class Count extends FilterOutputStream {
    long n;
    Count(OutputStream o) { super(o); }
    @Override public void write(int b) throws IOException { out.write(b); n++; }
    @Override public void write(byte[] b, int off, int len) throws IOException {
      out.write(b, off, len);
      n += len;
    }
  }
}
