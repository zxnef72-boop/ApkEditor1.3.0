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

  void layar(boolean penuh) {
    if (android.os.Build.VERSION.SDK_INT >= 28) {
      try {
        android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.getClass().getField("layoutInDisplayCutoutMode").setInt(lp, penuh ? 1 : 0);
        getWindow().setAttributes(lp);
      } catch (Exception e) {}
    }
    getWindow().getDecorView().setSystemUiVisibility(penuh
        ? View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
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
