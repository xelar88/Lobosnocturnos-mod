package com.lobosnocturnos.chat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.lobosnocturnos.puente.Eventos;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * WebSocket propio del mod con el chat del clan (6.1.0, 3-dic-2026, 23-chat-sellado.md). Se presenta con
 * {t:'hola', cliente:'mod', v:2, name, firma} (worker.js presentarse: alta del PokeChat, sin bloqueo, firma de la
 * instalación y miembro aprobado) y reparte cada sobre que llega como evento «clan», que solo ve el chat sellado.
 * Guarda el último «dentro» y lo que llegó tras él (máx. 300) para clan.estado: la página se pone al día al cargar.
 *
 * Cuándo: solo con mundo en DiosesMon (Presencia), después de que el worker haya dicho que eres miembro (Medios, al
 * entrar en la app) y sin bloqueo. Todo corre en el hilo «Lobos-clan» y en los de HttpClient: nunca en el del juego.
 * Reconexión 1 s → 30 s; latido {t:'ping'} cada 20 s (el worker contesta {t:'pong'} sin despertarse) y, si en 5 s no
 * llega nada, se corta y se reconecta. 4001/4003 (fuera) y 4009 (otra conexión) no reconectan solos (como js/clan.js).
 * Las tramas pueden venir partidas (onText last=false): se juntan, con tope de 1 MB.
 */
public final class ConexionClan {
   static final String URL_WS = "wss://lobos-clan.lobosnocturnos.workers.dev/chat?clan=lobosnocturnos";
   /** Lo que la página sellada puede mandar al worker (clan.enviar). */
   public static final Set<String> ENVIABLES = Set.of("msg", "reac", "leido", "hist", "miembros", "nota", "nota-leida", "notas",
      "amigos", "perfil", "ping");
   /** Lo que se guarda tras el «dentro» para ponerse al día (como recuperarChat de js/clan.js, y algo más). */
   static final Set<String> TRAS = Set.of("msg", "reac", "borrado", "pres", "deco", "ok", "notas", "nota-ok", "sistema", "novedad");
   static final int MAX_TRAS = 300;
   static final int MAX_TRAMA = 1 << 20;
   /** El worker tira sin contestar lo que pasa de 2 KB (salvo torneos y wiki, que la página no manda por aquí). */
   public static final int MAX_ENVIO = 2048;
   static final long LATIDO_MS = 20_000L, SIN_RESPUESTA_MS = 5_000L, ESPERA_MAX_MS = 30_000L;
   private static final String PONG = "{\"t\":\"pong\"}";

   private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
   private static ScheduledExecutorService reloj;

   // todo bajo el candado de la clase
   private static WebSocket ws;
   private static boolean conectando;
   private static int generacion;
   private static String estado = "sin-conexion";
   private static boolean parado;
   private static JsonObject dentro;
   private static final ArrayDeque<JsonObject> DESPUES = new ArrayDeque<>();
   private static long ultimoN;
   private static long espera = 1000L;
   private static long proximo;
   private static long ultimoPing;
   private static long pingSinRespuesta;
   private static CompletableFuture<WebSocket> cola = CompletableFuture.completedFuture(null);

   /** Quién baja los medios que cita un sobre (app.Servidor.precargar; 3-dic-2026). */
   private static volatile java.util.function.BiConsumer<String, String> alMedio = (id, tipo) -> {
   };

   private ConexionClan() {
   }

   public static void alMedio(java.util.function.BiConsumer<String, String> m) {
      alMedio = m == null ? (id, tipo) -> {
      } : m;
   }

   /**
    * Medios que cita un sobre ({id, tipo}): el de un «msg», y los de los mensajes de «dentro» (hist) y de «hist»
    * (mensajes). 3-dic-2026: el mod los baja al llegar el sobre, no cuando la página los pinta (app.Servidor).
    */
   public static java.util.List<String[]> medios(JsonObject o) {
      java.util.List<String[]> r = new java.util.ArrayList<>();
      String t = o.get("t").getAsString();
      if ("msg".equals(t)) {
         medio(o, r);
      } else if ("dentro".equals(t) || "hist".equals(t)) {
         JsonElement l = o.get("dentro".equals(t) ? "hist" : "mensajes");
         if (l != null && l.isJsonArray()) {
            for (JsonElement e : l.getAsJsonArray()) {
               if (e.isJsonObject() && r.size() < 500) {
                  medio(e.getAsJsonObject(), r);
               }
            }
         }
      }
      return r;
   }

   private static void medio(JsonObject m, java.util.List<String[]> r) {
      JsonElement md = m.get("medio");
      if (md == null || !md.isJsonObject()) {
         return;
      }
      JsonElement id = md.getAsJsonObject().get("id"), tipo = md.getAsJsonObject().get("tipo");
      if (id != null && id.isJsonPrimitive() && tipo != null && tipo.isJsonPrimitive()
         && id.getAsString().matches("[0-9a-f]{12}") && ("imagen".equals(tipo.getAsString()) || "video".equals(tipo.getAsString()))) {
         r.add(new String[]{id.getAsString(), tipo.getAsString()});
      }
   }

   // ---------------------------------------------------------------- ciclo

   /** Al entrar en un servidor: vale reconectar aunque la sesión anterior acabara fuera. */
   public static synchronized void entrar() {
      parado = false;
      espera = 1000L;
      proximo = 0L;
      arrancarReloj();
   }

   /** Al salir del servidor: se cierra y se olvida el «dentro». */
   public static synchronized void salir() {
      cerrarYa(1000, "adios");
      parado = false;
      dentro = null;
      DESPUES.clear();
      poner("sin-conexion");
   }

   /** Tras un 4009 u otro «fuera»: lo pide la página («Usar aquí»). */
   public static synchronized void reintentar() {
      if (parado) {
         parado = false;
         espera = 1000L;
         proximo = 0L;
         poner("sin-conexion");
      }
      arrancarReloj();
   }

   private static void arrancarReloj() {
      if (reloj != null) {
         return;
      }
      reloj = Executors.newSingleThreadScheduledExecutor(r -> {
         Thread t = new Thread(r, "Lobos-clan");
         t.setDaemon(true);
         return t;
      });
      reloj.scheduleWithFixedDelay(() -> {
         try {
            paso();
         } catch (Throwable e) {
            System.err.println("[Lobos] WebSocket del clan: " + e);
         }
      }, 500L, 1000L, TimeUnit.MILLISECONDS);
   }

   /** Cada segundo, en «Lobos-clan»: conecta, desconecta o late según toque. */
   private static void paso() {
      String nick = Presencia.miNombre(); // la copia del último tick: aquí no se lee Minecraft
      boolean quiere = nick != null && Medios.miembro() && !Presencia.bloqueado();
      long ahora = System.currentTimeMillis();
      synchronized (ConexionClan.class) {
         if (!quiere) {
            if (ws != null || conectando) {
               cerrarYa(1000, "fuera del mundo");
            }
            if (!parado) {
               poner("sin-conexion");
            }
            return;
         }
         if (parado) {
            return;
         }
         if (ws == null) {
            if (!conectando && ahora >= proximo) {
               conectar(nick);
            }
            return;
         }
         if (pingSinRespuesta > 0L && ahora - pingSinRespuesta > SIN_RESPUESTA_MS) {
            cortar(); // conexión medio muerta (suspensión, cambio de red): se cierra y se reconecta
         } else if (pingSinRespuesta == 0L && ahora - ultimoPing >= LATIDO_MS) {
            ultimoPing = ahora;
            pingSinRespuesta = ahora;
            mandar("{\"t\":\"ping\"}");
         }
      }
   }

   private static void conectar(String nick) {
      int gen = ++generacion;
      conectando = true;
      poner("conectando");
      HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10))
         .buildAsync(URI.create(URL_WS), new Oyente(gen, nick))
         .whenComplete((w, e) -> {
            if (e != null) {
               synchronized (ConexionClan.class) {
                  if (gen == generacion) {
                     conectando = false;
                     caido();
                  }
               }
            }
         });
   }

   /** Sin conexión: se reintenta tras la espera, que dobla hasta 30 s. */
   private static void caido() {
      ws = null;
      if (!parado) {
         poner("sin-conexion");
      }
      proximo = System.currentTimeMillis() + espera;
      espera = Math.min(espera * 2L, ESPERA_MAX_MS);
   }

   private static void cortar() {
      WebSocket w = ws;
      generacion++; // lo que llegue aún de esa conexión ya no cuenta
      conectando = false;
      if (w != null) {
         try {
            w.abort();
         } catch (Throwable ignorado) {
         }
      }
      caido();
   }

   private static void cerrarYa(int codigo, String motivo) {
      WebSocket w = ws;
      generacion++;
      ws = null;
      conectando = false;
      if (w != null) {
         try {
            w.sendClose(codigo, motivo).orTimeout(3, TimeUnit.SECONDS).whenComplete((x, e) -> w.abort());
         } catch (Throwable e) {
            w.abort();
         }
      }
   }

   private static void poner(String nuevo) {
      if (nuevo.equals(estado)) {
         return;
      }
      estado = nuevo;
      JsonObject d = new JsonObject();
      d.addProperty("estado", nuevo);
      Eventos.emitir("clanEstado", d);
   }

   private static void mandar(String texto) {
      WebSocket w = ws;
      if (w == null) {
         return;
      }
      cola = cola.exceptionally(e -> w).thenCompose(x -> w.sendText(texto, true));
   }

   // ---------------------------------------------------------------- lo que llega

   private static final class Oyente implements WebSocket.Listener {
      private final int gen;
      private final String nick;
      private final StringBuilder trozos = new StringBuilder();

      Oyente(int gen, String nick) {
         this.gen = gen;
         this.nick = nick;
      }

      @Override
      public void onOpen(WebSocket w) {
         synchronized (ConexionClan.class) {
            if (this.gen != generacion) {
               w.abort();
               return;
            }
            ws = w;
            conectando = false;
            cola = CompletableFuture.completedFuture(w);
            ultimoPing = System.currentTimeMillis();
            pingSinRespuesta = 0L;
            JsonObject hola = new JsonObject();
            hola.addProperty("t", "hola");
            hola.addProperty("cliente", "mod");
            hola.addProperty("v", 2);
            hola.addProperty("name", this.nick);
            hola.addProperty("firma", Presencia.firma());
            mandar(hola.toString());
         }
         w.request(1);
      }

      @Override
      public CompletionStage<?> onText(WebSocket w, CharSequence datos, boolean ultimo) {
         if (this.trozos.length() + datos.length() > MAX_TRAMA) {
            this.trozos.setLength(0);
            synchronized (ConexionClan.class) {
               if (this.gen == generacion) {
                  System.err.println("[Lobos] El chat del clan ha mandado una trama de más de 1 MB: se reconecta");
                  cortar();
               }
            }
            return null;
         }
         this.trozos.append(datos);
         if (ultimo) {
            String t = this.trozos.toString();
            this.trozos.setLength(0);
            llega(this.gen, t);
         }
         w.request(1);
         return null;
      }

      @Override
      public CompletionStage<?> onBinary(WebSocket w, java.nio.ByteBuffer datos, boolean ultimo) {
         w.request(1); // el worker no manda binario
         return null;
      }

      @Override
      public CompletionStage<?> onClose(WebSocket w, int codigo, String motivo) {
         cerrado(this.gen, codigo);
         return null;
      }

      @Override
      public void onError(WebSocket w, Throwable e) {
         cerrado(this.gen, -1);
      }
   }

   private static void llega(int gen, String texto) {
      JsonObject o = leer(texto);
      synchronized (ConexionClan.class) {
         if (gen != generacion) {
            return;
         }
         pingSinRespuesta = 0L; // cualquier cosa que llegue demuestra que la conexión vive
         if (o == null) {
            return;
         }
         String t = o.get("t").getAsString();
         switch (t) {
            case "dentro" -> {
               espera = 1000L;
               dentro = o;
               DESPUES.clear();
               poner("dentro");
            }
            case "pendiente" -> poner("pendiente");
            case "fuera" -> {
               parado = true;
               JsonElement m = o.get("motivo");
               poner(m != null && m.isJsonPrimitive() && "otra conexion".equals(m.getAsString()) ? "otra-ventana" : "fuera");
            }
            default -> {
               if (TRAS.contains(t) && dentro != null) {
                  DESPUES.addLast(o);
                  while (DESPUES.size() > MAX_TRAS) {
                     DESPUES.removeFirst();
                  }
               }
            }
         }
         // los medios se piden antes de que la página sepa de ellos: cuando los pinte, ya están bajando
         for (String[] md : medios(o)) {
            try {
               alMedio.accept(md[0], md[1]);
            } catch (RuntimeException e) {
               System.err.println("[Lobos] Medio del clan: " + e);
            }
         }
         long n = Eventos.emitir("clan", o);
         if (n > 0L) {
            ultimoN = n;
         }
      }
   }

   /** Sobre del worker: objeto con «t» de texto; el pong y lo que no se entiende, null. */
   static JsonObject leer(String texto) {
      if (texto == null || texto.isEmpty() || texto.equals(PONG) || texto.length() > MAX_TRAMA) {
         return null;
      }
      try {
         JsonElement e = JsonParser.parseString(texto);
         if (!e.isJsonObject()) {
            return null;
         }
         JsonObject o = e.getAsJsonObject();
         JsonElement t = o.get("t");
         if (t == null || !t.isJsonPrimitive() || !t.getAsJsonPrimitive().isString() || "pong".equals(t.getAsString())) {
            return null;
         }
         return o;
      } catch (RuntimeException ex) {
         return null;
      }
   }

   private static void cerrado(int gen, int codigo) {
      synchronized (ConexionClan.class) {
         if (gen != generacion) {
            return;
         }
         generacion++;
         conectando = false;
         ws = null;
         if (codigo == 4001 || codigo == 4003) {
            parado = true;
            poner("fuera");
         } else if (codigo == 4009) {
            parado = true; // abierto en otra ventana: si se reconectara solo, las dos se echarían en bucle
            poner("otra-ventana");
         } else {
            caido();
         }
      }
   }

   // ---------------------------------------------------------------- lo que pide la página

   /** clan.estado: {estado, dentro, despues, n}. n = número del último evento «clan» que ya va aquí dentro. */
   public static synchronized JsonObject estado() {
      arrancarReloj();
      JsonObject r = new JsonObject();
      r.addProperty("estado", estado);
      r.add("dentro", dentro == null ? JsonNull.INSTANCE : dentro.deepCopy());
      JsonArray d = new JsonArray();
      for (JsonObject o : DESPUES) {
         d.add(o.deepCopy());
      }
      r.add("despues", d);
      r.addProperty("n", ultimoN);
      return r;
   }

   /** Motivo por el que no se puede mandar ese sobre, o null si vale (tipo de la lista blanca y 2 KB). */
   public static String noEnviable(JsonObject obj) {
      if (obj == null) {
         return "obj";
      }
      JsonElement t = obj.get("t");
      if (t == null || !t.isJsonPrimitive() || !t.getAsJsonPrimitive().isString() || !ENVIABLES.contains(t.getAsString())) {
         return "tipo";
      }
      if (obj.toString().getBytes(StandardCharsets.UTF_8).length > MAX_ENVIO) {
         return "tamaño";
      }
      return null;
   }

   /** clan.enviar: true si salió hacia el worker (conectado y dentro). */
   public static synchronized boolean enviar(JsonObject obj) {
      if (noEnviable(obj) != null || ws == null || !"dentro".equals(estado)) {
         return false;
      }
      mandar(obj.toString());
      return true;
   }
}
