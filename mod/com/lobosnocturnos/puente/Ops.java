package com.lobosnocturnos.puente;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Registro de operaciones de la API 2, por nombre con ámbito (los alias v1 salieron en 6.0.0). De aquí sale "capacidades":
 * la web pinta solo lo que el mod instalado sabe hacer (una operación nueva = jar nuevo; el resto, solo web).
 */
public final class Ops {
   private static final Map<String, Op> V2 = new LinkedHashMap<>();
   private static final Set<String> RASGOS = new LinkedHashSet<>();
   private static volatile String version = "?";
   private static volatile JsonObject teclas;

   private Ops() {
   }

   public static synchronized void registrar(Op op) {
      V2.put(op.nombre, op);
   }

   /** Añade un papel a operaciones ya registradas (las que no existan se saltan). */
   public static synchronized void permitir(Permisos.Papel p, String... nombres) {
      for (String n : nombres) {
         Op o = V2.get(n);
         if (o != null) {
            V2.put(n, o.mas(p));
         }
      }
   }

   public static synchronized void rasgo(String r, boolean si) {
      if (si) {
         RASGOS.add(r);
      } else {
         RASGOS.remove(r);
      }
   }

   public static void version(String v) {
      version = v == null ? "?" : v;
   }

   public static String version() {
      return version;
   }

   /** Nombres de las teclas asignadas ({abrir, wiki}) para que la web no diga «Z» si el jugador la cambió. */
   public static void teclas(JsonObject t) {
      teclas = t;
   }

   private static volatile java.util.function.Supplier<JsonObject> ajustesChat;

   /** Quién da los ajustes del chat que van en capacidades (lo pone OpsChat). */
   public static void ajustesChat(java.util.function.Supplier<JsonObject> s) {
      ajustesChat = s;
   }

   public static synchronized Op v2(String nombre) {
      return V2.get(nombre);
   }

   /** Respuesta de capacidades (API 2). */
   public static synchronized JsonObject capacidades() {
      JsonObject r = new JsonObject();
      r.addProperty("api", Sobre.API);
      r.addProperty("mod", version);
      JsonObject ops = new JsonObject();
      V2.values().forEach(o -> ops.addProperty(o.nombre, o.rev));
      r.add("ops", ops);
      JsonObject ev = new JsonObject();
      Eventos.REV.forEach(ev::addProperty);
      r.add("eventos", ev);
      JsonArray ra = new JsonArray();
      RASGOS.forEach(ra::add);
      r.add("rasgos", ra);
      JsonObject lim = new JsonObject();
      lim.addProperty("peticion", Sobre.TOPE);
      lim.addProperty("texto", 230);
      r.add("limites", lim);
      JsonObject t = teclas;
      if (t != null) {
         r.add("teclas", t.deepCopy());
      }
      java.util.function.Supplier<JsonObject> aj = ajustesChat;
      if (aj != null) {
         try {
            r.add("chat", aj.get()); // 6.1.0: ajustes del chat (sonido…) para la página sellada, que no ve el localStorage de la web
         } catch (RuntimeException e) {
            // sin ajustes la página usa los suyos de serie
         }
      }
      return r;
   }

   /** Solo para las pruebas. */
   static synchronized void vaciar() {
      V2.clear();
      RASGOS.clear();
   }
}
