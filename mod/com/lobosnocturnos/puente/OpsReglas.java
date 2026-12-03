package com.lobosnocturnos.puente;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lobosnocturnos.reglas.Reglas;
import java.util.HashMap;
import java.util.Map;

/**
 * Reglas remotas en el puente (6.0.4, 17-reglas-remotas.md §8): reglas.estado (L), regla.accion (S) y regla.enviar (S),
 * y el rasgo «reglas.remotas». Los eventos regla, lista y reglas los emite chat.SalidaJuego.
 *
 * regla.accion solo lleva {inst, boton}: el comando y sus argumentos los puso el mod al leer la línea. regla.enviar
 * solo vale con comandos web:true del documento y argumentos tipados. Las dos son S: gesto del jugador en los últimos
 * 2 s con la app a la vista, y el gesto se gasta (lo exige Despacho). El ritmo de cada comando y el tope global los
 * lleva Reglas.
 *
 * Revisión de Diosesmon (3-dic-2026): un comando sensible (permisos, dinero, destructivo: Plantilla.sensible) no sale
 * por aquí nunca, traiga lo que traiga el documento. Y todo comando pedido por la página remota se confirma en una
 * pantalla nativa (Confirmacion) que enseña el comando exacto; la página sellada solo se libra con su lista fija.
 */
public final class OpsReglas {
   private OpsReglas() {
   }

   static void registrar() {
      Ops.registrar(Op.de("reglas.estado", 1, Op.Efecto.L, "lectura", (a, c) -> Reglas.estado()));
      Ops.registrar(Op.de("regla.accion", 1, Op.Efecto.S, "efecto", (a, c) -> accion(a, c.papel())));
      Ops.registrar(Op.de("regla.enviar", 1, Op.Efecto.S, "barata", (a, c) -> enviar(a, c.papel())));
      Ops.rasgo("reglas.remotas", true);
   }

   /** 3-dic-2026: con el chat sellado en el jar, la app remota no pulsa botones de un susurro (Reglas.accion). */
   private static Object accion(JsonObject a, Permisos.Papel papel) {
      String inst = Sobre.texto(a, "inst");
      String boton = Sobre.texto(a, "boton");
      if (inst == null || !inst.matches("r[0-9]{1,9}") || boton == null || !boton.matches("[a-z0-9-]{1,16}")) {
         throw ErrorPuente.args("inst y boton");
      }
      boolean sinSusurros = papel != Permisos.Papel.CHAT && Permisos.chatSellado();
      // 3-dic-2026: si el botón manda un comando y lo pide la página remota (o no es de la lista fija de la sellada),
      // el jugador lo confirma en una pantalla nativa que enseña el comando exacto; al aceptar se manda ESE comando
      Reglas.Respuesta m = Reglas.mirarAccion(inst, boton, sinSusurros);
      if ("comando".equals(m.codigo())) {
         String comando = m.motivo();
         if (Confirmacion.exige(papel, comando)) {
            return Confirmacion.pedir(comando, () -> respuesta(Reglas.accion(inst, boton, sinSusurros, comando), null));
         }
         return respuesta(Reglas.accion(inst, boton, sinSusurros, comando), null);
      }
      if (!"sin_comando".equals(m.codigo())) {
         return respuesta(m, null); // el error de siempre (ya no está, botón, sellado…)
      }
      return respuesta(Reglas.accion(inst, boton, sinSusurros), null);
   }

   private static Object enviar(JsonObject a, Permisos.Papel papel) {
      String cmd = Sobre.texto(a, "cmd");
      if (cmd == null || !cmd.matches("[a-z0-9.-]{1,24}")) {
         throw ErrorPuente.args("cmd");
      }
      Map<String, String> args = new HashMap<>();
      JsonElement e = a.get("args");
      if (e != null && e.isJsonObject()) {
         for (String k : new String[]{"nick", "texto", "numero", "palabra"}) {
            String v = Sobre.texto(e.getAsJsonObject(), k);
            if (v != null) {
               args.put(k, v);
            }
         }
      }
      String tmp0 = Sobre.texto(a, "tmp");
      String tmp = tmp0 == null || tmp0.length() > 64 ? "" : tmp0;
      Reglas.Respuesta m = Reglas.mirarWeb(cmd, args);
      if (!"comando".equals(m.codigo())) {
         return respuesta(m, tmp);
      }
      String comando = m.motivo();
      if (Confirmacion.exige(papel, comando)) {
         return Confirmacion.pedir(comando, () -> respuesta(Reglas.enviarWeb(cmd, args, comando), tmp));
      }
      return respuesta(Reglas.enviarWeb(cmd, args, comando), tmp);
   }

   private static JsonObject respuesta(Reglas.Respuesta r, String tmp) {
      switch (r.codigo()) {
         case "enviado", "cerrado", "abierto" -> {
            JsonObject o = new JsonObject();
            o.addProperty(r.codigo(), true);
            if (tmp != null) {
               o.addProperty("tmp", tmp);
            }
            return o;
         }
         case "limite" -> throw new ErrorPuente("limite", Long.toString(r.esperaMs()));
         case "args" -> throw ErrorPuente.args(r.motivo());
         case "sin_mundo" -> throw new ErrorPuente("sin_mundo", r.motivo());
         case "no_disponible" -> throw ErrorPuente.noDisponible(r.motivo());
         default -> throw ErrorPuente.denegado(r.motivo() == null ? r.codigo() : r.motivo());
      }
   }
}
