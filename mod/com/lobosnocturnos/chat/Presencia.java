package com.lobosnocturnos.chat;

import com.google.gson.Gson;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import com.lobosnocturnos.nucleo.Privacidad;
import net.minecraft.class_310;

/**
 * Presencia del clan: cada cliente con el mod avisa "estoy aqui" a un backend
 * comun y pregunta quien mas hay. Solo se muestran los CONECTADOS (los que no
 * responden desaparecen solos). Lo unico que se envia es tu nombre; nada mas.
 *
 * El backend es un Cloudflare Worker propio del clan (gratis). Va fijo aqui para
 * que nadie tenga que configurar nada: funciona nada mas instalar.
 */
public final class Presencia {
   static final String URL = "https://lobos-clan.lobosnocturnos.workers.dev";
   static final String CLAVE = "lobosnocturnos";

   /** Base del worker del clan y clave del clan (para reglas.Cargador, en otro paquete). */
   public static String urlWorker() {
      return URL;
   }

   public static String claveClan() {
      return CLAVE;
   }
   private static final long CADA_MS = 60000L;
   private static final Gson GSON = new Gson();
   private static final HttpClient HTTP = HttpClient.newBuilder()
      .connectTimeout(Duration.ofSeconds(6)).build();

   private static final String VERSION = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("lobosnocturnos")
      .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");

   /** Versión del mod, leída de fabric.mod.json (una sola fuente). */
   public static String version() {
      return VERSION;
   }
   private static volatile boolean registrado = false;
   private static volatile boolean alta = false; // el alta se manda una vez por sesion, cuando llega bien
   private static volatile String ultimoNombre; // ultimo nick que hizo ping (para el aviso de salida)
   private static volatile long ultimoPing = 0L;
   private static final Object DESPERTADOR = new Object();
   private static final long MINIMO_MS = 10000L; // no pingues mas seguido que esto aunque te lo pidan
   private static final long REINTENTO_MS = 15000L; // tras un ping fallido
   private static volatile int fallos = 0;
   private static volatile boolean bloqueado = false; // lo decide el admin desde el worker
   private static volatile String firma;
   // sube al salir del servidor: la respuesta de un ping que iba en camino ya no vale
   private static final java.util.concurrent.atomic.AtomicInteger SESION = new java.util.concurrent.atomic.AtomicInteger();

   private Presencia() {
   }

   /** true si el admin ha bloqueado este nick: no suma puntos, no sale en conectados y la ventana no abre. */
   public static boolean bloqueado() {
      return bloqueado;
   }

   static void marcarBloqueado() {
      bloqueado = true;
   }

   /**
    * Secreto de esta instalacion (config/lobosnocturnos-firma.txt). El worker liga cada nick
    * al primero que suma con el: asi nadie con la URL puede sumar ni tocar el clan de otro.
    */
   static String firma() {
      String f = firma;
      if (f != null) {
         return f;
      }
      synchronized (Presencia.class) {
         if (firma != null) {
            return firma;
         }
         java.nio.file.Path p = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("lobosnocturnos-firma.txt");
         try {
            String leida = java.nio.file.Files.readString(p).trim();
            if (leida.matches("[0-9a-f]{32}")) {
               return firma = leida;
            }
         } catch (Exception ignorado) {
            // no existe todavia
         }
         byte[] b = new byte[16];
         new java.security.SecureRandom().nextBytes(b);
         StringBuilder sb = new StringBuilder();
         for (byte x : b) {
            sb.append(String.format("%02x", x));
         }
         try {
            com.lobosnocturnos.nucleo.Almacen.guardarTexto(p, sb.toString());
         } catch (Exception ignorado) {
            // sin poder guardarla vale para esta sesion
         }
         return firma = sb.toString();
      }
   }

   /** Alta inmediata (la pide Puntos si el worker aun no conoce el nick). */
   static void altaYa() {
      String nombre = nick();
      if (nombre != null && Privacidad.aceptada()) {
         alta = darDeAlta(nombre) || alta;
      }
   }

   /** true si la conexion actual es a DiosesMon (fuera de el no hay lista ni chat del clan). */
   public static boolean enDiosesmon() {
      return nick() != null;
   }

   public static void arrancar() {
      Thread t = new Thread(Presencia::bucle, "Lobos-Presencia");
      t.setDaemon(true);
      t.start();
   }

   /**
    * Pide un ping ya mismo (al entrar al servidor o al abrir la pestana del clan), para no
    * esperar hasta un minuto a ver quien hay. Como mucho uno cada MINIMO_MS.
    */
   public static void refrescar() {
      if (System.currentTimeMillis() - ultimoPing < MINIMO_MS) {
         return;
      }
      synchronized (DESPERTADOR) {
         DESPERTADOR.notifyAll();
      }
   }

   private static void bucle() {
      try {
         Thread.sleep(3000L); // primer ping rapido al entrar
      } catch (InterruptedException e) {
         return;
      }
      while (true) {
         try {
            ping();
         } catch (Throwable ignorado) {
         }
         try {
            // si el ultimo ping fallo se reintenta enseguida, no dentro de un minuto
            long espera = fallos > 0 ? REINTENTO_MS : CADA_MS;
            synchronized (DESPERTADOR) {
               DESPERTADOR.wait(espera); // se despierta antes si alguien llama a refrescar()
            }
         } catch (InterruptedException e) {
            return;
         }
      }
   }

   private static void ping() {
      String nombre = nick();
      int sesion = SESION.get();
      // 6.1.0: sin política de privacidad aceptada tampoco se envía nada (ni presencia, ni versión, ni alta)
      if (nombre == null || !Privacidad.aceptada()) {
         ultimoPing = System.currentTimeMillis(); // si no, refrescar() lo despierta en cada frame
         fallos = 0;
         return;
      }
      ultimoPing = System.currentTimeMillis();
      asegurarPrivacidad(); // el worker tiene que saber que se aceptó antes de guardar nada de este jugador
      try {
         Map<String, Object> datos = new java.util.HashMap<>();
         datos.put("name", nombre);
         datos.put("ver", VERSION);
         if (Clan.dentro() != null) {
            datos.put("enClan", Clan.dentro());
         }
         datos.put("firma", firma()); // sin ella el worker no deja cambiar version ni clan
         String cuerpo = GSON.toJson(datos);
         HttpRequest req = HttpRequest.newBuilder(URI.create(URL + "/ping?clan=" + CLAVE))
            .timeout(Duration.ofSeconds(6))
            .header("content-type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(cuerpo, StandardCharsets.UTF_8))
            .build();
         HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
         if (sesion != SESION.get()) {
            return; // has salido mientras llegaba: no revive la lista ni el registro
         }
         if (r.statusCode() == 200) {
            Respuesta resp = GSON.fromJson(r.body(), Respuesta.class);
            bloqueado = resp != null && resp.bloqueado;
            if (resp != null) {
               Premios.llegan(resp.premios);
            }
            if (resp != null && resp.online != null) {
               // la lista de conectados ya no se usa en el juego (se ve en la web): solo dice que el ping llego bien
               fallos = 0;
               registrado = true;
               ultimoNombre = nombre;
            }
         } else {
            fallos++;
         }
      } catch (Throwable ignorado) {
         fallos++;
      }
      if (!alta) {
         // si falla (red caida al arrancar), se reintenta en el siguiente ping
         alta = darDeAlta(nombre);
      }
   }

   /** Alta en el registro del clan: el backend anota el nick una vez y ya no vuelve a contarlo. */
   private static boolean darDeAlta(String nombre) {
      if (!Privacidad.aceptada()) {
         return false;
      }
      try {
         String cuerpo = GSON.toJson(Map.of("name", nombre, "mod", "pokechat", "ver", VERSION));
         HttpRequest req = HttpRequest.newBuilder(URI.create(URL + "/alta?clan=" + CLAVE))
            .timeout(Duration.ofSeconds(6))
            .header("content-type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(cuerpo, StandardCharsets.UTF_8))
            .build();
         return HTTP.send(req, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
      } catch (Throwable ignorado) {
         return false;
      }
   }

   // ---------------------------------------------------------------- privacidad (6.1.0)

   /** Lo último que el worker confirmó en esta sesión de juego: versión * 2 + ranking, o -1 si nada. */
   private static volatile int privacidadAvisada = -1;
   private static volatile long privacidadReintento;
   private static final Object CANDADO_PRIVACIDAD = new Object();

   /**
    * El worker sabe lo que el jugador aceptó (POST /privacidad {version, ranking}). Se manda una vez por sesión de
    * juego y cada vez que cambia, siempre antes del primer ping o del primer permiso. Fuera del hilo del juego.
    * false si no se pudo (se reintenta pasados 30 s); un worker que aún no tiene la ruta (404) no bloquea nada.
    */
   public static boolean asegurarPrivacidad() {
      if (!Privacidad.puedeEnviar()) {
         return false;
      }
      int quiere = Privacidad.VERSION * 2 + (Privacidad.ranking() ? 1 : 0);
      if (privacidadAvisada == quiere) {
         return true;
      }
      synchronized (CANDADO_PRIVACIDAD) {
         if (privacidadAvisada == quiere) {
            return true;
         }
         if (System.currentTimeMillis() < privacidadReintento) {
            return false;
         }
         int codigo = mandarPrivacidad("/privacidad", Privacidad.VERSION, Privacidad.ranking());
         if (codigo == 200 || codigo == 404) {
            privacidadAvisada = quiere;
            return true;
         }
         privacidadReintento = System.currentTimeMillis() + 30_000L;
         return false;
      }
   }

   /** El worker contestó «privacidad» a otra petición: no le consta la aceptación; se le vuelve a decir. */
   static void privacidadSinConstar() {
      privacidadAvisada = -1;
      privacidadReintento = 0L;
   }

   /** El jugador acaba de aceptar o de cambiar lo del ranking: se le dice al worker ya (en otro hilo). */
   public static void privacidadCambiada() {
      privacidadReintento = 0L;
      hilo("Lobos-privacidad", () -> {
         asegurarPrivacidad();
         refrescar();
      });
   }

   /**
    * Retira el consentimiento: se le dice al worker (versión 0, fuera del ranking), se sale de la lista de conectados
    * y desde ese momento el mod no envía nada más. Hilo del juego.
    */
   public static void retirarPrivacidad() {
      String nombre = nick();
      String f = firma();
      boolean habia = Privacidad.puedeEnviar();
      Privacidad.retirar();
      Medios.olvidarTodo();
      privacidadAvisada = -1;
      if (habia && nombre != null) {
         hilo("Lobos-privacidad", () -> {
            mandarPrivacidad("/privacidad", 0, false, nombre, f);
            if (registrado) {
               registrado = false;
               dejar(nombre);
            }
         });
      }
   }

   /**
    * Pide al worker que borre todos los datos del jugador (POST /privacidad/borrar) y, si lo confirma, retira el
    * consentimiento. listo recibe true si el worker lo confirmó (en el hilo del juego).
    */
   public static void pedirBorrado(java.util.function.Consumer<Boolean> listo) {
      String nombre = nick();
      String f = firma();
      class_310 mc = class_310.method_1551();
      if (nombre == null) {
         listo.accept(false); // solo conectado a DiosesMon: hace falta el nick con el que el worker guardó los datos
         return;
      }
      // lo pide el jugador con un botón: se manda aunque no haya aceptado la política (es justo para borrar lo que hubiera)
      hilo("Lobos-privacidad", () -> {
         Medios.borrarEnMedios(); // antes que el worker: después ya no daría el permiso
         boolean ok = mandarPrivacidad("/privacidad/borrar", -1, false, nombre, f) == 200;
         mc.execute(() -> {
            if (ok) {
               registrado = false; // el worker ya no tiene nada de este jugador: no hace falta el aviso de salida
               Privacidad.retirar();
               Medios.olvidarTodo();
               privacidadAvisada = -1;
            }
            listo.accept(ok);
         });
      });
   }

   private static int mandarPrivacidad(String ruta, int version, boolean ranking) {
      String nombre = nick();
      return nombre == null ? 0 : mandarPrivacidad(ruta, version, ranking, nombre, firma());
   }

   /**
    * POST a /privacidad o /privacidad/borrar. El jugador se identifica como en el resto de rutas del mod: su nick y la
    * firma de la instalación (Authorization: Bearer <nick>:<firma>, que es lo que mira primero quienEs del worker;
    * además X-Lobos-Nick/X-Lobos-Firma como GET /menu y name/firma en el cuerpo como /ping). Código HTTP, o 0 sin red.
    */
   private static int mandarPrivacidad(String ruta, int version, boolean ranking, String nombre, String f) {
      try {
         Map<String, Object> datos = new java.util.LinkedHashMap<>();
         if (version >= 0) {
            datos.put("version", version);
            datos.put("ranking", ranking);
         }
         datos.put("name", nombre);
         datos.put("firma", f);
         HttpRequest req = HttpRequest.newBuilder(URI.create(URL + ruta + "?clan=" + CLAVE))
            .timeout(Duration.ofSeconds(8))
            .header("content-type", "application/json")
            .header("authorization", "Bearer " + nombre + ":" + f)
            .header("x-lobos-nick", nombre)
            .header("x-lobos-firma", f)
            .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(datos), StandardCharsets.UTF_8))
            .build();
         return HTTP.send(req, HttpResponse.BodyHandlers.discarding()).statusCode();
      } catch (Throwable e) {
         return 0;
      }
   }

   private static void hilo(String nombre, Runnable r) {
      Thread t = new Thread(r, nombre);
      t.setDaemon(true);
      t.start();
   }

   private static void dejar(String nombre) {
      try {
         String cuerpo = GSON.toJson(Map.of("name", nombre));
         HttpRequest req = HttpRequest.newBuilder(URI.create(URL + "/leave?clan=" + CLAVE))
            .timeout(Duration.ofSeconds(5))
            .header("content-type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(cuerpo, StandardCharsets.UTF_8))
            .build();
         HTTP.send(req, HttpResponse.BodyHandlers.discarding());
      } catch (Throwable ignorado) {
      }
   }

   /** Avisa de que te vas, para desaparecer al momento en vez de esperar a caducar. */
   public static void salir() {
      SESION.incrementAndGet();
      nickVisto = null;
      fallos = 0;
      if (!registrado) {
         return;
      }
      registrado = false;
      String nombre = ultimoNombre; // al desconectar ya no hay mundo: se usa el ultimo nick que hizo ping
      if (nombre == null) {
         return;
      }
      // el único envío con el mundo ya cerrado: el aviso de salida de una sesión que estuvo en DiosesMon (solo el nick)
      hilo("Lobos-Presencia-Salir", () -> dejar(nombre)); // hilo demonio: sin red no retrasa el cierre del juego
   }

   /** Último nick leído en el hilo del juego (null fuera de DiosesMon o sin mundo): lo que ven los demás hilos. */
   private static volatile String nickVisto;

   /**
    * Tick del cliente (6.1.0, 3-dic-2026): se lee el estado de Minecraft (mundo, servidor, sesión) solo en su hilo y se
    * deja en nickVisto; los hilos de red (ping, WebSocket del clan, puntos) leen esa copia y no el juego a medias.
    */
   public static void tick(class_310 mc) {
      nickVisto = leerNombre(mc);
   }

   /**
    * Tu nick para ENVIAR algo (ping, puntos, pestañas, WebSocket del clan): solo si estás en DiosesMon con mundo cargado
    * y has aceptado la política de privacidad (6.1.0); si no, null y quien lo pide no envía nada. En el hilo del juego
    * se lee al momento; en cualquier otro, lo que vio el último tick.
    */
   public static String miNombre() {
      return Privacidad.aceptada() ? nick() : null;
   }

   /** El nick en DiosesMon, haya o no política aceptada: solo para saber si se está en DiosesMon y para la privacidad. */
   private static String nick() {
      class_310 mc = class_310.method_1551();
      if (mc != null && com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) {
         String n = leerNombre(mc);
         nickVisto = n;
         return n;
      }
      return nickVisto;
   }

   private static String leerNombre(class_310 mc) {
      if (mc == null || mc.field_1687 == null || mc.method_1548() == null) {
         return null;
      }
      // solo en DiosesMon: en un mundo propio u otro servidor no se envia el nick a nadie
      if (!enDiosesmon(mc)) {
         return null;
      }
      String n = mc.method_1548().method_1676();
      return n != null && n.matches("[A-Za-z0-9_]{2,16}") ? n : null;
   }

   /** true si la conexion actual es a DiosesMon (vale tambien si entras con el boton del modpack, sin ficha de servidor). */
   static boolean enDiosesmon(class_310 mc) {
      try {
         var srv = mc.method_1558();
         if (srv != null && contiene(srv.field_3761)) {
            return true;
         }
         var red = mc.method_1562();
         if (red != null) {
            var info = red.method_45734();
            if (info != null && contiene(info.field_3761)) {
               return true;
            }
            var dir = red.method_48296().method_10755();
            return dir != null && contiene(dir.toString());
         }
      } catch (Throwable ignorado) {
      }
      return false;
   }

   private static boolean contiene(String s) {
      return s != null && s.toLowerCase(java.util.Locale.ROOT).contains("diosesmon");
   }

   private static final class Respuesta {
      List<String> online;
      boolean bloqueado;
      List<Premios.Premio> premios; // 5.17.0: misiones y logros recién cobrados (parte 08, tarea 14)
   }
}
