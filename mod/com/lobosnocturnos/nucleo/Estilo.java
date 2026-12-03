package com.lobosnocturnos.nucleo;

import net.minecraft.class_1799;
import net.minecraft.class_2960;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_4587;
import net.minecraft.class_7923;

/**
 * Aspecto de la app: superficies semitransparentes con esquinas suavizadas, borde oscuro de 1 px y un
 * brillo interior arriba; todo derivado de dos colores del tema (base y acento). Sin texturas: rellenos.
 */
public final class Estilo {
   public enum Tipo { NORMAL, PRINCIPAL, PELIGRO, AVISO, ELEGIDO, FANTASMA }

   public static final int SEPARADOR = 0x26FFFFFF;
   public static final int SOMBRA = 0x50000000;
   public static final int VERDE = 0xFF6CC982;
   public static final int ROJO = 0xFFFB8C8A;
   public static final int ORO = 0xFFDCA83C;
   public static final int AZUL = 0xFF74B4FF;

   private Estilo() {
   }

   // ------------------------------------------------------------------ color

   /** Mezcla hacia blanco (f > 0) o hacia negro (f < 0) sin tocar el alfa. */
   public static int tono(int c, float f) {
      int a = c >>> 24, r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
      int o = f >= 0 ? 255 : 0;
      float k = Math.abs(f);
      r = Math.round(r + (o - r) * k);
      g = Math.round(g + (o - g) * k);
      b = Math.round(b + (o - b) * k);
      return (a << 24) | (r << 16) | (g << 8) | b;
   }

   /** Interpola el RGB de a hacia b (t = 0..1) y deja el alfa de a. */
   public static int mezcla(int a, int b, float t) {
      int r = Math.round(((a >> 16) & 0xFF) + ((((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t));
      int g = Math.round(((a >> 8) & 0xFF) + ((((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t));
      int bl = Math.round((a & 0xFF) + (((b & 0xFF) - (a & 0xFF)) * t));
      return (a & 0xFF000000) | (r << 16) | (g << 8) | bl;
   }

   public static int alfa(int c, int a) {
      return (a << 24) | (c & 0xFFFFFF);
   }

   public static boolean claro(int c) {
      float l = (0.299F * ((c >> 16) & 0xFF) + 0.587F * ((c >> 8) & 0xFF) + 0.114F * (c & 0xFF)) / 255F;
      return l > 0.55F;
   }

   // ------------------------------------------------------------------ formas

   /** Radio de esquina por defecto (botones, filas, chips) y de ventanas. */
   public static final int RADIO = 3, RADIO_VENTANA = 5;

   /** Cuánto se mete la fila i (0 = la de arriba) en una esquina redonda de radio r. */
   private static int metido(int r, int i) {
      double d = r - i - 0.5;
      return r - (int) Math.round(Math.sqrt(Math.max(0, r * r - d * d)));
   }

   /** metido(r, i) ya calculado (sqrt y round por fila y frame, antes): METIDO[r][i] para r hasta 16. */
   private static final int[][] METIDO = new int[17][];

   static {
      for (int r = 0; r < METIDO.length; r++) {
         METIDO[r] = new int[r];
         for (int i = 0; i < r; i++) {
            METIDO[r][i] = metido(r, i);
         }
      }
   }

   private static int met(int r, int i) {
      return r < METIDO.length ? METIDO[r][i] : metido(r, i);
   }

   private static int radio(int r, int x0, int y0, int x1, int y1) {
      return Math.max(0, Math.min(r, Math.min((x1 - x0) / 2, (y1 - y0) / 2)));
   }

   public static void relleno(class_332 ctx, int x0, int y0, int x1, int y1, int c) {
      relleno(ctx, x0, y0, x1, y1, RADIO, c);
   }

   /** Relleno con esquinas redondas de radio r. */
   public static void relleno(class_332 ctx, int x0, int y0, int x1, int y1, int r, int c) {
      int rr = radio(r, x0, y0, x1, y1);
      if (rr <= 0) {
         ctx.method_25294(x0, y0, x1, y1, c);
         return;
      }
      // 2r+1 rectángulos en una sola llamada de dibujo (method_51741 = DrawContext.draw(Runnable)): mismo orden y
      // mismos píxeles, pero sin vaciar el búfer tras cada uno (6.0.1)
      ctx.method_51741(() -> {
         for (int i = 0; i < rr; i++) {
            int m = met(rr, i);
            ctx.method_25294(x0 + m, y0 + i, x1 - m, y0 + i + 1, c);
            ctx.method_25294(x0 + m, y1 - i - 1, x1 - m, y1 - i, c);
         }
         ctx.method_25294(x0, y0 + rr, x1, y1 - rr, c);
      });
   }

   public static void borde(class_332 ctx, int x0, int y0, int x1, int y1, int c) {
      borde(ctx, x0, y0, x1, y1, RADIO, c);
   }

   /** Contorno de 1 px continuo con las mismas esquinas que relleno(). */
   public static void borde(class_332 ctx, int x0, int y0, int x1, int y1, int r, int c) {
      int rr = radio(r, x0, y0, x1, y1);
      if (rr <= 0) {
         ctx.method_51741(() -> ctx.method_49601(x0, y0, x1 - x0, y1 - y0, c)); // sus 4 lados en una llamada
         return;
      }
      ctx.method_51741(() -> {
         int prev = met(rr, 0);
         ctx.method_25294(x0 + prev, y0, x1 - prev, y0 + 1, c);
         ctx.method_25294(x0 + prev, y1 - 1, x1 - prev, y1, c);
         for (int i = 1; i < rr; i++) {
            int m = met(rr, i);
            int hasta = Math.max(m + 1, prev);
            ctx.method_25294(x0 + m, y0 + i, x0 + hasta, y0 + i + 1, c);
            ctx.method_25294(x1 - hasta, y0 + i, x1 - m, y0 + i + 1, c);
            ctx.method_25294(x0 + m, y1 - i - 1, x0 + hasta, y1 - i, c);
            ctx.method_25294(x1 - hasta, y1 - i - 1, x1 - m, y1 - i, c);
            prev = m;
         }
         ctx.method_25294(x0, y0 + rr, x0 + 1, y1 - rr, c);
         ctx.method_25294(x1 - 1, y0 + rr, x1, y1 - rr, c);
      });
   }

   public static void caja(class_332 ctx, int x0, int y0, int x1, int y1, int fondo, int borde) {
      relleno(ctx, x0, y0, x1, y1, fondo);
      borde(ctx, x0, y0, x1, y1, borde);
   }

   /** Superficie principal: fondo del tema, borde oscuro y brillo interior arriba. */
   public static void panel(class_332 ctx, int x0, int y0, int x1, int y1) {
      relleno(ctx, x0, y0, x1, y1, RADIO_VENTANA, Paleta.FONDO);
      borde(ctx, x0, y0, x1, y1, RADIO_VENTANA, Paleta.BORDE);
      ctx.method_25294(x0 + RADIO_VENTANA, y0 + 1, x1 - RADIO_VENTANA, y0 + 2, Paleta.BRILLO);
   }

   /** Sub-área hundida dentro de un panel. */
   public static void seccion(class_332 ctx, int x0, int y0, int x1, int y1) {
      caja(ctx, x0, y0, x1, y1, Paleta.FONDO_2, Paleta.LINEA);
   }

   /** Ventana: sombra desplazada, panel y separador bajo la cabecera (altoCab = 0 sin cabecera). */
   public static void ventana(class_332 ctx, int x0, int y0, int x1, int y1, int altoCab) {
      relleno(ctx, x0 + 2, y0 + 3, x1 + 2, y1 + 3, RADIO_VENTANA, SOMBRA);
      panel(ctx, x0, y0, x1, y1);
      if (altoCab > 0) {
         ctx.method_25294(x0 + 5, y0 + altoCab, x1 - 5, y0 + altoCab + 1, SEPARADOR);
      }
   }

   public static void separador(class_332 ctx, int x0, int x1, int y) {
      ctx.method_25294(x0, y, x1, y + 1, SEPARADOR);
   }

   // ------------------------------------------------------------------ controles

   /** Fondo y borde de un control según su tipo y si el ratón está encima. */
   public static int[] colores(Tipo t, boolean hover) {
      return switch (t) {
         case PRINCIPAL -> new int[]{mezcla(Paleta.BOTON, Paleta.MORADO, hover ? 0.55F : 0.38F), Paleta.MORADO};
         case PELIGRO -> new int[]{mezcla(Paleta.BOTON, ROJO, hover ? 0.42F : 0.28F), ROJO};
         case AVISO -> new int[]{mezcla(Paleta.BOTON, ORO, hover ? 0.40F : 0.26F), ORO};
         case ELEGIDO -> new int[]{Paleta.SUP_ACENTO, Paleta.MORADO};
         case FANTASMA -> new int[]{hover ? 0x40FFFFFF : 0, hover ? Paleta.BORDE_HOVER : 0};
         default -> new int[]{hover ? Paleta.BOTON_HOV : Paleta.BOTON, hover ? Paleta.BORDE_HOVER : Paleta.BORDE};
      };
   }

   /** Botón con texto centrado (sin sombra). Devuelve nada: la zona de clic la lleva quien llama. */
   public static void boton(class_332 ctx, int x, int y, int w, int h, String texto, Tipo t, boolean hover, boolean activo) {
      int[] c = colores(activo ? t : Tipo.NORMAL, activo && hover);
      if ((c[0] >>> 24) != 0) {
         relleno(ctx, x, y, x + w, y + h, activo ? c[0] : Paleta.SUPERFICIE);
      }
      if ((c[1] >>> 24) != 0) {
         borde(ctx, x, y, x + w, y + h, activo ? c[1] : Paleta.LINEA);
      }
      if (t != Tipo.FANTASMA && activo) {
         ctx.method_25294(x + RADIO, y + 1, x + w - RADIO, y + 2, Paleta.BRILLO);
      }
      class_327 f = class_310.method_1551().field_1772;
      String s = f.method_1727(texto) > w - 6 ? f.method_27523(texto, w - 8) + "…" : texto;
      int col = !activo ? Paleta.TENUE : (t == Tipo.NORMAL || t == Tipo.FANTASMA) ? Paleta.TITULO : Paleta.TEXTO_SOBRE;
      ctx.method_51433(f, s, x + (w - f.method_1727(s)) / 2, y + (h - 8) / 2 + 1, col, false);
   }

   /** Fila seleccionable (pestaña lateral, elemento de lista): elegida con tinte de acento. */
   public static void fila(class_332 ctx, int x0, int y0, int x1, int y1, boolean elegida, boolean hover) {
      if (elegida) {
         caja(ctx, x0, y0, x1, y1, Paleta.SUP_ACENTO, Paleta.MORADO);
         ctx.method_25294(x0 + RADIO, y0 + 1, x1 - RADIO, y0 + 2, Paleta.BRILLO);
      } else if (hover) {
         caja(ctx, x0, y0, x1, y1, Paleta.ITEM_HOVER, Paleta.BORDE_HOVER);
      } else {
         relleno(ctx, x0, y0, x1, y1, Paleta.ITEM);
      }
   }

   /** Interruptor 18×9: pista verde si está encendido; la bola salta de lado. */
   public static void interruptor(class_332 ctx, int x, int y, boolean on) {
      relleno(ctx, x, y, x + 18, y + 9, 4, on ? alfa(VERDE, 192) : Paleta.LINEA);
      int bx = on ? x + 10 : x + 1;
      relleno(ctx, bx, y + 1, bx + 7, y + 8, 3, 0xFFF0F2F6);
   }

   /** Barra de scroll fina: pista tenue y pulgar redondeado. */
   public static void scroll(class_332 ctx, int x, int y, int h, int alto, int desplazado) {
      if (alto <= h || h <= 0) {
         return;
      }
      ctx.method_25294(x, y, x + 3, y + h, 0x22FFFFFF);
      int th = Math.max(8, h * h / alto);
      int ty = y + (h - th) * Math.max(0, Math.min(desplazado, alto - h)) / (alto - h);
      relleno(ctx, x, ty, x + 3, ty + th, 0x90FFFFFF);
   }

   /** Tooltip propio: fondo casi negro, borde del acento, se da la vuelta si no cabe. Respeta la escala fina. */
   public static void tooltip(class_332 ctx, java.util.List<String> lineas, int mx, int my) {
      if (lineas == null || lineas.isEmpty()) {
         return;
      }
      class_327 f = class_310.method_1551().field_1772;
      int w = 0;
      for (String s : lineas) {
         w = Math.max(w, f.method_1727(s));
      }
      w += 8;
      int h = lineas.size() * 10 + 5;
      int sw = PantallaFina.anchoActual > 0 ? PantallaFina.anchoActual : ctx.method_51421();
      int sh = PantallaFina.altoActual > 0 ? PantallaFina.altoActual : ctx.method_51443();
      int x = mx + 10, y = my - 4;
      if (x + w > sw - 2) {
         x = Math.max(2, mx - 10 - w);
      }
      if (y + h > sh - 2) {
         y = Math.max(2, sh - 2 - h);
      }
      class_4587 m = ctx.method_51448();
      m.method_22903();
      m.method_46416(0F, 0F, 800F);
      caja(ctx, x, y, x + w, y + h, 0xF2101216, alfa(Paleta.MORADO, 192));
      for (int i = 0; i < lineas.size(); i++) {
         ctx.method_51433(f, lineas.get(i), x + 4, y + 3 + i * 10, 0xFFF0F2F6, true);
      }
      m.method_22909();
   }

   /** Texto pequeño (75 %) para subtítulos y notas. */
   public static void textoPeque(class_332 ctx, String s, int x, int y, int color) {
      class_4587 m = ctx.method_51448();
      m.method_22903();
      m.method_46416(x, y, 0F);
      m.method_22905(0.75F, 0.75F, 1F);
      ctx.method_51433(class_310.method_1551().field_1772, s, 0, 0, color, false);
      m.method_22909();
   }

   // ------------------------------------------------------------------ iconos

   private static final java.util.Map<String, class_1799> ICONOS = new java.util.HashMap<>();

   /** Icono con un ítem real del juego ("cobblemon:poke_ball"); si no existe, el de respaldo vanilla. */
   public static void icono(class_332 ctx, String id, String respaldo, int x, int y, int tam) {
      class_1799 st = ICONOS.computeIfAbsent(id, k -> {
         class_1799 s = pila(k);
         return s.method_7960() && respaldo != null ? pila(respaldo) : s;
      });
      if (st.method_7960()) {
         return;
      }
      class_4587 m = ctx.method_51448();
      m.method_22903();
      m.method_46416(x, y, 0F);
      float k = tam / 16F;
      m.method_22905(k, k, 1F);
      ctx.method_51427(st, 0, 0);
      m.method_22909();
   }

   private static class_1799 pila(String id) {
      try {
         class_2960 rl = class_2960.method_60654(id);
         if (!class_7923.field_41178.method_10250(rl)) {
            return class_1799.field_8037;
         }
         return new class_1799(class_7923.field_41178.method_10223(rl));
      } catch (Exception e) {
         return class_1799.field_8037;
      }
   }
}
