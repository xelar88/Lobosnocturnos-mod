package com.lobosnocturnos.puente;

import com.google.gson.JsonElement;
import com.lobosnocturnos.chat.Envio;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;

/**
 * Confirmación nativa de los comandos que pide una página (revisión de Diosesmon, 3-dic-2026). Sin Minecraft: la
 * pantalla la pone app.PantallaConfirmar (en las pruebas, una falsa).
 *
 * Regla:
 *   - página REMOTA (papel APP, lobosmon.es): TODO lo que acabe en el chat o en los comandos del servidor (regla.enviar,
 *     regla.accion con comando, chat.enviar, chat.tp) pasa por aquí. El jugador ve el comando EXACTO en una pantalla de
 *     Minecraft que la página no pinta ni puede pulsar, y solo si acepta se manda.
 *   - página SELLADA (papel CHAT, va dentro del jar): sin confirmación solo lo de la lista fija DIRECTO (mensajes que el
 *     jugador ha escrito en ella, las respuestas de TP y de raid y, desde 6.1.1, los comandos fijos de la vista Funciones);
 *     cualquier otro comando, confirmado como el de la remota.
 * Una sola confirmación pendiente a la vez: mientras hay una, las demás se rechazan. La operación contesta a la página
 * cuando el jugador decide: los datos de siempre si acepta, error «cancelado» si no.
 */
public final class Confirmacion {
   /** Quien enseña la pantalla (en el hilo del juego). false si no puede (sin mundo…): la petición se rechaza. */
   public interface Pantalla {
      boolean abrir(Pendiente p);
   }

   /**
    * Lo único que la página sellada manda sin confirmar: lo que arma chat.Envio (msg, clan chat, tpa, tpaccept, tpcancel)
    * y sus iguales de las reglas (r, raids accept). El texto de un mensaje no puede empezar por / (Envio y Tipos).
    * 6.1.1: y los comandos FIJOS de la vista Funciones, que ahora pinta la página sellada (reglas f.* con web:true):
    * la cadena entera, sin argumentos. Nada con nick ni texto libre; permisos y dinero no entran (Plantilla.SENSIBLE).
    */
   private static final Pattern DIRECTO = Pattern.compile("msg [A-Za-z0-9_]{2,16} [^/].*|r [^/].*|clan chat [^/].*"
      + "|tpa [A-Za-z0-9_]{2,16}|tpaccept [A-Za-z0-9_]{2,16}|tpcancel( [A-Za-z0-9_]{2,16})?|raids accept( [A-Za-z0-9_.'-]{1,30})?"
      + "|heal|feed|pokeheal|repair|repair all|back|hat|enderchest|nv|hatch");

   private static volatile Pantalla pantalla;
   private static Pendiente pendiente;

   private Confirmacion() {
   }

   /** Un comando esperando a que el jugador decida. */
   public static final class Pendiente {
      /** El comando tal cual se mandará, sin la barra. */
      public final String comando;
      private final Callable<JsonElement> alAceptar;
      private final CompletableFuture<JsonElement> f = new CompletableFuture<>();
      private boolean decidido;

      private Pendiente(String comando, Callable<JsonElement> alAceptar) {
         this.comando = comando;
         this.alAceptar = alAceptar;
      }

      /** Lo que se enseña: la barra y el comando, literal. */
      public String texto() {
         return "/" + this.comando;
      }

      private boolean tomar() {
         synchronized (Confirmacion.class) {
            if (this.decidido) {
               return false;
            }
            this.decidido = true;
            if (pendiente == this) {
               pendiente = null;
            }
            return true;
         }
      }

      /** El jugador pulsa «Enviar»: se manda y la operación contesta. Solo la primera decisión cuenta. */
      public void aceptar() {
         if (!tomar()) {
            return;
         }
         try {
            this.f.complete(this.alAceptar.call());
         } catch (Throwable e) {
            this.f.completeExceptionally(e);
         }
      }

      /** «Cancelar», Esc, la pantalla se quita o caduca: no se manda nada. */
      public void cancelar() {
         if (tomar()) {
            this.f.completeExceptionally(new ErrorPuente("cancelado", "no lo has confirmado en el juego"));
         }
      }

      public boolean decidido() {
         synchronized (Confirmacion.class) {
            return this.decidido;
         }
      }
   }

   public static void pantalla(Pantalla p) {
      pantalla = p;
   }

   /** La confirmación en curso, o null. */
   public static synchronized Pendiente pendiente() {
      return pendiente;
   }

   /** true si ese comando (sin barra), pedido por esa página, necesita la confirmación nativa. */
   public static boolean exige(Permisos.Papel papel, String comando) {
      return papel != Permisos.Papel.CHAT || comando == null || !DIRECTO.matcher(comando).matches();
   }

   /**
    * null si el comando se puede enseñar literal sin engaño; si no, el motivo. Fuera: vacío o largo de más, una barra
    * delante (se manda sin ella), espacios en los extremos, caracteres de control, de formato (§, marcas de dirección,
    * de ancho cero) y espacios que no son el espacio normal.
    */
   public static String ilegible(String c) {
      if (c == null || c.isEmpty()) {
         return "vacío";
      }
      if (c.length() > Envio.MAX_COMANDO) {
         return "demasiado largo";
      }
      if (c.charAt(0) == '/' || c.charAt(0) == ' ' || c.charAt(c.length() - 1) == ' ') {
         return "barra o espacios en los extremos";
      }
      for (int k = 0; k < c.length(); k++) {
         char ch = c.charAt(k);
         int tipo = Character.getType(ch);
         if (ch == '§' || Character.isISOControl(ch) || tipo == Character.FORMAT || tipo == Character.LINE_SEPARATOR
            || tipo == Character.PARAGRAPH_SEPARATOR || tipo == Character.SPACE_SEPARATOR && ch != ' '
            || Character.isSurrogate(ch) && !parValido(c, k)) {
            return "carácter no admitido (U+" + String.format("%04X", (int) ch) + ")";
         }
      }
      return null;
   }

   private static boolean parValido(String c, int k) {
      char ch = c.charAt(k);
      if (Character.isHighSurrogate(ch)) {
         return k + 1 < c.length() && Character.isLowSurrogate(c.charAt(k + 1));
      }
      return k > 0 && Character.isHighSurrogate(c.charAt(k - 1));
   }

   /**
    * Pide la confirmación y devuelve lo que contestará la operación cuando el jugador decida. ErrorPuente si el comando
    * no se puede enseñar literal (args), si ya hay otra pendiente (denegado) o si no hay pantalla (no_disponible).
    * alAceptar se llama en el hilo del juego al pulsar «Enviar»: manda el comando y da los datos de la respuesta.
    */
   public static CompletableFuture<JsonElement> pedir(String comando, Callable<JsonElement> alAceptar) {
      String mal = ilegible(comando);
      if (mal != null) {
         throw ErrorPuente.args("comando: " + mal);
      }
      Pendiente p;
      synchronized (Confirmacion.class) {
         if (pendiente != null) {
            throw ErrorPuente.denegado("ya hay un comando esperando tu confirmación en el juego");
         }
         p = new Pendiente(comando, alAceptar);
         pendiente = p;
      }
      boolean abierta = false;
      try {
         Pantalla pa = pantalla;
         abierta = pa != null && pa.abrir(p);
      } catch (Throwable e) {
         System.err.println("[Lobos] No se pudo abrir la confirmación del comando: " + e);
      }
      if (!abierta) {
         p.tomar(); // nadie va a decidir: se suelta sin mandar nada
         throw ErrorPuente.noDisponible("no se puede pedir la confirmación en el juego");
      }
      return p.f;
   }

   /** Sin confirmación si no hace falta (y entonces contesta ya); con ella si la exige la regla de arriba. */
   static Object oDirecto(Permisos.Papel papel, String comando, Callable<JsonElement> enviar) throws Exception {
      return exige(papel, comando) ? pedir(comando, enviar) : enviar.call();
   }

   /**
    * Parte un texto en líneas que caben en «max» según «ancho», sin quitar ni añadir nada: unidas dan el texto exacto.
    * Corta tras un espacio si lo hay en la línea; si no, donde quepa.
    */
   public static List<String> partir(String t, ToIntFunction<String> ancho, int max) {
      List<String> l = new ArrayList<>();
      int i = 0;
      while (i < t.length()) {
         int j = i + Character.charCount(t.codePointAt(i));
         int espacio = -1;
         while (j < t.length()) {
            int sig = j + Character.charCount(t.codePointAt(j));
            if (ancho.applyAsInt(t.substring(i, sig)) > max) {
               break;
            }
            if (t.charAt(j) == ' ') {
               espacio = sig;
            }
            j = sig;
         }
         if (j < t.length() && espacio > i) {
            j = espacio;
         }
         l.add(t.substring(i, j));
         i = j;
      }
      return l;
   }

   /**
    * chat.preparar (3-dic-2026): el texto que se puede dejar escrito en el chat del juego, o null si no vale. Nunca un
    * comando: nada que empiece por / (tampoco tras espacios, que el chat de Minecraft quita antes de mirar), así que ni
    * /pay ni /p member ni /minecraft:op se pueden dejar preparados. Sin caracteres de control ni de formato.
    */
   public static String textoChat(String t) {
      if (t == null) {
         return null;
      }
      String s = Envio.sanear(t).strip();
      if (s.isEmpty() || s.length() > Envio.MAX_COMANDO || ilegible(s) != null) {
         return null;
      }
      for (int k = 0; k < s.length(); k++) {
         char ch = s.charAt(k);
         if (ch == '/' || ch == '／' || ch == '⁄' || ch == '∕') {
            return null; // empieza por una barra (o algo que lo parece)
         }
         if (!Character.isWhitespace(ch) && !Character.isSpaceChar(ch)) {
            break;
         }
      }
      return s;
   }

   /** Solo pruebas. */
   static synchronized void reiniciar() {
      pendiente = null;
      pantalla = null;
   }
}
