package editor.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

public class TermService extends Service {
  static Runnable onExit;
  static final String CH = "editor_term";
  static final String ACT_EXIT = "editor.app.EXIT";

  static void mulai(Context c) {
    Intent i = new Intent(c, TermService.class);
    if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
    else c.startService(i);
  }

  static void henti(Context c) {
    c.stopService(new Intent(c, TermService.class));
  }

  @Override public IBinder onBind(Intent i) { return null; }

  @Override public int onStartCommand(Intent in, int fl, int id) {
    if (in != null && ACT_EXIT.equals(in.getAction())) {
      Main.matiSemua();
      final Runnable r = onExit;
      stopForeground(true);
      stopSelf();
      if (r != null) new Handler(Looper.getMainLooper()).post(r);
      return START_NOT_STICKY;
    }
    try {
      startForeground(1, notif());
      
    } catch (Throwable t) {
      android.widget.Toast.makeText(getApplicationContext(), "Service gagal: " + t, android.widget.Toast.LENGTH_LONG).show();
    }
    return START_NOT_STICKY;
  }

  Notification notif() {
    Notification.Builder b;
    if (Build.VERSION.SDK_INT >= 26) {
      NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
      nm.createNotificationChannel(new NotificationChannel(CH, "Terminal", NotificationManager.IMPORTANCE_LOW));
      b = new Notification.Builder(this, CH);
    } else {
      b = new Notification.Builder(this);
    }
    Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
    PendingIntent po = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT);
    Intent ex = new Intent(this, TermService.class).setAction(ACT_EXIT);
    PendingIntent pe = PendingIntent.getService(this, 1, ex, PendingIntent.FLAG_UPDATE_CURRENT);
    b.setSmallIcon(getApplicationInfo().icon)
      .setContentTitle("Editor")
      .setContentText("Terminal berjalan")
      .setContentIntent(po)
      .setOngoing(true)
      .addAction(0, "Exit", pe);
    return b.build();
  }
}
