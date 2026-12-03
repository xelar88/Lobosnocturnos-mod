package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.gui.pc.PCGUIConfiguration;
import com.cobblemon.mod.common.client.storage.ClientPC;

/**
 * Decide si una pantalla es el PC NORMAL de Cobblemon (el que abre el servidor con OpenPCPacket: mover, soltar,
 * liberar) o un PC «en modo selección» (Guardería y Fusiones de Diosesmon, el pasto, o el de cualquier otro mod).
 * El PC del clan solo se engancha al normal: en los demás no pone botones, no lee y no mueve nada.
 *
 * Cobblemon distingue los modos por la PCGUIConfiguration con la que se crea la pantalla. El PC normal la crea
 * con los valores por defecto; los selectores pasan su propia configuración (selectOverride = qué pasa al
 * elegir un Pokémon, exitFunction y canSelect suyos, a veces sin equipo). Aquí se exige TODO lo del normal;
 * ante cualquier duda o error, no es normal.
 */
final class PcNormal {
   private static final String DE_COBBLEMON = PCGUIConfiguration.class.getName() + "$";
   private static String ultimoMotivo;

   private PcNormal() {
   }

   static boolean es(net.minecraft.class_437 pantalla) {
      String m;
      try {
         m = motivo(pantalla);
      } catch (Throwable t) {
         m = "error al mirar la pantalla: " + t;
      }
      if (m != null && !m.equals(ultimoMotivo)) {
         System.out.println("[Lobos] PC del clan sin enganchar a esta pantalla: " + m);
      }
      ultimoMotivo = m;
      return m == null;
   }

   /** null si es el PC normal; si no, por qué no lo es. */
   private static String motivo(net.minecraft.class_437 pantalla) {
      if (pantalla == null || pantalla.getClass() != PCGUI.class) {
         return "no es la pantalla de PC de Cobblemon";
      }
      PCGUI gui = (PCGUI) pantalla;
      String c = motivoConfig(gui.getConfiguration());
      if (c != null) {
         return c;
      }
      ClientPC pc = gui.getPc();
      if (pc == null || CobblemonClient.INSTANCE.getStorage().getPcStores().get(pc.getUuid()) != pc) {
         return "no es un PC del jugador que el cliente tenga registrado";
      }
      return null;
   }

   /** true si la configuración es exactamente la que Cobblemon usa por defecto para el PC normal. */
   static boolean configNormal(PCGUIConfiguration conf) {
      try {
         return motivoConfig(conf) == null;
      } catch (Throwable t) {
         return false;
      }
   }

   private static String motivoConfig(PCGUIConfiguration conf) {
      if (conf == null) {
         return "sin configuración";
      }
      if (conf.getClass() != PCGUIConfiguration.class) {
         return "configuración de otro tipo (" + conf.getClass().getName() + ")"; // pasto y similares
      }
      if (conf.getSelectOverride() != null) {
         return "PC en modo selección (elige un Pokémon para otra pantalla)";
      }
      if (!conf.getShowParty()) {
         return "PC sin equipo";
      }
      if (!deCobblemon(conf.getExitFunction()) || !deCobblemon(conf.getCanSelect())) {
         return "PC abierto por otro mod con su propio comportamiento";
      }
      return null;
   }

   /** Las funciones por defecto las define la propia PCGUIConfiguration; las de un selector, quien lo abre. */
   private static boolean deCobblemon(Object funcion) {
      return funcion != null && funcion.getClass().getName().startsWith(DE_COBBLEMON);
   }
}
