package editor.app;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.io.*;
import java.util.ArrayList;

final class Adegan extends View {
  static final File BERKAS = new File("/sdcard/Adegan/level1.adegan");
  static final int[] WARNA = {0xFF4FC3F7, 0xFFFFB74D, 0xFF81C784, 0xFFE57373};
  final ArrayList<float[]> kotak = new ArrayList<float[]>(); // x, y, lebar, tinggi, warna
  final Paint cat = new Paint();
  float[] pilih;
  float dx, dy, skala = 1;
  boolean berubah, bolehSimpan = true;
  boolean main, tarik;

  // ukuran kelipatan 20, minimal 40, tidak lewat tepi
  static float ukur(float v, float maks) {
    return Math.max(40, Math.min(maks, Math.round(v / 20) * 20));
  }
  float px, py, arahX, arahY;
  long waktu;
  static final float[][] TOMBOL = { // x, jarak dari bawah, arahX, arahY
    {20, 150, -1, 0}, {260, 150, 1, 0}, {140, 270, 0, -1}, {140, 150, 0, 1}};
  static final String[] TANDA = {"<", ">", "^", "v"};

  static boolean tabrak(float x, float y, float[] p, float[] k) {
    return x < k[0] + k[2] && x + p[2] > k[0] && y < k[1] + k[3] && y + p[3] > k[1];
  }

  // gerak per sumbu, langkah kecil supaya berhenti menempel di tembok
  static float[] geser(ArrayList<float[]> semua, float x, float y, float gx, float gy, float tinggi) {
    float[] p = semua.get(0);
    int n = (int) Math.ceil(Math.max(Math.abs(gx), Math.abs(gy)) / 2);
    for (int i = 0; i < n; i++) {
      float bx = Math.max(0, Math.min(720 - p[2], x + gx / n));
      for (int j = 1; j < semua.size(); j++)
        if (tabrak(bx, y, p, semua.get(j)) && !tabrak(x, y, p, semua.get(j))) { bx = x; break; }
      x = bx;
      float by = Math.max(0, Math.min(tinggi - p[3], y + gy / n));
      for (int j = 1; j < semua.size(); j++)
        if (tabrak(x, by, p, semua.get(j)) && !tabrak(x, y, p, semua.get(j))) { by = y; break; }
      y = by;
    }
    return new float[] {x, y};
  }

  boolean gantiMain() {
    if (!main && kotak.isEmpty()) { pesan("Tambah kotak dulu"); return false; }
    main = !main;
    pilih = null;
    arahX = arahY = 0;
    waktu = 0;
    if (main) { px = kotak.get(0)[0]; py = kotak.get(0)[1]; }
    invalidate();
    return main;
  }

  Adegan(Activity a) {
    super(a);
    muat();
  }

  static void tampil(final Activity a) {
    final Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
    final Adegan s = new Adegan(a);
    LinearLayout isi = new LinearLayout(a);
    isi.setOrientation(LinearLayout.VERTICAL);
    LinearLayout bar = new LinearLayout(a);
    String[] nama = {"+ Kotak", "Hapus", "Simpan", "Tutup", "Play"};
    for (int i = 0; i < nama.length; i++) {
      final int no = i;
      Button b = new Button(a);
      b.setText(nama[i]);
      b.setOnClickListener(v -> {
        if (no == 4) b.setText(s.gantiMain() ? "Stop" : "Play");
        else if (s.main && no != 3) return;
        else if (no == 0) s.tambah();
        else if (no == 1) s.hapus();
        else if (no == 2) s.simpan();
        else d.dismiss();
      });
      bar.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
    }
    isi.addView(bar);
    isi.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
    d.setContentView(isi);
    d.setOnDismissListener(x -> { if (s.berubah) s.simpan(); });
    d.show();
  }

  void tambah() {
    int n = kotak.size();
    pilih = new float[] {60 + n % 8 * 30, 60 + n % 8 * 30, 120, 120, n % WARNA.length};
    kotak.add(pilih);
    berubah = true;
    invalidate();
  }

  void hapus() {
    if (pilih == null) return;
    kotak.remove(pilih);
    pilih = null;
    berubah = true;
    invalidate();
  }

  void muat() {
    if (!BERKAS.exists()) return;
    try (BufferedReader r = new BufferedReader(new FileReader(BERKAS))) {
      String baris;
      while ((baris = r.readLine()) != null) {
        String[] p = baris.trim().split(" ");
        if (p.length != 6 || !p[0].equals("kotak")) continue;
        float[] k = new float[5];
        for (int i = 0; i < 5; i++) k[i] = Float.parseFloat(p[i + 1]);
        kotak.add(k);
      }
    } catch (Exception e) {
      bolehSimpan = false;
      pesan("Gagal memuat: " + e.getMessage());
    }
  }

  void simpan() {
    if (!bolehSimpan) { pesan("Tidak disimpan: file lama gagal dibaca"); return; }
    BERKAS.getParentFile().mkdirs();
    File sementara = new File(BERKAS.getPath() + ".tmp");
    try {
      try (PrintWriter w = new PrintWriter(sementara)) {
        for (float[] k : kotak)
          w.println("kotak " + k[0] + " " + k[1] + " " + k[2] + " " + k[3] + " " + (int) k[4]);
        if (w.checkError()) throw new IOException("tulis gagal");
      }
      if (!sementara.renameTo(BERKAS)) throw new IOException("ganti nama gagal");
      berubah = false;
      pesan("Tersimpan: " + BERKAS);
    } catch (IOException e) {
      pesan("Gagal simpan: " + e.getMessage());
    }
  }

  void pesan(String s) {
    Toast.makeText(getContext(), s, Toast.LENGTH_SHORT).show();
  }

  @Override protected void onDraw(Canvas c) {
    skala = getWidth() / 720f; // lebar scene selalu 720 satuan
    c.drawColor(0xFF202124);
    c.scale(skala, skala);
    cat.setStyle(Paint.Style.FILL);
    cat.setColor(0xFF34363A);
    for (int g = 0; g * 60 < getHeight() / skala; g++) c.drawRect(0, g * 60, 720, g * 60 + 1, cat);
    for (int g = 0; g <= 12; g++) c.drawRect(g * 60, 0, g * 60 + 1, getHeight() / skala, cat);
    float tinggi = getHeight() / skala;
    if (main) {
      long kini = System.nanoTime();
      float dt = waktu == 0 ? 0 : Math.min(0.05f, (kini - waktu) / 1e9f);
      waktu = kini;
      float[] q = geser(kotak, px, py, arahX * 360 * dt, arahY * 360 * dt, tinggi);
      px = q[0];
      py = q[1];
    }
    for (float[] asli : kotak) {
      float[] k = asli;
      if (main && asli == kotak.get(0)) k = new float[] {px, py, asli[2], asli[3], asli[4]};
      cat.setStyle(Paint.Style.FILL);
      cat.setColor(WARNA[(int) k[4] % WARNA.length]);
      c.drawRect(k[0], k[1], k[0] + k[2], k[1] + k[3], cat);
      if (k == pilih) {
        cat.setStyle(Paint.Style.STROKE);
        cat.setStrokeWidth(6);
        cat.setColor(0xFFFFFFFF);
        c.drawRect(k[0], k[1], k[0] + k[2], k[1] + k[3], cat);
        cat.setStyle(Paint.Style.FILL);
        c.drawCircle(k[0] + k[2], k[1] + k[3], 20, cat);
      }
    }
    if (main) {
      cat.setStyle(Paint.Style.FILL);
      cat.setTextSize(56);
      cat.setTextAlign(Paint.Align.CENTER);
      for (int i = 0; i < 4; i++) {
        float x = TOMBOL[i][0], y = tinggi - TOMBOL[i][1];
        cat.setColor(0x66FFFFFF);
        c.drawRect(x, y, x + 110, y + 110, cat);
        cat.setColor(0xFFFFFFFF);
        c.drawText(TANDA[i], x + 55, y + 75, cat);
      }
      postInvalidateOnAnimation();
    }
  }

  @Override public boolean onTouchEvent(MotionEvent e) {
    float x = e.getX() / skala, y = e.getY() / skala;
    if (main) {
      int aksi = e.getActionMasked();
      arahX = arahY = 0;
      if (aksi == MotionEvent.ACTION_UP || aksi == MotionEvent.ACTION_CANCEL) return true;
      for (int j = 0; j < e.getPointerCount(); j++) {
        if (aksi == MotionEvent.ACTION_POINTER_UP && j == e.getActionIndex()) continue;
        float sx = e.getX(j) / skala, sy = e.getY(j) / skala;
        for (float[] t : TOMBOL) {
          float atas = getHeight() / skala - t[1];
          if (sx >= t[0] && sx <= t[0] + 110 && sy >= atas && sy <= atas + 110) {
            if (t[2] != 0) arahX = t[2];
            if (t[3] != 0) arahY = t[3];
          }
        }
      }
      return true;
    }
    if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
      tarik = pilih != null && Math.hypot(x - pilih[0] - pilih[2], y - pilih[1] - pilih[3]) <= 40;
      if (tarik) {
        dx = x - pilih[0] - pilih[2];
        dy = y - pilih[1] - pilih[3];
        return true;
      }
      pilih = null;
      for (int i = kotak.size() - 1; i >= 0 && pilih == null; i--) {
        float[] k = kotak.get(i);
        if (x >= k[0] && x <= k[0] + k[2] && y >= k[1] && y <= k[1] + k[3]) pilih = k;
      }
      if (pilih != null) { dx = x - pilih[0]; dy = y - pilih[1]; }
      invalidate();
    } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && tarik && pilih != null) {
      pilih[2] = ukur(x - dx - pilih[0], 720 - pilih[0]);
      pilih[3] = ukur(y - dy - pilih[1], getHeight() / skala - pilih[1]);
      berubah = true;
      invalidate();
    } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && pilih != null) {
      pilih[0] = Math.max(0, Math.min(720 - pilih[2], x - dx));
      pilih[1] = Math.max(0, Math.min(getHeight() / skala - pilih[3], y - dy));
      berubah = true;
      invalidate();
    }
    return true;
  }
}
