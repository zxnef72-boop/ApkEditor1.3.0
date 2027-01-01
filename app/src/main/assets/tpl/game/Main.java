package game;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

public class Main extends Activity {
  private Layar layar;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    layar = new Layar(this);
    muat(getPreferences(MODE_PRIVATE));
    if (b != null) muat(b);
    setContentView(layar);
  }

  private void muat(SharedPreferences p) {
    layar.x = p.getFloat("x", layar.x);
    layar.y = p.getFloat("y", layar.y);
    layar.vx = p.getFloat("vx", layar.vx);
    layar.vy = p.getFloat("vy", layar.vy);
    layar.waktu = p.getFloat("waktu", layar.waktu);
    layar.skor = p.getInt("skor", layar.skor);
  }

  private void muat(Bundle b) {
    layar.x = b.getFloat("x", layar.x);
    layar.y = b.getFloat("y", layar.y);
    layar.vx = b.getFloat("vx", layar.vx);
    layar.vy = b.getFloat("vy", layar.vy);
    layar.waktu = b.getFloat("waktu", layar.waktu);
    layar.skor = b.getInt("skor", layar.skor);
  }

  @Override protected void onResume() {
    super.onResume();
    layar.mulai();
  }

  @Override protected void onPause() {
    layar.berhenti();
    getPreferences(MODE_PRIVATE).edit()
        .putFloat("x", layar.x).putFloat("y", layar.y)
        .putFloat("vx", layar.vx).putFloat("vy", layar.vy)
        .putFloat("waktu", layar.waktu).putInt("skor", layar.skor)
        .apply();
    super.onPause();
  }

  @Override protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    b.putFloat("x", layar.x);
    b.putFloat("y", layar.y);
    b.putFloat("vx", layar.vx);
    b.putFloat("vy", layar.vy);
    b.putFloat("waktu", layar.waktu);
    b.putInt("skor", layar.skor);
  }

  @Override public void onWindowFocusChanged(boolean fokus) {
    super.onWindowFocusChanged(fokus);
    if (fokus)
      layar.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
          | View.SYSTEM_UI_FLAG_FULLSCREEN
          | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
          | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
          | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
          | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
  }

  static class Layar extends View implements Runnable {
    private static final float R = 60f;
    float x = 200, y = 300, vx = 320, vy = 260, waktu;
    int skor;
    private boolean jalan;
    private long terakhir;
    private final Paint cat = new Paint(Paint.ANTI_ALIAS_FLAG);

    Layar(Context c) {
      super(c);
    }

    void mulai() {
      if (jalan) return;
      jalan = true;
      terakhir = System.nanoTime();
      postOnAnimation(this);
    }

    void berhenti() {
      jalan = false;
      removeCallbacks(this);
    }

    @Override public void run() {
      if (!jalan) return;
      long kini = System.nanoTime();
      float dt = Math.min((kini - terakhir) / 1e9f, 0.05f);
      terakhir = kini;
      if (getWidth() > 0) {
        waktu += dt;
        x += vx * dt;
        y += vy * dt;
        if (x < R) { x = R; vx = Math.abs(vx); }
        if (x > getWidth() - R) { x = getWidth() - R; vx = -Math.abs(vx); }
        if (y < R) { y = R; vy = Math.abs(vy); }
        if (y > getHeight() - R) { y = getHeight() - R; vy = -Math.abs(vy); }
      }
      invalidate();
      postOnAnimation(this);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
      if (e.getActionMasked() == MotionEvent.ACTION_DOWN) skor++;
      return true;
    }

    @Override protected void onDraw(Canvas c) {
      c.drawColor(Color.rgb(26, 27, 38));
      cat.setColor(Color.rgb(255, 154, 26));
      c.drawCircle(x, y, R, cat);
      cat.setColor(Color.WHITE);
      cat.setTextSize(56);
      c.drawText("Skor " + skor, 60, 160, cat);
      c.drawText("Detik " + (int) waktu, 60, 240, cat);
    }
  }
}
