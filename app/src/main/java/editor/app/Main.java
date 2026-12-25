package editor.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import android.system.OsConstants;
import android.text.Editable;
import android.text.InputType;
import android.text.Layout;
import android.text.Selection;
import android.text.Spannable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import java.util.regex.*;

public class Main extends Activity {
  static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
  static final int WC = ViewGroup.LayoutParams.WRAP_CONTENT;
  static final int BG = 0xFF252A3A, TXT = 0xFFABB2BF, HDR = 0xFF353C52, BAR = 0xFF2B3144;
  static final int GUT = 0xFF252A3A, DIM = 0xFF8089A5, KEY = 0xFFC9D1E6, ACC = 0xFF007ACC;
  static final int C_KATA = 0xFFC678DD, C_STR = 0xFF98C379, C_KOM = 0xFF5C6370, C_ANG = 0xFFD19A66;
  static final String STRPOLA = "\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'";

  static class Doc {
    String path, label, text = "";
    long mt;
    boolean dirty;
    int sel;
    ArrayList<String> undo = new ArrayList<>(), redo = new ArrayList<>();
  }

  EditText ed, fq, fr;
  TextView gutter, judul, sub, kCtrl, kShift;
  ImageView pensil, tbUrung, tbUlang;
  ScrollView sv;
  LinearLayout tabs, cari;
  static int SEQ;
  static final ArrayList<Sess> SESS = new ArrayList<>();
  static final android.os.Handler SH = new android.os.Handler(android.os.Looper.getMainLooper());

  static class Sess {
    Process pr;
    OutputStream os;
    final Emu emu = new Emu();
    File szf;
    boolean linux;
    boolean debian;
    TermView view;
    final java.util.concurrent.ExecutorService wr = java.util.concurrent.Executors.newSingleThreadExecutor();

    Sess() {
      emu.out = s -> tulis(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    void tulis(final byte[] b) {
      final OutputStream o = os;
      if (o == null) return;
      wr.execute(() -> {
        try {
          o.write(b);
          o.flush();
        } catch (Exception e) {}
      });
    }
  }

  static void matiSemua() {
    for (Sess s : new ArrayList<>(SESS)) {
      try { if (s.pr != null) s.pr.destroy(); } catch (Exception e) {}
      s.pr = null;
      s.os = null;
      s.view = null;
    }
    SESS.clear();
  }

  Sess neuSess() {
    Sess s = new Sess();
    s.szf = new File(getFilesDir(), "pty" + (++SEQ) + ".sz");
    s.linux = lx.siap();
    return s;
  }

  Term term;
  Linux lx;
  Debian deb;
  View barK1, barK2;
  File dir = new File("/sdcard");
  ArrayList<Doc> docs = new ArrayList<>();
  int cur = 0, baris = 0, nomor = 0, insA, insB, insC, mS = -1, mE = -1;
  boolean muatan, abaikan, ctrl, shift, inTerm, termOpen;
  float fs = 14;
  String pending;
  Pattern pola = null;
  Handler h = new Handler(Looper.getMainLooper());
  Runnable tunda = new Runnable() { public void run() { sorot(); } };
  Runnable komitR = new Runnable() { public void run() { komit(); } };

  int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

  void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

  static String q(String s) { return "'" + s.replace("'", "'\\''") + "'"; }

  TextView teks(String t, int sz, int warna, View.OnClickListener l) {
    TextView v = new TextView(this);
    v.setText(t);
    v.setTextSize(sz);
    v.setTextColor(warna);
    v.setGravity(Gravity.CENTER);
    if (l != null) v.setOnClickListener(l);
    return v;
  }

  TextView kunci(String t, View.OnClickListener l) {
    TextView v = teks(t, 13, KEY, l);
    v.setTypeface(Typeface.DEFAULT_BOLD);
    v.setMinWidth(dp(46));
    v.setPadding(dp(8), dp(11), dp(8), dp(11));
    return v;
  }

  TextView tambah1(LinearLayout p, TextView v) {
    v.setMinWidth(0);
    v.setPadding(0, dp(11), 0, dp(11));
    p.addView(v, new LinearLayout.LayoutParams(0, WC, 1f));
    return v;
  }

  EditText isian(String hint) {
    EditText e = new EditText(this);
    e.setTypeface(Typeface.createFromAsset(getAssets(), "mono.ttf"));
    e.setTextSize(13);
    e.setTextColor(TXT);
    e.setHint(hint);
    e.setHintTextColor(DIM);
    e.setSingleLine(true);
    e.setBackgroundColor(0xFF2B3144);
    e.setPadding(dp(10), dp(8), dp(10), dp(8));
    e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
    return e;
  }

  LinearLayout.LayoutParams lpIsian() {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WC, 1f);
    p.setMargins(dp(6), dp(4), dp(6), dp(4));
    return p;
  }

  void gaya(TextView v, boolean on) {
    v.setBackgroundColor(on ? ACC : 0);
    v.setTextColor(on ? 0xFF111111 : KEY);
  }

  void setCtrl(boolean b) { ctrl = b; gaya(kCtrl, b); }

  void setShift(boolean b) { shift = b; gaya(kShift, b); }

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    if (Build.VERSION.SDK_INT >= 21) {
      getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
      getWindow().setStatusBarColor(HDR);
      getWindow().setNavigationBarColor(BAR);
    }
    if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
    }

    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(BG);

    LinearLayout hd = new LinearLayout(this);
    hd.setBackgroundColor(HDR);
    hd.setGravity(Gravity.CENTER_VERTICAL);
    TextView mn = teks("\u2261", 26, 0xFFFFFFFF, v -> daftar(dir));
    mn.setPadding(dp(14), 0, dp(10), 0);
    LinearLayout kol = new LinearLayout(this);
    kol.setOrientation(LinearLayout.VERTICAL);
    kol.setGravity(Gravity.CENTER_VERTICAL);
    judul = teks("", 16, 0xFFFFFFFF, null);
    judul.setGravity(Gravity.START);
    judul.setSingleLine(true);
    judul.setTypeface(Typeface.DEFAULT_BOLD);
    judul.setEllipsize(TextUtils.TruncateAt.END);
    sub = teks("", 11, DIM, null);
    sub.setGravity(Gravity.START);
    sub.setSingleLine(true);
    sub.setEllipsize(TextUtils.TruncateAt.START);
    kol.addView(judul, new LinearLayout.LayoutParams(MP, WC));
    kol.addView(sub, new LinearLayout.LayoutParams(MP, WC));
    TextView pl = teks("\u25B6\uFE0E", 20, 0xFFFFFFFF, v -> jalanWeb());
    pl.setPadding(dp(12), 0, dp(12), 0);
    TextView mo = teks("\u22EE", 24, 0xFFFFFFFF, v -> menu(v));
    mo.setPadding(dp(12), 0, dp(14), 0);
    hd.addView(mn, new LinearLayout.LayoutParams(WC, MP));
    hd.addView(kol, new LinearLayout.LayoutParams(0, MP, 1f));
    tbUrung = new ImageView(this);
    tbUrung.setImageDrawable(new Ikon(Ikon.URUNG, dp(20)));
    tbUrung.setPadding(dp(10), 0, dp(10), 0);
    tbUrung.setOnClickListener(v -> urung());
    hd.addView(tbUrung, new LinearLayout.LayoutParams(WC, MP));
    tbUlang = new ImageView(this);
    tbUlang.setImageDrawable(new Ikon(Ikon.ULANG, dp(20)));
    tbUlang.setPadding(dp(10), 0, dp(10), 0);
    tbUlang.setOnClickListener(v -> ulang());
    hd.addView(tbUlang, new LinearLayout.LayoutParams(WC, MP));
    pensil = new ImageView(this);
    pensil.setImageDrawable(new Ikon(Ikon.PENSIL, dp(20)));
    pensil.setPadding(dp(10), 0, dp(10), 0);
    pensil.setOnClickListener(v -> gantiNama());
    hd.addView(pensil, new LinearLayout.LayoutParams(WC, MP));
    hd.addView(pl, new LinearLayout.LayoutParams(WC, MP));
    hd.addView(mo, new LinearLayout.LayoutParams(WC, MP));
    root.addView(hd, new LinearLayout.LayoutParams(MP, dp(54)));

    HorizontalScrollView ts = new HorizontalScrollView(this);
    ts.setBackgroundColor(BAR);
    ts.setHorizontalScrollBarEnabled(false);
    tabs = new LinearLayout(this);
    ts.addView(tabs, new FrameLayout.LayoutParams(WC, MP));
    root.addView(ts, new LinearLayout.LayoutParams(MP, dp(40)));

    cari = new LinearLayout(this);
    cari.setOrientation(LinearLayout.VERTICAL);
    cari.setBackgroundColor(BAR);
    cari.setVisibility(View.GONE);
    LinearLayout c1 = new LinearLayout(this);
    c1.setGravity(Gravity.CENTER_VERTICAL);
    fq = isian("cari");
    fq.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
    fq.setOnEditorActionListener((v, a, e) -> { temu(true); return true; });
    c1.addView(fq, lpIsian());
    c1.addView(kunci("PREV", v -> temu(false)));
    c1.addView(kunci("NEXT", v -> temu(true)));
    c1.addView(kunci("X", v -> tampilCari(false)));
    LinearLayout c2 = new LinearLayout(this);
    c2.setGravity(Gravity.CENTER_VERTICAL);
    fr = isian("ganti dengan");
    c2.addView(fr, lpIsian());
    c2.addView(kunci("GANTI", v -> gantiSatu()));
    c2.addView(kunci("SEMUA", v -> gantiSemua()));
    cari.addView(c1, new LinearLayout.LayoutParams(MP, WC));
    cari.addView(c2, new LinearLayout.LayoutParams(MP, WC));
    root.addView(cari, new LinearLayout.LayoutParams(MP, WC));

    FrameLayout isi = new FrameLayout(this);
    sv = new ScrollView(this);
    sv.setBackgroundColor(BG);
    sv.setFillViewport(true);
    LinearLayout row = new LinearLayout(this);

    gutter = new TextView(this);
    gutter.setTypeface(Typeface.createFromAsset(getAssets(), "mono.ttf"));
    gutter.setTextSize(fs);
    gutter.setTextColor(DIM);
    gutter.setBackgroundColor(GUT);
    gutter.setGravity(Gravity.TOP | Gravity.END);
    gutter.setIncludeFontPadding(false);
    gutter.setPadding(dp(8), dp(8), dp(8), dp(8));

    ed = new EditText(this) {
      @Override protected void onDraw(android.graphics.Canvas c) {
        super.onDraw(c);
        gambarHantu(c);
      }
    };
    ed.setBackground(null);
    ed.setTypeface(Typeface.createFromAsset(getAssets(), "mono.ttf"));
    ed.setTextSize(fs);
    ed.setTextColor(TXT);
    ed.setIncludeFontPadding(false);
    ed.setGravity(Gravity.TOP | Gravity.START);
    ed.setHorizontallyScrolling(true);
    ed.setPadding(dp(8), dp(8), dp(8), dp(8));
    ed.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
    ed.addTextChangedListener(new TextWatcher() {
      public void beforeTextChanged(CharSequence s, int a, int b, int c) {
        if (abaikan || muatan || pending != null || s.length() > 400000) return;
        pending = s.toString();
        h.postDelayed(komitR, 800);
      }
      public void onTextChanged(CharSequence s, int a, int b, int c) {
        if (abaikan) return;
        insA = a; insB = b; insC = c;
      }
      public void afterTextChanged(Editable s) {
        if (abaikan) return;
        if (!muatan) {
          if (ctrl && insB == 0 && insC == 1 && insA < s.length()) {
            final char ch = s.charAt(insA);
            abaikan = true;
            s.delete(insA, insA + 1);
            abaikan = false;
            setCtrl(false);
            h.post(() -> aksiCtrl(ch));
            return;
          }
          otoKetik(s);
          h.removeCallbacks(saranR);
          h.postDelayed(saranR, 60);
          if (mS >= 0) hapusMatch();
          tandaiUbah();
        }
        hitungBaris();
        h.removeCallbacks(tunda);
        h.postDelayed(tunda, 150);
      }
    });

    row.addView(gutter, new LinearLayout.LayoutParams(WC, MP));
    HorizontalScrollView geserSamping = new HorizontalScrollView(this);
    geserSamping.setFillViewport(true);
    geserSamping.addView(ed, new FrameLayout.LayoutParams(WC, MP));
    row.addView(geserSamping, new LinearLayout.LayoutParams(0, MP, 1f));
    sv.addView(row, new FrameLayout.LayoutParams(MP, WC));
    isi.addView(sv, new FrameLayout.LayoutParams(MP, MP));
    sv.getViewTreeObserver().addOnScrollChangedListener(() -> {
      if (ed.length() > 20000) { h.removeCallbacks(tunda); h.postDelayed(tunda, 80); }
    });
    lx = new Linux();
    deb = new Debian(lx.root);
    term = SESS.isEmpty() ? new Term() : new Term(SESS.get(0));
    TermService.onExit = () -> finish();
    try { TermService.mulai(this); } catch (Throwable t) { toast("Mulai service gagal: " + t); }
    isi.addView(term.panel, new FrameLayout.LayoutParams(MP, MP));
    terms.add(term);
    for (int i0 = 1; i0 < SESS.size(); i0++) {
      Term t0 = new Term(SESS.get(i0));
      isi.addView(t0.panel, new FrameLayout.LayoutParams(MP, MP));
      terms.add(t0);
    }
    if (!SESS.isEmpty()) {
      term = terms.get(terms.size() - 1);
      termOpen = true;
      SH.post(() -> { if (!isFinishing()) bukaTerm(); });
    }
    root.addView(isi, new LinearLayout.LayoutParams(MP, 0, 1f));

    saranSv = new HorizontalScrollView(this);
    saranSv.setBackgroundColor(HDR);
    saranSv.setVisibility(View.GONE);
    saranIsi = new LinearLayout(this);
    saranIsi.setOrientation(LinearLayout.VERTICAL);

    LinearLayout k1 = new LinearLayout(this);
    k1.setBackgroundColor(BAR);
    kCtrl = kunci("CTRL", v -> setCtrl(!ctrl));
    kShift = kunci("SHFT", v -> setShift(!shift));
    tambah1(k1, kCtrl);
    tambah1(k1, kunci("TAB", v -> sisip("TAB")));
    tambah1(k1, kShift);
    tambah1(k1, kunci("UNDO", v -> urung()));
    tambah1(k1, kunci("REDO", v -> ulang()));
    tambah1(k1, kunci("FIND", v -> tampilCari(cari.getVisibility() != View.VISIBLE)));
    tambah1(k1, kunci("SAVE", v -> simpan(null)));
    tambah1(k1, kunci("ESC", v -> {
      setCtrl(false);
      setShift(false);
      if (cari.getVisibility() == View.VISIBLE) tampilCari(false);
    }));
    barK1 = k1;
    root.addView(k1, new LinearLayout.LayoutParams(MP, WC));

    HorizontalScrollView k2 = new HorizontalScrollView(this);
    k2.setBackgroundColor(BAR);
    k2.setHorizontalScrollBarEnabled(false);
    LinearLayout r2 = new LinearLayout(this);
    String[] ar = {"\u2190", "\u2192", "\u2191", "\u2193", "HOME", "END", "PGUP", "PGDN"};
    for (int i = 0; i < ar.length; i++) {
      final int c = i;
      r2.addView(kunci(ar[i], v -> geser(c)));
    }
    String[] sim = {"{", "}", "(", ")", "[", "]", ";", "\"", "'", "=", "<", ">", "/", "\\", "#", "+", "-", "*", "&", "|", "!", ":", ",", "_", "."};
    for (final String k : sim) r2.addView(kunci(k, v -> sisip(k)));
    k2.addView(r2);
    barK2 = k2;
    root.addView(k2, new LinearLayout.LayoutParams(MP, WC));

    setContentView(root);
    intro();
    muatSesi();
    h.postDelayed(autoSesi, 3000);
  }

  // intro v2
  void intro() {
    final float d = getResources().getDisplayMetrics().density;
    final FrameLayout ov = new FrameLayout(this);
    ov.setBackgroundColor(0xFF1E2130);
    ov.setClickable(true);
    final LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setGravity(android.view.Gravity.CENTER);
    col.setAlpha(0f);
    col.setScaleX(0.92f);
    col.setScaleY(0.92f);
    int id = getResources().getIdentifier("icon", "drawable", getPackageName());
    if (id != 0) {
      ImageView iv = new ImageView(this);
      iv.setImageResource(id);
      col.addView(iv, new LinearLayout.LayoutParams((int) (88 * d), (int) (88 * d)));
    }
    TextView nm = new TextView(this);
    nm.setText("Editor");
    nm.setTextColor(0xFFE6E8F0);
    nm.setTextSize(22);
    nm.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
    nm.setLetterSpacing(0.08f);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
    lp.topMargin = (int) (16 * d);
    col.addView(nm, lp);
    ov.addView(col, new FrameLayout.LayoutParams(-2, -2, android.view.Gravity.CENTER));

    final boolean[] tutup = {false};
    final Runnable tutupIntro = () -> {
      if (tutup[0]) return;
      tutup[0] = true;
      getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED);
      ov.animate().alpha(0f).setDuration(250).withEndAction(() -> {
        android.view.ViewParent pr = ov.getParent();
        if (pr instanceof android.view.ViewGroup) ((android.view.ViewGroup) pr).removeView(ov);
      });
    };
    ov.setOnClickListener(vw -> tutupIntro.run());
    addContentView(ov, new android.view.ViewGroup.LayoutParams(-1, -1));

    getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);

    col.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(400).start();
    h.postDelayed(tutupIntro, 1100);
  }

  String sesiAkhir = "";

  final Runnable autoSesi = new Runnable() {
    public void run() {
      if (isDestroyed()) return;
      simpanSesi();
      h.postDelayed(this, 3000);
    }
  };

  @Override protected void onPause() {
    simpanSesi();
    super.onPause();
  }

  void simpanSesi() {
    if (docs.isEmpty() || ed == null) return;
    try {
      sinkron();
      org.json.JSONArray a = new org.json.JSONArray();
      for (Doc d : docs) {
        org.json.JSONObject o = new org.json.JSONObject();
        o.put("path", d.path == null ? "" : d.path);
        o.put("label", d.label == null ? "" : d.label);
        o.put("dirty", d.dirty);
        o.put("sel", d.sel);
        o.put("mt", d.mt);
        if (d.dirty || d.path == null) o.put("text", d.text);
        a.put(o);
      }
      org.json.JSONObject j = new org.json.JSONObject();
      j.put("docs", a);
      j.put("cur", cur);
      j.put("nomor", nomor);
      j.put("gulung", sv.getScrollY());
      j.put("dir", dir == null ? "" : dir.getAbsolutePath());
      String isi = j.toString();
      if (isi.equals(sesiAkhir)) return;
      File tmp = new File(getFilesDir(), "sesi.tmp");
      try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) {
        o.write(isi.getBytes("UTF-8"));
        o.getFD().sync();
      }
      if (tmp.renameTo(new File(getFilesDir(), "sesi.json"))) sesiAkhir = isi;
    } catch (Exception e) {
      android.util.Log.w("editor", "simpan sesi", e);
    }
  }

  String bacaSesi(File f) throws java.io.IOException {
    try (java.io.InputStream in = new java.io.FileInputStream(f)) {
      java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
      byte[] b = new byte[65536];
      int n;
      while ((n = in.read(b)) != -1) o.write(b, 0, n);
      return o.toString("UTF-8");
    }
  }

  void muatSesi() {
    int pilihan = 0, gulung = 0;
    try {
      File f = new File(getFilesDir(), "sesi.json");
      if (f.exists()) {
        org.json.JSONObject j = new org.json.JSONObject(bacaSesi(f));
        org.json.JSONArray a = j.getJSONArray("docs");
        for (int i = 0; i < a.length(); i++) {
          org.json.JSONObject o = a.getJSONObject(i);
          Doc d = new Doc();
          d.path = o.getString("path").length() == 0 ? null : o.getString("path");
          d.label = o.getString("label").length() == 0 ? null : o.getString("label");
          d.dirty = o.getBoolean("dirty");
          d.sel = o.getInt("sel");
          d.mt = (o.has("mt") && d.dirty) ? o.getLong("mt") : (d.path == null ? 0 : new File(d.path).lastModified());
          if (o.has("text")) {
            d.text = o.getString("text");
          } else {
            try {
              d.text = bacaSesi(new File(d.path));
            } catch (java.io.IOException e) {
              android.util.Log.w("editor", "file sesi hilang: " + d.path, e);
              continue;
            }
          }
          docs.add(d);
        }
        nomor = j.getInt("nomor");
        pilihan = j.getInt("cur");
        gulung = j.getInt("gulung");
        String folder = j.getString("dir");
        if (folder.length() > 0 && new File(folder).isDirectory()) dir = new File(folder);
      }
    } catch (Exception e) {
      android.util.Log.w("editor", "muat sesi", e);
    }
    if (docs.isEmpty()) docs.add(dokBaru());
    tampil(Math.max(0, Math.min(pilihan, docs.size() - 1)));
    ed.setSelection(Math.max(0, Math.min(aktif().sel, ed.length())));
    final int y = gulung;
    sv.postDelayed(new Runnable() {
      public void run() { sv.scrollTo(0, y); }
    }, 300);
  }

  Doc dokBaru() {
    Doc d = new Doc();
    d.label = "baru-" + (++nomor);
    return d;
  }

  Doc aktif() { return docs.get(cur); }

  String nama(Doc d) { return d.path == null ? d.label : new File(d.path).getName(); }

  void sinkron() {
    Doc d = aktif();
    d.text = ed.getText().toString();
    d.sel = Math.max(ed.getSelectionStart(), 0);
  }

  void komit() {
    h.removeCallbacks(komitR);
    if (pending == null) return;
    String p = pending;
    pending = null;
    if (p.equals(ed.getText().toString())) return;
    Doc d = aktif();
    d.undo.add(p);
    if (d.undo.size() > 60) d.undo.remove(0);
    d.redo.clear();
  }

  void tandaiUbah() {
    Doc d = aktif();
    if (!d.dirty) { d.dirty = true; tab(); }
  }

  void urung() {
    komit();
    Doc d = aktif();
    if (d.undo.isEmpty()) { toast("Tidak ada yang diurungkan"); return; }
    d.redo.add(ed.getText().toString());
    ganti(d.undo.remove(d.undo.size() - 1));
  }

  void ulang() {
    komit();
    Doc d = aktif();
    if (d.redo.isEmpty()) { toast("Tidak ada yang diulang"); return; }
    d.undo.add(ed.getText().toString());
    ganti(d.redo.remove(d.redo.size() - 1));
  }

  void ganti(String t) {
    String lama = ed.getText().toString();
    int i = 0, n = Math.min(lama.length(), t.length());
    while (i < n && lama.charAt(i) == t.charAt(i)) i++;
    final int pos = Math.min(i, t.length());
    muatan = true;
    ed.setText(t);
    muatan = false;
    ed.setSelection(pos);
    mS = -1;
    mE = -1;
    tandaiUbah();
    sorot();
    hitungBaris();
    ed.post(() -> lihat(pos));
  }

  void tulisIsi(String t) {
    komit();
    Doc d = aktif();
    d.undo.add(ed.getText().toString());
    if (d.undo.size() > 60) d.undo.remove(0);
    d.redo.clear();
    ganti(t);
  }

  HorizontalScrollView saranSv;
  LinearLayout saranIsi;
  Runnable saranR = () -> saran();

  String ekst() {
    Doc d = aktif();
    if (d.path == null) return "";
    String n = new File(d.path).getName();
    int i = n.lastIndexOf('.');
    return i < 0 ? "" : n.substring(i + 1).toLowerCase();
  }

  boolean webkah() {
    String e = ekst();
    return e.equals("") || e.equals("html") || e.equals("htm") || e.equals("xml");
  }

  void taruh(Editable s, int pos, String isi, int kursor) {
    abaikan = true;
    s.insert(pos, isi);
    abaikan = false;
    ed.setSelection(kursor);
  }

  void otoKetik(Editable s) {
    if (insB != 0 || insC != 1 || insA >= s.length()) return;
    int p = insA;
    char c = s.charAt(p);
    char depan = p + 1 < s.length() ? s.charAt(p + 1) : '\n';
    char belakang = p > 0 ? s.charAt(p - 1) : '\n';
    String t = s.toString();
    int ls = p == 0 ? 0 : t.lastIndexOf('\n', p - 1) + 1;

    if (c == '\n') {
      int e = ls;
      while (e < p && (t.charAt(e) == ' ' || t.charAt(e) == '\t')) e++;
      String dasar = t.substring(ls, e);
      String baris = t.substring(ls, p).trim();
      char akhir = baris.isEmpty() ? ' ' : baris.charAt(baris.length() - 1);
      boolean buka = akhir == '{' || akhir == '(' || akhir == '[' || (akhir == ':' && ekst().equals("py"));
      boolean tag = webkah() && akhir == '>' && baris.matches(".*<[A-Za-z][^<>/]*>")
          && !baris.matches("(?i).*<(br|img|input|meta|link|hr|!doctype)[^<>]*>");
      String isi = dasar + (buka || tag ? "  " : "");
      boolean apit = (akhir == '{' && depan == '}') || (akhir == '(' && depan == ')')
          || (akhir == '[' && depan == ']') || (tag && t.startsWith("</", p + 1));
      if (isi.length() > 0 || apit) taruh(s, p + 1, isi + (apit ? "\n" + dasar : ""), p + 1 + isi.length());
      return;
    }

    if ((c == '}' || c == ')' || c == ']' || c == '"' || c == '\'' || c == '`') && depan == c) {
      abaikan = true;
      s.delete(p + 1, p + 2);
      abaikan = false;
      ed.setSelection(p + 1);
      return;
    }

    if (c == '}' && p - ls >= 2 && t.substring(ls, p).trim().isEmpty()) {
      abaikan = true;
      s.delete(p - 2, p);
      abaikan = false;
      ed.setSelection(p - 1);
      return;
    }

    boolean longgar = Character.isWhitespace(depan) || ")]}<;,".indexOf(depan) >= 0;
    if (longgar && (c == '{' || c == '(' || c == '[')) {
      taruh(s, p + 1, c == '{' ? "}" : c == '(' ? ")" : "]", p + 1);
      return;
    }
    if (longgar && (c == '"' || c == '\'' || c == '`') && !Character.isLetterOrDigit(belakang) && belakang != c) {
      taruh(s, p + 1, String.valueOf(c), p + 1);
      return;
    }

    if (c == '>' && webkah()) {
      int lt = t.lastIndexOf('<', p);
      if (lt < 0) return;
      java.util.regex.Matcher m = java.util.regex.Pattern
          .compile("<([A-Za-z][A-Za-z0-9-]*)(\\s[^<>]*)?>").matcher(t.substring(lt, p + 1));
      if (!m.matches() || t.charAt(p - 1) == '/') return;
      String n = m.group(1);
      if (n.matches("(?i)area|base|br|col|embed|hr|img|input|link|meta|source|track|wbr")) return;
      taruh(s, p + 1, "</" + n + ">", p + 1);
    }
  }

  String awalan() {
    int k = ed.getSelectionStart();
    if (k <= 0 || k != ed.getSelectionEnd()) return "";
    Editable s = ed.getText();
    if (s.charAt(k - 1) == '!' && (k == 1 || Character.isWhitespace(s.charAt(k - 2)))) return "!";
    int a = k;
    while (a > 0 && (Character.isLetterOrDigit(s.charAt(a - 1)) || s.charAt(a - 1) == '_')) a--;
    return s.subSequence(a, k).toString();
  }

  static final String kataPy = "False None True and as assert async await break class continue def del elif else except finally for from global if import in is lambda nonlocal not or pass raise return try while with yield abs all any bool bytes chr dict dir enumerate filter float format input int isinstance iter len list map max min next object open ord pow print range repr reversed round set sorted str sum super tuple type zip self __init__ __name__ __main__ append extend insert remove split join strip replace startswith endswith items keys values datetime json math os random re subprocess sys time requests Exception ValueError TypeError KeyError IndexError";
  static final String kataJs = "async await break case catch class const continue debugger default delete do else export extends false finally for function if import in instanceof let new null return super switch this throw true try typeof undefined var while yield Array Boolean Date JSON Map Math Number Object Promise RegExp Set String console log error warn document window getElementById querySelector querySelectorAll createElement appendChild addEventListener innerHTML textContent classList setAttribute setTimeout setInterval fetch then localStorage push pop shift slice splice map filter reduce forEach includes indexOf join split length parseInt parseFloat stringify parse";
  static final String kataJava = "abstract boolean break byte case catch char class continue default do double else enum extends final finally float for if implements import instanceof int interface long new null package private protected public return short static super switch this throw throws try void volatile while true false String System out println Math Integer List ArrayList Map HashMap Override Exception Activity Context Intent Bundle View TextView Button LinearLayout Toast Log synchronized transient native assert Object StringBuilder Character Long Float Double Boolean Arrays Collections Thread Runnable Handler Looper IOException RuntimeException Throwable File InputStream OutputStream length equals contains indexOf substring split trim replace append toString valueOf parseInt parseFloat size add get put remove clear isEmpty containsKey Canvas Paint Bitmap BitmapFactory Rect RectF Path Color Matrix MotionEvent KeyEvent Window WindowManager Dialog AlertDialog SharedPreferences AssetManager MediaPlayer SoundPool AudioTrack drawBitmap drawRect drawText drawCircle drawLine drawPath setColor setAlpha setStyle setTextSize measureText getWidth getHeight invalidate postInvalidate onCreate onPause onResume onDestroy onDraw onTouchEvent getContext getAssets getResources getActionMasked getX getY setContentView findViewById setOnClickListener addView setText decodeStream createBitmap release start stop pause sout fori foreach ifelse trycatch logd";
  static final String kataWeb = "html head body title meta link style script div span p a img ul ol li table thead tbody tr td th form input button label select option textarea header footer nav main section article aside video audio source canvas iframe br hr strong em small class id href src alt type value name placeholder width height rel content charset viewport onclick onchange oninput color background margin padding border border-radius font-size font-family font-weight text-align text-decoration display flex grid position absolute relative fixed top left right bottom justify-content align-items flex-direction gap overflow opacity transition transform animation box-shadow cursor pointer z-index max-width min-height center solid none block inline-block";

  void saran() {
    if (saranSv == null) return;
    saranIsi.removeAllViews();
    hantu = "";
    String a = awalan();
    LinkedHashSet<String> hasil = new LinkedHashSet<>();
    if (a.equals("!")) {
      if (webkah()) hasil.add("! HTML");
    } else if (a.length() > 0) {
      String e = ekst();
      String kata = e.equals("py") ? kataPy : e.equals("java") ? kataJava
          : e.equals("js") ? kataJs : kataWeb + " " + kataJs;
      for (String w : kata.split(" "))
        if (w.startsWith(a) && !w.equals(a)) hasil.add(w);
      if (ed.length() < 200000) {
        final CharSequence tx = ed.getText();
        java.util.regex.Matcher m = POLA_KATA.matcher(tx);
        char c0 = a.charAt(0);
        while (m.find() && hasil.size() < 40) {
          if (tx.charAt(m.start()) != c0) continue;
          String g = m.group();
          if (g.startsWith(a) && !g.equals(a)) hasil.add(g);
        }
      }
    }
    int pos = ed.getSelectionStart();
    Editable isi = ed.getText();
    int u = pos;
    while (u >= 0 && u < isi.length() && (isi.charAt(u) == ' ' || isi.charAt(u) == '\t')) u++;
    boolean ujung = pos >= 0 && (u >= isi.length() || isi.charAt(u) == '\n');
    if (ujung && pos == ed.getSelectionEnd() && a.length() > 0 && !a.equals("!") && !hasil.isEmpty()) {
      String top = hasil.iterator().next();
      hantu = top.substring(a.length());
      hantuPos = pos;
      hasil.remove(top);
    }
    for (final String w : hasil) {
      if (saranIsi.getChildCount() >= 40) break;
      TextView t = kunci(w, v -> pakaiSaran(w));
      t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
      t.setPadding(dp(12), dp(8), dp(12), dp(8));
      saranIsi.addView(t);
    }
    ed.invalidate();
    if (hasil.isEmpty() && hantu.length() > 0) {
      if (popSaran != null) popSaran.dismiss();
    } else munculSaran(hasil.size());
  }

  PopupWindow popSaran;
  String hantu = "";
  int hantuPos = -1;
  final android.graphics.Paint pHantu = new android.graphics.Paint();

  void gambarHantu(android.graphics.Canvas c) {
    if (hantu.length() == 0 || ed == null) return;
    int a = ed.getSelectionStart();
    if (a != hantuPos || a != ed.getSelectionEnd()) return;
    Layout l = ed.getLayout();
    if (l == null) return;
    pHantu.set(ed.getPaint());
    pHantu.setColor(0x66FFFFFF);
    float x = ed.getCompoundPaddingLeft() + l.getPrimaryHorizontal(a);
    float y = ed.getExtendedPaddingTop() + l.getLineBaseline(l.getLineForOffset(a));
    c.drawText(hantu, x, y, pHantu);
  }

  boolean terimaHantu() {
    int a = ed.getSelectionStart();
    if (hantu.length() == 0 || a != hantuPos || a != ed.getSelectionEnd()) return false;
    pakaiSaran(awalan() + hantu);
    return true;
  }

  void tutupSaran() {
    hantu = "";
    if (ed != null) ed.invalidate();
    if (popSaran != null) popSaran.dismiss();
  }

  void munculSaran(int n) {
    Layout l = ed.getLayout();
    int k = ed.getSelectionStart();
    if (n == 0 || l == null || k < 0 || !ed.isShown()) { tutupSaran(); return; }
    if (popSaran == null) {
      ScrollView g = new ScrollView(this);
      g.addView(saranIsi);
      popSaran = new PopupWindow(g, dp(240), dp(40));
      popSaran.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(HDR));
      popSaran.setOutsideTouchable(true);
      popSaran.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);
      popSaran.setElevation(dp(8));
    }
    int kosong = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
    saranIsi.measure(kosong, kosong);
    int tinggi = Math.min(saranIsi.getMeasuredHeight(), dp(260));
    int[] e = new int[2], v = new int[2];
    ed.getLocationInWindow(e);
    sv.getLocationInWindow(v);
    int baris = l.getLineForOffset(k);
    int x = e[0] + ed.getTotalPaddingLeft() + (int) l.getPrimaryHorizontal(k) - ed.getScrollX();
    int y = e[1] + ed.getTotalPaddingTop() + l.getLineBottom(baris);
    if (y + tinggi > v[1] + sv.getHeight()) y -= tinggi + l.getLineBottom(baris) - l.getLineTop(baris);
    x = Math.max(0, Math.min(x, sv.getWidth() - dp(240)));
    if (popSaran.isShowing()) popSaran.update(x, y, dp(240), tinggi);
    else {
      popSaran.setHeight(tinggi);
      popSaran.showAtLocation(ed, Gravity.NO_GRAVITY, x, y);
    }
  }

  static String potongan(String w) {
    switch (w) {
      case "sout": return "System.out.println(~);";
      case "fori": return "for (int i = 0; i < ~; i++) {\n    \n}";
      case "foreach": return "for (~ : ) {\n    \n}";
      case "ifelse": return "if (~) {\n    \n} else {\n    \n}";
      case "trycatch": return "try {\n    ~\n} catch (Exception e) {\n    \n}";
      case "logd": return "android.util.Log.d(\"app\", ~);";
      default: return null;
    }
  }

  void pakaiSaran(String w) {
    String a = awalan();
    int k = ed.getSelectionStart();
    if (a.equals("!") && w.equals("! HTML")) {
      String atas = "<!DOCTYPE html>\n<html>\n<head>\n  <meta charset=\"utf-8\">\n"
          + "  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n"
          + "  <title>Dokumen</title>\n</head>\n<body>\n  ";
      ed.getText().replace(k - 1, k, atas + "\n</body>\n</html>\n");
      ed.setSelection(k - 1 + atas.length());
    } else if (a.length() > 0 && ekst().equals("java") && potongan(w) != null) {
      String t = ed.getText().toString();
      int awal = t.lastIndexOf('\n', k - 1) + 1, j = awal;
      while (j < k && (t.charAt(j) == ' ' || t.charAt(j) == '\t')) j++;
      String isi = potongan(w).replace("\n", "\n" + t.substring(awal, j));
      int c = isi.indexOf('~');
      ed.getText().replace(k - a.length(), k, isi.replace("~", ""));
      ed.setSelection(k - a.length() + c);
    } else if (a.length() > 0 && w.startsWith(a)) {
      ed.getText().replace(k - a.length(), k, w);
      ed.setSelection(k - a.length() + w.length());
    }
    tutupSaran();
  }

  void oto(Editable s, int p) {
    String t = s.toString();
    int ls = p == 0 ? 0 : t.lastIndexOf('\n', p - 1) + 1;
    int e = ls;
    while (e < p && (t.charAt(e) == ' ' || t.charAt(e) == '\t')) e++;
    StringBuilder sb = new StringBuilder(t.substring(ls, e));
    int k = p - 1;
    while (k >= ls && (t.charAt(k) == ' ' || t.charAt(k) == '\t')) k--;
    if (k >= ls) {
      char c = t.charAt(k);
      if (c == '{' || c == '(' || c == '[' || c == ':') sb.append("  ");
    }
    if (sb.length() == 0) return;
    abaikan = true;
    s.insert(p + 1, sb);
    abaikan = false;
    ed.setSelection(p + 1 + sb.length());
  }

  void sisip(String s) {
    EditText t = ed;
    if (s.equals("TAB")) {
      if (terimaHantu()) return;
      s = "  ";
    }
    int a = Math.max(Math.min(t.getSelectionStart(), t.getSelectionEnd()), 0);
    int b = Math.max(Math.max(t.getSelectionStart(), t.getSelectionEnd()), 0);
    t.getText().replace(a, b, s);
    t.setSelection(a + s.length());
  }

  void salin(boolean potong) {
    int a = Math.min(ed.getSelectionStart(), ed.getSelectionEnd());
    int b = Math.max(ed.getSelectionStart(), ed.getSelectionEnd());
    if (a < 0 || a == b) { toast("Tidak ada seleksi"); return; }
    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
    cm.setPrimaryClip(ClipData.newPlainText("kode", ed.getText().subSequence(a, b)));
    if (potong) ed.getText().delete(a, b);
  }

  void tempel() {
    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
    ClipData c = cm.getPrimaryClip();
    if (c == null || c.getItemCount() == 0) return;
    CharSequence t = c.getItemAt(0).coerceToText(this);
    if (t != null) sisip(t.toString());
  }

  void aksiCtrl(char c) {
    switch (Character.toLowerCase(c)) {
      case 'a': ed.setSelection(0, ed.length()); break;
      case 'c': salin(false); break;
      case 'x': salin(true); break;
      case 'v': tempel(); break;
      case 'z': urung(); break;
      case 'y': ulang(); break;
      case 's': simpan(null); break;
      case 'f': tampilCari(true); break;
      default: break;
    }
  }

  void lihat(int pos) {
    Layout l = ed.getLayout();
    if (l == null) return;
    pos = Math.max(0, Math.min(pos, ed.length()));
    int ln = l.getLineForOffset(pos);
    int x = (int) l.getPrimaryHorizontal(pos) + ed.getPaddingLeft();
    int top = l.getLineTop(ln) + ed.getPaddingTop();
    int bot = l.getLineBottom(ln) + ed.getPaddingTop();
    ed.requestRectangleOnScreen(new Rect(x, top, x + 2, bot));
  }

  void geser(int k) {
    if (inTerm) return;
    Layout l = ed.getLayout();
    if (l == null) return;
    Editable t = ed.getText();
    int pos = Selection.getSelectionEnd(t);
    if (pos < 0) pos = 0;
    int ln = l.getLineForOffset(pos);
    int n = pos;
    switch (k) {
      case 0: n = pos - 1; break;
      case 1: n = pos + 1; break;
      case 2: case 3: case 6: case 7: {
        int d = k == 2 ? -1 : k == 3 ? 1 : k == 6 ? -15 : 15;
        int tl = Math.max(0, Math.min(l.getLineCount() - 1, ln + d));
        n = l.getOffsetForHorizontal(tl, l.getPrimaryHorizontal(pos));
        break;
      }
      case 4: n = l.getLineStart(ln); break;
      case 5:
        n = l.getLineEnd(ln);
        if (n > l.getLineStart(ln) && n > 0 && t.charAt(n - 1) == '\n') n--;
        break;
      default: break;
    }
    n = Math.max(0, Math.min(t.length(), n));
    if (shift) Selection.extendSelection(t, n); else Selection.setSelection(t, n);
    lihat(n);
  }

  void tampilCari(boolean on) {
    cari.setVisibility(on ? View.VISIBLE : View.GONE);
    if (on) {
      fq.requestFocus();
      InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
      im.showSoftInput(fq, 0);
    } else {
      hapusMatch();
      ed.requestFocus();
    }
  }

  void hapusMatch() {
    Editable e = ed.getText();
    for (BackgroundColorSpan s : e.getSpans(0, e.length(), BackgroundColorSpan.class)) e.removeSpan(s);
    mS = -1;
    mE = -1;
  }

  int idx(String t, String q, int from, boolean maju) {
    int n = t.length(), m = q.length();
    if (maju) {
      for (int i = Math.max(from, 0); i + m <= n; i++) if (t.regionMatches(true, i, q, 0, m)) return i;
    } else {
      for (int i = Math.min(from, n - m); i >= 0; i--) if (t.regionMatches(true, i, q, 0, m)) return i;
    }
    return -1;
  }

  void temu(boolean maju) {
    String q = fq.getText().toString();
    if (q.isEmpty()) return;
    String t = ed.getText().toString();
    int i;
    if (maju) {
      i = idx(t, q, mE >= 0 ? mE : ed.getSelectionEnd(), true);
      if (i < 0) i = idx(t, q, 0, true);
    } else {
      i = idx(t, q, (mS >= 0 ? mS : ed.getSelectionStart()) - 1, false);
      if (i < 0) i = idx(t, q, t.length(), false);
    }
    hapusMatch();
    if (i < 0) { toast("Tidak ketemu"); return; }
    mS = i;
    mE = i + q.length();
    ed.getText().setSpan(new BackgroundColorSpan(0xFF6B5A12), mS, mE, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    ed.setSelection(mE);
    lihat(mS);
  }

  void gantiSatu() {
    String q = fq.getText().toString();
    if (q.isEmpty()) return;
    if (mS < 0) { temu(true); return; }
    Editable e = ed.getText();
    if (mE <= e.length() && e.subSequence(mS, mE).toString().equalsIgnoreCase(q)) {
      int s = mS;
      String r = fr.getText().toString();
      hapusMatch();
      e.replace(s, s + q.length(), r);
      ed.setSelection(s + r.length());
    }
    temu(true);
  }

  void gantiSemua() {
    String q = fq.getText().toString();
    if (q.isEmpty()) return;
    String t = ed.getText().toString(), r = fr.getText().toString();
    StringBuilder sb = new StringBuilder();
    int i = 0, n = 0, m = q.length();
    while (true) {
      int j = idx(t, q, i, true);
      if (j < 0) break;
      sb.append(t, i, j).append(r);
      i = j + m;
      n++;
    }
    if (n == 0) { toast("Tidak ketemu"); return; }
    sb.append(t, i, t.length());
    tulisIsi(sb.toString());
    toast(n + " diganti");
  }

  static final java.util.regex.Pattern POLA_KATA = java.util.regex.Pattern.compile("[A-Za-z_][A-Za-z0-9_]{2,}");

  void hitungBaris() {
    Editable s = ed.getText();
    int n = 1;
    for (int i = 0, z = s.length(); i < z; i++) if (s.charAt(i) == '\n') n++;
    if (n == baris) return;
    baris = n;
    StringBuilder sb = new StringBuilder();
    for (int i = 1; i <= n; i++) {
      if (i > 1) sb.append('\n');
      sb.append(i);
    }
    gutter.setText(sb);
  }

  void aturBahasa(String f) {
    ed.setTypeface(Typeface.createFromAsset(getAssets(), "mono.ttf"));
    String e = f.contains(".") ? f.substring(f.lastIndexOf('.') + 1).toLowerCase() : "";
    String kom = "//[^\\n]*|/\\*[\\s\\S]*?\\*/";
    String k;
    switch (e) {
      case "java":
        k = "abstract|boolean|break|byte|case|catch|char|class|continue|default|do|double|else|enum|extends|final|finally|float|for|if|implements|import|instanceof|int|interface|long|new|null|package|private|protected|public|return|short|static|super|switch|this|throw|throws|try|void|while|true|false";
        break;
      case "js": case "mjs": case "ts": case "jsx": case "tsx":
        k = "var|let|const|function|return|if|else|for|while|do|switch|case|break|continue|new|this|class|extends|import|export|from|default|async|await|try|catch|finally|throw|typeof|null|undefined|true|false";
        break;
      case "py":
        kom = "#[^\\n]*";
        k = "def|class|return|if|elif|else|for|while|in|not|and|or|is|import|from|as|try|except|finally|with|lambda|pass|break|continue|None|True|False|yield|raise";
        break;
      case "sh": case "bash":
        kom = "#[^\\n]*";
        k = "if|then|else|elif|fi|for|while|do|done|case|esac|function|echo|export|cd|return|in|exit";
        break;
      case "c": case "cpp": case "cc": case "h": case "hpp":
        k = "int|char|float|double|void|long|short|unsigned|signed|const|static|struct|enum|union|typedef|if|else|for|while|do|switch|case|break|continue|return|sizeof|include|define|class|public|private|protected|new|delete|namespace|using|template|true|false|NULL|nullptr";
        break;
      case "go":
        k = "func|package|import|var|const|type|struct|interface|return|if|else|for|range|switch|case|break|continue|go|defer|map|chan|nil|true|false";
        break;
      case "lua":
        kom = "--[^\\n]*";
        k = "function|local|end|if|then|else|elseif|for|while|do|repeat|until|return|nil|true|false|and|or|not|in|break";
        break;
      case "html": case "htm": case "css":
        kom = "<!--[\\s\\S]*?-->|/\\*[\\s\\S]*?\\*/";
        k = "DOCTYPE|html|head|body|meta|title|style|script|div|span|p|h1|h2|h3|a|img|button|input|canvas|ul|li|table|tr|td|let|const|var|function|return|if|else|for|while|background|color|margin|padding|border|width|height|display";
        break;
      case "json":
        kom = "(?!)";
        k = "true|false|null";
        break;
      default:
        pola = null;
        return;
    }
    pola = Pattern.compile("(" + kom + ")|(" + STRPOLA + ")|(\\b\\d+(?:\\.\\d+)?\\b)|(\\b(?:" + k + ")\\b)");
  }

  static final Pattern POLA_WEB = Pattern.compile(
      "(<!--[\\s\\S]*?-->|/\\*[\\s\\S]*?\\*/|(?<!:)//[^\\n]*)"
      + "|(\"[^\"\\n]*\"|'[^'\\n]*')"
      + "|((?<=</?)!?[a-zA-Z][\\w-]*)"
      + "|(\\b[a-zA-Z-]+(?==[\"']))"
      + "|(\\b[a-z-]+(?=\\s*:[^\\n{]*;))"
      + "|(\\b(?:let|const|var|function|return|if|else|for|while|new)\\b)"
      + "|(\\b\\w+(?=\\())"
      + "|(#[0-9a-fA-F]{3,8}\\b|\\b\\d+(?:px|%)?)");

  void terapkanWarna(Editable e, int a, int b, ArrayList<int[]> baru) {
    java.util.HashMap<Long, ForegroundColorSpan> peta = new java.util.HashMap<>();
    for (ForegroundColorSpan sp : e.getSpans(a, b, ForegroundColorSpan.class)) {
      long k = ((long) e.getSpanStart(sp) << 32) | e.getSpanEnd(sp);
      if (peta.containsKey(k)) e.removeSpan(sp);
      else peta.put(k, sp);
    }
    for (int[] w : baru) {
      long k = ((long) w[0] << 32) | w[1];
      ForegroundColorSpan sp = peta.get(k);
      if (sp != null && sp.getForegroundColor() == w[2]) { peta.remove(k); continue; }
      e.setSpan(new ForegroundColorSpan(w[2]), w[0], w[1], Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
    for (ForegroundColorSpan sp : peta.values()) e.removeSpan(sp);
  }

  int sorotUlang;

  int[] jendela(Editable e) {
    int n = e.length();
    if (n <= 20000) return new int[] {0, n};
    Layout l = ed.getLayout();
    if (l == null || l.getText() != e || sv.getHeight() == 0) {
      if (sorotUlang++ < 3) h.postDelayed(tunda, 250);
      return new int[] {0, Math.min(n, 20000)};
    }
    sorotUlang = 0;
    int atas = Math.max(0, sv.getScrollY());
    int a = l.getLineForVertical(atas), b = l.getLineForVertical(atas + sv.getHeight());
    int awal = l.getLineStart(l.getLineForOffset(Math.max(0, l.getLineStart(a) - 3000)));
    int akhir = Math.min(n, l.getLineEnd(Math.min(b, l.getLineCount() - 1)) + 3000);
    return new int[] {awal, akhir};
  }

  void sorot() {
    Editable e = ed.getText();
    int[] jd = jendela(e);
    ArrayList<int[]> baru = new ArrayList<>();
    String nama = docs.isEmpty() || aktif().path == null ? "" : aktif().path.toLowerCase();
    if (nama.matches(".*\\.(html?|css)") || e.toString().trim().startsWith("<")) {
      Matcher w = POLA_WEB.matcher(e);
      w.useTransparentBounds(true).useAnchoringBounds(false).region(jd[0], jd[1]);
      int[] warna = {0xFF5C6370, 0xFF98C379, 0xFFE06C75, 0xFFD19A66, 0xFF56B6C2, 0xFFC678DD, 0xFF61AFEF, 0xFFD19A66};
      while (w.find())
        for (int i = 1; i <= warna.length; i++)
          if (w.start(i) >= 0) {
            baru.add(new int[] {w.start(), w.end(), warna[i - 1]});
            break;
          }
      terapkanWarna(e, jd[0], jd[1], baru);
      return;
    }
    if (pola == null) { terapkanWarna(e, jd[0], jd[1], baru); return; }
    Matcher m = pola.matcher(e);
    m.useTransparentBounds(true).useAnchoringBounds(false).region(jd[0], jd[1]);
    while (m.find()) {
      int w = m.start(1) >= 0 ? C_KOM : m.start(2) >= 0 ? C_STR : m.start(3) >= 0 ? C_ANG : C_KATA;
      baru.add(new int[] {m.start(), m.end(), w});
    }
    terapkanWarna(e, jd[0], jd[1], baru);
  }

  float tarikX, tarikY;
  boolean tarikSiap, tarikJalan;
  TextView ikonMuat;

  @Override
  public boolean dispatchTouchEvent(android.view.MotionEvent e) {
    int a = e.getActionMasked();
    if (a == android.view.MotionEvent.ACTION_DOWN) {
      int[] l = new int[2];
      judul.getLocationOnScreen(l);
      tarikSiap = !inTerm && judul.isShown() && e.getRawY() < l[1] + dp(70);
      tarikJalan = false;
      tarikX = e.getRawX();
      tarikY = e.getRawY();
    } else if (tarikSiap) {
      float dx = Math.abs(e.getRawX() - tarikX), dy = e.getRawY() - tarikY;
      if (a == android.view.MotionEvent.ACTION_MOVE) {
        if (!tarikJalan && dy > dp(24) && dy > dx * 2) {
          tarikJalan = true;
          android.view.MotionEvent batal = android.view.MotionEvent.obtain(e);
          batal.setAction(android.view.MotionEvent.ACTION_CANCEL);
          super.dispatchTouchEvent(batal);
          batal.recycle();
        }
        if (tarikJalan) {
          tampilIkonMuat(dy);
          return true;
        }
      } else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
        tarikSiap = false;
        if (tarikJalan) {
          ikonMuat.setVisibility(View.GONE);
          if (a == android.view.MotionEvent.ACTION_UP && dy > dp(100)) muatUlang();
          return true;
        }
      }
    }
    return super.dispatchTouchEvent(e);
  }

  void tampilIkonMuat(float dy) {
    if (ikonMuat == null) {
      ikonMuat = new TextView(this);
      ikonMuat.setText("\u21BB");
      ikonMuat.setTextSize(24);
      ikonMuat.setGravity(Gravity.CENTER);
      android.graphics.drawable.GradientDrawable bulat = new android.graphics.drawable.GradientDrawable();
      bulat.setShape(android.graphics.drawable.GradientDrawable.OVAL);
      bulat.setColor(HDR);
      ikonMuat.setBackground(bulat);
      ikonMuat.setElevation(dp(8));
      addContentView(ikonMuat, new android.widget.FrameLayout.LayoutParams(dp(44), dp(44),
          Gravity.TOP | Gravity.CENTER_HORIZONTAL));
    }
    ikonMuat.setVisibility(View.VISIBLE);
    ikonMuat.setTextColor(dy > dp(100) ? 0xFFFFFFFF : DIM);
    ikonMuat.setTranslationY(Math.max(0, Math.min(dy, dp(130))));
    ikonMuat.setRotation(dy);
  }

  void muatUlang() {
    komit();
    sinkron();
    final Doc d = aktif();
    if (d.path == null) {
      toast("Belum disimpan");
      return;
    }
    if (!d.dirty) {
      bacaUlang(d);
      return;
    }
    new android.app.AlertDialog.Builder(this)
        .setMessage("Buang perubahan yang belum disimpan?")
        .setPositiveButton("Muat ulang", (x, w) -> bacaUlang(d))
        .setNegativeButton("Batal", null)
        .show();
  }

  void bacaUlang(Doc d) {
    String t = baca(new java.io.File(d.path));
    if (t == null) return;
    d.text = t;
    d.mt = new File(d.path).lastModified();
    d.dirty = false;
    d.undo.clear();
    d.redo.clear();
    tampil(docs.indexOf(d));
    toast("Dimuat ulang");
  }

  void header() {
    if (inTerm) {
      judul.setText("Terminal");
      if (pensil != null) { pensil.setVisibility(View.GONE); tbUrung.setVisibility(View.GONE); tbUlang.setVisibility(View.GONE); }
      sub.setText(term.linux ? "ubuntu (proot)" : term.debian ? "debian (proot)" : "sh");
      return;
    }
    Doc d = aktif();
    judul.setText(nama(d) + (d.dirty ? " *" : ""));
    if (pensil != null) { pensil.setVisibility(View.VISIBLE); tbUrung.setVisibility(View.VISIBLE); tbUlang.setVisibility(View.VISIBLE); }
    sub.setText(d.path == null ? "belum disimpan" : d.path);
  }

  View item(String t, boolean on, View.OnClickListener bk, View.OnClickListener tp) {
    LinearLayout w = new LinearLayout(this);
    w.setOrientation(LinearLayout.VERTICAL);
    LinearLayout r = new LinearLayout(this);
    r.setGravity(Gravity.CENTER_VERTICAL);
    TextView a = teks(t, 13, on ? 0xFFFFFFFF : DIM, bk);
    a.setSingleLine(true);
    a.setPadding(dp(12), 0, dp(4), 0);
    TextView x = teks("\u00D7", 18, DIM, tp);
    x.setPadding(dp(6), 0, dp(10), 0);
    r.addView(a, new LinearLayout.LayoutParams(WC, MP));
    r.addView(x, new LinearLayout.LayoutParams(WC, MP));
    View g = new View(this);
    g.setBackgroundColor(on ? ACC : 0);
    w.addView(r, new LinearLayout.LayoutParams(WC, 0, 1f));
    w.addView(g, new LinearLayout.LayoutParams(MP, dp(2)));
    return w;
  }

  TextView label(View v) {
    if (v instanceof TextView) return (TextView) v;
    if (v instanceof android.view.ViewGroup) {
      android.view.ViewGroup g = (android.view.ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) {
        TextView t = label(g.getChildAt(i));
        if (t != null) return t;
      }
    }
    return null;
  }

  View ikon(View v, String n) {
    TextView t = label(v);
    if (t == null) return v;
    String x = n.substring(n.lastIndexOf('.') + 1).toLowerCase();
    String h = "\u2261";
    int w = 0xFF64748B;
    switch (x) {
      case "term": h = ">_"; w = 0xFF16A34A; break;
      case "py": h = "PY"; w = 0xFF3776AB; break;
      case "java": h = "JV"; w = 0xFFE76F00; break;
      case "js": h = "JS"; w = 0xFFF7DF1E; break;
      case "ts": h = "TS"; w = 0xFF3178C6; break;
      case "html": case "htm": h = "<>"; w = 0xFFE34F26; break;
      case "css": h = "#"; w = 0xFF7C3AED; break;
      case "go": h = "GO"; w = 0xFF00ADD8; break;
      case "c": h = "C"; w = 0xFF5C6BC0; break;
      case "cpp": h = "C+"; w = 0xFF00599C; break;
      case "sh": h = "$"; w = 0xFF4B5563; break;
      case "json": h = "{}"; w = 0xFFCA8A04; break;
      case "lua": h = "LU"; w = 0xFF1E3A8A; break;
    }
    float dp = getResources().getDisplayMetrics().density;
    int u = (int) (18 * dp);
    android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(u, u, android.graphics.Bitmap.Config.ARGB_8888);
    android.graphics.Canvas cv = new android.graphics.Canvas(b);
    android.graphics.Paint q = new android.graphics.Paint(1);
    q.setColor(w);
    cv.drawRoundRect(new android.graphics.RectF(0, 0, u, u), 4 * dp, 4 * dp, q);
    q.setColor(x.equals("js") ? 0xFF000000 : 0xFFFFFFFF);
    q.setTextSize(10 * dp);
    q.setFakeBoldText(true);
    q.setTextAlign(android.graphics.Paint.Align.CENTER);
    cv.drawText(h, u / 2f, u / 2f - (q.ascent() + q.descent()) / 2, q);
    t.setCompoundDrawablesWithIntrinsicBounds(new android.graphics.drawable.BitmapDrawable(getResources(), b), null, null, null);
    t.setCompoundDrawablePadding((int) (6 * dp));
    return v;
  }

  void tab() {
    tabs.removeAllViews();
    if (termOpen) {
      for (int i = 0; i < terms.size(); i++) {
        final Term tt = terms.get(i);
        tabs.addView(ikon(item("Terminal " + (i + 1), inTerm && tt == term, v -> pilihTerm(tt), v -> tutupTermX(tt)), "x.term"));
      }
    }
    for (int i = 0; i < docs.size(); i++) {
      final int ix = i;
      Doc d = docs.get(i);
      tabs.addView(ikon(item(nama(d) + (d.dirty ? " *" : ""), !inTerm && i == cur, v -> pilih(ix), v -> tutup(ix)), nama(d)));
    }
    header();
  }

  void tampil(int i) {
    cur = i;
    inTerm = false;
    Doc d = docs.get(i);
    sv.setVisibility(View.VISIBLE);
    for (Term tz : terms) tz.panel.setVisibility(View.GONE);
    bar(true);
    muatan = true;
    ed.setText(d.text);
    muatan = false;
    aturBahasa(d.path == null ? "" : d.path);
    sorot();
    hitungBaris();
    mS = -1;
    mE = -1;
    ed.setSelection(Math.min(Math.max(d.sel, 0), ed.length()));
    tab();
    ed.requestFocus();
  }

  void pilih(int i) {
    komit();
    sinkron();
    tampil(i);
  }

  void baru() {
    komit();
    sinkron();
    docs.add(dokBaru());
    tampil(docs.size() - 1);
  }

  void tutup(final int i) {
    komit();
    sinkron();
    final Doc d = docs.get(i);
    if (!d.dirty) { hapus(i); return; }
    new AlertDialog.Builder(this).setTitle(nama(d) + " belum disimpan")
        .setPositiveButton("Simpan", (x, w) -> {
          pilih(i);
          simpan(() -> hapus(docs.indexOf(d)));
        })
        .setNegativeButton("Buang", (x, w) -> hapus(i))
        .setNeutralButton("Batal", null).show();
  }

  void hapus(int i) {
    if (i < 0 || i >= docs.size()) return;
    boolean wasTerm = inTerm;
    boolean aktifHapus = i == cur;
    docs.remove(i);
    if (docs.isEmpty()) {
      docs.add(dokBaru());
      cur = 0;
    } else if (i < cur) {
      cur--;
    } else if (aktifHapus && cur >= docs.size()) {
      cur = docs.size() - 1;
    }
    tampil(cur);
    if (wasTerm && termOpen) bukaTerm();
  }

  int sbAwal;
  java.util.HashMap<View, android.graphics.drawable.Drawable> asli = new java.util.HashMap<>();
  int nvAwal;
  void hitam(View v) {
    android.graphics.drawable.Drawable d = v.getBackground();
    if (d instanceof android.graphics.drawable.ColorDrawable) {
      int c = ((android.graphics.drawable.ColorDrawable) d).getColor();
      int r = c >> 16 & 255, b = c & 255;
      if (b > r && b < 128) {
        asli.put(v, d);
        v.setBackground(new android.graphics.drawable.ColorDrawable(0xFF000000));
      }
    }
    if (v instanceof android.view.ViewGroup) {
      android.view.ViewGroup g = (android.view.ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) hitam(g.getChildAt(i));
    }
  }

  void bar(boolean on) {
    if (nvAwal == 0) nvAwal = getWindow().getNavigationBarColor();
    View akar = getWindow().getDecorView();
    if (on) {
      for (View v : asli.keySet()) v.setBackground(asli.get(v));
      asli.clear();
    }
    if (sbAwal == 0) sbAwal = getWindow().getStatusBarColor();
    int v = on ? View.VISIBLE : View.GONE;
    tutupSaran();
    if (barK1 != null) barK1.setVisibility(v);
    if (barK2 != null) barK2.setVisibility(v);
  }

  final java.util.ArrayList<Term> terms = new java.util.ArrayList<>();
  int termSeq;

  void termBaru() {
    Term t = new Term();
    terms.add(t);
    ((android.view.ViewGroup) term.panel.getParent()).addView(t.panel, new FrameLayout.LayoutParams(MP, MP));
    pilihTerm(t);
  }

  void pilihTerm(Term t) {
    for (Term tz : terms) tz.panel.setVisibility(View.GONE);
    term = t;
    bukaTerm();
  }

  void tutupTermX(Term tt) {
    if (terms.size() <= 1) { tutupTerm(); return; }
    int i = terms.indexOf(tt);
    tt.destroy();
    ((android.view.ViewGroup) tt.panel.getParent()).removeView(tt.panel);
    terms.remove(tt);
    if (tt == term) {
      term = terms.get(Math.max(0, i - 1));
      if (inTerm) { pilihTerm(term); return; }
    }
    tab();
  }

  void bukaTerm() {
    komit();
    sinkron();
    termOpen = true;
    inTerm = true;
    sv.setVisibility(View.GONE);
    term.panel.setVisibility(View.VISIBLE);
    if (term.pr == null) term.mulai();
    tab();
    bar(false);
    term.view.requestFocus();
  }

  void tutupTerm() {
    term.destroy();
    term.clear();
    termOpen = false;
    if (inTerm) tampil(cur); else tab();
  }

  String baca(File f) {
    try {
      if (f.length() > 1500000) { toast("File terlalu besar"); return null; }
      try (FileInputStream in = new FileInputStream(f)) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) != -1) o.write(b, 0, n);
        return o.toString("UTF-8");
      }
    } catch (Exception e) {
      toast("Gagal: " + e.getMessage());
      return null;
    }
  }

  void buka(File f) {
    String p = f.getAbsolutePath();
    komit();
    sinkron();
    for (int i = 0; i < docs.size(); i++) {
      if (p.equals(docs.get(i).path)) { tampil(i); return; }
    }
    String t = baca(f);
    if (t == null) return;
    Doc d = new Doc();
    d.path = p;
    d.text = t;
    d.mt = f.lastModified();
    Doc a = aktif();
    if (docs.size() == 1 && a.path == null && !a.dirty && a.text.isEmpty()) {
      docs.set(0, d);
      tampil(0);
    } else {
      docs.add(d);
      tampil(docs.size() - 1);
    }
  }

  boolean tulis(Doc d, String p) {
    try (FileOutputStream o = new FileOutputStream(p)) {
      o.write(d.text.getBytes("UTF-8"));
    } catch (Exception e) {
      toast("Gagal: " + e.getMessage());
      return false;
    }
    d.path = p;
    d.mt = new File(p).lastModified();
    d.dirty = false;
    tab();
    toast("Tersimpan");
    return true;
  }

  boolean berubahDisk(Doc d) {
    if (d.path == null || d.mt == 0) return false;
    File f = new File(d.path);
    return f.exists() && f.lastModified() != d.mt;
  }

  boolean adaBentrok() {
    for (Doc d : docs) if (d.dirty && berubahDisk(d)) return true;
    return false;
  }

  void tanyaBentrok(final Doc d, final Runnable sesudah) {
    new android.app.AlertDialog.Builder(this)
        .setMessage("File ini sudah berubah di disk sejak dibuka. Timpa dengan isi tab ini? (Muat ulang = buang isi tab)")
        .setPositiveButton("Timpa", (x, w) -> { if (tulis(d, d.path) && sesudah != null) sesudah.run(); })
        .setNeutralButton("Muat ulang", (x, w) -> bacaUlang(d))
        .setNegativeButton("Batal", null)
        .show();
  }

  void simpan(Runnable sesudah) {
    komit();
    sinkron();
    Doc d = aktif();
    if (d.path == null) { tanyaNama(sesudah); return; }
    if (berubahDisk(d)) { tanyaBentrok(d, sesudah); return; }
    if (tulis(d, d.path) && sesudah != null) sesudah.run();
  }

  void jalanWeb() {
    if (!inTerm && !docs.isEmpty() && aktif().path != null
        && aktif().path.toLowerCase().matches(".*\\.html?")) {
      final File f = new File(aktif().path);
      simpan(() -> web(f));
    } else jalan();
  }

  void web(File f) {
    android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
    final android.webkit.WebView w = new android.webkit.WebView(this);
    w.getSettings().setJavaScriptEnabled(true);
    w.getSettings().setDomStorageEnabled(true);
    w.getSettings().setAllowFileAccess(true);
    w.setWebViewClient(new android.webkit.WebViewClient());
    d.setContentView(w);
    d.setOnDismissListener(x -> w.destroy());
    w.loadUrl(android.net.Uri.fromFile(f).toString());
    d.show();
  }

  void sesudahPlugin(String buka, int tunggu) {
    if (buka == null || buka.trim().isEmpty()) return;
    final String url = buka.trim();
    h.postDelayed(() -> bukaWeb(url), Math.max(0, tunggu));
  }

  void bukaWeb(final String url) {
    final android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_Material_Dialog_NoActionBar);
    final android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
    final float dn = dm.density;
    final Vnc vnc = url.contains("/vnc.html") ? new Vnc(this, 5900) : null;
    final android.webkit.WebView w = vnc == null ? new android.webkit.WebView(this) : null;
    if (w != null) {
      w.getSettings().setJavaScriptEnabled(true);
      w.getSettings().setDomStorageEnabled(true);
      w.setWebViewClient(new android.webkit.WebViewClient());
    }
    d.setCanceledOnTouchOutside(false);
    final android.view.Window win = d.getWindow();
    win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF1E1E1E));
    win.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    win.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
    final android.view.WindowManager.LayoutParams lp = win.getAttributes();
    lp.gravity = android.view.Gravity.TOP | android.view.Gravity.LEFT;
    lp.width = (int) (dm.widthPixels * 0.92f);
    lp.height = (int) (dm.heightPixels * 0.62f);
    lp.x = (dm.widthPixels - lp.width) / 2;
    lp.y = (int) (dm.heightPixels * 0.12f);
    final Runnable pasang = () -> win.setAttributes(lp);
    final int minW = (int) (220 * dn);
    final int minH = (int) (220 * dn);
    final float[] t = new float[4];
    final int[] sv = new int[4];
    final int[] pen = {0};
    final LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    LinearLayout bar = new LinearLayout(this);
    bar.setBackgroundColor(BAR);
    bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
    android.widget.TextView judul = new android.widget.TextView(this);
    judul.setText("  Pratinjau");
    judul.setTextColor(0xFFCCCCCC);
    judul.setTextSize(13);
    bar.addView(judul, new LinearLayout.LayoutParams(0, WC, 1f));
    bar.addView(kunci("MUAT", v -> { if (vnc != null) vnc.muat(); else w.reload(); }));
    bar.addView(kunci("PENUH", v -> {
      if (pen[0] == 0) {
        sv[0] = lp.x; sv[1] = lp.y; sv[2] = col.getWidth(); sv[3] = col.getHeight();
        lp.x = 0; lp.y = 0; lp.width = -1; lp.height = -1;
        pen[0] = 1;
      } else {
        lp.x = sv[0]; lp.y = sv[1]; lp.width = sv[2]; lp.height = sv[3];
        pen[0] = 0;
      }
      pasang.run();
    }));
    bar.addView(kunci("TUTUP", v -> d.dismiss()));
    bar.setOnTouchListener((v, e) -> {
      int a2 = e.getActionMasked();
      if (a2 == android.view.MotionEvent.ACTION_DOWN) {
        t[0] = e.getRawX(); t[1] = e.getRawY(); t[2] = lp.x; t[3] = lp.y;
      } else if (a2 == android.view.MotionEvent.ACTION_MOVE && pen[0] == 0) {
        lp.x = (int) (t[2] + e.getRawX() - t[0]);
        lp.y = Math.max(0, (int) (t[3] + e.getRawY() - t[1]));
        pasang.run();
      }
      return true;
    });
    LinearLayout kaki = new LinearLayout(this);
    kaki.setBackgroundColor(BAR);
    kaki.setGravity(android.view.Gravity.RIGHT);
    android.widget.TextView gagang = new android.widget.TextView(this);
    gagang.setText("\u25E2");
    gagang.setTextColor(0xFFCCCCCC);
    gagang.setTextSize(18);
    gagang.setPadding((int) (24 * dn), (int) (4 * dn), (int) (16 * dn), (int) (4 * dn));
    gagang.setOnTouchListener((v, e) -> {
      int a2 = e.getActionMasked();
      if (a2 == android.view.MotionEvent.ACTION_DOWN) {
        t[0] = e.getRawX(); t[1] = e.getRawY(); t[2] = col.getWidth(); t[3] = col.getHeight();
        if (pen[0] == 1) { pen[0] = 0; lp.width = col.getWidth(); lp.height = col.getHeight(); }
      } else if (a2 == android.view.MotionEvent.ACTION_MOVE) {
        lp.width = Math.min(dm.widthPixels - lp.x, Math.max(minW, (int) (t[2] + e.getRawX() - t[0])));
        lp.height = Math.min(dm.heightPixels - lp.y, Math.max(minH, (int) (t[3] + e.getRawY() - t[1])));
        pasang.run();
      }
      return true;
    });
    kaki.addView(gagang);
    col.addView(bar, new LinearLayout.LayoutParams(MP, WC));
    col.addView(vnc != null ? vnc : w, new LinearLayout.LayoutParams(MP, 0, 1f));
    col.addView(kaki, new LinearLayout.LayoutParams(MP, WC));
    d.setContentView(col);
    lp.width = (int) (dm.widthPixels * 0.92f);
    lp.height = (int) (dm.heightPixels * 0.62f);
    lp.x = (dm.widthPixels - lp.width) / 2;
    lp.y = (int) (dm.heightPixels * 0.12f);
    lp.gravity = android.view.Gravity.TOP | android.view.Gravity.LEFT;
    win.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    win.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
    d.setOnDismissListener(x -> { if (w != null) w.destroy(); try { term.ctrlC(); } catch (Exception ex) {} });
    d.setOnKeyListener((dd, key, ev) -> {
      if (key == android.view.KeyEvent.KEYCODE_BACK && ev.getAction() == android.view.KeyEvent.ACTION_UP && w != null && w.canGoBack()) {
        w.goBack();
        return true;
      }
      return false;
    });
    if (w != null) w.loadUrl(url);
    pasang.run();
    d.show();
    pasang.run();
  }

  void simpanSemua() {
    boolean ok = true;
    for (Doc d : docs) {
      if (d.dirty && berubahDisk(d)) { ok = false; continue; }
      if (d.dirty && (d.path == null || !tulis(d, d.path))) ok = false;
    }
    if (ok) finish(); else toast(adaBentrok() ? "Ada file berubah di disk, simpan satu-satu dulu" : "Ada file tanpa nama, simpan manual");
  }

  void gantiNama() {
    if (inTerm) return;
    komit();
    sinkron();
    final Doc d = aktif();
    if (d.path == null) { tanyaNama(null); return; }
    final File lama = new File(d.path);
    final EditText in = new EditText(this);
    in.setText(lama.getName());
    in.setSingleLine(true);
    new AlertDialog.Builder(this).setTitle("Ganti nama").setView(in)
        .setPositiveButton("Simpan", (x, w) -> {
          String n = in.getText().toString().trim();
          if (n.isEmpty() || n.contains("/") || n.equals(lama.getName())) return;
          File tujuan = new File(lama.getParentFile(), n);
          if (tujuan.exists()) { toast("Nama sudah dipakai"); return; }
          if (lama.exists() && !lama.renameTo(tujuan)) { toast("Gagal ganti nama"); return; }
          d.path = tujuan.getAbsolutePath();
          aturBahasa(d.path);
          sorot();
          header();
          tab();
          toast("Nama diganti");
        }).setNegativeButton("Batal", null).show();
  }

  void tanyaNama(final Runnable sesudah) {
    final Doc d = aktif();
    final EditText in = new EditText(this);
    in.setText(d.path != null ? d.path : dir.getAbsolutePath() + "/" + d.label + ".txt");
    new AlertDialog.Builder(this).setTitle("Simpan ke").setView(in)
        .setPositiveButton("Simpan", (x, w) -> {
          String p = in.getText().toString().trim();
          if (p.isEmpty()) return;
          if (tulis(d, p)) {
            aturBahasa(p);
            sorot();
            header();
            if (sesudah != null) sesudah.run();
          }
        }).setNegativeButton("Batal", null).show();
  }

  void fileBaru(final File d) {
    final EditText e = new EditText(this);
    e.setHint("nama file, mis. main.py");
    e.setSingleLine(true);
    new AlertDialog.Builder(this).setTitle("File baru di " + d.getName()).setView(e)
        .setPositiveButton("Buat", (a, b) -> {
          String n = e.getText().toString().trim();
          if (n.isEmpty() || n.startsWith("/") || n.contains("..") || n.endsWith("/")) {
            toast("Nama tidak valid");
            return;
          }
          File f = new File(d, n);
          if (f.exists()) { toast("Sudah ada: " + n); return; }
          try {
            File par = f.getParentFile();
            if (par != null) par.mkdirs();
            if (!f.createNewFile()) { toast("Gagal membuat file"); return; }
          } catch (IOException ex) {
            toast("Gagal: " + ex.getMessage());
            return;
          }
          for (File x = f.getParentFile(); x != null && !x.equals(d); x = x.getParentFile())
            pohonBuka.add(x.getAbsolutePath());
          if (!d.equals(folderAktif)) dir = d;
          buka(f);
        }).setNegativeButton("Batal", null).show();
  }

  void gantiJalur(String lama, String baru) {
    for (Doc d : docs) {
      if (d.path == null) continue;
      if (d.path.equals(lama)) d.path = baru;
      else if (d.path.startsWith(lama + "/")) d.path = baru + d.path.substring(lama.length());
    }
    for (String k : new ArrayList<>(pohonBuka)) {
      if (k.equals(lama) || k.startsWith(lama + "/")) {
        pohonBuka.remove(k);
        pohonBuka.add(baru + k.substring(lama.length()));
      }
    }
    Doc a = aktif();
    if (!inTerm && a.path != null) {
      aturBahasa(a.path);
      sorot();
    }
    tab();
  }

  boolean hapusPohon(File f) {
    try {
      if (!OsConstants.S_ISLNK(Os.lstat(f.getPath()).st_mode) && f.isDirectory()) {
        File[] k = f.listFiles();
        if (k != null) for (File c : k) hapusPohon(c);
      }
    } catch (Exception e) {}
    return f.delete();
  }

  boolean salinBerkas(File a, File b) {
    try (FileInputStream in = new FileInputStream(a); FileOutputStream o = new FileOutputStream(b)) {
      byte[] buf = new byte[65536];
      int n;
      while ((n = in.read(buf)) != -1) o.write(buf, 0, n);
      return true;
    } catch (IOException e) {
      return false;
    }
  }

  File namaUnik(File x) {
    String n = x.getName();
    int dot = n.lastIndexOf('.');
    String b = dot > 0 ? n.substring(0, dot) : n;
    String e = dot > 0 ? n.substring(dot) : "";
    File f = new File(x.getParentFile(), b + "-salinan" + e);
    int i = 2;
    while (f.exists()) f = new File(x.getParentFile(), b + "-salinan" + (i++) + e);
    return f;
  }

  void gantiNamaBerkas(final File x, final Runnable segar) {
    final EditText in = new EditText(this);
    in.setText(x.getName());
    in.setSingleLine(true);
    int dot = x.getName().lastIndexOf('.');
    in.setSelection(0, dot > 0 && x.isFile() ? dot : x.getName().length());
    new AlertDialog.Builder(this).setTitle("Ganti nama").setView(in)
        .setPositiveButton("Simpan", (a, b) -> {
          String n = in.getText().toString().trim();
          if (n.isEmpty() || n.contains("/") || n.equals(x.getName())) return;
          File t = new File(x.getParentFile(), n);
          if (t.exists()) { toast("Nama sudah dipakai"); return; }
          String lama = x.getAbsolutePath();
          if (!x.renameTo(t)) { toast("Gagal ganti nama"); return; }
          gantiJalur(lama, t.getAbsolutePath());
          segar.run();
          toast("Nama diganti");
        }).setNegativeButton("Batal", null).show();
  }

  void hapusBerkas(final File x, final Runnable segar) {
    new AlertDialog.Builder(this).setTitle("Hapus " + x.getName() + "?")
        .setMessage(x.isDirectory() ? "Folder beserta seluruh isinya dihapus permanen." : "File dihapus permanen.")
        .setPositiveButton("Hapus", (a, b) -> {
          String p = x.getAbsolutePath();
          boolean ok = hapusPohon(x);
          for (int i = docs.size() - 1; i >= 0; i--) {
            String jp = docs.get(i).path;
            if (jp != null && (jp.equals(p) || jp.startsWith(p + "/"))) hapus(i);
          }
          for (String k : new ArrayList<>(pohonBuka))
            if (k.equals(p) || k.startsWith(p + "/")) pohonBuka.remove(k);
          segar.run();
          toast(ok ? "Dihapus" : "Sebagian gagal dihapus");
        }).setNegativeButton("Batal", null).show();
  }

  void menuBerkas(final File x, final File pangkal, final android.app.Dialog dl, final Runnable segar) {
    final boolean folder = x.isDirectory();
    ArrayList<String> m = new ArrayList<>();
    if (folder) {
      m.add("File baru di sini");
      m.add("Folder baru di sini");
      m.add("Jadikan root drawer");
    }
    m.add("Ganti nama");
    if (!folder) m.add("Duplikat");
    m.add("Salin");
    m.add("Potong");
    if (folder && clipAsal != null) m.add("Tempel di sini");
    m.add("Salin path");
    m.add("Hapus");
    final String[] it = m.toArray(new String[0]);
    android.widget.ArrayAdapter<String> ad = new android.widget.ArrayAdapter<String>(this, android.R.layout.select_dialog_item, it) {
      @Override
      public View getView(int n, View lama, android.view.ViewGroup induk) {
        TextView t = (TextView) super.getView(n, lama, induk);
        Ikon ik = new Ikon(IkonMenu.untuk(it[n]), dp(22));
        ik.setColorFilter(new android.graphics.PorterDuffColorFilter(t.getCurrentTextColor(), android.graphics.PorterDuff.Mode.SRC_IN));
        t.setCompoundDrawables(ik, null, null, null);
        t.setCompoundDrawablePadding(dp(16));
        return t;
      }
    };
    new AlertDialog.Builder(this).setTitle(x.getName()).setAdapter(ad, (a, i) -> {
      String s = it[i];
      if (s.equals("File baru di sini")) { dl.dismiss(); fileBaru(x); }
      else if (s.equals("Folder baru di sini")) { dl.dismiss(); folderBaru(x); }
      else if (s.equals("Jadikan root drawer")) daftar(x);
      else if (s.equals("Ganti nama")) gantiNamaBerkas(x, segar);
      else if (s.equals("Duplikat")) {
        File t = namaUnik(x);
        if (salinBerkas(x, t)) { toast("Dibuat: " + t.getName()); segar.run(); }
        else toast("Gagal menyalin");
      }
      else if (s.equals("Salin path")) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("path", x.getAbsolutePath()));
        toast("Path disalin");
      }
      else if (s.equals("Hapus")) hapusBerkas(x, segar);
      else if (s.equals("Salin")) ambil(x, false);
      else if (s.equals("Potong")) ambil(x, true);
      else if (s.equals("Tempel di sini")) tempelKe(x, segar);
    }).show();
  }

  File folderAktif;

  File clipAsal;
  boolean clipPotong, sedangTempel;

  void ambil(File x, boolean potong) {
    clipAsal = x;
    clipPotong = potong;
    toast((potong ? "Dipotong: " : "Disalin: ") + x.getName());
  }

  void tempelKe(final File ke, final Runnable segar) {
    final File asal = clipAsal;
    final boolean potong = clipPotong;
    if (asal == null) { toast("Belum ada yang disalin"); segar.run(); return; }
    if (sedangTempel) { toast("Masih menempel"); segar.run(); return; }
    sedangTempel = true;
    toast("Menempel " + asal.getName() + "...");
    new Thread(() -> {
      final String galat = Tempel.tempel(asal, ke, potong);
      runOnUiThread(() -> {
        sedangTempel = false;
        if (galat == null) {
          if (potong) {
            gantiJalur(asal.getAbsolutePath(), new File(ke, asal.getName()).getAbsolutePath());
            if (clipAsal == asal) clipAsal = null;
          }
          pohonBuka.add(ke.getAbsolutePath());
        }
        segar.run();
        toast(galat == null ? "Ditempel" : galat);
      });
    }).start();
  }

  File tujuan(File akar) {
    File f = folderAktif;
    if (f != null && f.isDirectory() && pohonBuka.contains(f.getAbsolutePath())
        && f.getAbsolutePath().startsWith(akar.getAbsolutePath() + "/")) return f;
    return akar;
  }

  void pilihFolder(File d) {
    dir = d;
    if (term.pr != null)
      term.kirim("cd '" + d.getAbsolutePath().replace("'", "'\\''") + "'");
    toast("Folder dipilih: " + d.getName());
  }

  void folderBaru(final File d) {
    final EditText e = new EditText(this);
    e.setHint("nama folder");
    e.setSingleLine(true);
    new AlertDialog.Builder(this).setTitle("Folder baru").setView(e)
        .setPositiveButton("Buat", (a, b) -> {
          String n = e.getText().toString().trim();
          File f = new File(d, n);
          if (!n.isEmpty() && f.mkdir()) daftar(f);
          else toast("Gagal membuat folder");
        }).setNegativeButton("Batal", null).show();
  }

  final HashSet<String> terbuka = new HashSet<>();

  TextView barisPohon(String t, int warna, int kiri, View.OnClickListener k) {
    TextView v = new TextView(this);
    v.setText(t);
    v.setTextSize(15);
    v.setTextColor(warna);
    v.setSingleLine(true);
    v.setEllipsize(TextUtils.TruncateAt.MIDDLE);
    v.setPadding(kiri, dp(9), dp(8), dp(9));
    v.setOnClickListener(k);
    return v;
  }

  int tinggiStatus() {
    int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
    return id > 0 ? getResources().getDimensionPixelSize(id) : dp(24);
  }

  android.graphics.Bitmap[] bingkai;

  View kepalaGif() {
    android.graphics.Movie m = null;
    try (java.io.InputStream in = getAssets().open("header.gif")) {
      java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
      byte[] b = new byte[65536];
      int n;
      while ((n = in.read(b)) != -1) o.write(b, 0, n);
      byte[] data = o.toByteArray();
      m = android.graphics.Movie.decodeByteArray(data, 0, data.length);
    } catch (java.io.IOException e) {
      android.util.Log.w("editor", "header.gif", e);
    }
    final android.graphics.Movie gif = m;
    if (bingkai == null && gif != null && gif.width() > 0) {
      android.graphics.Bitmap[] f = new android.graphics.Bitmap[Math.max(1, gif.duration() / 500)];
      for (int i = 0; i < f.length; i++) {
        f[i] = android.graphics.Bitmap.createBitmap(gif.width(), gif.height(),
            android.graphics.Bitmap.Config.ARGB_8888);
        gif.setTime(i * 500 + 250);
        gif.draw(new android.graphics.Canvas(f[i]), 0, 0);
      }
      bingkai = f;
    }
    View v = new View(this) {
      final android.graphics.Paint cat = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
      @Override
      protected void onDraw(android.graphics.Canvas c) {
        if (bingkai == null) return;
        int w = bingkai[0].getWidth(), h = bingkai[0].getHeight();
        float k = Math.max(getWidth() / (float) w, getHeight() / (float) h);
        c.translate((getWidth() - w * k) / 2, (getHeight() - h * k) / 2);
        c.scale(k, k);
        int[] q = Pudar.hitung(android.os.SystemClock.uptimeMillis(), bingkai.length, 500);
        cat.setAlpha(255);
        c.drawBitmap(bingkai[q[0]], 0, 0, cat);
        cat.setAlpha(q[2]);
        c.drawBitmap(bingkai[q[1]], 0, 0, cat);
        postInvalidateDelayed(33);
      }
    };
    return v;
  }

  final java.util.HashSet<String> pohonBuka = new java.util.HashSet<>();

  android.app.Dialog panel;
  LinearLayout panelAkar;

  void daftar(final File d) {
    final boolean lama = panel != null && panel.isShowing();
    final android.app.Dialog dl = lama ? panel
        : new android.app.Dialog(this, android.R.style.Theme_Material_NoActionBar);
    final LinearLayout akar = lama ? panelAkar : new LinearLayout(this);
    if (lama) akar.removeViews(1, akar.getChildCount() - 1);
    else {
      akar.setOrientation(LinearLayout.VERTICAL);
      akar.setBackgroundColor(BG);
      dl.getWindow().addFlags(0x80000000);
      dl.getWindow().setStatusBarColor(0);
      dl.getWindow().getDecorView().setSystemUiVisibility(
          View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
      dl.getWindow().setNavigationBarColor(BAR);
      akar.addView(kepalaGif(), new LinearLayout.LayoutParams(MP, dp(130) + tinggiStatus()));
    }
    akar.addView(barisPohon(d.getAbsolutePath(), 0xFFFFFFFF, dp(12), null));

    LinearLayout tb = new LinearLayout(this);
    tb.setBackgroundColor(HDR);
    if (d.getParentFile() != null)
      tombolBar(tb, Ikon.NAIK, "Naik", v -> daftar(d.getParentFile()));
    tombolBar(tb, Ikon.FILE_BARU, "File", v -> { dl.dismiss(); fileBaru(tujuan(d)); });
    tombolBar(tb, Ikon.FOLDER_BARU, "Folder", v -> { dl.dismiss(); folderBaru(tujuan(d)); });
    tombolBar(tb, Ikon.TEMPEL, "Tempel", v -> {
      File ke = tujuan(d);
      tempelKe(ke, () -> daftar(d));
    });
    tombolBar(tb, Ikon.PILIH, "Pilih", v -> { dl.dismiss(); pilihFolder(d); });
    tombolBar(tb, Ikon.TUTUP, "Tutup", v -> dl.dismiss());
    akar.addView(tb, new LinearLayout.LayoutParams(MP, WC));
    View pemisah = new View(this);
    pemisah.setBackgroundColor(0x22FFFFFF);
    akar.addView(pemisah, new LinearLayout.LayoutParams(MP, dp(1)));

    final LinearLayout list = new LinearLayout(this);
    list.setOrientation(LinearLayout.VERTICAL);
    ScrollView gulung = new ScrollView(this);
    gulung.addView(list);
    akar.addView(gulung, new LinearLayout.LayoutParams(MP, 0, 1f));
    isiPohon(list, d, d, dl);

    if (lama) return;
    panel = dl;
    panelAkar = akar;
    dl.setContentView(akar);
    android.view.Window w = dl.getWindow();
    w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.82), MP);
    w.setGravity(Gravity.LEFT);
    w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    w.setDimAmount(0.5f);
    dl.show();
  }

  boolean akarPohon(File d) {
    String q = d.getAbsolutePath();
    String ext = android.os.Environment.getExternalStorageDirectory().getAbsolutePath();
    return q.equals("/") || q.equals("/sdcard") || q.equals(ext) || ext.startsWith(q + "/");
  }

  void isiPohon(LinearLayout list, File pangkal, File d, android.app.Dialog dl) {
    if (d == pangkal) list.removeAllViews();
    File[] f = d.listFiles();
    if (f == null) return;
    Arrays.sort(f, (a, b) -> {
      if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
      return a.getName().compareToIgnoreCase(b.getName());
    });
    int dalam = 0;
    for (File x = d; x != null && !x.equals(pangkal); x = x.getParentFile()) dalam++;
    for (final File x : f) {
      final String k = x.getAbsolutePath();
      boolean folder = x.isDirectory(), buka = pohonBuka.contains(k);
      String t = x.getName();
      list.addView(barisPohon(t, folder ? 0xFFFFFFFF : TXT, dp(12 + 16 * dalam), v -> {
        if (x.isDirectory()) {
          if (akarPohon(pangkal)) { daftar(x); return; }
          if (!pohonBuka.remove(k)) { pohonBuka.add(k); folderAktif = x; }
          else folderAktif = x.getParentFile();
          isiPohon(list, pangkal, pangkal, dl);
        } else {
          dl.dismiss();
          dir = pangkal;
          buka(x);
        }
      }));
      pasangIkon(list.getChildAt(list.getChildCount() - 1),
          folder ? (buka ? Ikon.BUKA : Ikon.FOLDER) : Ikon.FILE);
      list.getChildAt(list.getChildCount() - 1).setOnLongClickListener(v -> {
        menuBerkas(x, pangkal, dl, () -> isiPohon(list, pangkal, pangkal, dl));
        return true;
      });
      if (buka) isiPohon(list, pangkal, x, dl);
    }
  }

  void jalan() {
    simpan(() -> {
      String p = aktif().path;
      String e = p.contains(".") ? p.substring(p.lastIndexOf('.') + 1).toLowerCase() : "";
      String f = q(p), c;
      switch (e) {
        case "py": c = "python3 " + f; break;
        case "sh": case "bash": c = "sh " + f; break;
        case "js": case "mjs": c = "node " + f; break;
        case "lua": c = "lua " + f; break;
        case "go": c = "go run " + f; break;
        case "java":
          if (aktif().text.contains("import android.")) {
            toast("Kode Android: pakai Build APK");
            formBuild();
            return;
          }
          c = "java " + f;
          break;
        case "c": c = "cc " + f + " -o $HOME/a.out && $HOME/a.out"; break;
        case "cpp": case "cc": c = "c++ " + f + " -o $HOME/a.out && $HOME/a.out"; break;
        default: toast("Belum ada runner untuk tipe ini"); return;
      }
      bukaTerm();
      term.kirim(c);
    });
  }

  void ukuran(float v) {
    fs = Math.max(9f, Math.min(28f, v));
    ed.setTextSize(fs);
    gutter.setTextSize(fs);
  }

  String ikonBuild;
  String folderBuild = "/sdcard";
  File ikonFile;
  String urlBuild = "";
  boolean fullBuild, blokBuild;
  String folderGame = "";
  android.webkit.WebView wvBuild;

  void formBuild() {
    folderBuild = dir.getAbsolutePath();
    ikonFile = new File(getFilesDir(), "ikon_" + Integer.toHexString(folderBuild.hashCode()) + ".png");
    ikonBuild = ikonFile.isFile() ? ikonFile.getAbsolutePath() : null;
    final android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_Material_Light_NoActionBar);
    final android.webkit.WebView w = new android.webkit.WebView(this);
    w.getSettings().setJavaScriptEnabled(true);
    w.getSettings().setDomStorageEnabled(true);
    w.addJavascriptInterface(new JsApk(d), "App");
    d.setContentView(w);
    d.setOnDismissListener(x -> { wvBuild = null; w.destroy(); });
    wvBuild = w;
    d.getWindow().addFlags(0x80000000);
    d.getWindow().setStatusBarColor(HDR);
    d.getWindow().setNavigationBarColor(BAR);
    w.setBackgroundColor(BG);
    w.loadUrl("file:///android_asset/build.html");
    d.show();
  }

  class JsApk {
    final android.app.Dialog d;
    JsApk(android.app.Dialog d) { this.d = d; }

    @android.webkit.JavascriptInterface
    public String proyek() { return folderBuild; }

    @android.webkit.JavascriptInterface
    public boolean ada(String n) { return new File(folderBuild, n).isFile(); }

    @android.webkit.JavascriptInterface
    public boolean adaIkon() { return ikonBuild != null; }

    @android.webkit.JavascriptInterface
    public void hapusIkon() { if (ikonFile != null) ikonFile.delete(); ikonBuild = null; }

    @android.webkit.JavascriptInterface
    public void folder(String f) { folderGame = f; }

    @android.webkit.JavascriptInterface
    public void opsi(String u, boolean full, boolean blok) {
      String x = u.trim().replaceAll("\\s", "");
      if (x.startsWith("http://")) x = "https://" + x.substring(7);
      if (!x.isEmpty() && !x.startsWith("https://")) x = "https://" + x;
      urlBuild = x;
      fullBuild = full;
      blokBuild = blok;
    }

    @android.webkit.JavascriptInterface
    public void ikon() {
      runOnUiThread(() -> {
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, 71);
      });
    }

    @android.webkit.JavascriptInterface
    public void build(String tpl, String nama, String pkg, String vname, String vcode) {
      runOnUiThread(() -> {
        String n = nama.trim(), k = pkg.trim(), v = vname.trim(), c = vcode.trim();
        if (n.isEmpty() || n.startsWith("@") || n.startsWith("?")) { toast("Nama app tidak valid"); return; }
        if (!k.matches("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+")) { toast("Nama paket tidak valid"); return; }
        if (!v.matches("[0-9A-Za-z._-]+")) { toast("Version name tidak valid"); return; }
        if (!c.matches("[1-9][0-9]{0,8}")) { toast("Version code harus angka"); return; }
        if (!tpl.equals("game")) {
          d.dismiss();
          nefBuild(tpl.equals("blank") ? "blank" : "html", n, k, v, Integer.parseInt(c));
          return;
        }
        if (new File(NefGame.TOOLCHAIN).isDirectory()) {
          d.dismiss();
          nefGame(n, k, v, Integer.parseInt(c));
          return;
        }
        if (!lx.siap()) { toast("Toolchain belum ada di " + NefGame.TOOLCHAIN); return; }
        try {
          siapBuild(tpl.equals("game") ? "game" : tpl.equals("blank") ? "blank" : "html", n, k, v, c);
        } catch (Exception e) { toast("Gagal: " + e.getMessage()); return; }
        d.dismiss();
        jalanBuild();
      });
    }
  }

  @Override protected void onActivityResult(int req, int res, android.content.Intent data) {
    super.onActivityResult(req, res, data);
    if (req != 71 || res != RESULT_OK || data == null || data.getData() == null) return;
    try {
      android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      try (InputStream in = getContentResolver().openInputStream(data.getData())) {
        android.graphics.BitmapFactory.decodeStream(in, null, o);
      }
      o.inSampleSize = Math.max(1, Math.min(o.outWidth, o.outHeight) / 192);
      o.inJustDecodeBounds = false;
      android.graphics.Bitmap b;
      try (InputStream in = getContentResolver().openInputStream(data.getData())) {
        b = android.graphics.BitmapFactory.decodeStream(in, null, o);
      }
      File f = ikonFile != null ? ikonFile : new File(getFilesDir(), "ikon_build.png");
      try (FileOutputStream out = new FileOutputStream(f)) {
        android.graphics.Bitmap.createScaledBitmap(b, 192, 192, true)
            .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
      }
      ikonBuild = f.getAbsolutePath();
      if (wvBuild != null) wvBuild.evaluateJavascript("ikonOk()", null);
    } catch (Exception e) { toast("Gambar gagal dibaca"); }
  }

  void salinPohon(String a, File f) throws IOException {
    String[] isi = getAssets().list(a);
    if (isi == null || isi.length == 0) { lx.salinAset(a, f, true); return; }
    f.mkdirs();
    for (String x : isi) salinPohon(a + "/" + x, new File(f, x));
  }

  void salinDisk(File dari, File ke) throws IOException {
    if (dari.isDirectory()) {
      ke.mkdirs();
      File[] isi = dari.listFiles();
      if (isi != null) for (File x : isi) salinDisk(x, new File(ke, x.getName()));
    } else {
      try (InputStream in = new FileInputStream(dari); FileOutputStream o = new FileOutputStream(ke)) {
        byte[] b = new byte[65536];
        int n;
        while ((n = in.read(b)) != -1) o.write(b, 0, n);
      }
    }
  }

  android.app.ProgressDialog layarTunggu(String teks) {
    android.app.ProgressDialog d = new android.app.ProgressDialog(this);
    d.setMessage(teks);
    d.setIndeterminate(true);
    d.setCancelable(false);
    d.show();
    return d;
  }

  void nefBuild(String tpl, String nama, String pkg, String vname, int vcode) {
    final String ikon = ikonBuild, url = urlBuild, folder = tpl.equals("html") && urlBuild.isEmpty() ? folderGame : "";
    final boolean full = fullBuild, blok = blokBuild;
    final android.app.ProgressDialog dlgBuild = layarTunggu("Membuat APK...");
    new Thread(() -> {
      String pesan;
      try {
        String dir = "tpl/" + tpl + "/";
        java.util.Map<String, byte[]> f = new java.util.LinkedHashMap<>();
        f.put("classes.dex", aset(dir + "classes.dex"));
        if (tpl.equals("html")) {
          if (folder.isEmpty()) f.put("assets/index.html", aset(dir + "assets/index.html"));
          else {
            if (!new File(folder, "index.html").isFile()) throw new IOException("index.html tidak ada di " + folder);
            isiFolder(new File(folder), "assets/", f);
          }
          f.put("assets/config.txt", (url + "\n" + (full ? "1" : "0") + "\n" + (blok ? "1" : "0") + "\n").getBytes("UTF-8"));
        }
        if (ikon != null) {
          try (InputStream in = new FileInputStream(ikon)) { f.put("res/drawable/icon.png", NefApk.bytes(in)); }
        }
        File out = new File("/sdcard/" + nama.replaceAll("[^A-Za-z0-9._ -]", "_") + ".apk");
        try (InputStream base = getAssets().open("nef/" + tpl + ".apk")) {
          NefApk.build(base, f, pkg, nama, vname, vcode, NefSign.load(new File("/sdcard/EditorKeys")), out);
        }
        pesan = "Selesai: " + out.getPath();
      } catch (Throwable e) {
        pesan = "Build gagal: " + e;
      }
      final String p = pesan;
      SH.post(() -> { try { dlgBuild.dismiss(); } catch (Exception abaikan) {} new android.app.AlertDialog.Builder(this).setMessage(p).setPositiveButton("Tutup", null).show(); });
    }).start();
  }

  void isiFolder(File d, String awalan, java.util.Map<String, byte[]> ke) throws IOException {
    File[] isi = d.listFiles();
    if (isi == null) throw new IOException("tidak bisa membaca " + d);
    for (File x : isi) {
      if (x.getName().startsWith(".")) continue;
      if (x.isDirectory()) isiFolder(x, awalan + x.getName() + "/", ke);
      else try (InputStream in = new FileInputStream(x)) { ke.put(awalan + x.getName(), NefApk.bytes(in)); }
    }
  }

  void nefGame(String nama, String pkg, String vname, int vcode) {
    final String ikon = ikonBuild, folder = folderGame;
    final android.app.ProgressDialog dlgBuild = layarTunggu("Mengompilasi game...");
    new Thread(() -> {
      String pesan;
      try {
        java.util.Map<String, byte[]> f = NefGame.compile(new File(folder), new File(getCacheDir(), "nefgame"));
        if (ikon != null) {
          try (InputStream in = new FileInputStream(ikon)) { f.put("res/drawable/icon.png", NefApk.bytes(in)); }
        }
        File out = new File("/sdcard/" + nama.replaceAll("[^A-Za-z0-9._ -]", "_") + ".apk");
        try (InputStream base = getAssets().open("nef/blank.apk")) {
          NefApk.build(base, f, pkg, nama, vname, vcode, "game.Main", NefSign.load(new File("/sdcard/EditorKeys")), out);
        }
        pesan = "Selesai: " + out.getPath();
      } catch (Throwable e) {
        pesan = "Build gagal: " + e.getMessage();
      }
      final String p = pesan;
      SH.post(() -> { try { dlgBuild.dismiss(); } catch (Exception abaikan) {} new android.app.AlertDialog.Builder(this).setMessage(p).setPositiveButton("Tutup", null).show(); });
    }).start();
  }

  byte[] aset(String nama) throws IOException {
    try (InputStream in = getAssets().open(nama)) { return NefApk.bytes(in); }
  }

  void siapBuild(String tpl, String nama, String pkg, String vname, String vcode) throws IOException {
    File kerja = new File(lx.rfs, "root/apkbuild");
    File src = new File(kerja, "src");
    hapusPohon(src);
    kerja.mkdirs();
    if (tpl.equals("game") && !new File(folderGame, "Main.java").exists())
      throw new IOException("Main.java tidak ada di " + folderGame);
    salinPohon("tpl/" + (tpl.equals("game") ? "blank" : tpl), src); if (tpl.equals("game")) { File ga = new File(folderGame, "assets"); if (ga.isDirectory()) salinDisk(ga, new File(src, "assets")); }

    File mf = new File(src, "AndroidManifest.xml");
    String x;
    try (java.util.Scanner sc = new java.util.Scanner(mf, "UTF-8")) {
      x = sc.useDelimiter("\\A").next();
    }
    String label = nama.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    x = x.replace("__PKG__", pkg).replace("__VNAME__", vname).replace("__VCODE__", vcode).replace("__LABEL__", label);
    if (tpl.equals("game")) x = x.replace("tpl.blank.BlankMain", "game.Main");
    try (FileOutputStream o = new FileOutputStream(mf)) { o.write(x.getBytes("UTF-8")); }

    if (ikonBuild != null) {
      try (InputStream in = new FileInputStream(ikonBuild);
          FileOutputStream o = new FileOutputStream(new File(src, "res/drawable/icon.png"))) {
        byte[] b = new byte[65536];
        int n;
        while ((n = in.read(b)) != -1) o.write(b, 0, n);
      }
    }

    if (tpl.equals("html")) {
      File as = new File(src, "assets");
      as.mkdirs();
      try (FileOutputStream o = new FileOutputStream(new File(as, "config.txt"))) {
        o.write((urlBuild + "\n" + (fullBuild ? "1" : "0") + "\n" + (blokBuild ? "1" : "0") + "\n").getBytes("UTF-8"));
      }
    }

    String file = nama.replaceAll("[^A-Za-z0-9._ -]", "_");
    String komp = "";
    if (tpl.equals("game")) komp = "echo 'kompilasi Java'\n"
        + "rm -rf kelas && mkdir kelas\n"
        + "javac -source 8 -target 8 -encoding UTF-8 -bootclasspath /usr/lib/android-sdk/platforms/android-23/android.jar -d kelas '"
        + folderGame.replace("'", "'\\''") + "'/*.java\n"
        + "dalvik-exchange --dex --output=classes.dex kelas\n";
    String sh = "cd /root/apkbuild/src || exit 1\n"
        + "set -e\n"
        + "for x in aapt2 aapt zipalign apksigner keytool; do command -v $x >/dev/null || { echo \"Alat belum ada: $x\"; exit 1; }; done\n"
        + "KS=/root/apkbuild.keystore\n"
        + "[ -f $KS ] || keytool -genkeypair -keystore $KS -storepass android -keypass android -alias kunci -keyalg RSA -keysize 2048 -validity 10000 -dname CN=Editor\n"
        + "echo '[1/4] kompilasi resource'\n"
        + "aapt2 compile --dir res -o res.zip\n"
        + "echo '[2/4] link'\n"
        + "A=''\n"
        + "[ -d assets ] && A='-A assets'\n"
        + "aapt2 link -I /usr/lib/android-sdk/platforms/android-23/android.jar --manifest AndroidManifest.xml $A -o base.apk res.zip\n"
        + komp + "aapt add base.apk classes.dex\n"
        + "echo '[3/4] zipalign'\n"
        + "zipalign -f 4 base.apk rata.apk\n"
        + "echo '[4/4] tanda tangan'\n"
        + "apksigner sign --ks $KS --ks-pass pass:android --v4-signing-enabled false --out jadi.apk rata.apk\n"
        + "cp jadi.apk '/sdcard/" + file + ".apk'\n"
        + "echo 'SELESAI: /sdcard/" + file + ".apk'\n";
    try (FileOutputStream o = new FileOutputStream(new File(kerja, "build.sh"))) { o.write(sh.getBytes("UTF-8")); }
  }

  void jalanBuild() {
    if (termOpen) {
      Term t = new Term();
      t.linux = true;
      terms.add(t);
      ((android.view.ViewGroup) term.panel.getParent()).addView(t.panel, new FrameLayout.LayoutParams(-1, -1));
      pilihTerm(t);
    } else {
      term.linux = true;
      bukaTerm();
    }
    term.kirim("bash /root/apkbuild/build.sh");
  }

  void modeAdb() {
    modeLinux(false);
    final Term t = term;
    android.widget.LinearLayout k = new android.widget.LinearLayout(this);
    k.setOrientation(android.widget.LinearLayout.VERTICAL);
    final android.widget.EditText[] e = new android.widget.EditText[3];
    String[] label = {"Port pairing (kosongkan jika sudah pernah)", "Kode pairing", "Port koneksi"};
    for (int i = 0; i < 3; i++) {
      e[i] = new android.widget.EditText(this);
      e[i].setHint(label[i]);
      e[i].setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
      k.addView(e[i]);
    }
    new android.app.AlertDialog.Builder(this).setTitle("Wireless debugging").setView(k)
      .setNegativeButton("Lewati", null)
      .setPositiveButton("Sambung", (d, w) -> {
        final String pp = e[0].getText().toString().trim();
        final String kode = e[1].getText().toString().trim();
        final String port = e[2].getText().toString().trim();
        new Thread(() -> {
          try {
            File dasar = getFilesDir(), dir = new File(dasar, "adb");
            dir.mkdirs();
            for (String n : getAssets().list("pd/adb"))
              lx.salinAset("pd/adb/" + n, new File(dir, n), true);
            String s = "export HOME=" + dasar + " TMPDIR=" + dir + " LD_LIBRARY_PATH=" + dir
              + " ANDROID_ADB_SERVER_PORT=5038\nexec " + dir + "/adb \"$@\"\n";
            java.io.FileOutputStream o = new java.io.FileOutputStream(new File(dasar, "adb.sh"));
            o.write(s.getBytes("UTF-8"));
            o.close();
            if (pp.length() > 0) t.log(adb("pair", "localhost:" + pp, kode));
            t.log(adb("connect", "localhost:" + port));
            t.log("\nKetik: sh ~/adb.sh shell\n");
          } catch (Exception ex) {
            t.log("\nGagal: " + ex.getMessage() + "\n");
          }
        }).start();
      }).show();
  }

  String adb(String... arg) throws Exception {
    List<String> c = new ArrayList<>();
    c.add("/system/bin/sh");
    c.add(new File(getFilesDir(), "adb.sh").getAbsolutePath());
    c.addAll(Arrays.asList(arg));
    Process p = new ProcessBuilder(c).redirectErrorStream(true).start();
    BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
    StringBuilder b = new StringBuilder();
    String ln;
    while ((ln = br.readLine()) != null) {
      b.append(ln).append('\n');
      if (ln.startsWith("connected") || ln.startsWith("already") || ln.startsWith("failed") || ln.startsWith("Successfully")) break;
    }
    return b.toString();
  }

  void modeLinux(boolean on) {
    if (on && termOpen && lx.siap()) { termBaru(); return; }
    bukaTerm();
    term.linux = on;
    term.debian = false;
    if (on && !lx.siap()) {
      term.destroy();
      term.cetak("\n\u001b[1mMemasang Linux (Ubuntu)\u001b[0m\n\n");
      lx.pasang(term);
      return;
    }
    term.reset();
  }

  void tombolBar(LinearLayout tb, int ikon, String label, View.OnClickListener aksi) {
    android.widget.TextView t = new android.widget.TextView(this);
    t.setText(label);
    t.setTextColor(KEY);
    t.setTextSize(11);
    t.setGravity(android.view.Gravity.CENTER);
    t.setCompoundDrawables(null, new Ikon(ikon, dp(20)), null, null);
    t.setCompoundDrawablePadding(dp(4));
    t.setPadding(0, dp(10), 0, dp(8));
    t.setOnClickListener(aksi);
    tb.addView(t, new LinearLayout.LayoutParams(0, WC, 1f));
  }

  void pasangIkon(View v, int tipe) {
    if (!(v instanceof TextView)) return;
    Ikon d = new Ikon(tipe, dp(20));
    TextView t = (TextView) v;
    t.setCompoundDrawables(d, null, null, null);
    t.setCompoundDrawablePadding(dp(14));
  }

  boolean memasangDebian;

  void modeDebian() {
    if (memasangDebian) { toast("Debian sedang dipasang"); return; }
    if (termOpen) {
      Term baru = new Term();
      baru.linux = false;
      baru.debian = true;
      terms.add(baru);
      ((android.view.ViewGroup) term.panel.getParent()).addView(baru.panel, new FrameLayout.LayoutParams(MP, MP));
      pilihTerm(baru);
    } else {
      term.destroy();
      term.clear();
      term.linux = false;
      term.debian = true;
      bukaTerm();
    }
    if (!deb.siap()) pasangDebian(term);
  }

  void pasangDebian(final Term t) {
    memasangDebian = true;
    t.destroy();
    t.clear();
    t.cetak("Memasang Debian 13, dari dalam APK\n\n");
    new Thread(() -> {
      try {
        lx.bin.mkdirs();
        lx.lib.mkdirs();
        lx.tmp.mkdirs();
        lx.segarkan();
        { deb.arsip.getParentFile().mkdirs(); if (Arrays.asList(getAssets().list("")).contains("debian.bin")) lx.salinAset("debian.bin", deb.arsip, true); else lx.unduh(Debian.URL_ROOTFS, deb.arsip, t); }
        t.log("Mengekstrak...\n");
        final android.app.ProgressDialog[] putar = {null};
        h.post(() -> putar[0] = layarTunggu("Mengekstrak Debian..."));
        try {
        lx.hapusRek(deb.rfs);
        deb.rfs.mkdirs();
        ProcessBuilder pb = new ProcessBuilder(deb.ekstrak(getApplicationInfo().nativeLibraryDir));
        lx.env(pb.environment());
        pb.redirectErrorStream(true);
        Process proses = pb.start();
        BufferedReader br = new BufferedReader(new InputStreamReader(proses.getInputStream(), "UTF-8"));
        StringBuilder sisa = new StringBuilder();
        String ln;
        int n = 0;
        while ((ln = br.readLine()) != null) if (n++ < 25) sisa.append(ln).append('\n');
        br.close();
        proses.waitFor();
        if (!new File(deb.rfs, "usr/bin/env").exists()) throw new IOException("ekstrak gagal\n" + sisa);
        deb.konfig();
        deb.arsip.delete();
        } finally {
          h.post(() -> { try { if (putar[0] != null) putar[0].dismiss(); } catch (Exception abaikan) {} });
        }
        h.post(() -> {
          memasangDebian = false;
          t.reset();
        });
      } catch (Exception e) {
        t.log("\nGagal: " + e.getMessage() + "\n");
        h.post(() -> memasangDebian = false);
      }
    }).start();
  }

  void aksiMenu(int id) {
    switch (id) {
      case 1: daftar(dir); break;
      case 2: baru(); break;
      case 3: komit(); sinkron(); tanyaNama(null); break;
      case 4: modeDebian(); break;
      case 5: ukuran(fs + 1); break;
      case 6: ukuran(fs - 1); break;
      case 7: modeLinux(true); break;
      case 8: modeAdb(); break;
      case 9: formBuild(); break;
      default: break;
    }
  }

  void menu(View a) {
    final PopupWindow pw = new PopupWindow(this);
    LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setMinimumWidth(dp(210));
    col.setPadding(0, dp(4), 0, dp(4));
    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
    bg.setColor(HDR);
    bg.setCornerRadius(dp(6));
    col.setBackground(bg);
    String[] nama = {"Buka file", "File baru", "Simpan sebagai", "Debian", "Font +",
        "Font -", "Ubuntu", "Terminal Android", "Build APK", "Muat ulang"};
    int[] tipe = {Ikon.BUKA, Ikon.BARU, Ikon.SIMPAN, Ikon.TERM, Ikon.FONT_PLUS,
        Ikon.FONT_MIN, Ikon.LINUX, Ikon.ANDROID, Ikon.APK, Ikon.MUAT};
    for (int i = 0; i < nama.length; i++) {
      final int id = i + 1;
      TextView t = new TextView(this);
      t.setText(nama[i]);
      t.setTextSize(15);
      t.setTextColor(0xFFFFFFFF);
      t.setGravity(Gravity.CENTER_VERTICAL);
      t.setPadding(dp(16), dp(12), dp(24), dp(12));
      pasangIkon(t, tipe[i]);
      t.setOnClickListener(v -> { pw.dismiss(); if (id == 10) muatUlang(); else aksiMenu(id); });
      col.addView(t, new LinearLayout.LayoutParams(MP, WC));
    }
    tambahPlugin(col, pw);
    ScrollView gulungMenu = new ScrollView(this);
    gulungMenu.addView(col);
    pw.setContentView(gulungMenu);
    pw.setWidth(WC);
    pw.setHeight(WC);
    pw.setFocusable(true);
    pw.setOutsideTouchable(true);
    pw.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
    pw.showAsDropDown(a, 0, 0, Gravity.RIGHT);
  }

  void tambahPlugin(LinearLayout col, final PopupWindow pw) {
    File[] fs = new File("/sdcard/EditorPlugins").listFiles();
    if (fs == null) return;
    Arrays.sort(fs, (x, y) -> x.getName().compareToIgnoreCase(y.getName()));
    boolean judul = false;
    for (final File d : fs) {
      File j = new File(d, "plugin.json");
      if (!j.isFile()) continue;
      String nama = d.getName(), cmd = "", buka = "";
      int tunggu = 2500;
      try {
        org.json.JSONObject o = new org.json.JSONObject(baca(j));
        nama = o.optString("nama", nama);
        cmd = o.optString("perintah", "");
        buka = o.optString("buka", "");
        tunggu = o.optInt("tunggu", 2500);
      } catch (Exception ex) {
        nama = d.getName() + " (rusak)";
      }
      if (!judul) {
        judul = true;
        TextView h2 = new TextView(this);
        h2.setText("PLUGIN");
        h2.setTextSize(11);
        h2.setTextColor(DIM);
        h2.setPadding(dp(16), dp(10), dp(24), dp(2));
        col.addView(h2, new LinearLayout.LayoutParams(MP, WC));
      }
      TextView t = new TextView(this);
      t.setText(nama);
      t.setTextSize(15);
      t.setTextColor(0xFFFFFFFF);
      t.setGravity(Gravity.CENTER_VERTICAL);
      t.setPadding(dp(16), dp(12), dp(24), dp(12));
      final String perintah = cmd, bukaF = buka;
      final int tungguF = tunggu;
      t.setOnClickListener(v -> { pw.dismiss(); jalanPlugin(d, perintah, bukaF, tungguF); });
      col.addView(t, new LinearLayout.LayoutParams(MP, WC));
    }
  }

  Runnable tungguBuild;

  void buildGame() {
    final Runnable mulai = () -> {
      final String d = "/sdcard/EditorPlugins/game/";
      final File ok = new File(d + "ok"), gagal = new File(d + "gagal");
      ok.delete();
      gagal.delete();
      if (tungguBuild != null) h.removeCallbacks(tungguBuild);
      bukaTerm();
      toast("Build dimulai, tunggu sampai game terbuka");
      term.kirim("touch " + d + "mulai; bash /root/apkbuild/build.sh && [ /sdcard/ISEKAI.apk -nt "
          + d + "mulai ] && touch " + d + "ok || touch " + d + "gagal");
      final long batas = System.currentTimeMillis() + 600000;
      tungguBuild = new Runnable() {
        @Override public void run() {
          if (ok.exists()) startActivity(new android.content.Intent(Main.this, Game.class));
          else if (gagal.exists()) new android.app.AlertDialog.Builder(Main.this, android.R.style.Theme_Material_Dialog_Alert)
              .setTitle("Build gagal")
              .setMessage("Lihat pesan error di terminal. Kalau tertulis No such file, /root/apkbuild/build.sh belum ada.")
              .setPositiveButton("Tutup", null)
              .show();
          else if (System.currentTimeMillis() < batas) h.postDelayed(this, 1000);
        }
      };
      h.postDelayed(tungguBuild, 1000);
    };
    if (!inTerm && !docs.isEmpty() && aktif().path != null) simpan(() -> mulai.run());
    else mulai.run();
  }

  void infoFile() {
    if (docs.isEmpty() || aktif().path == null) { toast("Buka file dulu"); return; }
    simpan(() -> {
      try {
        File f = new File(aktif().path);
        String t = baca(f);
        int baris = 1;
        for (int i = 0; i < t.length(); i++) if (t.charAt(i) == '\n') baris++;
        String kata = t.trim();
        String isi = "Baris: " + baris
            + "\nKata: " + (kata.isEmpty() ? 0 : kata.split("\\s+").length)
            + "\nHuruf: " + t.length()
            + "\nUkuran: " + android.text.format.Formatter.formatShortFileSize(this, f.length())
            + "\n\n" + f.getAbsolutePath();
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(f.getName())
            .setMessage(isi)
            .setPositiveButton("Tutup", null)
            .show();
      } catch (Exception ex) {
        toast("Gagal baca file");
      }
    });
  }

  void jalanPlugin(final File dir, String perintah, final String buka, final int tunggu) {
    if (perintah.equals("@info")) { infoFile(); return; }
    if (perintah.equals("@build")) { buildGame(); return; }
    if (perintah.equals("@game")) { startActivity(new android.content.Intent(this, Game.class)); return; }
    if (perintah.trim().isEmpty()) { toast("plugin.json: perintah kosong"); return; }
    final String c0 = perintah.replace("{plugin}", q(dir.getAbsolutePath()));
    if (!c0.contains("{file}") && !c0.contains("{dir}")) {
      bukaTerm();
      term.kirim(c0);
      sesudahPlugin(buka, tunggu);
      return;
    }
    simpan(() -> {
      String p = aktif().path;
      if (p == null) { toast("Buka file dulu"); return; }
      String c = c0.replace("{file}", q(p)).replace("{dir}", q(new File(p).getParent()));
      bukaTerm();
      term.kirim(c);
      sesudahPlugin(buka, tunggu);
    });
  }

  void menuLama(View a) {
    PopupMenu m = new PopupMenu(this, a);
    m.getMenu().add(0, 1, 0, "Buka file");
    m.getMenu().add(0, 2, 1, "File baru");
    m.getMenu().add(0, 3, 2, "Simpan sebagai");
    m.getMenu().add(0, 4, 3, "Debian");
    m.getMenu().add(0, 5, 4, "Font +");
    m.getMenu().add(0, 6, 5, "Font -");
    m.getMenu().add(0, 7, 6, "Ubuntu");
    m.getMenu().add(0, 8, 7, "Terminal Android");
    m.getMenu().add(0, 9, 8, "Build APK");
    m.setOnMenuItemClickListener(it -> {
      switch (it.getItemId()) {
        case 1: daftar(dir); break;
        case 2: baru(); break;
        case 3: komit(); sinkron(); tanyaNama(null); break;
        case 4: modeDebian(); break;
        case 5: ukuran(fs + 1); break;
        case 6: ukuran(fs - 1); break;
        case 7: modeLinux(true); break;
        case 8: modeAdb(); break;
        case 9: formBuild(); break;
        default: break;
      }
      return true;
    });
    m.show();
  }

  @Override protected void onDestroy() {
    for (Term tz : terms) tz.sess.view = null;
    TermService.onExit = null;
    super.onDestroy();
  }

  @Override public void onBackPressed() {
    if (cari.getVisibility() == View.VISIBLE) { tampilCari(false); return; }
    komit();
    sinkron();
    int n = 0;
    for (Doc d : docs) if (d.dirty) n++;
    if (n == 0) { moveTaskToBack(true); return; }
    new AlertDialog.Builder(this).setTitle(n + " file belum disimpan")
        .setPositiveButton("Simpan", (x, w) -> simpanSemua())
        .setNegativeButton("Buang", (x, w) -> finish())
        .setNeutralButton("Batal", null).show();
  }

  class Linux {
    static final String ROOTFS_URL = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.5-base-arm64.tar.gz";
    File root = new File(getFilesDir(), "pd");
    File bin = new File(root, "bin"), lib = new File(root, "lib"), rfs = new File(root, "rootfs"), tmp = new File(root, "tmp");

    boolean siap() {
      return new File(bin, "proot").exists() && new File(rfs, "usr/bin/env").exists();
    }

    void env(Map<String, String> e) {
      tmp.mkdirs();
      e.put("LD_LIBRARY_PATH", lib.getAbsolutePath());
      e.put("PROOT_LOADER", new File(bin, "loader").getAbsolutePath());
      File l32 = new File(bin, "loader32");
      if (l32.exists()) e.put("PROOT_LOADER_32", l32.getAbsolutePath());
      e.put("PROOT_TMP_DIR", tmp.getAbsolutePath());
    }

    void hias() {
      File h = new File(rfs, "root");
      File rc = new File(h, ".bashrc");
      try {
        String isi = "";
        if (rc.exists())
          try (java.util.Scanner sc = new java.util.Scanner(rc, "UTF-8")) {
            if (sc.useDelimiter("\\A").hasNext()) isi = sc.next();
          }
        if (!isi.contains("# prompt-editor"))
          try (FileOutputStream o = new FileOutputStream(rc, true)) {
            o.write(("\n# prompt-editor\n"
                + "alias ls='ls --color=auto'\n"
                + "alias grep='grep --color=auto'\n").getBytes("UTF-8"));
          }
        if (!isi.contains("# prompt-nef"))
          try (FileOutputStream o = new FileOutputStream(rc, true)) {
            o.write(("\n# prompt-nef\n"
                + "PS1='\\[\\e[1;32m\\]nef\\[\\e[0m\\] \\[\\e[1;34m\\]\\W\\[\\e[0m\\] $ '\n").getBytes("UTF-8"));
          }
        if (!isi.contains("# banner-nef"))
          try (FileOutputStream o = new FileOutputStream(rc, true)) {
            o.write("\n# banner-nef\nnef_banner() {\n  local os ram k i\n  os=$(. /etc/os-release 2>/dev/null; echo \"$PRETTY_NAME\")\n  k=$(uname -r)\n  ram=$(awk '/^MemTotal/{t=$2}/^MemAvailable/{a=$2}END{printf \"%d/%d MB\",(t-a)/1024,t/1024}' /proc/meminfo 2>/dev/null)\n  echo\n  printf '\\033[1;31m%s\\033[0m %s\\n' '    ##       ## ##   ' \"nef@editor\"\n  printf '\\033[1;31m%s\\033[0m %s\\n' '   ##       ##   ##  ' \"----------\"\n  printf '\\033[1;31m%s\\033[0m %s\\n' '  ##       ##     ## ' \"OS   ${os:0:30}\"\n  printf '\\033[1;31m%s\\033[0m %s\\n' ' ##       ##       ##' \"Kern ${k:0:30}\"\n  printf '\\033[1;31m%s\\033[0m %s\\n' '  ##     ##       ## ' \"CPU  $(uname -m)\"\n  printf '\\033[1;31m%s\\033[0m %s\\n' '   ##   ##       ##  ' \"RAM  $ram\"\n  printf '\\033[1;31m%s\\033[0m %s\\n' '    ## ##       ##   ' \"Sh   bash ${BASH_VERSION%%(*}\"\n  printf '%22s' ''\n  for i in 1 2 3 4 5 6 7; do printf '\\033[4%sm   ' $i; done\n  printf '\\033[0m\\n\\n'\n}\nnef_banner\n".getBytes("UTF-8"));
          }
        new File(h, ".hushlogin").createNewFile();
      } catch (IOException e) {}
    }

    List<String> masuk() {
      List<String> lama = Arrays.asList(new File(bin, "proot").getAbsolutePath(), "--link2symlink", "-0", "--kill-on-exit",
          "-r", rfs.getAbsolutePath(), "-b", "/dev", "-b", "/proc", "-b", "/sys", "-b", "/sdcard", "-w", "/root",
          "/usr/bin/env", "-i", "HOME=/root", "USER=root", "LANG=C.UTF-8", "TERM=xterm-256color", "COLORTERM=truecolor", "DEBIAN_FRONTEND=noninteractive",
          "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin", "/bin/bash");
      File nef = new File(getApplicationInfo().nativeLibraryDir, "libnefroot.so");
      if (!nef.exists() || new File("/sdcard/pakai_proot").exists()) return lama;
      List<String> baru = new java.util.ArrayList<String>(Arrays.asList("/system/bin/env",
          "NEFROOT_ROOT=" + rfs.getAbsolutePath(), "HOME=/root", "/system/bin/sh", "-c", "exec \"$0\" \"$@\"", nef.getAbsolutePath()));
      baru.addAll(lama.subList(lama.indexOf("/usr/bin/env"), lama.size()));
      return baru;
    }

    void segarkan() throws Exception {
      String v = String.valueOf(getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime);
      File tanda = new File(root, "versi-" + v);
      if (tanda.exists()) return;
      String[] isi = {"bin/proot", "bin/loader", "bin/loader32", "lib/libtalloc.so.2", "lib/libandroid-shmem.so"};
      for (String n : isi) {
        File baru = new File(root, n + ".baru");
        salinAset("pd/" + n, baru, !n.endsWith("32"));
        if (baru.exists() && !baru.renameTo(new File(root, n))) throw new IOException("gagal ganti " + n);
      }
      tanda.createNewFile();
    }

    void salinAset(String a, File f, boolean wajib) throws IOException {
      try (InputStream in = getAssets().open(a); FileOutputStream o = new FileOutputStream(f)) {
        byte[] b = new byte[65536];
        int n;
        while ((n = in.read(b)) != -1) o.write(b, 0, n);
      } catch (FileNotFoundException e) {
        if (wajib) throw e;
        return;
      }
      f.setReadable(true, false);
      f.setExecutable(true, false);
    }

    volatile boolean spin;

    String langkah(String no, String teks) {
      return "\u001b[36m[" + no + "]\u001b[0m " + teks + "\n";
    }

    String hijau(String x) {
      return "\u001b[32m" + x + "\u001b[0m";
    }

    String batang(long n, long tot) {
      int lebar = 14;
      int pct = tot > 0 ? (int) (n * 100 / tot) : 0;
      int isi = tot > 0 ? (int) (n * lebar / tot) : 0;
      StringBuilder b = new StringBuilder("      [");
      for (int i = 0; i < lebar; i++) b.append(i < isi ? '#' : '-');
      b.append("] ").append(tot > 0 ? String.format(java.util.Locale.US, "%3d%%", pct) : " ..%");
      b.append("  ").append(n / 1048576).append('/').append(tot > 0 ? String.valueOf(tot / 1048576) : "?").append(" MB   ");
      return b.toString();
    }

    void unduh(String u, File out, Term t) throws IOException {
      HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
      c.setConnectTimeout(15000);
      c.setReadTimeout(30000);
      c.setInstanceFollowRedirects(true);
      int code = c.getResponseCode();
      if (code != 200) throw new IOException("HTTP " + code);
      long tot = c.getContentLengthLong();
      try (InputStream in = c.getInputStream(); FileOutputStream o = new FileOutputStream(out)) {
        byte[] b = new byte[65536];
        long n = 0, last = 0;
        int r;
        while ((r = in.read(b)) != -1) {
          o.write(b, 0, r);
          n += r;
          long now = System.nanoTime();
          if (last == 0 || now - last > 150000000L) {
            last = now;
            t.log("\r" + batang(n, tot));
          }
        }
        long akhir = tot > 0 ? tot : n;
        t.log("\r" + batang(akhir, akhir) + "\n");
      }
    }

    void hapusRek(File f) {
      try {
        if (OsConstants.S_ISDIR(Os.lstat(f.getPath()).st_mode)) {
          f.setReadable(true, true);
          f.setWritable(true, true);
          f.setExecutable(true, true);
          File[] k = f.listFiles();
          if (k != null) for (File x : k) hapusRek(x);
        }
      } catch (Exception e) {}
      f.delete();
    }

    void tulisFile(File f, String s) throws IOException {
      f.getParentFile().mkdirs();
      f.delete();
      try (FileOutputStream o = new FileOutputStream(f)) {
        o.write(s.getBytes("UTF-8"));
      }
    }

    boolean pasangCa(Term t) {
      try {
        List<String> cmd = new ArrayList<>(masuk());
        cmd.add("-c");
        cmd.add("apt-get update && apt-get install -y --no-install-recommends ca-certificates");
        ProcessBuilder pb = new ProcessBuilder(cmd);
        env(pb.environment());
        pb.directory(root);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        p.getOutputStream().close();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"))) {
          String ln;
          while ((ln = br.readLine()) != null) t.log(ln + "\n");
        }
        boolean ok = p.waitFor() == 0 && new File(rfs, "etc/ssl/certs/ca-certificates.crt").exists();
        t.log("      " + (ok ? hijau("selesai") : "gagal") + "\n");
        return ok;
      } catch (Exception e) {
        t.log("      gagal: " + e.getMessage() + "\n");
        return false;
      }
    }

    void konfig() throws IOException {
      tulisFile(new File(rfs, "etc/resolv.conf"), "nameserver 8.8.8.8\nnameserver 1.1.1.1\n");
        new File(rfs, "etc/apt/apt.conf.d").mkdirs();
        tulisFile(new File(rfs, "etc/apt/apt.conf.d/99force-ipv4"), "Acquire::ForceIPv4 \"true\";\n");
      tulisFile(new File(rfs, "etc/hosts"), "127.0.0.1 localhost\n::1 localhost\n");
      tulisFile(new File(rfs, "etc/apt/apt.conf.d/99proot"), "APT::Sandbox::User \"root\";\n");
      new File(rfs, "sdcard").mkdirs();
      new File(rfs, "root").mkdirs();
    }

    android.app.ProgressDialog muter;
    void diam(String x) {}
    void pasang(final Term t) {
      new Thread(() -> {
        try {
          h.post(() -> { muter = new android.app.ProgressDialog(Main.this); muter.setMessage("Menyiapkan Linux..."); muter.setCancelable(false); muter.show(); });
          diam(langkah("1/5", "Menyiapkan proot"));
          bin.mkdirs();
          lib.mkdirs();
          tmp.mkdirs();
          salinAset("pd/bin/proot", new File(bin, "proot"), true);
          salinAset("pd/bin/loader", new File(bin, "loader"), true);
          salinAset("pd/bin/loader32", new File(bin, "loader32"), false);
          salinAset("pd/lib/libtalloc.so.2", new File(lib, "libtalloc.so.2"), true);
          salinAset("pd/lib/libandroid-shmem.so", new File(lib, "libandroid-shmem.so"), true);
          diam("      " + hijau("selesai") + "\n");
          File lokal = new File("/sdcard/rootfs.tar.gz");
          boolean pakaiLokal = lokal.exists();
          File tar = pakaiLokal ? lokal : new File(root, "rootfs.tar.gz");
          if (pakaiLokal) {
            diam(langkah("2/5", "Pakai /sdcard/rootfs.tar.gz"));
          } else {
            diam(langkah("2/5", "Mengunduh rootfs"));
            if (Arrays.asList(getAssets().list("")).contains("rootfs.bin")) salinAset("rootfs.bin", tar, true); else unduh(ROOTFS_URL, tar, t);
          }
          diam(langkah("3/5", "Mengekstrak rootfs"));
          final long mulai = System.currentTimeMillis();
          final StringBuilder sisa = new StringBuilder();
          spin = true;
          Thread sp = new Thread(() -> {
            String[] fr = {"|", "/", "-", "\\"};
            int i = 0;
            while (spin) {
              long dt = (System.currentTimeMillis() - mulai) / 1000;
              diam("\r      " + fr[i++ % 4] + " " + String.format(java.util.Locale.US, "%02d:%02d", dt / 60, dt % 60) + "   ");
              try { Thread.sleep(250); } catch (InterruptedException ie) { return; }
            }
          });
          sp.setDaemon(true);
          sp.start();
          hapusRek(rfs);
          rfs.mkdirs();
          ProcessBuilder pb = new ProcessBuilder(new File(bin, "proot").getAbsolutePath(), "--link2symlink", "-0",
              "/system/bin/tar", "-xzf", tar.getAbsolutePath(), "-C", rfs.getAbsolutePath());
          env(pb.environment());
          pb.redirectErrorStream(true);
          Process p = pb.start();
          BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
          String ln;
          int n = 0;
          while ((ln = br.readLine()) != null) {
            if (n++ < 25) sisa.append(ln).append('\n');
          }
          p.waitFor();
          spin = false;
          sp.interrupt();
          long dtx = (System.currentTimeMillis() - mulai) / 1000;
          diam("\r      " + hijau("selesai") + String.format(java.util.Locale.US, "  %02d:%02d", dtx / 60, dtx % 60) + "   \n");
          if (!new File(rfs, "usr/bin/env").exists()) throw new IOException("rootfs gagal diekstrak\n" + sisa);
          diam(langkah("4/5", "Konfigurasi"));
          konfig();
          diam("      " + hijau("selesai") + "\n");
          if (!pakaiLokal) tar.delete();
          diam(langkah("5/5", "Memasang ca-certificates"));
          final boolean ca = new File(rfs, "etc/ssl/certs/ca-certificates.crt").exists() || pasangCa(t);
          h.post(() -> {
            if (muter != null) muter.dismiss();
            t.linux = true;
            t.reset();
            t.cetak("\n\u001b[32mLinux siap.\u001b[0m Coba: apt update && apt install -y python3\n\n" + (ca ? "" : "ca-certificates belum terpasang. Jalankan: apt update && apt install -y ca-certificates\n\n"));
          });
        } catch (Exception e) {
          h.post(() -> { if (muter != null) muter.dismiss(); }); t.log("\n\u001b[31mGagal:\u001b[0m " + e.getMessage() + "\n");
          spin = false;
        }
      }).start();
    }
  }

  class Term {
    LinearLayout panel;
    TermView view;
    Process pr;
    OutputStream os;
    boolean linux = lx.siap();
    boolean debian;
    TextView kC, kA;
    final File szf;
    final Sess sess;
    final java.util.concurrent.ExecutorService wr;

    Term() {
      this(neuSess());
    }

    Term(Sess sx) {
      sess = sx;
      szf = sx.szf;
      wr = sx.wr;
      pr = sx.pr;
      os = sx.os;
      linux = sx.linux;
      debian = sx.debian;
      panel = new LinearLayout(Main.this);
      panel.setOrientation(LinearLayout.VERTICAL);
      panel.setBackgroundColor(Emu.DBG);
      panel.setVisibility(View.GONE);

      view = new TermView(Main.this);
      view.pakai(sx.emu);
      sx.view = view;
      view.host = new TermView.Host() {
        public void send(byte[] b) { tulis(b); }
        public void resized(int c, int r) { tulisUkuran(c, r); }
        public void mods() { gaya(kC, view.ctrl); gaya(kA, view.alt); }
      };
      view.onLong = () -> menuPanjang();
      panel.addView(view, new LinearLayout.LayoutParams(MP, 0, 1f));
      ((LinearLayout.LayoutParams) view.getLayoutParams()).setMargins(8, 0, 8, 0);

      LinearLayout r1 = new LinearLayout(Main.this);
      r1.setBackgroundColor(BAR);
      tambah1(r1, kunci("ESC", v -> view.tombol(KeyEvent.KEYCODE_ESCAPE)));
      tambah1(r1, kunci("/", v -> view.ketik("/")));
      tambah1(r1, kunci("\u2014", v -> view.ketik("-")));
      tambah1(r1, kunci("HOME", v -> view.tombol(KeyEvent.KEYCODE_MOVE_HOME)));
      tambah1(r1, kulang("\u2191", KeyEvent.KEYCODE_DPAD_UP));
      tambah1(r1, kunci("END", v -> view.tombol(KeyEvent.KEYCODE_MOVE_END)));
      tambah1(r1, kulang("PGUP", KeyEvent.KEYCODE_PAGE_UP));
      panel.addView(r1, new LinearLayout.LayoutParams(MP, WC));

      LinearLayout r2 = new LinearLayout(Main.this);
      r2.setBackgroundColor(BAR);
      kC = kunci("CTRL", v -> { view.ctrl = !view.ctrl; view.host.mods(); });
      kA = kunci("ALT", v -> { view.alt = !view.alt; view.host.mods(); });
      tambah1(r2, kunci("\u21b9", v -> view.tombol(KeyEvent.KEYCODE_TAB)));
      tambah1(r2, kC);
      tambah1(r2, kA);
      tambah1(r2, kulang("\u2190", KeyEvent.KEYCODE_DPAD_LEFT));
      tambah1(r2, kulang("\u2193", KeyEvent.KEYCODE_DPAD_DOWN));
      tambah1(r2, kulang("\u2192", KeyEvent.KEYCODE_DPAD_RIGHT));
      tambah1(r2, kulang("PGDN", KeyEvent.KEYCODE_PAGE_DOWN));
      panel.addView(r2, new LinearLayout.LayoutParams(MP, WC));
      for (LinearLayout row : new LinearLayout[]{r1, r2})
        for (int i = 0; i < row.getChildCount(); i++)
          if (row.getChildAt(i) instanceof TextView)
            ((TextView) row.getChildAt(i)).setTextColor(0xFFFFFFFF);
    }

    TextView kulang(String label, final int code) {
      final TextView v = kunci(label, null);
      final Runnable r = new Runnable() {
        public void run() {
          view.tombol(code);
          h.postDelayed(this, 70);
        }
      };
      v.setOnTouchListener((vw, ev) -> {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
          view.tombol(code);
          h.postDelayed(r, 400);
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
          h.removeCallbacks(r);
        }
        return true;
      });
      return v;
    }

    void menuPanjang() {
      PopupMenu m = new PopupMenu(Main.this, view);
      m.getMenu().add(0, 1, 0, "Tempel");
      m.getMenu().add(0, 2, 1, "Salin semua output");
      m.getMenu().add(0, 3, 2, "Bersihkan layar");
      m.setOnMenuItemClickListener(it -> {
        if (it.getItemId() == 1) tempel();
        else if (it.getItemId() == 2) salin();
        else tulis(new byte[]{12});
        return true;
      });
      m.show();
    }

    void salin() {
      ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
      cm.setPrimaryClip(ClipData.newPlainText("terminal", view.dump()));
      toast("Output terminal disalin");
    }

    void tempel() {
      ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
      ClipData c = cm.getPrimaryClip();
      if (c == null || c.getItemCount() == 0) return;
      CharSequence t = c.getItemAt(0).coerceToText(Main.this);
      if (t != null) view.paste(t.toString());
    }

    void tulisUkuran(int c, int r) {
      try (FileOutputStream o = new FileOutputStream(szf)) {
        o.write((c + " " + r + "\n").getBytes("UTF-8"));
      } catch (IOException e) {}
    }

    void tulis(final byte[] b) {
      final OutputStream o = os;
      if (o == null) return;
      wr.execute(() -> {
        try {
          o.write(b);
          o.flush();
        } catch (Exception e) {}
      });
    }

    void cetak(String s) {
      try {
        byte[] b = s.replace("\n", "\r\n").getBytes("UTF-8");
        view.feed(b, b.length);
      } catch (Exception e) {}
    }

    void log(final String s) {
      h.post(() -> cetak(s));
    }

    void clear() {
      view.clearAll();
    }

    void mulai() {
      try {
        sess.linux = linux;
        sess.debian = debian;
        File px = new File(getApplicationInfo().nativeLibraryDir, "libptyexec.so");
        if (!px.exists()) {
          cetak("[libptyexec.so tidak ada di APK, pakai build.sh yang baru]\n");
          return;
        }
        int c = view.emu.cols, r = view.emu.rows;
        tulisUkuran(c, r);
        List<String> cmd = new ArrayList<>();
        cmd.add(px.getAbsolutePath());
        cmd.add(szf.getAbsolutePath());
        cmd.add(String.valueOf(c));
        cmd.add(String.valueOf(r));
        ProcessBuilder pb;
        if (debian && !linux && deb.siap()) {
          try { lx.segarkan(); } catch (Exception ex2) { cetak("[proot gagal diperbarui: " + ex2.getMessage() + "]\n"); }
          try { deb.hias(); } catch (IOException ex3) {}
          cmd.addAll(deb.masuk(getApplicationInfo().nativeLibraryDir));
          pb = new ProcessBuilder(cmd);
          lx.env(pb.environment());
          pb.directory(lx.root);
        } else if (linux && lx.siap()) {
          lx.hias();
          try { lx.segarkan(); } catch (Exception ex1) { cetak("[proot gagal diperbarui: " + ex1.getMessage() + "]\n"); }
          try { lx.konfig(); } catch (Exception ex0) {}
          cmd.addAll(lx.masuk());
          pb = new ProcessBuilder(cmd);
          lx.env(pb.environment());
          pb.directory(lx.root);
        } else {
          cmd.add("/system/bin/sh");
          pb = new ProcessBuilder(cmd);
          Map<String, String> en = pb.environment();
          en.put("HOME", getFilesDir().getAbsolutePath());
          en.put("TERM", "xterm-256color");
          en.put("COLORTERM", "truecolor");
          File w = null;
          if (!docs.isEmpty() && aktif().path != null) w = new File(aktif().path).getParentFile();
          if (w == null || !w.isDirectory() || !w.canRead()) w = getFilesDir();
          pb.directory(w);
        }
        pb.redirectErrorStream(true);
        final Process me = pb.start();
        pr = me;
        os = me.getOutputStream();
        sess.pr = me;
        sess.os = os;
        if (!SESS.contains(sess)) SESS.add(sess);
        final InputStream in = me.getInputStream();
        new Thread(() -> {
          byte[] b = new byte[8192];
          int n;
          try {
            while ((n = in.read(b)) != -1) {
              final byte[] d = Arrays.copyOf(b, n);
              SH.post(() -> { if (sess.pr == me) { if (sess.view != null) sess.view.feed(d, d.length); else sess.emu.feed(d, d.length); } });
            }
          } catch (Exception ex) {}
          h.post(() -> {
            if (sess.pr == me) { sess.pr = null; sess.os = null; SESS.remove(sess); if (pr == me) { pr = null; os = null; } byte[] bb = "\r\n[shell berhenti]\r\n".getBytes(); if (sess.view != null) sess.view.feed(bb, bb.length); else sess.emu.feed(bb, bb.length); }
          });
        }).start();
      } catch (Exception e) {
        pr = null;
        os = null;
        cetak("Gagal: " + e.getMessage() + "\n");
      }
    }

    void kirim(String c) {
      if (c == null || c.trim().isEmpty()) return;
      if (pr == null) mulai();
      try {
        tulis((c + "\r").getBytes("UTF-8"));
      } catch (Exception e) {}
    }

    void ctrlC() {
      if (pr == null) return;
      try {
        tulis(new byte[] {3});
      } catch (Exception ex) {}
    }

    void reset() {
      destroy();
      view.clearAll();
      mulai();
    }

    void destroy() {
      if (pr == null) return;
      Process p = pr;
      sess.pr = null;
      sess.os = null;
      SESS.remove(sess);
      pr = null;
      os = null;
      p.destroy();
    }
  }
}
