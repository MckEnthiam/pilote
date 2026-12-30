package space.ethiam.pilote;

import android.app.*;
import android.content.*;
import android.net.wifi.WifiManager;
import android.os.*;

/** Service de premier plan: sans lui, Samsung coupe le reseau de Pilote des qu'on change d'appli. */
public class KeepAlive extends Service {
  static final String STOP = "stop", CHANNEL = "pilote";
  private static volatile boolean wanted, up;
  private PowerManager.WakeLock cpu;
  private WifiManager.WifiLock wifi;

  static void begin(Context c) {
    wanted = true;
    if (up) return;
    Intent i = new Intent(c, KeepAlive.class);
    try { Context.class.getMethod("startForegroundService", Intent.class).invoke(c, i); }
    catch (Exception e) { up = false; } // Android refuse parfois en arriere-plan: Pilote continue sans
  }

  static void end(Context c) {
    wanted = false;
    if (up) c.stopService(new Intent(c, KeepAlive.class));
  }

  @Override public IBinder onBind(Intent i) { return null; }

  @Override public int onStartCommand(Intent i, int flags, int id) {
    if (i != null && STOP.equals(i.getAction())) {
      PilotService s = PilotService.me;
      if (s != null) { s.log("Arrêté depuis la notification"); s.stop(); }
      wanted = false;
    }
    startForeground(1, note());
    up = true;
    if (!wanted) { stopSelf(); return START_NOT_STICKY; }
    if (cpu == null) {
      cpu = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pilote:tunnel");
      cpu.acquire();
      wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "pilote:tunnel");
      wifi.acquire();
    }
    return START_NOT_STICKY;
  }

  @Override public void onDestroy() {
    up = false;
    if (cpu != null && cpu.isHeld()) cpu.release();
    if (wifi != null && wifi.isHeld()) wifi.release();
    super.onDestroy();
  }

  // API 26 par reflexion: le projet se compile avec les classes d'Android 6
  private Notification note() {
    Notification.Builder b;
    try {
      Class<?> ch = Class.forName("android.app.NotificationChannel");
      Object c = ch.getConstructor(String.class, CharSequence.class, int.class).newInstance(CHANNEL, "Pilote en marche", 2);
      NotificationManager.class.getMethod("createNotificationChannel", ch).invoke(getSystemService(NOTIFICATION_SERVICE), c);
      b = Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(this, CHANNEL);
    } catch (Exception e) { b = new Notification.Builder(this); }
    int f = PendingIntent.FLAG_UPDATE_CURRENT | 0x04000000 /* FLAG_IMMUTABLE */;
    PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), f);
    PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, KeepAlive.class).setAction(STOP), f);
    return b.setSmallIcon(R.drawable.ic_note).setContentTitle("Pilote est en marche").setContentText("Claude peut utiliser ce téléphone")
        .setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null, "Arrêter", stop).build()).build();
  }
}
