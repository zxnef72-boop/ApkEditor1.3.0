package editor.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.InputType;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import java.nio.charset.StandardCharsets;

class TermView extends View {
  interface Host {
    void send(byte[] b);
    void resized(int cols, int rows);
    void mods();
  }

  Host host;
  Runnable onLong;
  Emu emu = new Emu();
  final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  final Paint bgp = new Paint();
  final char[] one = new char[2];
  float cw, lh, asc, acc;
  boolean ctrl, alt;
  String comp = "";
  GestureDetector gd;
  float laju;
  final Runnable lempar = new Runnable() {
    public void run() {
      if (emu.alt || Math.abs(laju) < 60) return;
      gulir(laju * 0.016f);
      laju *= 0.95f;
      postOnAnimation(this);
    }
  };

  TermView(Context c) {
    super(c);
    setFocusable(true);
    setFocusableInTouchMode(true);
    p.setTypeface(Typeface.createFromAsset(c.getAssets(), "mono.ttf"));
    p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12, getResources().getDisplayMetrics()));
    Paint.FontMetrics fm = p.getFontMetrics();
    asc = -fm.ascent;
    lh = (float) Math.ceil(fm.descent - fm.ascent + fm.leading);
    cw = p.measureText("M");
    emu.out = s -> { if (host != null) host.send(s.getBytes(StandardCharsets.UTF_8)); };
    sg = new android.view.ScaleGestureDetector(c, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
      @Override public boolean onScale(android.view.ScaleGestureDetector d) { ukur(sp * d.getScaleFactor()); return true; }
    });
    gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
      @Override public boolean onDown(MotionEvent e) { removeCallbacks(lempar); return true; }
      @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) { laju = -vy; postOnAnimation(lempar); return true; }
      @Override public boolean onSingleTapUp(MotionEvent e) { requestFocus(); ime(); return true; }
      @Override public void onLongPress(MotionEvent e) { mulaiPilih(e.getX(), e.getY()); }
      @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) { gulir(dy); return true; }
    });
  }

  float sp = 12;
  boolean cubit;
  android.view.ScaleGestureDetector sg;
  void ukur(float baru) {
    sp = Math.max(8, Math.min(28, baru));
    p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics()));
    Paint.FontMetrics fm = p.getFontMetrics();
    asc = -fm.ascent;
    lh = (float) Math.ceil(fm.descent - fm.ascent + fm.leading);
    cw = p.measureText("M");
    onSizeChanged(getWidth(), getHeight(), getWidth(), getHeight());
    invalidate();
  }

  boolean sel;
  int sr1, sc1, sr2, sc2, drag, btn = -1;
  float bx, by, bw, bh;

  int cellR(float y) { return Math.max(0, Math.min(emu.rows - 1, (int) (y / lh))); }
  int cellC(float x) { return Math.max(0, Math.min(emu.cols - 1, (int) (x / cw))); }
  float jarak(float a, float b, float c, float d) { return (float) Math.hypot(a - c, b - d); }

  void mulaiPilih(float x, float y) {
    int r = cellR(y), c = cellC(x);
    Emu.Line l = emu.line(r);
    int a = c, b = c;
    if (l != null && c < l.c.length && l.c[c] != 32) {
      while (a > 0 && l.c[a - 1] != 32) a--;
      while (b + 1 < emu.cols && b + 1 < l.c.length && l.c[b + 1] != 32) b++;
    }
    sr1 = emu.absRow(r); sr2 = sr1; sc1 = a; sc2 = b;
    drag = 0; btn = -1; sel = true;
    performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
    invalidate();
  }

  void hitungBar() {
    bh = lh * 2f;
    bw = Math.min(getWidth(), cw * 27f);
    bx = Math.max(0, Math.min(getWidth() - bw, sc1 * cw));
    by = emu.scrRow(sr1) * lh - bh - lh * 0.5f;
    if (by < 0) by = (emu.scrRow(sr2) + 1) * lh + lh * 2.5f;
    by = Math.max(0, Math.min(getHeight() - bh, by));
  }

  int tombolDi(float x, float y) {
    hitungBar();
    if (x < bx || x > bx + bw || y < by || y > by + bh) return -1;
    return Math.min(2, (int) ((x - bx) / (bw / 3)));
  }

  boolean pilihSentuh(MotionEvent e) {
    if (!sel) return false;
    int ac = e.getActionMasked();
    float x = e.getX(), y = e.getY();
    if (ac == MotionEvent.ACTION_DOWN) {
      drag = 0;
      btn = tombolDi(x, y);
      if (btn < 0) {
        float rad = Math.max(2.2f * lh, 48 * getResources().getDisplayMetrics().density);
        float hy = lh * 0.45f;
        float d1 = jarak(x, y, sc1 * cw, (emu.scrRow(sr1) + 1) * lh + hy);
        float d2 = jarak(x, y, (sc2 + 1) * cw, (emu.scrRow(sr2) + 1) * lh + hy);
        if (Math.min(d1, d2) <= rad) drag = d1 <= d2 ? 1 : 2;
        else { sel = false; invalidate(); return false; }
      }
      return true;
    }
    if (ac == MotionEvent.ACTION_MOVE) {
      if (drag != 0) { geser(x, y); cekAuto(x, y); }
      return true;
    }
    if (ac == MotionEvent.ACTION_UP || ac == MotionEvent.ACTION_CANCEL) {
      int b = btn;
      btn = -1; drag = 0;
      autoOn = false; removeCallbacks(autoGulir);
      if (ac == MotionEvent.ACTION_UP && b >= 0 && b == tombolDi(x, y)) aksi(b);
    }
    return true;
  }

  float lx, ly;
  boolean autoOn;
  final Runnable autoGulir = new Runnable() {
    @Override public void run() {
      autoOn = false;
      if (!sel || drag == 0 || emu.alt) return;
      float zona = lh * 1.5f;
      int d = 0;
      if (ly < zona) d = 1;
      else if (ly > getHeight() - zona) d = -1;
      if (d == 0) return;
      int sebelum = emu.off;
      emu.scrollView(d);
      if (emu.off != sebelum) geser(lx, ly);
      autoOn = true;
      postDelayed(this, 60);
    }
  };

  void cekAuto(float x, float y) {
    lx = x; ly = y;
    if (autoOn) return;
    float zona = lh * 1.5f;
    if (y < zona || y > getHeight() - zona) {
      autoOn = true;
      postDelayed(autoGulir, 60);
    }
  }

  void geser(float x, float y) {
    int r = emu.absRow(cellR(y - lh)), c = cellC(x);
    if (drag == 1) { sr1 = r; sc1 = c; } else { sr2 = r; sc2 = c; }
    if (sr1 > sr2 || (sr1 == sr2 && sc1 > sc2)) {
      int t = sr1; sr1 = sr2; sr2 = t;
      t = sc1; sc1 = sc2; sc2 = t;
      drag = 3 - drag;
    }
    invalidate();
  }

  String selText() {
    StringBuilder o = new StringBuilder();
    for (int r = sr1; r <= sr2; r++) {
      Emu.Line l = emu.line(emu.scrRow(r));
      int a = r == sr1 ? sc1 : 0, b = r == sr2 ? sc2 : emu.cols - 1;
      StringBuilder ln = new StringBuilder();
      if (l != null) for (int c = a; c <= b && c < l.c.length; c++) if (l.c[c] != 0) ln.appendCodePoint(l.c[c]);
      int e = ln.length();
      while (e > 0 && ln.charAt(e - 1) == ' ') e--;
      o.append(ln, 0, e);
      if (r < sr2) o.append('\n');
    }
    return o.toString();
  }

  void aksi(int b) {
    sel = false;
    if (b == 0) {
      android.content.ClipboardManager cm = (android.content.ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
      if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("terminal", selText()));
    } else if (b == 1) {
      tempel();
    } else if (onLong != null) {
      onLong.run();
    }
    invalidate();
  }

  void tempel() {
    android.content.ClipboardManager cm = (android.content.ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
    if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip().getItemCount() == 0) return;
    CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(getContext());
    if (t == null || t.length() == 0) return;
    flush();
    String x = t.toString().replace("\r\n", "\n").replace("\n", "\r");
    if (emu.bracketed) x = "\033[200~" + x + "\033[201~";
    if (host != null) host.send(x.getBytes(StandardCharsets.UTF_8));
  }

  void gambarPilih(Canvas cv) {
    if (!sel) return;
    bgp.setColor(0x553D8BFF);
    for (int r = sr1; r <= sr2; r++) {
      int a = r == sr1 ? sc1 : 0, b = r == sr2 ? sc2 : emu.cols - 1;
      int sr = emu.scrRow(r);
      
    }
    float rad = lh * 0.45f;
    bgp.setColor(0xFF2196F3);
    if (emu.scrRow(sr1) >= 0 && emu.scrRow(sr1) < emu.rows) cv.drawCircle(sc1 * cw, (emu.scrRow(sr1) + 1) * lh + rad, rad, bgp);
    if (emu.scrRow(sr2) >= 0 && emu.scrRow(sr2) < emu.rows) cv.drawCircle((sc2 + 1) * cw, (emu.scrRow(sr2) + 1) * lh + rad, rad, bgp);
    hitungBar();
    bgp.setColor(0xFF424242);
    cv.drawRoundRect(bx, by, bx + bw, by + bh, lh * 0.5f, lh * 0.5f, bgp);
    String[] nm = {"Copy", "Paste", "More..."};
    p.setFakeBoldText(false);
    p.setUnderlineText(false);
    p.setTextSkewX(0f);
    p.setColor(0xFFFFFFFF);
    float w3 = bw / 3;
    for (int i = 0; i < 3; i++) {
      float tw = p.measureText(nm[i]);
      cv.drawText(nm[i], bx + w3 * i + (w3 - tw) / 2, by + (bh - lh) / 2 + asc, p);
    }
  }

  void pakai(Emu e) {
    emu = e;
    invalidate();
  }

  void ime() {
    InputMethodManager m = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
    if (m != null) m.showSoftInput(this, 0);
  }

  void feed(byte[] b, int n) {
    emu.feed(b, n);
    invalidate();
  }

  void clearAll() {
    emu.reset();
    invalidate();
  }

  String dump() { return emu.dump(); }

  void raw(String s) {
    if (emu.off != 0) { emu.off = 0; invalidate(); }
    if (host != null) host.send(s.getBytes(StandardCharsets.UTF_8));
  }

  void paste(String s) {
    s = s.replace("\r\n", "\n").replace("\n", "\r");
    if (emu.bracketed) s = "\033[200~" + s + "\033[201~";
    raw(s);
  }

  void gulir(float dy) {
    acc += dy;
    int n = (int) (acc / lh);
    if (n == 0) return;
    acc -= n * lh;
    if (emu.alt) {
      String k = n > 0 ? (emu.appCursor ? "\033OB" : "\033[B") : (emu.appCursor ? "\033OA" : "\033[A");
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < Math.min(Math.abs(n), 20); i++) sb.append(k);
      raw(sb.toString());
    } else {
      emu.scrollView(-n);
      invalidate();
    }
  }

  @Override public boolean onTouchEvent(MotionEvent e) {
    if (e.getActionMasked() == MotionEvent.ACTION_DOWN) cubit = false;
    sg.onTouchEvent(e);
    if (e.getPointerCount() > 1 && !cubit) {
      cubit = true;
      removeCallbacks(lempar);
      MotionEvent batal = MotionEvent.obtain(e);
      batal.setAction(MotionEvent.ACTION_CANCEL);
      gd.onTouchEvent(batal);
      batal.recycle();
    }
    if (cubit) return true;
    if (pilihSentuh(e)) return true;
    return gd.onTouchEvent(e) || super.onTouchEvent(e);
  }

  @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
    super.onSizeChanged(w, h, ow, oh);
    if (w <= 0 || h <= 0) return;
    int c = Math.max(8, (int) (w / cw));
    int r = Math.max(2, (int) (h / lh));
    if (c != emu.cols || r != emu.rows) {
      emu.resize(c, r);
      if (host != null) host.resized(c, r);
    }
    invalidate();
  }

  static int redup(int c) {
    int r = (c >> 16 & 255) * 2 / 3, g = (c >> 8 & 255) * 2 / 3, b = (c & 255) * 2 / 3;
    return 0xFF000000 | r << 16 | g << 8 | b;
  }

  @Override protected void onDraw(Canvas cv) {
    gambarTerm(cv);
    gambarPilih(cv);
  }

  void gambarTerm(Canvas cv) {
    cv.drawColor(Emu.DBG);
    int R = emu.rows, C = emu.cols;
    boolean showCur = emu.curVis && emu.off == 0;
    for (int r = 0; r < R; r++) {
      Emu.Line l = emu.line(r);
      if (l == null) continue;
      float y = r * lh;
      int n = Math.min(C, l.c.length);
      for (int c = 0; c < n; c++) {
        boolean inv = (l.a[c] & Emu.A_INV) != 0;
        if (showCur && r == emu.cy && c == emu.cx) inv = !inv;
        int bg = inv ? l.f[c] : l.b[c];
        if (bg != Emu.DBG) {
          bgp.setColor(bg);
          cv.drawRect(c * cw, y, (c + 1) * cw, y + lh, bgp);
        }
      }
      int sa = -1, sb2 = -2;
      if (sel) {
        int ar = emu.absRow(r);
        if (ar >= sr1 && ar <= sr2) {
          sa = ar == sr1 ? sc1 : 0;
          sb2 = ar == sr2 ? sc2 : C - 1;
        }
      }
      if (sa >= 0 && sb2 >= sa) {
        bgp.setColor(0xFFCFD8DC);
        cv.drawRect(sa * cw, y, (sb2 + 1) * cw, y + lh, bgp);
      }
      for (int c = 0; c < n; c++) {
        int at = l.a[c];
        int cp = l.c[c];
        if (cp == 32 && (at & Emu.A_UL) == 0) continue;
        boolean inv = (at & Emu.A_INV) != 0;
        if (showCur && r == emu.cy && c == emu.cx) inv = !inv;
        int fg = inv ? l.b[c] : l.f[c];
        if ((at & Emu.A_DIM) != 0) fg = redup(fg);
        if (c >= sa && c <= sb2) fg = 0xFF101418;
        p.setColor(fg);
        p.setFakeBoldText((at & Emu.A_BOLD) != 0);
        p.setUnderlineText((at & Emu.A_UL) != 0);
        p.setTextSkewX((at & Emu.A_IT) != 0 ? -0.2f : 0f);
        int k = Character.toChars(cp, one, 0);
        cv.drawText(one, 0, k, c * cw, y + asc, p);
      }
    }
  }

  void lepas() {
    if (ctrl || alt) {
      ctrl = false;
      alt = false;
      if (host != null) host.mods();
    }
  }

  void flush() {
    if (!comp.isEmpty()) {
      String t = comp;
      comp = "";
      ketik(t);
    }
  }

  void ketik(String s) {
    flush();
    send2(s, ctrl, alt);
    lepas();
  }

  void send2(String s, boolean c, boolean a) {
    if (s.isEmpty()) return;
    if (s.indexOf('\n') >= 0) s = s.replace("\n", "\r");
    if (c) {
      char ch = s.charAt(0);
      int x = -1;
      if (ch >= 'a' && ch <= 'z') x = ch - 'a' + 1;
      else if (ch >= 'A' && ch <= 'Z') x = ch - 'A' + 1;
      else switch (ch) {
        case ' ': case '@': case '2': x = 0; break;
        case '[': x = 27; break;
        case '\\': x = 28; break;
        case ']': x = 29; break;
        case '^': x = 30; break;
        case '_': case '/': x = 31; break;
        case '?': x = 127; break;
        default: break;
      }
      if (x >= 0) s = (char) x + s.substring(1);
    }
    if (a) s = "\033" + s;
    raw(s);
  }

  void tombol(int code) {
    flush();
    tekan(code, null);
    lepas();
  }

  void cur(char k, int mod) {
    if (mod > 1) raw("\033[1;" + mod + k);
    else raw((emu.appCursor ? "\033O" : "\033[") + k);
  }

  boolean tekan(int code, KeyEvent e) {
    boolean c = ctrl || (e != null && e.isCtrlPressed());
    boolean a = alt || (e != null && e.isAltPressed());
    boolean s = e != null && e.isShiftPressed();
    int mod = 1 + (s ? 1 : 0) + (a ? 2 : 0) + (c ? 4 : 0);
    switch (code) {
      case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER: raw(a ? "\033\r" : "\r"); return true;
      case KeyEvent.KEYCODE_DEL: raw(a ? "\033\177" : "\177"); return true;
      case KeyEvent.KEYCODE_FORWARD_DEL: raw(mod > 1 ? "\033[3;" + mod + "~" : "\033[3~"); return true;
      case KeyEvent.KEYCODE_TAB: raw(s ? "\033[Z" : "\t"); return true;
      case KeyEvent.KEYCODE_ESCAPE: raw("\033"); return true;
      case KeyEvent.KEYCODE_DPAD_UP: cur('A', mod); return true;
      case KeyEvent.KEYCODE_DPAD_DOWN: cur('B', mod); return true;
      case KeyEvent.KEYCODE_DPAD_RIGHT: cur('C', mod); return true;
      case KeyEvent.KEYCODE_DPAD_LEFT: cur('D', mod); return true;
      case KeyEvent.KEYCODE_MOVE_HOME: cur('H', mod); return true;
      case KeyEvent.KEYCODE_MOVE_END: cur('F', mod); return true;
      case KeyEvent.KEYCODE_PAGE_UP: raw(mod > 1 ? "\033[5;" + mod + "~" : "\033[5~"); return true;
      case KeyEvent.KEYCODE_PAGE_DOWN: raw(mod > 1 ? "\033[6;" + mod + "~" : "\033[6~"); return true;
      case KeyEvent.KEYCODE_INSERT: raw(mod > 1 ? "\033[2;" + mod + "~" : "\033[2~"); return true;
      default:
        if (e == null) return false;
        int u = e.getUnicodeChar(e.getMetaState() & ~(KeyEvent.META_CTRL_MASK | KeyEvent.META_ALT_MASK));
        if (u > 0 && (u & KeyCharacterMap.COMBINING_ACCENT) == 0) {
          send2(new String(Character.toChars(u)), c, a);
          return true;
        }
        return false;
    }
  }

  @Override public boolean onKeyDown(int code, KeyEvent e) {
    flush();
    if (tekan(code, e)) { lepas(); return true; }
    return super.onKeyDown(code, e);
  }

  @Override public boolean onCheckIsTextEditor() { return true; }

  @Override public InputConnection onCreateInputConnection(EditorInfo o) {
    o.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    o.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_EXTRACT_UI;
    return new BaseInputConnection(this, false) {
      @Override public boolean commitText(CharSequence t, int pos) {
        comp = "";
        ketik(t.toString());
        return true;
      }
      @Override public boolean setComposingText(CharSequence t, int pos) {
        comp = t.toString();
        return true;
      }
      @Override public boolean finishComposingText() {
        flush();
        return true;
      }
      @Override public boolean deleteSurroundingText(int b, int a) {
        if (!comp.isEmpty()) {
          comp = comp.substring(0, Math.max(0, comp.length() - b));
          return true;
        }
        for (int i = 0; i < b; i++) tombol(KeyEvent.KEYCODE_DEL);
        return true;
      }
      @Override public boolean sendKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
          flush();
          if (tekan(e.getKeyCode(), e)) lepas();
        }
        return true;
      }
      @Override public boolean performEditorAction(int a) {
        flush();
        raw("\r");
        return true;
      }
      @Override public CharSequence getTextBeforeCursor(int n, int f) { return ""; }
      @Override public CharSequence getTextAfterCursor(int n, int f) { return ""; }
      @Override public boolean setComposingRegion(int s, int e) { return true; }
      @Override public boolean setSelection(int s, int e) { return true; }
    };
  }
}
