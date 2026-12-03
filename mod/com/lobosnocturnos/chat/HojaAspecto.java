package com.lobosnocturnos.chat;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Revisión de una hoja del paquete de aspecto (6.1.0, 3-dic-2026, 23-chat-sellado.md), sin red ni Minecraft (lo prueba
 * PruebaAspecto). La hoja entera se rechaza si trae @import, expression(, javascript:, behavior:, -moz-binding o una
 * función que cargue imágenes sin url() (image-set, image, cross-fade, element, src). Cada url(...) tiene que ser
 * data:image/… o una ruta relativa que, resuelta dentro de app2/, caiga en temas/ arte/ marca/ img/ iconos/ fuentes/
 * con extensión webp png jpg svg woff2; se reescribe a /aspecto/&lt;ruta&gt; y se apunta para bajarla. Cualquier otra,
 * fuera la hoja. Los escapes de CSS (\40import, u\72l() se deshacen antes de mirar: no cuelan.
 */
public final class HojaAspecto {
   public static final Pattern HOJA = Pattern.compile("css/[a-z0-9-]{1,40}(/[a-z0-9-]{1,40})?\\.css|temas/[a-z0-9-]{1,40}/tema\\.css");
   public static final Pattern ATRIBUTO = Pattern.compile("data-[a-z0-9-]{1,40}");
   public static final Pattern VALOR = Pattern.compile("[A-Za-z0-9 _.,#%-]{0,60}");
   public static final Pattern TEMA = Pattern.compile("[a-z0-9-]{0,40}");
   public static final Set<String> CARPETAS = Set.of("temas", "arte", "marca", "img", "iconos", "fuentes");
   public static final Set<String> EXTENSIONES = Set.of("webp", "png", "jpg", "svg", "woff2");
   public static final int MAX_HOJA = 1024 * 1024;
   // 3-dic-2026: también @layer (sellado-final.css va en @layer sellado: una capa ajena la anularía)
   private static final String[] PROHIBIDO = {"@import", "@layer", "expression(", "javascript:", "-moz-binding"};
   // behavior (IE) solo como propiedad suelta: scroll-behavior y overscroll-behavior son CSS normal (prueba en juego, 3-dic-2026)
   private static final Pattern BEHAVIOR = Pattern.compile("(?<![a-z0-9_-])behavior\\s*:");
   private static final Pattern FUNCION_IMAGEN = Pattern.compile(
      "(?<![a-z0-9_-])(?:-webkit-|-moz-)?(?:image-set|image|cross-fade|element|src)\\s*\\(");
   private static final Pattern URL = Pattern.compile("(?i)url\\(\\s*(?:\"([^\"\\\\]*)\"|'([^'\\\\]*)'|([^)\"'\\s\\\\]*))\\s*\\)");
   private static final Pattern URL_ABRE = Pattern.compile("(?i)url\\(");
   private static final Pattern DATA = Pattern.compile("data:image/(?:png|jpeg|webp|gif|svg\\+xml)[;,][^\"'()\\s]*");
   private static final Pattern ANCLA = Pattern.compile("#[A-Za-z0-9_-]{1,40}");
   private static final Pattern SEGMENTO = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9._-]{0,80}");

   /** Hoja revisada: el CSS ya reescrito y las rutas (dentro de app2/) que hay que bajar. */
   public record Resultado(String css, List<String> recursos) {
   }

   private HojaAspecto() {
   }

   /** Revisa la hoja que vive en ruta (css/x.css o temas/id/tema.css). IllegalArgumentException con el motivo si no vale. */
   public static Resultado revisar(String ruta, String css) {
      if (ruta == null || !HOJA.matcher(ruta).matches()) {
         throw new IllegalArgumentException("ruta de hoja");
      }
      if (css == null || css.length() > MAX_HOJA) {
         throw new IllegalArgumentException("tamaño");
      }
      // 3-dic-2026: lo que se revisa es exactamente lo que se sirve (t, sin comentarios), y t se parte como lo parte el
      // navegador (sinComentarios rechaza lo que no sabría partir igual). Los comentarios no se sirven.
      String t = sinComentarios(css);
      String claro = desescapar(t).toLowerCase(Locale.ROOT);
      for (String p : PROHIBIDO) {
         if (claro.contains(p)) {
            throw new IllegalArgumentException("prohibido: " + p);
         }
      }
      if (BEHAVIOR.matcher(claro).find()) {
         throw new IllegalArgumentException("prohibido: behavior:");
      }
      if (FUNCION_IMAGEN.matcher(claro).find()) {
         throw new IllegalArgumentException("función de imagen sin url()");
      }
      int abiertas = contar(URL_ABRE, t);
      if (abiertas != contar(URL_ABRE, desescapar(t))) {
         throw new IllegalArgumentException("url() escrito con escapes");
      }
      String base = ruta.substring(0, ruta.lastIndexOf('/') + 1);
      Set<String> recursos = new LinkedHashSet<>();
      StringBuilder sb = new StringBuilder(t.length() + 64);
      Matcher m = URL.matcher(t);
      int hechas = 0, desde = 0;
      while (m.find()) {
         String v = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3);
         String nueva;
         if (DATA.matcher(v).matches()) {
            if (v.length() > 65536) {
               throw new IllegalArgumentException("data: demasiado grande");
            }
            nueva = v;
         } else if (ANCLA.matcher(v).matches()) {
            nueva = v; // filter: url(#id) apunta al propio documento: no pide nada
         } else {
            String r = resolver(base, v);
            if (r == null) {
               throw new IllegalArgumentException("url no permitida: " + (v.length() > 60 ? v.substring(0, 60) : v));
            }
            recursos.add(r);
            nueva = "/aspecto/" + r;
         }
         sb.append(t, desde, m.start()).append("url(\"").append(nueva).append("\")");
         desde = m.end();
         hechas++;
      }
      sb.append(t, desde, t.length());
      if (hechas != abiertas) {
         throw new IllegalArgumentException("url() que no se entiende");
      }
      return new Resultado(sb.toString(), new ArrayList<>(recursos));
   }

   /** Ruta relativa resuelta dentro de app2/ (base = carpeta de la hoja), o null si sale o no es de las permitidas. */
   public static String resolver(String base, String rel) {
      if (rel == null || rel.isEmpty() || rel.length() > 200 || rel.startsWith("/") || rel.indexOf(':') >= 0
         || rel.indexOf('?') >= 0 || rel.indexOf('#') >= 0 || rel.indexOf('%') >= 0 || rel.indexOf('\\') >= 0) {
         return null;
      }
      List<String> partes = new ArrayList<>();
      for (String s : (base + rel).split("/", -1)) {
         if (s.equals(".")) {
            continue;
         }
         if (s.equals("..")) {
            if (partes.isEmpty()) {
               return null; // por encima de app2/
            }
            partes.remove(partes.size() - 1);
            continue;
         }
         if (!SEGMENTO.matcher(s).matches()) {
            return null;
         }
         partes.add(s);
      }
      if (partes.size() < 2 || !CARPETAS.contains(partes.get(0))) {
         return null;
      }
      String nombre = partes.get(partes.size() - 1);
      int i = nombre.lastIndexOf('.');
      if (i < 0 || !EXTENSIONES.contains(nombre.substring(i + 1))) {
         return null;
      }
      return String.join("/", partes);
   }

   /**
    * Quita los comentarios /* … *&#47; sin tocar lo que va entre comillas. 3-dic-2026: en CSS un salto de línea sin
    * escapar corta la cadena (bad-string) y aquí seguiría dentro de ella: la hoja con uno se rechaza, igual que una
    * cadena o un comentario sin cerrar.
    */
   static String sinComentarios(String s) {
      StringBuilder b = new StringBuilder(s.length());
      int n = s.length();
      char comilla = 0;
      for (int i = 0; i < n; i++) {
         char c = s.charAt(i);
         if (comilla != 0) {
            if (c == '\n' || c == '\r' || c == '\f') {
               throw new IllegalArgumentException("salto de línea dentro de una cadena");
            }
            b.append(c);
            if (c == '\\' && i + 1 < n) {
               b.append(s.charAt(++i));
            } else if (c == comilla) {
               comilla = 0;
            }
         } else if (c == '\\' && i + 1 < n) {
            b.append(c).append(s.charAt(++i)); // \" fuera de una cadena no abre cadena (escape de identificador)
         } else if (urlSinComillas(s, i)) {
            // url(x) sin comillas: en CSS es un solo token hasta «)», sin comentarios ni cadenas dentro
            int fin = s.indexOf(')', i + 4);
            if (fin < 0) {
               throw new IllegalArgumentException("url() sin cerrar");
            }
            String dentro = s.substring(i + 4, fin);
            for (int k = 0; k < dentro.length(); k++) {
               char x = dentro.charAt(k);
               if (x == '"' || x == '\'' || x == '(' || x == '\\' || x == '\n' || x == '\r' || x == '\f') {
                  throw new IllegalArgumentException("url() mal formado");
               }
            }
            b.append(s, i, fin + 1);
            i = fin;
         } else if (c == '"' || c == '\'') {
            comilla = c;
            b.append(c);
         } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
            int fin = s.indexOf("*/", i + 2);
            if (fin < 0) {
               throw new IllegalArgumentException("comentario sin cerrar");
            }
            i = fin + 1;
            b.append(' ');
         } else {
            b.append(c);
         }
      }
      if (comilla != 0) {
         throw new IllegalArgumentException("cadena sin cerrar");
      }
      return b.toString();
   }

   /** true si en i empieza «url(» (sin letra delante) y lo primero que no es espacio dentro no es una comilla. */
   private static boolean urlSinComillas(String s, int i) {
      if (!s.regionMatches(true, i, "url(", 0, 4) || i > 0 && (Character.isLetterOrDigit(s.charAt(i - 1)) || s.charAt(i - 1) == '-'
         || s.charAt(i - 1) == '_')) {
         return false;
      }
      int j = i + 4;
      while (j < s.length() && Character.isWhitespace(s.charAt(j))) {
         j++;
      }
      return j < s.length() && s.charAt(j) != '"' && s.charAt(j) != '\'';
   }

   /** Deshace los escapes de CSS (\HHHHHH y \x) para mirar lo que de verdad pone. */
   static String desescapar(String s) {
      if (s.indexOf('\\') < 0) {
         return s;
      }
      StringBuilder b = new StringBuilder(s.length());
      int n = s.length();
      for (int i = 0; i < n; i++) {
         char c = s.charAt(i);
         if (c != '\\' || i + 1 >= n) {
            b.append(c);
            continue;
         }
         int j = i + 1, k = 0, v = 0;
         while (j < n && k < 6 && Character.digit(s.charAt(j), 16) >= 0) {
            v = v * 16 + Character.digit(s.charAt(j), 16);
            j++;
            k++;
         }
         if (k > 0) {
            b.appendCodePoint(v == 0 || v > 0x10FFFF || v >= 0xD800 && v <= 0xDFFF ? 0xFFFD : v);
            if (j < n && Character.isWhitespace(s.charAt(j))) {
               j++;
            }
            i = j - 1;
         } else {
            char x = s.charAt(i + 1);
            if (x != '\n') {
               b.append(x);
            }
            i++;
         }
      }
      return b.toString();
   }

   private static int contar(Pattern p, String s) {
      Matcher m = p.matcher(s);
      int k = 0;
      while (m.find()) {
         k++;
      }
      return k;
   }
}
