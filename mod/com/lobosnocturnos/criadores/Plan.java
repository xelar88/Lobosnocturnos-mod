package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Calcula disposiciones del PC. Una disposición es, por caja, un array con el UUID que debe
 * ocupar cada hueco (null = vacío). Solo se tocan las cajas; el equipo nunca.
 */
final class Plan {
   private Plan() {
   }

   /** Foto de cómo está el PC ahora mismo. */
   static Map<Integer, UUID[]> foto(ClientPC pc) {
      Map<Integer, UUID[]> m = new LinkedHashMap<>();
      List<ClientBox> cajas = pc.getBoxes();
      for (int c = 0; c < cajas.size(); c++) {
         List<Pokemon> huecos = cajas.get(c).getSlots();
         UUID[] u = new UUID[huecos.size()];
         for (int h = 0; h < u.length; h++) {
            Pokemon p = huecos.get(h);
            u[h] = p == null ? null : p.getUuid();
         }
         m.put(c, u);
      }
      return m;
   }

   /** Huecos cuyo contenido objetivo (no vacío) aún no coincide con el PC real. */
   static int faltan(ClientPC pc, Map<Integer, UUID[]> objetivo) {
      Map<Integer, UUID[]> ahora = foto(pc);
      int n = 0;
      for (Map.Entry<Integer, UUID[]> e : objetivo.entrySet()) {
         UUID[] obj = e.getValue();
         UUID[] real = ahora.get(e.getKey());
         if (real == null) {
            continue;
         }
         for (int h = 0; h < obj.length && h < real.length; h++) {
            if (obj[h] != null && !obj[h].equals(real[h])) {
               n++;
            }
         }
      }
      return n;
   }

   /** Posición {caja, hueco} de un UUID en una disposición, o null. */
   static int[] buscar(Map<Integer, UUID[]> disp, UUID u) {
      for (Map.Entry<Integer, UUID[]> e : disp.entrySet()) {
         UUID[] arr = e.getValue();
         for (int h = 0; h < arr.length; h++) {
            if (u.equals(arr[h])) {
               return new int[]{e.getKey(), h};
            }
         }
      }
      return null;
   }
}
