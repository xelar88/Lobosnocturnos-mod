package com.lobosnocturnos.criadores;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.class_2561;
import net.minecraft.class_327;
import net.minecraft.class_332;

/**
 * Interfaz en modo inmediato para el Centro de crianza: cada fotograma se dibuja todo y se apuntan
 * las zonas clicables (con su ayuda); el clic y la rueda usan las zonas del último fotograma. Así la
 * geometría que se pinta y la que se pulsa es siempre la misma (sin tablas de coordenadas aparte).
 */
final class Ui {
   static final int ALTO_BOTON = 20;
   static final int ALTO_CHIP = 16;
   static final int BARRA = 4;

   private record Zona(int x0, int y0, int x1, int y1, Runnable accion, List<String> ayuda, Runnable derecha) {
      boolean dentro(double x, double y) {
         return x >= x0 && y >= y0 && x < x1 && y < y1;
      }
   }

   private record ZonaScroll(int x, int y, int w, int h, String clave) {
   }

   static class_332 ctx;
   static class_327 f;
   static int mx;
   static int my;
   private static final List<Zona> zonas = new ArrayList<>();
   private static final List<ZonaScroll> scrolls = new ArrayList<>();
   private static final Map<String, Integer> scroll = new HashMap<>();
   private static final Map<String, Integer> maximo = new HashMap<>();
   /** Recorte actual {x0, y0, x1, y1} o null. */
   private static int[] clip;

   private Ui() {
   }

   /** Pantalla que pintó las zonas actuales (el Centro o el PC): un clic solo usa las suyas. */
   private static Object dueno;

   static void empezar(class_332 c, class_327 fuente, int ratonX, int ratonY, Object quien) {
      dueno = quien;
      ctx = c;
      f = fuente;
      mx = ratonX;
      my = ratonY;
      zonas.clear();
      scrolls.clear();
      clip = null;
   }

   /** Ayuda del control bajo el ratón (encima de todo). */
   static void terminar() {
      for (int i = zonas.size() - 1; i >= 0; i--) {
         Zona z = zonas.get(i);
         if (z.dentro(mx, my)) {
            if (z.ayuda != null && !z.ayuda.isEmpty()) {
               List<String> l = new ArrayList<>();
               for (String s : z.ayuda) {
                  l.addAll(lineas(s, 220));
               }
               com.lobosnocturnos.nucleo.Estilo.tooltip(ctx, l, mx, my);
            }
            return;
         }
      }
   }

   // ---------------------------------------------------------------- entrada

   static boolean clic(double x, double y, Object quien) {
      if (quien != dueno) {
         return false;
      }
      for (int i = zonas.size() - 1; i >= 0; i--) {
         Zona z = zonas.get(i);
         if (z.dentro(x, y)) {
            if (z.accion != null) {
               if (z.ayuda != null && !z.ayuda.isEmpty()) {
                  Registro.log("clic: " + z.ayuda.get(0));
               }
               z.accion.run();
               return true;
            }
            // sin acción (botón apagado, solo ayuda): sigue mirando debajo; si una ventana tapa el PC, ella se lo queda
         }
      }
      return false;
   }

   static boolean rueda(double x, double y, double dy, Object quien) {
      if (quien != dueno) {
         return false;
      }
      for (int i = scrolls.size() - 1; i >= 0; i--) {
         ZonaScroll s = scrolls.get(i);
         if (x >= s.x && y >= s.y && x < s.x + s.w && y < s.y + s.h) {
            int max = maximo.getOrDefault(s.clave, 0);
            int v = scroll.getOrDefault(s.clave, 0) - (int) Math.round(dy * 24);
            scroll.put(s.clave, Math.max(0, Math.min(max, v)));
            return true;
         }
      }
      return false;
   }

   // 1-dic-2026: para que el clic derecho/central, la rueda y el resaltado de los huecos no atraviesen las ventanas y
   // paneles del mod y lleguen al PC de debajo.
   /** true si (x, y) cae en alguna zona (con o sin acción) del último fotograma de "quien". */
   static boolean tapa(double x, double y, Object quien) {
      if (quien != dueno) {
         return false;
      }
      for (Zona z : zonas) {
         if (z.dentro(x, y)) {
            return true;
         }
      }
      return false;
   }

   /** Recorte vigente {x0, y0, x1, y1} o null (para que una caja de texto recortada no reciba clics fuera de la vista). */
   static int[] recorte() {
      return clip;
   }

   static int desplazamiento(String clave) {
      return scroll.getOrDefault(clave, 0);
   }

   static void reiniciarScroll(String clave) {
      scroll.remove(clave);
   }

   /** Desplaza una vista (al arrastrar cerca de su borde), dentro de sus límites. */
   static void desplazar(String clave, int d) {
      int max = maximo.getOrDefault(clave, 0);
      scroll.put(clave, Math.max(0, Math.min(max, desplazamiento(clave) + d)));
   }

   // ---------------------------------------------------------------- zonas y recorte

   static boolean encima(int x, int y, int w, int h) {
      if (clip != null && (mx < clip[0] || my < clip[1] || mx >= clip[2] || my >= clip[3])) {
         return false;
      }
      return mx >= x && my >= y && mx < x + w && my < y + h;
   }

   static void zona(int x, int y, int w, int h, Runnable accion, String... ayuda) {
      int x0 = x;
      int y0 = y;
      int x1 = x + w;
      int y1 = y + h;
      if (clip != null) {
         x0 = Math.max(x0, clip[0]);
         y0 = Math.max(y0, clip[1]);
         x1 = Math.min(x1, clip[2]);
         y1 = Math.min(y1, clip[3]);
      }
      if (x1 <= x0 || y1 <= y0) {
         return;
      }
      zonas.add(new Zona(x0, y0, x1, y1, accion, ayuda == null || ayuda.length == 0 ? null : List.of(ayuda), derechaPendiente));
      derechaPendiente = null;
   }

   private static Runnable derechaPendiente;

   /** Como zona(), con una acción para el clic derecho. */
   static void zonaDoble(int x, int y, int w, int h, Runnable izquierda, Runnable derecha, String... ayuda) {
      derechaPendiente = derecha;
      zona(x, y, w, h, izquierda, ayuda);
      derechaPendiente = null;
   }

   /** Clic derecho: la zona de arriba que lo tenga. true = consumido. */
   static boolean clicDerecho(double x, double y, Object quien) {
      if (quien != dueno) {
         return false;
      }
      for (int i = zonas.size() - 1; i >= 0; i--) {
         Zona z = zonas.get(i);
         if (z.dentro(x, y)) {
            if (z.derecha != null) {
               z.derecha.run();
               return true;
            }
            return false;
         }
      }
      return false;
   }

   static void recortar(int x, int y, int w, int h) {
      clip = new int[]{x, y, x + w, y + h};
      com.lobosnocturnos.nucleo.PantallaFina.recortar(ctx, x, y, x + w, y + h);
   }

   static void sinRecorte() {
      clip = null;
      ctx.method_44380();
   }

   /** true si [y, y+h] se ve dentro del recorte actual (para no dibujar filas fuera de la vista). */
   static boolean visible(int y, int h) {
      return clip == null || (y + h > clip[1] && y < clip[3]);
   }

   /**
    * Registra una vista con rueda y pinta su barra. alto = alto total del contenido.
    */
   static void vistaScroll(String clave, int x, int y, int w, int h, int alto) {
      int max = Math.max(0, alto - h);
      maximo.put(clave, max);
      if (desplazamiento(clave) > max) {
         scroll.put(clave, max);
      }
      scrolls.add(new ZonaScroll(x, y, w, h, clave));
      if (max > 0) {
         com.lobosnocturnos.nucleo.Estilo.scroll(ctx, x + w - 3, y, h, alto, desplazamiento(clave));
      }
   }

   // ---------------------------------------------------------------- controles

   static int anchoBoton(String texto) {
      return Math.max(64, f.method_1727(texto) + 16);
   }

   static int anchoChip(String texto) {
      return Math.max(ALTO_CHIP, f.method_1727(texto) + 12);
   }

   static void boton(int x, int y, int w, int h, String texto, int color, boolean habilitado, Runnable accion, String... ayuda) {
      boolean hover = habilitado && encima(x, y, w, h);
      com.lobosnocturnos.nucleo.Estilo.Tipo t = color == Paleta.MORADO ? com.lobosnocturnos.nucleo.Estilo.Tipo.PRINCIPAL : color == Paleta.AMBAR ? com.lobosnocturnos.nucleo.Estilo.Tipo.AVISO
         : color == Paleta.ROJO ? com.lobosnocturnos.nucleo.Estilo.Tipo.PELIGRO : color == Paleta.VERDE ? com.lobosnocturnos.nucleo.Estilo.Tipo.ELEGIDO : com.lobosnocturnos.nucleo.Estilo.Tipo.NORMAL;
      com.lobosnocturnos.nucleo.Estilo.boton(ctx, x, y, w, h, texto, t, hover, habilitado);
      zona(x, y, w, h, habilitado ? accion : null, ayuda);
   }

   /** Botón ámbar "Confirmar" (la acción grande espera un segundo clic). */
   static void botonConfirmar(int x, int y, int w, int h, Runnable accion, String... ayuda) {
      com.lobosnocturnos.nucleo.Estilo.boton(ctx, x, y, w, h, "Confirmar", com.lobosnocturnos.nucleo.Estilo.Tipo.AVISO, encima(x, y, w, h), true);
      zona(x, y, w, h, accion, ayuda);
   }

   static void chip(int x, int y, int w, int h, String texto, boolean activo, boolean habilitado, Runnable accion, String... ayuda) {
      boolean hover = habilitado && encima(x, y, w, h);
      if (activo) {
         com.lobosnocturnos.nucleo.Estilo.caja(ctx, x, y, x + w, y + h, com.lobosnocturnos.nucleo.Estilo.mezcla(com.lobosnocturnos.nucleo.Paleta.BOTON, Paleta.MORADO, hover ? 0.70F : 0.55F), Paleta.MORADO);
      } else if (hover) {
         com.lobosnocturnos.nucleo.Estilo.caja(ctx, x, y, x + w, y + h, Paleta.CHIP_HOVER, com.lobosnocturnos.nucleo.Paleta.BORDE_HOVER);
      } else {
         com.lobosnocturnos.nucleo.Estilo.relleno(ctx, x, y, x + w, y + h, habilitado ? Paleta.CHIP : Paleta.FONDO_2);
      }
      int tw = f.method_1727(texto);
      int color = activo ? com.lobosnocturnos.nucleo.Paleta.TEXTO_SOBRE : habilitado ? Paleta.CUERPO : Paleta.TENUE;
      ctx.method_51433(f, texto, x + (w - tw) / 2, y + (h - 8) / 2, color, false);
      zona(x, y, w, h, habilitado ? accion : null, ayuda);
   }

   static void texto(String s, int x, int y, int color) {
      ctx.method_51433(f, s, x, y, color, false);
   }

   static void titulo(String s, int x, int y, int w) {
      ctx.method_51433(f, s, x, y, Paleta.MORADO_TX, false);
      ctx.method_25294(x, y + 10, x + w, y + 11, Paleta.BORDE);
   }

   /** Texto con salto de línea por palabras. Devuelve el alto ocupado (10 px por línea). */
   static int parrafo(String s, int x, int y, int w, int color) {
      List<String> l = lineas(s, w);
      for (int i = 0; i < l.size(); i++) {
         if (visible(y + i * 10, 10)) {
            ctx.method_51433(f, l.get(i), x, y + i * 10, color, false);
         }
      }
      return l.size() * 10;
   }

   static int altoParrafo(String s, int w) {
      return lineas(s, w).size() * 10;
   }

   /** Parte un texto en líneas que quepan en w; una palabra más larga que la línea se corta por letras. */
   static List<String> lineas(String s, int w) {
      return lineasCon(f, s, w);
   }

   static List<String> lineasCon(class_327 f, String s, int w) {
      List<String> out = new ArrayList<>();
      if (s == null || s.isEmpty()) {
         out.add("");
         return out;
      }
      for (String parrafo : s.split("\n", -1)) {
         StringBuilder linea = new StringBuilder();
         for (String palabra : parrafo.split(" ")) {
            String prueba = linea.length() == 0 ? palabra : linea + " " + palabra;
            if (f.method_1727(prueba) <= w) {
               linea.setLength(0);
               linea.append(prueba);
               continue;
            }
            if (linea.length() > 0) {
               out.add(linea.toString());
               linea.setLength(0);
            }
            String resto = palabra;
            while (f.method_1727(resto) > w && resto.length() > 1) {
               int n = resto.length() - 1;
               while (n > 1 && f.method_1727(resto.substring(0, n)) > w) {
                  n--;
               }
               out.add(resto.substring(0, n));
               resto = resto.substring(n);
            }
            linea.append(resto);
         }
         out.add(linea.toString());
      }
      return out;
   }

   /** Coloca controles de izquierda a derecha y salta de fila cuando no caben. */
   static final class Flujo {
      private final int x0;
      private final int ancho;
      private final int alto;
      private final int sep;
      private int x;
      private int y;
      private boolean vacio = true;

      Flujo(int x, int y, int ancho, int alto, int sep) {
         this.x0 = x;
         this.x = x;
         this.y = y;
         this.ancho = ancho;
         this.alto = alto;
         this.sep = sep;
      }

      /** Posición {x, y} para un control de ancho w. */
      int[] siguiente(int w) {
         if (!vacio && x + w > x0 + ancho) {
            x = x0;
            y += alto + sep;
         }
         int[] r = {x, y};
         x += w + sep;
         vacio = false;
         return r;
      }

      int altoTotal(int yInicio) {
         return vacio ? 0 : y + alto - yInicio;
      }
   }
}
