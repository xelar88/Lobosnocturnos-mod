package com.lobosnocturnos.chat;

import java.util.regex.Pattern;
import net.minecraft.class_310;

/**
 * Motor de envío de los canales del servidor, sin pantalla: arma los comandos de DiosesMon con plantillas
 * fijas (msg, clan chat, tpa, tpaccept, tpcancel) y los manda como si el jugador los tecleara. Lo usa el puente
 * (chat.enviar, chat.tp). Quien llama solo aporta nick y texto; el comando lo arma esto.
 */
public final class Envio {
   public static final int MAX_COMANDO = 256; // lo que acepta el servidor (sin la barra)
   private static final Pattern NICK = Pattern.compile("[A-Za-z0-9_]{2,16}");
   private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}\\u00a7\\u2028\\u2029\\u200b-\\u200f\\u202a-\\u202e\\u2066-\\u2069]");

   private Envio() {
   }

   public static boolean nickValido(String n) {
      return n != null && NICK.matcher(n).matches();
   }

   /** Texto sin caracteres de control, sin § ni marcas de dirección, con los espacios de los extremos fuera. */
   public static String sanear(String t) {
      return t == null ? "" : CONTROL.matcher(t).replaceAll(" ").trim();
   }

   /** Sitio que queda para el texto tras el prefijo del comando. */
   public static int maxTexto(String prefijo) {
      return MAX_COMANDO - prefijo.length();
   }

   /** "msg <nick> <texto>". IllegalArgumentException con el motivo si algo no vale. */
   public static String susurro(String nick, String texto) {
      if (!nickValido(nick)) {
         throw new IllegalArgumentException("nick");
      }
      return conTexto("msg " + nick + " ", texto);
   }

   /** "clan chat <texto>": el canal de alianza del servidor (el chat del clan va por el worker). */
   public static String alianza(String texto) {
      return conTexto("clan chat ", texto);
   }

   public static String pedirTp(String nick) {
      if (!nickValido(nick)) {
         throw new IllegalArgumentException("nick");
      }
      return "tpa " + nick;
   }

   public static String aceptarTp(String nick) {
      if (!nickValido(nick)) {
         throw new IllegalArgumentException("nick");
      }
      return "tpaccept " + nick;
   }

   /**
    * Rechaza la petición entrante de nick: «tpcancel <nick>», el comando que ofrece la propia línea del servidor
    * («Usa /tpaccept o /tpcancel»). Sin comprobar en el juego si admite el nick (16-fallos-juego.md, F4).
    */
   public static String rechazarTp(String nick) {
      if (!nickValido(nick)) {
         throw new IllegalArgumentException("nick");
      }
      return "tpcancel " + nick;
   }

   /** Cancela tu petición saliente: «tpcancel» a secas (en los logs, «Solicitud cancelada.» tras una enviada). */
   public static String cancelarTp() {
      return "tpcancel";
   }

   private static String conTexto(String prefijo, String texto) {
      String t = sanear(texto);
      if (t.isEmpty()) {
         throw new IllegalArgumentException("texto vacío");
      }
      if (t.startsWith("/")) {
         throw new IllegalArgumentException("el texto no puede empezar por /");
      }
      if (t.length() > maxTexto(prefijo)) {
         throw new IllegalArgumentException("texto demasiado largo (máximo " + maxTexto(prefijo) + ")");
      }
      return prefijo + t;
   }

   /** Manda un comando (sin barra) como si el jugador lo tecleara. false si no hay jugador o conexión. */
   public static boolean comando(String c) {
      class_310 mc = class_310.method_1551();
      if (c == null || c.isEmpty() || c.length() > MAX_COMANDO || mc.field_1724 == null || mc.field_1724.field_3944 == null) {
         return false;
      }
      mc.field_1724.field_3944.method_45730(c); // CommandExecutionC2SPacket -> /clan chat, /msg, /tpa...
      return true;
   }
}
