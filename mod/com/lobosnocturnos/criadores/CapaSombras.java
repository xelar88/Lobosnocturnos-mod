package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.List;
import java.util.UUID;
import net.minecraft.class_2561;
import net.minecraft.class_332;
import net.minecraft.class_339;
import net.minecraft.class_6382;

/**
 * Widget invisible añadido a la pantalla del PC: se pinta DENTRO del render de la pantalla (igual
 * que los huecos de Cobblemon), que es donde los modelos 3D se dibujan bien. Solo dibuja las sombras
 * de las especies que faltan en la caja DEX actual; el resto de la guía va en afterRender.
 */
final class CapaSombras extends class_339 {
   private static final int OFF_X = 85 + 7;
   private static final int OFF_Y = 27 + 11;
   private static final int PASO = 27;
   private static final int COLUMNAS = 6;

   private final PCGUI gui;

   CapaSombras(PCGUI gui) {
      super(0, 0, 0, 0, class_2561.method_43470(""));
      this.gui = gui;
      this.field_22763 = false; // inactivo: no recibe clics ni foco
   }

   @Override
   protected void method_48579(class_332 ctx, int mx, int my, float delta) {
      if (!Config.actual.guiaDex || !Fantasma.activo || Motor.activo || CriaClient.apagado) {
         return;
      }
      try {
         int caja = gui.getStorage().getBox();
         List<ClientBox> cajas = gui.getPc().getBoxes();
         if (caja < 0 || caja >= cajas.size() || !Mapa.mapaAplicado(gui.getPc())) {
            return;
         }
         Mapa.Resultado r = Guia.resultadoParaPintar(gui.getPc());
         if (r == null || !r.dexFija() || !r.disp().esDex(caja)) {
            log("sin Dex viva en esta caja (r=" + (r != null) + ", fija=" + (r != null && r.dexFija()) + ", caja=" + (caja + 1) + ")");
            return;
         }
         List<Pokemon> huecos = cajas.get(caja).getSlots();
         UUID[] esperado = r.objetivo().get(caja);
         int x0 = (gui.field_22789 - PCGUI.BASE_WIDTH) / 2 + OFF_X;
         int y0 = (gui.field_22790 - PCGUI.BASE_HEIGHT) / 2 + OFF_Y;
         for (int i = 0; i < huecos.size() && i < esperado.length; i++) {
            if (huecos.get(i) != null || esperado[i] != null) {
               continue;
            }
            int falta = Mapa.dexEnHueco(r.disp(), caja, i, huecos.size());
            if (falta > 0) {
               Fantasma.dibujar(ctx, falta, x0 + (i % COLUMNAS) * PASO, y0 + (i / COLUMNAS) * PASO);
            }
         }
      } catch (Throwable t) {
         Fantasma.activo = false;
         System.err.println("[Lobos] Sombras desactivadas (capa): " + t);
      }
   }

   private static final java.util.Set<String> vistos = new java.util.HashSet<>();

   private static void log(String s) {
      if (vistos.add(s)) {
         System.out.println("[Lobos] Capa sombras: " + s);
      }
   }

   @Override
   public boolean method_25402(double mx, double my, int boton) {
      return false;
   }

   @Override
   public boolean method_25405(double mx, double my) {
      return false;
   }

   @Override
   protected void method_47399(class_6382 n) {
   }
}
