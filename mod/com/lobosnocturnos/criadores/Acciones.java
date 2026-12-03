package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.storage.ClientPC;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.class_3414;

/**
 * Acciones que mueven o renombran: se ejecutan SIEMPRE con el PC de Cobblemon en pantalla (el Motor
 * comprueba que la pantalla abierta es el PCGUI y pinta allí el progreso). Deshacer por PC (UUID):
 * sobrevive a cerrar y abrir el PC.
 */
final class Acciones {
   private record Deshacer(Map<Integer, UUID[]> foto, List<String> nombres) {
   }

   private static final Map<UUID, Deshacer> deshacer = new HashMap<>();

   private Acciones() {
   }

   static void guardarDeshacer(ClientPC pc, Map<Integer, UUID[]> foto, List<String> nombres) {
      deshacer.put(pc.getUuid(), new Deshacer(foto, nombres));
   }

   static boolean hayDeshacer(ClientPC pc) {
      return pc != null && deshacer.containsKey(pc.getUuid());
   }

   private static boolean agarrado(PCGUI gui) {
      try {
         if (gui.getStorage().getGrabbedSlot() != null) {
            Motor.aviso("Suelta primero el Pokémon que tienes agarrado.", Paleta.AMBAR);
            return true;
         }
      } catch (Throwable ignored) {
      }
      return false;
   }

   /** Arranca el Motor con un objetivo; los nombres (si hay) se aplican al terminar. Guarda todo para Deshacer. */
   static void lanzar(PCGUI gui, Map<Integer, UUID[]> objetivo, List<String> nombres, String titulo) {
      if (Motor.activo || agarrado(gui)) {
         return;
      }
      ClientPC pc = gui.getPc();
      Map<Integer, UUID[]> antes = Plan.foto(pc);
      List<String> nombresAntes = Motor.actuales(pc);
      if (Motor.iniciar(gui, objetivo, nombres, () -> Nuevos.actualizar(pc), titulo)) {
         guardarDeshacer(pc, antes, nombres == null ? null : nombresAntes);
         sonido(gui, CobblemonSounds.PC_GRAB);
      } else if (nombres != null) {
         int renombradas = Motor.renombrar(pc, nombres);
         if (renombradas > 0) {
            guardarDeshacer(pc, antes, nombresAntes);
            Motor.aviso("Ya estaba colocado; " + (renombradas == 1 ? "renombrada 1 caja." : "renombradas " + renombradas + " cajas."), Paleta.VERDE);
         }
      }
   }

   /** Pone los nombres sin mover a nadie. */
   static void renombrar(PCGUI gui, List<String> nombres) {
      ClientPC pc = gui.getPc();
      Map<Integer, UUID[]> foto = Plan.foto(pc);
      List<String> antes = Motor.actuales(pc);
      int n = Motor.renombrar(pc, nombres);
      if (n > 0) {
         guardarDeshacer(pc, foto, antes);
      }
      Motor.aviso(n == 0 ? "Las cajas ya tenían su nombre." : n == 1 ? "Renombrada 1 caja." : "Renombradas " + n + " cajas.", Paleta.VERDE);
      sonido(gui, CobblemonSounds.PC_DROP);
   }

   static void deshacer(PCGUI gui) {
      ClientPC pc = gui.getPc();
      Deshacer dz = deshacer.get(pc.getUuid());
      if (dz == null || Motor.activo || agarrado(gui)) {
         return;
      }
      Map<Integer, UUID[]> ahora = Plan.foto(pc);
      List<String> nombresAhora = Motor.actuales(pc);
      // los nombres originales se envían tal cual: vinieron del servidor
      if (Motor.iniciar(gui, dz.foto(), dz.nombres(), () -> Nuevos.actualizar(pc), "Deshaciendo…")) {
         guardarDeshacer(pc, ahora, dz.nombres() == null ? null : nombresAhora); // el mismo botón rehace
         sonido(gui, CobblemonSounds.PC_GRAB);
      } else if (dz.nombres() != null) {
         int renombradas = Motor.renombrar(pc, dz.nombres());
         if (renombradas > 0) {
            guardarDeshacer(pc, ahora, nombresAhora);
            sonido(gui, CobblemonSounds.PC_GRAB);
            Motor.aviso("Nombres restaurados (" + renombradas + (renombradas == 1 ? " caja)." : " cajas)."), Paleta.VERDE);
         }
      }
   }

   /** Abre la caja y resalta el hueco unos segundos. */
   static void ir(PCGUI gui, int caja, int hueco) {
      try {
         gui.getStorage().setBox(caja);
      } catch (Throwable t) {
         Motor.aviso("No se pudo cambiar de caja.", Paleta.ROJO);
         return;
      }
      if (hueco >= 0) {
         Guia.resaltar(caja, hueco);
      }
      sonido(gui, CobblemonSounds.PC_CLICK);
   }

   /** Lleva a la primera caja DEX con un hueco fijo vacío. */
   static void siguienteHueco(PCGUI gui) {
      ClientPC pc = gui.getPc();
      Mapa.Resultado r = Mapa.mapaAplicado(pc) ? Guia.resultado(pc) : null;
      if (r == null || !r.dexFija()) {
         Motor.aviso("Sin Dex viva: aplica antes el mapa.", Paleta.AMBAR);
         return;
      }
      int dex0 = r.disp().dex0();
      int tam = r.objetivo().get(dex0).length;
      for (int idx = 0; idx < Mapa.HUECOS_FIJOS; idx++) {
         int c = dex0 + idx / tam;
         int h = idx % tam;
         UUID[] u = r.objetivo().get(c);
         if (u != null && h < u.length && u[h] == null) {
            ir(gui, c, h);
            Motor.aviso("Falta " + Guia.nombre(Mapa.dexDeIndice(idx)) + ": caja " + (c + 1) + ", hueco " + (h + 1) + ".", Paleta.PLATA);
            return;
         }
      }
      Motor.aviso("Dex viva completa: no falta ninguna.", Paleta.VERDE);
   }

   /**
    * Al aplicar el mapa, una DEX automática se congela en su tamaño actual: así no cambia (ni mueve
    * todas las secciones de detrás) cada vez que entra una especie extra nueva.
    */
   static void congelarDex(Mapa.Resultado previsto) {
      Config.Seccion s = Config.seccion(Config.actual.plantilla, Mapa.DEX);
      if (s != null && s.cajas < 0 && previsto != null) {
         s.cajas = previsto.disp().tramo(Mapa.DEX).cajas();
         Config.guardar();
      }
   }

   static void sonido(PCGUI gui, class_3414 s) {
      if (Config.actual.sonidos && gui != null) {
         try {
            gui.playSound(s);
         } catch (Throwable ignored) {
         }
      }
   }
}
