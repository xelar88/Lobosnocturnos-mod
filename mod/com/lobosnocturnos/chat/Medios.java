package com.lobosnocturnos.chat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import com.lobosnocturnos.nucleo.Privacidad;
import net.minecraft.class_310;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

/**
 * Entrada a la web del clan y subida de archivos para ella. Pide al worker el billete de un uso de la sesión v2
 * (y el permiso de avistamientos), y sube al servidor de medios (lobosmon.es/media) lo que la web pide adjuntar
 * (operación chat.adjuntar o archivos soltados sobre el receptor), con un permiso de 10 min que da el worker solo
 * a miembros aceptados. No manda nada a ningún chat: la web decide. Desde 6.0.0 no hay adjuntos nativos.
 */
public final class Medios {
   public static final String SERVIDOR = "https://lobosmon.es/media/";
   private static final long MAX_BYTES = 60L * 1024 * 1024;
   private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
   private static volatile boolean subiendo;
   private static volatile boolean eligiendo;

   private Medios() {
   }

   private static volatile String webToken;
   private static volatile long webTokenHasta;
   private static volatile boolean pidiendoWeb;
   // sesion v2 (parte 09, 4.1): billete de un solo uso y 60 s para canjear en /entrar; nunca se queda en la URL
   private static volatile String billete;
   private static volatile long billeteDesde;
   private static volatile String avist;
   // memoria de fallo (09 MD-01): tras un fallo no se vuelve a pedir en 30 s (red) o 10 min (no miembro...)
   private static volatile long esperarHasta;

   /**
    * 6.1.0: el worker ha dicho en esta sesión de juego que eres miembro (dio billete o permiso de la web). Hasta
    * entonces el mod no abre su WebSocket del clan: así quien no es miembro no manda solicitudes de entrada sin querer.
    */
   private static volatile boolean miembro;

   public static boolean miembro() {
      return miembro && Privacidad.puedeEnviar();
   }

   /**
    * 6.1.0 (revisión de Diosesmon, punto 2): al salir de DiosesMon o retirar el consentimiento se tiran todos los
    * permisos que hay en memoria (web, billete, avistamientos, medios). Fuera de DiosesMon no se pide ninguno.
    */
   public static synchronized void olvidarTodo() {
      webToken = null;
      webTokenHasta = 0L;
      billete = null;
      billeteDesde = 0L;
      avist = null;
      permisoMedia = null;
      permisoMediaHasta = 0L;
      miembro = false;
      esperarHasta = 0L;
      webError = null;
   }

   /** Todo lo que pide algo al worker o a lobosmon.es pasa por aquí: política aceptada y en DiosesMon, o no sale. */
   private static void exigirPermiso() {
      if (!Privacidad.puedeEnviar()) {
         throw new IllegalStateException(Privacidad.aceptada() ? "solo en Diosesmon" : "privacidad");
      }
   }

   /** Permiso de la app web si sigue vigente (y se sigue en DiosesMon con la política aceptada), o null. */
   public static String webToken() {
      return webToken != null && System.currentTimeMillis() < webTokenHasta && Privacidad.puedeEnviar() ? webToken : null;
   }

   /** true si hay billete v2 sin usar y con vida. */
   public static boolean hayBillete() {
      return billete != null && System.currentTimeMillis() - billeteDesde < 55_000L && Privacidad.puedeEnviar();
   }

   /** Billete v2 para /entrar (se gasta al cogerlo), o null. */
   public static synchronized String tomarBillete() {
      String b = hayBillete() ? billete : null;
      billete = null;
      return b;
   }

   /** Permiso "avist" de la sesion v2 (12 h), o null si el worker no lo dio. */
   public static String permisoAvist() {
      return Privacidad.puedeEnviar() ? avist : null;
   }

   /** true mientras se espera la respuesta del worker a una peticion de entrada. */
   public static boolean pidiendo() {
      return pidiendoWeb;
   }

   /** Salta la espera tras un fallo (boton Reintentar). */
   public static void reintentar() {
      esperarHasta = 0L;
   }

   /**
    * Pide entrada a la app web. v2 = sesion nueva (billete de un uso + avist); si el worker aun no la conoce
    * contesta con el permiso v1 de siempre y se sigue como hoy. Tras un fallo se espera antes de volver a pedir.
    */
   public static void pedirWebToken(boolean v2, Runnable listo) {
      if (!Privacidad.puedeEnviar()) {
         // fuera de DiosesMon o sin política aceptada no se pide ningún permiso: no sale nada a la red
         webError = Privacidad.aceptada() ? "Solo disponible en Diosesmon" : "falta aceptar la política de privacidad";
         return;
      }
      if (pidiendoWeb || System.currentTimeMillis() < esperarHasta) {
         return;
      }
      pidiendoWeb = true;
      Thread t = new Thread(() -> {
         try {
            JsonObject o = pedirEntrada(v2);
            if (o.has("billete")) {
               guardarBillete(o);
            } else if (o.has("token")) {
               webToken = o.get("token").getAsString();
               webTokenHasta = System.currentTimeMillis() + 11L * 3600_000L;
               webError = null;
               miembro = true;
            } else {
               webError = o.has("error") ? o.get("error").getAsString() : "sin permiso";
               miembro = false;
               if ("privacidad".equals(webError)) {
                  Presencia.privacidadSinConstar(); // al worker no le consta la aceptación: se le repite y se reintenta pronto
                  esperarHasta = System.currentTimeMillis() + 15_000L;
               } else {
                  esperarHasta = System.currentTimeMillis() + 600_000L;
               }
            }
         } catch (Exception e) {
            webError = "sin conexión";
            esperarHasta = System.currentTimeMillis() + 30_000L;
         } finally {
            pidiendoWeb = false;
            listo.run();
         }
      }, "Lobos-web-token");
      t.setDaemon(true);
      t.start();
   }

   private static synchronized void guardarBillete(JsonObject o) {
      billete = o.get("billete").getAsString();
      billeteDesde = System.currentTimeMillis();
      if (o.has("avist")) {
         avist = o.get("avist").getAsString();
      }
      webError = null;
      miembro = true;
   }

   private static JsonObject pedirEntrada(boolean v2) throws Exception {
      exigirPermiso();
      Presencia.asegurarPrivacidad(); // antes de pedir nada, el worker sabe que se aceptó la política
      JsonObject pedir = new JsonObject();
      pedir.addProperty("name", class_310.method_1551().method_1548().method_1676());
      pedir.addProperty("firma", Presencia.firma());
      if (v2) {
         pedir.addProperty("v", 2);
      }
      HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(Presencia.URL + "/web-token?clan=lobosnocturnos"))
         .header("content-type", "application/json").timeout(Duration.ofSeconds(15))
         .POST(HttpRequest.BodyPublishers.ofString(pedir.toString())).build(), HttpResponse.BodyHandlers.ofString());
      return JsonParser.parseString(r.body()).getAsJsonObject();
   }

   /**
    * Billete nuevo para renovar la sesion de la web sin reiniciar (operacion sesion.renovar). Se completa con
    * el billete, o falla con IllegalStateException("denegado: motivo") si ya no es miembro o esta bloqueado, o
    * ("no_disponible: motivo") si no hay red o el worker aun no tiene la sesion v2.
    */
   public static java.util.concurrent.CompletableFuture<String> billeteNuevo() {
      return java.util.concurrent.CompletableFuture.supplyAsync(() -> {
         JsonObject o;
         if (!Privacidad.puedeEnviar()) {
            throw new IllegalStateException("denegado: " + (Privacidad.aceptada() ? "solo en Diosesmon" : "privacidad"));
         }
         try {
            o = pedirEntrada(true);
         } catch (Exception e) {
            throw new IllegalStateException("no_disponible: sin conexión");
         }
         if (o.has("billete")) {
            miembro = true;
            String b = o.get("billete").getAsString();
            if (o.has("avist")) {
               avist = o.get("avist").getAsString();
            }
            return b;
         }
         if (o.has("token")) {
            throw new IllegalStateException("no_disponible: el servidor aún no tiene la sesión nueva");
         }
         String e = o.has("error") ? o.get("error").getAsString() : "sin permiso";
         throw new IllegalStateException((e.equals("firma") || e.equals("datos") ? "no_disponible: " : "denegado: ") + e);
      }, r -> {
         Thread t = new Thread(r, "Lobos-billete");
         t.setDaemon(true);
         t.start();
      });
   }

   /** Por qué no se pudo abrir la app web (o null). */
   public static volatile String webError;

   public static boolean subiendo() {
      return subiendo;
   }

   /** Lo que va pasando con una subida que pide el puente (chat.adjuntar): sale como evento "adjunto". */
   public interface Subida {
      void progreso(int porcentaje);

      /** Respuesta de media.py: {id, tipo, w?, h?, dur?}. */
      void listo(JsonObject res);

      void error(String motivo);
   }

   /** Abre el selector del sistema y sube lo elegido sin mandarlo a ningun chat: la web decide. */
   public static void elegirYSubir(Subida s) {
      if (subiendo || eligiendo) {
         s.error("ocupado"); // dos clics seguidos abrían dos selectores del sistema
         return;
      }
      eligiendo = true;
      Thread t = new Thread(() -> {
         String ruta;
         try {
            ruta = elegir();
         } finally {
            eligiendo = false;
         }
         if (ruta == null) {
            s.error("cancelado");
         } else {
            subirSolo(Path.of(ruta), s);
         }
      }, "Lobos-elegir-archivo");
      t.setDaemon(true);
      t.start();
   }

   private static String elegir() {
      try (MemoryStack pila = MemoryStack.stackPush()) {
         String[] ext = {"*.png", "*.jpg", "*.jpeg", "*.gif", "*.webp", "*.mp4", "*.webm", "*.mov", "*.mkv"};
         PointerBuffer filtros = pila.mallocPointer(ext.length);
         for (String e : ext) {
            filtros.put(pila.UTF8(e));
         }
         filtros.flip();
         String r = TinyFileDialogs.tinyfd_openFileDialog("Enviar una imagen o un vídeo", null, filtros, "Imágenes y vídeos", false);
         return r == null || r.isBlank() ? null : r;
      } catch (Throwable e) {
         return null;
      }
   }

   /** Sube un archivo y entrega el resultado (id, tipo, medidas) con progreso; no lo manda a ningun chat. */
   public static void subirSolo(Path archivo, Subida s) {
      if (!Privacidad.puedeEnviar()) {
         s.error("privacidad");
         return;
      }
      if (subiendo) {
         s.error("ocupado");
         return;
      }
      subiendo = true;
      Thread t = new Thread(() -> {
         try {
            long tam = Files.size(archivo);
            if (tam <= 0 || tam > MAX_BYTES) {
               s.error("tamaño");
               return;
            }
            JsonObject tok = permisoSubida();
            if (!tok.has("token")) {
               s.error(tok.has("error") ? tok.get("error").getAsString() : "sin permiso");
               return;
            }
            s.progreso(0);
            int[] ultimo = {0};
            java.util.function.Supplier<java.io.InputStream> flujo = () -> {
               try {
                  return new java.io.FilterInputStream(Files.newInputStream(archivo)) {
                     private long leidos;

                     @Override
                     public int read(byte[] b, int off, int len) throws java.io.IOException {
                        int n = super.read(b, off, len);
                        if (n > 0) {
                           this.leidos += n;
                           int p = (int) (this.leidos * 100 / tam);
                           if (p >= ultimo[0] + 10 && p < 100) {
                              ultimo[0] = p;
                              s.progreso(p);
                           }
                        }
                        return n;
                     }
                  };
               } catch (java.io.IOException e) {
                  throw new java.io.UncheckedIOException(e);
               }
            };
            HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(SERVIDOR + "subir"))
               .header("Authorization", "Bearer " + tok.get("token").getAsString())
               .header("X-Nombre", archivo.getFileName().toString().replaceAll("[^A-Za-z0-9._-]", "_"))
               .timeout(Duration.ofMinutes(5))
               .POST(HttpRequest.BodyPublishers.fromPublisher(HttpRequest.BodyPublishers.ofInputStream(flujo), tam)).build(),
               HttpResponse.BodyHandlers.ofString());
            JsonObject res = JsonParser.parseString(r.body()).getAsJsonObject();
            if (!res.has("id")) {
               s.error(res.has("error") ? res.get("error").getAsString() : "error " + r.statusCode());
               return;
            }
            s.listo(res);
         } catch (Exception e) {
            s.error("red");
         } finally {
            subiendo = false;
         }
      }, "Lobos-subir-medio");
      t.setDaemon(true);
      t.start();
   }

   private static volatile String permisoMedia;
   private static volatile long permisoMediaHasta;

   /**
    * Permiso "media" para leer (6.1.0: paquete de aspecto), guardado 8 de sus 10 min para no pedir uno por archivo.
    * Fuera del hilo del juego. Lanza IllegalStateException con el motivo del worker si no lo da.
    */
   public static String permisoMedia() throws Exception {
      String p = permisoMedia;
      if (p != null && System.currentTimeMillis() < permisoMediaHasta) {
         return p;
      }
      JsonObject o = permisoSubida();
      if (!o.has("token") || !o.get("token").isJsonPrimitive()) {
         throw new IllegalStateException(o.has("error") && o.get("error").isJsonPrimitive() ? o.get("error").getAsString() : "sin permiso");
      }
      permisoMedia = o.get("token").getAsString();
      permisoMediaHasta = System.currentTimeMillis() + 8L * 60_000L;
      return permisoMedia;
   }

   /**
    * Borrado de datos (revisión 3-dic-2026): pide al servidor de medios que borre lo de este jugador (cara, medios
    * subidos, avistamientos y lugares). Fuera del hilo del juego. false si no hay permiso (no es miembro o sin política:
    * entonces el servidor de medios no tiene nada suyo que haya llegado por el mod) o si falla.
    */
   public static boolean borrarEnMedios() {
      try {
         String t = permisoMedia();
         java.net.http.HttpResponse<String> r = HTTP.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(SERVIDOR + "api/privacidad/borrar"))
            .timeout(Duration.ofSeconds(15)).header("Authorization", "Bearer " + t)
            .POST(java.net.http.HttpRequest.BodyPublishers.noBody()).build(), java.net.http.HttpResponse.BodyHandlers.ofString());
         return r.statusCode() == 200;
      } catch (Throwable e) {
         return false;
      }
   }

   /** Al salir del servidor: el permiso guardado no vale para otra cuenta. */
   public static void olvidarPermisoMedia() {
      permisoMedia = null;
      permisoMediaHasta = 0L;
   }

   /** Permiso "media" del worker (10 min, solo miembros): {token} o {error}. Lo usan las subidas y MiCara. */
   static JsonObject permisoSubida() throws Exception {
      exigirPermiso();
      Presencia.asegurarPrivacidad();
      JsonObject pedir = new JsonObject();
      pedir.addProperty("name", class_310.method_1551().method_1548().method_1676());
      pedir.addProperty("firma", Presencia.firma());
      HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(Presencia.URL + "/media-token?clan=lobosnocturnos"))
         .header("content-type", "application/json").timeout(Duration.ofSeconds(15))
         .POST(HttpRequest.BodyPublishers.ofString(pedir.toString())).build(), HttpResponse.BodyHandlers.ofString());
      return JsonParser.parseString(r.body()).getAsJsonObject();
   }
}
