package space.ethiam.pilote.core;

import com.jcraft.jsch.*;
import java.io.File;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Tunnel SSH inverse vers ngrok (adresse fixe) ou localhost.run (sans compte). Se reconnecte tout seul. */
public class Tunnel {
  public interface Listener {
    void url(String url);        // null = pas encore en ligne
    void state(String message);
    void detail(String line);    // pour le journal
    /** 1: l'adresse mene bien ici, -1: elle mene ailleurs, 0: injoignable. */
    int check(String base);
  }

  /** Empreintes d'hote: get renvoie null si jamais vu, put memorise la premiere. */
  public interface Pins { String get(String host); void put(String host, String fp); }

  static final Pattern LHR = Pattern.compile("((?:[a-z0-9-]+\\.)+(?:lhr\\.[a-z]{2,}|lhrtunnel\\.link)|(?<=https://)[a-z0-9-]+\\.localhost\\.run)(?=[^a-z0-9.-])", Pattern.CASE_INSENSITIVE);
  static final Pattern NGROK = Pattern.compile("https://([a-z0-9.-]+\\.ngrok[a-z0-9.-]*\\.[a-z]+)", Pattern.CASE_INSENSITIVE);
  static final Pattern ANSI = Pattern.compile("\u001b\\[[0-9;?]*[A-Za-z]");

  public String host, user, domain = "", command;
  public int sshPort = 22, remotePort;
  public long pingMs = 20000, checkMs = 120000;
  public Pattern urlPattern;
  public File key;             // null = sans cle
  private final int localPort;
  private final Pins pins;
  private final Listener on;
  private int attempt;
  private boolean verified;
  private volatile boolean closed;
  private volatile Session session;

  private Tunnel(int localPort, Pins pins, Listener on) { this.localPort = localPort; this.pins = pins; this.on = on; }

  public static Tunnel ngrok(int localPort, String domain, File key, Pins pins, Listener on) {
    Tunnel t = new Tunnel(localPort, pins, on);
    t.host = "connect.eu.ngrok-agent.com"; t.user = "v2"; t.remotePort = 443; t.command = "http";
    t.domain = cleanDomain(domain); t.key = key; t.urlPattern = NGROK;
    t.checkMs = 300000; // les requetes sont comptees chez ngrok
    return t;
  }

  public static Tunnel localhostRun(int localPort, Pins pins, Listener on) {
    Tunnel t = new Tunnel(localPort, pins, on);
    t.host = "localhost.run"; t.user = "nokey"; t.remotePort = 80; t.urlPattern = LHR;
    return t;
  }

  public static String cleanDomain(String d) {
    return d == null ? "" : d.trim().replaceFirst("(?i)^https?://", "").replaceFirst("/.*$", "").toLowerCase(java.util.Locale.ROOT);
  }

  public static void makeKey(File priv, File pub) throws Exception {
    KeyPair k = KeyPair.genKeyPair(new JSch(), KeyPair.RSA, 2048);
    k.writePrivateKey(priv.getPath());
    k.writePublicKey(pub.getPath(), "pilote");
    k.dispose();
  }

  public void start() {
    Thread t = new Thread("pilote-tunnel") {
      @Override public void run() {
        int wait = 2000;
        while (!closed) {
          long t0 = System.currentTimeMillis();
          try { on.state("Connexion à " + host + "..."); once(); on.state("Connexion coupée, nouvel essai..."); if (!closed) on.detail("Connexion coupée par le relais"); }
          catch (Exception e) { if (!closed) { on.state(explain(e)); on.detail(explain(e)); } }
          attempt++;
          if (closed) return;
          on.url(null);
          if (System.currentTimeMillis() - t0 > 60000) wait = 2000;
          for (int i = 0; i < wait / 100 && !closed; i++) McpServer.nap(100);
          wait = Math.min(60000, wait * 2);
        }
      }
    };
    t.setDaemon(true);
    t.start();
  }

  public void close() {
    closed = true;
    final Session s = session;
    if (s != null) new Thread() { @Override public void run() { s.disconnect(); } }.start();
  }

  private String explain(Exception e) {
    String m = String.valueOf(e.getMessage());
    if (m.contains("Auth fail") || m.contains("Auth cancel")) return "Clé SSH refusée par " + host + ". Ajoute la clé de Pilote dans ton compte.";
    if (m.contains("HostKey")) return "Le serveur " + host + " n'a pas l'identité attendue. Connexion refusée par sécurité.";
    if (m.contains("UnknownHost")) return "Pas d'accès à Internet, nouvel essai...";
    return "Tunnel: " + m;
  }

  private void once() throws Exception {
    JSch j = new JSch();
    if (key != null) j.addIdentity(key.getPath());
    j.setHostKeyRepository(new Pinned());
    final Session s = j.getSession(user, host, sshPort);
    session = s;
    if (closed) return;
    Properties p = new Properties();
    p.put("StrictHostKeyChecking", "yes");
    p.put("PreferredAuthentications", key != null ? "publickey" : "none,password,keyboard-interactive");
    s.setConfig(p);
    if (key == null) s.setPassword("");
    try {
      s.connect(20000);
      on.detail("Connecté à " + host);
      // La demande de port et la commande partent en parallele: certains relais ne repondent a l'une qu'apres l'autre.
      final Exception[] err = new Exception[1];
      Thread fwd = new Thread() {
        @Override public void run() {
          try { s.setPortForwardingR(domain.length() == 0 ? null : domain, remotePort, "127.0.0.1", localPort); }
          catch (Exception e) { err[0] = e; }
        }
      };
      fwd.start();
      fwd.join(1500);
      Channel c;
      // Sans commande imposee, on alterne terminal et sortie JSON si le premier essai ne donne pas d'adresse.
      String cmd = command != null ? command : attempt % 2 == 1 ? "--output json" : null;
      if (cmd != null) { c = s.openChannel("exec"); ((ChannelExec) c).setCommand(cmd); }
      else c = s.openChannel("shell");
      InputStream in = c.getInputStream();
      c.connect(20000);
      StringBuilder text = new StringBuilder();
      byte[] b = new byte[4096];
      boolean live = false;
      String shown = null;
      int lost = 0;
      long t0 = System.currentTimeMillis(), lastPing = t0, lastCheck = t0;
      while (!closed && s.isConnected()) {
        while (in.available() > 0) {
          int n = in.read(b);
          if (n < 0) break;
          text.append(new String(b, 0, n, "UTF-8"));
          if (text.length() > 20000) text.delete(0, 10000);
          String clean = ANSI.matcher(text).replaceAll("");
          String u = null;
          Matcher m = urlPattern.matcher(clean);
          while (m.find()) if (isTunnel(m.group(1))) u = m.group(1);
          if (u != null && domain.length() == 0) { if (!u.equals(shown)) { publish(u); shown = u; lastCheck = System.currentTimeMillis(); } live = true; }
        }
        if (!fwd.isAlive() && !live) {
          if (err[0] != null) throw new Exception("le relais a refusé d'ouvrir l'adresse" + (domain.length() > 0 ? " " + domain : "") + tail(text));
          if (domain.length() > 0) { publish(domain); shown = domain; live = true; lastCheck = System.currentTimeMillis(); }
        }
        if (!live && System.currentTimeMillis() - t0 > 25000) throw new Exception("le relais n'a pas donné d'adresse" + tail(text));
        // Le relais ne repond pas toujours aux keepalive SSH: on lui parle sans rien attendre,
        // et on juge la connexion sur la seule chose qui compte, l'adresse publique.
        long now = System.currentTimeMillis();
        if (now - lastPing > pingMs) { s.sendIgnore(); lastPing = now; }
        if (live && verified && now - lastCheck > (lost > 0 ? 5000 : checkMs)) {
          lost = on.check("https://" + shown) == 1 ? 0 : lost + 1;
          lastCheck = System.currentTimeMillis();
          if (lost >= 3) throw new Exception("l'adresse ne répond plus");
        }
        if (c.isClosed() && in.available() == 0) throw new Exception("le relais a fermé la session" + tail(text));
        McpServer.nap(150);
      }
    } finally {
      s.disconnect();
    }
  }

  /** On ne montre une adresse qu'apres avoir verifie qu'elle revient sur ce telephone. */
  private void publish(String h) throws Exception {
    on.state("Vérification de l'adresse...");
    int r = 0;
    for (int i = 0; i < 6 && r != 1 && !closed; i++) { if (i > 0) McpServer.nap(2000); r = on.check("https://" + h); }
    if (closed) return;
    if (r < 0) throw new Exception("l'adresse " + h + " ne mène pas à ce téléphone");
    verified = r == 1;
    on.url("https://" + h);
    on.state(r == 1 ? "En ligne" : "En ligne, adresse non vérifiée");
    on.detail((r == 1 ? "En ligne, adresse vérifiée: " : "En ligne, adresse non vérifiée: ") + h);
  }

  static boolean isTunnel(String h) {
    h = h.toLowerCase(java.util.Locale.ROOT);
    return !h.equals("app.lhr.life") && !h.equals("admin.localhost.run") && !h.equals("www.localhost.run") && !h.startsWith("dashboard.") && !h.startsWith("docs.");
  }

  private static String tail(StringBuilder t) {
    String s = ANSI.matcher(t).replaceAll("").trim().replaceAll("\\s+", " ");
    return s.length() == 0 ? "" : ": " + (s.length() > 200 ? s.substring(s.length() - 200) : s);
  }

  static String fingerprint(byte[] k) {
    try { return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(k)); }
    catch (Exception e) { throw new RuntimeException(e); }
  }

  private class Pinned implements HostKeyRepository {
    @Override public int check(String h, byte[] k) {
      String fp = fingerprint(k), known = pins.get(host);
      if (known == null) { pins.put(host, fp); return OK; }
      return known.equals(fp) ? OK : CHANGED;
    }
    @Override public void add(HostKey k, UserInfo u) {}
    @Override public void remove(String h, String t) {}
    @Override public void remove(String h, String t, byte[] k) {}
    @Override public String getKnownHostsRepositoryID() { return "pilote"; }
    @Override public HostKey[] getHostKey() { return new HostKey[0]; }
    @Override public HostKey[] getHostKey(String h, String t) { return new HostKey[0]; }
  }
}
