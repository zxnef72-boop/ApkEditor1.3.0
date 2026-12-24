package editor.app;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

public class Ikon extends Drawable {
  public static final int FOLDER = 0, BUKA = 1, FILE = 2, BARU = 3, SIMPAN = 4, TERM = 5,
      FONT_PLUS = 6, FONT_MIN = 7, LINUX = 8, ANDROID = 9, APK = 10, PENSIL = 11, MUAT = 12, URUNG = 13, ULANG = 14;
  public static final int NAIK = 15, FILE_BARU = 16, FOLDER_BARU = 17, PILIH = 18, TUTUP = 19;
  public static final int SALIN = 20, POTONG = 21, TEMPEL = 22, HAPUS = 23, DUPLIKAT = 24, JALUR = 25;
  final int tipe, ukuran;
  final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

  public Ikon(int tipe, int ukuran) {
    this.tipe = tipe;
    this.ukuran = ukuran;
    setBounds(0, 0, ukuran, ukuran);
  }

  static void garis(Path g, float... v) {
    g.moveTo(v[0], v[1]);
    for (int i = 2; i < v.length; i += 2) g.lineTo(v[i], v[i + 1]);
  }

  static void berkas(Path g) {
    garis(g, 6, 3, 14, 3, 19, 8, 19, 21, 6, 21, 6, 3);
    garis(g, 14, 3, 14, 8, 19, 8);
  }

  static void huruf(Path g) {
    garis(g, 3, 19, 8, 6, 13, 19);
    garis(g, 4.5f, 15, 11.5f, 15);
  }

  @Override public void draw(Canvas c) {
    Rect b = getBounds();
    float k = Math.min(b.width(), b.height()) / 24f;
    c.save();
    c.translate(b.left, b.top);
    c.scale(k, k);
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(1.8f);
    p.setStrokeCap(Paint.Cap.ROUND);
    p.setStrokeJoin(Paint.Join.ROUND);
    p.setColor(0xFFFFFFFF);
    Path g = new Path();
    switch (tipe) {
      case FOLDER:
        garis(g, 3, 6, 9, 6, 11, 9, 21, 9, 21, 19, 3, 19, 3, 6);
        break;
      case BUKA:
        garis(g, 3, 19, 3, 6, 9, 6, 11, 8, 19, 8, 19, 11);
        garis(g, 3, 19, 6, 11, 22, 11, 19, 19, 3, 19);
        break;
      case FILE:
        berkas(g);
        break;
      case BARU:
        berkas(g);
        garis(g, 12.5f, 11, 12.5f, 17);
        garis(g, 9.5f, 14, 15.5f, 14);
        break;
      case SIMPAN:
        garis(g, 4, 4, 17, 4, 20, 7, 20, 20, 4, 20, 4, 4);
        garis(g, 8, 4, 8, 9, 16, 9, 16, 4);
        garis(g, 7, 20, 7, 14, 17, 14, 17, 20);
        break;
      case TERM:
        garis(g, 3, 5, 21, 5, 21, 19, 3, 19, 3, 5);
        garis(g, 7, 9, 10, 12, 7, 15);
        garis(g, 12, 15, 16, 15);
        break;
      case FONT_PLUS:
        huruf(g);
        garis(g, 16, 10, 22, 10);
        garis(g, 19, 7, 19, 13);
        break;
      case FONT_MIN:
        huruf(g);
        garis(g, 16, 10, 22, 10);
        break;
      case LINUX:
        garis(g, 6, 6, 18, 6, 18, 18, 6, 18, 6, 6);
        garis(g, 10, 10, 14, 10, 14, 14, 10, 14, 10, 10);
        for (int i = 9; i <= 15; i += 6) {
          garis(g, i, 3, i, 6);
          garis(g, i, 18, i, 21);
          garis(g, 3, i, 6, i);
          garis(g, 18, i, 21, i);
        }
        break;
      case ANDROID:
        c.drawArc(new RectF(5, 5, 19, 19), 180, 180, false, p);
        garis(g, 5, 12, 19, 12);
        garis(g, 5, 14, 19, 14, 19, 21, 5, 21, 5, 14);
        garis(g, 8, 2.5f, 9.7f, 5.8f);
        garis(g, 16, 2.5f, 14.3f, 5.8f);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(9.5f, 9, 0.8f, p);
        c.drawCircle(14.5f, 9, 0.8f, p);
        p.setStyle(Paint.Style.STROKE);
        break;
      case MUAT:
        p.setStyle(Paint.Style.STROKE);
        c.drawArc(new RectF(5, 5, 19, 19), 0, 290, false, p);
        c.drawLine(14.4f, 5.4f, 12.4f, 1.9f, p);
        c.drawLine(14.4f, 5.4f, 10.6f, 6.8f, p);
        break;
      case APK:
        garis(g, 12, 3, 20, 7.5f, 20, 16.5f, 12, 21, 4, 16.5f, 4, 7.5f, 12, 3);
        garis(g, 4, 7.5f, 12, 12, 20, 7.5f);
        garis(g, 12, 12, 12, 21);
        break;
      case URUNG:
        garis(g, 9, 4, 4, 9, 9, 14);
        g.moveTo(4, 9);
        g.lineTo(14.5f, 9);
        g.arcTo(new RectF(9, 9, 20, 20), 270, 180);
        g.lineTo(9, 20);
        break;
      case ULANG:
        garis(g, 15, 4, 20, 9, 15, 14);
        g.moveTo(20, 9);
        g.lineTo(9.5f, 9);
        g.arcTo(new RectF(4, 9, 15, 20), 270, -180);
        g.lineTo(15, 20);
        break;
      case NAIK:
        garis(g, 12, 20, 12, 5);
        garis(g, 6, 11, 12, 5, 18, 11);
        break;
      case FILE_BARU:
        garis(g, 12, 21, 5, 21, 5, 3, 13, 3, 18, 8, 18, 11);
        garis(g, 13, 3, 13, 8, 18, 8);
        garis(g, 18, 14, 18, 21);
        garis(g, 14.5f, 17.5f, 21.5f, 17.5f);
        break;
      case FOLDER_BARU:
        garis(g, 12, 19, 3, 19, 3, 5, 9, 5, 11, 8, 21, 8, 21, 11);
        garis(g, 18, 14, 18, 21);
        garis(g, 14.5f, 17.5f, 21.5f, 17.5f);
        break;
      case PILIH:
        garis(g, 4, 4, 20, 4, 20, 20, 4, 20, 4, 4);
        garis(g, 8, 12, 11, 15, 16, 9);
        break;
      case TUTUP:
        garis(g, 6, 6, 18, 18);
        garis(g, 18, 6, 6, 18);
        break;
      case PENSIL:
        garis(g, 4, 20, 5.5f, 14.5f, 16, 4, 20, 8, 9.5f, 18.5f, 4, 20);
        garis(g, 13.5f, 6.5f, 17.5f, 10.5f);
        break;
      case SALIN:
        garis(g, 9, 9, 20, 9, 20, 21, 9, 21, 9, 9);
        garis(g, 5, 15, 4, 15, 4, 3, 15, 3, 15, 5);
        break;
      case POTONG:
        g.addCircle(6, 18, 3, Path.Direction.CW);
        g.addCircle(18, 18, 3, Path.Direction.CW);
        garis(g, 8, 16, 18, 3);
        garis(g, 16, 16, 6, 3);
        break;
      case TEMPEL:
        garis(g, 8, 5, 5, 5, 5, 21, 19, 21, 19, 5, 16, 5);
        garis(g, 8, 3, 16, 3, 16, 7, 8, 7, 8, 3);
        break;
      case HAPUS:
        garis(g, 4, 6, 20, 6);
        garis(g, 9, 6, 9, 3, 15, 3, 15, 6);
        garis(g, 6, 6, 7, 21, 17, 21, 18, 6);
        garis(g, 10, 10, 10, 17);
        garis(g, 14, 10, 14, 17);
        break;
      case DUPLIKAT:
        garis(g, 8, 8, 21, 8, 21, 21, 8, 21, 8, 8);
        garis(g, 4, 16, 3, 16, 3, 3, 16, 3, 16, 4);
        garis(g, 14.5f, 11, 14.5f, 18);
        garis(g, 11, 14.5f, 18, 14.5f);
        break;
      case JALUR:
        garis(g, 9, 7, 4, 12, 9, 17);
        garis(g, 15, 7, 20, 12, 15, 17);
        break;
      default:
        break;
    }
    c.drawPath(g, p);
    c.restore();
  }

  @Override public int getIntrinsicWidth() { return ukuran; }
  @Override public int getIntrinsicHeight() { return ukuran; }
  @Override public void setAlpha(int a) { p.setAlpha(a); }
  @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
  @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
