package com.lobosnocturnos.puente;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.Set;

/**
 * Sobre de la API 2 (docs/rediseno/v3/puente-v2.md). Petición {"v":2,"id","op","args"}; respuesta
 * {"v":2,"id","ok":true,"datos"} o {"v":2,"id","ok":false,"error":{"codigo","mensaje"}}. Una petición sin "v"
 * (v1, la app de 5.16) ya no se atiende desde el 6.0.0: Despacho la rechaza con 400 "peticion".
 */
public final class Sobre {
   public static final int API = 2;
   public static final int TOPE = 8192;
   /** Lista cerrada: añadir un código es cambio de API. "ocupado" solo lo pone la web (tiempo límite). */
   public static final Set<String> CODIGOS = Set.of("op_desconocida", "args", "sin_mundo", "no_disponible",
      "pc_sin_datos", "denegado", "limite", "interno", "sellado", // 6.1.0: «sellado» = eso solo lo da el chat sellado
      "cancelado"); // 3-dic-2026: el jugador no aceptó la confirmación nativa del comando (Confirmacion)

   public final int v;
   public final String id;
   public final String op;
   public final JsonObject args;

   private Sobre(int v, String id, String op, JsonObject args) {
      this.v = v;
      this.id = id;
      this.op = op;
      this.args = args;
   }

   /** Lee la petición. IllegalArgumentException si no es un objeto JSON, pasa del tope o no trae op. */
   public static Sobre leer(String texto) {
      if (texto == null || texto.length() > TOPE) {
         throw new IllegalArgumentException("tamaño");
      }
      JsonElement e;
      try {
         e = JsonParser.parseString(texto);
      } catch (RuntimeException ex) {
         throw new IllegalArgumentException("json");
      }
      if (!e.isJsonObject()) {
         throw new IllegalArgumentException("objeto");
      }
      JsonObject o = e.getAsJsonObject();
      String op = texto(o, "op");
      if (op == null || op.isEmpty() || op.length() > 40) {
         throw new IllegalArgumentException("op");
      }
      if (entero(o, "v", 1L) != API) {
         return new Sobre(1, null, op, o); // sin "v" (v1, retirada en 6.0.0) u otra versión: Despacho la rechaza
      }
      JsonElement id = o.get("id");
      String ident = id == null || id.isJsonNull() ? "" : id.isJsonPrimitive() ? id.getAsString() : "";
      if (ident.length() > 64) {
         ident = ident.substring(0, 64);
      }
      JsonElement a = o.get("args");
      return new Sobre(API, ident, op, a != null && a.isJsonObject() ? a.getAsJsonObject() : new JsonObject());
   }

   public static String ok(String id, JsonElement datos) {
      JsonObject r = cabecera(id);
      r.addProperty("ok", true);
      r.add("datos", datos == null ? new JsonObject() : datos);
      return r.toString();
   }

   public static String error(String id, String codigo, String mensaje) {
      JsonObject r = cabecera(id);
      r.addProperty("ok", false);
      JsonObject e = new JsonObject();
      e.addProperty("codigo", CODIGOS.contains(codigo) ? codigo : "interno");
      e.addProperty("mensaje", mensaje == null ? "" : mensaje);
      r.add("error", e);
      return r.toString();
   }

   private static JsonObject cabecera(String id) {
      JsonObject r = new JsonObject();
      r.addProperty("v", API);
      r.add("id", new JsonPrimitive(id == null ? "" : id));
      return r;
   }

   /** Texto de un campo, o null si no está o no es texto. */
   public static String texto(JsonObject o, String campo) {
      JsonElement e = o == null ? null : o.get(campo);
      return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : null;
   }

   /** Entero de un campo, o el valor por defecto si no está o no es un entero. */
   public static long entero(JsonObject o, String campo, long porDefecto) {
      JsonElement e = o == null ? null : o.get(campo);
      if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) {
         return porDefecto;
      }
      double d = e.getAsDouble();
      return d == Math.rint(d) && !Double.isInfinite(d) ? (long) d : porDefecto;
   }

   public static boolean booleano(JsonObject o, String campo, boolean porDefecto) {
      JsonElement e = o == null ? null : o.get(campo);
      return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() ? e.getAsBoolean() : porDefecto;
   }
}
