package com.lobosnocturnos.reglas;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Susurros reconocidos por el jar (3-dic-2026, 23-chat-sellado.md): los formatos de serie del servidor para un susurro
 * entrante y saliente, fijos aquí y no en el documento de reglas. Una línea que encaja queda marcada ANTES de pasar
 * por las reglas remotas, y todo lo que salga de ella (eventos, botones, rutas, guardado) va solo al chat sellado; ni
 * un documento firmado que la ponga en otra categoría lo cambia. Sin Minecraft: lo prueba PruebaSellado.
 */
public final class Susurro {
   /** Los mismos que susurro.entra y susurro.sale de reglas-serie.json (29-nov-2026). */
   static final Pattern ENTRA = Pattern.compile(
      "^Recibido de (?:\\[[^\\]]{1,24}\\] ?)*(?<nick>[A-Za-z0-9_]{2,16}) ?[»>›→➜⟶⇒►▶:] ?(?<texto>.{1,256})$", Pattern.CASE_INSENSITIVE);
   static final Pattern SALE = Pattern.compile(
      "^Enviado a (?:\\[[^\\]]{1,24}\\] ?)*(?<nick>[A-Za-z0-9_]{2,16}) ?[»>›→➜⟶⇒►▶:] ?(?<texto>.{1,256})$", Pattern.CASE_INSENSITIVE);
   public static final String CATEGORIA = "susurros";

   /** Lo que el jar ha leído de la línea: con quién (null si no se sabe), el texto y si lo mandaste tú. */
   public record Linea(String nick, String texto, boolean propio) {
   }

   private Susurro() {
   }

   /** Cuando el resto no encaja: el primer nick (con «.» de Bedrock o sin él) seguido de la flecha o los dos puntos. */
   private static final Pattern NICK_SUELTO = Pattern.compile("(?:^|[\\]\\s])\\.?([A-Za-z0-9_]{2,16}) ?[»>›→➜⟶⇒►▶:]");

   /**
    * La línea (ya limpia) como susurro, o null si no lo es. Falla cerrado (re-revisión, 3-dic-2026): toda línea que
    * EMPIECE por «Recibido de» o «Enviado a» es un susurro aunque el resto no encaje (rangos raros, nick de Bedrock…);
    * el nick, si no se reconoce, queda null (no se guarda en ninguna conversación ni sale a la app remota).
    */
   public static Linea de(String linea) {
      if (linea == null) {
         return null;
      }
      linea = linea.strip();
      Matcher m = ENTRA.matcher(linea);
      if (m.matches()) {
         return new Linea(m.group("nick"), m.group("texto"), false);
      }
      m = SALE.matcher(linea);
      if (m.matches()) {
         return new Linea(m.group("nick"), m.group("texto"), true);
      }
      String min = linea.toLowerCase(java.util.Locale.ROOT);
      boolean entra = min.startsWith("recibido de"), sale = min.startsWith("enviado a");
      if (!entra && !sale) {
         return null;
      }
      Matcher n = NICK_SUELTO.matcher(linea.substring(entra ? 11 : 9).strip());
      return new Linea(n.find() ? n.group(1) : null, linea, sale);
   }

   /** Susurro de chat firmado (msg_command_incoming/outgoing de vanilla): marcado por su tipo, no por el texto. */
   public static Linea porTipo(String linea, String nick, boolean propio) {
      String k = nick != null && nick.matches("\\.?[A-Za-z0-9_]{2,16}") ? nick.replaceFirst("^\\.", "") : null;
      return new Linea(k, linea == null ? "" : linea, propio);
   }
}
