package space.ethiam.pilote;

import android.app.Activity;
import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import space.ethiam.pilote.core.Tunnel;

public class MainActivity extends Activity {
  static final int INK = 0xFF1F1F1D, MUTED = 0xFF66645E, LINE = 0xFFDEDCD5, PAPER = 0xFFFAF9F6, ACCENT = 0xFF1D5C4A, RED = 0xFFA33A2B;

  private final Handler ui = new Handler(Looper.getMainLooper());
  private Config cfg;
  private Button access, main, info;
  private TextView accessText, state, link, log;
  private LinearLayout linkBox, ngrokBox;
  private EditText domain;

  @Override public void onCreate(Bundle b) {
    super.onCreate(b);
    cfg = new Config(this);
    getWindow().setStatusBarColor(PAPER);
    getWindow().setNavigationBarColor(PAPER);
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | 0x10 /* LIGHT_NAVIGATION_BAR */);

    LinearLayout root = col();
    root.setPadding(dp(20), dp(24), dp(20), dp(40));
    root.addView(text("Pilote", 28, INK, true));
    state = text("", 15, MUTED, false);
    root.addView(state, gap(4));

    accessText = text("", 15, INK, false);
    root.addView(accessText, gap(20));
    access = button("Activer l'accessibilité", false);
    access.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } });
    root.addView(access, gap(10));
    info = button("Ouvrir les infos de l'appli", false);
    info.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
      startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    } });
    root.addView(info, gap(8));

    root.addView(head("Connexion"), gap(28));
    final RadioGroup g = new RadioGroup(this);
    final String[] modes = {Config.QUICK, Config.NGROK, Config.LAN};
    String[] names = {"Lien rapide, sans compte", "Lien fixe avec ngrok", "Wi-Fi seulement, pour Claude Code"};
    for (int i = 0; i < 3; i++) {
      RadioButton r = new RadioButton(this);
      r.setId(100 + i);
      r.setText(names[i]);
      r.setTextSize(16);
      r.setTextColor(INK);
      r.setMinHeight(dp(48));
      g.addView(r, new RadioGroup.LayoutParams(-1, -2));
      if (modes[i].equals(cfg.mode())) r.setChecked(true);
    }
    root.addView(g, gap(4));

    ngrokBox = col();
    domain = new EditText(this);
    domain.setHint("ton-domaine.ngrok-free.dev");
    domain.setSingleLine(true);
    domain.setTextSize(16);
    domain.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
    domain.setText(cfg.domain());
    save(domain, "domain");
    ngrokBox.addView(text("Domaine", 14, MUTED, false));
    ngrokBox.addView(domain);
    Button key = button("Copier ma clé SSH", false);
    key.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { copyKey(); } });
    ngrokBox.addView(key, gap(8));
    Button site = button("Ouvrir ngrok pour coller la clé", false);
    site.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { web("https://dashboard.ngrok.com/ssh-keys"); } });
    ngrokBox.addView(site, gap(8));
    root.addView(ngrokBox, gap(4));
    g.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
      @Override public void onCheckedChanged(RadioGroup rg, int id) {
        cfg.set("mode", modes[id - 100]);
        PilotService s = PilotService.me;
        if (s != null && s.running()) s.start();
        refresh();
      }
    });

    main = button("Démarrer", true);
    main.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
      PilotService s = PilotService.me;
      if (s == null) return;
      if (s.running()) s.stop(); else { s.start(); background(); }
      refresh();
    } });
    root.addView(main, gap(20));

    linkBox = col();
    linkBox.setPadding(dp(16), dp(14), dp(16), dp(16));
    linkBox.setBackground(box(0xFFFFFFFF, LINE));
    linkBox.addView(text("Lien à donner à Claude", 14, MUTED, false));
    link = text("", 14, INK, false);
    link.setTypeface(Typeface.MONOSPACE);
    link.setTextIsSelectable(true);
    linkBox.addView(link, gap(6));
    Button copy = button("Copier", false);
    copy.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { copy(String.valueOf(link.getText()), true); } });
    linkBox.addView(copy, gap(12));
    Button renew = button("Changer le code secret", false);
    renew.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
      cfg.newToken();
      PilotService s = PilotService.me;
      if (s != null && s.running()) s.start();
      refresh();
    } });
    linkBox.addView(renew, gap(8));
    linkBox.addView(text("Ce lien donne le contrôle du téléphone. Garde-le pour toi.", 14, MUTED, false), gap(10));
    root.addView(linkBox, gap(16));

    root.addView(head("Applis protégées"), gap(28));
    root.addView(text("Claude ne peut ni voir ni toucher une appli dont le nom contient un de ces mots.", 14, MUTED, false), gap(4));
    EditText blocked = new EditText(this);
    blocked.setText(cfg.blocked());
    blocked.setTextSize(15);
    blocked.setGravity(Gravity.TOP);
    blocked.setMaxLines(6);
    blocked.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    save(blocked, "blocked");
    root.addView(blocked, gap(6));

    root.addView(head("Activité"), gap(28));
    log = text("", 14, MUTED, false);
    root.addView(log, gap(6));

    ScrollView sv = new ScrollView(this);
    sv.setBackgroundColor(PAPER);
    sv.addView(root);
    setContentView(sv);
    root.setFocusableInTouchMode(true); // evite d'ouvrir le clavier au lancement
    root.requestFocus();
  }

  private final Runnable tick = new Runnable() { @Override public void run() { refresh(); ui.postDelayed(this, 700); } };
  @Override protected void onResume() { super.onResume(); ui.post(tick); }
  @Override protected void onPause() { super.onPause(); ui.removeCallbacks(tick); }

  private void refresh() {
    PilotService s = PilotService.me;
    boolean ready = s != null, on = ready && s.running();
    set(state, on ? PilotService.state : ready ? "Prêt" : "Pas encore activé");
    set(accessText, Build.VERSION.SDK_INT >= 33
        ? "Active Pilote dans l'accessibilité. Si Android refuse, ouvre les infos de l'appli, touche les trois points en haut, puis Autoriser les paramètres restreints."
        : "Active Pilote dans les réglages d'accessibilité.");
    accessText.setVisibility(ready ? View.GONE : View.VISIBLE);
    access.setVisibility(ready ? View.GONE : View.VISIBLE);
    info.setVisibility(ready || Build.VERSION.SDK_INT < 33 ? View.GONE : View.VISIBLE);
    ngrokBox.setVisibility(cfg.mode().equals(Config.NGROK) ? View.VISIBLE : View.GONE);
    main.setEnabled(ready);
    main.setAlpha(ready ? 1f : 0.4f);
    set(main, on ? "Arrêter" : "Démarrer");
    main.setBackground(box(on ? RED : ACCENT, on ? RED : ACCENT));
    String u = PilotService.url;
    linkBox.setVisibility(on && u != null ? View.VISIBLE : View.GONE);
    if (u != null) set(link, u);
    StringBuilder b = new StringBuilder();
    synchronized (PilotService.history) { for (String l : PilotService.history) b.append(l).append('\n'); }
    set(log, b.length() == 0 ? "Rien pour l'instant." : b.toString().trim());
  }

  private static void set(TextView v, String s) { if (!s.contentEquals(v.getText())) v.setText(s); }

  /** Deux autorisations utiles pour rester en ligne quand on quitte l'appli. */
  private void background() {
    if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 1);
    if (!((PowerManager) getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName())) {
      try { startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))); }
      catch (ActivityNotFoundException ignored) {}
    }
  }

  private void copyKey() {
    new Thread() { @Override public void run() {
      try {
        if (!cfg.pub().exists()) Tunnel.makeKey(cfg.key(), cfg.pub());
        Scanner sc = new Scanner(cfg.pub());
        final String k = sc.nextLine();
        sc.close();
        ui.post(new Runnable() { @Override public void run() { copy(k, false); } });
      } catch (final Exception e) {
        ui.post(new Runnable() { @Override public void run() { Toast.makeText(MainActivity.this, "Clé impossible à créer: " + e.getMessage(), Toast.LENGTH_LONG).show(); } });
      }
    } }.start();
  }

  private void copy(String s, boolean secret) {
    ClipData d = ClipData.newPlainText("Pilote", s);
    if (secret) {
      PersistableBundle x = new PersistableBundle();
      x.putBoolean("android.content.extra.IS_SENSITIVE", true);
      try { ClipDescription.class.getMethod("setExtras", PersistableBundle.class).invoke(d.getDescription(), x); } catch (Exception ignored) {}
    }
    ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(d);
    Toast.makeText(this, "Copié", Toast.LENGTH_SHORT).show();
  }

  private void web(String u) {
    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); }
    catch (ActivityNotFoundException e) { Toast.makeText(this, u, Toast.LENGTH_LONG).show(); }
  }

  private void save(EditText e, final String key) {
    e.addTextChangedListener(new TextWatcher() {
      @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
      @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
      @Override public void afterTextChanged(Editable s) { cfg.set(key, s.toString()); }
    });
  }

  private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
  private LinearLayout col() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
  private LinearLayout.LayoutParams gap(int top) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(top); return p; }
  private TextView head(String s) { return text(s, 18, INK, true); }

  private TextView text(String s, int sp, int color, boolean bold) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(sp);
    t.setTextColor(color);
    t.setLineSpacing(0, 1.15f);
    if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    return t;
  }

  private GradientDrawable box(int fill, int line) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(fill);
    g.setStroke(Math.max(1, dp(1)), line);
    g.setCornerRadius(dp(10));
    return g;
  }

  private Button button(String s, boolean primary) {
    Button b = new Button(this);
    b.setText(s);
    b.setAllCaps(false);
    b.setTextSize(16);
    b.setMinHeight(dp(50));
    b.setStateListAnimator(null);
    b.setTextColor(primary ? 0xFFFFFFFF : INK);
    b.setBackground(primary ? box(ACCENT, ACCENT) : box(0xFFFFFFFF, LINE));
    return b;
  }
}
