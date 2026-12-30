import java.io.File; import java.util.*; import space.ethiam.pilote.core.*;
/** Faux telephone: une messagerie avec un champ et un bouton. Arguments: port ssh, utilisateur, cle ou "-", empreinte ou "-", domaine ou "-". */
public class TestServer implements Phone {
  volatile String screen="accueil", field=""; volatile boolean stop=false; volatile long readyAt=0; boolean blocked=false;
  List<String> els(){ if(screen.equals("chat")) return Arrays.asList("Retour","Message","Envoyer", System.currentTimeMillis()>readyAt&&readyAt>0?"Envoyé":"..."); return Arrays.asList("Messages","Appareil photo"); }
  public String guard(){return blocked?"Appli protégée à l'écran":null;} public boolean stopped(){return stop;}
  public String look(){StringBuilder b=new StringBuilder("Appli: "+screen+" champ="+field+"\n");int i=0;for(String e:els())b.append("["+(i++)+"] "+e+"\n");return b.toString();}
  public byte[] shot(){return new byte[]{(byte)0xff,(byte)0xd8,1,2,3};}
  public String tapIndex(int i,boolean l)throws Refus{ if(i>=els().size())throw new Refus("pas d'élément"); return tapText(els().get(i),l);}
  public String tapText(String t,boolean l)throws Refus{ if(!els().contains(t))throw new Refus("aucun élément "+t); if(t.equals("Envoyer"))readyAt=System.currentTimeMillis()+800; return "touché "+t;}
  public String tapXY(int x,int y,boolean l){return "touché "+x+","+y;}
  public String type(int i,String t,boolean a,boolean s){field=(a?field:"")+t;return "saisi";}
  public String scroll(int i,String d){return "défilé";} public String swipe(int a,int b,int c,int d,int e){return "glissé";}
  public String key(String k){ if(k.equals("home")){screen="accueil";blocked=false;} return "touche "+k;}
  public String openApp(String n){ if(n.equals("Banque")){blocked=true;} else screen="chat"; return "ouvert "+n;}
  public String openUrl(String u){return "ouvert "+u;} public String apps(String q){return "Messages (x.y)";}
  public boolean shows(String t){return els().contains(t);} public void settle(){} public void log(String s){System.err.println("LOG "+s);}
  public static void main(String[] a)throws Exception{
    final HttpServer h=new HttpServer(new McpServer(new TestServer()),"secret123",false,0);
    System.out.println("HTTP "+h.port());
    if(a.length>0){
      final Map<String,String> pins=new HashMap<String,String>(); if(!a[3].equals("-"))pins.put("127.0.0.1",a[3]);
      Tunnel.Listener l=new Tunnel.Listener(){public void url(String u){System.out.println("URL "+u);}public void state(String s){System.out.println("STATE "+s);}public int check(String b){System.out.println("CHECK "+b);String x=System.getProperty("public");return x==null?0:h.check(x);}public void detail(String s){System.out.println("DETAIL "+s);}};
      Tunnel.Pins p=new Tunnel.Pins(){public String get(String x){return pins.get(x);}public void put(String x,String f){System.out.println("PIN "+f);pins.put(x,f);}};
      Tunnel t;
      if(a[2].equals("-")) t=Tunnel.localhostRun(h.port(),p,l);
      else { File k=new File(a[2]); if(!k.exists()){Tunnel.makeKey(k,new File(a[2]+".pub"));System.out.println("KEY");} t=Tunnel.ngrok(h.port(),a[4].equals("-")?"":a[4],k,p,l); t.domain=""; if(!a[4].equals("-"))t.domain=a[4]; }
      t.host="127.0.0.1"; t.sshPort=Integer.parseInt(a[0]); t.user=a[1]; t.remotePort=Integer.parseInt(a[5]); t.pingMs=Long.getLong("ping",20000);t.checkMs=Long.getLong("check",120000);t.start();
    }
    Thread.sleep(Long.MAX_VALUE);
  }
}
