package com.lobosnocturnos.puente;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.lobosnocturnos.chat.Avisador;
import com.lobosnocturnos.chat.AvisosHud;
import com.lobosnocturnos.chat.Bandeja;
import com.lobosnocturnos.chat.Envio;
import com.lobosnocturnos.chat.Medios;
import com.lobosnocturnos.chat.Mensaje;
import com.lobosnocturnos.chat.Presencia;
import com.lobosnocturnos.chat.SolicitudesTp;
import com.lobosnocturnos.nucleo.Canal;
import com.lobosnocturnos.nucleo.Preferencias;
import java.util.List;
import net.minecraft.class_310;

/**
 * Canales del servidor en el chat web (parte 07 apartado 7, parte 06 P-1 a P-4): operaciones chat.* y los
 * eventos chat, tp, noleidos y adjunto. Leer lo hace LectorChat y guardar Bandeja, como siempre; enviar lo
 * hace el motor Envio con plantillas fijas: la web solo aporta nick y texto, nunca un comando.
 * El chat del clan no pasa por aquí: la web habla con el worker directamente; con la app cerrada le pasa al mod lo
 * que llega (op «aviso») para el aviso en pantalla.
 * 6.0.3: rechazar y cancelar TP, ciclo de vida del TP (evento tpRespuesta), susurro rechazado (chatFallo), conectados
 * del juego (juego.jugadores) y chat.estado rev 2 (tpSaliente, avisos).
 * 6.1.0 (3-dic-2026, 23-chat-sellado.md): los textos de susurros solo los ve el chat sellado (papel CHAT). A la app
 * remota (APP), chat.historial de susurros da error «sellado» y chat.estado no lleva el último texto (sí nick y
 * contadores); los eventos los filtra Eventos.
 */
public final class OpsChat {
   private static volatile int ultimaCuentaTp = -1;
   /** Canales que se pueden escribir (subclave del límite de chat.enviar: nada que venga de la web sin mirar). */
   private static final java.util.Set<String> CANALES = java.util.Set.of("susurros", "alianza");
   private static int ticks;

   private OpsChat() {
   }

   static void registrar() {
      Ops.registrar(Op.de("chat.estado", 2, Op.Efecto.L, "lectura", (a, c) -> estado(c.papel() == Permisos.Papel.CHAT || !Permisos.chatSellado())));
      Ops.registrar(Op.de("juego.jugadores", 1, Op.Efecto.L, "lectura", (a, c) -> jugadores()).subclave(a -> "jugadores"));
      // con la app cerrada, la web pasa lo que llega por el chat privado del clan: el mod suena y lo enseña en pantalla
      Ops.registrar(Op.de("aviso", 1, Op.Efecto.L, "aviso", (a, c) -> aviso(a)));
      Ops.registrar(Op.de("chat.historial", 1, Op.Efecto.L, "lectura", (a, c) -> historial(a, c.papel() == Permisos.Papel.CHAT || !Permisos.chatSellado())));
      Ops.registrar(Op.de("chat.leido", 1, Op.Efecto.R, "estado", (a, c) -> leido(a)));
      Ops.registrar(Op.de("chat.abrir", 1, Op.Efecto.R, "efecto", (a, c) -> {
         Bandeja.get().asegurarConversacion(nick(a, "con"));
         return new JsonObject();
      }));
      // 6.0.5: la web dejaba un comando escrito en el chat del juego (p. ej. /pay) y el jugador lo mandaba con Enter.
      // Revisión de Diosesmon (3-dic-2026): ya no se puede dejar preparado NINGÚN comando (ni /pay, ni /p member, ni
      // nada que empiece por /), lo pida la web remota o la página sellada: solo texto normal de chat (rev 2).
      Ops.registrar(Op.de("chat.preparar", 2, Op.Efecto.S, "efecto", (a, c) -> {
         String t = Confirmacion.textoChat(Sobre.texto(a, "texto"));
         if (t == null) {
            throw ErrorPuente.args("texto: solo texto de chat, nunca un comando");
         }
         net.minecraft.class_310 mc = net.minecraft.class_310.method_1551();
         if (mc.field_1724 == null) {
            throw new ErrorPuente("sin_mundo", "");
         }
         mc.method_1507(new net.minecraft.class_408(t));
         return new JsonObject();
      }));
      Ops.registrar(Op.de("chat.borrar", 1, Op.Efecto.R, "efecto", (a, c) -> {
         Bandeja.get().borrarConversacion(nick(a, "con"));
         return new JsonObject();
      }));
      // 3-dic-2026: lo que pide la página remota (APP) se confirma en una pantalla nativa con el comando exacto
      // (Confirmacion); la página sellada manda sin confirmar solo los mensajes y las respuestas de TP de su lista fija
      Ops.registrar(Op.de("chat.enviar", 1, Op.Efecto.S, "enviar", (a, c) -> enviar(a, c.papel())).subclave(OpsChat::canalLimite));
      Ops.registrar(Op.de("chat.tp", 2, Op.Efecto.S, "tp.*", (a, c) -> tp(a, c.papel())).subclave(a -> Sobre.texto(a, "accion")));
      Ops.rasgo("confirmacion.nativa", true); // la web sabe que una S puede tardar lo que tarde el jugador en decidir
      Ops.registrar(Op.de("chat.adjuntar", 1, Op.Efecto.S, "adjuntar", (a, c) -> {
         Medios.elegirYSubir(subida());
         JsonObject r = new JsonObject();
         r.addProperty("pendiente", true);
         return r;
      }));

      Bandeja.oyente(new Bandeja.Oyente() {
         @Override
         public void mensaje(Canal canal, String con, Mensaje m) {
            JsonObject d = new JsonObject();
            d.addProperty("canal", com.lobosnocturnos.nucleo.PulsoWeb.id(canal));
            if (con != null) {
               d.addProperty("con", con);
            }
            d.add("msg", mensajeJson(m));
            Eventos.emitir("chat", d);
            noLeidos();
         }

         @Override
         public void leidos() {
            noLeidos();
         }
      });
      SolicitudesTp.alCambiar(OpsChat::tpCambia);
      SolicitudesTp.alResponder(OpsChat::tpRespuesta);
      Ops.ajustesChat(OpsChat::ajustes);
   }

   /** Subclave del límite de chat.enviar: el canal si es uno de los que hay; si no, uno solo para todo lo demás. */
   static String canalLimite(JsonObject a) {
      String c = Sobre.texto(a, "canal");
      return c != null && CANALES.contains(c) ? c : "otro";
   }

   /** Ajustes del chat que la página sellada lee de capacidades (no ve el localStorage de la web). */
   private static JsonObject ajustes() {
      JsonObject r = new JsonObject();
      JsonObject son = new JsonObject();
      JsonObject vol = new JsonObject();
      JsonObject tono = new JsonObject();
      for (Canal c : new Canal[]{Canal.CLAN, Canal.SUSURRO, Canal.ALIANZA, Canal.TP}) {
         String k = com.lobosnocturnos.nucleo.PulsoWeb.id(c);
         son.addProperty(k, Preferencias.sonido(c));
         vol.addProperty(k, Preferencias.volumen(c));
         tono.addProperty(k, Preferencias.tono(c));
      }
      r.add("sonido", son);
      r.add("volumen", vol);
      r.add("tono", tono);
      r.addProperty("narrar", Preferencias.narrarAvisos());
      r.addProperty("efectos", !Preferencias.avisoSinFundido());
      return r;
   }

   /** Respuesta del servidor a tu TP (o «no hay solicitudes»): evento tpRespuesta y aviso corto en pantalla. */
   static void tpRespuesta(String nick, String estado) {
      JsonObject d = new JsonObject();
      d.addProperty("nick", nick);
      d.addProperty("estado", estado);
      Eventos.emitir("tpRespuesta", d);
      String titulo = switch (estado) {
         case "enviada" -> "Solicitud de TP enviada";
         case "aceptada" -> nick + " aceptó tu TP";
         case "caducada" -> nick == null ? "Tu solicitud de TP caducó" : "Tu TP a " + nick + " caducó";
         case "cancelada" -> "Solicitud de TP cancelada";
         case "rechaza" -> nick + " no acepta TP";
         case "sin-solicitudes" -> "No hay peticiones de TP válidas";
         default -> null; // llegada: ya estás allí
      };
      if (titulo != null) {
         String t = "enviada".equals(estado) ? "A " + nick + " · tiene 30 s para aceptar" : "";
         AvisosHud.rapido("rechaza".equals(estado) || "sin-solicitudes".equals(estado) ? AvisosHud.Clase.ERROR : AvisosHud.Clase.TP,
            titulo, nick, t);
      }
      tpCambia(); // tpSaliente cambia
   }

   /** «No puedes enviar mensajes a X porque los tiene desactivados»: evento chatFallo y aviso corto. */
   static void susurroFallido(String nick, String motivo) {
      JsonObject d = new JsonObject();
      d.addProperty("canal", "susurros");
      d.addProperty("con", nick);
      d.addProperty("motivo", motivo);
      Eventos.emitir("chatFallo", d);
      AvisosHud.rapido(AvisosHud.Clase.ERROR, "Susurro no enviado", nick, nick + " tiene los mensajes desactivados");
   }

   /** Jugadores conectados en el servidor (la lista del tabulador): para «Susurrar» y «Pedir TP» aunque no tengan la app. */
   private static JsonObject jugadores() {
      class_310 mc = class_310.method_1551();
      java.util.TreeSet<String> nicks = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
      net.minecraft.class_634 red = mc.method_1562();
      if (red != null) {
         for (net.minecraft.class_640 e : red.method_2880()) {
            String n = e.method_2966() == null ? null : e.method_2966().getName();
            if (Envio.nickValido(n) && nicks.size() < 500) {
               nicks.add(n);
            }
         }
      }
      JsonObject r = new JsonObject();
      r.addProperty("servidor", OpsSesion.servidor());
      JsonArray l = new JsonArray();
      nicks.forEach(l::add);
      r.add("jugadores", l);
      return r;
   }

   /** aviso {canal:"clan", autor?, texto?}: solo con la app cerrada (si está a la vista, la web ya lo enseña). */
   private static JsonObject aviso(JsonObject a) {
      if (!"clan".equals(Sobre.texto(a, "canal"))) {
         throw ErrorPuente.args("canal: clan");
      }
      String autor = Sobre.texto(a, "autor");
      if (autor != null && !Envio.nickValido(autor)) {
         throw ErrorPuente.args("autor");
      }
      String texto = Envio.sanear(Sobre.texto(a, "texto"));
      if (texto.length() > 80) {
         texto = texto.substring(0, 79) + "…";
      }
      boolean mostrar = !OpsSesion.ESTADO.visible() && (autor == null || !autor.equalsIgnoreCase(miNick()));
      if (mostrar) {
         Avisador.entra(Canal.CLAN, autor, texto);
      }
      JsonObject r = new JsonObject();
      r.addProperty("mostrado", mostrar);
      return r;
   }

   /** Tick del cliente: las peticiones de TP caducan solas a los 30 s; se avisa cuando cambia la cuenta. */
   public static void tick() {
      if (++ticks % 20 != 0) {
         return;
      }
      int n = SolicitudesTp.cuenta();
      if (n != ultimaCuentaTp) {
         ultimaCuentaTp = n;
         tpCambia();
      }
   }

   /** Tu petición saliente viva {nick, restanteMs}, o null. */
   private static com.google.gson.JsonElement saliente() {
      String s = SolicitudesTp.salienteViva();
      if (s == null) {
         return com.google.gson.JsonNull.INSTANCE;
      }
      JsonObject o = new JsonObject();
      o.addProperty("nick", s);
      o.addProperty("restanteMs", SolicitudesTp.salienteRestante());
      return o;
   }

   private static String ultimaFirmaTp = "";
   private static long ultimaFirmaTpEn;

   /**
    * Evento «tp». 6.1.0: salía dos veces por cada cambio (la lista de las reglas y el tick, o tpRespuesta y la lista);
    * ahora el tick solo avisa si cambia la cuenta sin que nadie lo haya dicho, y lo mismo (mismos nicks) en menos de
    * 1 s no se repite.
    */
   private static synchronized void tpCambia() {
      ultimaCuentaTp = SolicitudesTp.cuenta();
      JsonArray lista = listaTp();
      com.google.gson.JsonElement sal = saliente();
      StringBuilder firma = new StringBuilder();
      for (com.google.gson.JsonElement e : lista) {
         firma.append(e.getAsJsonObject().get("nick").getAsString()).append(',');
      }
      firma.append('|').append(sal.isJsonObject() ? sal.getAsJsonObject().get("nick").getAsString() : "");
      long ahora = System.currentTimeMillis();
      if (firma.toString().equals(ultimaFirmaTp) && ahora - ultimaFirmaTpEn < 1000L) {
         return;
      }
      ultimaFirmaTp = firma.toString();
      ultimaFirmaTpEn = ahora;
      JsonObject d = new JsonObject();
      d.add("lista", lista);
      d.add("saliente", sal);
      Eventos.emitir("tp", d);
      noLeidos();
   }

   static void noLeidos() {
      Bandeja b = Bandeja.get();
      JsonObject d = new JsonObject();
      d.addProperty("alianza", b.noLeidos(Canal.ALIANZA));
      d.addProperty("susurros", b.noLeidos(Canal.SUSURRO));
      d.addProperty("tp", SolicitudesTp.cuenta());
      d.addProperty("pagos", 0);
      if (!Permisos.chatSellado()) {
         Eventos.emitir("noleidos", d);
         return;
      }
      // re-revisión (3-dic-2026): los no leídos de susurros, solo al chat sellado; la app remota recibe 0
      Eventos.emitirPara("noleidos", d, java.util.Set.of(Permisos.Papel.CHAT));
      JsonObject app = d.deepCopy();
      app.addProperty("susurros", 0);
      Eventos.emitirPara("noleidos", app, java.util.Set.of(Permisos.Papel.APP));
   }

   private static JsonArray listaTp() {
      JsonArray l = new JsonArray();
      for (SolicitudesTp.Peticion p : SolicitudesTp.activas()) {
         JsonObject o = new JsonObject();
         o.addProperty("nick", p.jugador);
         o.addProperty("restanteMs", Math.max(0L, p.restanteMs));
         l.add(o);
      }
      return l;
   }

   static JsonObject mensajeJson(Mensaje m) {
      JsonObject o = new JsonObject();
      o.addProperty("id", m.id);
      o.addProperty("autor", m.propio ? miNick() : m.autor);
      o.addProperty("texto", m.texto);
      o.addProperty("ts", m.momento);
      o.addProperty("propio", m.propio);
      o.addProperty("rango", m.rango);
      o.addProperty("clan", m.etiquetaClan.isEmpty() ? null : m.etiquetaClan);
      return o;
   }

   private static String miNick() {
      return class_310.method_1551().method_1548().method_1676();
   }

   private static JsonObject estado(boolean sellado) {
      Bandeja b = Bandeja.get();
      JsonObject r = new JsonObject();
      r.addProperty("servidor", Presencia.enDiosesmon());
      JsonObject canales = new JsonObject();
      JsonObject al = new JsonObject();
      al.addProperty("noLeidos", b.noLeidos(Canal.ALIANZA));
      canales.add("alianza", al);
      JsonObject su = new JsonObject();
      // re-revisión (3-dic-2026): a la app remota con chat sellado, ni contadores ni conversaciones de susurros
      su.addProperty("noLeidos", sellado ? b.noLeidos(Canal.SUSURRO) : 0);
      JsonArray convs = new JsonArray();
      for (String nick : sellado ? b.conversaciones() : List.<String>of()) {
         List<Mensaje> l = b.susurro(nick);
         Mensaje u = l.isEmpty() ? null : l.get(l.size() - 1);
         JsonObject c = new JsonObject();
         c.addProperty("nick", nick);
         // 6.1.0: el texto solo al chat sellado; a la app remota, nick y contadores
         c.addProperty("ultimo", u == null || !sellado ? "" : (u.propio ? "Tú: " : "") + u.texto);
         c.addProperty("ts", u == null ? System.currentTimeMillis() : u.momento);
         c.addProperty("noLeidos", b.noLeidosCon(nick));
         convs.add(c);
      }
      su.add("conversaciones", convs);
      canales.add("susurros", su);
      r.add("canales", canales);
      r.add("tp", listaTp());
      r.add("tpSaliente", saliente());
      JsonObject av = new JsonObject();
      av.addProperty("clan", AvisosHud.clanNoLeidos());
      r.add("avisos", av);
      JsonObject pagos = new JsonObject();
      pagos.addProperty("noLeidos", 0);
      r.add("pagos", pagos);
      JsonObject lim = new JsonObject();
      lim.addProperty("alianza", Envio.maxTexto("clan chat "));
      lim.addProperty("susurro", Envio.maxTexto("msg " + "x".repeat(16) + " "));
      r.add("limites", lim);
      JsonObject oc = new JsonObject();
      oc.addProperty("alianza", Preferencias.ocultar(Canal.ALIANZA));
      oc.addProperty("susurros", Preferencias.ocultar(Canal.SUSURRO));
      oc.addProperty("tp", Preferencias.ocultar(Canal.TP));
      r.add("ocultar", oc);
      return r;
   }

   private static JsonObject historial(JsonObject a, boolean sellado) {
      String canal = Sobre.texto(a, "canal");
      List<Mensaje> l;
      if ("alianza".equals(canal)) {
         l = Bandeja.get().mensajesAlianza();
      } else if ("susurros".equals(canal)) {
         if (!sellado) {
            throw new ErrorPuente("sellado", "los susurros solo se leen en el chat del juego");
         }
         l = Bandeja.get().susurro(nick(a, "con"));
      } else if ("pagos".equals(canal)) {
         l = List.of();
      } else {
         throw ErrorPuente.args("canal");
      }
      long antes = Sobre.entero(a, "antes", Long.MAX_VALUE);
      int n = (int) Math.max(1, Math.min(200, Sobre.entero(a, "n", 100)));
      int fin = l.size();
      while (fin > 0 && l.get(fin - 1).momento >= antes) {
         fin--;
      }
      int ini = Math.max(0, fin - n);
      JsonArray ms = new JsonArray();
      for (int i = ini; i < fin; i++) {
         ms.add(mensajeJson(l.get(i)));
      }
      JsonObject r = new JsonObject();
      r.add("mensajes", ms);
      r.addProperty("hayMas", ini > 0);
      return r;
   }

   private static JsonObject leido(JsonObject a) {
      String canal = Sobre.texto(a, "canal");
      if ("alianza".equals(canal)) {
         Bandeja.get().limpiar(Canal.ALIANZA);
      } else if ("susurros".equals(canal)) {
         String con = Sobre.texto(a, "con");
         if (con == null) {
            Bandeja.get().limpiar(Canal.SUSURRO);
         } else {
            Bandeja.get().limpiarConversacion(nick(a, "con"));
         }
      } else if ("clan".equals(canal)) {
         AvisosHud.leidoClan(); // el chat del clan es de la web: aquí solo se apaga el aviso en pantalla
      } else if (!"tp".equals(canal) && !"pagos".equals(canal)) {
         throw ErrorPuente.args("canal");
      }
      return new JsonObject();
   }

   private static Object enviar(JsonObject a, Permisos.Papel papel) throws Exception {
      if (!Presencia.enDiosesmon()) {
         throw ErrorPuente.noDisponible("fuera de DiosesMon");
      }
      String canal = Sobre.texto(a, "canal");
      String texto = Sobre.texto(a, "texto");
      String cmd;
      try {
         if ("susurros".equals(canal)) {
            cmd = Envio.susurro(Sobre.texto(a, "con"), texto);
         } else if ("alianza".equals(canal)) {
            cmd = Envio.alianza(texto);
         } else {
            throw ErrorPuente.args("canal");
         }
      } catch (IllegalArgumentException e) {
         throw ErrorPuente.args(e.getMessage());
      }
      String tmp = Sobre.texto(a, "tmp");
      String comando = cmd;
      return Confirmacion.oDirecto(papel, comando, () -> {
         if (!Presencia.enDiosesmon() || !Envio.comando(comando)) {
            throw new ErrorPuente("sin_mundo", "sin conexión con el servidor");
         }
         JsonObject r = new JsonObject();
         r.addProperty("tmp", tmp == null || tmp.length() > 64 ? "" : tmp);
         return r;
      });
   }

   private static Object tp(JsonObject a, Permisos.Papel papel) throws Exception {
      if (!Presencia.enDiosesmon()) {
         throw ErrorPuente.noDisponible("fuera de DiosesMon");
      }
      String accion = Sobre.texto(a, "accion");
      String cmd;
      String nick;
      if ("cancelar".equals(accion)) {
         nick = null;
         if (SolicitudesTp.salienteViva() == null) {
            throw ErrorPuente.denegado("no tienes ninguna petición de TP enviada");
         }
         cmd = Envio.cancelarTp();
      } else {
         nick = nick(a, "nick");
         if ("pedir".equals(accion)) {
            cmd = Envio.pedirTp(nick);
         } else if ("aceptar".equals(accion) || "rechazar".equals(accion)) {
            if (!SolicitudesTp.viva(nick)) {
               throw ErrorPuente.denegado("ese jugador no te ha pedido TP");
            }
            cmd = "aceptar".equals(accion) ? Envio.aceptarTp(nick) : Envio.rechazarTp(nick);
         } else {
            throw ErrorPuente.args("accion: pedir, aceptar, rechazar o cancelar");
         }
      }
      boolean respuesta = "aceptar".equals(accion) || "rechazar".equals(accion);
      String comando = cmd;
      return Confirmacion.oDirecto(papel, comando, () -> {
         // con confirmación ha pasado un rato: la petición a la que se responde tiene que seguir viva
         if (respuesta && !SolicitudesTp.viva(nick)) {
            throw ErrorPuente.denegado("ese jugador no te ha pedido TP");
         }
         if (!Presencia.enDiosesmon() || !Envio.comando(comando)) {
            throw new ErrorPuente("sin_mundo", "sin conexión con el servidor");
         }
         if (respuesta) {
            SolicitudesTp.quitar(nick); // una respuesta por petición
         }
         JsonObject r = new JsonObject();
         r.addProperty("enviado", true);
         return r;
      });
   }

   /** Nick válido de un argumento o error "args". */
   private static String nick(JsonObject a, String campo) {
      String n = Sobre.texto(a, campo);
      if (!Envio.nickValido(n)) {
         throw ErrorPuente.args(campo);
      }
      return n;
   }

   /** Archivos soltados sobre la app nueva: se suben y la web recibe el evento "adjunto". */
   public static void soltar(java.nio.file.Path archivo) {
      Medios.subirSolo(archivo, subida());
   }

   private static Medios.Subida subida() {
      return new Medios.Subida() {
         @Override
         public void progreso(int porcentaje) {
            JsonObject d = new JsonObject();
            d.addProperty("estado", "subiendo");
            d.addProperty("progreso", porcentaje);
            Eventos.emitir("adjunto", d);
         }

         @Override
         public void listo(JsonObject res) {
            JsonObject d = new JsonObject();
            d.addProperty("estado", "listo");
            for (String k : new String[]{"id", "tipo", "w", "h", "dur"}) {
               if (res.has(k) && res.get(k).isJsonPrimitive()) {
                  d.add(k, res.get(k));
               }
            }
            Eventos.emitir("adjunto", d);
         }

         @Override
         public void error(String motivo) {
            JsonObject d = new JsonObject();
            d.addProperty("estado", "error");
            d.addProperty("motivo", motivo == null ? "error" : motivo.length() > 60 ? motivo.substring(0, 60) : motivo);
            Eventos.emitir("adjunto", d);
         }
      };
   }
}
