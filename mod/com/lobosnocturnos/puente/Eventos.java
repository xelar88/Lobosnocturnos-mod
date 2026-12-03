package com.lobosnocturnos.puente;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Eventos del juego a la web: window.lobosEvento(tipo, datos, {n, t}). Cada evento lleva un número correlativo
 * y la hora. Los marcados se guardan (los últimos 200) para que la web, al cargar o recargar, se ponga al día
 * con la operación "eventos {desde}" y no pierda un susurro. De los de estado (conexión, tp, no leídos,
 * combate) solo se guarda el último. El JSON lo arma Gson: ningún texto de usuario se pega a mano en el JS.
 *
 * Cola (6.0.3): mientras la página no está lista (sin navegador, cargando, o sin haber dicho juego.lista ni pedido
 * eventos) no se ejecuta nada en ella: los eventos esperan en orden (los últimos 200; de los de estado, solo el
 * último) y salen todos en cuanto la web dice que está lista. Lo que la web ya recibió con «eventos {desde}» no se
 * repite. Así no se pierde ningún susurro aunque llegue mientras la app carga.
 *
 * Destino (6.1.0, 23-chat-sellado.md): cada evento dice a qué página puede ir (para). Los textos de susurros (chat del
 * canal susurros y regla de la categoría susurros) y los nuevos clan, clanEstado y aspecto solo van al chat sellado
 * (CHAT); lo demás, a las dos. Se mira al emitir (pagina) y otra vez al ejecutar (app.Puente, con la URL del momento),
 * y «eventos {desde}» solo devuelve lo que puede ver quien lo pide. Los «clan» no se guardan (la página se pone al
 * día con clan.estado) pero sí esperan en la cola, con tope propio, para no tapar susurros.
 */
public final class Eventos {
   public static final int MEMORIA = 200;
   /** Revisión de cada evento (sube = añade campos; nunca cambia lo que significa). */
   public static final Map<String, Integer> REV = Map.ofEntries(Map.entry("conexion", 1), Map.entry("visible", 1),
      Map.entry("combate", 1), Map.entry("chat", 1), Map.entry("tp", 2), Map.entry("noleidos", 1), Map.entry("adjunto", 1),
      Map.entry("menu", 2), Map.entry("ir", 1), Map.entry("tpRespuesta", 1), Map.entry("chatFallo", 1),
      Map.entry("regla", 1), Map.entry("lista", 1), Map.entry("reglas", 1), // 6.0.4: reglas remotas
      Map.entry("clan", 1), Map.entry("clanEstado", 1), Map.entry("aspecto", 1)); // 6.1.0: solo al chat sellado
   /** Solo para el chat sellado, sea cual sea el contenido. */
   private static final Set<String> SOLO_CHAT = Set.of("clan", "clanEstado", "aspecto");
   private static final Set<Permisos.Papel> A_CHAT = Set.of(Permisos.Papel.CHAT);
   private static final Set<Permisos.Papel> A_LAS_DOS = Set.of(Permisos.Papel.APP, Permisos.Papel.CHAT);
   /** Tope de «clan» en la cola (aparte de los 200 del resto). */
   static final int COLA_CLAN = 300;
   private static final Set<String> GUARDAR = Set.of("conexion", "chat", "tp", "noleidos", "combate", "pago", "tpRespuesta", "chatFallo",
      "regla", "reglas");
   private static final Set<String> ULTIMO = Set.of("conexion", "tp", "noleidos", "combate", "reglas");
   /** En la cola, además, de estos solo cuenta el último. */
   private static final Set<String> ULTIMO_COLA = Set.of("conexion", "tp", "noleidos", "combate", "reglas", "clanEstado", "aspecto");
   /** Minúsculas, con mayúsculas solo por dentro (tpRespuesta): nunca un punto, comilla o paréntesis. */
   private static final java.util.regex.Pattern TIPO = java.util.regex.Pattern.compile("[a-z][a-zA-Z]{0,19}");
   /** Lo que no es de estado ni se guarda (ir, menu, visible, adjunto) caduca en la cola a los 2 min. */
   private static final long CADUCA_COLA_MS = 120_000L;
   private static final long ARRANQUE = System.currentTimeMillis();

   private record Guardado(long n, long t, String tipo, JsonElement datos, Set<Permisos.Papel> para) {
   }

   private static final ArrayDeque<Guardado> GUARDADOS = new ArrayDeque<>();
   /** Cola de lo que aún no ha salido hacia la página (bajo el candado de la clase). */
   private static final ArrayDeque<Guardado> COLA = new ArrayDeque<>();
   private static long n;
   private static volatile java.util.function.BiConsumer<String, Permisos.Papel> salida;
   /** Papel de la página que hay ahora en el navegador (APP, CHAT o null); lo pone app.Puente. */
   private static volatile java.util.function.Supplier<Permisos.Papel> pagina = () -> Permisos.Papel.APP;
   private static boolean lista;
   /**
    * Pantalla de la app abierta (revisión 3-dic-2026, punto 5). Cerrada, ningún evento sale hacia la página aunque el
    * navegador siga vivo: esperan en la cola (con sus topes) y salen al volver a abrirla. La pone OpsSesion.
    */
   private static boolean abierta = true;

   private Eventos() {
   }

   /** La pantalla de la app se abre (sale lo que esperaba, si la página ya dijo que está lista) o se cierra. */
   public static void abierta(boolean si) {
      boolean reanudar;
      synchronized (Eventos.class) {
         reanudar = si && !abierta && lista;
         abierta = si;
      }
      if (reanudar) {
         lista(true);
      }
   }

   /** Dónde se ejecuta el JS (pruebas): todo lo que tocaría a la página actual. */
   public static void salida(Consumer<String> s) {
      salida = s == null ? null : (js, p) -> s.accept(js);
   }

   /** Dónde se ejecuta el JS (lo pone app.Puente): recibe también el papel de la página a la que va. */
   public static void salidaConPapel(java.util.function.BiConsumer<String, Permisos.Papel> s) {
      salida = s;
   }

   /** Quién dice el papel de la página que hay ahora en el navegador. */
   public static void pagina(java.util.function.Supplier<Permisos.Papel> p) {
      pagina = p == null ? () -> Permisos.Papel.APP : p;
   }

   /**
    * A qué páginas puede ir un evento (6.1.0: los textos de susurros, solo al chat sellado). Sin chat sellado en el jar
    * (Permisos.chatSellado false), los susurros van a la app remota como en 6.0.8.
    */
   public static Set<Permisos.Papel> para(String tipo, JsonElement datos) {
      return para(tipo, datos, false);
   }

   /** Igual; soloChat = sale de una línea que el jar marcó como susurro (reglas.Susurro), diga lo que diga el documento. */
   public static Set<Permisos.Papel> para(String tipo, JsonElement datos, boolean soloChat) {
      if (SOLO_CHAT.contains(tipo)) {
         return A_CHAT;
      }
      if (!Permisos.chatSellado()) {
         return A_LAS_DOS;
      }
      if (soloChat) {
         return A_CHAT;
      }
      if (datos != null && datos.isJsonObject()) {
         JsonObject o = datos.getAsJsonObject();
         if ("chat".equals(tipo) && "susurros".equals(Sobre.texto(o, "canal"))) {
            return A_CHAT;
         }
         if ("regla".equals(tipo) && "susurros".equals(Sobre.texto(o, "cat"))) {
            return A_CHAT; // el aviso de un susurro lleva su texto
         }
      }
      return A_LAS_DOS;
   }

   /** Emite un evento; devuelve su número (0 si el tipo no vale). Se puede llamar desde cualquier hilo. */
   public static long emitir(String tipo, JsonElement datos) {
      return emitir(tipo, datos, false);
   }

   /** Igual; soloChat = sale de un susurro marcado por el jar: solo al chat sellado (3-dic-2026). */
   public static long emitir(String tipo, JsonElement datos, boolean soloChat) {
      JsonElement d = datos == null ? JsonNull.INSTANCE : datos;
      return emitirPara(tipo, datos, para(tipo, d, soloChat));
   }

   /** Emite un evento solo para esas páginas (re-revisión: noleidos con y sin susurros). */
   public static long emitirPara(String tipo, JsonElement datos, Set<Permisos.Papel> destino) {
      if (tipo == null || !TIPO.matcher(tipo).matches() || destino == null || destino.isEmpty()) {
         return 0L;
      }
      JsonElement d = datos == null ? JsonNull.INSTANCE : datos.deepCopy();
      Set<Permisos.Papel> paraEste = Set.copyOf(destino);
      Permisos.Papel ahoraP = paginaAhora();
      long num;
      long t = System.currentTimeMillis();
      Guardado g;
      boolean ya;
      synchronized (Eventos.class) {
         num = ++n;
         g = new Guardado(num, t, tipo, d, paraEste);
         if (GUARDAR.contains(tipo)) {
            if (ULTIMO.contains(tipo)) {
               GUARDADOS.removeIf(x -> x.tipo.equals(tipo) && x.para.equals(g.para));
            }
            GUARDADOS.addLast(g);
            while (GUARDADOS.size() > MEMORIA) {
               GUARDADOS.removeFirst();
            }
         }
         // re-revisión: colas por papel; sale ya si es para la página de ahora y no tiene nada suyo esperando delante
         ya = abierta && lista && salida != null && ahoraP != null && g.para.contains(ahoraP) && !esperaAlgo(ahoraP);
         if (!ya) {
            encolar(g);
         }
      }
      if (ya) {
         enviar(g);
      }
      return num;
   }

   private static Permisos.Papel paginaAhora() {
      try {
         return pagina.get();
      } catch (RuntimeException e) {
         return null;
      }
   }

   private static boolean esperaAlgo(Permisos.Papel p) {
      for (Guardado x : COLA) {
         if (x.para.contains(p)) {
            return true;
         }
      }
      return false;
   }

   private static void encolar(Guardado g) {
      long ahora = System.currentTimeMillis();
      COLA.removeIf(x -> !GUARDAR.contains(x.tipo) && !SOLO_CHAT.contains(x.tipo) && ahora - x.t >= CADUCA_COLA_MS);
      if (ULTIMO_COLA.contains(g.tipo)) {
         COLA.removeIf(x -> x.tipo.equals(g.tipo) && x.para.equals(g.para));
      }
      COLA.addLast(g);
      boolean clan = "clan".equals(g.tipo);
      int k = 0;
      for (Guardado x : COLA) {
         if ("clan".equals(x.tipo) == clan) {
            k++;
         }
      }
      // los «clan» y el resto llevan topes aparte: una ráfaga del chat del clan no se lleva los susurros por delante
      for (java.util.Iterator<Guardado> it = COLA.iterator(); it.hasNext() && k > (clan ? COLA_CLAN : MEMORIA); ) {
         if ("clan".equals(it.next().tipo) == clan) {
            it.remove();
            k--;
         }
      }
   }

   private static void enviar(Guardado g) {
      java.util.function.BiConsumer<String, Permisos.Papel> s = salida;
      if (s == null) {
         return;
      }
      Permisos.Papel p;
      try {
         p = pagina.get();
      } catch (RuntimeException e) {
         p = null;
      }
      if (p == null || !g.para.contains(p)) {
         return; // no es para la página de ahora (p. ej. un susurro con la app remota delante)
      }
      JsonObject meta = new JsonObject();
      meta.addProperty("n", g.n);
      meta.addProperty("t", g.t);
      // 3-dic-2026: el JS mira él mismo en qué documento corre (si la página cambió entre medias, no entrega)
      String host = p == Permisos.Papel.CHAT ? Permisos.HOST_SELLADO : Permisos.HOST;
      try {
         s.accept("location.host === " + new JsonPrimitive(host) + " && window.lobosEvento && window.lobosEvento("
            + new JsonPrimitive(g.tipo) + ", " + g.datos + ", " + meta + ")", p);
      } catch (Throwable e) {
         System.err.println("[Lobos] No se pudo avisar a la web (" + g.tipo + "): " + e);
      }
   }

   /**
    * La página cambia: false = navegador nuevo, otra URL o cerrado (lo que salga espera en la cola); true = la web
    * dijo juego.lista o pidió eventos: sale la cola entera, en orden.
    */
   public static void lista(boolean si) {
      java.util.List<Guardado> salen;
      Permisos.Papel p = si ? paginaAhora() : null;
      synchronized (Eventos.class) {
         lista = si;
         if (!si || !abierta || salida == null || p == null) {
            return; // con la pantalla cerrada no sale nada: lo hará abierta(true)
         }
         long ahora = System.currentTimeMillis();
         salen = new java.util.ArrayList<>();
         // re-revisión: solo sale lo de la página que dice estar lista; lo del otro papel sigue esperando
         for (Iterator<Guardado> it = COLA.iterator(); it.hasNext(); ) {
            Guardado g = it.next();
            if (g.para.contains(p)) {
               if (GUARDAR.contains(g.tipo) || ahora - g.t < CADUCA_COLA_MS) {
                  salen.add(g);
               }
               it.remove();
            }
         }
      }
      for (Guardado g : salen) {
         enviar(g);
      }
   }

   /** Cuántos esperan en la cola (pruebas y diagnóstico). */
   static synchronized int enCola() {
      return COLA.size();
   }

   /** «eventos {desde}» como lo vería la app remota (pruebas). */
   public static JsonObject desde(long desde) {
      return desde(desde, Permisos.Papel.APP);
   }

   /**
    * Operación "eventos {desde}": los guardados con n &gt; desde que puede ver quien pide (papel). "arranque" cambia si
    * el juego se reinició. La web que pide esto ya escucha: lo guardado que va en la respuesta sale de la cola y el
    * resto de la cola se le manda.
    */
   public static JsonObject desde(long desde, Permisos.Papel papel) {
      JsonObject r = desdeSinCola(desde, papel);
      long ultimo = r.get("ultimo").getAsLong();
      synchronized (Eventos.class) {
         COLA.removeIf(g -> GUARDAR.contains(g.tipo) && g.para.contains(papel) && g.n > desde && g.n <= ultimo);
      }
      lista(true);
      return r;
   }

   private static synchronized JsonObject desdeSinCola(long desde, Permisos.Papel papel) {
      JsonObject r = new JsonObject();
      r.addProperty("ultimo", n);
      r.addProperty("arranque", ARRANQUE);
      JsonArray l = new JsonArray();
      for (Iterator<Guardado> it = GUARDADOS.iterator(); it.hasNext(); ) {
         Guardado g = it.next();
         if (g.n > desde && g.para.contains(papel)) {
            JsonObject e = new JsonObject();
            e.addProperty("n", g.n);
            e.addProperty("t", g.t);
            e.addProperty("tipo", g.tipo);
            e.add("datos", g.datos);
            l.add(e);
         }
      }
      r.add("eventos", l);
      return r;
   }

   /** Solo para las pruebas. */
   static synchronized void vaciar() {
      GUARDADOS.clear();
      COLA.clear();
   }
}
