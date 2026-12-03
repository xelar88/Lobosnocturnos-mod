package com.lobosnocturnos.chat;
import com.lobosnocturnos.nucleo.Preferencias;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.class_1297;
import net.minecraft.class_2338;
import net.minecraft.class_310;

/**
 * Spawns reales de DiosesMon para la wiki del clan («dónde aparece cada especie»). APAGADO de serie: solo
 * funciona si el jugador lo enciende en Ajustes y acepta la pantalla nativa que enumera lo que se envía
 * ({@link #CAMPOS}), ha aceptado la política de privacidad y está en Diosesmon ({@link #permitido}).
 *
 * Qué se envía de cada Pokémon salvaje a {@link #RADIO} bloques o menos: exactamente las claves de
 * {@link #ficha} (e, f, n, b, d, y, c, h, t) y nada más. Nunca: coordenadas, altura exacta, shiny, aspectos,
 * ni jefes o no capturables (esos Pokémon se saltan enteros: así no hay forma de saber, ni en el momento ni
 * después, quién encontró un shiny o un jefe ni dónde). Va ligado a la cuenta por el permiso del envío.
 * Se envían por lotes (cada {@link #LOTE} o cada 5 minutos) al servidor del clan.
 */
public final class Avistamientos {
   private static final String URL = Medios.SERVIDOR + "api/avistamientos";
   /** Versión del aviso que acepta el jugador. Si cambia lo que se envía, se sube y hay que volver a aceptarlo. */
   public static final int VERSION_AVISO = 1;
   public static final int RADIO = 64;
   private static final int MAX_PENDIENTES = 400, LOTE = 25;
   /** Lo que se envía de cada salvaje, campo a campo. La pantalla del aviso y los Ajustes enseñan esta misma lista. */
   public static final List<String> CAMPOS = List.of(
      "Especie",
      "Forma, si no es la normal (Alola, Galar…)",
      "Nivel",
      "Bioma en el que está",
      "Dimensión (qué mundo)",
      "Franja de altura de 16 bloques (no la altura exacta)",
      "Si tiene cielo abierto encima",
      "Momento del día: amanecer, día, atardecer o noche",
      "Si llueve o hay tormenta");
   public static final String PARA_QUE = "Para la wiki del clan: en qué bioma, a qué altura y a qué hora aparece cada especie en Diosesmon.";
   public static final String ALCANCE = "Se anotan los Pokémon salvajes a " + RADIO + " bloques o menos de ti y se envían en lotes cada pocos minutos. "
      + "Va ligado a tu cuenta: el envío lleva tu permiso (tu nick) y el servidor guarda qué nick ha visto cada especie en cada bioma, "
      + "para contar cuántos jugadores la han visto.";
   public static final String NUNCA = "Nunca se envían coordenadas ni tu posición, ni si el Pokémon es shiny, ni sus aspectos. "
      + "Los jefes y los Pokémon no capturables no se anotan.";
   /** Lo mismo en una línea, para la ayuda de la fila de Ajustes. */
   public static final String RESUMEN = "De los salvajes a " + RADIO + " bloques: especie, forma, nivel, bioma, dimensión, franja de altura, "
      + "cielo abierto, momento del día y lluvia, ligado a tu cuenta, para la wiki del clan. Sin coordenadas, shinies ni jefes.";
   private static final long CADA_MS = 5 * 60_000L;
   private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
   private static final Map<UUID, Boolean> VISTOS = new LinkedHashMap<>(512, 0.75F, false) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> e) {
         return size() > 5000;
      }
   };
   private static final List<JsonObject> PENDIENTES = new ArrayList<>();
   private static int tic;
   private static long ultimoEnvio = System.currentTimeMillis();
   private static volatile boolean enviando;

   private Avistamientos() {
   }

   /**
    * La regla, sin estado: interruptor encendido Y aviso de esta versión aceptado Y política de privacidad
    * aceptada Y en Diosesmon. Una config antigua con el interruptor encendido no tiene el consentimiento: no envía.
    */
   public static boolean permitido(boolean interruptor, int avisoAceptado, boolean privacidad, boolean enDiosesmon) {
      return interruptor && avisoAceptado == VERSION_AVISO && privacidad && enDiosesmon;
   }

   /** true si el jugador los tiene encendidos Y aceptó el aviso (lo que enseña Ajustes como «Sí»). */
   public static boolean consentidos() {
      return Preferencias.avistamientos() && Preferencias.avistamientosConsentidos() == VERSION_AVISO;
   }

   private static boolean activos(class_310 mc) {
      return permitido(Preferencias.avistamientos(), Preferencias.avistamientosConsentidos(),
         com.lobosnocturnos.nucleo.Privacidad.aceptada(), Presencia.enDiosesmon(mc));
   }

   /**
    * La ficha que se envía de un salvaje: SOLO estas claves. La altura va ya redondeada a su franja de 16.
    * Sin shiny, sin aspectos, sin jefe: quien llama ni siquiera pasa esos datos.
    */
   public static JsonObject ficha(String especie, String forma, int nivel, String bioma, String dim, int altura, boolean cielo,
      String momento, String tiempo) {
      JsonObject o = new JsonObject();
      o.addProperty("e", especie);
      if (forma != null && !forma.isEmpty() && !forma.equalsIgnoreCase("normal")) {
         o.addProperty("f", forma);
      }
      o.addProperty("n", nivel);
      if (bioma != null) {
         o.addProperty("b", bioma);
      }
      o.addProperty("d", dim);
      o.addProperty("y", Math.floorDiv(altura, 16) * 16);
      o.addProperty("c", cielo);
      o.addProperty("h", momento);
      if (tiempo != null) {
         o.addProperty("t", tiempo);
      }
      return o;
   }

   /** Lo llama el tick único del arranque. */
   public static void tick(class_310 mc) {
      if (++tic % 40 != 0) {
         return;
      }
      if (mc.field_1687 == null || mc.field_1724 == null || !activos(mc)) {
         PENDIENTES.clear(); // apagado, sin consentimiento o fuera de Diosesmon: lo anotado no se guarda para luego
         return;
      }
      long t0 = com.lobosnocturnos.nucleo.Medidor.empieza();
      try {
         mirar(mc);
      } catch (Throwable ignorado) {
      } finally {
         com.lobosnocturnos.nucleo.Medidor.fin(com.lobosnocturnos.nucleo.Medidor.Zona.AVISTAMIENTOS, t0);
      }
      long ahora = System.currentTimeMillis();
      if (!enviando && (PENDIENTES.size() >= LOTE || (!PENDIENTES.isEmpty() && ahora - ultimoEnvio > CADA_MS))) {
         if (activos(mc)) {
            enviar();
         }
      }
   }

   private static void mirar(class_310 mc) {
      var mundo = mc.field_1687;
      String dim = mundo.method_27983().method_29177().toString();
      long hora = mundo.method_8532() % 24000L;
      String momento = hora < 1000 ? "amanecer" : hora < 12000 ? "dia" : hora < 13000 ? "atardecer" : "noche";
      boolean lluvia = mundo.method_8419(), tormenta = mundo.method_8546();
      for (class_1297 e : mundo.method_18112()) {
         if (!(e instanceof PokemonEntity pe) || e.method_5858(mc.field_1724) > RADIO * RADIO) {
            continue;
         }
         UUID u = e.method_5667();
         if (VISTOS.containsKey(u)) {
            continue;
         }
         VISTOS.put(u, Boolean.TRUE);
         try {
            // solo salvajes: sin dueño, que no sean copias de combate ni estén atados a un pasto
            if (pe.method_6139() != null || pe.isBattleClone() || pe.getTethering() != null || pe.getExposedSpecies() == null) {
               continue;
            }
            if (pe.isUncatchable()) {
               continue; // jefe o evento (no capturable): no se anota nada de él
            }
            class_2338 pos = e.method_24515();
            String bioma = mundo.method_23753(pos).method_40230().map(k -> k.method_29177().toString()).orElse(null);
            String forma = pe.getExposedForm() != null ? pe.getExposedForm().getName() : "";
            // sin shiny ni aspectos: un shiny se anota como uno más de su especie
            JsonObject o = ficha(pe.getExposedSpecies().getResourceIdentifier().method_12832(), forma, pe.getPokemon().getLevel(), bioma, dim,
               pos.method_10264(), mundo.method_8311(pos), momento, tormenta ? "tormenta" : lluvia ? "lluvia" : null);
            if (PENDIENTES.size() < MAX_PENDIENTES) {
               PENDIENTES.add(o);
            }
         } catch (Throwable ignorado) {
         }
      }
   }

   private static void enviar() {
      if (!com.lobosnocturnos.nucleo.Privacidad.puedeEnviar()) {
         PENDIENTES.clear();
         return;
      }
      String token = Medios.webToken();
      if (token == null) {
         token = Medios.permisoAvist(); // sesion v2: permiso "avist" de 12 h
      }
      if (token == null) {
         Medios.pedirWebToken(true, () -> {
         }); // sesion v2: trae el permiso avist (el worker viejo contesta con el permiso v1, que tambien vale)
         ultimoEnvio = System.currentTimeMillis(); // se vuelve a intentar en el siguiente ciclo
         return;
      }
      JsonArray lote = new JsonArray();
      List<JsonObject> copia = new ArrayList<>(PENDIENTES);
      PENDIENTES.clear();
      copia.forEach(lote::add);
      enviando = true;
      ultimoEnvio = System.currentTimeMillis();
      HTTP.sendAsync(HttpRequest.newBuilder(URI.create(URL)).header("Authorization", "Bearer " + token)
            .header("content-type", "application/json").timeout(Duration.ofSeconds(20))
            .POST(HttpRequest.BodyPublishers.ofString(lote.toString())).build(), HttpResponse.BodyHandlers.discarding())
         .whenComplete((r, err) -> {
            enviando = false;
            if (err != null || r.statusCode() >= 500) {
               // sin conexión: se guardan para la próxima (sin pasar del tope)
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
