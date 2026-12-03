package com.lobosnocturnos.puente;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.lobosnocturnos.nucleo.Afk;
import com.lobosnocturnos.nucleo.Almacen;
import com.lobosnocturnos.nucleo.Preferencias;
import java.nio.file.Path;
import java.util.Map;
import net.minecraft.class_310;

/**
 * Operaciones de la pantalla del receptor (6.0.0): la barra lateral nativa (la lista de pestañas la da el worker,
 * con caché; la web manda por "barra" el lado y las cifras, y recibe los eventos "menu" e "ir"), las capas y el foco
 * de la web para las teclas (juego.capas), AFK (afk.estado, afk) y la marca de bienvenida (bienvenida.estado,
 * bienvenida.vista). Lo que la pantalla necesita saber lo lee de aquí; el puente no conoce la pantalla.
 */
public final class OpsApp {
   private static final Path CACHE = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("lobosnocturnos-menu.json");
   private static final Gson GSON = new Gson();
   /** La lista del worker (o la de la caché). */
   private static volatile Menu.Lista lista;
   private static volatile String lado = "izq";
   private static volatile Map<String, Menu.Cifra> cifras = Map.of();
   /** Lo que se pinta (lista + lado + cifras); se rehace al cambiar cualquiera de las tres. */
   private static volatile Menu.Datos menu = Menu.juntar(Menu.MINIMA, "izq", null);
   /** La caché se escribe fuera del hilo del juego, en orden (la op «barra» corre en el hilo del render). */
   private static final java.util.concurrent.ExecutorService DISCO = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "Lobos-barra");
      t.setDaemon(true);
      return t;
   });
   private static volatile long listaDesde;
   /** -1 = no se sabe (página cargando o recargada): Z es letra y Esc cierra. */
   private static volatile int capas = -1;
   private static volatile boolean editando;
   private static volatile long listaWeb;

   private OpsApp() {
   }

   static void registrar() {
      cargarCache();
      Ops.rasgo("barra.nativa", true); // la pantalla de la app nueva pinta la barra lateral: la web no pinta la suya
      // la web dice el lado («Menú: sitio» del Taller) y las cifras de cada pestaña (no leídos, avisos, saldo)
      Ops.registrar(Op.de("barra", 1, Op.Efecto.L, "estado", (a, c) -> {
         Map<String, Menu.Cifra> nuevas = Menu.cifras(a);
         String l = Menu.lado(a);
         if (a.has("cifras")) {
            cifras = Map.copyOf(nuevas);
         }
         if (l != null && !l.equals(lado)) {
            lado = l;
            guardarCache();
         }
         rehacer();
         return new JsonObject();
      }));
      Ops.registrar(Op.de("juego.capas", 1, Op.Efecto.L, "estado", (a, c) -> {
         long n = Sobre.entero(a, "capas", -1L);
         capas = n < 0 || n > 50 ? -1 : (int) n;
         editando = Sobre.booleano(a, "editando", false);
         return new JsonObject();
      }));
      // 6.0.2: la cara de la skin del propio jugador o de alguien conectado, al momento (si no, {cara:null})
      Ops.registrar(Op.de("cara", 1, Op.Efecto.L, "lectura", (a, c) -> {
         String nick = Sobre.texto(a, "nick");
         if (nick == null || !nick.matches("[A-Za-z0-9_]{2,16}")) {
            throw ErrorPuente.args("nick");
         }
         return com.lobosnocturnos.chat.MiCara.cara(nick);
      }).papeles(Permisos.Papel.APP, Permisos.Papel.LECTURA).subclave(a -> "cara"));
      Ops.registrar(Op.de("afk.estado", 1, Op.Efecto.L, "estado", (a, c) -> afk()));
      Ops.registrar(Op.de("afk", 1, Op.Efecto.S, "efecto", (a, c) -> {
         class_310 mc = class_310.method_1551();
         if (mc.field_1724 == null || mc.field_1724.field_3944 == null) {
            throw new ErrorPuente("sin_mundo", "");
         }
         if (!a.has("activo") || Sobre.booleano(a, "activo", !Afk.activo()) != Afk.activo()) {
            Afk.alternar();
         }
         return afk();
      }));
      Ops.registrar(Op.de("bienvenida.estado", 1, Op.Efecto.L, "estado", (a, c) -> {
         JsonObject r = new JsonObject();
         r.addProperty("vista", Preferencias.tutorialAppVisto()); // quien ya vio el tutorial de 5.16 cuenta como vista
         return r;
      }));
      Ops.registrar(Op.de("bienvenida.vista", 1, Op.Efecto.R, "efecto", (a, c) -> {
         Preferencias.marcarTutorialApp();
         return new JsonObject();
      }));
   }

   private static JsonObject afk() {
      JsonObject r = new JsonObject();
      r.addProperty("activo", Afk.activo());
      r.addProperty("quietoS", Afk.segundosQuieto());
      r.addProperty("comando", !Preferencias.comandoAfk().trim().replaceFirst("^/", "").isEmpty());
      return r;
   }

   // ---------- la lista del worker ----------

   /**
    * Llega la respuesta de GET /menu del worker (texto JSON). Si vale, sustituye a la de la caché y se guarda; si no,
    * se sigue con la que había. Devuelve true si se aplicó.
    */
   public static boolean listaDelWorker(String json) {
      Menu.Lista l;
      try {
         l = Menu.desdeWorker(com.google.gson.JsonParser.parseString(json).getAsJsonObject());
      } catch (RuntimeException e) {
         System.err.println("[Lobos] El worker ha mandado una barra que no vale (se sigue con la guardada): " + e.getMessage());
         return false;
      }
      listaDesde = System.currentTimeMillis();
      Menu.Lista antes = lista;
      lista = l;
      if (!Menu.misma(antes, l)) {
         guardarCache();
      }
      rehacer();
      return true;
   }

   /** Momento de la última lista buena del worker en esta sesión (0 = solo la de la caché, o ninguna). */
   public static long listaDesde() {
      return listaDesde;
   }

   /** Sin lista del worker ni caché, la mínima del jar (Inicio y Wiki; Ajustes y Cerrar los pone la pantalla). */
   private static synchronized void rehacer() {
      Menu.Lista l = lista;
      menu = Menu.juntar(l != null ? l : Menu.MINIMA, lado, cifras);
   }

   // ---------- lo que lee la pantalla ----------

   /** La barra que se pinta (lista del worker o de la caché, con el lado y las cifras de la web). Nunca null. */
   public static Menu.Datos menu() {
      return menu;
   }

   public static int capas() {
      return capas;
   }

   public static boolean editando() {
      return editando;
   }

   /** Momento del último juego.lista (0 = la página cargada aún no ha dicho que está pintada). */
   public static long lista() {
      return listaWeb;
   }

   static void marcarLista() {
      listaWeb = System.currentTimeMillis();
      Eventos.lista(true); // lo que llegó mientras cargaba sale ahora, en orden
   }

   /** La pantalla carga o recarga la página: no se sabe nada de ella hasta que hable. */
   public static void paginaNueva() {
      listaWeb = 0L;
      Eventos.lista(false);
      capas = -1;
      editando = false;
   }

   /** Pide a la web el lado y las cifras de la barra (al abrir la pantalla: puede haber cambiado el lado en el Taller). */
   public static void pedirMenu() {
      Eventos.emitir("menu", new JsonObject());
   }

   /** Se pulsó una entrada de la barra que no es nativa: la web navega (ruta) o hace la acción (buscar, avisos…). */
   public static void ir(Menu.Entrada e) {
      JsonObject d = new JsonObject();
      d.addProperty("id", e.id());
      if (e.ruta() != null) {
         d.addProperty("ruta", e.ruta());
      }
      if (e.accion() != null) {
         d.addProperty("accion", e.accion());
      }
      Eventos.emitir("ir", d);
   }

   /** Quién mueve el navegador entre la app remota y el chat sellado (lo pone app.PantallaApp; 6.1.0). */
   public interface Navegacion {
      /** Ir a esa ruta: #/chat… en la página sellada, lo demás en la app remota. Hilo del juego. */
      void abrir(String ruta);

      /** Del chat sellado a la app remota en esa ruta (app.ir). Hilo del juego. */
      void salirDelChat(String ruta);
   }

   private static volatile Navegacion navegacion;

   public static void navegacion(Navegacion n) {
      navegacion = n;
   }

   /** abrir {ruta} (la web remota con chat.sellado pide #/chat al mod). false si no hay quien navegue. */
   static boolean abrirRuta(String ruta) {
      Navegacion n = navegacion;
      if (n == null) {
         return false;
      }
      n.abrir(ruta);
      return true;
   }

   static boolean salirDelChat(String ruta) {
      Navegacion n = navegacion;
      if (n == null) {
         return false;
      }
      n.salirDelChat(ruta);
      return true;
   }

   /** El mod pide a la web ir a una ruta (tecla Inicio, /lobos &lt;sección&gt;, aviso…). */
   public static void irA(String ruta) {
      JsonObject d = new JsonObject();
      d.addProperty("ruta", ruta);
      Eventos.emitir("ir", d);
   }

   // ---------- caché ----------

   private static void cargarCache() {
      try {
         JsonObject o = Almacen.leer(CACHE, JsonObject.class, GSON);
         Menu.Lista l = Menu.desdeCache(o);
         if (l != null) {
            lista = l;
         }
         lado = Menu.ladoCache(o);
         rehacer();
      } catch (Throwable e) {
         System.err.println("[Lobos] No se pudo leer la barra guardada (se pedirá al worker): " + e.getMessage());
      }
   }

   private static void guardarCache() {
      Menu.Lista l = lista;
      if (l == null) {
         return;
      }
      String texto = Menu.aJson(l, lado).toString();
      DISCO.execute(() -> {
         try {
            Almacen.guardarTexto(CACHE, texto);
         } catch (Throwable e) {
            System.err.println("[Lobos] No se pudo guardar la barra: " + e.getMessage());
         }
      });
   }
}
