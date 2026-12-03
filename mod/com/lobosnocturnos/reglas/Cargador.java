package com.lobosnocturnos.reglas;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.lobosnocturnos.chat.Presencia;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.class_310;

/**
 * De dónde sale el documento de reglas (17-reglas-remotas.md §3.3):
 *   - de serie: assets/lobosnocturnos/reglas-serie.json, dentro del jar (es tan de fiar como el propio jar);
 *   - caché: config/lobosnocturnos-reglas.json, el sobre {firma, cuerpo} tal como llegó del worker;
 *   - remoto: GET /reglas del worker, al entrar a un servidor y cada 30 min (±5), con If-None-Match.
 * Lo de fuera (caché y remoto) solo vale con la firma Ed25519 de la clave del jar. Gana la versión válida más alta y
 * nunca se acepta una menor que la cargada. Un fallo deja el documento que hay (como mucho una línea por hora en el log).
 */
public final class Cargador {
   private static final String SERIE = "/assets/lobosnocturnos/reglas-serie.json";
   private static final String CACHE = "lobosnocturnos-reglas.json";
   private static final long CADA_MS = 30 * 60_000L;
   private static final long AZAR_MS = 5 * 60_000L;
   private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
   private static volatile String etag;
   private static volatile long proxima = Long.MAX_VALUE;
   private static volatile boolean pidiendo;
   private static volatile long ultimoLog;

   private Cargador() {
   }

   private static Path cache() {
      return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve(CACHE);
   }

   private static void log(String m) {
      long t = System.currentTimeMillis();
      if (t - ultimoLog > 3_600_000L) {
         ultimoLog = t;
         System.err.println("[Lobos] Reglas: " + m);
      }
   }

   /** Al arrancar: la de serie y la caché; gana la versión más alta que valga. */
   public static void arrancar() {
      Motor mejor = null;
      String de = "serie";
      try (InputStream in = Cargador.class.getResourceAsStream(SERIE)) {
         if (in != null) {
            Validador.Resultado r = Validador.cargar(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            if (r.vale()) {
               mejor = r.motor();
            } else {
               System.err.println("[Lobos] Las reglas de serie no valen (" + r.error() + "): el chat se queda sin leer.");
            }
         }
      } catch (Exception e) {
         System.err.println("[Lobos] No se pudieron leer las reglas de serie: " + e);
      }
      try {
         Path p = cache();
         if (Files.isRegularFile(p) && Files.size(p) <= Validador.MAX_BYTES * 2L) {
            Motor m = deSobre(Files.readString(p, StandardCharsets.UTF_8));
            if (m != null && (mejor == null || m.version > mejor.version)) {
               mejor = m;
               de = "cache";
            }
         }
      } catch (Exception e) {
         log("caché ilegible: " + e.getMessage());
      }
      if (mejor != null) {
         Reglas.instalar(mejor, de);
         System.out.println("[Lobos] Reglas v" + mejor.version + " (" + de + "): " + mejor.reglas.size() + " cargadas, "
            + mejor.descartadas.size() + " descartadas.");
      }
   }

   /** Sobre {firma, cuerpo} -> motor, o null si la firma o el documento no valen. */
   static Motor deSobre(String texto) {
      try {
         JsonObject o = JsonParser.parseString(texto).getAsJsonObject();
         JsonElement f = o.get("firma"), c = o.get("cuerpo");
         if (f == null || c == null || !f.isJsonPrimitive() || !c.isJsonPrimitive()) {
            return null;
         }
         String cuerpo = c.getAsString();
         if (!Firma.valida(cuerpo, f.getAsString())) {
            log("documento sin firma válida (se sigue con el que hay)");
            return null;
         }
         Validador.Resultado r = Validador.cargar(cuerpo);
         if (!r.vale()) {
            log("documento firmado que no vale: " + r.error());
            return null;
         }
         return r.motor();
      } catch (RuntimeException e) {
         return null;
      }
   }

   /** Al entrar a un servidor: se pide ya. */
   public static void alEntrar() {
      proxima = 0L;
   }

   /** Tick del cliente: pide cuando toca (30 min ± 5). */
   public static void tick() {
      if (System.currentTimeMillis() >= proxima) {
         pedir();
      }
   }

   private static void pedir() {
      if (pidiendo || !com.lobosnocturnos.nucleo.Privacidad.puedeEnviar()) {
         return;
      }
      proxima = System.currentTimeMillis() + CADA_MS + ThreadLocalRandom.current().nextLong(-AZAR_MS, AZAR_MS + 1);
      if (Firma.PUBLICA.isEmpty()) {
         return; // sin clave en el jar no vale ningún documento remoto: ni se pide
      }
      pidiendo = true;
      HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(Presencia.urlWorker() + "/reglas?clan=" + Presencia.claveClan()))
         .timeout(Duration.ofSeconds(10)).GET();
      String e = etag;
      if (e != null) {
         b.header("If-None-Match", e);
      }
      HTTP.sendAsync(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).whenComplete((r, ex) -> {
         pidiendo = false;
         if (ex != null || r == null) {
            log("sin red con el worker");
            return;
         }
         if (r.statusCode() == 304) {
            return;
         }
         String cuerpo = r.body();
         if (r.statusCode() != 200 || cuerpo == null || cuerpo.length() > Validador.MAX_BYTES * 2) {
            log("el worker contesta " + r.statusCode());
            return;
         }
         Motor m = deSobre(cuerpo);
         if (m == null) {
            return;
         }
         r.headers().firstValue("etag").ifPresent(t -> etag = t);
         if (m.version <= Reglas.version()) {
            return; // nunca hacia atrás (ni la misma otra vez)
         }
         guardar(cuerpo);
         class_310 mc = class_310.method_1551();
         Runnable poner = () -> {
            if (Reglas.instalarSiMayor(m, "remoto")) {
               System.out.println("[Lobos] Reglas v" + m.version + " (remoto): " + m.reglas.size() + " cargadas.");
            }
         };
         if (mc != null) {
            mc.execute(poner);
         } else {
            poner.run();
         }
      });
   }

   /** Caché: archivo temporal y renombrado (nunca un archivo a medias). */
   private static void guardar(String sobre) {
      try {
         Path p = cache();
         Path tmp = p.resolveSibling(CACHE + ".tmp");
         Files.writeString(tmp, sobre, StandardCharsets.UTF_8);
         try {
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
         }
      } catch (Exception e) {
         log("no se pudo guardar la caché: " + e.getMessage());
      }
   }
}
