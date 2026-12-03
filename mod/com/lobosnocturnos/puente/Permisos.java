package com.lobosnocturnos.puente;

import java.net.URI;

/**
 * Quién llama al puente. Se mira la URL del marco con java.net.URI (https, host exactamente lobosmon.es,
 * puerto por defecto) y si es el marco principal; de ahí sale el papel. Nada de startsWith.
 *
 *   APP      marco principal de la app nueva (/app/v2/, y /app2/ cuando se mude)        todo lo de la API 2
 *   LECTURA  la app nueva dentro de un iframe                                          capacidades, sesion.yo
 *   NINGUNO  cualquier otra ruta de lobosmon.es (museo, /media/, /entrar, y desde 6.0.0 la app
 *            de 5.16 en /app/ y la wiki vieja en /wiki/)                               nada
 * Un origen que no es lobosmon.es no llega a tener papel (null): se contesta 403 "origen".
 *
 * 6.1.0 (3-dic-2026, 23-chat-sellado.md): el chat sellado vive en https://chat.lobosnocturnos.invalid/chat/ (lo sirve
 * el mod desde el jar; el host no existe en internet).
 *   CHAT     marco principal en el host sellado con ruta /chat/                          chat, clan, reglas, aspecto.leer
 * El host sellado en un iframe o con otra ruta (/aspecto/, /media/…) no tiene papel (NINGUNO).
 */
public final class Permisos {
   public enum Papel { APP, LECTURA, NINGUNO, CHAT }

   public static final String HOST = "lobosmon.es";
   /** Host del chat sellado (TLD .invalid, RFC 2606: nunca resuelve). */
   public static final String HOST_SELLADO = "chat.lobosnocturnos.invalid";
   public static final String ORIGEN_SELLADO = "https://" + HOST_SELLADO;

   /** 3-dic-2026: true si el jar trae el chat sellado (lo pone app.PantallaApp al arrancar). Sin él, todo como 6.0.8. */
   private static volatile boolean chatSellado = true;

   private Permisos() {
   }

   public static void chatSellado(boolean si) {
      chatSellado = si;
   }

   /** true si los susurros se leen solo en el chat sellado (el jar lo trae). */
   public static boolean chatSellado() {
      return chatSellado;
   }

   /** true si la URL es https://lobosmon.es/… (puerto por defecto). */
   public static boolean nuestro(String url) {
      return ruta(url) != null;
   }

   /** Papel del marco, o null si el origen no es lobosmon.es ni el sellado. */
   public static Papel papel(String url, boolean principal) {
      String rs = rutaSellada(url);
      if (rs != null) {
         return principal && rs.startsWith("/chat/") ? Papel.CHAT : Papel.NINGUNO;
      }
      String r = ruta(url);
      if (r == null) {
         return null;
      }
      if (r.startsWith("/app/v2/") || r.equals("/app/v2") || r.startsWith("/app2/")) {
         return principal ? Papel.APP : Papel.LECTURA;
      }
      return Papel.NINGUNO;
   }

   /** true si la URL (o el origen, sin ruta) es del host sellado, por https y puerto por defecto. */
   public static boolean sellado(String url) {
      return rutaSellada(url) != null;
   }

   /** true si es una página del chat sellado (/chat/…): la única que se deja cargar en el marco principal. */
   public static boolean paginaSellada(String url) {
      String r = rutaSellada(url);
      return r != null && r.startsWith("/chat/");
   }

   /**
    * A qué página van los eventos: CHAT si el marco principal está en el chat sellado, APP si está en lobosmon.es
    * (cualquier ruta, como hasta 6.0.8) y null si no es ninguna de las dos.
    */
   public static Papel destino(String url) {
      if (paginaSellada(url)) {
         return Papel.CHAT;
      }
      return papel(url, true) == Papel.APP ? Papel.APP : null; // solo la app (/app/v2/): otras páginas de lobosmon.es no reciben eventos
   }

   /** Ruta normalizada de una URL del host sellado, o null. */
   public static String rutaSellada(String url) {
      return ruta(url, HOST_SELLADO);
   }

   /** Ruta normalizada de una URL nuestra, o null si no es nuestra o no se entiende. */
   static String ruta(String url) {
      return ruta(url, HOST);
   }

   private static String ruta(String url, String host) {
      if (url == null || url.length() > 2048) {
         return null;
      }
      try {
         URI u = new URI(url);
         if (!"https".equals(u.getScheme()) || !host.equals(u.getHost()) || u.getPort() != -1 && u.getPort() != 443
            || u.getRawUserInfo() != null) {
            return null;
         }
         // nada codificado en la ruta: así el mod y el servidor no pueden leerla distinto (%2F, %2E, %5C…)
         String raw = u.getRawPath();
         if (raw != null && (raw.indexOf('%') >= 0 || raw.indexOf('\\') >= 0 || raw.indexOf(';') >= 0
            || raw.contains("/./") || raw.contains("/../") || raw.endsWith("/.") || raw.endsWith("/..")
            || !raw.equals(u.normalize().getRawPath()))) {
            return null;
         }
         String p = u.normalize().getPath();
         if (p == null || p.isEmpty()) {
            return "/";
         }
         return p.contains("..") ? null : p;
      } catch (Exception e) {
         return null;
      }
   }
}
