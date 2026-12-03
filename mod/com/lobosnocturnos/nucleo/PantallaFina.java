package com.lobosnocturnos.nucleo;

import net.minecraft.class_1041;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_332;
import net.minecraft.class_437;
import net.minecraft.class_4587;

/**
 * Pantalla que no usa la escala de interfaz de Minecraft: se pinta con su propia escala, más fina
 * (2 píxeles reales por unidad en 1080p, 3 en 1440p...), así bordes, esquinas y texto salen nítidos y
 * no "cuadrados". Nunca más grande que la escala del juego. Las subclases trabajan en sus unidades:
 * montar() en vez de init, pintar() en vez de render y clic/soltar/arrastrar/rueda/mover con el ratón
 * ya convertido.
 */
public abstract class PantallaFina extends class_437 {
   /** Escala vigente mientras se pinta una PantallaFina (1 fuera): la usan los recortes. */
   private static float actual = 1F;
   /** Tamaño en unidades finas de la PantallaFina que se está pintando (0 si ninguna). */
   static int anchoActual, altoActual;
   private float k = 1F;

   protected PantallaFina(class_2561 titulo) {
      super(titulo);
   }

   /** Píxeles reales por unidad: Auto según la ventana (mínimo 2) o el elegido en Ajustes; tope = escala del juego. */
   public static int pixelesPorUnidad() {
      class_1041 w = class_310.method_1551().method_22683();
      int g = Math.max(1, (int) Math.round(w.method_4495()));
      int elegido = com.lobosnocturnos.nucleo.Preferencias.escalaInterfaz();
      int e = elegido > 0 ? elegido : Math.max(2, Math.min(w.method_4489() / 700, w.method_4506() / 400));
      return Math.max(1, Math.min(e, g));
   }

   private void ajustar() {
      class_1041 w = class_310.method_1551().method_22683();
      int e = pixelesPorUnidad();
      this.k = (float) (e / w.method_4495());
      this.field_22789 = (int) Math.ceil(w.method_4489() / (double) e);
      this.field_22790 = (int) Math.ceil(w.method_4506() / (double) e);
   }

   /** Factor entre las unidades de esta pantalla y las de Minecraft (menor que 1 = más fino). */
   protected float factor() {
      return this.k;
   }

   @Override
   protected final void method_25426() {
      ajustar();
      montar();
   }

   /** Lo que antes iba en init(): this.width/height ya están en unidades finas. */
   protected void montar() {
   }

   @Override
   public final void method_25394(class_332 ctx, int mx, int my, float delta) {
      float antes = actual;
      actual = this.k;
      anchoActual = this.field_22789;
      altoActual = this.field_22790;
      class_4587 m = ctx.method_51448();
      m.method_22903();
      m.method_22905(this.k, this.k, 1F);
      try {
         pintar(ctx, ratonX(mx), ratonY(my), delta);
         Tutorial.dibujar(ctx, this.field_22789, this.field_22790);
      } catch (Throwable t) {
         // 2-dic-2026 (beta): un fallo al pintar una pantalla del mod cerraba Minecraft; ahora se apunta y se cierra la pantalla
         falloPintando(t);
      } finally {
         m.method_22909();
         actual = antes;
         anchoActual = 0;
         altoActual = 0;
      }
   }

   private static long ultimoFalloPintando;

   private void falloPintando(Throwable t) {
      long ahora = System.currentTimeMillis();
      if (ahora - ultimoFalloPintando > 60_000L) {
         ultimoFalloPintando = ahora;
         System.err.println("[Lobos] Fallo pintando " + getClass().getSimpleName() + " (se cierra la pantalla, el juego sigue): " + t);
         t.printStackTrace();
      }
      class_310 mc = class_310.method_1551();
      mc.execute(() -> {
         if (mc.field_1755 == this) {
            this.method_25419();
         }
      });
   }

   // 1-dic-2026: el mx entero que da Minecraft al pintar viene truncado a su escala y aquí se redondeaba; el clic
   // llega con decimales. Resultado: lo resaltado y lo que se pulsaba no coincidían en el borde de los botones. Ahora
   // los dos salen de la posición real del ratón, igual que compara el clic (>= x y < x + ancho).
   private int ratonX(int mx) {
      try {
         return ratonFino(false, this.k);
      } catch (Throwable t) {
         return (int) Math.floor(mx / this.k);
      }
   }

   private int ratonY(int my) {
      try {
         return ratonFino(true, this.k);
      } catch (Throwable t) {
         return (int) Math.floor(my / this.k);
      }
   }

   // 1-dic-2026: Minecraft no da al clic "píxel real / escala" sino "píxel real * ancho escalado / ancho ventana", y el ancho
   // escalado va redondeado hacia arriba (2560x1440 a escala 3 -> 854, no 853,33; ventana 1920x1009 a escala 3 -> 337). Con
   // "real / escala" el resaltado se desfasaba hasta 1 unidad del clic hacia el borde derecho/inferior. Ahora es la misma cuenta.
   /** Ratón en unidades finas (k = finas -> Minecraft), con la misma cuenta que el clic de Minecraft y floor. */
   public static int ratonFino(boolean vertical, float k) {
      class_310 mc = class_310.method_1551();
      class_1041 w = mc.method_22683();
      double v = vertical
         ? mc.field_1729.method_1604() * w.method_4502() / (double) w.method_4506()
         : mc.field_1729.method_1603() * w.method_4486() / (double) w.method_4489();
      return (int) Math.floor(v / k);
   }

   protected void pintar(class_332 ctx, int mx, int my, float delta) {
      super.method_25394(ctx, mx, my, delta);
   }

   @Override
   public final boolean method_25402(double x, double y, int boton) {
      if (Tutorial.activo()) {
         return Tutorial.clic(x / this.k, y / this.k);
      }
      return clic(x / this.k, y / this.k, boton);
   }

   protected boolean clic(double x, double y, int boton) {
      return super.method_25402(x, y, boton);
   }

   @Override
   public final boolean method_25406(double x, double y, int boton) {
      return soltar(x / this.k, y / this.k, boton);
   }

   protected boolean soltar(double x, double y, int boton) {
      return super.method_25406(x, y, boton);
   }

   @Override
   public final boolean method_25403(double x, double y, int boton, double dx, double dy) {
      return arrastrar(x / this.k, y / this.k, boton, dx / this.k, dy / this.k);
   }

   protected boolean arrastrar(double x, double y, int boton, double dx, double dy) {
      return super.method_25403(x, y, boton, dx, dy);
   }

   @Override
   public final boolean method_25401(double x, double y, double h, double v) {
      if (Tutorial.activo()) {
         return true; // con la guía abierta, la rueda no desplaza lo de debajo
      }
      return rueda(x / this.k, y / this.k, h, v);
   }

   protected boolean rueda(double x, double y, double h, double v) {
      return super.method_25401(x, y, h, v);
   }

   @Override
   public final void method_16014(double x, double y) {
      mover(x / this.k, y / this.k);
   }

   protected void mover(double x, double y) {
      super.method_16014(x, y);
   }

   @Override
   public final boolean method_25405(double x, double y) {
      return super.method_25405(x / this.k, y / this.k);
   }

   /** Empieza a pintar a escala fina encima de una pantalla ajena (k = finas -> Minecraft; w, h en finas). */
   public static void empezarCapa(class_332 ctx, float k, int w, int h) {
      actual = k;
      anchoActual = w;
      altoActual = h;
      ctx.method_51448().method_22903();
      ctx.method_51448().method_22905(k, k, 1F);
   }

   public static void terminarCapa(class_332 ctx) {
      ctx.method_51448().method_22909();
      actual = 1F;
      anchoActual = 0;
      altoActual = 0;
   }

   /** Recorte (scissor) que respeta la escala fina; fuera de una PantallaFina es el normal. */
   public static void recortar(class_332 ctx, int x0, int y0, int x1, int y1) {
      float f = actual;
      if (f == 1F) {
         ctx.method_44379(x0, y0, x1, y1);
      } else {
         ctx.method_44379((int) Math.floor(x0 * f), (int) Math.floor(y0 * f), (int) Math.ceil(x1 * f), (int) Math.ceil(y1 * f));
      }
   }
}
