package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.lobosnocturnos.nucleo.PantallaFina;
import net.minecraft.class_1041;
import net.minecraft.class_310;

/**
 * Escala fina para lo que se pinta alrededor del PC de Cobblemon (dock, buscador, ventanas):
 * la misma que las pantallas de la app. Lo que marca huecos de la rejilla sigue a la escala del PC.
 */
final class Fino {
   /** Unidades finas -> unidades de Minecraft (menor que 1 = más fino). */
   static float k = 1F;
   static int ancho;
   static int alto;

   private Fino() {
   }

   static void preparar() {
      class_1041 w = class_310.method_1551().method_22683();
      int e = PantallaFina.pixelesPorUnidad();
      k = (float) (e / w.method_4495());
      ancho = (int) Math.ceil(w.method_4489() / (double) e);
      alto = (int) Math.ceil(w.method_4506() / (double) e);
   }

   /** Posición del ratón en unidades finas, igual para pintar (resaltado) y para el clic: sin redondeos distintos. */
   static int m(double v) {
      return (int) Math.floor(v / k);
   }

   /** El ratón de verdad (píxeles de la ventana) en finas: el mx entero que da Minecraft al pintar viene truncado. */
   // 1-dic-2026: misma cuenta que el clic (ancho escalado / ancho ventana, no 1 / escala): ver PantallaFina.ratonFino.
   static int rx() {
      return PantallaFina.ratonFino(false, k);
   }

   static int ry() {
      return PantallaFina.ratonFino(true, k);
   }

   /** De coordenadas de Minecraft a finas. */
   static int f(double v) {
      return (int) Math.round(v / k);
   }

   static int pcX(PCGUI g) {
      return f((g.field_22789 - PCGUI.BASE_WIDTH) / 2);
   }

   static int pcY(PCGUI g) {
      return f((g.field_22790 - PCGUI.BASE_HEIGHT) / 2);
   }

   static int pcAncho() {
      return f(PCGUI.BASE_WIDTH);
   }

   static int pcAlto() {
      return f(PCGUI.BASE_HEIGHT);
   }
}
