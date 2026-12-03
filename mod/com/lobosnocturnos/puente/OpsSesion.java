package com.lobosnocturnos.puente;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lobosnocturnos.chat.Avisador;
import com.lobosnocturnos.chat.Medios;
import com.lobosnocturnos.chat.Presencia;
import com.lobosnocturnos.nucleo.Canal;
import com.lobosnocturnos.nucleo.PulsoWeb;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.class_310;

/**
 * Operaciones de núcleo y de sesión (capacidades, sesion.yo, sesion.renovar, eventos, app.cerrar, abrir,
 * juego.lista, juego.vivo, juego.viendo) y los eventos conexion, visible y combate.
 * También guarda lo que el puente sabe de la pantalla: si la app está a la vista, el último gesto del jugador
 * y qué está viendo la web.
 */
public final class OpsSesion implements Despacho.Estado {
   /** Rutas de la app (#/seccion/…), como PantallaApp. */
   static final java.util.regex.Pattern RUTA = java.util.regex.Pattern.compile("#/[a-z0-9_-]{1,30}(/[a-z0-9_-]{1,30}){0,4}");
   private static volatile boolean visible;
   private static volatile long gesto;
   private static volatile String viendo = "";
   private static volatile Runnable alPedirAjustes;
   private static boolean enCombate;
   private static boolean sinCobblemon;
   private static int cuenta;

   static final OpsSesion ESTADO = new OpsSesion();

   private OpsSesion() {
   }

   // ---------- Despacho.Estado ----------

   @Override
   public boolean visible() {
      return visible && class_310.method_1551().field_1755 != null;
   }

   @Override
   public boolean bloqueado() {
      return Presencia.bloqueado();
   }

   @Override
   public long gesto() {
      return gesto;
   }

   @Override
   public long ahora() {
      return System.currentTimeMillis();
   }

   @Override
   public void enJuego(Runnable r) {
      class_310.method_1551().execute(r);
   }

   // ---------- lo que avisa la pantalla ----------

   /** La pantalla de la app se abre o se cierra (evento "visible"). Solo emite si cambia. */
   public static void visible(boolean si) {
      if (visible == si) {
         return;
      }
      JsonObject d = new JsonObject();
      d.addProperty("visible", si);
      if (si) {
         visible = true;
         Eventos.abierta(true); // sale lo que esperó con la pantalla cerrada, y después el «visible»
         Eventos.emitir("visible", d);
      } else {
         Eventos.emitir("visible", d); // lo último que recibe la página: que ya no se ve (sin datos)
         visible = false;
         Eventos.abierta(false);
         PulsoWeb.parar(); // la web ya no pinta nada: el chat de Minecraft vuelve a enseñarlo todo
      }
   }

   /**
    * Lo único que la página puede pedir con la pantalla de la app cerrada (revisión 3-dic-2026, punto 5): la lista de
    * operaciones y decir que ha cargado. Ninguna de las dos devuelve datos del jugador ni del juego.
    */
   static final Set<String> SIN_PANTALLA = Set.of("capacidades", "juego.lista");

   /** true si la pantalla de la app está abierta (lo que dice app.PantallaApp al montarse y al quitarse). */
   public static boolean abierta() {
      return visible;
   }

   /**
    * Respuesta a una petición de la página si la pantalla de la app está cerrada (error «denegado»), o null si se
    * puede atender. La usa app.Puente antes de pasar nada al despacho: cerrada la app, la página remota no lee PC,
    * equipo, inventario, historial ni eventos, aunque el navegador siga vivo unos minutos para abrir rápido.
    */
   public static String siCerrada(String peticion) {
      return siCerrada(peticion, visible);
   }

   static String siCerrada(String peticion, boolean abierta) {
      if (abierta) {
         return null;
      }
      Sobre s;
      try {
         s = Sobre.leer(peticion);
      } catch (IllegalArgumentException e) {
         return null; // no es una petición válida: el despacho contesta 400 sin ejecutar nada
      }
      if (s.v != Sobre.API || s.op != null && SIN_PANTALLA.contains(s.op)) { // v1: el despacho la rechaza (400)
         return null;
      }
      return Sobre.error(s.id, "denegado", "la app está cerrada");
   }

   /** Ruta que la web dice estar enseñando (juego.viendo), "" si no lo ha dicho. */
   public static String viendo() {
      return viendo;
   }

   /** Clic o tecla del jugador sobre la app: habilita durante 2 s las operaciones que mandan algo al servidor. */
   public static void marcarGesto() {
      gesto = System.currentTimeMillis();
   }

   /** Ajustes nativos (lo pone arranque: el puente no sube de capa). */
   public static void alPedirAjustes(Runnable r) {
      alPedirAjustes = r;
   }

   public static void conexion(boolean dentro) {
      JsonObject d = new JsonObject();
      d.addProperty("estado", dentro ? "dentro" : "fuera");
      d.addProperty("servidor", dentro ? servidor() : null);
      Eventos.emitir("conexion", d);
      if (!dentro && enCombate) {
         enCombate = false;
         combate(false);
      }
   }

   /** Tick del cliente: mira si empieza o acaba un combate (cada 10 ticks). */
   public static void tick(class_310 mc) {
      if (sinCobblemon || ++cuenta % 10 != 0) {
         return;
      }
      boolean ahora;
      try {
         ahora = mc.field_1724 != null && com.cobblemon.mod.common.client.CobblemonClient.INSTANCE.getBattle() != null;
      } catch (Throwable e) {
         sinCobblemon = true; // sin Cobblemon (o con otra versión): no hay evento de combate
         return;
      }
      if (ahora != enCombate) {
         enCombate = ahora;
         combate(ahora);
      }
   }

   private static void combate(boolean empieza) {
      JsonObject d = new JsonObject();
      d.addProperty("estado", empieza ? "empieza" : "termina");
      Eventos.emitir("combate", d);
   }

   /** "diosesmon", "local" (mundo de un jugador), "otro", o null sin mundo. Sin IP ni host. */
   static String servidor() {
      class_310 mc = class_310.method_1551();
      if (mc.field_1724 == null) {
         return null;
      }
      if (Presencia.enDiosesmon()) {
         return "diosesmon";
      }
      return mc.method_1496() ? "local" : "otro";
   }

   // ---------- registro ----------

   static void registrar() {
      Eventos.abierta(visible); // al arrancar no hay pantalla: nada sale hacia la página hasta que se abra
      Permisos.Papel app = Permisos.Papel.APP, lect = Permisos.Papel.LECTURA;
      Ops.registrar(Op.de("capacidades", 1, Op.Efecto.L, "barata", (a, c) -> Ops.capacidades())
         .papeles(app, lect).enCef().conBloqueo());
      Ops.registrar(Op.de("sesion.yo", 1, Op.Efecto.L, "barata", (a, c) -> yo()).papeles(app, lect).conBloqueo());
      Ops.registrar(Op.de("eventos", 1, Op.Efecto.L, "barata",
         (a, c) -> Eventos.desde(Math.max(0L, Sobre.entero(a, "desde", 0L)), c.papel())).enCef()); // 6.1.0: cada página, lo suyo
      Ops.registrar(Op.de("sesion.renovar", 1, Op.Efecto.L, "sesion", (a, c) -> renovar()));
      Ops.registrar(Op.de("app.cerrar", 1, Op.Efecto.R, "efecto", (a, c) -> {
         class_310.method_1551().method_1507(null);
         return new JsonObject();
      }));
      Ops.registrar(Op.de("abrir", 1, Op.Efecto.R, "abrir", OpsSesion::abrir));
      Ops.registrar(Op.de("juego.lista", 1, Op.Efecto.L, "estado", (a, c) -> {
         OpsApp.marcarLista();
         PulsoWeb.latido(Set.of());
         return new JsonObject();
      }));
      Ops.registrar(Op.de("juego.vivo", 1, Op.Efecto.L, "estado", (a, c) -> vivo(a, c.papel())));
      Ops.registrar(Op.de("juego.viendo", 1, Op.Efecto.L, "estado", (a, c) -> {
         String r = Sobre.texto(a, "ruta");
         viendo = r == null || r.length() > 200 ? "" : r;
         if (!viendoVale(viendo, c.papel())) {
            viendo = ""; // re-revisión: la app remota no da por vista una conversación de susurros
         }
         if (visible && viendo.startsWith("#/chat/clan")) {
            com.lobosnocturnos.chat.AvisosHud.leidoClan(); // el aviso en pantalla del chat del clan ya se ha visto
         }
         return new JsonObject();
      }));
      Avisador.ponerVisor(OpsSesion::webViendo);
   }

   /** Con chat sellado, una ruta de susurros solo la puede dar por vista el propio chat sellado. */
   static boolean viendoVale(String ruta, Permisos.Papel papel) {
      return papel == Permisos.Papel.CHAT || !Permisos.chatSellado() || ruta == null || !ruta.startsWith("#/chat/susurros");
   }

   private static JsonObject yo() {
      class_310 mc = class_310.method_1551();
      JsonObject r = new JsonObject();
      r.addProperty("nick", mc.method_1548().method_1676());
      r.addProperty("uuid", mc.field_1724 != null ? mc.field_1724.method_5667().toString() : null);
      r.addProperty("mod", Ops.version());
      r.addProperty("servidor", servidor());
      r.addProperty("enMundo", mc.field_1724 != null);
      r.addProperty("bloqueado", Presencia.bloqueado());
      return r;
   }

   private static CompletableFuture<JsonElement> renovar() {
      return Medios.billeteNuevo().handle((b, e) -> {
         if (e != null) {
            Throwable c = e.getCause() != null ? e.getCause() : e;
            String m = c.getMessage() == null ? "no_disponible: ?" : c.getMessage();
            int i = m.indexOf(": ");
            String codigo = i > 0 ? m.substring(0, i) : "no_disponible";
            throw new ErrorPuente(Sobre.CODIGOS.contains(codigo) ? codigo : "no_disponible", i > 0 ? m.substring(i + 2) : m);
         }
         JsonObject r = new JsonObject();
         r.addProperty("billete", b);
         return r;
      });
   }

   /**
    * juego.vivo {canales}: qué pinta la web. 3-dic-2026: si lo dice la app remota con el chat sellado en el jar, «susurros»
    * no cuenta (no los recibe): si contara, una línea con ocultar «web» desaparecería del chat sin verse en ninguna parte.
    */
   static JsonObject vivo(JsonObject a, Permisos.Papel papel) {
      Set<String> canales = new HashSet<>();
      if (a.has("canales") && a.get("canales").isJsonArray()) {
         for (JsonElement e : a.getAsJsonArray("canales")) {
            if (e.isJsonPrimitive() && canales.size() < 16) {
               String c = e.getAsString().toLowerCase(Locale.ROOT);
               boolean ajeno = papel != Permisos.Papel.CHAT && Permisos.chatSellado() && "susurros".equals(c);
               if (c.matches("[a-z0-9-]{1,20}") && !ajeno) { // 6.0.4: también ids de categoría de las reglas
                  canales.add(c);
               }
            }
         }
      }
      PulsoWeb.latido(canales);
      JsonObject r = new JsonObject();
      r.addProperty("validoMs", PulsoWeb.VALIDO_MS);
      return r;
   }

   /** abrir {url}: enlace https fuera, con confirmación de Minecraft. abrir {destino}: pantalla nativa de la lista. */
   private static JsonObject abrir(JsonObject a, Op.Contexto c) {
      String destino = Sobre.texto(a, "destino");
      JsonObject r = new JsonObject();
      String ruta = Sobre.texto(a, "ruta");
      if (ruta != null && destino == null) {
         // 6.1.0: abrir {ruta:"#/chat/…"}: la web remota no pinta el chat, lo abre el mod en la página sellada
         if (!RUTA.matcher(ruta).matches() || !OpsApp.abrirRuta(ruta)) {
            throw ErrorPuente.args("ruta");
         }
         r.addProperty("abierto", true);
         return r;
      }
      if ("chat".equals(destino)) {
         // 6.1.0: abrir {destino:'chat', ruta:'#/chat/…'} → página sellada (sin ruta, #/chat/clan)
         String rc = ruta == null ? "#/chat/clan" : ruta;
         if (!RUTA.matcher(rc).matches() || !(rc.equals("#/chat") || rc.startsWith("#/chat/")) || !OpsApp.abrirRuta(rc)) {
            throw ErrorPuente.args("ruta");
         }
         r.addProperty("abierto", true);
         return r;
      }
      if ("funciones".equals(destino)) {
         // 6.1.0: abrir {destino:'funciones'} → Funciones en la página sellada (lo pide la remota con el rasgo funciones.selladas)
         String rf = ruta == null ? "#/funciones" : ruta;
         if (!RUTA.matcher(rf).matches() || !(rf.equals("#/funciones") || rf.startsWith("#/funciones/")) || !OpsApp.abrirRuta(rf)) {
            throw ErrorPuente.args("ruta");
         }
         r.addProperty("abierto", true);
         return r;
      }
      if (destino != null) {
         Runnable aj = alPedirAjustes;
         if (!"ajustes".equals(destino) || aj == null) {
            throw ErrorPuente.args("destino desconocido");
         }
         aj.run();
         r.addProperty("abierto", true);
         return r;
      }
      String u = limpiarUrl(Sobre.texto(a, "url"));
      if (u == null) {
         throw ErrorPuente.args("url: solo https");
      }
      abrirFuera(u);
      r.addProperty("pendiente", true);
      return r;
   }

   /** Enlace de fuera: pregunta en el juego y, si se acepta, lo abre en el navegador del sistema. Solo https. */
   public static void abrirFuera(String url) {
      String u = limpiarUrl(url);
      if (u == null || Permisos.nuestro(u)) {
         return;
      }
      class_310 mc = class_310.method_1551();
      mc.execute(() -> net.minecraft.class_407.method_49623(mc.field_1755, u));
   }

   static String limpiarUrl(String url) {
      if (url == null || url.length() > 500 || !url.startsWith("https://") || url.matches(".*[\\p{Cntrl}\\s].*")) {
         return null;
      }
      try {
         java.net.URI uri = new java.net.URI(url);
         return uri.getHost() == null || uri.getHost().isEmpty() ? null : url;
      } catch (Exception e) {
         return null;
      }
   }

   /** Visor de avisos: la web, a la vista, enseñando ese canal (y en susurros, esa conversación). */
   private static boolean webViendo(Canal canal, String quien) {
      if (!visible || !PulsoWeb.viva()) {
         return false;
      }
      String r = viendo.startsWith("#") ? viendo.substring(1) : viendo;
      String[] p = r.split("/");
      // "/chat/alianza", "/chat/clan", "/chat/susurros/<nick>"
      if (p.length < 3 || !p[1].equals("chat")) {
         return false;
      }
      return switch (canal) {
         case ALIANZA -> p[2].equals("alianza");
         case CLAN -> p[2].equals("clan");
         case SUSURRO -> p[2].equals("susurros") && p.length >= 4 && quien != null && p[3].equalsIgnoreCase(quien);
         default -> false;
      };
   }
}
