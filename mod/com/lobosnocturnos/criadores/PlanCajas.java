package com.lobosnocturnos.criadores;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;

/**
 * Cuentas de reordenar cajas en el panel Cajas (CajasPc), sin Minecraft (2-dic-2026): el orden nuevo de una sección,
 * la disposición que mueve el contenido de cada caja a su puesto nuevo con su nombre, y dónde cae una fila arrastrada.
 */
final class PlanCajas {
   private PlanCajas() {
   }

   /** Orden de la sección tras llevar la caja del puesto "de" al "a" (contando sin ella); null si no cambia nada. */
   static List<Integer> orden(List<Integer> grupo, int de, int a) {
      if (de < 0 || de >= grupo.size()) {
         return null;
      }
      List<Integer> orden = new ArrayList<>(grupo);
      int caja = orden.remove(de);
      orden.add(Math.max(0, Math.min(orden.size(), a)), caja);
      return orden.equals(grupo) ? null : orden;
   }

   /**
    * @param error null si se puede; si no, por qué no (y lo demás vacío)
    * @param nombres nombre nuevo por caja (null = no se toca)
    */
   record Resultado(int caja, int puesto, Map<Integer, UUID[]> objetivo, List<String> nombres, int renombradas, String error) {
   }

   /**
    * Mover la caja del puesto "de" al "a" de su sección: el contenido y el nombre de cada caja van a su puesto nuevo.
    * Ninguna caja bloqueada puede cambiar de contenido. El nombre viaja siempre con el contenido (también si es vacío:
    * si no, una caja con nombre y otra sin él acabarían las dos con el mismo nombre).
    */
   static Resultado mover(Map<Integer, UUID[]> foto, List<String> actuales, List<Integer> grupo, int de, int a, IntPredicate bloqueada,
                          IntFunction<String> nombreCaja) {
      List<Integer> orden = orden(grupo, de, a);
      if (orden == null) {
         return null;
      }
      int caja = grupo.get(de);
      int puesto = orden.indexOf(caja);
      if (bloqueada.test(caja)) {
         return error(caja, puesto, "La caja " + (caja + 1) + " (" + nombreCaja.apply(caja) + ") está bloqueada: no se mueve. "
            + "Desbloquéala con clic derecho.");
      }
      for (int i = 0; i < grupo.size(); i++) {
         int pos = grupo.get(i);
         if (pos != orden.get(i) && bloqueada.test(pos)) {
            return error(caja, puesto, "No se puede: la caja " + (pos + 1) + " (" + nombreCaja.apply(pos) + ") está bloqueada y tendría que "
               + "correrse. Desbloquéala o suelta en otro sitio.");
         }
      }
      Map<Integer, UUID[]> obj = new LinkedHashMap<>();
      for (Map.Entry<Integer, UUID[]> e : foto.entrySet()) {
         obj.put(e.getKey(), e.getValue().clone());
      }
      List<String> nombres = new ArrayList<>();
      for (int i = 0; i < actuales.size(); i++) {
         nombres.add(null);
      }
      int ren = 0;
      for (int i = 0; i < grupo.size(); i++) {
         int pos = grupo.get(i);
         int src = orden.get(i);
         if (pos == src) {
            continue;
         }
         UUID[] origen = foto.get(src);
         UUID[] aqui = obj.get(pos);
         if (origen == null || aqui == null || origen.length != aqui.length) {
            return error(caja, puesto, "Esas cajas no tienen el mismo tamaño: no se pueden intercambiar.");
         }
         obj.put(pos, origen.clone());
         String n = src < actuales.size() && actuales.get(src) != null ? actuales.get(src) : "";
         String ahora = pos < actuales.size() && actuales.get(pos) != null ? actuales.get(pos) : "";
         if (pos < nombres.size() && !n.equals(ahora)) {
            nombres.set(pos, n);
            ren++;
         }
      }
      return new Resultado(caja, puesto, obj, ren == 0 ? null : nombres, ren, null);
   }

   private static Resultado error(int caja, int puesto, String e) {
      return new Resultado(caja, puesto, null, null, 0, e);
   }

   /**
    * Puesto donde caería la fila arrastrada entre las otras de su sección (sus "y" de arriba, en orden), con el ratón
    * en "my"; -1 si está fuera de la sección (al soltar no se mueve).
    */
   static int destino(int my, int[] ys, int fin, int fila, int paso) {
      if (ys.length == 0) {
         return -1;
      }
      if (my < ys[0] - paso || my > fin + paso / 2) {
         return -1;
      }
      int p = 0;
      for (int y : ys) {
         if (my > y + fila / 2) {
            p++;
         }
      }
      return p;
   }
}
