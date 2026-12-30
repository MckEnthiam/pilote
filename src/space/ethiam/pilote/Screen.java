package space.ethiam.pilote;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;

/** Transforme l'arbre d'accessibilite en liste courte d'elements utiles. */
final class Screen {
  static final int MAX = 300, DEPTH = 60;

  static final class El {
    AccessibilityNodeInfo node;
    String label, kind;
    boolean click, edit, scroll;
    final Rect r = new Rect();
    int cx() { return r.centerX(); }
    int cy() { return r.centerY(); }
  }

  final List<El> els = new ArrayList<El>();
  final int w, h;
  String pkg = "";
  boolean keyboard, truncated;

  Screen(int w, int h) { this.w = w; this.h = h; }

  void add(AccessibilityNodeInfo root) { walk(root, "", 0); }

  private static String clean(CharSequence s) {
    if (s == null) return "";
    String t = s.toString().replaceAll("\\s+", " ").trim();
    return t.length() > 240 ? t.substring(0, 240) + "..." : t;
  }

  private static String own(AccessibilityNodeInfo n) {
    if (n.isPassword()) return "mot de passe, contenu masqué";
    String t = clean(n.getText());
    return t.length() > 0 ? t : clean(n.getContentDescription());
  }

  private static boolean acts(AccessibilityNodeInfo n) { return n.isClickable() || n.isLongClickable() || n.isEditable() || n.isCheckable(); }

  /** Libelle d'un bouton sans texte: on prend celui de ses enfants non cliquables. */
  private static void gather(AccessibilityNodeInfo n, StringBuilder b, int depth) {
    for (int i = 0; i < n.getChildCount() && depth < 8 && b.length() < 240; i++) {
      AccessibilityNodeInfo c = n.getChild(i);
      if (c == null || !c.isVisibleToUser() || acts(c)) continue;
      String t = own(c);
      if (t.length() > 0) { if (b.length() > 0) b.append(" | "); b.append(t); }
      gather(c, b, depth + 1);
    }
  }

  private void walk(AccessibilityNodeInfo n, String covered, int depth) {
    if (n == null || depth > DEPTH || !n.isVisibleToUser()) return;
    if (els.size() >= MAX) { truncated = true; return; }
    String label = own(n);
    boolean acts = acts(n);
    if (acts) {
      StringBuilder b = new StringBuilder(label);
      gather(n, b, 0);
      if (label.length() == 0) label = b.toString();
      covered = b.toString();
    }
    boolean show = acts || n.isScrollable() || (label.length() > 0 && !covered.contains(label));
    if (show) {
      El e = new El();
      n.getBoundsInScreen(e.r);
      if (e.r.intersect(0, 0, w, h) && e.r.width() > 1 && e.r.height() > 1) {
        e.node = n;
        e.label = label;
        e.click = n.isClickable();
        e.edit = n.isEditable();
        e.scroll = n.isScrollable();
        e.kind = kind(n);
        els.add(e);
      }
    }
    for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), covered, depth + 1);
  }

  private static String kind(AccessibilityNodeInfo n) {
    if (n.isEditable()) return "champ";
    if (n.isCheckable()) return n.isChecked() ? "case cochée" : "case non cochée";
    if (n.isClickable() || n.isLongClickable()) return "bouton";
    if (n.isScrollable()) return "liste";
    return "texte";
  }

  /** Recherche par libelle: exact d'abord, puis partiel, en preferant ce qui est cliquable. */
  El find(String text) {
    String q = text.trim().toLowerCase(Locale.ROOT);
    El best = null;
    int score = 0;
    for (El e : els) {
      String l = e.label.toLowerCase(Locale.ROOT);
      if (l.length() == 0 || !l.contains(q)) continue;
      int s = (l.equals(q) ? 4 : l.startsWith(q) ? 2 : 1) * 2 + (e.click ? 1 : 0);
      if (s > score) { score = s; best = e; }
    }
    return best;
  }

  String render(String app, float k) {
    StringBuilder b = new StringBuilder("Appli: ").append(app).append(" (").append(pkg).append(")\nÉcran: ")
        .append(Math.round(w * k)).append('x').append(Math.round(h * k)).append(keyboard ? ", clavier ouvert" : "").append('\n');
    for (int i = 0; i < els.size(); i++) {
      El e = els.get(i);
      b.append('[').append(i).append("] ").append(e.kind);
      if (e.label.length() > 0) b.append(" \"").append(e.label).append('"');
      b.append(" (").append(Math.round(e.cx() * k)).append(',').append(Math.round(e.cy() * k)).append(')');
      if (e.scroll && !e.kind.equals("liste")) b.append(" défilable");
      if (e.node.isFocused() && e.edit) b.append(" actif");
      if (e.node.isSelected()) b.append(" sélectionné");
      if (!e.node.isEnabled()) b.append(" désactivé");
      b.append('\n');
    }
    if (els.isEmpty()) b.append("Aucun élément lisible: demande une capture et vise avec x et y.\n");
    if (truncated) b.append("Liste coupée à ").append(MAX).append(" éléments.\n");
    return b.toString();
  }
}
