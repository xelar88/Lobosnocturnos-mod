package com.lobosnocturnos.criadores;

import com.lobosnocturnos.nucleo.Estilo;
import com.lobosnocturnos.nucleo.Rutas;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.class_2960;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_4587;

/**
 * Piezas de dibujo del PC del clan (propuesta D): iconos pixel-art propios del clan (16×16, en
 * textures/gui/pc), paneles oscuros, botones de la barra, chips, pastillas y el asa de arrastre. Todo a escala fina.
 */
final class EstiloPc {
   private static final Map<String, class_2960> TEX = new HashMap<>();

   private EstiloPc() {
   }

   /** Icono del clan (nombre del png sin extensión) o, si lleva ":", un ítem del juego. */
   static void icono(class_332 ctx, String nombre, int x, int y, int tam) {
      if (nombre.indexOf(':') >= 0) {
         Estilo.icono(ctx, nombre, null, x, y, tam);
         return;
      }
      class_2960 id = TEX.computeIfAbsent(nombre, n -> Rutas.gui("pc/" + n + ".png"));
      ctx.method_25293(id, x, y, tam, tam, 0, 0, 16, 16, 16, 16);
   }

   /** Panel oscuro con esquinas, borde fino, brillo arriba y sombra (como .pnl.win de la maqueta). */
   static void panel(class_332 ctx, int x0, int y0, int x1, int y1) {
      Estilo.relleno(ctx, x0 + 1, y0 + 3, x1 + 1, y1 + 3, Estilo.RADIO_VENTANA, 0x60000000);
      Estilo.relleno(ctx, x0, y0, x1, y1, Estilo.RADIO_VENTANA, Paleta.D_FONDO);
      Estilo.borde(ctx, x0, y0, x1, y1, Estilo.RADIO_VENTANA, Paleta.D_BORDE);
      ctx.method_25294(x0 + Estilo.RADIO_VENTANA, y0 + 1, x1 - Estilo.RADIO_VENTANA, y0 + 2, 0x12FFFFFF);
   }

   /** Fondo de un botón de la barra: transparente, gris al pasar, violeta si está activo. */
   static void fondoBoton(class_332 ctx, int x, int y, int w, int h, boolean on, boolean hover) {
      if (on) {
         Estilo.relleno(ctx, x, y, x + w, y + h, Estilo.RADIO, Paleta.D_ON);
         Estilo.borde(ctx, x, y, x + w, y + h, Estilo.RADIO, Paleta.VIOLETA);
      } else if (hover) {
         Estilo.relleno(ctx, x, y, x + w, y + h, Estilo.RADIO, Paleta.D_BOTON_HOV);
         Estilo.borde(ctx, x, y, x + w, y + h, Estilo.RADIO, 0xFF4A5266);
      }
   }

   /** Chip de los desplegables (borde fino, violeta si está elegido). */
   static void chip(class_332 ctx, int x, int y, int w, int h, boolean on, boolean hover) {
      Estilo.relleno(ctx, x, y, x + w, y + h, Estilo.RADIO, on ? Paleta.D_ON : hover ? Paleta.D_BOTON_HOV : Paleta.D_BOTON);
      Estilo.borde(ctx, x, y, x + w, y + h, Estilo.RADIO, on || hover ? Paleta.VIOLETA : Paleta.D_BORDE_BOTON);
   }

   /** Pastilla con un número pequeño (fondo de color, tinta oscura). Devuelve su ancho. */
   static int pastilla(class_332 ctx, class_327 f, String t, int x, int y, int fondo) {
      int tw = Math.round(f.method_1727(t) * 0.75F);
      int w = Math.max(8, tw + 4);
      Estilo.relleno(ctx, x, y, x + w, y + 9, 2, fondo);
      Estilo.textoPeque(ctx, t, x + (w - tw) / 2 + 1, y + 2, Paleta.D_TINTA);
      return w;
   }

   static int anchoPastilla(class_327 f, String t) {
      return Math.max(8, Math.round(f.method_1727(t) * 0.75F) + 4);
   }

   /** Asa de arrastre (dos columnas de tres puntos). */
   static void asa(class_332 ctx, int x, int y, int color) {
      for (int i = 0; i < 3; i++) {
         ctx.method_25294(x, y + i * 3, x + 1, y + i * 3 + 1, color);
         ctx.method_25294(x + 3, y + i * 3, x + 4, y + i * 3 + 1, color);
      }
   }

   /** Texto a otra escala (esc 1 = normal). */
   static void texto(class_332 ctx, class_327 f, String s, float x, float y, float esc, int color) {
      class_4587 m = ctx.method_51448();
      m.method_22903();
      m.method_46416(x, y, 0F);
      m.method_22905(esc, esc, 1F);
      ctx.method_51433(f, s, 0, 0, color, false);
      m.method_22909();
   }

   /** Recorta un texto a un ancho con "…". */
   static String cortar(class_327 f, String s, int w) {
      if (f.method_1727(s) <= w) {
         return s;
      }
      return f.method_27523(s, Math.max(4, w - f.method_1727("…"))) + "…";
   }

   /** Barra de progreso fina con relleno violeta degradado. */
   static void barra(class_332 ctx, int x, int y, int w, int h, float fraccion) {
      Estilo.relleno(ctx, x, y, x + w, y + h, 2, Paleta.D_LINEA);
      int lleno = Math.round(w * Math.max(0F, Math.min(1F, fraccion)));
      if (lleno > 0) {
         Estilo.relleno(ctx, x, y, x + Math.max(2, lleno), y + h, 2, Paleta.VIOLETA);
      }
   }
}
