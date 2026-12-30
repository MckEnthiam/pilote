package space.ethiam.pilote;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import java.io.File;
import java.net.*;
import java.security.SecureRandom;
import java.util.*;
import space.ethiam.pilote.core.Tunnel;

/** Reglages enregistres sur le telephone. */
final class Config implements Tunnel.Pins {
  static final String NGROK = "ngrok", QUICK = "quick", LAN = "lan";
  /** Fragments de nom de paquet ou de nom d'appli que Claude ne peut ni lire ni toucher. */
  static final String BLOCKED = "bank\nbanque\nbanking\nwallet\npaypal\nmoney\nflooz\nmixx\ncom.wave.\nauthenticator\n1password\nbitwarden\nlastpass\ndashlane\nkeepass\nprotonpass\nproton.android.pass";
  static final String EU_KEY = "SHA256:OeywYk1/2w9cOg8Q3FjbsMOe2Hc9CvxbyBhDdUBBOlQ"; // publiee dans la doc ngrok

  private final Context c;
  final SharedPreferences p;

  Config(Context c) { this.c = c; p = c.getSharedPreferences("pilote", Context.MODE_PRIVATE); }

  String token() {
    String t = p.getString("token", "");
    return t.length() == 0 ? newToken() : t;
  }

  String newToken() {
    byte[] b = new byte[24];
    new SecureRandom().nextBytes(b);
    StringBuilder s = new StringBuilder();
    for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x));
    SharedPreferences.Editor e = p.edit().putString("token", s.toString()).remove("pin:localhost.run");
    e.commit();
    return s.toString();
  }

  String mode() { return p.getString("mode", QUICK); }
  String domain() { return p.getString("domain", ""); }
  String blocked() { return p.getString("blocked", BLOCKED); }
  void set(String k, String v) { p.edit().putString(k, v).apply(); }

  /** Le controle survit a un redemarrage du service, pas a un redemarrage du telephone. */
  private int boot() { return Settings.Global.getInt(c.getContentResolver(), "boot_count", 0); }
  boolean armed() { return p.getInt("armedBoot", -1) == boot(); }
  void arm(boolean on) { p.edit().putInt("armedBoot", on ? boot() : -1).commit(); }

  void log(String l) {
    String s = l + "\n" + p.getString("log", "");
    String[] x = s.split("\n");
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < x.length && i < 40; i++) b.append(x[i]).append('\n');
    p.edit().putString("log", b.toString()).commit();
  }

  File key() { return new File(c.getFilesDir(), "ssh_key"); }
  File pub() { return new File(c.getFilesDir(), "ssh_key.pub"); }

  @Override public String get(String host) {
    if (host.equals("connect.eu.ngrok-agent.com")) return EU_KEY;
    return p.getString("pin:" + host, null);
  }
  @Override public void put(String host, String fp) { set("pin:" + host, fp); }

  static String lanIp() {
    String other = null;
    try {
      for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
        if (!n.isUp() || n.isLoopback()) continue;
        for (InetAddress a : Collections.list(n.getInetAddresses())) {
          if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
          if (n.getName().startsWith("wlan") || n.getName().startsWith("ap")) return a.getHostAddress();
          other = a.getHostAddress();
        }
      }
    } catch (SocketException ignored) {}
    return other;
  }
}
