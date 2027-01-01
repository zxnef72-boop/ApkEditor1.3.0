package tpl.web;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.*;
import android.widget.FrameLayout;
import java.io.*;

public class WebMain extends Activity {
  static final String KATA = "(slot|gacor|maxwin|togel|toto|judi|casino|kasino|sbobet|poker|jackpot|scatter|bet[0-9]+|[0-9]+bet|doubleclick|googlesyndication|popads|popcash|propeller|adsterra|onclickads|exoclick|juicyads|highperformanceformat|effectivecpm)";
  static final java.util.regex.Pattern BURUK = java.util.regex.Pattern.compile(KATA);
  WebView w;
  FrameLayout akar;
  View video;
  WebChromeClient.CustomViewCallback tutup;
  String url = "", rumah = "";
  boolean full, blok, sudahMuat;

  static String situs(String h) {
    if (h == null) return "";
    String[] p = h.toLowerCase().split("[.]");
    int n = p.length;
    if (n < 2) return h;
    int ambil = n > 2 && p[n - 1].length() == 2 && p[n - 2].length() <= 3 ? 3 : 2;
    String r = p[n - ambil];
    for (int i = n - ambil + 1; i < n; i++) r += "." + p[i];
    return r;
  }

  boolean buruk(String h) {
    return h != null && !situs(h).equals(rumah) && BURUK.matcher(h.toLowerCase()).find();
  }

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    try (BufferedReader r = new BufferedReader(new InputStreamReader(getAssets().open("config.txt"), "UTF-8"))) {
      url = r.readLine();
      full = "1".equals(r.readLine());
      blok = "1".equals(r.readLine());
    } catch (IOException e) {}
    if (url == null || url.isEmpty()) url = "file:///android_asset/index.html";
    rumah = situs(android.net.Uri.parse(url).getHost());

    akar = new FrameLayout(this);
    w = new WebView(this);
    akar.addView(w);
    WebSettings s = w.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setSupportMultipleWindows(blok);
    s.setJavaScriptCanOpenWindowsAutomatically(false);

    w.setWebViewClient(new WebViewClient() {
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest q) {
        String sk = q.getUrl().getScheme();
        String lokal = "file:///android_asset/";
        if ("file".equals(sk)) return !url.startsWith(lokal) || !q.getUrl().toString().startsWith(lokal);
        if (!"http".equals(sk) && !"https".equals(sk)) return true;
        if (!blok) return false;
        String h = q.getUrl().getHost();
        if (buruk(h)) return true;
        return q.isForMainFrame() && sudahMuat && !rumah.isEmpty() && !situs(h).equals(rumah);
      }

      @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest q) {
        if (blok && buruk(q.getUrl().getHost()))
          return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
        return null;
      }

      @Override public void onPageFinished(WebView v, String u) {
        if (!sudahMuat) {
          sudahMuat = true;
          rumah = situs(android.net.Uri.parse(u).getHost());
        }
        if (!blok) return;
        v.evaluateJavascript("(function(){if(window.__blok)return;window.__blok=1;"
            + "var r=new RegExp('" + KATA + "','i'),d='" + rumah + "';"
            + "function s(){document.querySelectorAll('a[href]').forEach(function(a){"
            + "var h=a.hostname||'';if(!h||h==d||h.endsWith('.'+d))return;"
            + "var i=a.querySelector('img');"
            + "if(i||r.test(h))a.style.setProperty('display','none','important')})}"
            + "s();setInterval(s,1500)})()", null);
      }
    });

    w.setWebChromeClient(new WebChromeClient() {
      @Override public void onShowCustomView(View v, CustomViewCallback c) {
        video = v;
        tutup = c;
        akar.addView(v, new ViewGroup.LayoutParams(-1, -1));
        layar(true);
      }

      @Override public void onHideCustomView() {
        if (video == null) return;
        akar.removeView(video);
        video = null;
        tutup.onCustomViewHidden();
        layar(full);
      }
    });

    setContentView(akar);
    layar(full);
    w.loadUrl(url);
  }

  int atas = 0xFFFFFFFF, bawah = 0xFFFFFFFF;
  final android.os.Handler jam = new android.os.Handler();
  final Runnable cek = new Runnable() {
    @Override public void run() {
      w.evaluateJavascript("(function(){function c(y){var e=document.elementFromPoint(innerWidth/2,y);"
          + "while(e){var m=getComputedStyle(e).backgroundColor.match(/[0-9.]+/g);"
          + "if(m&&(m.length<4||+m[3]>0.9))return m.slice(0,3).join(',');e=e.parentElement}return '255,255,255'}"
          + "return c(1)+';'+c(innerHeight-2)})()", r -> {
        try {
          String[] p = r.replace("\"", "").split(";");
          int x = warna(p[0]), y = warna(p[1]);
          if (x != atas || y != bawah) { atas = x; bawah = y; layar(full); }
        } catch (Exception e) {}
      });
      jam.postDelayed(this, 700);
    }
  };

  static int warna(String s) {
    String[] p = s.split(",");
    return 0xFF000000 | Integer.parseInt(p[0].trim()) << 16 | Integer.parseInt(p[1].trim()) << 8 | Integer.parseInt(p[2].trim());
  }

  static boolean terang(int c) {
    return (299 * (c >> 16 & 255) + 587 * (c >> 8 & 255) + 114 * (c & 255)) / 1000 > 150;
  }

  void layar(boolean penuh) {
    boolean tonton = video != null;
    if (android.os.Build.VERSION.SDK_INT >= 28) {
      try {
        android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.getClass().getField("layoutInDisplayCutoutMode").setInt(lp, tonton ? 1 : 0);
        getWindow().setAttributes(lp);
      } catch (Exception e) {}
    }
    int f = 0;
    if (tonton) {
      f = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
    } else {
      getWindow().addFlags(0x80000000);
      getWindow().setStatusBarColor(atas);
      if (terang(atas)) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
      boolean bisa = android.os.Build.VERSION.SDK_INT >= 26;
      getWindow().setNavigationBarColor(bisa || !terang(bawah) ? bawah : 0xFF000000);
      if (bisa && terang(bawah)) f |= 0x10;
    }
    getWindow().getDecorView().setSystemUiVisibility(f);
  }

  @Override protected void onResume() {
    super.onResume();
    jam.post(cek);
  }

  @Override protected void onPause() {
    jam.removeCallbacks(cek);
    super.onPause();
  }

  @Override public void onWindowFocusChanged(boolean f) {
    super.onWindowFocusChanged(f);
    if (f) layar(full || video != null);
  }

  @Override public void onBackPressed() {
    if (video != null) w.getWebChromeClient().onHideCustomView();
    else if (w.canGoBack()) w.goBack();
    else super.onBackPressed();
  }
}
