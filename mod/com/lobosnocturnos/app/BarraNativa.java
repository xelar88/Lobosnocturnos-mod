package com.lobosnocturnos.app;

import com.lobosnocturnos.nucleo.Estilo;
import com.lobosnocturnos.nucleo.Paleta;
import com.lobosnocturnos.nucleo.Rutas;
import com.lobosnocturnos.puente.Menu;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;

/**
 * Barra lateral nativa del receptor, con el aspecto del menú de siempre del clan (iconos de objetos de
 * Minecraft y la letra del juego). Las pestañas las da el worker (puente.Menu, con caché); la web pone el lado y
 * las cifras. Arriba las secciones, abajo los útiles. Ajustes y Cerrar los pone siempre el mod, aunque la web no responda: desde aquí siempre se llega a
 * Ajustes y siempre se puede salir. El icono «lobos:cara» es la cara del jugador.
 */
final class BarraNativa {
   static final int ANCHO = 118;
   private static final int CAB = 24, ALTO_SECCION = 20, ALTO_UTIL = 18, HUECO = 3;
   static final Menu.Entrada AJUSTES = new Menu.Entrada("ajustes", "Ajustes", "minecraft:comparator", null, null, "ajustes", 900, 0, null);
   static final Menu.Entrada CERRAR = new Menu.Entrada("cerrar", "Cerrar", "minecraft:barrier", null, null, "cerrar", 1000, 0, null);
   /** 3-dic-2026: pulsar el logo de arriba abre el tutorial de la web (evento «ir» con acción «tutorial»). */
   static final Menu.Entrada TUTORIAL = new Menu.Entrada("tutorial", "Tutorial de la app", null, null, null, "tutorial", 0, 0, null);

   private record Zona(int x0, int y0, int x1, int y1, Menu.Entrada e) {
      boolean dentro(double x, double y) {
         return x >= this.x0 && x < this.x1 && y >= this.y0 && y < this.y1;
      }
   }

   private final List<Zona> zonas = new ArrayList<>();
   private String ayuda;

   /** Pinta la barra entre x0 y x1, de arriba abajo. activa = id de la sección que la web dice estar enseñando. */
   void pintar(class_332 ctx, int x0, int x1, int alto, boolean derecha, Menu.Datos d, String viendo, boolean apagada, int mx, int my) {
      class_327 f = class_310.method_1551().field_1772;
      this.zonas.clear();
      this.ayuda = null;
      Estilo.relleno(ctx, x0, 0, x1, alto, 0, Paleta.FONDO);
      ctx.method_25294(derecha ? x0 : x1 - 1, 0, derecha ? x0 + 1 : x1, alto, Paleta.BORDE);
      ctx.method_25294(x0 + 5, 1, x1 - 5, 2, Paleta.BRILLO);
      boolean sobreLogo = !apagada && mx >= x0 + 2 && mx < x1 - 2 && my >= 2 && my < CAB - 1;
      if (sobreLogo) {
         Estilo.fila(ctx, x0 + 2, 2, x1 - 2, CAB - 1, false, true);
         this.ayuda = "Ver el tutorial de la app";
      }
      if (!apagada) {
         this.zonas.add(new Zona(x0 + 2, 2, x1 - 2, CAB - 1, TUTORIAL));
      }
      ctx.method_25293(Rutas.WATERMARK, x0 + 6, 5, 14, 14, 0, 0, 256, 256, 256, 256);
      ctx.method_51433(f, f.method_27523("Lobos Nocturnos", x1 - x0 - 28), x0 + 23, 8, Paleta.TITULO, false);
      Estilo.separador(ctx, x0 + 5, x1 - 5, CAB);

      List<Menu.Entrada> secciones = d.secciones();
      int y = CAB + 5;
      for (Menu.Entrada e : secciones) {
         if (y + ALTO_SECCION > alto - 8 * (ALTO_UTIL + HUECO)) {
            break; // ventana muy baja: se cortan secciones antes que los útiles (Ajustes y Cerrar siempre caben)
         }
         boolean act = activa(e, viendo);
         fila(ctx, f, x0 + 4, y, x1 - 4, ALTO_SECCION, e, act, apagada, mx, my, 12);
         y += ALTO_SECCION + HUECO;
      }

      // útiles abajo: los de la web y luego Ajustes y Cerrar (los del mod), de abajo arriba
      List<Menu.Entrada> abajo = new ArrayList<>();
      boolean conAjustes = false, conCerrar = false;
      for (Menu.Entrada e : d.utiles()) {
         conAjustes |= "ajustes".equals(e.accion());
         conCerrar |= "cerrar".equals(e.accion());
         abajo.add(e);
      }
      if (!conAjustes) {
         abajo.add(AJUSTES);
      }
      if (!conCerrar) {
         abajo.add(CERRAR);
      }
      int yu = alto - 6 - abajo.size() * (ALTO_UTIL + HUECO) + HUECO;
      yu = Math.max(yu, y + 4);
      Estilo.separador(ctx, x0 + 5, x1 - 5, yu - 5);
      for (Menu.Entrada e : abajo) {
         boolean nativa = e.nativa();
         fila(ctx, f, x0 + 4, yu, x1 - 4, ALTO_UTIL, e, !nativa && activa(e, viendo), apagada && !nativa, mx, my, 11);
         yu += ALTO_UTIL + HUECO;
      }
      if (this.ayuda != null) {
         Estilo.tooltip(ctx, List.of(this.ayuda), mx, my);
      }
   }

   private void fila(class_332 ctx, class_327 f, int x0, int y0, int x1, int h, Menu.Entrada e, boolean act, boolean apagada,
                     int mx, int my, int tamIcono) {
      boolean hov = !act && !apagada && mx >= x0 && mx < x1 && my >= y0 && my < y0 + h;
      Estilo.fila(ctx, x0, y0, x1, y0 + h, act, hov);
      int iy = y0 + (h - tamIcono) / 2;
      if ("lobos:cara".equals(e.icono())) {
         try {
            com.lobosnocturnos.chat.Caras.dibujar(ctx, class_310.method_1551().method_1548().method_1676(), x0 + 4, iy, tamIcono);
         } catch (Throwable ignorado) {
         }
      } else {
         Estilo.icono(ctx, e.icono(), e.respaldo(), x0 + 4, iy, tamIcono);
      }
      int tx = x0 + 8 + tamIcono;
      int fin = x1 - 4;
      // a la derecha: el contador (no leídos) o el valor (saldo)
      if (e.contador() > 0) {
         String n = e.contador() > 99 ? "99+" : Integer.toString(e.contador());
         int w = f.method_1727(n) + 6;
         Estilo.relleno(ctx, fin - w, y0 + (h - 10) / 2, fin, y0 + (h - 10) / 2 + 10, 3, Paleta.MORADO);
         ctx.method_51433(f, n, fin - w + 3, y0 + (h - 8) / 2 + 1, Paleta.TEXTO_SOBRE, false);
         fin -= w + 3;
      } else if (e.valor() != null) {
         int w = f.method_1727(e.valor());
         if (f.method_1727(e.nombre()) + 6 + w > fin - tx) {
            // no caben los dos (el saldo): solo la cifra, y el nombre en la ayuda
            ctx.method_51433(f, e.valor(), tx, y0 + (h - 8) / 2 + 1, Estilo.ORO, false);
            if (hov) {
               this.ayuda = e.nombre();
            }
            if (!apagada) {
               this.zonas.add(new Zona(x0, y0, x1, y0 + h, e));
            }
            return;
         }
         ctx.method_51433(f, e.valor(), fin - w, y0 + (h - 8) / 2 + 1, Estilo.ORO, false);
         fin -= w + 6;
      }
      int col = apagada ? Paleta.TENUE : act ? Paleta.TEXTO_SOBRE : hov ? Paleta.TITULO : Paleta.CUERPO;
      String t = e.nombre();
      if (f.method_1727(t) > fin - tx) {
         t = f.method_27523(t, Math.max(0, fin - tx - 6)) + "…";
         if (hov) {
            this.ayuda = e.nombre();
         }
      }
      ctx.method_51433(f, t, tx, y0 + (h - 8) / 2 + 1, col, false);
      if (!apagada) {
         this.zonas.add(new Zona(x0, y0, x1, y0 + h, e));
      }
   }

   /** La sección está a la vista si la ruta que enseña la web empieza por la suya o por "#/" + su id. */
   static boolean activa(Menu.Entrada e, String viendo) {
      if (viendo == null || viendo.isEmpty()) {
         return false;
      }
      // lo mismo que antes con v = "#" + viendo (sin el # si ya lo trae), pero sin crear cadenas: se llama por
      // fila y frame (6.0.1)
      int o = viendo.charAt(0) == '#' ? 1 : 0, n = viendo.length();
      String id = e.id();
      if (n > o && viendo.charAt(o) == '/' && viendo.startsWith(id, o + 1)) {
         int f = o + 1 + id.length();
         if (f == n || viendo.charAt(f) == '/' || viendo.charAt(f) == '?') {
            return true;
         }
      }
      String r = e.ruta();
      if (r == null || r.isEmpty() || r.charAt(0) != '#') {
         return false; // v siempre empieza por #
      }
      int lr = r.length() - 1, resto = n - o;
      return resto >= lr && viendo.regionMatches(o, r, 1, lr) && (resto == lr || viendo.charAt(o + lr) == '/');
   }

   /** La entrada bajo el ratón, o null. */
   Menu.Entrada en(double x, double y) {
      for (Zona z : this.zonas) {
         if (z.dentro(x, y)) {
            return z.e;
         }
      }
      return null;
   }
}
