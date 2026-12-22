package editor.app;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.ApplicationInfo;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.os.Bundle;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import dalvik.system.DexClassLoader;
import java.io.*;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

public class Game extends Activity {
  private static final String APK = "/sdcard/ISEKAI.apk";
  private Class<?> suara;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
      try (PrintWriter w = new PrintWriter("/sdcard/EditorPlugins/game/error.log")) {
        e.printStackTrace(w);
      } catch (IOException x) {}
      android.os.Process.killProcess(android.os.Process.myPid());
    });
    try {
      setContentView(muat());
    } catch (Throwable e) {
      StringWriter s = new StringWriter();
      e.printStackTrace(new PrintWriter(s));
      TextView t = new TextView(this);
      t.setText(s.toString());
      t.setTextIsSelectable(true);
      ScrollView sv = new ScrollView(this);
      sv.addView(t);
      setContentView(sv);
    }
  }

  private View muat() throws Exception {
    File apk = new File(getCodeCacheDir(), "game.apk");
    apk.delete();
    try (InputStream in = new FileInputStream(APK); OutputStream out = new FileOutputStream(apk)) {
      byte[] buf = new byte[65536];
      for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
    }
    apk.setReadOnly();

    ApplicationInfo ai = getPackageManager().getPackageArchiveInfo(apk.getPath(), 0).applicationInfo;
    ai.sourceDir = ai.publicSourceDir = apk.getPath();
    final Resources res = getPackageManager().getResourcesForApplication(ai);
    final ClassLoader cl = new DexClassLoader(apk.getPath(), getCodeCacheDir().getPath(), null,
        Activity.class.getClassLoader());

    Context c = new ContextWrapper(this) {
      @Override public AssetManager getAssets() { return res.getAssets(); }
      @Override public Resources getResources() { return res; }
      @Override public ClassLoader getClassLoader() { return cl; }
      @Override public Context getApplicationContext() { return this; }
    };

    Class<?> utama = cl.loadClass("game.Main");
    Constructor<?> k = cl.loadClass("game.Main$Layar").getDeclaredConstructor(utama, Context.class);
    k.setAccessible(true);
    View layar = (View) k.newInstance(utama.newInstance(), c);

    suara = cl.loadClass("game.Suara");
    panggil("mulai", c);
    return layar;
  }

  private void panggil(String nama, Object... arg) {
    if (suara == null) return;
    try {
      Method m = arg.length == 0 ? suara.getDeclaredMethod(nama)
          : suara.getDeclaredMethod(nama, Context.class);
      m.setAccessible(true);
      m.invoke(null, arg);
    } catch (Exception e) {
      android.util.Log.w("Game", e);
    }
  }

  @Override protected void onPause() { super.onPause(); panggil("jeda"); }

  @Override protected void onResume() { super.onResume(); panggil("lanjut"); }

  @Override protected void onDestroy() {
    panggil("lepas");
    super.onDestroy();
    android.os.Process.killProcess(android.os.Process.myPid());
  }
}
