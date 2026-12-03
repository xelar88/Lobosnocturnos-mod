package com.lobosnocturnos.ajustes;

import com.lobosnocturnos.chat.AvisosHud;
import com.lobosnocturnos.nucleo.Paleta;
import com.lobosnocturnos.nucleo.Preferencias;
import net.minecraft.class_2561;
import net.minecraft.class_332;
import net.minecraft.class_437;

/**
 * Ajustes › Avisos › Colocar (6.0.3; 6.0.4: uno por categoría de las reglas): los avisos de ejemplo, a su tamaño y en su sitio, sobre el juego. Se
 * arrastran con el ratón; con las flechas se mueve el último que se tocó (Mayús = más rápido). Esc o Intro vuelve a
 * Ajustes y guarda. Usa la escala de interfaz de Minecraft, la misma que el HUD, para que lo que ves sea lo que sale.
 */
final class ColocarAvisos extends class_437 {
   // los ejemplos llevan tu cara y tu nick: así no se pide ninguna skin ajena a Mojang
   private static final java.util.Map<String, String> EJEMPLO = java.util.Map.of("tp", "quiere ir hacia ti · 24 s",
      "susurros", "¿vienes a la raid?", "clan", "mañana a las 8 en la base", "alianza", "vendo un ditto 6x31",
      "raid", "5★ · darkrai · 48 s");
   private final class_437 padre;
   private final java.util.List<String> cats = AvisosHud.categorias();
   private String cogido;
   private String ultimo = "tp";
   private double dx, dy;

   ColocarAvisos(class_437 padre) {
      super(class_2561.method_43470("Colocar avisos"));
      this.padre = padre;
   }

   private int ancho() {
      return Math.round(AvisosHud.ANCHO * Preferencias.escalaAviso());
   }

   private int alto() {
      return Math.round(AvisosHud.ALTO * Preferencias.escalaAviso());
   }

   private int x(String c) {
      return Math.round(AvisosHud.x(c) * Math.max(0, this.field_22789 - ancho()));
   }

   private int y(String c) {
      return Math.round(AvisosHud.y(c) * Math.max(0, this.field_22790 - alto()));
   }

   @Override
   public void method_25394(class_332 ctx, int mx, int my, float delta) {
      ctx.method_25294(0, 0, this.field_22789, this.field_22790, 0x88000000);
      String t1 = "Arrastra cada aviso a su sitio · flechas para afinar · Esc o Intro para terminar";
      ctx.method_51433(this.field_22793, t1, (this.field_22789 - this.field_22793.method_1727(t1)) / 2, this.field_22790 / 2 - 4,
         Paleta.TITULO, true);
      for (int i = 0; i < this.cats.size(); i++) {
         String c = this.cats.get(i);
         int x = x(c), y = y(c);
         AvisosHud.dibuja(ctx, this.field_22787, c, x, y, Preferencias.escalaAviso(),
            Preferencias.avisoPanel(c, AvisosHud.panelDeSerie(c)) ? 1F : 0.4F, 1F,
            this.field_22787.method_1548().method_1676(), EJEMPLO.getOrDefault(c, "ejemplo de aviso"), i + 1);
         if (c.equals(this.ultimo)) { // los nombres del documento no son los literales: equals, no ==
            ctx.method_25294(x - 2, y + alto() + 1, x + ancho() + 2, y + alto() + 2, Paleta.MORADO_TX | 0xFF000000);
         }
      }
   }

   private String en(double mx, double my) {
      for (int i = this.cats.size() - 1; i >= 0; i--) {
         String c = this.cats.get(i);
         int x = x(c), y = y(c);
         if (mx >= x && mx < x + ancho() && my >= y && my < y + alto()) {
            return c;
         }
      }
      return null;
   }

   @Override
   public boolean method_25402(double mx, double my, int boton) {
      String c = boton == 0 ? en(mx, my) : null;
      if (c != null) {
         this.cogido = c;
         this.ultimo = c;
         this.dx = mx - x(c);
         this.dy = my - y(c);
         return true;
      }
      return super.method_25402(mx, my, boton);
   }

   @Override
   public boolean method_25403(double mx, double my, int boton, double ddx, double ddy) {
      if (this.cogido != null) {
         mover(this.cogido, mx - this.dx, my - this.dy);
         return true;
      }
      return super.method_25403(mx, my, boton, ddx, ddy);
   }

   private void mover(String c, double nx, double ny) {
      int libreX = Math.max(1, this.field_22789 - ancho()), libreY = Math.max(1, this.field_22790 - alto());
      Preferencias.ponerPos(c, (float) (nx / libreX), (float) (ny / libreY));
   }

   @Override
   public boolean method_25406(double mx, double my, int boton) {
      if (this.cogido != null) {
         this.cogido = null;
         Preferencias.guardar();
         return true;
      }
      return super.method_25406(mx, my, boton);
   }

   @Override
   public boolean method_25404(int tecla, int scan, int mods) {
      int paso = (mods & 1) != 0 ? 10 : 1; // Mayús
      int ddx = tecla == 262 ? paso : tecla == 263 ? -paso : 0; // derecha / izquierda
      int ddy = tecla == 264 ? paso : tecla == 265 ? -paso : 0; // abajo / arriba
      if (ddx != 0 || ddy != 0) {
         mover(this.ultimo, x(this.ultimo) + ddx, y(this.ultimo) + ddy);
         return true;
      }
      if (tecla == 258) { // Tab: el siguiente aviso
         int i = this.cats.indexOf(this.ultimo);
         this.ultimo = this.cats.get((i + 1) % this.cats.size());
         return true;
      }
      if (tecla == 257 || tecla == 335) { // Intro
         this.method_25419();
         return true;
      }
      return super.method_25404(tecla, scan, mods);
   }

   @Override
   public void method_25419() {
      Preferencias.guardar();
      this.field_22787.method_1507(this.padre);
   }

   @Override
   public boolean method_25421() {
      return false;
   }
}
