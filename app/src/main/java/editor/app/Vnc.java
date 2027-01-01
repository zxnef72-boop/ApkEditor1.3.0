package editor.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

class Vnc extends View {
  private final int port;
  private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
  private final RectF dst = new RectF();
  private volatile boolean jalan;
  private volatile Bitmap bmp;
  private volatile Socket sock;
  private volatile OutputStream out;
  private ExecutorService tx;
  private volatile boolean bisaUbah;
  private volatile int layarId, layarFlag;
  private final Runnable ubah = this::ubahUkuran;

  Vnc(Context c, int port) {
    super(c);
    this.port = port;
  }

  @Override protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    jalan = true;
    tx = Executors.newSingleThreadExecutor();
    new Thread(this::putar).start();
  }

  @Override protected void onDetachedFromWindow() {
    jalan = false;
    removeCallbacks(ubah);
    tutup();
    tx.shutdownNow();
    super.onDetachedFromWindow();
  }

  void muat() { tutup(); }

  private void tutup() {
    out = null;
    try { if (sock != null) sock.close(); } catch (IOException e) {}
  }

  private void putar() {
    while (jalan) {
      try (Socket s = new Socket()) {
        sock = s;
        s.connect(new InetSocketAddress("127.0.0.1", port), 1000);
        sesi(s);
      } catch (IOException e) {
        out = null;
      }
      try { Thread.sleep(700); } catch (InterruptedException e) { return; }
    }
  }

  private void sesi(Socket s) throws IOException {
    bisaUbah = false;
    DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream(), 65536));
    OutputStream o = s.getOutputStream();
    in.readFully(new byte[12]);
    o.write("RFB 003.008\n".getBytes("US-ASCII"));
    byte[] jenis = new byte[in.readUnsignedByte()];
    in.readFully(jenis);
    o.write(1);
    if (in.readInt() != 0) throw new IOException("ditolak");
    o.write(1);
    final int w = in.readUnsignedShort(), h = in.readUnsignedShort();
    in.readFully(new byte[16]);
    in.readFully(new byte[in.readInt()]);
    o.write(new byte[]{0, 0, 0, 0, 32, 24, 0, 1, 0, -1, 0, -1, 0, -1, 16, 8, 0, 0, 0, 0});
    // CopyRect, Raw, ExtendedDesktopSize (-308)
    o.write(new byte[]{2, 0, 0, 3, 0, 0, 0, 1, 0, 0, 0, 0, -1, -1, -2, -52});
    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    bmp = b;
    out = o;
    minta(false, w, h);
    while (jalan) {
      int tipe = in.readUnsignedByte();
      if (tipe == 0) {
        in.readUnsignedByte();
        boolean baru = false;
        for (int n = in.readUnsignedShort(); n > 0; n--) {
          Bitmap lama = b;
          b = kotak(in, b);
          if (b != lama) baru = true;
        }
        bmp = b;
        postInvalidate();
        try { Thread.sleep(30); } catch (InterruptedException e) { return; }
        minta(!baru, b.getWidth(), b.getHeight());
      } else if (tipe == 1) {
        in.readFully(new byte[3]);
        in.readFully(new byte[in.readUnsignedShort() * 6]);
      } else if (tipe == 3) {
        in.readFully(new byte[3]);
        in.readFully(new byte[in.readInt()]);
      } else if (tipe != 2) {
        throw new IOException("pesan " + tipe);
      }
    }
  }

  private Bitmap kotak(DataInputStream in, Bitmap b) throws IOException {
    int x = in.readUnsignedShort(), y = in.readUnsignedShort();
    int w = in.readUnsignedShort(), h = in.readUnsignedShort();
    int enc = in.readInt();
    if (enc == -308) {
      int jumlah = in.readUnsignedByte();
      in.readFully(new byte[3]);
      for (int i = 0; i < jumlah; i++) {
        int id = in.readInt();
        in.readFully(new byte[8]);
        int flag = in.readInt();
        if (i == 0) { layarId = id; layarFlag = flag; }
      }
      if (!bisaUbah) {
        bisaUbah = true;
        post(ubah);
      }
      // y = status, 0 berarti berhasil
      if (y == 0 && w > 0 && h > 0 && (w != b.getWidth() || h != b.getHeight()))
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
      return b;
    }
    if (enc == 1) {
      int sx = in.readUnsignedShort(), sy = in.readUnsignedShort();
      if (w == 0 || h == 0) return b;
      int[] p = new int[w * h];
      b.getPixels(p, 0, w, sx, sy, w, h);
      b.setPixels(p, 0, w, x, y, w, h);
    } else if (enc == 0) {
      byte[] r = new byte[w * 4];
      int[] p = new int[w];
      for (int j = 0; j < h; j++) {
        in.readFully(r);
        for (int i = 0; i < w; i++)
          p[i] = 0xFF000000 | (r[i * 4 + 2] & 255) << 16 | (r[i * 4 + 1] & 255) << 8 | (r[i * 4] & 255);
        if (w > 0) b.setPixels(p, 0, w, x, y + j, w, 1);
      }
    } else {
      throw new IOException("encoding " + enc);
    }
    return b;
  }

  @Override protected void onSizeChanged(int w, int h, int lw, int lh) {
    super.onSizeChanged(w, h, lw, lh);
    removeCallbacks(ubah);
    postDelayed(ubah, 400);
  }

  private void ubahUkuran() {
    Bitmap b = bmp;
    if (!bisaUbah || b == null || getWidth() == 0 || getHeight() == 0) return;
    int w = Math.max(320, Math.min(1920, getWidth())) & ~1;
    int h = Math.max(320, Math.min(1920, getHeight())) & ~1;
    if (w == b.getWidth() && h == b.getHeight()) return;
    java.nio.ByteBuffer d = java.nio.ByteBuffer.allocate(24);
    d.put((byte) 251).put((byte) 0).putShort((short) w).putShort((short) h);
    d.put((byte) 1).put((byte) 0);
    d.putInt(layarId).putShort((short) 0).putShort((short) 0);
    d.putShort((short) w).putShort((short) h).putInt(layarFlag);
    kirim(d.array());
  }

  private void minta(boolean inc, int w, int h) {
    kirim(new byte[]{3, (byte) (inc ? 1 : 0), 0, 0, 0, 0,
        (byte) (w >> 8), (byte) w, (byte) (h >> 8), (byte) h});
  }

  private void kirim(final byte[] d) {
    final OutputStream o = out;
    if (o == null || tx.isShutdown()) return;
    tx.execute(() -> {
      try { o.write(d); } catch (IOException e) {}
    });
  }

  @Override protected void onDraw(Canvas c) {
    Bitmap b = bmp;
    if (b == null) return;
    float k = Math.min((float) getWidth() / b.getWidth(), (float) getHeight() / b.getHeight());
    float l = (getWidth() - b.getWidth() * k) / 2, t = (getHeight() - b.getHeight() * k) / 2;
    dst.set(l, t, l + b.getWidth() * k, t + b.getHeight() * k);
    c.drawBitmap(b, null, dst, paint);
  }

  @Override public boolean onTouchEvent(MotionEvent e) {
    Bitmap b = bmp;
    if (b == null || dst.isEmpty()) return true;
    int x = (int) ((e.getX() - dst.left) * b.getWidth() / dst.width());
    int y = (int) ((e.getY() - dst.top) * b.getHeight() / dst.height());
    x = Math.max(0, Math.min(b.getWidth() - 1, x));
    y = Math.max(0, Math.min(b.getHeight() - 1, y));
    int a = e.getActionMasked();
    int tombol = a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL ? 0 : 1;
    kirim(new byte[]{5, (byte) tombol, (byte) (x >> 8), (byte) x, (byte) (y >> 8), (byte) y});
    return true;
  }
}
