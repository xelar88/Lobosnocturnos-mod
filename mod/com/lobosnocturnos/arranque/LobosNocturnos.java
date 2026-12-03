package com.lobosnocturnos.arranque;

import com.lobosnocturnos.chat.Avistamientos;
import com.lobosnocturnos.chat.Bandeja;
import com.lobosnocturnos.chat.Caras;
import com.lobosnocturnos.chat.Clan;
import com.lobosnocturnos.chat.LectorChat;
import com.lobosnocturnos.chat.Presencia;
import com.lobosnocturnos.criadores.CriaClient;
import com.lobosnocturnos.nucleo.Afk;
import com.lobosnocturnos.nucleo.Diagnostico;
import com.lobosnocturnos.nucleo.Medidor;
import com.lobosnocturnos.nucleo.Paleta;
import com.lobosnocturnos.nucleo.Preferencias;
import com.lobosnocturnos.nucleo.Tema;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;

/**
 * Único punto de entrada del mod (fabric.mod.json). Arranca todo en orden y registra un solo tick y un
 * solo HUD, que llaman a cada parte. Si la capa del PC falla al arrancar, el resto sigue sin ella.
 */
public final class LobosNocturnos implements ClientModInitializer {
   private static long ultimoError = 0L;
   private static int ticksReglas;

   @Override
   public void onInitializeClient() {
      borrarRestosViejos();
      Preferencias.cargar();
      // 6.0.4: reglas remotas del chat (de serie, caché firmada o worker); antes que nada que lea el chat
      com.lobosnocturnos.reglas.Reglas.salida(com.lobosnocturnos.chat.SalidaJuego.I);
      com.lobosnocturnos.chat.SalidaJuego.abridor(r -> Entradas.abrir(Entradas.Destino.APP, r));
      com.lobosnocturnos.reglas.Cargador.arrancar();
      Paleta.aplicar(Tema.porId(Preferencias.tema()));
      Bandeja.get().cargar();
      Bandeja.get().arrancarGuardado();
      Presencia.arrancar();
      Medidor.arrancar();
      Afk.arrancar();
      Teclas.registrar();
      com.lobosnocturnos.app.PantallaApp.configurar(Teclas.abrir(), () -> Entradas.abrir(Entradas.Destino.AJUSTES, null));
      Comandos.registrar();
      // puente con la app web (API 2): operaciones, permisos, límites y memoria de eventos
      com.lobosnocturnos.puente.Puerta.arrancar(Presencia.version());
      com.lobosnocturnos.app.PantallaConfirmar.registrar(); // 3-dic-2026: confirmación nativa de los comandos que pide la web
      com.lobosnocturnos.puente.OpsSesion.alPedirAjustes(() -> Entradas.abrir(Entradas.Destino.AJUSTES, null));

      // devolver false oculta la linea del chat vanilla
      ClientReceiveMessageEvents.ALLOW_GAME.register((mensaje, overlay) ->
         !com.lobosnocturnos.nucleo.Privacidad.aceptada() || overlay || mensaje == null || !seguro(mensaje));
      ClientReceiveMessageEvents.ALLOW_CHAT.register((mensaje, firmado, emisor, params, momento) ->
         !com.lobosnocturnos.nucleo.Privacidad.aceptada() || mensaje == null || !seguroChat(mensaje, params));

      // cada parte va por separado: un fallo en una no tira el juego (una excepción en el tick cierra Minecraft)
      ClientTickEvents.END_CLIENT_TICK.register(mc -> {
         long t0 = Medidor.empieza();
         try {
            parte("presencia", () -> Presencia.tick(mc)); // 6.1.0: el nick que ven los hilos de red, leído aquí
            parte("teclas", () -> Teclas.tick(mc));
            parte("entradas", () -> Entradas.tick(mc));
            if (!com.lobosnocturnos.nucleo.Privacidad.aceptada()) {
               parte("navegador", com.lobosnocturnos.app.Navegador::tick);
               return; // revisión 3-dic-2026: sin la política aceptada el mod entero queda apagado
            }
            parte("clan", () -> Clan.tick(mc));
            parte("puente", () -> com.lobosnocturnos.puente.Puerta.tick(mc));
            parte("navegador", com.lobosnocturnos.app.Navegador::tick);
            parte("reglas", () -> {
               com.lobosnocturnos.reglas.Cargador.tick();
               if (++ticksReglas % 20 == 0) {
                  com.lobosnocturnos.reglas.Reglas.tick(); // caducan los elementos de las listas
               }
            });
         } finally {
            Medidor.fin(Medidor.Zona.TICK, t0);
         }
         parte("avistamientos", () -> Avistamientos.tick(mc));
         parte("premios", () -> com.lobosnocturnos.chat.Premios.tick(mc));
         parte("lugares", () -> com.lobosnocturnos.chat.Lugares.tick(mc));
         parte("cara", () -> com.lobosnocturnos.chat.MiCara.tick(mc));
         if (Entradas.pcActivo) {
            CriaClient.tick(mc);
         }
      });

      // un solo HUD: las marcas de IVs del PC y, desde 6.0.3, los avisos en pantalla con la app cerrada
      HudRenderCallback.EVENT.register((ctx, delta) -> {
         if (!com.lobosnocturnos.nucleo.Privacidad.aceptada()) {
            return;
         }
         long t0 = Medidor.empieza();
         try {
            if (Entradas.pcActivo) {
               parte("marcas", () -> CriaClient.hud(ctx));
            }
            parte("avisos", () -> com.lobosnocturnos.chat.AvisosHud.pintar(ctx));
         } finally {
            Medidor.fin(Medidor.Zona.HUD, t0);
         }
      });

      // al entrar a un servidor, pedir ya la lista de conectados en vez de esperar al siguiente ping
      ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> {
         Presencia.refrescar();
         Diagnostico.comprobar();
         com.lobosnocturnos.chat.MiCara.entrar(); // la cara de la skin se vuelve a subir al entrar
         mc.execute(() -> com.lobosnocturnos.puente.Puerta.conexion(true));
         com.lobosnocturnos.chat.ConexionClan.entrar(); // 6.1.0: se conecta en cuanto se sepa el nick (y si eres miembro)
         pedirPestanas();
         com.lobosnocturnos.reglas.Cargador.alEntrar(); // reglas del worker: al entrar y cada 30 min
      });

      ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
         Bandeja.get().guardarYa();
         mc.execute(Caras::limpiar); // libera texturas en el hilo de render
         com.lobosnocturnos.chat.MiCara.salir();
         Presencia.salir();
         com.lobosnocturnos.chat.ConexionClan.salir(); // 6.1.0: el WebSocket del clan se cierra al salir del mundo
         com.lobosnocturnos.chat.Medios.olvidarPermisoMedia();
         com.lobosnocturnos.chat.Premios.olvidar();
         com.lobosnocturnos.chat.Pestanas.olvidar();
         Clan.reiniciar();
         com.lobosnocturnos.reglas.Reglas.olvidar(); // TP, raids y demás pendientes no sobreviven a salir del servidor
         com.lobosnocturnos.chat.AvisosHud.olvidar();
         mc.execute(() -> com.lobosnocturnos.puente.Puerta.conexion(false));
      });

      // capa del PC de Cobblemon (PC del clan y Centro de crianza); solo con Cobblemon 1.7+
      try {
         net.fabricmc.loader.api.FabricLoader fl = net.fabricmc.loader.api.FabricLoader.getInstance();
         java.util.Optional<net.fabricmc.loader.api.ModContainer> cobblemon = fl.getModContainer("cobblemon");
         if (cobblemon.isPresent()) {
            net.fabricmc.loader.api.Version ver = cobblemon.get().getMetadata().getVersion();
            if (net.fabricmc.loader.api.metadata.version.VersionPredicate.parse(">=1.7.0").test(ver)) {
               CriaClient.arrancar();
               CriaClient.alPedirAjustes(() -> Entradas.abrir(Entradas.Destino.AJUSTES_PC, null));
               Entradas.pcActivo = true;
            } else {
               System.err.println("[Lobos] PC del clan desactivado: necesita Cobblemon 1.7.0 o superior (hay " + ver.getFriendlyString() + ").");
            }
         }
      } catch (Throwable t) {
         System.err.println("[Lobos] El PC del clan no ha podido arrancar; lo demás sigue sin él: " + t);
         t.printStackTrace();
      }

      System.out.println("[Lobos] Lobos Nocturnos " + Presencia.version() + " listo. Abre con la tecla asignada o /lobos.");
   }

   /** Pestañas de la barra del receptor: las da el worker (no van en el jar); sin red se usa la caché. */
   static void pedirPestanas() {
      com.lobosnocturnos.chat.Pestanas.pedir(com.lobosnocturnos.puente.OpsApp::listaDelWorker);
   }

   /** Configs de la 2.x (fork viejo); el mod actual no las usa. Si no existen no hace nada. */
   private static void borrarRestosViejos() {
      java.nio.file.Path dir = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
      for (String viejo : new String[]{"lobosnocturnos-presence.json", "lobosnocturnos-discord.json",
            "lobosnocturnos-history.json", "lobosnocturnos-settings.json"}) {
         try {
            java.nio.file.Files.deleteIfExists(dir.resolve(viejo));
         } catch (Exception ignorado) {
         }
      }
   }

   private static final java.util.Map<String, Long> ULTIMO_FALLO = new java.util.HashMap<>();

   /** Ejecuta una parte del tick o del HUD; si falla se apunta en el log (una vez por minuto y parte) y se sigue. */
   private static void parte(String nombre, Runnable r) {
      try {
         r.run();
      } catch (Throwable e) {
         long ahora = System.currentTimeMillis();
         Long antes = ULTIMO_FALLO.get(nombre);
         if (antes == null || ahora - antes > 60_000L) {
            ULTIMO_FALLO.put(nombre, ahora);
            System.err.println("[Lobos] Fallo en " + nombre + " (el juego sigue): " + e);
            e.printStackTrace();
         }
      }
   }

   /** El comando run_command de la línea (o de un trozo suyo), o null: lo usan los botones de las reglas. */
   private static String clic(net.minecraft.class_2561 t, int hondo) {
      if (t == null || hondo > 4) {
         return null;
      }
      net.minecraft.class_2558 ev = t.method_10866() == null ? null : t.method_10866().method_10970();
      if (ev != null && ev.method_10845() != null && "run_command".equals(ev.method_10845().method_15434())) {
         return ev.method_10844();
      }
      int k = 0;
      for (net.minecraft.class_2561 hijo : t.method_10855()) {
         if (++k > 32) {
            break;
         }
         String c = clic(hijo, hondo + 1);
         if (c != null) {
            return c;
         }
      }
      return null;
   }

   /**
    * Línea de chat de jugador. Re-revisión (3-dic-2026): si su tipo es msg_command_* (susurro de /msg vanilla), es un
    * susurro por el tipo, diga lo que diga el texto; entrante: el otro es quien lo manda; saliente: el destinatario.
    */
   private static boolean seguroChat(net.minecraft.class_2561 mensaje, net.minecraft.class_2556.class_7602 params) {
      String tipo = null;
      try {
         tipo = params == null ? null : params.comp_919().method_55840();
      } catch (Throwable ignorado) {
         tipo = null;
      }
      if (tipo == null || !tipo.contains("msg_command")) {
         return seguro(mensaje);
      }
      boolean propio = tipo.contains("outgoing");
      String con = null;
      try {
         net.minecraft.class_2561 n = propio ? params.comp_921().orElse(null) : params.comp_920();
         con = n == null ? null : n.getString();
      } catch (Throwable ignorado) {
         con = null;
      }
      long t0 = Medidor.empieza();
      try {
         return LectorChat.lee(mensaje.getString(), clic(mensaje, 0), true, con, propio);
      } catch (Throwable e) {
         System.err.println("[Lobos] Error leyendo un susurro: " + e);
         return false;
      } finally {
         Medidor.fin(Medidor.Zona.CHAT, t0);
      }
   }

   private static boolean seguro(net.minecraft.class_2561 mensaje) {
      long t0 = Medidor.empieza();
      try {
         return LectorChat.lee(mensaje.getString(), clic(mensaje, 0));
      } catch (Throwable e) {
         long ahora = System.currentTimeMillis();
         if (ahora - ultimoError > 60_000L) { // como mucho una linea por minuto en el log
            ultimoError = ahora;
            System.err.println("[Lobos] Error leyendo el chat: " + e);
         }
         return false;
      } finally {
         Medidor.fin(Medidor.Zona.CHAT, t0);
      }
   }
}
