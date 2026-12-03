package com.lobosnocturnos.chat;
import com.lobosnocturnos.nucleo.Preferencias;
import com.lobosnocturnos.nucleo.Tonos;

import com.cobblemon.mod.common.api.battles.model.actor.ActorType;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ActiveClientBattlePokemon;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.ClientBattleActor;
import com.cobblemon.mod.common.client.battle.ClientBattlePokemon;
import com.cobblemon.mod.common.client.battle.ClientBattleSide;
import com.google.gson.Gson;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kotlin.Pair;
import net.minecraft.class_2561;
import net.minecraft.class_2583;
import net.minecraft.class_2588;
import net.minecraft.class_2960;
import net.minecraft.class_310;
import net.minecraft.class_5251;

/**
 * Puntos del clan: cada Pokemon SALVAJE que debilitas en un combate tuyo suma puntos, y
 * cada combate que ganas a un entrenador NPC tambien.
 * Lo detecta el paquete de debilitado de Cobblemon (DebilitadoMixin) y lo manda al
 * worker del clan, que lleva el ranking; el bot Lobosmon lo publica en Discord.
 * Solo se envia tu nick, la especie y el id del Pokemon (para no contarlo dos veces).
 */
public final class Puntos {
   private static final Gson GSON = new Gson();
   private static final HttpClient HTTP = HttpClient.newBuilder()
      .connectTimeout(Duration.ofSeconds(6)).build();
   private static final class_2960 FUENTE_CLAN = class_2960.method_60655("lobosnocturnos", "clan");
   /** Hilos de envío reutilizados (6.0.1; antes un hilo nuevo por salvaje): en paralelo como antes, se apagan a los 60 s. */
   private static final java.util.concurrent.ExecutorService ENVIOS = java.util.concurrent.Executors.newCachedThreadPool(r -> {
      Thread t = new Thread(r, "Lobos-Puntos");
      t.setDaemon(true);
      return t;
   });
   private static final String LOGO = String.valueOf('');

   // el mismo salvaje no cuenta dos veces aunque llegue el paquete repetido
   // (y el mismo combate ganado, por su id)
   private static final Map<UUID, Boolean> CONTADOS = new LinkedHashMap<>() {
      @Override
      protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> e) {
         return size() > 200;
      }
   };

   private Puntos() {
   }

   /** Llamado al llegar un BattleFaintPacket, antes de que Cobblemon anime la salida del Pokemon. */
   public static void alDebilitar(String pnx) {
      class_310 mc = class_310.method_1551();
      ClientBattle combate = CobblemonClient.INSTANCE.getBattle();
      if (mc == null || mc.field_1724 == null || combate == null || pnx == null) {
         return;
      }
      if (combate.getSpectating() || !combate.isPvW()
            || combate.getParticipatingActor(mc.field_1724.method_5667()) == null) {
         return;
      }
      Pair<ClientBattleActor, ActiveClientBattlePokemon> par = combate.getPokemonFromPNX(pnx);
      if (par == null || par.getFirst() == null || par.getSecond() == null
            || par.getFirst().getType() != ActorType.WILD) {
         return;
      }
      ClientBattlePokemon bp = par.getSecond().getBattlePokemon();
      if (bp == null) {
         return;
      }
      synchronized (CONTADOS) {
         if (CONTADOS.put(bp.getUuid(), Boolean.TRUE) != null) {
            return;
         }
      }
      String nick = Presencia.miNombre(); // null fuera de DiosesMon: no se envia nada
      if (nick == null || Presencia.bloqueado()) {
         return;
      }
      String cuerpo = GSON.toJson(Map.of("name", nick, "pokemon", bp.getSpecies().getName(),
         "id", bp.getUuid().toString(), "nivel", bp.getLevel(), "firma", Presencia.firma()));
      ENVIOS.execute(() -> enviar(cuerpo));
   }

   /**
    * Llamado con cada mensaje del combate. Si es el "X won!" de Cobblemon, X eres tu y el rival
    * es un entrenador NPC (no salvaje ni jugador), la victoria suma como un salvaje.
    */
   public static void alMensaje(List<class_2561> mensajes) {
      class_310 mc = class_310.method_1551();
      ClientBattle combate = CobblemonClient.INSTANCE.getBattle();
      if (mc == null || mc.field_1724 == null || combate == null || mensajes == null || combate.getSpectating()) {
         return;
      }
      ClientBattleActor yo = combate.getParticipatingActor(mc.field_1724.method_5667());
      if (yo == null) {
         return;
      }
      for (class_2561 m : mensajes) {
         if (m == null || !(m.method_10851() instanceof class_2588 tr) || !"cobblemon.battle.win".equals(tr.method_11022())) {
            continue;
         }
         StringBuilder ganador = new StringBuilder();
         for (Object a : tr.method_11023()) {
            ganador.append(a instanceof class_2561 t ? t.getString() : String.valueOf(a)).append(' ');
         }
         String nick = Presencia.miNombre(); // null fuera de DiosesMon: no se envia nada
         if (nick == null || Presencia.bloqueado() || !nombraA(ganador.toString(), nick)) {
            return; // gano el rival
         }
         String rival = rivalNpc(combate, yo);
         UUID id = combate.getBattleId();
         if (rival == null || id == null) {
            return;
         }
         synchronized (CONTADOS) {
            if (CONTADOS.put(id, Boolean.TRUE) != null) {
               return;
            }
         }
         String cuerpo = GSON.toJson(Map.of("name", nick, "tipo", "entrenador", "pokemon", rival,
            "id", id.toString(), "nivel", 0, "firma", Presencia.firma()));
         ENVIOS.execute(() -> enviar(cuerpo));
         return;
      }
   }

   /** true si el nick sale como palabra entera en el texto («Ana» no gana cuando gana «Hanako»). */
   private static boolean nombraA(String texto, String nick) {
      for (String palabra : texto.split("[^A-Za-z0-9_]+")) {
         if (palabra.equalsIgnoreCase(nick)) {
            return true;
         }
      }
      return false;
   }

   /** Nombre del entrenador NPC del otro lado; null si alli hay un salvaje o un jugador. */
   private static String rivalNpc(ClientBattle combate, ClientBattleActor yo) {
      String npc = null;
      for (ClientBattleSide lado : combate.getSides()) {
         if (lado == null || lado == yo.getSide()) {
            continue;
         }
         for (ClientBattleActor a : lado.getActors()) {
            if (a.getType() != ActorType.NPC) {
               return null;
            }
            if (npc == null) {
               npc = a.getDisplayName().getString();
            }
         }
      }
      return npc == null || npc.isBlank() ? null : npc;
   }

   /**
    * Manda el salvaje al worker. Si no hay red o el worker falla, reintenta (3 veces, con
    * espera creciente) para no perder el punto. Si el nick aun no esta dado de alta (kill en
    * los primeros segundos de la sesion), da el alta y vuelve a probar.
    */
   private static void enviar(String cuerpo) {
      long espera = 2000L;
      for (int intento = 0; intento < 4; intento++) {
         try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(Presencia.URL + "/kill?clan=" + Presencia.CLAVE))
               .timeout(Duration.ofSeconds(8))
               .header("content-type", "application/json")
               .POST(HttpRequest.BodyPublishers.ofString(cuerpo, StandardCharsets.UTF_8))
               .build();
            HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            Respuesta resp = GSON.fromJson(r.body(), Respuesta.class);
            if (r.statusCode() == 200) {
               if (resp != null && resp.ok && resp.puntos > 0) {
                  avisar(resp.puntos, resp.total);
               }
               if (resp != null) {
                  Premios.llegan(resp.premios);
               }
               return;
            }
            if (resp != null && "sin alta".equals(resp.error)) {
               Presencia.altaYa();
            } else if (resp != null && "bloqueado".equals(resp.error)) {
               Presencia.marcarBloqueado();
               return;
            } else if (r.statusCode() < 500) {
               return; // tope, datos malos...: reintentar no lo arregla
            }
         } catch (Throwable ignorado) {
            // sin red: se reintenta
         }
         try {
            Thread.sleep(espera);
         } catch (InterruptedException e) {
            return;
         }
         espera *= 3;
      }
   }

   private static void avisar(int puntos, int total) {
      class_310 mc = class_310.method_1551();
      mc.execute(() -> {
         if (mc.field_1724 == null) {
            return;
         }
         class_2561 msg = class_2561.method_43473()
            .method_10852(class_2561.method_43470(LOGO).method_10862(class_2583.field_24360.method_27704(FUENTE_CLAN)))
            .method_10852(class_2561.method_43470(" +" + puntos + " puntos para el clan (" + total + ")")
               .method_10862(class_2583.field_24360.method_27704(class_2583.field_24359)
                  .method_27703(class_5251.method_27717(0xF2C14E)).method_10982(true)));
         mc.field_1724.method_7353(msg, true);
         if (Preferencias.sonidoPuntos()) {
            Tonos.sonar(Preferencias.tonoPuntos(), Preferencias.volumenPuntos());
         }
      });
   }

   private static final class Respuesta {
      boolean ok;
      String error;
      int puntos;
      int total;
      List<Premios.Premio> premios; // 5.17.0: misiones y logros recién cobrados (parte 08, tarea 14)
   }
}
