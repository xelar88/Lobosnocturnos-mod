package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.lobosnocturnos.nucleo.Estilo;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_342;
import net.minecraft.class_364;
import net.minecraft.class_437;
import org.lwjgl.glfw.GLFW;

/**
 * Caja de texto sobre el PC a escala fina: el PC solo la tiene como hijo seleccionable (letras y foco),
 * la pinta la app y los clics y teclas se los pasa la app ya convertidos (si no, la "e" cerraría el PC).
 */
final class CampoFino {
   private static final List<CampoFino> TODOS = new ArrayList<>();
   private static boolean propio;

   private final class_342 w;
   private int x, y, ancho, alto = 16;
   /** Rectángulo clicable (lo visible tras el recorte del panel). */
   private int cx0, cy0, cx1, cy1;
   private boolean visible;

   CampoFino(PCGUI g, String inicial, int max, Consumer<String> alCambiar) {
      class_327 f = class_310.method_1551().field_1772;
      this.w = new class_342(f, 0, 0, 50, 9, class_2561.method_43470("")) {
         @Override
         public boolean method_25402(double mx, double my, int boton) {
            return propio && super.method_25402(mx, my, boton);
         }

         @Override
         public boolean method_25405(double mx, double my) {
            return propio && super.method_25405(mx, my);
         }
      };
      this.w.method_1858(false);
      this.w.method_1880(max);
      this.w.method_1852(inicial == null ? "" : inicial);
      if (alCambiar != null) {
         this.w.method_1863(alCambiar);
      }
      try {
         java.lang.reflect.Method m = class_437.class.getDeclaredMethod("method_25429", class_364.class);
         m.setAccessible(true);
         m.invoke(g, this.w);
      } catch (ReflectiveOperationException | RuntimeException e) {
         Screens.getButtons(g).add(this.w);
      }
      TODOS.add(this);
   }

   String texto() {
      return this.w.method_1882();
   }

   void colocar(int nx, int ny, int nancho, int nalto) {
      this.x = nx;
      this.y = ny;
      this.ancho = nancho;
      this.alto = nalto;
      this.w.method_46421(nx + 4);
      this.w.method_46419(ny + (nalto - 8) / 2);
      this.w.method_25358(Math.max(10, nancho - 8));
   }

   /** Se pinta en la capa fina; placeholder si está vacía y sin foco. */
   void dibujar(class_332 ctx, class_327 f, String placeholder) {
      this.visible = true;
      // 1-dic-2026: medio campo desplazado fuera de la lista del panel ya no se queda el clic de lo que hay encima/debajo
      int[] r = Ui.recorte();
      this.cx0 = r == null ? this.x : Math.max(this.x, r[0]);
      this.cy0 = r == null ? this.y : Math.max(this.y, r[1]);
      this.cx1 = r == null ? this.x + this.ancho : Math.min(this.x + this.ancho, r[2]);
      this.cy1 = r == null ? this.y + this.alto : Math.min(this.y + this.alto, r[3]);
      boolean foco = this.w.method_25370();
      Estilo.caja(ctx, this.x, this.y, this.x + this.ancho, this.y + this.alto, com.lobosnocturnos.nucleo.Paleta.CAMPO,
         foco ? com.lobosnocturnos.nucleo.Paleta.MORADO : com.lobosnocturnos.nucleo.Paleta.LINEA);
      if (this.w.method_1882().isEmpty() && !foco && placeholder != null) {
         ctx.method_51433(f, placeholder, this.x + 4, this.y + (this.alto - 8) / 2 + 1, com.lobosnocturnos.nucleo.Paleta.TENUE, false);
      }
      this.w.method_25394(ctx, Ui.mx, Ui.my, 0F);
   }

   void quitar(PCGUI g) {
      soltar(g);
      TODOS.remove(this);
   }

   private void soltar(PCGUI g) {
      this.w.method_25365(false);
      if (g != null && g.method_25399() == this.w) {
         g.method_25395(null);
      }
   }

   /** Clic en coordenadas finas: enfoca la caja que toca o suelta la que tuviera el foco. true = consumido. */
   static boolean clic(PCGUI g, double vx, double vy) {
      for (CampoFino c : TODOS) {
         if (c.visible && vx >= c.cx0 && vx < c.cx1 && vy >= c.cy0 && vy < c.cy1) {
            for (CampoFino o : TODOS) {
               if (o != c) {
                  o.soltar(g);
               }
            }
            g.method_25395(c.w);
            c.w.method_25365(true);
            propio = true;
            try {
               c.w.method_25402(Math.max(c.w.method_46426(), vx), c.w.method_46427() + 1, 0);
            } finally {
               propio = false;
            }
            return true;
         }
      }
      for (CampoFino c : TODOS) {
         if (c.w.method_25370()) {
            c.soltar(g);
         }
      }
      return false;
   }

   /** Teclas: si hay una caja con foco se las queda (false = consumida). */
   static boolean tecla(PCGUI g, int tecla, int scan, int mods) {
      for (CampoFino c : TODOS) {
         if (c.w.method_25370()) {
            if (tecla == GLFW.GLFW_KEY_ESCAPE || tecla == GLFW.GLFW_KEY_ENTER || tecla == GLFW.GLFW_KEY_KP_ENTER) {
               c.soltar(g);
            } else {
               c.w.method_25404(tecla, scan, mods);
            }
            return false;
         }
      }
      return true;
   }

   /** Antes de pintar: se marca qué cajas se ven este fotograma (las ocultas no reciben clics). */
   static void empezarFotograma() {
      for (CampoFino c : TODOS) {
         c.visible = false;
      }
   }

   static void cerrar() {
      TODOS.clear();
   }
}
