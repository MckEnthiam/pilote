package space.ethiam.pilote.core;

/** Ce que le serveur MCP sait faire faire au telephone. Implemente par PilotService, simule dans les tests. */
public interface Phone {
  class Refus extends Exception { public Refus(String m) { super(m); } }

  /** null si on peut agir, sinon la raison (appli protegee, ecran verrouille...). */
  String guard();
  boolean stopped();
  /** Lit l'ecran et renumerote les elements. */
  String look() throws Refus;
  /** JPEG de l'ecran, dans le meme repere de coordonnees que look(). */
  byte[] shot() throws Refus;

  String tapIndex(int i, boolean longPress) throws Refus;
  String tapText(String text, boolean longPress) throws Refus;
  String tapXY(int x, int y, boolean longPress) throws Refus;
  String type(int index, String text, boolean append, boolean submit) throws Refus;
  String scroll(int index, String direction) throws Refus;
  String swipe(int x1, int y1, int x2, int y2, int ms) throws Refus;
  String key(String name) throws Refus;
  String openApp(String nameOrPackage) throws Refus;
  String openUrl(String url) throws Refus;
  String apps(String query) throws Refus;

  boolean shows(String text);
  /** Attend que l'interface arrete de bouger. */
  void settle();
  void log(String line);
}
