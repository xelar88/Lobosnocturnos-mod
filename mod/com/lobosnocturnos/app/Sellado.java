package com.lobosnocturnos.app;

import com.lobosnocturnos.puente.Permisos;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Lo que el mod sabe del origen sellado (6.1.0, 3-dic-2026, docs/rediseno/v3/23-chat-sellado.md), sin MCEF ni
 * Minecraft (lo prueba PruebaSellado): qué ruta se pide, qué tipo de archivo es, la CSP y la URL de la página.
 *
 *   /chat/**                     recurso del jar assets/lobosnocturnos/chat/**
 *   /aspecto/**                  paquete de aspecto activo (config/lobosnocturnos-aspecto/…)
 *   /cara/&lt;nick&gt;.png             cara que el mod tenga a mano; si no, /chat/img/cara-defecto.svg
 *   /media/&lt;12 hex&gt;/&lt;archivo&gt;    medio del chat, bajado de https://lobosmon.es/media/…
 * Todo lo demás: 404.
 */
public final class Sellado {
   public static final String ORIGEN = Permisos.ORIGEN_SELLADO;
   public static final String INICIO = ORIGEN + "/chat/index.html";
   public static final String RUTA_DEFECTO = "#/chat/clan";
   /** Cabecera de cada HTML del jar (23-chat-sellado.md). */
   public static final String CSP = "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; "
      + "img-src 'self' data: blob:; media-src 'self' blob:; font-src 'self'; connect-src 'self'; frame-src 'none'; "
      + "object-src 'none'; base-uri 'none'; form-action 'none'";
   /**
    * Lo que no es HTML (hojas, imágenes, medios): si alguien lo abre como documento (un SVG del paquete de aspecto en
    * el marco principal) no corre ningún script.
    */
   public static final String CSP_RECURSO = "default-src 'none'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; "
      + "font-src 'self'; media-src 'self'; sandbox";

   public enum Tipo { CHAT, ASPECTO, CARA, MEDIA }

   /** Ruta pedida: tipo y lo que sigue (ruta del archivo, nick o «id/archivo»). */
   public record Pedido(Tipo tipo, String resto) {
   }

   private static final Pattern SEGMENTO = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9._-]{0,80}");
   private static final Pattern NICK = Pattern.compile("[A-Za-z0-9_]{1,16}");
   private static final Pattern MEDIO = Pattern.compile("[0-9a-f]{12}");
   public static final Set<String> ARCHIVOS_MEDIO = Set.of("mini.webp", "img.webp", "poster.webp", "video.webm", "img.png");
   private static final Pattern RUTA_CHAT = Pattern.compile("#/chat(/[A-Za-z0-9_-]{1,30}){0,4}");
   /** 6.1.1: la vista Funciones también la pinta la página sellada (sus comandos fijos salen sin confirmación). */
   public static final String RUTA_FUNCIONES = "#/funciones";
   private static final Pattern RUTA_FUNCIONES_URL = Pattern.compile("#/funciones(/[A-Za-z0-9_-]{1,30}){0,4}");

   private Sellado() {
   }

   /** URL de la página sellada en esa ruta (#/chat/… o #/funciones…); si la ruta no vale, #/chat/clan. */
   public static String url(String ruta) {
      boolean vale = ruta != null && (RUTA_CHAT.matcher(ruta).matches() && !ruta.equals("#/chat")
         || RUTA_FUNCIONES_URL.matcher(ruta).matches());
      return INICIO + (vale ? ruta : RUTA_DEFECTO);
   }

   /** true si la ruta de la app es del chat (#/chat o #/chat/…): esas se abren en la página sellada. */
   public static boolean rutaChat(String ruta) {
      return ruta != null && (ruta.equals("#/chat") || ruta.startsWith("#/chat/"));
   }

   /** true si la ruta de la app es de Funciones (#/funciones o #/funciones/…). */
   public static boolean rutaFunciones(String ruta) {
      return ruta != null && (ruta.equals(RUTA_FUNCIONES) || ruta.startsWith(RUTA_FUNCIONES + "/"));
   }

   /**
    * ÚNICA decisión de «esta ruta de la app se pinta en la página sellada del jar» (6.1.1): el chat, si el jar trae el
    * chat sellado, y Funciones, si además trae su vista. Cualquier otra ruta es de la app remota.
    */
   public static boolean rutaSellada(String ruta, boolean hayChat, boolean hayFunciones) {
      return hayChat && (rutaChat(ruta) || hayFunciones && rutaFunciones(ruta));
   }

   /** Quién contesta una petición del navegador del mod: el mod (origen sellado), la red (CEF) o nadie (cancelada). */
   public enum Quien { MOD, RED, NADIE }

   /**
    * Quién contesta una petición (lo usa app.Puente; sin CEF, para poder probarlo):
    *   al host sellado: el mod, si la pide la propia página sellada o es la navegación del marco principal; si no, nadie;
    *   desde la página sellada a cualquier otro host: nadie (las navegaciones del marco principal las decide
    *   onBeforeBrowse); data: y blob: no salen a la red;
    *   el resto: la red solo si el destino está en la lista blanca (permitida): lobosmon.es y el WebSocket del worker
    *   del clan. Cualquier otro host se cancela, lo pida quien lo pida (fetch, XHR, imagen, hoja, marco, formulario…).
    * iniciador = origen del documento que pide (CEF: «https://host», «null» o vacío); urlMarco y urlNavegador = lo que
    * CEF dice que enseñan el marco y el navegador.
    *
    * 3-dic-2026: al volver del chat sellado a la app remota, CEF sigue diciendo unos instantes que el marco está en la
    * página sellada (su URL se pone al día en el hilo del juego, que es el de la interfaz de CEF, y las peticiones se
    * deciden en otro). Los primeros recursos de la app remota (hojas, módulos) parecían pedidos «desde el sellado» y
    * se cancelaban: la app no arrancaba y salía «La web del clan no responde». Un recurso (no una navegación) cuyo
    * iniciador es https://lobosmon.es lo pide un documento de lobosmon.es, nunca la página sellada (su iniciador es su
    * propio origen): manda el iniciador y no la URL atrasada del marco.
    */
   public static Quien quien(String url, boolean navegacion, boolean principal, String iniciador, String urlMarco, String urlNavegador) {
      boolean deLaWeb = !navegacion && !Permisos.sellado(iniciador) && Permisos.nuestro(iniciador);
      boolean desdeSellado = Permisos.sellado(iniciador)
         || !deLaWeb && (Permisos.sellado(urlMarco) || principal && Permisos.sellado(urlNavegador) && !navegacion);
      if (Permisos.sellado(url)) {
         return desdeSellado || navegacion && principal ? Quien.MOD : Quien.NADIE;
      }
      if (url != null && (url.startsWith("data:") || url.startsWith("blob:"))) {
         return Quien.RED;
      }
      if (desdeSellado) {
         return navegacion && principal && permitida(url) ? Quien.RED : Quien.NADIE;
      }
      return permitida(url) ? Quien.RED : Quien.NADIE;
   }

   /**
    * Host del worker del clan: la app remota abre contra él su único WebSocket (servidor-medios/app2/js/clan.js,
    * URL_WS = wss://lobos-clan.lobosnocturnos.workers.dev/chat). Solo wss y solo /chat.
    */
   public static final String HOST_WORKER = "lobos-clan.lobosnocturnos.workers.dev";

   /**
    * Lista blanca CERRADA de destinos del navegador del mod (revisión de Diosesmon, 3-dic-2026, punto 5). MCEF arranca
    * CEF con --disable-web-security (lo pone MCEF, no este mod), así que es el jar quien decide adónde llega la página:
    *   https://lobosmon.es/…                                     la app, sus datos, /media/ y /entrar
    *   wss://lobos-clan.lobosnocturnos.workers.dev/chat…         el WebSocket del clan de la app remota
    *   data:, blob:, about:blank y about:srcdoc                  no salen a la red
    * y el host sellado, que contesta el mod (lo decide quien). Nada más: ni http, ni otros puertos, ni subdominios, ni
    * usuario en la URL. Se mira el texto de la URL tal cual la da CEF (ya normalizada), sin java.net.URI: una URL
    * que URI no entienda (| o { en la consulta) no debe colarse ni cancelarse por error.
    */
   public static boolean permitida(String url) {
      if (url == null || url.isEmpty() || url.length() > 8192) {
         return false;
      }
      if (url.startsWith("data:") || url.startsWith("blob:") || url.equals("about:blank") || url.equals("about:srcdoc")) {
         return true;
      }
      String https = hostDe(url, "https://", 443);
      if (https != null) {
         return https.equals(Permisos.HOST) || https.equals(Permisos.HOST_SELLADO);
      }
      String wss = hostDe(url, "wss://", 443);
      if (wss != null && wss.equals(Permisos.HOST)) {
         return true; // el WebSocket del museo es de lobosmon.es
      }
      if (wss != null && wss.equals(HOST_WORKER)) {
         String resto = url.substring(url.indexOf("://") + 3);
         int i = finAutoridad(resto);
         String ruta = resto.substring(i);
         return ruta.equals("/chat") || ruta.startsWith("/chat?");
      }
      return false;
   }

   private static int finAutoridad(String resto) {
      int i = 0;
      while (i < resto.length() && "/?#\\".indexOf(resto.charAt(i)) < 0) {
         i++;
      }
      return i;
   }

   /** Host (en minúsculas) de una URL con ese esquema y el puerto por defecto, o null si no es así o lleva usuario. */
   private static String hostDe(String url, String esquema, int puerto) {
      if (!url.regionMatches(true, 0, esquema, 0, esquema.length())) {
         return null;
      }
      String resto = url.substring(esquema.length());
      String aut = resto.substring(0, finAutoridad(resto));
      if (aut.isEmpty() || aut.indexOf('@') >= 0 || aut.indexOf('%') >= 0) {
         return null;
      }
      int p = aut.lastIndexOf(':');
      if (p >= 0) {
         if (!aut.substring(p + 1).equals(Integer.toString(puerto))) {
            return null;
         }
         aut = aut.substring(0, p);
      }
      return aut.matches("[A-Za-z0-9.-]{1,253}") ? aut.toLowerCase(Locale.ROOT) : null;
   }

   /** Qué se pide en el host sellado, o null (404). */
   public static Pedido pedido(String url) {
      String p = Permisos.rutaSellada(url);
      if (p == null) {
         return null;
      }
      if (p.equals("/chat") || p.equals("/chat/")) {
         return new Pedido(Tipo.CHAT, "index.html");
      }
      if (p.startsWith("/chat/")) {
         String r = limpia(p.substring(6));
         return r == null ? null : new Pedido(Tipo.CHAT, r);
      }
      if (p.startsWith("/aspecto/")) {
         String r = limpia(p.substring(9));
         return r == null ? null : new Pedido(Tipo.ASPECTO, r);
      }
      if (p.startsWith("/cara/") && p.endsWith(".png")) {
         String n = p.substring(6, p.length() - 4);
         return NICK.matcher(n).matches() ? new Pedido(Tipo.CARA, n) : null;
      }
      if (p.startsWith("/media/")) {
         String[] t = p.substring(7).split("/", -1);
         if (t.length == 2 && MEDIO.matcher(t[0]).matches() && ARCHIVOS_MEDIO.contains(t[1])) {
            return new Pedido(Tipo.MEDIA, t[0] + "/" + t[1]);
         }
      }
      return null;
   }

   /** Ruta relativa segura (segmentos [A-Za-z0-9_][A-Za-z0-9._-]*, sin «..», como mucho 12), o null. */
   public static String limpia(String r) {
      if (r == null || r.isEmpty() || r.length() > 300 || r.contains("..") || r.contains("\\")) {
         return null;
      }
      String[] t = r.split("/", -1);
      if (t.length > 12) {
         return null;
      }
      for (String s : t) {
         if (!SEGMENTO.matcher(s).matches()) {
            return null;
         }
      }
      return r;
   }

   /** Tipo MIME por la extensión; null si no se sirve ese tipo. */
   public static String mime(String nombre) {
      int i = nombre == null ? -1 : nombre.lastIndexOf('.');
      if (i < 0) {
         return null;
      }
      return switch (nombre.substring(i + 1).toLowerCase(Locale.ROOT)) {
         case "html" -> "text/html";
         case "js", "mjs" -> "text/javascript";
         case "css" -> "text/css";
         case "json" -> "application/json";
         case "svg" -> "image/svg+xml";
         case "webp" -> "image/webp";
         case "png" -> "image/png";
         case "jpg", "jpeg" -> "image/jpeg";
         case "gif" -> "image/gif";
         case "woff2" -> "font/woff2";
         case "webm" -> "video/webm";
         case "ogg" -> "audio/ogg";
         case "mp3" -> "audio/mpeg";
         case "txt" -> "text/plain";
         default -> null;
      };
   }

   /** true si es texto (se sirve con charset=utf-8). */
   public static boolean texto(String mime) {
      return mime != null && (mime.startsWith("text/") || mime.equals("application/json") || mime.equals("image/svg+xml"));
   }

   /**
    * Tramo pedido con «Range: bytes=a-b» (los vídeos lo piden para buscar), como {inicio, fin} inclusivos dentro de
    * total, o null si no hay cabecera, no se entiende o no cabe (se manda entero).
    */
   public static long[] rango(String cabecera, long total) {
      if (cabecera == null || total <= 0 || !cabecera.startsWith("bytes=") || cabecera.indexOf(',') >= 0) {
         return null;
      }
      String v = cabecera.substring(6).trim();
      int g = v.indexOf('-');
      if (g < 0) {
         return null;
      }
      try {
         long a, b;
         if (g == 0) { // bytes=-N: los N últimos
            long n = Long.parseLong(v.substring(1));
            if (n <= 0) {
               return null;
            }
            a = Math.max(0, total - n);
            b = total - 1;
         } else {
            a = Long.parseLong(v.substring(0, g));
            b = g == v.length() - 1 ? total - 1 : Math.min(total - 1, Long.parseLong(v.substring(g + 1)));
         }
         return a < 0 || a > b || a >= total ? null : new long[]{a, b};
      } catch (NumberFormatException e) {
         return null;
      }
   }
}
