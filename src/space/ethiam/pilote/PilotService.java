package space.ethiam.pilote;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.*;
import android.view.accessibility.*;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.concurrent.*;
import space.ethiam.pilote.core.*;

/** Les yeux et les mains: lit l'ecran, fait les gestes, et heberge le serveur MCP. */
public class PilotService extends AccessibilityService implements Phone {
  static final int PORT = 8765;
  static volatile PilotService me;

  // Etat affiche par MainActivity
  static volatile String url, state = "Arrêté";
  static final List<String> history = Collections.synchronizedList(new LinkedList<String>());

  private final Handler ui = new Handler(Looper.getMainLooper());
  private Config cfg;
  private HttpServer http;
  private Tunnel tunnel;
  private volatile boolean armed;
  private volatile Screen current;
  private volatile long lastEvent, lastCall;
  private View pill;

  @Override protected void onServiceConnected() {
    cfg = new Config(this);
    me = this;
    for (String l : cfg.p.getString("log", "").split("\n")) if (history.size() < 40 && l.length() > 0) history.add(l);
    traceCrashes();
    if (cfg.armed()) { log("Service relancé par Android"); start(); }
  }

  @Override public void onAccessibilityEvent(AccessibilityEvent e) { lastEvent = SystemClock.uptimeMillis(); }
  @Override public void onInterrupt() {}
  @Override public boolean onUnbind(Intent i) { shutdown(); KeepAlive.end(this); me = null; return super.onUnbind(i); }
  @Override public void onDestroy() { shutdown(); me = null; super.onDestroy(); }

  /** Un plantage laisse une ligne dans l'activite, sinon il passerait inapercu. */
  private void traceCrashes() {
    final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
    if (old instanceof Tracer) return;
    Thread.setDefaultUncaughtExceptionHandler(new Tracer(new Config(getApplicationContext()), old));
  }

  private static final class Tracer implements Thread.UncaughtExceptionHandler {
    final Config cfg;
    final Thread.UncaughtExceptionHandler old;
    Tracer(Config c, Thread.UncaughtExceptionHandler o) { cfg = c; old = o; }
    @Override public void uncaughtException(Thread t, Throwable e) {
      try {
        StackTraceElement[] s = e.getStackTrace();
        cfg.log(stamp("Plantage: " + e + (s.length > 0 ? " à " + s[0] : "")));
      } catch (Throwable ignored) {}
      if (old != null) old.uncaughtException(t, e);
    }
  }

  // ---- Marche / arret ----

  boolean running() { return armed; }

  synchronized void start() {
    shutdown();
    KeepAlive.begin(this);
    armed = true;
    cfg.arm(true);
    final String token = cfg.token(), mode = cfg.mode();
    state = "Démarrage...";
    new Thread("pilote-start") {
      @Override public void run() {
        synchronized (PilotService.this) {
          if (!armed || http != null) return;
          try { http = open(token, mode.equals(Config.LAN), PORT); }
          catch (java.io.IOException busy) {
            try { http = open(token, mode.equals(Config.LAN), 0); }
            catch (java.io.IOException e) { state = "Impossible d'ouvrir le serveur: " + e.getMessage(); return; }
          }
          if (mode.equals(Config.LAN)) {
            String ip = Config.lanIp();
            url = ip == null ? null : "http://" + ip + ":" + http.port() + "/" + token + "/mcp";
            state = ip == null ? "Connecte le téléphone au Wi-Fi, puis redémarre" : "En ligne sur le Wi-Fi";
            return;
          }
          final Tunnel[] self = new Tunnel[1];
          final HttpServer server = http;
          Tunnel.Listener l = new Tunnel.Listener() {
            @Override public void url(String u) { if (tunnel == self[0]) url = u == null ? null : u + "/" + token + "/mcp"; }
            @Override public void state(String m) { if (tunnel == self[0]) state = m; }
            @Override public int check(String base) { return server.check(base); }
            @Override public void detail(String m) { if (tunnel == self[0]) log(m); }
          };
          try {
            if (mode.equals(Config.NGROK)) {
              if (!cfg.key().exists()) Tunnel.makeKey(cfg.key(), cfg.pub());
              tunnel = Tunnel.ngrok(http.port(), cfg.domain(), cfg.key(), cfg, l);
            } else tunnel = Tunnel.localhostRun(http.port(), cfg, l);
          } catch (Exception e) { state = "Clé SSH: " + e.getMessage(); return; }
          self[0] = tunnel;
          tunnel.start();
        }
      }
    }.start();
  }

  private HttpServer open(String token, boolean lan, int port) throws java.io.IOException {
    return new HttpServer(new McpServer(this), token, lan, port);
  }

  /** Arret demande par l'utilisateur: le plan en cours s'interrompt a l'etape suivante. */
  void stop() {
    armed = false;
    cfg.arm(false);
    new Thread() { @Override public void run() { synchronized (PilotService.this) { if (!armed) { shutdown(); KeepAlive.end(PilotService.this); } } } }.start();
  }

  private synchronized void shutdown() {
    armed = false;
    if (tunnel != null) tunnel.close();
    if (http != null) http.close();
    tunnel = null;
    http = null;
    url = null;
    state = "Arrêté";
    ui.post(new Runnable() { @Override public void run() { hidePill(); } });
  }

  // ---- Bandeau "Claude pilote / Arreter" ----

  private void touchPill() {
    lastCall = SystemClock.uptimeMillis();
    ui.post(new Runnable() { @Override public void run() { if (armed && pill == null) showPill(); } });
  }

  private final Runnable expire = new Runnable() {
    @Override public void run() {
      if (SystemClock.uptimeMillis() - lastCall > 90000) hidePill();
      else ui.postDelayed(this, 5000);
    }
  };

  private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

  private void showPill() {
    TextView t = new TextView(this);
    t.setText("Claude pilote  ·  Arrêter");
    t.setTextColor(0xFFFFFFFF);
    t.setTextSize(13);
    t.setPadding(dp(16), dp(9), dp(16), dp(9));
    GradientDrawable g = new GradientDrawable();
    g.setColor(0xFF1F1F1D);
    g.setCornerRadius(dp(20));
    t.setBackground(g);
    t.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { log("Arrêté depuis le bandeau"); PilotService.this.stop(); } });
    WindowManager.LayoutParams p = new WindowManager.LayoutParams(-2, -2, 2032 /* TYPE_ACCESSIBILITY_OVERLAY */,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, PixelFormat.TRANSLUCENT);
    p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
    p.y = dp(6);
    try {
      ((WindowManager) getSystemService(WINDOW_SERVICE)).addView(t, p);
      pill = t;
      ui.removeCallbacks(expire);
      ui.postDelayed(expire, 5000);
    } catch (RuntimeException ignored) {}
  }

  private void hidePill() {
    ui.removeCallbacks(expire);
    if (pill == null) return;
    try { ((WindowManager) getSystemService(WINDOW_SERVICE)).removeViewImmediate(pill); } catch (RuntimeException ignored) {}
    pill = null;
  }

  /** Le bandeau ne doit pas avaler un geste destine a l'appli dessous. */
  private void pillVisible(final boolean v) {
    final CountDownLatch l = new CountDownLatch(1);
    ui.post(new Runnable() { @Override public void run() { if (pill != null) pill.setVisibility(v ? View.VISIBLE : View.GONE); l.countDown(); } });
    try { l.await(500, TimeUnit.MILLISECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    if (!v) nap(80);
  }

  private boolean underPill(int x, int y) {
    View v = pill;
    if (v == null) return false;
    int[] at = new int[2];
    v.getLocationOnScreen(at);
    return new Rect(at[0] - dp(6), at[1] - dp(6), at[0] + v.getWidth() + dp(6), at[1] + v.getHeight() + dp(6)).contains(x, y);
  }

  // ---- Garde-fous ----

  @Override public boolean stopped() { return !armed; }

  @Override public String guard() {
    touchPill();
    if (!((PowerManager) getSystemService(POWER_SERVICE)).isInteractive()) return "L'écran du téléphone est éteint. Demande à l'utilisateur de l'allumer et de le déverrouiller.";
    if (((KeyguardManager) getSystemService(KEYGUARD_SERVICE)).isKeyguardLocked()) return "Le téléphone est verrouillé. Demande à l'utilisateur de le déverrouiller.";
    for (String p : visiblePackages()) {
      if (isProtected(p)) return "Appli protégée à l'écran: " + label(p) + ". Claude ne peut ni la lire ni y toucher. Utilise open_app ou key home pour en sortir.";
    }
    return null;
  }

  private boolean isProtected(String pkg) {
    if (pkg.equals(getPackageName()) || pkg.contains("packageinstaller") || pkg.contains("permissioncontroller")) return true;
    String hay = (pkg + "\n" + label(pkg)).toLowerCase(Locale.ROOT);
    for (String f : cfg.blocked().split("\n")) {
      f = f.trim().toLowerCase(Locale.ROOT);
      if (f.length() > 1 && hay.contains(f)) return true;
    }
    return false;
  }

  private Set<String> visiblePackages() {
    Set<String> s = new LinkedHashSet<String>();
    for (AccessibilityNodeInfo r : roots(null)) if (r.getPackageName() != null) s.add(r.getPackageName().toString());
    return s;
  }

  private String label(String pkg) {
    try { return getPackageManager().getApplicationInfo(pkg, 0).loadLabel(getPackageManager()).toString(); }
    catch (PackageManager.NameNotFoundException e) { return pkg; }
  }

  // ---- Lecture ----

  private Point size() {
    DisplayMetrics m = new DisplayMetrics();
    ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(m);
    return new Point(m.widthPixels, m.heightPixels);
  }

  /** Claude recoit un repere reduit, le meme pour le texte et la capture. */
  private float scale() { Point p = size(); return Math.min(1f, 1400f / Math.max(p.x, p.y)); }

  private List<AccessibilityNodeInfo> roots(Screen into) {
    List<AccessibilityNodeInfo> out = new ArrayList<AccessibilityNodeInfo>();
    Point sz = size();
    for (AccessibilityWindowInfo w : getWindows()) {
      if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) { if (into != null) into.keyboard = true; continue; }
      if (w.getType() == 4 /* TYPE_ACCESSIBILITY_OVERLAY */) continue;
      if (w.getType() == AccessibilityWindowInfo.TYPE_SYSTEM) {
        Rect r = new Rect();
        w.getBoundsInScreen(r);
        if (r.height() < sz.y / 3 && !w.isFocused()) continue; // barres d'etat et de navigation
      }
      AccessibilityNodeInfo r = w.getRoot();
      if (r != null) out.add(r);
    }
    if (out.isEmpty()) { AccessibilityNodeInfo r = getRootInActiveWindow(); if (r != null) out.add(r); }
    return out;
  }

  private Screen scan() {
    Point p = size();
    Screen s = new Screen(p.x, p.y);
    for (AccessibilityNodeInfo r : roots(s)) {
      if (s.pkg.length() == 0 && r.getPackageName() != null) s.pkg = r.getPackageName().toString();
      s.add(r);
    }
    return s;
  }

  @Override public String look() throws Refus {
    touchPill();
    Screen s = scan();
    // L'ecran a pu changer depuis guard(): on reverifie avant d'envoyer quoi que ce soit.
    String g = guard();
    if (g != null) throw new Refus(g);
    current = s;
    return s.render(label(s.pkg), scale());
  }

  @Override public boolean shows(String text) { return guard() == null && scan().find(text) != null; }

  @Override public byte[] shot() throws Refus {
    if (Build.VERSION.SDK_INT < 30) throw new Refus("Capture impossible avant Android 11. Utilise la lecture texte.");
    for (int i = 0; ; i++) {
      final CountDownLatch l = new CountDownLatch(1);
      final Bitmap[] bmp = new Bitmap[1];
      final int[] code = {-1};
      takeScreenshot(0, new Executor() { @Override public void execute(Runnable r) { r.run(); } }, new TakeScreenshotCallback() {
        @Override public void onSuccess(ScreenshotResult r) {
          try {
            Bitmap hw = (Bitmap) Bitmap.class.getMethod("wrapHardwareBuffer", Class.forName("android.hardware.HardwareBuffer"), Class.forName("android.graphics.ColorSpace"))
                .invoke(null, r.getHardwareBuffer(), r.getColorSpace());
            bmp[0] = hw.copy(Bitmap.Config.ARGB_8888, false);
          } catch (Exception e) { code[0] = -2; }
          r.getHardwareBuffer().close();
          l.countDown();
        }
        @Override public void onFailure(int c) { code[0] = c; l.countDown(); }
      });
      try { l.await(5, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
      if (bmp[0] != null) {
        String g = guard();
        if (g != null) throw new Refus(g);
        float k = scale();
        Bitmap small = Bitmap.createScaledBitmap(bmp[0], Math.round(bmp[0].getWidth() * k), Math.round(bmp[0].getHeight() * k), true);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.JPEG, 70, o);
        return o.toByteArray();
      }
      if (code[0] != 3 || i >= 3) throw new Refus("Capture impossible (code " + code[0] + "). Certaines applis l'interdisent; utilise la lecture texte.");
      nap(500); // Android limite la frequence des captures
    }
  }

  // ---- Gestes ----

  private Screen.El el(int i) throws Refus {
    Screen s = current;
    if (s == null) throw new Refus("lis d'abord l'écran avec phone_observe");
    if (i < 0 || i >= s.els.size()) throw new Refus("il n'y a pas d'élément [" + i + "] sur le dernier écran");
    Screen.El e = s.els.get(i);
    CharSequence t0 = e.node.getText();
    if (!e.node.refresh() || !e.node.isVisibleToUser()) throw new Refus("l'élément [" + i + "] n'est plus à l'écran, relis-le");
    CharSequence t1 = e.node.getText();
    if (!e.edit && !String.valueOf(t0).equals(String.valueOf(t1))) throw new Refus("l'élément [" + i + "] a changé, relis l'écran");
    e.node.getBoundsInScreen(e.r);
    if (!e.r.intersect(0, 0, s.w, s.h)) throw new Refus("l'élément [" + i + "] est hors de l'écran");
    return e;
  }

  @Override public String tapIndex(int i, boolean lp) throws Refus { return tap(el(i), lp); }

  @Override public String tapText(String text, boolean lp) throws Refus {
    Screen.El e = scan().find(text);
    if (e == null) throw new Refus("aucun élément avec le texte \"" + text + "\"");
    return tap(e, lp);
  }

  private String tap(Screen.El e, boolean lp) throws Refus {
    if (!e.node.isEnabled()) throw new Refus("\"" + e.label + "\" est désactivé");
    String what = e.label.length() > 0 ? "\"" + e.label + "\"" : e.kind;
    int want = lp ? AccessibilityNodeInfo.ACTION_LONG_CLICK : AccessibilityNodeInfo.ACTION_CLICK;
    AccessibilityNodeInfo n = e.node;
    for (int d = 0; n != null && d < 6; d++, n = n.getParent()) {
      if (lp ? n.isLongClickable() : n.isClickable()) {
        if (n.performAction(want)) return (lp ? "appui long sur " : "touché ") + what;
        break;
      }
    }
    press(e.cx(), e.cy(), lp);
    return (lp ? "appui long sur " : "touché ") + what;
  }

  @Override public String tapXY(int x, int y, boolean lp) throws Refus {
    float k = scale();
    press(Math.round(x / k), Math.round(y / k), lp);
    return (lp ? "appui long en " : "touché en ") + x + "," + y;
  }

  private void press(int x, int y, boolean lp) throws Refus { stroke(x, y, x, y, lp ? 800 : 60); }

  @Override public String swipe(int x1, int y1, int x2, int y2, int ms) throws Refus {
    float k = scale();
    stroke(Math.round(x1 / k), Math.round(y1 / k), Math.round(x2 / k), Math.round(y2 / k), ms);
    return "glissé de " + x1 + "," + y1 + " à " + x2 + "," + y2;
  }

  private void stroke(int x1, int y1, int x2, int y2, int ms) throws Refus {
    Point s = size();
    if (Math.min(Math.min(x1, x2), Math.min(y1, y2)) < 0 || Math.max(x1, x2) >= s.x || Math.max(y1, y2) >= s.y) throw new Refus("coordonnées hors de l'écran");
    Path p = new Path();
    p.moveTo(x1, y1);
    if (x1 != x2 || y1 != y2) p.lineTo(x2, y2);
    boolean hide = underPill(x1, y1);
    if (hide) pillVisible(false);
    final CountDownLatch l = new CountDownLatch(1);
    final boolean[] ok = new boolean[1];
    try {
      GestureDescription g = new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p, 0, ms)).build();
      boolean sent = dispatchGesture(g, new GestureResultCallback() {
        @Override public void onCompleted(GestureDescription d) { ok[0] = true; l.countDown(); }
        @Override public void onCancelled(GestureDescription d) { l.countDown(); }
      }, ui);
      if (sent) l.await(ms + 3000, TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    finally { if (hide) pillVisible(true); }
    if (!ok[0]) throw new Refus("geste annulé par le système (l'utilisateur touche peut-être l'écran)");
  }

  @Override public String scroll(int index, String dir) throws Refus {
    Screen.El e = null;
    if (index >= 0) e = el(index);
    else for (Screen.El x : scan().els) if (x.scroll && (e == null || x.r.width() * x.r.height() > e.r.width() * e.r.height())) e = x;
    Point s = size();
    Rect r = e != null ? e.r : new Rect(0, s.y / 5, s.x, s.y * 4 / 5);
    int cx = r.centerX(), cy = r.centerY(), dx = r.width() * 3 / 10, dy = r.height() * 3 / 10;
    if (dir.equals("down")) stroke(cx, cy + dy, cx, cy - dy, 350);
    else if (dir.equals("up")) stroke(cx, cy - dy, cx, cy + dy, 350);
    else if (dir.equals("right")) stroke(cx + dx, cy, cx - dx, cy, 350);
    else if (dir.equals("left")) stroke(cx - dx, cy, cx + dx, cy, 350);
    else throw new Refus("direction inconnue: " + dir);
    return "défilé " + (dir.equals("down") ? "vers le bas" : dir.equals("up") ? "vers le haut" : dir.equals("right") ? "vers la droite" : "vers la gauche");
  }

  @Override public String type(int index, String text, boolean append, boolean submit) throws Refus {
    AccessibilityNodeInfo n = null;
    if (index >= 0) n = el(index).node;
    else {
      for (int i = 0; i < 10 && n == null; i++) { // le champ prend parfois un instant a s'activer
        for (AccessibilityNodeInfo r : roots(null)) { AccessibilityNodeInfo f = r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT); if (f != null && f.isEditable()) n = f; }
        if (n == null) nap(150);
      }
      if (n == null) throw new Refus("aucun champ de saisie actif, touche-le d'abord");
    }
    if (n.isPassword()) throw new Refus("champ mot de passe: c'est à l'utilisateur de le remplir");
    if (!n.isEditable()) throw new Refus("cet élément n'est pas un champ de saisie");
    n.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
    String before = append && n.getText() != null && !hint(n) ? n.getText().toString() : "";
    Bundle b = new Bundle();
    b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, before + text);
    if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) throw new Refus("ce champ refuse la saisie");
    if (submit) {
      if (Build.VERSION.SDK_INT < 30) throw new Refus("texte saisi, mais la touche Entrée demande Android 11. Touche le bouton de l'appli.");
      nap(200);
      n.refresh();
      if (!n.performAction(0x01020054 /* accessibilityActionImeEnter */)) throw new Refus("texte saisi, mais le champ n'accepte pas Entrée. Touche le bouton de l'appli.");
    }
    return "saisi " + text.length() + " caractères" + (submit ? " et validé" : "");
  }

  private static boolean hint(AccessibilityNodeInfo n) {
    try { return (Boolean) AccessibilityNodeInfo.class.getMethod("isShowingHintText").invoke(n); }
    catch (Exception e) { return false; }
  }

  @Override public String key(String k) throws Refus {
    int a = k.equals("back") ? GLOBAL_ACTION_BACK : k.equals("home") ? GLOBAL_ACTION_HOME : k.equals("recents") ? GLOBAL_ACTION_RECENTS
        : k.equals("notifications") ? GLOBAL_ACTION_NOTIFICATIONS : k.equals("quick_settings") ? GLOBAL_ACTION_QUICK_SETTINGS : -1;
    if (a < 0) throw new Refus("touche inconnue: " + k);
    if (!performGlobalAction(a)) throw new Refus("touche refusée par le système");
    return "touche " + k;
  }

  // ---- Applis ----

  private List<ResolveInfo> launchable() {
    return getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
  }

  @Override public String apps(String query) {
    String q = query.toLowerCase(Locale.ROOT);
    TreeSet<String> s = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
    for (ResolveInfo r : launchable()) {
      String n = r.loadLabel(getPackageManager()).toString(), p = r.activityInfo.packageName;
      if ((n + p).toLowerCase(Locale.ROOT).contains(q)) s.add(n + " (" + p + ")" + (isProtected(p) ? " protégée" : ""));
    }
    if (s.isEmpty()) return "Aucune appli trouvée.";
    StringBuilder b = new StringBuilder();
    for (String x : s) b.append(x).append('\n');
    return b.toString();
  }

  @Override public String openApp(String name) throws Refus {
    String q = name.trim().toLowerCase(Locale.ROOT);
    ResolveInfo best = null;
    int score = 0;
    for (ResolveInfo r : launchable()) {
      String n = r.loadLabel(getPackageManager()).toString().toLowerCase(Locale.ROOT), p = r.activityInfo.packageName;
      int s = p.equals(name.trim()) ? 5 : n.equals(q) ? 4 : n.startsWith(q) ? 3 : n.contains(q) ? 2 : 0;
      if (s > score) { score = s; best = r; }
    }
    if (best == null) throw new Refus("aucune appli \"" + name + "\", cherche avec phone_apps");
    String p = best.activityInfo.packageName;
    if (isProtected(p)) throw new Refus(label(p) + " est une appli protégée");
    launch(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(new ComponentName(p, best.activityInfo.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
    for (int i = 0; i < 40 && !visiblePackages().contains(p); i++) nap(100);
    return "ouvert " + label(p);
  }

  @Override public String openUrl(String u) throws Refus {
    launch(new Intent(Intent.ACTION_VIEW, Uri.parse(u)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    nap(600);
    return "ouvert " + u;
  }

  private void launch(Intent i) throws Refus {
    try { startActivity(i); }
    catch (RuntimeException e) { throw new Refus("ouverture impossible: " + e.getMessage()); }
  }

  // ---- Divers ----

  @Override public void settle() {
    long t0 = SystemClock.uptimeMillis();
    nap(200);
    while (armed && SystemClock.uptimeMillis() - t0 < 2500 && SystemClock.uptimeMillis() - lastEvent < 350) nap(50);
  }

  static String stamp(String l) { return new java.text.SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + l.replace('\n', ' '); }

  @Override public void log(String line) {
    String l = stamp(line);
    cfg.log(l);
    synchronized (history) {
      history.add(0, l);
      while (history.size() > 40) history.remove(history.size() - 1);
    }
  }

  static void nap(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
}
