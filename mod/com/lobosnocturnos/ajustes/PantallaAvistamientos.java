package com.lobosnocturnos.ajustes;

import com.lobosnocturnos.chat.Avistamientos;
import com.lobosnocturnos.nucleo.BotonLobos;
import com.lobosnocturnos.nucleo.Paleta;
import com.lobosnocturnos.nucleo.Preferencias;
import com.lobosnocturnos.nucleo.Privacidad;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.class_2561;
import net.minecraft.class_332;
import net.minecraft.class_437;
import net.minecraft.class_5481;

/**
 * Aviso nativo de «Compartir salvajes vistos» (revisión de Diosesmon, 3-dic-2026). Sale al encenderlos en Ajustes:
 * enumera cada dato que se recopila y se envía (la lista es la de Avistamientos.CAMPOS, la misma que usa el código
 * que envía), para qué y a qué va ligado. Solo «Compartir» guarda el consentimiento; Esc o «No compartir» lo dejan apagado.
 */
final class PantallaAvistamientos extends class_437 {
   private final class_437 padre;

   PantallaAvistamientos(class_437 padre) {
      super(class_2561.method_43470("Compartir salvajes vistos"));
      this.padre = padre;
   }

   private int ancho() {
      return Math.min(340, this.field_22789 - 24);
   }

   @Override
   protected void method_25426() {
      int cx = this.field_22789 / 2;
      int y = this.field_22790 - 28;
      this.method_37063(new BotonLobos(cx - 124, y, 120, 20, "No compartir", b -> salir(false), false));
      this.method_37063(new BotonLobos(cx + 4, y, 120, 20, "Compartir", b -> salir(true), true));
   }

   private void salir(boolean aceptar) {
      if (aceptar) {
         Preferencias.consentirAvistamientos(Avistamientos.VERSION_AVISO);
      }
      this.field_22787.method_1507(this.padre);
   }

   @Override
   public void method_25419() {
      salir(false);
   }

   private List<class_5481> partir(String t, int w) {
      return this.field_22793.method_1728(class_2561.method_43470(t), Math.max(40, w));
   }

   @Override
   public void method_25394(class_332 ctx, int mx, int my, float delta) {
      super.method_25394(ctx, mx, my, delta);
      int w = ancho();
      int x = (this.field_22789 - w) / 2;
      List<Object[]> lineas = new ArrayList<>(); // {texto partido, color, sangría}
      for (class_5481 l : partir(Avistamientos.PARA_QUE, w)) {
         lineas.add(new Object[]{l, Paleta.CUERPO, 0});
      }
      lineas.add(null);
      for (class_5481 l : partir("Si lo enciendes, de cada Pokémon salvaje se envía esto y nada más:", w)) {
         lineas.add(new Object[]{l, Paleta.TITULO, 0});
      }
      for (String c : Avistamientos.CAMPOS) {
         for (class_5481 l : partir("· " + c, w - 8)) {
            lineas.add(new Object[]{l, Paleta.CUERPO, 8});
         }
      }
      lineas.add(null);
      for (class_5481 l : partir(Avistamientos.ALCANCE, w)) {
         lineas.add(new Object[]{l, Paleta.CUERPO, 0});
      }
      lineas.add(null);
      for (class_5481 l : partir(Avistamientos.NUNCA, w)) {
         lineas.add(new Object[]{l, Paleta.CUERPO, 0});
      }
      if (!Privacidad.aceptada()) {
         lineas.add(null);
         for (class_5481 l : partir("Aunque lo enciendas, no se envía nada hasta que aceptes la política de privacidad del mod.", w)) {
            lineas.add(new Object[]{l, Paleta.APAGADO, 0});
         }
      }
      lineas.add(null);
      for (class_5481 l : partir("Puedes apagarlo cuando quieras en Ajustes › Recolector.", w)) {
         lineas.add(new Object[]{l, Paleta.APAGADO, 0});
      }
      int libre = this.field_22790 - 36 - 26;
      int paso = lineas.size() * 10 > libre ? 9 : 10;
      int y = Math.max(22, 26 + (libre - lineas.size() * paso) / 2);
      String tit = "Compartir salvajes vistos";
      ctx.method_51433(this.field_22793, tit, (this.field_22789 - this.field_22793.method_1727(tit)) / 2, Math.max(6, y - 16), Paleta.TITULO, false);
      for (Object[] l : lineas) {
         if (l != null) {
            ctx.method_51430(this.field_22793, (class_5481) l[0], x + (Integer) l[2], y, (Integer) l[1], false);
         }
         y += l == null ? paso / 2 : paso;
      }
   }
}
