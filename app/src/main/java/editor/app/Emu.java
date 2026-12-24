package editor.app;

import java.util.ArrayList;
import java.util.Arrays;

class Emu {
  interface Out { void write(String s); }

  static final int DFG = 0xFFE0E0E0, DBG = 0xFF1E1E1E;
  static final int A_BOLD = 1, A_UL = 2, A_INV = 4, A_DIM = 8, A_IT = 16;
  static final int MAXSB = 3000;
  int dropped;
  static final int[] ANSI = {
    0xFF000000, 0xFFCD3131, 0xFF0DBC79, 0xFFE5E510, 0xFF2472C8, 0xFFBC3FBC, 0xFF11A8CD, 0xFFE5E5E5,
    0xFF666666, 0xFFF14C4C, 0xFF23D18B, 0xFFF5F543, 0xFF3B8EEA, 0xFFD670D6, 0xFF29B8DB, 0xFFFFFFFF};
  static final int[] DRAW = {
    0x25C6, 0x2592, 'b', 'c', 'd', 'e', 0xB0, 0xB1, 'h', 'i', 0x2518, 0x2510, 0x250C, 0x2514, 0x253C,
    0x23BA, 0x23BB, 0x2500, 0x23BC, 0x23BD, 0x251C, 0x2524, 0x2534, 0x252C, 0x2502, 0x2264, 0x2265,
    0x3C0, 0x2260, 0xA3, 0xB7};

  static class Line {
    int[] c, f, b, a;
    boolean sambung;
    Line(int n, int bg) {
      c = new int[n];
      f = new int[n];
      b = new int[n];
      a = new int[n];
      for (int i = 0; i < n; i++) { c[i] = 32; f[i] = DFG; b[i] = bg; }
    }
    void clr(int from, int to, int bg) {
      if (to > c.length) to = c.length;
      if (to >= c.length) sambung = false;
      for (int i = Math.max(from, 0); i < to; i++) { c[i] = 32; f[i] = DFG; b[i] = bg; a[i] = 0; }
    }
  }

  Out out;
  int cols = 80, rows = 24, cx, cy, top, bot, off;
  boolean alt, curVis = true, appCursor, bracketed, wrap = true, origin, insert, pend;
  Line[] scr, mainScr;
  final ArrayList<Line> sb = new ArrayList<>();
  int curFg = DFG, curBg = DBG, curAt;
  int scx, scy, sFg = DFG, sBg = DBG, sAt;
  boolean sPend;
  final boolean[] gs = new boolean[2];
  int gsel;
  boolean[] tabs;
  int st, np, nn, uN, uCp, lastCp = 32;
  final int[] par = new int[16];
  boolean touched;
  char priv, inter;

  Emu() { reset(); }

  static int pal(int n) {
    if (n < 0) n = 0;
    if (n < 16) return ANSI[n];
    if (n < 232) {
      int i = n - 16;
      int[] lv = {0, 95, 135, 175, 215, 255};
      return 0xFF000000 | lv[i / 36 % 6] << 16 | lv[i / 6 % 6] << 8 | lv[i % 6];
    }
    int g = Math.min(255, 8 + (n - 232) * 10);
    return 0xFF000000 | g << 16 | g << 8 | g;
  }

  Line[] newScr() {
    Line[] s = new Line[rows];
    for (int i = 0; i < rows; i++) s[i] = new Line(cols, DBG);
    return s;
  }

  Line blank() { return new Line(cols, curBg); }

  void reset() {
    scr = newScr();
    mainScr = scr;
    alt = false;
    sb.clear();
    off = 0;
    cx = 0;
    cy = 0;
    top = 0;
    bot = rows - 1;
    curFg = DFG;
    curBg = DBG;
    curAt = 0;
    curVis = true;
    appCursor = false;
    bracketed = false;
    wrap = true;
    origin = false;
    insert = false;
    pend = false;
    gs[0] = false;
    gs[1] = false;
    gsel = 0;
    st = 0;
    uN = 0;
    tabs = new boolean[cols];
    for (int i = 8; i < cols; i += 8) tabs[i] = true;
  }

  Line fit(Line l, int n) {
    Line x = new Line(n, DBG);
    int k = Math.min(n, l.c.length);
    System.arraycopy(l.c, 0, x.c, 0, k);
    System.arraycopy(l.f, 0, x.f, 0, k);
    System.arraycopy(l.b, 0, x.b, 0, k);
    System.arraycopy(l.a, 0, x.a, 0, k);
    return x;
  }

  Line[] fitScr(Line[] s, int shift, int nc, int nr, boolean push) {
    Line[] n = new Line[nr];
    if (push) for (int i = 0; i < shift && i < s.length; i++) sb.add(fit(s[i], nc));
    for (int i = 0; i < nr; i++) {
      int src = i + shift;
      n[i] = src < s.length ? fit(s[src], nc) : new Line(nc, DBG);
    }
    while (sb.size() > MAXSB) { sb.remove(0); dropped++; }
    return n;
  }

  int panjang(Line l) {
    int n = l.c.length;
    while (n > 0 && l.c[n - 1] == 32 && l.b[n - 1] == DBG && l.a[n - 1] == 0) n--;
    return n;
  }

  void susun(int nc, int nr) {
    java.util.ArrayList<Line> semua = new java.util.ArrayList<Line>();
    java.util.ArrayList<Line> hasil = new java.util.ArrayList<Line>();
    for (int i = 0; i < sb.size(); i++) semua.add(sb.get(i));
    int kursor = sb.size() + cy, akhir = cy;
    for (int i = rows - 1; i > cy; i--) if (panjang(scr[i]) > 0) { akhir = i; break; }
    for (int i = 0; i <= akhir; i++) semua.add(scr[i]);
    int barisK = 0, kolK = 0;
    for (int i = 0, j; i < semua.size(); i = j + 1) {
      j = i;
      while (j < semua.size() - 1 && semua.get(j).sambung) j++;
      int total = 0, pos = -1;
      for (int k = i; k <= j; k++) {
        if (k == kursor) pos = total + cx + (pend ? 1 : 0);
        total += k < j ? semua.get(k).c.length : panjang(semua.get(k));
      }
      int n = Math.max(1, (Math.max(total, pos + 1) + nc - 1) / nc);
      int mulai = hasil.size();
      for (int r = 0; r < n; r++) {
        Line x = new Line(nc, DBG);
        x.sambung = r < n - 1;
        hasil.add(x);
      }
      int at = 0;
      for (int k = i; k <= j; k++) {
        Line l = semua.get(k);
        int m = k < j ? l.c.length : panjang(l);
        for (int q = 0; q < m; q++, at++) {
          Line x = hasil.get(mulai + at / nc);
          int t = at % nc;
          x.c[t] = l.c[q]; x.f[t] = l.f[q]; x.b[t] = l.b[q]; x.a[t] = l.a[q];
        }
      }
      if (pos >= 0) { barisK = mulai + pos / nc; kolK = pos % nc; }
    }
    int awal = Math.max(0, hasil.size() - nr);
    sb.clear();
    for (int i = 0; i < awal; i++) sb.add(hasil.get(i));
    Line[] baru = new Line[nr];
    for (int i = 0; i < nr; i++) baru[i] = awal + i < hasil.size() ? hasil.get(awal + i) : new Line(nc, DBG);
    while (sb.size() > MAXSB) { sb.remove(0); dropped++; }
    scr = baru;
    mainScr = baru;
    cols = nc;
    rows = nr;
    cx = kolK;
    cy = Math.max(0, Math.min(nr - 1, barisK - awal));
    scx = Math.min(scx, nc - 1);
    scy = Math.min(scy, nr - 1);
    top = 0;
    bot = nr - 1;
    pend = false;
    off = 0;
    tabs = new boolean[nc];
    for (int i = 8; i < nc; i += 8) tabs[i] = true;
  }

  void resize(int nc, int nr) {
    if (nc == cols && nr == rows) return;
    if (!alt) { susun(nc, nr); return; }
    int lama = rows;
    int shift = nr < rows ? Math.max(0, cy - (nr - 1)) : 0;
    if (alt) {
      int shM = nr < rows ? Math.max(0, scy - (nr - 1)) : 0;
      mainScr = fitScr(mainScr, shM, nc, nr, true);
      scr = fitScr(scr, shift, nc, nr, false);
      scy = Math.max(0, scy - shM);
    } else {
      scr = fitScr(scr, shift, nc, nr, true);
      mainScr = scr;
    }
    cols = nc;
    rows = nr;
    cy = Math.max(0, cy - shift);
    cx = Math.min(cx, nc - 1);
    cy = Math.min(cy, nr - 1);
    scx = Math.min(scx, nc - 1);
    scy = Math.min(scy, nr - 1);
    top = 0;
    bot = nr - 1;
    pend = false;
    tabs = new boolean[nc];
    for (int i = 8; i < nc; i += 8) tabs[i] = true;
    if (!alt && nr > lama) {
      int k = Math.min(nr - lama, sb.size());
      System.arraycopy(scr, 0, scr, k, nr - k);
      for (int i = k - 1; i >= 0; i--) scr[i] = fit(sb.remove(sb.size() - 1), nc);
      cy += k;
      scy = Math.min(scy + k, nr - 1);
    }
    if (off > sb.size()) off = sb.size();
  }

  int absRow(int r) { return dropped + sb.size() - off + r; }
  int scrRow(int a) { return a - dropped - sb.size() + off; }

  Line line(int r) {
    int i = sb.size() - off + r;
    if (i < 0) return null;
    if (i < sb.size()) return sb.get(i);
    int j = i - sb.size();
    return j < rows ? scr[j] : null;
  }

  void scrollView(int d) {
    if (alt) return;
    off = Math.max(0, Math.min(sb.size(), off + d));
  }

  String dump() {
    Line[] m = alt ? mainScr : scr;
    ArrayList<String> ls = new ArrayList<>();
    int total = sb.size() + m.length;
    for (int i = 0; i < total; i++) {
      Line l = i < sb.size() ? sb.get(i) : m[i - sb.size()];
      StringBuilder b = new StringBuilder();
      for (int k = 0; k < l.c.length; k++) b.appendCodePoint(l.c[k]);
      int e = b.length();
      while (e > 0 && b.charAt(e - 1) == ' ') e--;
      ls.add(b.substring(0, e));
    }
    int e = ls.size();
    while (e > 0 && ls.get(e - 1).isEmpty()) e--;
    StringBuilder o = new StringBuilder();
    for (int i = 0; i < e; i++) o.append(ls.get(i)).append('\n');
    return o.toString();
  }

  void feed(byte[] b, int n) {
    for (int i = 0; i < n; i++) {
      int x = b[i] & 0xFF;
      if (uN > 0) {
        if ((x & 0xC0) == 0x80) {
          uCp = (uCp << 6) | (x & 0x3F);
          if (--uN == 0) put(uCp);
          continue;
        }
        uN = 0;
        put(0xFFFD);
      }
      if (x < 0x80) put(x);
      else if (x >= 0xF0) { uN = 3; uCp = x & 0x07; }
      else if (x >= 0xE0) { uN = 2; uCp = x & 0x0F; }
      else if (x >= 0xC0) { uN = 1; uCp = x & 0x1F; }
      else put(0xFFFD);
    }
  }

  void put(int cp) {
    switch (st) {
      case 0:
        if (cp < 32) control(cp);
        else if (cp != 127) print(cp);
        break;
      case 1: esc(cp); break;
      case 2: csiChar(cp); break;
      case 3:
        if (cp == 7) st = 0;
        else if (cp == 27) st = 6;
        break;
      case 4:
        if (cp < 32) { control(cp); break; }
        if (inter == '(') gs[0] = cp == '0';
        else if (inter == ')') gs[1] = cp == '0';
        st = 0;
        break;
      case 6:
        st = 0;
        if (cp != '\\') esc(cp);
        break;
      default: st = 0; break;
    }
  }

  void control(int cp) {
    switch (cp) {
      case 8: if (cx > 0) cx--; pend = false; break;
      case 9: tabFwd(1); break;
      case 10: case 11: case 12: lineFeed(); break;
      case 13: cx = 0; pend = false; break;
      case 14: gsel = 1; break;
      case 15: gsel = 0; break;
      case 24: case 26: st = 0; break;
      case 27: st = 1; break;
      default: break;
    }
  }

  void esc(int cp) {
    st = 0;
    switch (cp) {
      case '[':
        st = 2;
        np = 0;
        touched = false;
        priv = 0;
        inter = 0;
        Arrays.fill(par, 0);
        break;
      case ']': case 'P': case 'X': case '^': case '_': st = 3; break;
      case '(': case ')': case '*': case '+': case '#': case '%': st = 4; inter = (char) cp; break;
      case '7': saveCur(); break;
      case '8': restoreCur(); break;
      case 'D': lineFeed(); break;
      case 'E': cx = 0; lineFeed(); break;
      case 'M': revIndex(); break;
      case 'H': if (cx < cols) tabs[cx] = true; break;
      case 'c': reset(); break;
      case 27: st = 1; break;
      default: break;
    }
  }

  void csiChar(int cp) {
    if (cp < 32) { control(cp); return; }
    if (cp >= '0' && cp <= '9') {
      if (np < 16) { par[np] = Math.min(par[np] * 10 + cp - '0', 65535); touched = true; }
    } else if (cp == ';' || cp == ':') {
      touched = true;
      if (np < 15) np++;
    } else if (cp >= 0x3c && cp <= 0x3f) {
      priv = (char) cp;
    } else if (cp >= 0x20 && cp <= 0x2f) {
      inter = (char) cp;
    } else if (cp >= 0x40 && cp <= 0x7e) {
      st = 0;
      csi((char) cp);
    }
  }

  int pa(int i, int d) { return (i < nn && par[i] > 0) ? par[i] : d; }

  void reply(String s) { if (out != null) out.write(s); }

  void csi(char c) {
    nn = touched ? np + 1 : 0;
    if (inter != 0) return;
    switch (c) {
      case '@': insChars(pa(0, 1)); break;
      case 'A': cy = Math.max(cy >= top ? top : 0, cy - pa(0, 1)); pend = false; break;
      case 'B': case 'e': cy = Math.min(cy <= bot ? bot : rows - 1, cy + pa(0, 1)); pend = false; break;
      case 'C': case 'a': cx = Math.min(cols - 1, cx + pa(0, 1)); pend = false; break;
      case 'D': cx = Math.max(0, cx - pa(0, 1)); pend = false; break;
      case 'E': cy = Math.min(cy <= bot ? bot : rows - 1, cy + pa(0, 1)); cx = 0; pend = false; break;
      case 'F': cy = Math.max(cy >= top ? top : 0, cy - pa(0, 1)); cx = 0; pend = false; break;
      case 'G': case '`': cx = Math.max(0, Math.min(cols - 1, pa(0, 1) - 1)); pend = false; break;
      case 'H': case 'f': moveTo(pa(0, 1) - 1, pa(1, 1) - 1); break;
      case 'I': tabFwd(pa(0, 1)); break;
      case 'J': erDisp(); break;
      case 'K': erLine(); break;
      case 'L': insLines(pa(0, 1)); break;
      case 'M': delLines(pa(0, 1)); break;
      case 'P': delChars(pa(0, 1)); break;
      case 'S': scrollUp(pa(0, 1)); break;
      case 'T': if (nn <= 1) scrollDown(pa(0, 1)); break;
      case 'X': scr[cy].clr(cx, Math.min(cols, cx + pa(0, 1)), curBg); break;
      case 'Z': tabBack(pa(0, 1)); break;
      case 'b': {
        int n = Math.min(pa(0, 1), 1000);
        for (int i = 0; i < n; i++) print(lastCp);
        break;
      }
      case 'c': if (priv == 0) reply("\033[?1;2c"); break;
      case 'd': moveTo(pa(0, 1) - 1, cx); break;
      case 'g': {
        int m = nn == 0 ? 0 : par[0];
        if (m == 0 && cx < cols) tabs[cx] = false;
        else if (m == 3) Arrays.fill(tabs, false);
        break;
      }
      case 'h': mode(true); break;
      case 'l': mode(false); break;
      case 'm': if (priv == 0) sgr(); break;
      case 'n':
        if (priv == 0) {
          int m = nn == 0 ? 0 : par[0];
          if (m == 6) reply("\033[" + (cy - (origin ? top : 0) + 1) + ";" + (cx + 1) + "R");
          else if (m == 5) reply("\033[0n");
        }
        break;
      case 'r': {
        int t = pa(0, 1) - 1, b = pa(1, rows) - 1;
        if (t < b && b < rows) {
          top = t;
          bot = b;
          moveTo(0, 0);
        }
        break;
      }
      case 's': if (priv == 0) saveCur(); break;
      case 'u': restoreCur(); break;
      default: break;
    }
  }

  void moveTo(int r, int c) {
    if (origin) r = Math.min(r + top, bot);
    cy = Math.max(0, Math.min(rows - 1, r));
    cx = Math.max(0, Math.min(cols - 1, c));
    pend = false;
  }

  void mode(boolean set) {
    for (int i = 0; i < nn; i++) {
      int v = par[i];
      if (priv == '?') {
        switch (v) {
          case 1: appCursor = set; break;
          case 6: origin = set; moveTo(0, 0); break;
          case 7: wrap = set; break;
          case 25: curVis = set; break;
          case 47: case 1047: setAlt(set, false); break;
          case 1048: if (set) saveCur(); else restoreCur(); break;
          case 1049: setAlt(set, true); break;
          case 2004: bracketed = set; break;
          default: break;
        }
      } else if (v == 4) {
        insert = set;
      }
    }
  }

  void setAlt(boolean on, boolean sv) {
    if (on == alt) return;
    off = 0;
    if (on) {
      if (sv) saveCur();
      mainScr = scr;
      scr = newScr();
      alt = true;
    } else {
      scr = mainScr;
      alt = false;
    }
    top = 0;
    bot = rows - 1;
    pend = false;
    if (!on && sv) restoreCur();
  }

  void saveCur() {
    scx = cx;
    scy = cy;
    sFg = curFg;
    sBg = curBg;
    sAt = curAt;
    sPend = pend;
  }

  void restoreCur() {
    cx = Math.min(scx, cols - 1);
    cy = Math.min(scy, rows - 1);
    curFg = sFg;
    curBg = sBg;
    curAt = sAt;
    pend = sPend;
  }

  void sgr0() {
    curFg = DFG;
    curBg = DBG;
    curAt = 0;
  }

  void sgr() {
    if (nn == 0) { sgr0(); return; }
    for (int i = 0; i < nn; i++) {
      int v = par[i];
      if (v == 0) sgr0();
      else if (v == 1) curAt |= A_BOLD;
      else if (v == 2) curAt |= A_DIM;
      else if (v == 3) curAt |= A_IT;
      else if (v == 4) curAt |= A_UL;
      else if (v == 7) curAt |= A_INV;
      else if (v == 22) curAt &= ~(A_BOLD | A_DIM);
      else if (v == 23) curAt &= ~A_IT;
      else if (v == 24) curAt &= ~A_UL;
      else if (v == 27) curAt &= ~A_INV;
      else if (v >= 30 && v <= 37) curFg = ANSI[v - 30];
      else if (v == 39) curFg = DFG;
      else if (v >= 40 && v <= 47) curBg = ANSI[v - 40];
      else if (v == 49) curBg = DBG;
      else if (v >= 90 && v <= 97) curFg = ANSI[v - 90 + 8];
      else if (v >= 100 && v <= 107) curBg = ANSI[v - 100 + 8];
      else if (v == 38 || v == 48) {
        boolean ok = false;
        int col = 0;
        if (i + 2 < nn && par[i + 1] == 5) {
          col = pal(par[i + 2]);
          ok = true;
          i += 2;
        } else if (i + 4 < nn && par[i + 1] == 2) {
          col = 0xFF000000 | (par[i + 2] & 255) << 16 | (par[i + 3] & 255) << 8 | (par[i + 4] & 255);
          ok = true;
          i += 4;
        }
        if (ok) { if (v == 38) curFg = col; else curBg = col; }
      }
    }
  }

  void print(int cp) {
    if (gs[gsel] && cp >= 0x60 && cp <= 0x7e) cp = DRAW[cp - 0x60];
    int t = Character.getType(cp);
    if (t == Character.NON_SPACING_MARK || t == Character.ENCLOSING_MARK || t == Character.FORMAT) return;
    if (pend) {
      if (wrap) { scr[cy].sambung = true; cx = 0; lineFeed(); }
      pend = false;
    }
    if (insert) insChars(1);
    Line l = scr[cy];
    l.c[cx] = cp;
    l.f[cx] = curFg;
    l.b[cx] = curBg;
    l.a[cx] = curAt;
    lastCp = cp;
    if (cx >= cols - 1) { if (wrap) pend = true; }
    else cx++;
  }

  void lineFeed() {
    pend = false;
    if (cy == bot) scrollUp(1);
    else if (cy < rows - 1) cy++;
  }

  void revIndex() {
    pend = false;
    if (cy == top) scrollDown(1);
    else if (cy > 0) cy--;
  }

  void scrollUp(int n) {
    n = Math.min(n, bot - top + 1);
    for (int i = 0; i < n; i++) {
      if (top == 0 && !alt) {
        sb.add(scr[0]);
        if (sb.size() > MAXSB) { sb.remove(0); dropped++; }
        if (off > 0) off = Math.min(off + 1, sb.size());
      }
      System.arraycopy(scr, top + 1, scr, top, bot - top);
      scr[bot] = blank();
    }
  }

  void scrollDown(int n) {
    n = Math.min(n, bot - top + 1);
    for (int i = 0; i < n; i++) {
      System.arraycopy(scr, top, scr, top + 1, bot - top);
      scr[top] = blank();
    }
  }

  void insLines(int n) {
    if (cy < top || cy > bot) return;
    n = Math.min(n, bot - cy + 1);
    for (int i = 0; i < n; i++) {
      System.arraycopy(scr, cy, scr, cy + 1, bot - cy);
      scr[cy] = blank();
    }
    cx = 0;
    pend = false;
  }

  void delLines(int n) {
    if (cy < top || cy > bot) return;
    n = Math.min(n, bot - cy + 1);
    for (int i = 0; i < n; i++) {
      System.arraycopy(scr, cy + 1, scr, cy, bot - cy);
      scr[bot] = blank();
    }
    cx = 0;
    pend = false;
  }

  void insChars(int n) {
    n = Math.min(n, cols - cx);
    if (n <= 0) return;
    Line l = scr[cy];
    int k = cols - cx - n;
    System.arraycopy(l.c, cx, l.c, cx + n, k);
    System.arraycopy(l.f, cx, l.f, cx + n, k);
    System.arraycopy(l.b, cx, l.b, cx + n, k);
    System.arraycopy(l.a, cx, l.a, cx + n, k);
    l.clr(cx, cx + n, curBg);
  }

  void delChars(int n) {
    n = Math.min(n, cols - cx);
    if (n <= 0) return;
    Line l = scr[cy];
    int k = cols - cx - n;
    System.arraycopy(l.c, cx + n, l.c, cx, k);
    System.arraycopy(l.f, cx + n, l.f, cx, k);
    System.arraycopy(l.b, cx + n, l.b, cx, k);
    System.arraycopy(l.a, cx + n, l.a, cx, k);
    l.clr(cols - n, cols, curBg);
  }

  void erDisp() {
    int m = nn == 0 ? 0 : par[0];
    switch (m) {
      case 0:
        scr[cy].clr(cx, cols, curBg);
        for (int i = cy + 1; i < rows; i++) scr[i].clr(0, cols, curBg);
        break;
      case 1:
        for (int i = 0; i < cy; i++) scr[i].clr(0, cols, curBg);
        scr[cy].clr(0, Math.min(cx + 1, cols), curBg);
        break;
      case 2:
        for (int i = 0; i < rows; i++) scr[i].clr(0, cols, curBg);
        break;
      case 3:
        sb.clear();
        off = 0;
        break;
      default: break;
    }
  }

  void erLine() {
    int m = nn == 0 ? 0 : par[0];
    if (m == 0) scr[cy].clr(cx, cols, curBg);
    else if (m == 1) scr[cy].clr(0, Math.min(cx + 1, cols), curBg);
    else if (m == 2) scr[cy].clr(0, cols, curBg);
  }

  void tabFwd(int n) {
    while (n-- > 0) {
      cx++;
      while (cx < cols - 1 && !tabs[cx]) cx++;
    }
    if (cx > cols - 1) cx = cols - 1;
    pend = false;
  }

  void tabBack(int n) {
    while (n-- > 0) {
      if (cx > 0) cx--;
      while (cx > 0 && !tabs[cx]) cx--;
    }
    pend = false;
  }
}
