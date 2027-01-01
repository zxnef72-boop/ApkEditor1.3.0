package editor.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import java.io.File;

/* Pairing dan sambung Wireless debugging lewat notifikasi, port dicari otomatis. */
public class AdbService extends Service {
  static final String PAIR = "editor.app.ADB_PAIR";
  static final String SAMBUNG = "editor.app.ADB_SAMBUNG";
  static final String KODE = "editor.app.ADB_KODE";
  static final String STOP = "editor.app.ADB_STOP";
  static final String CH = "editor_adb";
  static Runnable selesai;

  final Handler h = new Handler(Looper.getMainLooper());
  NsdManager nsd;
  NsdManager.DiscoveryListener cari;
  int ronde;
  int port;
  boolean memeriksa;
  int coba;
  final java.util.HashSet<Integer> ditolak = new java.util.HashSet<Integer>();

  static void kirim(Context c, String aksi) {
    Intent i = new Intent(c, AdbService.class).setAction(aksi);
    if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
    else c.startService(i);
  }

  static synchronized String jalan(Context ctx, String... arg) {
    try {
      File dasar = ctx.getFilesDir(), dir = new File(dasar, "adb");
      dir.mkdirs();
      if (!new File(dir, "adb").exists()) {
        for (String n : ctx.getAssets().list("pd/adb")) {
          File f = new File(dir, n);
          java.io.InputStream in = ctx.getAssets().open("pd/adb/" + n);
          java.io.FileOutputStream out = new java.io.FileOutputStream(f);
          byte[] buf = new byte[65536];
          int r;
          while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
          out.close();
          in.close();
          f.setExecutable(true);
        }
      }
      File skrip = new File(dasar, "adb.sh");
      String s = "export HOME=" + dasar + " TMPDIR=" + dir + " LD_LIBRARY_PATH=" + dir
        + " ANDROID_ADB_SERVER_PORT=5038\nexec " + dir + "/adb \"$@\"\n";
      java.io.FileOutputStream o = new java.io.FileOutputStream(skrip);
      o.write(s.getBytes("UTF-8"));
      o.close();
      File hasil = File.createTempFile("adb", ".txt", dir);
      java.util.List<String> c = new java.util.ArrayList<String>();
      c.add("/system/bin/sh");
      c.add("-c");
      c.add("o=\"$1\"; shift; /system/bin/sh \"$@\" > \"$o\" 2>&1");
      c.add("sh");
      c.add(hasil.getAbsolutePath());
      c.add(skrip.getAbsolutePath());
      for (String a : arg) c.add(a);
      new ProcessBuilder(c).start().waitFor();
      java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(hasil));
      StringBuilder b = new StringBuilder();
      String ln;
      while ((ln = br.readLine()) != null) b.append(ln).append('\n');
      br.close();
      hasil.delete();
      return b.toString();
    } catch (Exception e) {
      return "Gagal: " + e.getMessage();
    }
  }

  @Override public IBinder onBind(Intent i) { return null; }

  @Override public int onStartCommand(Intent in, int fl, int id) {
    String aksi = in == null ? null : in.getAction();
    if (PAIR.equals(aksi)) {
      mulaiCari("_adb-tls-pairing._tcp", "Mencari layanan pairing", "Buka Wireless debugging, pilih kode penyambungan", 300000);
    } else if (SAMBUNG.equals(aksi)) {
      coba = 0;
      ditolak.clear();
      mulaiCari("_adb-tls-connect._tcp", "Mencari port ADB", "Pastikan Wireless debugging menyala", 30000);
    } else if (KODE.equals(aksi)) {
      Bundle b = RemoteInput.getResultsFromIntent(in);
      CharSequence k = b == null ? null : b.getCharSequence("kode");
      if (k != null && port > 0) pairing(k.toString().trim(), port);
      else tamat("Pairing gagal", "Kode atau port tidak terbaca, ulangi");
    } else {
      ronde++;
      berhentiCari();
      stopForeground(true);
      stopSelf();
    }
    return START_NOT_STICKY;
  }

  void mulaiCari(final String tipe, String judul, String isi, int batas) {
    berhentiCari();
    final int r = ++ronde;
    port = 0;
    memeriksa = false;
    startForeground(2, notif(judul, isi, false, true));
    nsd = (NsdManager) getSystemService(Context.NSD_SERVICE);
    cari = new NsdManager.DiscoveryListener() {
      public void onDiscoveryStarted(String t) {}
      public void onDiscoveryStopped(String t) {}
      public void onServiceLost(NsdServiceInfo s) {}
      public void onStartDiscoveryFailed(String t, int e) { h.post(() -> { if (r == ronde) tamat("Gagal mencari", "Kode error " + e); }); }
      public void onStopDiscoveryFailed(String t, int e) {}
      public void onServiceFound(NsdServiceInfo s) { h.post(() -> periksa(s, tipe, r)); }
    };
    nsd.discoverServices(tipe, NsdManager.PROTOCOL_DNS_SD, cari);
    h.postDelayed(() -> { if (r == ronde) tamat("Waktu habis", "Layanan tidak ketemu, cek Wi-Fi dan Wireless debugging"); }, batas);
  }

  void periksa(final NsdServiceInfo s, final String tipe, final int r) {
    if (r != ronde) return;
    if (memeriksa) {
      h.postDelayed(() -> periksa(s, tipe, r), 500);
      return;
    }
    memeriksa = true;
    nsd.resolveService(s, new NsdManager.ResolveListener() {
      public void onResolveFailed(NsdServiceInfo i, int e) { h.post(() -> memeriksa = false); }
      public void onServiceResolved(final NsdServiceInfo i) {
        h.post(() -> {
          memeriksa = false;
          if (r != ronde || !punyaSendiri(i)) return;
          port = i.getPort();
          if (tipe.contains("pairing")) {
            lihat(notif("Layanan pairing ketemu", "Ketik 6 angka kode", true, true));
          } else if (!ditolak.contains(port)) {
            sambung(port);
          }
        });
      }
    });
  }

  boolean punyaSendiri(NsdServiceInfo i) {
    try {
      return java.net.NetworkInterface.getByInetAddress(i.getHost()) != null;
    } catch (Exception e) {
      return false;
    }
  }

  void berhentiCari() {
    h.removeCallbacksAndMessages(null);
    if (nsd != null && cari != null) {
      try { nsd.stopServiceDiscovery(cari); } catch (Exception e) {}
    }
    cari = null;
  }

  void pairing(final String kode, final int p) {
    berhentiCari();
    final int r = ++ronde;
    lihat(notif("Pairing...", "Tunggu sebentar", false, true));
    new Thread(() -> {
      final String out = jalan(this, "pair", "localhost:" + p, kode);
      h.post(() -> {
        if (r != ronde) return;
        if (out.contains("Successfully paired")) {
          coba = 0;
          ditolak.clear();
          mulaiCari("_adb-tls-connect._tcp", "Pairing berhasil", "Menyambungkan...", 30000);
        } else tamat("Pairing gagal", out.trim());
      });
    }).start();
  }

  void sambung(final int p) {
    berhentiCari();
    final int r = ++ronde;
    lihat(notif("Menyambungkan...", "Port " + p, false, true));
    new Thread(() -> {
      String hasil = jalan(this, "connect", "localhost:" + p);
      if (!hasil.contains("connected to")) {
        try { Thread.sleep(2000); } catch (InterruptedException e) {}
        if (r == ronde) hasil = jalan(this, "connect", "localhost:" + p);
      }
      final String out = hasil;
      h.post(() -> {
        if (r != ronde) return;
        if (out.contains("connected to")) nyalakanNsh(p);
        else if (!out.contains("authenticate") && ++coba < 4) {
          ditolak.add(p);
          mulaiCari("_adb-tls-connect._tcp", "Mencoba lagi", "Port " + p + " ditolak, mencari yang lain", 20000);
        } else tamat("Gagal sambung", "Kalau belum pernah, tekan Pairing dulu. " + out.trim());
      });
    }).start();
  }

  void nyalakanNsh(final int p) {
    berhentiCari();
    final int r = ++ronde;
    lihat(notif("Menyalakan server nsh...", "Tunggu sebentar", false, true));
    new Thread(() -> {
      final String err = mulaiServer(p);
      h.post(() -> {
        if (r != ronde) return;
        if (err == null) tamat("ADB tersambung", "Server aktif. Di Terminal Android ketik: nsh id");
        else tamat("Server nsh gagal", err);
      });
    }).start();
  }

  String mulaiServer(int p) {
    try {
      java.security.SecureRandom acak = new java.security.SecureRandom();
      byte[] b = new byte[24];
      acak.nextBytes(b);
      StringBuilder t = new StringBuilder();
      for (byte x : b) t.append(String.format("%02x", x & 255));
      int nomor = 20000 + acak.nextInt(40000);
      File conf = new File(getFilesDir(), "nsh.conf");
      conf.delete();
      String alamat = "localhost:" + p;
      jalan(this, "-s", alamat, "shell", "pkill -f 'editor.app.NshServe[r]'; rm -f /data/local/tmp/nsh.log");
      String out = jalan(this, "-s", alamat, "shell", "echo " + t + " | CLASSPATH='" + getPackageCodePath()
        + "' nohup setsid app_process /system/bin editor.app.NshServer " + nomor + " '" + getApplicationInfo().nativeLibraryDir + "' >/data/local/tmp/nsh.log 2>&1 & "
        + "for i in 1 2 3 4 5 6 7 8; do grep -q NSH /data/local/tmp/nsh.log 2>/dev/null && break; sleep 1; done; cat /data/local/tmp/nsh.log");
      if (!out.contains("NSH OK " + nomor)) return "Server tidak menjawab. " + out.trim();
      java.io.FileOutputStream o = new java.io.FileOutputStream(conf);
      o.write((nomor + " " + t + "\n").getBytes("UTF-8"));
      o.close();
      return null;
    } catch (Exception e) {
      return "Gagal: " + e.getMessage();
    }
  }

  void tamat(String judul, String isi) {
    ronde++;
    berhentiCari();
    stopForeground(true);
    ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).notify(3, notif(judul, isi, false, false));
    android.widget.Toast.makeText(getApplicationContext(), judul, android.widget.Toast.LENGTH_LONG).show();
    if (selesai != null) selesai.run();
    stopSelf();
  }

  void lihat(Notification n) {
    ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).notify(2, n);
  }

  Notification notif(String judul, String isi, boolean isianKode, boolean jalanTerus) {
    Notification.Builder b;
    if (Build.VERSION.SDK_INT >= 26) {
      NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
      nm.createNotificationChannel(new NotificationChannel(CH, "ADB", NotificationManager.IMPORTANCE_HIGH));
      b = new Notification.Builder(this, CH);
    } else {
      b = new Notification.Builder(this);
    }
    b.setSmallIcon(getApplicationInfo().icon)
      .setContentTitle(judul)
      .setContentText(isi)
      .setStyle(new Notification.BigTextStyle().bigText(isi))
      .setOngoing(jalanTerus);
    if (isianKode) {
      PendingIntent pk = PendingIntent.getService(this, 2, new Intent(this, AdbService.class).setAction(KODE), PendingIntent.FLAG_UPDATE_CURRENT);
      RemoteInput ri = new RemoteInput.Builder("kode").setLabel("Kode pairing").build();
      b.addAction(new Notification.Action.Builder(0, "Isi kode", pk).addRemoteInput(ri).build());
    }
    if (jalanTerus) {
      PendingIntent ps = PendingIntent.getService(this, 3, new Intent(this, AdbService.class).setAction(STOP), PendingIntent.FLAG_UPDATE_CURRENT);
      b.addAction(0, "Berhenti", ps);
    }
    return b.build();
  }
}
