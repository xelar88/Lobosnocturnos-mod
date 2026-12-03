package com.lobosnocturnos.reglas;

import com.lobosnocturnos.chat.Envio;
import com.lobosnocturnos.chat.Rangos;
import com.lobosnocturnos.nucleo.Rutas;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Tipos de campo (cerrados, en el jar; 17-reglas-remotas.md §4.6). El nombre del grupo decide el tipo (nick, nick2…).
 * Un campo que no valida hace que la línea no encaje con esa regla.
 */
public final class Tipos {
   private static final Pattern NUMERO = Pattern.compile("[0-9]{1,6}");
   private static final Pattern PALABRA = Pattern.compile("[A-Za-z0-9 _.'-]{1,30}");
   private static final Pattern NOMBRE = Pattern.compile("[a-z]+[0-9]?");

   private Tipos() {
   }

   /** Tipo de un grupo por su nombre, o null si no es un tipo conocido. */
   public static String tipo(String grupo) {
      if (grupo == null || !NOMBRE.matcher(grupo).matches()) {
         return null;
      }
      String t = grupo.replaceAll("[0-9]$", "");
      return switch (t) {
         case "nick", "texto", "numero", "palabra", "rango", "clan" -> t;
         default -> null;
      };
   }

   /**
    * Valor ya validado y normalizado, o null si no vale. Un grupo opcional que no ha participado (v null) da "" en
    * todos los tipos.
    */
   public static String validar(String tipo, String v) {
      if (v == null) {
         return "";
      }
      switch (tipo) {
         case "nick":
            return Envio.nickValido(v) ? v : null;
         case "texto": {
            String s = Envio.sanear(v);
            return s.isEmpty() || s.length() > 256 || s.startsWith("/") ? null : s;
         }
         case "numero":
            return NUMERO.matcher(v).matches() ? v : null;
         case "palabra":
            return PALABRA.matcher(v).matches() && !v.startsWith(" ") && !v.endsWith(" ") ? v : null;
         case "rango": {
            String r = Rangos.desde(v);
            return r == null ? "" : r;
         }
         case "clan": {
            String s = v.trim();
            if (s.isEmpty() || Rangos.esRango(s) || s.replace(" ", "").toLowerCase(Locale.ROOT).equals(Rutas.ID)) {
               return "";
            }
            return Envio.sanear(s);
         }
         default:
            return null;
      }
   }

   /** Para un hueco de comando: como validar, pero sin vacíos y sin espacios salvo en texto. */
   public static String argumento(String tipo, String v) {
      if (v == null || v.isEmpty()) {
         return null;
      }
      String r = validar(tipo, v);
      if (r == null || r.isEmpty() || ("palabra".equals(tipo) && r.contains(" "))) {
         return null;
      }
      return r;
   }
}
