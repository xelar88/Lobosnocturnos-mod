package com.lobosnocturnos.app;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lobosnocturnos.chat.Aspecto;
import com.lobosnocturnos.chat.MiCara;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Lo que contesta el mod en el origen sellado (6.1.0, 3-dic-2026, 23-chat-sellado.md): el chat del jar, el paquete
 * de aspecto, las caras y los medios del chat. Nada de esto sale a la red salvo los medios, que el mod baja de
 * https://lobosmon.es/media/&lt;id&gt;/&lt;archivo&gt; (ruta pública) y guarda en caché (memoria 48 MB y disco 256 MB).
 * 3-dic-2026: los baja SOLO cuando llega el sobre del clan que los cita (precargar, desde ConexionClan), nunca porque
 * los pida la página: así ni el CSS del aspecto ni nada que se pinte puede convertir lo que hay en pantalla (un
 * susurro, un nick) en peticiones que lleguen a un servidor. La página solo recibe lo que ya está en caché o bajando.
 * Las respuestas se arman fuera de los hilos de CEF; RespuestaCef solo las copia.
 */
public final class Servidor {
   /** Respuesta lista para CEF. */
   record Resp(int estado, String mime, byte[] cuerpo, Map<String, String> cabeceras) {
   }

   private static final byte[] VACIO = new byte[0];
   private static final String MEDIOS = "https://lobosmon.es/media/";
   private static final long MAX_MEDIO = 64L * 1024 * 1024;
   private static final long MAX_MEMORIA = 48L * 1024 * 1024, MAX_EN_MEMORIA = 8L * 1024 * 1024, MAX_DISCO = 256L * 1024 * 1024;
   /** Si no hay cara (ni la del jar), un círculo gris: nunca se pide a la red. */
   private static final byte[] CARA_SERIE = ("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 64 64\"><rect width=\"64\" height=\"64\" "
      + "rx=\"8\" fill=\"#3a3346\"/><circle cx=\"32\" cy=\"26\" r=\"12\" fill=\"#6d6480\"/><rect x=\"14\" y=\"42\" width=\"36\" height=\"16\" "
      + "rx=\"8\" fill=\"#6d6480\"/></svg>").getBytes(StandardCharsets.UTF_8);
   private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
      .followRedirects(HttpClient.Redirect.NEVER).build();
   private static final ExecutorService HILOS = Executors.newFixedThreadPool(3, r -> {
      Thread t = new Thread(r, "Lobos-sellado");
      t.setDaemon(true);
      return t;
   });
   /** Bajadas de medios (precargar): aparte, para que una cola larga no retrase lo que la página pide al disco. */
   private static final ExecutorService BAJADAS = Executors.newFixedThreadPool(2, r -> {
      Thread t = new Thread(r, "Lobos-medios");
      t.setDaemon(true);
      return t;
   });
   /** Recursos del jar ya leídos (no cambian mientras el juego está abierto). */
   private static final Map<String, byte[]> JAR = new ConcurrentHashMap<>();
   private static final LinkedHashMap<String, byte[]> MEMORIA = new LinkedHashMap<>(64, 0.75f, true);
   private static long enMemoria;
   private static final Map<String, CompletableFuture<byte[]>> BAJANDO = new HashMap<>();

   private Servidor() {
   }

   /** Atiende una petición al host sellado. Nunca falla: lo que no hay es 404. */
   static CompletableFuture<Resp> atender(String url, String metodo, String rango) {
      if (metodo != null && !metodo.equals("GET") && !metodo.equals("HEAD")) {
         return CompletableFuture.completedFuture(error(405));
      }
      Sellado.Pedido p = Sellado.pedido(url);
      if (p == null) {
         return CompletableFuture.completedFuture(error(404));
      }
      CompletableFuture<Resp> f = switch (p.tipo()) {
         case CHAT -> CompletableFuture.supplyAsync(() -> deJar(p.resto()), HILOS);
         case ASPECTO -> CompletableFuture.supplyAsync(() -> deAspecto(p.resto()), HILOS);
         case CARA -> cara(p.resto());
         case MEDIA -> medio(p.resto(), rango);
      };
      boolean cabeza = "HEAD".equals(metodo);
      return f.exceptionally(e -> {
         System.err.println("[Lobos] Chat sellado: fallo sirviendo " + p.tipo() + " " + p.resto() + ": " + e);
         return error(500);
      }).thenApply(r -> cabeza ? new Resp(r.estado, r.mime, VACIO, r.cabeceras) : r);
   }

   static Resp error(int estado) {
      Map<String, String> c = cabeceras("text/plain", false);
      return new Resp(estado, "text/plain", VACIO, c);
   }

   private static Map<String, String> cabeceras(String mime, boolean cachear) {
      Map<String, String> c = new HashMap<>();
      c.put("Content-Type", Sellado.texto(mime) ? mime + "; charset=utf-8" : mime);
      c.put("Content-Security-Policy", "text/html".equals(mime) ? Sellado.CSP : Sellado.CSP_RECURSO);
      c.put("X-Content-Type-Options", "nosniff");
      c.put("Referrer-Policy", "no-referrer");
      c.put("Cache-Control", cachear ? "max-age=86400" : "no-cache");
      return c;
   }

   private static Resp ok(String nombre, byte[] b, boolean cachear) {
      String mime = Sellado.mime(nombre);
      if (mime == null) {
         return error(404);
      }
      return new Resp(200, mime, b, cabeceras(mime, cachear));
   }

   // ---------------------------------------------------------------- /chat/** (jar)

   private static Resp deJar(String ruta) {
      byte[] b = jar(ruta);
      return b == null ? error(404) : ok(ruta, b, false);
   }

   /** Recurso del jar assets/lobosnocturnos/chat/&lt;ruta&gt;, o null. */
   static byte[] jar(String ruta) {
      byte[] b = JAR.get(ruta);
      if (b != null) {
         return b;
      }
      try (InputStream in = Servidor.class.getResourceAsStream("/assets/lobosnocturnos/chat/" + ruta)) {
         if (in == null) {
            return null;
         }
         b = in.readNBytes(16 * 1024 * 1024);
      } catch (IOException e) {
         return null;
      }
      JAR.put(ruta, b);
      return b;
   }

   /** true si el jar trae el chat sellado (si no, el chat sigue en la web remota como hasta 6.0.8). */
   static boolean hayChat() {
      return jar("index.html") != null;
   }

   private static Boolean hayFunciones;

   /** true si la página sellada del jar trae la vista Funciones (js/vistas/funciones.js); si no, sigue en la web remota. */
   static boolean hayFunciones() {
      Boolean h = hayFunciones;
      if (h == null) {
         h = hayChat() && jar("js/vistas/funciones.js") != null;
         hayFunciones = h;
      }
      return h;
   }

   // ---------------------------------------------------------------- /aspecto/**

   private static Resp deAspecto(String ruta) {
      Path f = Aspecto.archivo(ruta);
      if (f == null) {
         return error(404);
      }
      try {
         if (Files.size(f) > 8L * 1024 * 1024) {
            return error(404);
         }
         return ok(ruta, Files.readAllBytes(f), false);
      } catch (IOException e) {
         return error(404);
      }
   }

   // ---------------------------------------------------------------- /cara/<nick>.png

   /** La cara que el mod ya sabe hacer (op «cara»: el propio jugador o alguien conectado); si no, la de serie. */
   private static CompletableFuture<Resp> cara(String nick) {
      CompletableFuture<Object> enJuego = new CompletableFuture<>();
      net.minecraft.class_310.method_1551().execute(() -> {
         try {
            enJuego.complete(nick.length() >= 2 ? MiCara.cara(nick) : null);
         } catch (Throwable e) {
            enJuego.complete(null);
         }
      });
      return enJuego.thenCompose(o -> o instanceof CompletableFuture<?> f ? f.thenApply(x -> (Object) x) : CompletableFuture.completedFuture(o))
         .completeOnTimeout(null, 3, TimeUnit.SECONDS)
         .thenApply(o -> {
            byte[] png = png(o);
            if (png != null) {
               return ok("cara.png", png, false);
            }
            byte[] serie = jar("img/cara-defecto.svg");
            return ok("cara.svg", serie != null ? serie : CARA_SERIE, false);
         });
   }

   private static byte[] png(Object o) {
      if (!(o instanceof JsonObject j)) {
         return null;
      }
      JsonElement c = j.get("cara");
      String prefijo = "data:image/png;base64,";
      if (c == null || !c.isJsonPrimitive() || !c.getAsString().startsWith(prefijo)) {
         return null;
      }
      try {
         return Base64.getDecoder().decode(c.getAsString().substring(prefijo.length()));
      } catch (IllegalArgumentException e) {
         return null;
      }
   }

   // ---------------------------------------------------------------- /media/<id>/<archivo>

   private static CompletableFuture<Resp> medio(String clave, String rango) {
      return bytesMedio(clave, false).thenApply(b -> {
         if (b == null) {
            return error(404);
         }
         Resp r = ok(clave, b, true);
         r.cabeceras.put("Accept-Ranges", "bytes");
         long[] t = Sellado.rango(rango, b.length);
         if (t == null) {
            return r;
         }
         byte[] trozo = java.util.Arrays.copyOfRange(b, (int) t[0], (int) t[1] + 1);
         Map<String, String> c = new HashMap<>(r.cabeceras);
         c.put("Content-Range", "bytes " + t[0] + "-" + t[1] + "/" + b.length);
         return new Resp(206, r.mime, trozo, c);
      });
   }

   /**
    * Archivos que pide la página de un medio (Sellado.ARCHIVOS_MEDIO): imagen, la miniatura y la grande (y la png si
    * falta alguna); vídeo, el póster y el vídeo.
    */
   private static final java.util.regex.Pattern ID_MEDIO = java.util.regex.Pattern.compile("[0-9a-f]{12}");

   /** Baja (si no está ya) un medio citado por un sobre del clan. Lo llama ConexionClan; nunca la página. */
   public static void precargar(String id, String tipo) {
      if (id == null || !ID_MEDIO.matcher(id).matches()) {
         return;
      }
      if ("video".equals(tipo)) {
         bytesMedio(id + "/poster.webp", true);
         bytesMedio(id + "/video.webm", true);
      } else if ("imagen".equals(tipo)) {
         CompletableFuture<byte[]> mini = bytesMedio(id + "/mini.webp", true);
         CompletableFuture<byte[]> img = bytesMedio(id + "/img.webp", true);
         mini.thenCombine(img, (a, b) -> a == null || b == null).thenAccept(falta -> {
            if (falta) {
               bytesMedio(id + "/img.png", true); // la página prueba la png si la webp no está
            }
         });
      }
   }

   /**
    * Bytes del medio: memoria, disco o (solo si red) lobosmon.es, una sola bajada a la vez por medio. Sin red (lo pide
    * la página), lo que no esté en caché ni bajando es null: nunca sale a la red por una petición de la página.
    */
   private static CompletableFuture<byte[]> bytesMedio(String clave, boolean red) {
      synchronized (MEMORIA) {
         byte[] b = MEMORIA.get(clave);
         if (b != null) {
            return CompletableFuture.completedFuture(b);
         }
      }
      synchronized (BAJANDO) {
         CompletableFuture<byte[]> f = BAJANDO.get(clave);
         if (f != null) {
            return f;
         }
         if (!red) {
            return CompletableFuture.supplyAsync(() -> traer(clave, false), HILOS); // solo disco: no se apunta en BAJANDO
         }
         CompletableFuture<byte[]> nuevo = CompletableFuture.supplyAsync(() -> traer(clave, true), BAJADAS);
         BAJANDO.put(clave, nuevo);
         nuevo.whenComplete((b, e) -> {
            synchronized (BAJANDO) {
               BAJANDO.remove(clave);
            }
         });
         return nuevo;
      }
   }

   private static Path dirCache() {
      return net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("lobosnocturnos-cache").resolve("media");
   }

   private static byte[] traer(String clave, boolean red) {
      Path f = dirCache().resolve(clave.replace('/', '_'));
      try {
         if (Files.isRegularFile(f) && Files.size(f) <= MAX_MEDIO) {
            byte[] b = Files.readAllBytes(f);
            recordar(clave, b);
            return b;
         }
      } catch (IOException ignorado) {
         // se baja otra vez
      }
      if (!red || !com.lobosnocturnos.nucleo.Privacidad.puedeEnviar()) {
         return null;
      }
      byte[] b;
      try {
         HttpResponse<InputStream> r = HTTP.send(HttpRequest.newBuilder(URI.create(MEDIOS + clave)).timeout(Duration.ofSeconds(30))
            .GET().build(), HttpResponse.BodyHandlers.ofInputStream());
         try (InputStream in = r.body()) {
            if (r.statusCode() != 200) {
               return null;
            }
            b = in.readNBytes((int) MAX_MEDIO + 1);
         }
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         return null;
      } catch (IOException e) {
         return null;
      }
      if (b.length == 0 || b.length > MAX_MEDIO) {
         return null;
      }
      recordar(clave, b);
      guardarEnDisco(f, b);
      return b;
   }

   private static void recordar(String clave, byte[] b) {
      if (b.length > MAX_EN_MEMORIA) {
         return;
      }
      synchronized (MEMORIA) {
         if (MEMORIA.put(clave, b) == null) {
            enMemoria += b.length;
         }
         var it = MEMORIA.entrySet().iterator();
         while (enMemoria > MAX_MEMORIA && it.hasNext()) {
            enMemoria -= it.next().getValue().length;
            it.remove();
         }
      }
   }

   private static synchronized void guardarEnDisco(Path f, byte[] b) {
      try {
         Path dir = f.getParent();
         Files.createDirectories(dir);
         Path tmp = dir.resolve(f.getFileName() + ".tmp");
         Files.write(tmp, b);
         Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
         // tope del disco: fuera los más viejos
         java.util.List<Path> l;
         try (var s = Files.list(dir)) {
            l = new java.util.ArrayList<>(s.filter(Files::isRegularFile).toList());
         }
         long total = 0L;
         Map<Path, long[]> datos = new HashMap<>();
         for (Path x : l) {
            long[] d = {Files.size(x), Files.getLastModifiedTime(x).toMillis()};
            datos.put(x, d);
            total += d[0];
         }
         if (total > MAX_DISCO) {
            l.sort(java.util.Comparator.comparingLong(x -> datos.get(x)[1]));
            for (Path x : l) {
               if (total <= MAX_DISCO * 3 / 4) {
                  break;
               }
               total -= datos.get(x)[0];
               Files.deleteIfExists(x);
            }
         }
      } catch (IOException e) {
         System.err.println("[Lobos] No se pudo guardar un medio del chat en caché: " + e.getMessage());
      }
   }
}
