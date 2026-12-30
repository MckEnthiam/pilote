package space.ethiam.pilote.core;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

/** Petit serveur HTTP/1.1. Tout ce qui n'a pas le bon jeton recoit 404. */
public class HttpServer {
  static final int MAX_BODY = 1 << 20;
  private final McpServer mcp;
  private final String token;
  private final ServerSocket server;
  private final String probe = random(), answer = random(); // sans rapport avec le jeton
  private final ExecutorService pool = new ThreadPoolExecutor(0, 16, 30, TimeUnit.SECONDS, new SynchronousQueue<Runnable>());

  public HttpServer(McpServer mcp, String token, boolean lan, int port) throws IOException {
    this.mcp = mcp;
    this.token = token;
    server = new ServerSocket();
    server.setReuseAddress(true);
    server.bind(new InetSocketAddress(lan ? InetAddress.getByName("0.0.0.0") : InetAddress.getByName("127.0.0.1"), port));
    Thread t = new Thread("pilote-http") {
      @Override public void run() {
        while (!server.isClosed()) {
          try {
            final Socket s = server.accept();
            try {
              pool.execute(new Runnable() { @Override public void run() { serve(s); } });
            } catch (RejectedExecutionException e) { s.close(); }
          } catch (IOException e) { McpServer.nap(50); }
        }
      }
    };
    t.setDaemon(true);
    t.start();
  }

  public int port() { return server.getLocalPort(); }

  public void close() {
    try { server.close(); } catch (IOException ignored) {}
    pool.shutdownNow();
  }

  private static String random() { return new java.math.BigInteger(128, new java.security.SecureRandom()).toString(16); }

  /** 1: cette adresse arrive sur ce serveur, -1: une autre machine repond, 0: injoignable. */
  public int check(String base) {
    try {
      HttpURLConnection c = (HttpURLConnection) new URL(base + "/" + probe).openConnection();
      c.setConnectTimeout(6000);
      c.setReadTimeout(6000);
      c.setInstanceFollowRedirects(false);
      c.setRequestProperty("ngrok-skip-browser-warning", "1");
      try {
        if (c.getResponseCode() != 200) return -1;
        byte[] b = new byte[64];
        int n = 0, k;
        InputStream in = c.getInputStream();
        while (n < b.length && (k = in.read(b, n, b.length - n)) > 0) n += k;
        return new String(b, 0, n, StandardCharsets.UTF_8).equals(answer) ? 1 : -1;
      } finally { c.disconnect(); }
    } catch (IOException e) { return 0; }
  }

  private boolean same(String a) {
    return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8));
  }

  private void serve(Socket s) {
    try {
      s.setSoTimeout(20000);
      InputStream in = new BufferedInputStream(s.getInputStream());
      OutputStream out = s.getOutputStream();
      String first = line(in);
      if (first == null) return;
      Map<String, String> h = new HashMap<String, String>();
      for (String l = line(in); l != null && l.length() > 0; l = line(in)) {
        int c = l.indexOf(':');
        if (c > 0) h.put(l.substring(0, c).trim().toLowerCase(Locale.ROOT), l.substring(c + 1).trim());
        if (h.size() > 100) { send(out, 400, null); return; }
      }
      String[] r = first.split(" ");
      if (r.length < 2) { send(out, 400, null); return; }
      String path = r[1].split("\\?")[0];
      String auth = h.containsKey("authorization") ? h.get("authorization") : "";
      if (r[0].equals("GET") && path.equals("/" + probe)) { send(out, 200, answer); return; }
      boolean ok = false;
      if (path.equals("/mcp")) ok = auth.startsWith("Bearer ") && same(auth.substring(7).trim());
      else if (path.endsWith("/mcp") && path.length() > 5) ok = same(path.substring(1, path.length() - 4));
      if (!ok) { send(out, 404, null); return; }
      if (r[0].equals("DELETE")) { send(out, 200, null); return; }
      if (!r[0].equals("POST")) { send(out, 405, null); return; }
      if ("100-continue".equalsIgnoreCase(h.get("expect"))) { out.write("HTTP/1.1 100 Continue\r\n\r\n".getBytes("US-ASCII")); out.flush(); }
      byte[] body;
      if (h.containsKey("transfer-encoding")) body = chunked(in);
      else {
        int n;
        try { n = Integer.parseInt(h.containsKey("content-length") ? h.get("content-length") : "0"); }
        catch (NumberFormatException e) { n = -1; }
        body = n < 0 || n > MAX_BODY ? null : exact(in, n);
      }
      if (body == null) { send(out, 413, null); return; }
      String res = mcp.handle(new String(body, StandardCharsets.UTF_8));
      send(out, res == null ? 202 : 200, res);
    } catch (Exception ignored) {
    } finally {
      try { s.close(); } catch (IOException ignored) {}
    }
  }

  private static void send(OutputStream out, int code, String json) throws IOException {
    byte[] b = json == null ? new byte[0] : json.getBytes(StandardCharsets.UTF_8);
    String reason = code == 200 ? "OK" : code == 202 ? "Accepted" : code == 404 ? "Not Found" : code == 405 ? "Method Not Allowed" : "Error";
    String head = "HTTP/1.1 " + code + " " + reason + "\r\n" + (json == null ? "" : "Content-Type: application/json; charset=utf-8\r\n")
        + (code == 405 ? "Allow: POST, DELETE\r\n" : "") + "Cache-Control: no-store\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n";
    out.write(head.getBytes(StandardCharsets.US_ASCII));
    out.write(b);
    out.flush();
  }

  private static String line(InputStream in) throws IOException {
    ByteArrayOutputStream b = new ByteArrayOutputStream();
    for (int c = in.read(); c != '\n'; c = in.read()) {
      if (c < 0) return b.size() == 0 ? null : b.toString("UTF-8");
      if (c != '\r') b.write(c);
      if (b.size() > 16384) throw new IOException("ligne trop longue");
    }
    return b.toString("UTF-8");
  }

  private static byte[] exact(InputStream in, int n) throws IOException {
    byte[] b = new byte[n];
    new DataInputStream(in).readFully(b);
    return b;
  }

  private static byte[] chunked(InputStream in) throws IOException {
    ByteArrayOutputStream b = new ByteArrayOutputStream();
    while (true) {
      String l = line(in);
      if (l == null) throw new EOFException();
      int n = Integer.parseInt(l.split(";")[0].trim(), 16);
      if (n == 0) { while ((l = line(in)) != null && l.length() > 0) {} return b.toByteArray(); }
      if (n < 0 || b.size() + n > MAX_BODY) return null;
      b.write(exact(in, n));
      line(in);
    }
  }
}
