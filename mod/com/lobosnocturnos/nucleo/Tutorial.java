package com.lobosnocturnos.nucleo;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;

/**
 * Tutorial guiado: oscurece todo menos el elemento del paso (con borde dorado que parpadea) y enseña una
 * tarjeta con el texto, los puntos de progreso y Siguiente / Saltar / ◀. Las pantallas apuntan cada
 * fotograma dónde está cada elemento con marcar(clave, ...); todo en unidades finas.
 */
public final class Tutorial {
   /** alEntrar (opcional): se ejecuta al llegar al paso, p. ej. para abrir la pestaña de la que habla. */
   public record Paso(String clave, String titulo, String texto, Runnable alEntrar) {
      public Paso(String clave, String titulo, String texto) {
         this(clave, titulo, texto, null);
      }
   }

   private static List<Paso> pasos;
   private static int actual;
   private static Runnable alTerminar;
   private static final Map<String, int[]> SITIOS = new HashMap<>();
   private static final int[][] BOTONES = new int[3][];

   private Tutorial() {
   }

   public static boolean activo() {
      return pasos != null;
   }

   public static void empezar(List<Paso> p, Runnable fin) {
      if (p == null || p.isEmpty()) {
         return; // sin pasos, dibujar() fallaría en cada fotograma
      }
      pasos = p;
      actual = 0;
      alTerminar = fin;
      SITIOS.clear(); // nada de sitios de otra pantalla: cada una marca los suyos al pintarse
      entrar();
   }

   private static void entrar() {
      Runnable r = pasos == null ? null : pasos.get(actual).alEntrar();
      if (r != null) {
         try {
            r.run();
         } catch (Throwable e) {
            System.err.println("[Lobos] tutorial: " + e);
         }
      }
   }

   private static void terminar() {
      pasos = null;
      Runnable r = alTerminar;
      alTerminar = null;
      if (r != null) {
         r.run();
      }
   }

   /** Dónde está ahora el elemento de un paso (unidades finas). */
   public static void marcar(String clave, int x, int y, int w, int h) {
      if (pasos != null) {
         SITIOS.put(clave, new int[]{x, y, w, h});
      }
   }

   public static void dibujar(class_332 ctx, int ancho, int alto) {
      if (pasos == null) {
         return;
      }
      class_327 f = class_310.method_1551().field_1772;
      Paso p = pasos.get(actual);
      int[] r = SITIOS.get(p.clave());
      ctx.method_51448().method_22903();
      ctx.method_51448().method_46416(0F, 0F, 900F);
      int velo = 0xB8000000;
      if (r != null) {
         int x0 = r[0] - 3, y0 = r[1] - 3, x1 = r[0] + r[2] + 3, y1 = r[1] + r[3] + 3;
         ctx.method_25294(0, 0, ancho, y0, velo);
         ctx.method_25294(0, y1, ancho, alto, velo);
         ctx.method_25294(0, y0, x0, y1, velo);
         ctx.method_25294(x1, y0, ancho, y1, velo);
         int c = (System.currentTimeMillis() / 450) % 2 == 0 ? Estilo.ORO : 0xFFB9883C;
         Estilo.borde(ctx, x0, y0, x1, y1, c);
      } else {
         ctx.method_25294(0, 0, ancho, alto, velo);
      }
      int w = 200;
      List<String> lineas = partir(f, p.texto(), w - 14);
      int h = 22 + lineas.size() * 10 + 34;
      int x, y;
      if (r == null) {
         x = (ancho - w) / 2;
         y = (alto - h) / 2;
      } else {
         x = Math.max(4, Math.min(ancho - w - 4, r[0]));
         y = r[1] + r[3] + 10;
         if (y + h > alto - 4) {
            y = Math.max(4, r[1] - h - 10);
         }
      }
      Estilo.ventana(ctx, x, y, x + w, y + h, 0);
      ctx.method_51433(f, p.titulo(), x + 7, y + 7, Estilo.ORO, false);
      for (int i = 0; i < lineas.size(); i++) {
         ctx.method_51433(f, lineas.get(i), x + 7, y + 22 + i * 10, Paleta.CUERPO, false);
      }
      int py = y + h - 26;
      for (int i = 0; i < pasos.size(); i++) {
         int dx = x + 7 + i * 7;
         Estilo.relleno(ctx, dx, py - 6, dx + 4, py - 2, 1, i == actual ? Paleta.MORADO : 0x50FFFFFF);
      }
      boolean ultimo = actual == pasos.size() - 1;
      BOTONES[0] = new int[]{x + 7, py, 18, 16};
      BOTONES[1] = new int[]{x + w - 7 - 70 - 4 - 50, py, 50, 16};
      BOTONES[2] = new int[]{x + w - 7 - 70, py, 70, 16};
      Estilo.boton(ctx, x + 7, py, 18, 16, "◀", Estilo.Tipo.FANTASMA, false, actual > 0);
      Estilo.boton(ctx, BOTONES[1][0], py, 50, 16, "Saltar", Estilo.Tipo.FANTASMA, false, true);
      Estilo.boton(ctx, BOTONES[2][0], py, 70, 16, ultimo ? "Empezar" : "Siguiente", Estilo.Tipo.PRINCIPAL, false, true);
      ctx.method_51448().method_22909();
   }

   /** Corta en líneas por palabras (y por saltos de línea del texto). */
   static List<String> partir(class_327 f, String texto, int ancho) {
      List<String> out = new java.util.ArrayList<>();
      for (String parrafo : texto.split("\n")) {
         StringBuilder linea = new StringBuilder();
         for (String palabra : parrafo.split(" ")) {
            String prueba = linea.length() == 0 ? palabra : linea + " " + palabra;
            if (f.method_1727(prueba) > ancho && linea.length() > 0) {
               out.add(linea.toString());
               linea = new StringBuilder(palabra);
            } else {
               linea = new StringBuilder(prueba);
            }
         }
         out.add(linea.toString());
      }
      return out;
   }

   /** Clic en unidades finas: con el tutorial abierto se lo queda siempre (true). */
   private static long ultimoClic;

   public static boolean clic(double x, double y) {
      if (pasos == null) {
         return false;
      }
      for (int i = 0; i < 3; i++) {
         int[] b = BOTONES[i];
         if (b != null && x >= b[0] && x < b[0] + b[2] && y >= b[1] && y < b[1] + b[3]) {
            // 1-dic-2026: un doble clic avanzaba (o retrocedía) dos pasos: el segundo clic seguido no cuenta
            long ahora = System.currentTimeMillis();
            if (ahora - ultimoClic < 300L) {
               return true;
            }
            ultimoClic = ahora;
            if (i == 0 && actual > 0) {
               actual--;
               entrar();
            } else if (i == 1) {
               terminar();
            } else if (i == 2) {
               if (actual < pasos.size() - 1) {
                  actual++;
                  entrar();
               } else {
                  terminar();
               }
            }
            return true;
         }
      }
      return true;
   }

   public static void cancelar() {
      pasos = null;
      alTerminar = null;
   }
}
