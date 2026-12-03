package com.lobosnocturnos.puente;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lobosnocturnos.chat.Aspecto;
import com.lobosnocturnos.chat.ConexionClan;
import java.util.concurrent.CompletableFuture;

/**
 * Operaciones del chat sellado (6.1.0, 3-dic-2026, 23-chat-sellado.md):
 *   clan.estado  (CHAT)      el WebSocket del mod: estado, último «dentro» y lo que llegó tras él (y {reintentar})
 *   clan.enviar  (CHAT)      un sobre al worker, solo de los tipos de la lista blanca (ConexionClan.ENVIABLES)
 *   aspecto.leer (CHAT, APP) el paquete de aspecto activo, o {version:0}
 *   aspecto.poner (APP)      la web remota dice qué hojas y atributos lleva el jugador; el mod los baja y revisa
 *   app.ir       (CHAT, APP) de la página sellada a la app remota en una ruta, o a otra vista sellada (#/chat, #/funciones)
 * Y da el papel CHAT a las operaciones de siempre que la página sellada necesita.
 */
public final class OpsClan {
   /** Lo que publica algo en nombre del jugador: además de R, hace falta un clic o tecla en los últimos 2 s, sin usar. */
   private static final java.util.Set<String> CON_GESTO = java.util.Set.of("msg", "reac", "nota");

   private OpsClan() {
   }

   /**
    * 6.1.1: el jar trae la vista Funciones en la página sellada (lo dice app.PantallaApp al arrancar). Rasgo
    * «funciones.selladas»: la web remota sabe que, al ir a #/funciones, el mod cambia a la página sellada.
    */
   public static void funcionesSelladas(boolean si) {
      Ops.rasgo("funciones.selladas", si);
   }

   static void registrar() {
      Permisos.Papel chat = Permisos.Papel.CHAT;
      Ops.registrar(Op.de("clan.estado", 1, Op.Efecto.L, "lectura", (a, c) -> {
         if (Sobre.booleano(a, "reintentar", false)) {
            ConexionClan.reintentar(); // «Usar aquí» tras abrirlo en otra ventana (4009)
         }
         return ConexionClan.estado();
      }).papeles(chat));
      Ops.registrar(Op.de("clan.enviar", 1, Op.Efecto.R, "clan", (a, c) -> enviar(a, c)).papeles(chat).subclave(OpsClan::tipo));
      Ops.registrar(Op.de("aspecto.leer", 1, Op.Efecto.L, "lectura", (a, c) -> leerAspecto()).papeles(chat, Permisos.Papel.APP));
      Ops.registrar(Op.de("aspecto.poner", 1, Op.Efecto.R, "aspecto", (a, c) -> ponerAspecto(a)));
      Ops.registrar(Op.de("app.ir", 1, Op.Efecto.R, "abrir", (a, c) -> {
         String ruta = Sobre.texto(a, "ruta");
         // 6.1.1: también la app remota (va a #/funciones, que pinta la página sellada); para ella es como abrir {ruta}
         if (ruta == null || !OpsSesion.RUTA.matcher(ruta).matches()
            || !(c.papel() == chat ? OpsApp.salirDelChat(ruta) : OpsApp.abrirRuta(ruta))) {
            throw ErrorPuente.args("ruta");
         }
         JsonObject r = new JsonObject();
         r.addProperty("pendiente", true);
         return r;
      }).papeles(chat, Permisos.Papel.APP));

      // lo de siempre que también usa la página sellada (23-chat-sellado.md, «Papel del puente»); juego.capas (Esc) y abrir (enlaces)
      Ops.permitir(chat, "chat.estado", "juego.jugadores", "aviso", "chat.historial", "chat.leido", "chat.abrir", "chat.preparar",
         "chat.borrar", "chat.enviar", "chat.tp", "chat.adjuntar", "cara", "capacidades", "sesion.yo", "eventos", "juego.lista",
         "juego.vivo", "juego.viendo", "juego.capas", "abrir", "app.cerrar", "reglas.estado", "regla.accion", "regla.enviar", "afk.estado", "afk");
   }

   static String tipo(JsonObject a) {
      JsonElement o = a.get("obj");
      if (o == null || !o.isJsonObject()) {
         return "?";
      }
      String t = Sobre.texto(o.getAsJsonObject(), "t");
      return t != null && ConexionClan.ENVIABLES.contains(t) ? t : "?";
   }

   private static JsonObject enviar(JsonObject a, Op.Contexto c) {
      JsonElement e = a.get("obj");
      if (e == null || !e.isJsonObject()) {
         throw ErrorPuente.args("obj");
      }
      JsonObject obj = e.getAsJsonObject();
      String no = ConexionClan.noEnviable(obj);
      if (no != null) {
         throw ErrorPuente.args("obj: " + no);
      }
      // 3-dic-2026: el gesto se gasta (un clic o tecla, un mensaje); antes bastaba con que fuera reciente
      if (CON_GESTO.contains(Sobre.texto(obj, "t")) && !c.gastarGesto()) {
         throw ErrorPuente.denegado("hace falta que lo pida el jugador (clic o tecla)");
      }
      JsonObject r = new JsonObject();
      r.addProperty("enviado", ConexionClan.enviar(obj));
      return r;
   }

   private static JsonObject leerAspecto() {
      return Aspecto.leer();
   }

   private static CompletableFuture<JsonElement> ponerAspecto(JsonObject a) {
      Aspecto.Pedido p;
      try {
         p = Aspecto.pedido(a);
      } catch (IllegalArgumentException e) {
         throw ErrorPuente.args(e.getMessage());
      }
      return Aspecto.poner(p).handle((r, e) -> {
         if (e != null) {
            Throwable c = e.getCause() != null ? e.getCause() : e;
            throw new ErrorPuente("no_disponible", c.getMessage() == null ? "aspecto" : c.getMessage());
         }
         return (JsonElement) r;
      });
   }
}
