package com.lobosnocturnos.reglas;

import com.lobosnocturnos.chat.Envio;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Comandos de la lista blanca (17-reglas-remotas.md §4.4): plantillas «literal literal {hueco}…», el patrón «clic» y la
 * lista negra DURA del jar, que ningún documento cambia (un documento que la toque se rechaza entero).
 */
public final class Plantilla {
   private static final Set<String> NEGRA = Set.of("pay", "eco", "economy", "money", "trade", "gts", "ah", "auction", "sell",
      "give", "op", "deop", "ban", "kick", "kill", "release", "pokerelease", "pokegive", "delhome", "torresalir");
   private static final Map<String, Set<String>> NEGRA_DOS = Map.of(
      "clan", Set.of("disband", "leave", "kick", "promote", "demote"),
      "party", Set.of("disband", "kick"));
   /**
    * Revisión de Diosesmon (3-dic-2026). Comandos SENSIBLES: conceden permisos (protecciones, rangos), mueven dinero u
    * objetos o destruyen algo. El jar no los manda nunca por cuenta de la web ni de un botón de las reglas, diga lo que
    * diga el documento (su web:true se ignora): solo los teclea el jugador. Se mira la primera palabra del comando ya
    * normalizado (sin barras, sin «espacio:», en minúsculas, con los espacios juntos).
    */
   private static final Set<String> SENSIBLE = Set.of(
      // permisos de una protección o de un terreno
      "p", "p2", "plot", "plots", "plotme", "protect", "protection", "proteccion", "claim", "claims", "unclaim", "abandonclaim",
      "abandonallclaims", "trust", "untrust", "accesstrust", "containertrust", "permissiontrust", "flan", "ftbchunks", "ftbteams",
      "team", "teams", "region", "rg", "land", "lands", "res", "residence", "lock", "unlock", "cprivate", "cmodify", "lwc",
      // permisos y administración
      "op", "deop", "lp", "luckperms", "perm", "perms", "permission", "permissions", "pex", "group", "rank", "ranks", "setrank",
      "whitelist", "sudo", "execute", "gamemode", "gm", "gmc", "gms", "ban", "banip", "tempban", "pardon", "kick", "mute", "stop",
      "reload", "restart", "fill", "setblock",
      // dinero y comercio
      "pay", "money", "eco", "economy", "wallet", "bank", "banco", "coins", "tokens", "token", "shop", "tienda", "buy", "comprar",
      "sell", "sellall", "sellhand", "vender", "ah", "auction", "auctionhouse", "subasta", "gts", "trade", "tradeaccept", "market",
      "mercado", "bid", "pujar", "bet", "apostar", "lottery", "loteria", "casino", "donate", "donar", "gift", "regalar",
      "withdraw", "deposit", "retirar", "depositar", "cheque",
      // destructivo o sin vuelta atrás
      "give", "drop", "clear", "clearinventory", "ci", "kill", "suicide", "release", "releaseall", "pokerelease", "pcrelease",
      "pokesell", "pokegive", "pokegift", "pokedelete", "delhome", "sethome", "delwarp", "setwarp", "disband", "trash",
      "disposal", "basura", "torresalir", "forfeit", "rendirse");
   /** Con estas, solo lo que NO está en su lista es sensible (clan: todo menos «clan chat»). */
   private static final Map<String, Set<String>> SOLO_DOS = Map.of("clan", Set.of("chat"));
   private static final Map<String, Set<String>> SENSIBLE_DOS = Map.of(
      "party", Set.of("disband", "kick", "leave", "promote", "transfer"),
      "grupo", Set.of("disband", "kick", "leave", "promote", "transfer"),
      "home", Set.of("delete", "del", "remove", "set"),
      "homes", Set.of("delete", "del", "remove", "set"),
      "warp", Set.of("delete", "del", "remove", "set"),
      "friend", Set.of("remove", "delete"),
      "pc", Set.of("release", "delete"));
   private static final Pattern LITERAL = Pattern.compile("[a-z0-9_-]{1,24}");
   private static final Pattern HUECO = Pattern.compile("\\{(nick|numero|palabra|texto)\\}");
   private static final Pattern CLIC_OK = Pattern.compile("[a-z0-9_ ()?{}-]{1,120}");

   private Plantilla() {
   }

   /** true si el comando (sin barra) toca la lista negra. */
   public static boolean negra(String comando) {
      if (comando == null) {
         return true;
      }
      String c = comando.trim().toLowerCase(Locale.ROOT);
      if (c.startsWith("/")) {
         c = c.substring(1);
      }
      if (c.contains("@")) {
         return true;
      }
      String[] t = c.split(" +");
      for (String s : t) {
         if (s.contains(":")) {
            return true;
         }
      }
      if (t.length == 0 || NEGRA.contains(t[0])) {
         return true;
      }
      Set<String> dos = NEGRA_DOS.get(t[0]);
      return dos != null && t.length > 1 && dos.contains(t[1]);
   }

   /**
    * Comando como lo entendería el servidor, para compararlo con las listas: sin espacios (de cualquier clase) ni barras
    * delante, en minúsculas, con los espacios juntos y sin el «espacio:» de la primera palabra (minecraft:op → op).
    */
   public static String normal(String comando) {
      if (comando == null) {
         return "";
      }
      StringBuilder sb = new StringBuilder();
      boolean hueco = false;
      for (int k = 0; k < comando.length(); k++) {
         char ch = comando.charAt(k);
         boolean blanco = Character.isWhitespace(ch) || Character.isSpaceChar(ch) || Character.isISOControl(ch)
            || Character.getType(ch) == Character.FORMAT;
         if (blanco || ch == '/' && sb.length() == 0) {
            hueco = sb.length() > 0;
            continue;
         }
         if (hueco) {
            sb.append(' ');
            hueco = false;
         }
         sb.append(ch);
      }
      String c = sb.toString().toLowerCase(Locale.ROOT);
      int fin = c.indexOf(' ');
      String uno = fin < 0 ? c : c.substring(0, fin);
      int dos = uno.lastIndexOf(':');
      if (dos >= 0) {
         c = (uno.substring(dos + 1) + (fin < 0 ? "" : c.substring(fin))).trim();
         while (c.startsWith("/")) {
            c = c.substring(1).trim();
         }
      }
      return c;
   }

   /**
    * true si el comando (con o sin barra) es sensible: permisos, dinero o destructivo. No se manda por la web ni por un
    * botón, ni se deja preparado en el chat. Un comando vacío o que toca la lista negra dura también lo es.
    */
   public static boolean sensible(String comando) {
      String c = normal(comando);
      if (c.isEmpty() || negra(c)) {
         return true;
      }
      String[] t = c.split(" ");
      if (SENSIBLE.contains(t[0])) {
         return true;
      }
      Set<String> solo = SOLO_DOS.get(t[0]);
      if (solo != null) {
         return t.length < 2 || !solo.contains(t[1]);
      }
      Set<String> dos = SENSIBLE_DOS.get(t[0]);
      return dos != null && t.length > 1 && dos.contains(t[1]);
   }

   /** null si la plantilla vale; si no, el motivo. */
   public static String revisar(String p) {
      if (p == null || p.isEmpty() || p.length() > 120 || p.startsWith("/") || !p.equals(p.trim()) || p.contains("  ")) {
         return "plantilla mal formada";
      }
      String[] t = p.split(" ");
      boolean huecos = false;
      for (int k = 0; k < t.length; k++) {
         if (LITERAL.matcher(t[k]).matches()) {
            if (huecos) {
               return "literal después de un hueco";
            }
         } else if (HUECO.matcher(t[k]).matches()) {
            if (k == 0) {
               return "la plantilla tiene que empezar por un literal";
            }
            if ("{texto}".equals(t[k]) && k != t.length - 1) {
               return "{texto} solo al final";
            }
            huecos = true;
         } else {
            return "token «" + t[k] + "» no admitido";
         }
      }
      if (negra(p.replaceAll("\\{[a-z]+\\}", "x"))) {
         return "lista negra";
      }
      return null;
   }

   /** Rellena la plantilla con los campos; IllegalArgumentException(nombre del hueco) si un campo falta o no vale. */
   public static String resolver(String p, Map<String, String> campos) {
      StringBuilder sb = new StringBuilder();
      for (String tok : p.split(" ")) {
         if (sb.length() > 0) {
            sb.append(' ');
         }
         if (tok.startsWith("{")) {
            String tipo = tok.substring(1, tok.length() - 1);
            String v = Tipos.argumento(tipo, campos == null ? null : campos.get(tipo));
            if (v == null) {
               throw new IllegalArgumentException(tipo);
            }
            sb.append(v);
         } else {
            sb.append(tok);
         }
      }
      String r = sb.toString();
      if (r.length() > Envio.MAX_COMANDO || negra(r)) {
         throw new IllegalArgumentException("comando");
      }
      return r;
   }

   /** Patrón «clic» compilado, o IllegalArgumentException con el motivo. «raids accept( {palabra})?». */
   public static Pattern clic(String c) {
      if (c == null || !CLIC_OK.matcher(c).matches()) {
         throw new IllegalArgumentException("clic mal formado");
      }
      StringBuilder re = new StringBuilder();
      boolean abierto = false;
      boolean texto = false;
      for (int k = 0; k < c.length(); k++) {
         char ch = c.charAt(k);
         if (texto) {
            throw new IllegalArgumentException("{texto} solo al final del clic");
         }
         if (ch == '{') {
            int j = c.indexOf('}', k);
            String h = j < 0 ? "" : c.substring(k, j + 1);
            switch (h) {
               case "{nick}" -> re.append("[A-Za-z0-9_]{2,16}");
               case "{numero}" -> re.append("[0-9]{1,6}");
               case "{palabra}" -> re.append("[A-Za-z0-9_.'-]{1,30}");
               case "{texto}" -> {
                  re.append(".{1,200}");
                  texto = true;
               }
               default -> throw new IllegalArgumentException("hueco del clic");
            }
            k = j;
         } else if (ch == '(') {
            if (abierto) {
               throw new IllegalArgumentException("paréntesis anidados en el clic");
            }
            abierto = true;
            re.append("(?:");
         } else if (ch == ')') {
            if (!abierto || k + 1 >= c.length() || c.charAt(k + 1) != '?') {
               throw new IllegalArgumentException("en el clic, ) va con ?");
            }
            abierto = false;
            re.append(")?");
            k++;
         } else if (ch == '?' || ch == '}') {
            throw new IllegalArgumentException("clic mal formado");
         } else {
            re.append(ch);
         }
      }
      if (abierto || !LITERAL.matcher(c.split("[ (]")[0]).matches() || negra(c.replaceAll("[(){}?]", " ").trim())) {
         throw new IllegalArgumentException("clic no admitido");
      }
      return Pattern.compile(re.toString());
   }

   /** El comando del clic del servidor si encaja ENTERO con el patrón y no toca la lista negra; si no, null. */
   public static String usarClic(Pattern p, String clic) {
      if (p == null || clic == null) {
         return null;
      }
      String c = clic.startsWith("/") ? clic.substring(1) : clic;
      if (c.isEmpty() || c.length() > Envio.MAX_COMANDO || !c.equals(Envio.sanear(c)) || negra(c)) {
         return null;
      }
      return p.matcher(c).matches() ? c : null;
   }
}
