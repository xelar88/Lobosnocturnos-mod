package com.lobosnocturnos.puente;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import net.minecraft.class_1661;
import net.minecraft.class_1799;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_7923;
import net.minecraft.class_9262;
import net.minecraft.class_9280;
import net.minecraft.class_9302;
import net.minecraft.class_9334;

/**
 * inventario.leer (6.0.6): lo que el jugador lleva encima (inventario, armadura y mano izquierda), para «Añadir al
 * museo» de la web (#/clan/museo). Solo lectura, papel app. Por pila: hueco, id (minecraft:diamond), cantidad, nombre
 * con el que se ve, nombre puesto en el yunque (si lo tiene), custom_model_data (objetos propios de DiosesMon sobre
 * diosesmon-client:dummy) y título de libro firmado. Nada sale del cliente salvo esto, y solo si la web lo pide.
 */
public final class OpsInventario {
   private OpsInventario() {
   }

   static void registrar() {
      Ops.registrar(Op.de("inventario.leer", 1, Op.Efecto.L, "lectura", (a, c) -> leer()));
   }

   private static JsonObject leer() {
      class_310 mc = class_310.method_1551();
      if (mc.field_1724 == null) {
         throw new ErrorPuente("sin_mundo", "");
      }
      class_1661 inv = mc.field_1724.method_31548();
      JsonArray lista = new JsonArray();
      try {
         anadir(lista, inv.field_7547, 0, "inv");
         anadir(lista, inv.field_7548, 100, "armadura");
         anadir(lista, inv.field_7544, 150, "mano");
      } catch (Throwable t) {
         throw ErrorPuente.noDisponible("inventario");
      }
      JsonObject r = new JsonObject();
      r.add("objetos", lista);
      return r;
   }

   private static void anadir(JsonArray lista, List<class_1799> pilas, int base, String zona) {
      for (int i = 0; i < pilas.size() && lista.size() < 64; i++) {
         class_1799 st = pilas.get(i);
         if (st == null || st.method_7960()) {
            continue;
         }
         JsonObject o = new JsonObject();
         o.addProperty("hueco", base + i);
         o.addProperty("zona", zona);
         o.addProperty("id", class_7923.field_41178.method_10221(st.method_7909()).toString());
         o.addProperty("n", st.method_7947());
         texto(o, "nombre", st.method_7964());
         try {
            class_2561 propio = st.method_57824(class_9334.field_49631);
            if (propio != null) {
               texto(o, "propio", propio);
            }
         } catch (Throwable ignored) {
         }
         try {
            class_9280 cmd = st.method_57824(class_9334.field_49637);
            if (cmd != null) {
               o.addProperty("cmd", cmd.comp_2382());
            }
         } catch (Throwable ignored) {
         }
         try {
            class_9302 libro = st.method_57824(class_9334.field_49606);
            if (libro != null) {
               class_9262<String> t = libro.comp_2419();
               if (t != null && t.comp_2369() != null) {
                  o.addProperty("titulo", recortar(t.comp_2369()));
               }
            }
         } catch (Throwable ignored) {
         }
         lista.add(o);
      }
   }

   private static void texto(JsonObject o, String k, class_2561 c) {
      try {
         String s = c == null ? null : c.getString();
         if (s != null && !s.isBlank()) {
            o.addProperty(k, recortar(s));
         }
      } catch (Throwable ignored) {
      }
   }

   private static String recortar(String s) {
      String limpio = s.replaceAll("[\\u0000-\\u001f\\u007f§]", "");
      return limpio.length() > 64 ? limpio.substring(0, 64) : limpio;
   }
}
