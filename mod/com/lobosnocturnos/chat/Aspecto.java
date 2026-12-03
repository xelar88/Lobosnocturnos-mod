package com.lobosnocturnos.chat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.lobosnocturnos.nucleo.Almacen;
import com.lobosnocturnos.puente.Eventos;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * Paquete de aspecto del chat sellado (6.1.0, 3-dic-2026, 23-chat-sellado.md): la web remota dice qué hojas y qué
 * atributos de &lt;html&gt; lleva el jugador (aspecto.poner); el mod baja las hojas de
 * https://lobosmon.es/media/api/aspecto/&lt;ruta&gt; con el permiso «media», las revisa (HojaAspecto), baja lo que piden
 * y lo guarda en config/lobosnocturnos-aspecto/p&lt;versión&gt;/. «actual.txt» dice cuál vale: se cambia al final, de una
 * vez, y solo se guardan los dos últimos. La página sellada solo lee de /aspecto/… (lo sirve app.Servidor).
 *
 * Topes: 8 MB y 400 archivos por paquete, 16 hojas, 40 atributos. Se trabaja en el hilo «Lobos-aspecto», nunca en
 * el del juego. Pedir lo mismo otra vez (en menos de una hora) no baja nada: se contesta con el que hay.
 */
public final class Aspecto {
   static final String BASE = "https://lobosmon.es/media/api/aspecto/";
   static final long MAX_BYTES = 8L * 1024 * 1024;
   static final int MAX_ARCHIVOS = 400, MAX_HOJAS = 16, MAX_ATRIBUTOS = 40;
   static final long MISMO_MS = 3_600_000L;
   private static final Path DIR = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("lobosnocturnos-aspecto");
   private static final Path ACTUAL = DIR.resolve("actual.txt");
   private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
      .followRedirects(HttpClient.Redirect.NEVER).build();
   private static final ExecutorService HILO = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "Lobos-aspecto");
      t.setDaemon(true);
      return t;
   });

   /** Paquete activo: versión, lo pedido (tema, atributos, hojas), su huella y la carpeta. */
   record Paquete(long version, String tema, Map<String, String> html, List<String> hojas, String huella, Path dir, long hecho) {
   }

   private static volatile Paquete actual;
   private static boolean cargado;
   private static final Map<String, CompletableFuture<JsonObject>> EN_CURSO = new HashMap<>();

   private Aspecto() {
   }

   // ---------------------------------------------------------------- lectura

   /** aspecto.leer: {version, tema, html, hojas:["/aspecto/…"]} o {version:0} sin paquete. */
   public static JsonObject leer() {
      Paquete p = paquete();
      JsonObject r = new JsonObject();
      if (p == null) {
         r.addProperty("version", 0);
         return r;
      }
      r.addProperty("version", p.version);
      r.addProperty("tema", p.tema);
      JsonObject h = new JsonObject();
      p.html.forEach(h::addProperty);
      r.add("html", h);
      JsonArray hs = new JsonArray();
      p.hojas.forEach(x -> hs.add("/aspecto/" + x));
      r.add("hojas", hs);
      return r;
   }

   /** Archivo del paquete activo para /aspecto/&lt;ruta&gt; (ruta ya limpia), o null. */
   public static Path archivo(String ruta) {
      Paquete p = paquete();
      if (p == null || ruta == null) {
         return null;
      }
      Path f = p.dir.resolve(ruta).normalize();
      return f.startsWith(p.dir) && !f.getFileName().toString().equals("paquete.json") && Files.isRegularFile(f) ? f : null;
   }

   private static Paquete paquete() {
      synchronized (Aspecto.class) {
         if (!cargado) {
            cargado = true;
            try {
               actual = cargar();
            } catch (Throwable e) {
               System.err.println("[Lobos] No se pudo leer el aspecto guardado (la página usa el de serie): " + e.getMessage());
            }
         }
      }
      return actual;
   }

   private static Paquete cargar() throws IOException {
      if (!Files.isRegularFile(ACTUAL)) {
         return null;
      }
      String nombre = Files.readString(ACTUAL, StandardCharsets.UTF_8).trim();
      if (!nombre.matches("p[0-9]{1,18}")) {
         return null;
      }
      Path dir = DIR.resolve(nombre);
      Path pj = dir.resolve("paquete.json");
      if (!Files.isRegularFile(pj)) {
         return null;
      }
      JsonObject o = JsonParser.parseString(Files.readString(pj, StandardCharsets.UTF_8)).getAsJsonObject();
      Map<String, String> html = new LinkedHashMap<>();
      if (o.has("html") && o.get("html").isJsonObject()) {
         for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("html").entrySet()) {
            if (HojaAspecto.ATRIBUTO.matcher(e.getKey()).matches() && e.getValue().isJsonPrimitive()
               && HojaAspecto.VALOR.matcher(e.getValue().getAsString()).matches()) {
               html.put(e.getKey(), e.getValue().getAsString());
            }
         }
      }
      List<String> hojas = new ArrayList<>();
      if (o.has("hojas") && o.get("hojas").isJsonArray()) {
         for (JsonElement e : o.getAsJsonArray("hojas")) {
            if (e.isJsonPrimitive() && HojaAspecto.HOJA.matcher(e.getAsString()).matches() && Files.isRegularFile(dir.resolve(e.getAsString()))) {
               hojas.add(e.getAsString());
            }
         }
      }
      String tema = o.has("tema") && o.get("tema").isJsonPrimitive() ? o.get("tema").getAsString() : "";
      return new Paquete(o.get("version").getAsLong(), HojaAspecto.TEMA.matcher(tema).matches() ? tema : "", html, hojas,
         o.has("huella") ? o.get("huella").getAsString() : "", dir, o.has("hecho") ? o.get("hecho").getAsLong() : 0L);
   }

   // ---------------------------------------------------------------- aspecto.poner

   /** Lo que pide la web, ya validado (IllegalArgumentException con el campo que no vale). */
   public record Pedido(String tema, Map<String, String> html, List<String> hojas) {
      String huella() {
         StringBuilder b = new StringBuilder(this.tema).append('\n');
         new TreeMap<>(this.html).forEach((k, v) -> b.append(k).append('=').append(v).append('\n'));
         this.hojas.forEach(h -> b.append(h).append('\n'));
         try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(b.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 12; i++) {
               s.append(String.format("%02x", d[i]));
            }
            return s.toString();
         } catch (Exception e) {
            return Integer.toHexString(b.toString().hashCode());
         }
      }
   }

   /** Valida los argumentos de aspecto.poner {tema, html, hojas}. */
   public static Pedido pedido(JsonObject a) {
      JsonElement te = a.get("tema");
      String tema = te == null || te.isJsonNull() ? "" : te.isJsonPrimitive() ? te.getAsString() : null;
      if (tema == null || !HojaAspecto.TEMA.matcher(tema).matches()) {
         throw new IllegalArgumentException("tema");
      }
      Map<String, String> html = new LinkedHashMap<>();
      JsonElement he = a.get("html");
      if (he != null && !he.isJsonNull()) {
         if (!he.isJsonObject() || he.getAsJsonObject().size() > MAX_ATRIBUTOS) {
            throw new IllegalArgumentException("html");
         }
         for (Map.Entry<String, JsonElement> e : he.getAsJsonObject().entrySet()) {
            JsonElement v = e.getValue();
            if (!HojaAspecto.ATRIBUTO.matcher(e.getKey()).matches() || v == null || !v.isJsonPrimitive()
               || !HojaAspecto.VALOR.matcher(v.getAsString()).matches()) {
               throw new IllegalArgumentException("html: " + e.getKey());
            }
            html.put(e.getKey(), v.getAsString());
         }
      }
      Set<String> hojas = new LinkedHashSet<>();
      JsonElement hs = a.get("hojas");
      if (hs == null || !hs.isJsonArray() || hs.getAsJsonArray().size() > MAX_HOJAS) {
         throw new IllegalArgumentException("hojas");
      }
      for (JsonElement e : hs.getAsJsonArray()) {
         if (!e.isJsonPrimitive() || !HojaAspecto.HOJA.matcher(e.getAsString()).matches()) {
            throw new IllegalArgumentException("hojas: css/[<carpeta>/]<nombre>.css o temas/<id>/tema.css");
         }
         hojas.add(e.getAsString());
      }
      return new Pedido(tema, html, new ArrayList<>(hojas));
   }

   /**
    * Pone el paquete pedido: si es el mismo que hay (y reciente), contesta ya; si hay uno igual en marcha, espera a ese.
    * Se completa con lo mismo que aspecto.leer más «rechazadas» (hojas que no pasaron la revisión).
    */
   public static CompletableFuture<JsonObject> poner(Pedido p) {
      String huella = p.huella();
      Paquete a = paquete();
      if (a != null && a.huella.equals(huella) && System.currentTimeMillis() - a.hecho < MISMO_MS) {
         JsonObject r = leer();
         r.add("rechazadas", new JsonArray());
         return CompletableFuture.completedFuture(r);
      }
      synchronized (EN_CURSO) {
         CompletableFuture<JsonObject> f = EN_CURSO.get(huella);
         if (f != null) {
            return f;
         }
         CompletableFuture<JsonObject> nuevo = CompletableFuture.supplyAsync(() -> {
            try {
               return hacer(p, huella);
            } catch (RuntimeException e) {
               throw e;
            } catch (Exception e) {
               throw new IllegalStateException(e.getMessage() == null ? e.toString() : e.getMessage());
            }
         }, HILO);
         EN_CURSO.put(huella, nuevo);
         nuevo.whenComplete((r, e) -> {
            synchronized (EN_CURSO) {
               EN_CURSO.remove(huella);
            }
         });
         return nuevo;
      }
   }

   private static JsonObject hacer(Pedido p, String huella) throws Exception {
      Paquete antes = paquete();
      String permiso = Medios.permisoMedia();
      long version = (antes == null ? 0L : antes.version) + 1L;
      Path dir = DIR.resolve("p" + version);
      borrar(dir);
      Files.createDirectories(dir);
      long[] bytes = {0L};
      int archivos = 0;
      List<String> hojas = new ArrayList<>();
      JsonArray rechazadas = new JsonArray();
      Set<String> recursos = new LinkedHashSet<>();
      for (String h : p.hojas) {
         byte[] crudo;
         try {
            crudo = bajar(permiso, h, HojaAspecto.MAX_HOJA);
         } catch (IOException e) {
            rechazadas.add(h + ": " + e.getMessage());
            continue;
         }
         HojaAspecto.Resultado res;
         try {
            res = HojaAspecto.revisar(h, new String(crudo, StandardCharsets.UTF_8));
         } catch (IllegalArgumentException e) {
            rechazadas.add(h + ": " + e.getMessage());
            System.err.println("[Lobos] Hoja de aspecto rechazada (" + h + "): " + e.getMessage());
            continue;
         }
         byte[] css = res.css().getBytes(StandardCharsets.UTF_8);
         if (bytes[0] + css.length > MAX_BYTES || ++archivos + recursos.size() > MAX_ARCHIVOS) {
            rechazadas.add(h + ": tope del paquete");
            continue;
         }
         bytes[0] += css.length;
         escribir(dir, h, css);
         hojas.add(h);
         recursos.addAll(res.recursos());
      }
      if (rechazadas.size() > 0) {
         // un tema a medias deja el chat sin sus hojas de disposición (prueba en juego, 3-dic-2026): o entero o nada,
         // y se queda lo que había (o el de serie)
         borrar(dir);
         System.err.println("[Lobos] Paquete de aspecto descartado entero: " + rechazadas);
         JsonObject r = leer();
         r.add("rechazadas", rechazadas);
         return r;
      }
      for (String r : recursos) {
         if (++archivos > MAX_ARCHIVOS) {
            System.err.println("[Lobos] Paquete de aspecto: más de " + MAX_ARCHIVOS + " archivos, el resto no se baja");
            break;
         }
         byte[] b = reutilizar(antes, r);
         if (b == null) {
            try {
               b = bajar(permiso, r, MAX_BYTES - bytes[0]);
            } catch (IOException e) {
               System.err.println("[Lobos] Paquete de aspecto: no se pudo bajar " + r + " (" + e.getMessage() + ")");
               continue;
            }
         }
         if (!pareceDeSuTipo(r, b)) {
            System.err.println("[Lobos] Paquete de aspecto: " + r + " no es lo que dice ser, no se guarda");
            continue;
         }
         if (bytes[0] + b.length > MAX_BYTES) {
            System.err.println("[Lobos] Paquete de aspecto: pasa de 8 MB, el resto no se baja");
            break;
         }
         bytes[0] += b.length;
         escribir(dir, r, b);
      }
      long hecho = System.currentTimeMillis();
      JsonObject pj = new JsonObject();
      pj.addProperty("version", version);
      pj.addProperty("tema", p.tema);
      JsonObject html = new JsonObject();
      p.html.forEach(html::addProperty);
      pj.add("html", html);
      JsonArray hs = new JsonArray();
      hojas.forEach(hs::add);
      pj.add("hojas", hs);
      pj.addProperty("huella", huella);
      pj.addProperty("hecho", hecho);
      Almacen.guardarTexto(dir.resolve("paquete.json"), pj.toString());
      Almacen.guardarTexto(ACTUAL, "p" + version); // el cambio de verdad: un archivo, escrito de una vez
      synchronized (Aspecto.class) {
         actual = new Paquete(version, p.tema, Map.copyOf(p.html), List.copyOf(hojas), huella, dir, hecho);
      }
      podar(dir, antes == null ? null : antes.dir);
      JsonObject r = leer();
      Eventos.emitir("aspecto", r);
      r.add("rechazadas", rechazadas);
      return r;
   }

   /** Si el paquete anterior (de menos de 6 h) ya tiene ese archivo, se copia en vez de bajarlo otra vez. */
   private static byte[] reutilizar(Paquete antes, String ruta) {
      if (antes == null || System.currentTimeMillis() - antes.hecho > 6 * MISMO_MS) {
         return null;
      }
      Path f = antes.dir.resolve(ruta).normalize();
      try {
         return f.startsWith(antes.dir) && Files.isRegularFile(f) && Files.size(f) <= MAX_BYTES ? Files.readAllBytes(f) : null;
      } catch (IOException e) {
         return null;
      }
   }

   private static byte[] bajar(String permiso, String ruta, long tope) throws IOException {
      HttpResponse<InputStream> r;
      try {
         r = HTTP.send(HttpRequest.newBuilder(URI.create(BASE + ruta)).timeout(Duration.ofSeconds(20))
            .header("Authorization", "Bearer " + permiso).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         throw new IOException("interrumpido");
      }
      try (InputStream in = r.body()) {
         if (r.statusCode() != 200) {
            throw new IOException("HTTP " + r.statusCode());
         }
         byte[] b = in.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, Math.max(0L, tope) + 1L));
         if (b.length > tope) {
            throw new IOException("demasiado grande");
         }
         return b;
      }
   }

   /** Mira la firma del archivo: que un .png sea PNG, un .woff2 sea WOFF2, un .svg sea SVG… */
   static boolean pareceDeSuTipo(String ruta, byte[] b) {
      if (b == null || b.length < 4) {
         return false;
      }
      String ext = ruta.substring(ruta.lastIndexOf('.') + 1);
      return switch (ext) {
         case "png" -> (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
         case "jpg" -> (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8;
         case "webp" -> b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
         case "woff2" -> b[0] == 'w' && b[1] == 'O' && b[2] == 'F' && b[3] == '2';
         case "svg" -> {
            String s = new String(b, 0, Math.min(b.length, 4096), StandardCharsets.UTF_8).toLowerCase(java.util.Locale.ROOT);
            yield s.contains("<svg");
         }
         default -> false;
      };
   }

   private static void escribir(Path dir, String ruta, byte[] b) throws IOException {
      Path f = dir.resolve(ruta).normalize();
      if (!f.startsWith(dir)) {
         throw new IOException("ruta fuera del paquete");
      }
      Files.createDirectories(f.getParent());
      Files.write(f, b);
   }

   /** Deja solo el paquete nuevo y el anterior. */
   private static void podar(Path nuevo, Path anterior) {
      try (Stream<Path> l = Files.list(DIR)) {
         for (Path d : l.toList()) {
            if (Files.isDirectory(d) && d.getFileName().toString().matches("p[0-9]{1,18}") && !d.equals(nuevo) && !d.equals(anterior)) {
               borrar(d);
            }
         }
      } catch (IOException e) {
         System.err.println("[Lobos] No se pudieron borrar paquetes de aspecto viejos: " + e.getMessage());
      }
   }

   private static void borrar(Path d) {
      if (!Files.exists(d)) {
         return;
      }
      try (Stream<Path> w = Files.walk(d)) {
         for (Path x : w.sorted(java.util.Comparator.reverseOrder()).toList()) {
            Files.deleteIfExists(x);
         }
      } catch (IOException e) {
         System.err.println("[Lobos] No se pudo borrar " + d.getFileName() + ": " + e.getMessage());
      }
   }
}
