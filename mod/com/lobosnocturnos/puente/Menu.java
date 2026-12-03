package com.lobosnocturnos.puente;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Las pestañas de la barra lateral del receptor (6.0.0). La lista NO va en el jar: la da el worker del clan
 * (GET /menu, docs/rediseno/v3/13-mod-receptor.md) con id, nombre, objeto de Minecraft de icono, ruta o acción,
 * orden y grupo (arriba = secciones, abajo = útiles). El mod la guarda en caché para arrancar sin red. Lo que
 * cambia a cada rato (contadores de no leídos y avisos, el saldo, el lado izquierdo o derecho del Taller) lo
 * manda la web por el puente con la operación "barra" y se junta aquí con la lista.
 * Aquí solo se valida (sin Minecraft, lo prueba PruebaPuente) y se pasa a/desde JSON para la caché.
 *
 * Acciones nativas (las hace el mod sin preguntar a la web): ajustes, cerrar, afk. Cualquier otra acción o ruta
 * se manda a la web con el evento "ir".
 */
public final class Menu {
   public static final int MAX_SECCIONES = 12, MAX_UTILES = 10;
   public static final Set<String> NATIVAS = Set.of("ajustes", "cerrar", "afk");
   private static final Pattern ID = Pattern.compile("[a-z0-9-]{1,20}");
   private static final Pattern ICONO = Pattern.compile("[a-z0-9_.-]{1,32}:[a-z0-9_./-]{1,64}");
   private static final Pattern RUTA = Pattern.compile("#/[a-z0-9_-]{1,30}(/[a-z0-9_-]{1,30}){0,4}");
   private static final Pattern ACCION = Pattern.compile("[a-z]{1,16}");
   private static final Pattern VALOR = Pattern.compile("[0-9.,kKmM+ —-]{1,12}");

   /** Una entrada de la barra (sección o útil). ruta y accion: al menos una; valor: texto corto (saldo). */
   public record Entrada(String id, String nombre, String icono, String respaldo, String ruta, String accion,
                         int orden, int contador, String valor) {
      public boolean nativa() {
         return this.accion != null && NATIVAS.contains(this.accion);
      }

      Entrada con(Cifra c) {
         return c == null ? this : new Entrada(this.id, this.nombre, this.icono, this.respaldo, this.ruta, this.accion, this.orden,
            c.contador() >= 0 ? c.contador() : this.contador, c.valor() != null ? c.valor() : this.valor);
      }
   }

   /** La lista del worker: versión y pestañas ya repartidas en secciones (arriba) y útiles (abajo), por orden. */
   public record Lista(long version, List<Entrada> secciones, List<Entrada> utiles) {
   }

   /** Lo que la web dice de una pestaña: contador (-1 = no lo dice) y valor (null = no lo dice). */
   public record Cifra(int contador, String valor) {
   }

   /** Lo que pinta la pantalla. lado: "izq" o "der". */
   public record Datos(String lado, List<Entrada> secciones, List<Entrada> utiles) {
      public boolean derecha() {
         return "der".equals(this.lado);
      }
   }

   /**
    * Último recurso, solo si no hay ni lista del worker ni caché (primera vez sin red o worker sin /menu): lo
    * mínimo para no quedarse sin barra. Ajustes y Cerrar los añade la pantalla. Nunca se guarda en la caché.
    */
   public static final Lista MINIMA = new Lista(0L,
      List.of(new Entrada("inicio", "Inicio", "minecraft:campfire", null, "#/inicio", null, 1, 0, null),
         new Entrada("wiki", "Wiki", "minecraft:book", null, "#/wiki", null, 2, 0, null)),
      List.of());

   private Menu() {
   }

   // ---------------------------------------------------------------- la lista del worker

   /** {version, pestanas:[{id, nombre, icono, respaldo?, ruta?, accion?, orden?, grupo, contador?}]}. ErrorPuente "args" si algo no vale. */
   public static Lista desdeWorker(JsonObject o) {
      if (o == null) {
         throw ErrorPuente.args("lista");
      }
      long version = Sobre.entero(o, "version", 0L);
      if (version < 0) {
         throw ErrorPuente.args("version");
      }
      JsonElement e = o.get("pestanas");
      if (e == null || !e.isJsonArray() || e.getAsJsonArray().size() > MAX_SECCIONES + MAX_UTILES) {
         throw ErrorPuente.args("pestanas: lista de " + (MAX_SECCIONES + MAX_UTILES) + " como mucho");
      }
      List<Entrada> arriba = new ArrayList<>(), abajo = new ArrayList<>();
      Set<String> ids = new HashSet<>();
      JsonArray l = e.getAsJsonArray();
      for (int i = 0; i < l.size(); i++) {
         String donde = "pestanas[" + i + "]";
         if (!l.get(i).isJsonObject()) {
            throw ErrorPuente.args(donde);
         }
         JsonObject p = l.get(i).getAsJsonObject();
         Entrada en = entrada(p, donde, i);
         if (!ids.add(en.id)) {
            throw ErrorPuente.args(donde + ".id repetido");
         }
         String grupo = Sobre.texto(p, "grupo");
         if (grupo == null || "arriba".equals(grupo)) {
            arriba.add(en);
         } else if ("abajo".equals(grupo)) {
            abajo.add(en);
         } else {
            throw ErrorPuente.args(donde + ".grupo");
         }
      }
      if (arriba.size() > MAX_SECCIONES || abajo.size() > MAX_UTILES) {
         throw ErrorPuente.args("pestanas: " + MAX_SECCIONES + " arriba y " + MAX_UTILES + " abajo como mucho");
      }
      arriba.sort(Comparator.comparingInt(Entrada::orden));
      abajo.sort(Comparator.comparingInt(Entrada::orden));
      return new Lista(version, List.copyOf(arriba), List.copyOf(abajo));
   }

   private static Entrada entrada(JsonObject o, String donde, int pos) {
      String id = Sobre.texto(o, "id");
      if (id == null || !ID.matcher(id).matches()) {
         throw ErrorPuente.args(donde + ".id");
      }
      String nombre = limpio(Sobre.texto(o, "nombre"));
      if (nombre == null || nombre.isEmpty() || nombre.length() > 24) {
         throw ErrorPuente.args(donde + ".nombre");
      }
      String icono = Sobre.texto(o, "icono");
      if (icono == null || !ICONO.matcher(icono).matches()) {
         throw ErrorPuente.args(donde + ".icono");
      }
      String respaldo = Sobre.texto(o, "respaldo");
      if (respaldo != null && !ICONO.matcher(respaldo).matches()) {
         throw ErrorPuente.args(donde + ".respaldo");
      }
      String ruta = Sobre.texto(o, "ruta");
      if (ruta != null && !RUTA.matcher(ruta).matches()) {
         throw ErrorPuente.args(donde + ".ruta");
      }
      String accion = Sobre.texto(o, "accion");
      if (accion != null && !ACCION.matcher(accion).matches()) {
         throw ErrorPuente.args(donde + ".accion");
      }
      if (ruta == null && accion == null) {
         throw ErrorPuente.args(donde + ": ruta o accion");
      }
      long orden = Sobre.entero(o, "orden", pos);
      long contador = Sobre.entero(o, "contador", 0L);
      if (contador < 0 || contador > 99_999) {
         throw ErrorPuente.args(donde + ".contador");
      }
      return new Entrada(id, nombre, icono, respaldo, ruta, accion, (int) Math.max(-1000, Math.min(1000, orden)), (int) contador, null);
   }

   /** Sin caracteres de control, «§» ni marcas de dirección; espacios recortados. */
   static String limpio(String s) {
      if (s == null) {
         return null;
      }
      return s.replaceAll("[\\p{Cntrl}§\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]", "").trim();
   }

   // ---------------------------------------------------------------- lo que manda la web (operación "barra")

   /** lado: "der" o, cualquier otra cosa, "izq"; null si la web no lo dice. */
   public static String lado(JsonObject a) {
      String l = Sobre.texto(a, "lado");
      return l == null ? null : "der".equals(l) ? "der" : "izq";
   }

   /** cifras: {"&lt;id&gt;": {contador?: 0-99999, valor?: "1.250"}}; como mucho una por pestaña posible. */
   public static Map<String, Cifra> cifras(JsonObject a) {
      Map<String, Cifra> r = new HashMap<>();
      JsonElement e = a.get("cifras");
      if (e == null || e.isJsonNull()) {
         return r;
      }
      if (!e.isJsonObject() || e.getAsJsonObject().size() > MAX_SECCIONES + MAX_UTILES) {
         throw ErrorPuente.args("cifras");
      }
      for (Map.Entry<String, JsonElement> c : e.getAsJsonObject().entrySet()) {
         String donde = "cifras." + c.getKey();
         if (!ID.matcher(c.getKey()).matches() || !c.getValue().isJsonObject()) {
            throw ErrorPuente.args(donde);
         }
         JsonObject o = c.getValue().getAsJsonObject();
         long n = o.has("contador") ? Sobre.entero(o, "contador", -2L) : -1L;
         if (n < -1 || n > 99_999) {
            throw ErrorPuente.args(donde + ".contador");
         }
         String v = Sobre.texto(o, "valor");
         if (v != null && !VALOR.matcher(v).matches()) {
            throw ErrorPuente.args(donde + ".valor");
         }
         r.put(c.getKey(), new Cifra((int) n, v));
      }
      return r;
   }

   /** La barra que se pinta: la lista del worker con las cifras de la web encima. Sin lista, vacía. */
   public static Datos juntar(Lista l, String lado, Map<String, Cifra> cifras) {
      String ld = "der".equals(lado) ? "der" : "izq";
      if (l == null) {
         return new Datos(ld, List.of(), List.of());
      }
      Map<String, Cifra> c = cifras == null ? Map.of() : cifras;
      return new Datos(ld, l.secciones.stream().map(x -> x.con(c.get(x.id))).toList(),
         l.utiles.stream().map(x -> x.con(c.get(x.id))).toList());
   }

   // ---------------------------------------------------------------- caché (config/lobosnocturnos-menu.json)

   /** A JSON con la forma del worker y el lado (sin contadores: caducan). */
   public static JsonObject aJson(Lista l, String lado) {
      JsonObject r = new JsonObject();
      r.addProperty("version", l.version);
      r.addProperty("lado", "der".equals(lado) ? "der" : "izq");
      JsonArray a = new JsonArray();
      for (Entrada e : l.secciones) {
         a.add(aJson(e, "arriba"));
      }
      for (Entrada e : l.utiles) {
         a.add(aJson(e, "abajo"));
      }
      r.add("pestanas", a);
      return r;
   }

   private static JsonObject aJson(Entrada e, String grupo) {
      JsonObject o = new JsonObject();
      o.addProperty("id", e.id);
      o.addProperty("nombre", e.nombre);
      o.addProperty("icono", e.icono);
      if (e.respaldo != null) {
         o.addProperty("respaldo", e.respaldo);
      }
      if (e.ruta != null) {
         o.addProperty("ruta", e.ruta);
      }
      if (e.accion != null) {
         o.addProperty("accion", e.accion);
      }
      o.addProperty("orden", e.orden);
      o.addProperty("grupo", grupo);
      return o;
   }

   /**
    * De la caché: la forma de 6.0.0 ({version, lado, pestanas}) o la de 5.17.0 ({lado, secciones, utiles}, la que
    * mandaba la web). Si algo no vale (archivo tocado a mano), null y se ignora.
    */
   public static Lista desdeCache(JsonObject o) {
      if (o == null) {
         return null;
      }
      try {
         if (o.has("pestanas")) {
            return desdeWorker(o);
         }
         JsonArray p = new JsonArray();
         for (String[] g : new String[][]{{"secciones", "arriba"}, {"utiles", "abajo"}}) {
            JsonElement e = o.get(g[0]);
            if (e != null && e.isJsonArray()) {
               for (JsonElement x : e.getAsJsonArray()) {
                  if (x.isJsonObject()) {
                     JsonObject c = x.getAsJsonObject().deepCopy();
                     c.remove("contador");
                     c.remove("valor");
                     c.addProperty("grupo", g[1]);
                     p.add(c);
                  }
               }
            }
         }
         JsonObject w = new JsonObject();
         w.addProperty("version", 0);
         w.add("pestanas", p);
         return p.isEmpty() ? null : desdeWorker(w);
      } catch (RuntimeException e) {
         return null;
      }
   }

   /** Lado guardado en la caché ("izq" si no hay o no vale). */
   public static String ladoCache(JsonObject o) {
      String l = o == null ? null : Sobre.texto(o, "lado");
      return "der".equals(l) ? "der" : "izq";
   }

   /** Misma forma (versión y pestañas): para no reescribir la caché si nada cambió. */
   public static boolean misma(Lista a, Lista b) {
      return a != null && b != null && aJson(a, "izq").equals(aJson(b, "izq"));
   }
}
