package editor.app;

import java.io.*;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Arrays;

public final class NefSign {
  private static final int ALG_RSA_SHA256 = 0x0103, V2_ID = 0x7109871a, CHUNK = 1 << 20;

  private final PrivateKey key;
  private final byte[] cert, pub;

  private NefSign(PrivateKey key, byte[] cert) throws GeneralSecurityException {
    this.key = key;
    this.cert = cert;
    this.pub = java.security.cert.CertificateFactory.getInstance("X.509")
        .generateCertificate(new ByteArrayInputStream(cert)).getPublicKey().getEncoded();
  }

  public static NefSign load(File dir) throws IOException, GeneralSecurityException {
    File k = new File(dir, "key.pk8"), c = new File(dir, "cert.der");
    if (!k.exists() && !c.exists()) create(dir, k, c);
    PrivateKey pk = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(read(k)));
    return new NefSign(pk, read(c));
  }

  private static void create(File dir, File k, File c) throws IOException, GeneralSecurityException {
    if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("tidak bisa membuat " + dir);
    KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
    g.initialize(2048);
    KeyPair kp = g.generateKeyPair();
    byte[] alg = tag(0x30, new byte[] {6, 9, 42, -122, 72, -122, -9, 13, 1, 1, 11, 5, 0});
    byte[] name = tag(0x30, tag(0x31, tag(0x30,
        cat(new byte[] {6, 3, 85, 4, 3}, tag(0x0c, "NefBuild".getBytes("UTF-8"))))));
    byte[] validity = tag(0x30, cat(tag(0x17, "260101000000Z".getBytes("US-ASCII")),
        tag(0x18, "20560101000000Z".getBytes("US-ASCII"))));
    byte[] tbs = tag(0x30, cat(tag(0xa0, tag(2, new byte[] {2})),
        tag(2, new BigInteger(62, new SecureRandom()).add(BigInteger.ONE).toByteArray()),
        alg, name, validity, name, kp.getPublic().getEncoded()));
    byte[] sig = sign(kp.getPrivate(), tbs);
    write(c, tag(0x30, cat(tbs, alg, tag(3, cat(new byte[1], sig)))));
    write(k, kp.getPrivate().getEncoded());
  }

  public void sign(File in, File out) throws IOException, GeneralSecurityException {
    byte[] apk = read(in);
    ByteBuffer b = ByteBuffer.wrap(apk).order(ByteOrder.LITTLE_ENDIAN);
    int eocd = apk.length - 22;
    while (eocd >= 0 && b.getInt(eocd) != 0x06054b50) eocd--;
    if (eocd < 0) throw new IOException("bukan APK/ZIP");
    int cd = b.getInt(eocd + 16);

    byte[] digest = digest(apk, new int[] {0, cd, cd, eocd, eocd, apk.length});
    byte[] signed = cat(
        lp(lp(cat(u32(ALG_RSA_SHA256), lp(digest)))),
        lp(lp(cert)),
        lp(new byte[0]));
    byte[] signer = cat(
        lp(signed),
        lp(lp(cat(u32(ALG_RSA_SHA256), lp(sign(key, signed))))),
        lp(pub));
    byte[] value = lp(lp(signer));
    byte[] pair = cat(u64(value.length + 4), u32(V2_ID), value);
    long size = pair.length + 24;
    byte[] block = cat(u64(size), pair, u64(size), "APK Sig Block 42".getBytes("US-ASCII"));

    byte[] end = Arrays.copyOfRange(apk, eocd, apk.length);
    ByteBuffer.wrap(end).order(ByteOrder.LITTLE_ENDIAN).putInt(16, cd + block.length);
    try (OutputStream o = new FileOutputStream(out)) {
      o.write(apk, 0, cd);
      o.write(block);
      o.write(apk, cd, eocd - cd);
      o.write(end);
    }
  }

  private static byte[] digest(byte[] data, int[] ranges) throws GeneralSecurityException {
    MessageDigest md = MessageDigest.getInstance("SHA-256");
    ByteArrayOutputStream all = new ByteArrayOutputStream();
    int count = 0;
    for (int i = 0; i < ranges.length; i += 2) {
      for (int off = ranges[i]; off < ranges[i + 1]; off += CHUNK) {
        int len = Math.min(CHUNK, ranges[i + 1] - off);
        md.update((byte) 0xa5);
        md.update(u32(len));
        md.update(data, off, len);
        byte[] d = md.digest();
        all.write(d, 0, d.length);
        count++;
      }
    }
    md.update((byte) 0x5a);
    md.update(u32(count));
    return md.digest(all.toByteArray());
  }

  private static byte[] sign(PrivateKey k, byte[] data) throws GeneralSecurityException {
    Signature s = Signature.getInstance("SHA256withRSA");
    s.initSign(k);
    s.update(data);
    return s.sign();
  }

  private static byte[] tag(int t, byte[] v) {
    int n = v.length;
    byte[] len = n < 128 ? new byte[] {(byte) n}
        : n < 256 ? new byte[] {(byte) 0x81, (byte) n}
        : new byte[] {(byte) 0x82, (byte) (n >> 8), (byte) n};
    return cat(new byte[] {(byte) t}, len, v);
  }

  private static byte[] u32(int v) {
    return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array();
  }

  private static byte[] u64(long v) {
    return ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array();
  }

  private static byte[] lp(byte[] v) {
    return cat(u32(v.length), v);
  }

  private static byte[] cat(byte[]... parts) {
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    for (byte[] p : parts) o.write(p, 0, p.length);
    return o.toByteArray();
  }

  private static byte[] read(File f) throws IOException {
    try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
      byte[] b = new byte[(int) r.length()];
      r.readFully(b);
      return b;
    }
  }

  private static void write(File f, byte[] data) throws IOException {
    try (OutputStream o = new FileOutputStream(f)) {
      o.write(data);
    }
  }
}
