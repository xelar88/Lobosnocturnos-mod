package com.lobosnocturnos.reglas;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Plantillas de texto «{campo}» (avisos, efectos, legado, rutas): solo sustituir, sin lógica. */
public final class Plantillas {
   private static final Pattern HUECO = Pattern.compile("\\{([a-z]+[0-9]?)\\}");

   private Plantillas() {
   }

   /** Rellena con los campos y {yo}; lo que falta queda vacío. */
   public static String rellenar(String t, Map<String, String> campos, String yo) {
      if (t == null) {
         return null;
      }
      if (t.indexOf('{') < 0) {
         return t;
      }
      Matcher m = HUECO.matcher(t);
      StringBuilder sb = new StringBuilder();
      while (m.find()) {
         String k = m.group(1);
         String v = "yo".equals(k) ? yo : campos == null ? null : campos.get(k);
         m.appendReplacement(sb, Matcher.quoteReplacement(v == null ? "" : v));
      }
      m.appendTail(sb);
      return sb.toString();
   }

   /** null si todos los huecos son campos conocidos (o yo, cerrado, n); si no, el primero que sobra. */
   public static String huecoDesconocido(String t, java.util.Collection<String> campos) {
      if (t == null) {
         return null;
      }
      Matcher m = HUECO.matcher(t);
      while (m.find()) {
         String k = m.group(1);
         if (!campos.contains(k) && !"yo".equals(k) && !"cerrado".equals(k) && !"n".equals(k)) {
            return k;
         }
      }
      String sin = HUECO.matcher(t).replaceAll("");
      return sin.indexOf('{') >= 0 || sin.indexOf('}') >= 0 ? "{" : null;
   }

   /** Recorta a max con «…». */
   public static String recortar(String s, int max) {
      if (s == null) {
         return "";
      }
      return s.length() > max ? s.substring(0, max - 1) + "…" : s;
   }
}
