package com.lobosnocturnos.chat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.function.Consumer;

/**
 * Pide al worker del clan la lista de pestañas de la barra del receptor (GET /menu, con el nick y la firma de
 * esta instalación en cabeceras, nunca en la URL). La lista no va en el jar: una pestaña nueva se añade en el
 * worker. Solo en DiosesMon y sin cuenta bloqueada; como mucho una petición por minuto; la respuesta (texto
 * JSON) se entrega tal cual y la valida el puente (puente.Menu). Sin red no pasa nada: se sigue con la caché.
 */
public final class Pestanas {
   private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
   private static final long MINIMO_MS = 60_000L;
   private static volatile long ultima;
   private static volatile boolean pidiendo;

   private Pestanas() {
   }

   /** Pide la lista si no se ha pedido en el último minuto. listo recibe el cuerpo de una respuesta 200 (otro hilo). */
   public static void pedir(Consumer<String> listo) {
      String nick = Presencia.miNombre();
      long ahora = System.currentTimeMillis();
      if (nick == null || Presencia.bloqueado() || pidiendo || ahora - ultima < MINIMO_MS) {
         return;
      }
      ultima = ahora;
      pidiendo = true;
      HttpRequest req = HttpRequest.newBuilder(URI.create(Presencia.URL + "/menu?clan=" + Presencia.CLAVE))
         .timeout(Duration.ofSeconds(8))
         .header("x-lobos-nick", nick)
         .header("x-lobos-firma", Presencia.firma())
         .GET().build();
      HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete((r, e) -> {
         pidiendo = false;
         if (e == null && r.statusCode() == 200 && r.body() != null && r.body().length() < 32_768) {
            try {
               listo.accept(r.body());
            } catch (Throwable malo) {
               System.err.println("[Lobos] No se pudo aplicar la barra del worker: " + malo);
            }
         }
      });
   }

   /** Al salir del servidor: la próxima entrada vuelve a pedirla enseguida. */
   public static void olvidar() {
      ultima = 0L;
   }
}
