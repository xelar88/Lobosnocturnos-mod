package com.lobosnocturnos.nucleo;

import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_437;

/**
 * Cuanto tiempo se lleva la app de cada frame y de cada tick. Apagado no mide nada (solo un if).
 * Se enciende con /lobos rendimiento (el comando lo registra arranque.Comandos): recuadro arriba a la izquierda con FPS, RAM y el coste de
 * cada parte (ms por segundo de juego y pico del ultimo segundo). /lobos rendimiento log lo vuelca al log.
 */
public final class Medidor {
   public enum Zona {
      HUD("HUD (marcas del PC)"),
      TICK("Tick (clan)"),
      CHAT("Leer chat"),
      VENTANA("Ventanas Lobos"),
      PC("PC de Cobblemon (total)"),
      AVISTAMIENTOS("Avistamientos"),
      CRIADORES_TICK("Tick del PC (mover, nuevos)"),
      MARCAS_MUNDO("IVs sobre sacados"),
      MARCAS_HUD("IVs junto al equipo"),
      NAVEGADOR("Navegador (app web)"),
      CEF_SUBIDA("Navegador (subida a GPU)");

      final String nombre;

      Zona(String nombre) {
         this.nombre = nombre;
      }
   }

   private static volatile boolean activo = false;
   private static final int N = Zona.values().length;
   private static final long[] acum = new long[N], pico = new long[N];
   private static final int[] veces = new int[N];
   private static final double[] msSeg = new double[N], picoMs = new double[N];
   private static final int[] vecesSeg = new int[N];
   private static long inicioSeg = 0L;
   private static final long[] inicioPantalla = new long[1];

   private Medidor() {
   }

   /** /lobos rendimiento: enciende o apaga el recuadro. Devuelve el estado nuevo. */
   public static boolean alternar() {
      activo = !activo;
      return activo;
   }

   public static void arrancar() {
      HudRenderCallback.EVENT.register((ctx, delta) -> {
         if (activo) {
            cerrarSegundo();
            pintar(ctx);
         }
      });

      // tiempo de render de nuestras pantallas y del PC de Cobblemon (que incluye lo que le pinta encima Criadores)
      ScreenEvents.AFTER_INIT.register((mc, pantalla, w, h) -> {
         Zona z = zonaDe(pantalla);
         if (z == null) {
            return;
         }
         ScreenEvents.beforeRender(pantalla).register((s, ctx, mx, my, d) -> inicioPantalla[0] = activo ? System.nanoTime() : 0L);
         ScreenEvents.afterRender(pantalla).register((s, ctx, mx, my, d) -> {
            fin(z, inicioPantalla[0]);
            if (activo) {
               cerrarSegundo();
               pintar(ctx); // con una pantalla abierta el HUD queda debajo: se pinta encima
            }
         });
      });
   }

   private static Zona zonaDe(class_437 p) {
      String n = p.getClass().getName();
      if (n.startsWith("com.lobosnocturnos.")) {
         return Zona.VENTANA;
      }
      return n.contains("PCGUI") ? Zona.PC : null;
   }

   /** Marca de inicio; 0 si el medidor esta apagado (y entonces fin() no hace nada). */
   public static long empieza() {
      return activo ? System.nanoTime() : 0L;
   }

   public static void fin(Zona z, long t0) {
      if (t0 == 0L) {
         return;
      }
      long d = System.nanoTime() - t0;
      int i = z.ordinal();
      synchronized (acum) {
         acum[i] += d;
         veces[i]++;
         if (d > pico[i]) {
            pico[i] = d;
         }
      }
   }

   private static void cerrarSegundo() {
      long ahora = System.currentTimeMillis();
      if (inicioSeg == 0L) {
         inicioSeg = ahora;
         return;
      }
      long dur = ahora - inicioSeg;
      if (dur < 1000L) {
         return;
      }
      synchronized (acum) {
         for (int i = 0; i < N; i++) {
            msSeg[i] = acum[i] / 1e6 * 1000.0 / dur;
            picoMs[i] = pico[i] / 1e6;
            vecesSeg[i] = veces[i];
            acum[i] = 0L;
            pico[i] = 0L;
            veces[i] = 0;
         }
      }
      inicioSeg = ahora;
   }

   private static void pintar(class_332 ctx) {
      class_310 mc = class_310.method_1551();
      class_327 f = mc.field_1772;
      Runtime rt = Runtime.getRuntime();
      long usada = (rt.totalMemory() - rt.freeMemory()) >> 20, max = rt.maxMemory() >> 20;
      int x = 4, y = 4, w = 210, h = 26 + N * 10;
      ctx.method_51448().method_22903();
      ctx.method_51448().method_46416(0, 0, 500);
      ctx.method_25294(x - 2, y - 2, x + w, y + h, 0xC0101018);
      ctx.method_51433(f, "Lobos Nocturnos · rendimiento", x, y, Paleta.AMBAR, false);
      ctx.method_51433(f, mc.method_47599() + " FPS · RAM " + usada + "/" + max + " MB", x, y + 11, 0xFFDDDEE1, false);
      y += 24;
      for (Zona z : Zona.values()) {
         int i = z.ordinal();
         String v = String.format(java.util.Locale.ROOT, "%.2f ms/s  pico %.2f", msSeg[i], picoMs[i]);
         int col = msSeg[i] > 50 ? 0xFFFF5252 : msSeg[i] > 10 ? Paleta.AMBAR : 0xFFB0B0B0;
         ctx.method_51433(f, z.nombre, x, y, 0xFFD0D0D0, false);
         ctx.method_51433(f, v, x + w - 4 - f.method_1727(v), y, col, false);
         y += 10;
      }
      ctx.method_51448().method_22909();
   }

   /** /lobos rendimiento log: vuelca el último segundo al log. */
   public static void volcar() {
      StringBuilder sb = new StringBuilder("[Lobos] Rendimiento (ultimo segundo):");
      sb.append(" FPS=").append(class_310.method_1551().method_47599());
      for (Zona z : Zona.values()) {
         int i = z.ordinal();
         sb.append(String.format(java.util.Locale.ROOT, " | %s %.2f ms/s pico %.2f x%d", z.nombre, msSeg[i], picoMs[i], vecesSeg[i]));
      }
      System.out.println(sb);
   }
}
