package com.lobosnocturnos.chat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.lobosnocturnos.nucleo.Preferencias;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.class_1297;
import net.minecraft.class_2338;
import net.minecraft.class_2586;
import net.minecraft.class_2818;
import net.minecraft.class_310;
import net.minecraft.class_7923;

/**
 * Recolector ampliado (parte 05, 05-W17): paradas y NPC con nombre del servidor, para la pestaña Servidor de la
 * wiki. Apagado por defecto (Ajustes › Avisos › «Recolector ampliado»). Qué se busca y en qué dimensiones NO va en
 * el jar: lo dice el servidor (lugares-reglas.json, que pone el dueño); sin reglas o con «activo: false» no se mira
 * nada. Fuera de las dimensiones de la lista (el mundo de bases) nunca se apunta una posición. Solo en DiosesMon.
 */
public final class Lugares {
   private static final String REGLAS = Medios.SERVIDOR + "api/lugares/reglas";
   private static final String LOTE = Medios.SERVIDOR + "api/lugares/lote";
   private static final int RADIO_CHUNKS = 4, MAX_PENDIENTES = 200, LOTE_MIN = 20;
   private static final long CADA_MS = 5 * 60_000L, REGLAS_CADA_MS = 30 * 60_000L;
   private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
   private static final Set<String> VISTOS = new HashSet<>();
   private static final List<JsonObject> PENDIENTES = new ArrayList<>();

   private record Reglas(boolean activo, Set<String> dimensiones, Set<String> bloques, Set<String> entidades) {
   }

   private static volatile Reglas reglas;
   private static volatile long reglasEn;
   private static volatile boolean pidiendo, enviando;
   private static long ultimoEnvio = System.currentTimeMillis();
   private static int tic;

   private Lugares() {
   }

   public static void tick(class_310 mc) {
      if (++tic % 100 != 0 || mc.field_1687 == null || mc.field_1724 == null || !Preferencias.recolector() || !Presencia.enDiosesmon(mc)) {
         return;
      }
      if (!com.lobosnocturnos.nucleo.Privacidad.aceptada()) {
         PENDIENTES.clear(); // sin política aceptada no se pide ni se envía nada
         return;
      }
      long ahora = System.currentTimeMillis();
      if (!pidiendo && ahora - reglasEn > REGLAS_CADA_MS) {
         pedirReglas();
      }
      Reglas r = reglas;
      if (r == null || !r.activo) {
         return;
      }
      String dim = mc.field_1687.method_27983().method_29177().toString();
      if (r.dimensiones.contains(dim)) {
         long t0 = com.lobosnocturnos.nucleo.Medidor.empieza();
         try {
            mirar(mc, r, dim);
         } catch (Throwable ignorado) {
         } finally {
            com.lobosnocturnos.nucleo.Medidor.fin(com.lobosnocturnos.nucleo.Medidor.Zona.AVISTAMIENTOS, t0);
         }
      }
      if (!enviando && (PENDIENTES.size() >= LOTE_MIN || !PENDIENTES.isEmpty() && ahora - ultimoEnvio > CADA_MS)) {
         enviar();
      }
   }

   private static void mirar(class_310 mc, Reglas r, String dim) {
      var mundo = mc.field_1687;
      if (!r.bloques.isEmpty()) {
         class_2338 yo = mc.field_1724.method_24515();
         int cx = yo.method_10263() >> 4, cz = yo.method_10260() >> 4;
         for (int dx = -RADIO_CHUNKS; dx <= RADIO_CHUNKS; dx++) {
            for (int dz = -RADIO_CHUNKS; dz <= RADIO_CHUNKS; dz++) {
               class_2818 ch = mundo.method_8497(cx + dx, cz + dz);
               if (ch == null) {
                  continue;
               }
               for (class_2586 be : ch.method_12214().values()) {
                  String id = class_7923.field_41175.method_10221(be.method_11010().method_26204()).toString();
                  if (r.bloques.contains(id)) {
                     apuntar("parada", id, null, dim, be.method_11016());
                  }
               }
            }
         }
      }
      if (!r.entidades.isEmpty()) {
         for (class_1297 e : mundo.method_18112()) {
            if (e.method_5858(mc.field_1724) > 96 * 96 || !e.method_16914()) {
               continue; // solo NPC con nombre puesto (taxis, entrenadores, tenderos)
            }
            String id = class_7923.field_41177.method_10221(e.method_5864()).toString();
            if (r.entidades.contains(id)) {
               apuntar("npc", id, e.method_5477().getString(), dim, e.method_24515());
            }
         }
      }
   }

   private static void apuntar(String tipo, String id, String nombre, String dim, class_2338 p) {
      String clave = tipo + "|" + id + "|" + dim + "|" + p.method_10263() + "|" + p.method_10264() + "|" + p.method_10260();
      if (VISTOS.size() > 5000) {
         VISTOS.clear(); // antes se quedaba lleno y no se apuntaba nada más en toda la partida
      }
      if (PENDIENTES.size() >= MAX_PENDIENTES || !VISTOS.add(clave)) { // con la cola llena no se da por visto
         return;
      }
      JsonObject o = new JsonObject();
      o.addProperty("t", tipo);
      o.addProperty("id", id);
      if (nombre != null) {
         String n = nombre.replaceAll("[\\p{Cntrl}§]", "").trim();
         if (!n.isEmpty()) {
            o.addProperty("n", n.length() > 40 ? n.substring(0, 40) : n);
         }
      }
      o.addProperty("d", dim);
      o.addProperty("x", p.method_10263());
      o.addProperty("y", p.method_10264());
      o.addProperty("z", p.method_10260());
      PENDIENTES.add(o);
   }

   private static void pedirReglas() {
      pidiendo = true;
      HTTP.sendAsync(HttpRequest.newBuilder(URI.create(REGLAS)).timeout(Duration.ofSeconds(15)).GET().build(),
            HttpResponse.BodyHandlers.ofString())
         .whenComplete((resp, err) -> {
            pidiendo = false;
            reglasEn = System.currentTimeMillis();
            if (err != null || resp.statusCode() != 200) {
               return; // sin reglas: se sigue sin mirar nada (o con las de antes)
            }
            try {
               JsonObject o = JsonParser.parseString(resp.body()).getAsJsonObject();
               reglas = new Reglas(o.has("activo") && o.get("activo").getAsBoolean(), ids(o, "dimensiones"), ids(o, "bloques"), ids(o, "entidades"));
            } catch (Exception e) {
               reglas = null;
            }
         });
   }

   private static Set<String> ids(JsonObject o, String campo) {
      Set<String> s = new HashSet<>();
      if (o.has(campo) && o.get(campo).isJsonArray()) {
         for (JsonElement e : o.getAsJsonArray(campo)) {
            if (e.isJsonPrimitive() && s.size() < 50) {
               String v = e.getAsString();
               if (v.matches("[a-z0-9_:/.-]{1,80}")) {
                  s.add(v);
               }
            }
         }
      }
      return Set.copyOf(s);
   }

   private static void enviar() {
      String token = Medios.webToken();
      if (token == null) {
         token = Medios.permisoAvist();
      }
      ultimoEnvio = System.currentTimeMillis();
      if (!com.lobosnocturnos.nucleo.Privacidad.puedeEnviar()) {
         PENDIENTES.clear();
         return;
      }
      if (token == null) {
         return; // sin permiso aún: lo pide Avistamientos; se intenta en el siguiente ciclo
      }
      JsonArray lote = new JsonArray();
      List<JsonObject> copia = new ArrayList<>(PENDIENTES);
      PENDIENTES.clear();
      copia.forEach(lote::add);
      enviando = true;
      HTTP.sendAsync(HttpRequest.newBuilder(URI.create(LOTE)).header("Authorization", "Bearer " + token)
            .header("content-type", "application/json").timeout(Duration.ofSeconds(20))
            .POST(HttpRequest.BodyPublishers.ofString(lote.toString())).build(), HttpResponse.BodyHandlers.discarding())
         .whenComplete((r, err) -> {
            enviando = false;
            if (err != null || r.statusCode() >= 500) {
               class_310.method_1551().execute(() -> {
                  for (JsonObject o : copia) {
                     if (PENDIENTES.size() < MAX_PENDIENTES) {
                        PENDIENTES.add(o);
                     }
                  }
               });
            }
         });
   }
}
