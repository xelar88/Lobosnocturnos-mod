package com.lobosnocturnos.nucleo;

import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_4185;

/**
 * Boton con los colores del tema en vez del gris de Minecraft. Mismo comportamiento que un
 * boton normal (clic, teclado, foco); solo cambia como se pinta. `principal` = accion destacada.
 */
public class BotonLobos extends class_4185 {
   private final boolean principal;

   public BotonLobos(int x, int y, int ancho, int alto, String texto, class_4185.class_4241 accion, boolean principal) {
      super(x, y, ancho, alto, class_2561.method_43470(texto), accion, class_4185.field_40754);
      this.principal = principal;
   }

   @Override
   protected void method_48579(class_332 ctx, int mx, int my, float delta) {
      boolean activo = this.field_22763;
      boolean hov = activo && (this.method_49606() || this.method_25370());
      Estilo.boton(ctx, this.method_46426(), this.method_46427(), this.field_22758, this.field_22759,
         this.method_25369().getString(), this.principal ? Estilo.Tipo.PRINCIPAL : Estilo.Tipo.NORMAL, hov, activo);
   }
}
