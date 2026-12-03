package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.storage.ClientParty;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.lobosnocturnos.nucleo.Estilo;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_4587;

/**
 * Marcas del PC del clan. En cada hueco, la insignia de IVs: una pastilla abajo a la izquierda con cuántos IVs
 * tiene a 31, del color de su nivel (gris hasta 2, morado 3, azul 4, verde 5 y dorado 6), y, si le faltan uno
 * o dos para los 6, una cápsula oscura pegada con las stats que le faltan ("-Vel", "-Ata·Vel"). Deja libres la
 * etiqueta de crianza (arriba a la izquierda) y el objeto (a la derecha). Al señalar un Pokémon del PC: su
 * ficha de cría (grupos y tamaño) y, en la caja, un punto verde en los que pueden criar con él. Escala fina.
 */
final class Marcas {

   private Marcas() {
   }

   static int colorCuenta(int n) {
      return switch (n) {
         case 3 -> 0xFFB082F7;
         case 4 -> Estilo.AZUL;
         case 5 -> Estilo.VERDE;
         case 6 -> Estilo.ORO;
         default -> 0xFFDEE2E7;
      };
   }

   /** Fondo de la insignia de IVs en el hueco (maqueta D). */
   static int fondoInsignia(int n) {
      return n >= 6 ? 0xFF9A62F0 : n == 5 ? 0xFFC08D22 : n == 4 ? 0xFF3F9E57 : n >= 2 ? 0xFF3F78C0 : 0xFF4A4F5C;
   }

   /** Stats a las que les falta el 31, abreviadas y separadas por "·" (solo tiene sentido con 4 o 5). */
   static String faltan(Pokemon p) {
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < 6; i++) {
         if (Criterio.iv(p, i) < 31) {
            if (sb.length() > 0) {
               sb.append('·');
            }
            sb.append(Criterio.STAT_CORTO[i]);
         }
      }
      return sb.toString();
   }

   /** Texto pequeño a escala esc en (x, y). */
   private static void peque(class_332 ctx, class_327 f, String t, float x, float y, float esc, int color) {
      class_4587 m = ctx.method_51448();
      m.method_22903();
      m.method_46416(x, y, 0F);
      m.method_22905(esc, esc, 1F);
      ctx.method_51433(f, t, 0, 0, color, false);
      m.method_22909();
   }

   /** Insignia de IVs abajo a la izquierda dentro del cuadrado (x, y, tam), en las unidades en que se pinte. */
   static void insignia(class_332 ctx, class_327 f, Pokemon p, int x, int y, int tam) {
      int n = Criterio.perfectos(p);
      String num = String.valueOf(n);
      float esc = Math.max(0.45F, Math.min(0.8F, tam / 56F));
      int h = Math.round(8 * esc) + 3;
      int wn = Math.max(h, Math.round(f.method_1727(num) * esc) + 5);
      int x0 = x + 1, y1 = y + tam - 1, y0 = y1 - h;
      // 2-dic-2026: colores de la propuesta D (texto blanco): 0-1 gris, 2-3 azul, 4 verde, 5 oro, 6 violeta a rosa
      int color = fondoInsignia(n);
      int r = Math.max(1, h / 2);
      Estilo.relleno(ctx, x0 - 1, y0 + 1, x0 + wn + 1, y1 + 1, r, 0x99000000);
      Estilo.relleno(ctx, x0, y0, x0 + wn, y1, r, color);
      if (n >= 6) {
         Estilo.relleno(ctx, x0 + wn / 2, y0, x0 + wn, y1, r, Paleta.ROSA);
         ctx.method_25294(x0 + wn / 2 - 1, y0, x0 + wn / 2 + 1, y1, Estilo.mezcla(color, Paleta.ROSA, 0.5F));
      }
      int tinta = 0xFFFFFFFF;
      peque(ctx, f, num, x0 + (wn - f.method_1727(num) * esc) / 2F + 0.5F, y0 + (h - 7 * esc) / 2F, esc, tinta);
      if (n == 4 || n == 5) {
         String falta = "-" + faltan(p);
         int disponible = x + tam - 2 - (x0 + wn);
         if (Math.round(f.method_1727(falta) * esc) + 4 > disponible) {
            falta = "-" + (6 - n); // no caben los nombres: cuántas faltan
         }
         int wf = Math.round(f.method_1727(falta) * esc) + 4;
         int fx0 = x0 + wn - 1;
         Estilo.relleno(ctx, fx0, y0 + 1, fx0 + wf, y1 - 1, 1, 0xE0141519);
         ctx.method_25294(fx0, y0 + 1, fx0 + 1, y1 - 1, color);
         peque(ctx, f, falta, fx0 + 2.5F, y0 + (h - 7 * esc) / 2F, esc, Estilo.mezcla(0xFFE6E8EC, color, 0.35F));
      }
   }

   /** ♂ azul / ♀ rosa en la esquina de arriba a la derecha del hueco (x, y, tam), sobre un fondo oscuro. */
   static void sexo(class_332 ctx, class_327 f, Pokemon p, int x, int y, int tam) {
      String t = Crianza.genero(p);
      if (t.isEmpty()) {
         return;
      }
      float esc = Math.max(0.6F, Math.min(1.2F, tam / 30F));
      int w = Math.round(f.method_1727(t) * esc);
      int h = Math.round(9 * esc);
      int x1 = x + tam - w - 2;
      int y1 = y + 1;
      ctx.method_25294(x1 - 1, y1 - 1, x1 + w + 1, y1 + h, 0xB0101018);
      class_4587 m = ctx.method_51448();
      m.method_22903();
      m.method_46416(x1, y1, 0F);
      m.method_22905(esc, esc, 1F);
      ctx.method_51433(f, t, 0, 0, Crianza.colorGenero(p), false);
      m.method_22909();
   }

   private static int[] hueco(PCGUI g, int h) {
      int x0 = (g.field_22789 - PCGUI.BASE_WIDTH) / 2 + Guia.OFF_X;
      int y0 = (g.field_22790 - PCGUI.BASE_HEIGHT) / 2 + Guia.OFF_Y;
      return new int[]{x0 + (h % Guia.COLUMNAS) * Guia.PASO, y0 + (h / Guia.COLUMNAS) * Guia.PASO};
   }

   /** Insignias de IVs en los huecos de la caja actual (dentro de la capa fina). */
   static void huecos(PCGUI g, class_332 ctx, class_327 f) {
      if (!Config.actual.insignias || Motor.activo) {
         return;
      }
      List<Pokemon> huecos;
      try {
         huecos = g.getPc().getBoxes().get(g.getStorage().getBox()).getSlots();
      } catch (Throwable t) {
         return;
      }
      int tam = Fino.f(Guia.TAM);
      for (int h = 0; h < huecos.size(); h++) {
         Pokemon p = huecos.get(h);
         if (p != null) {
            int[] s = hueco(g, h);
            if (Config.actual.insignias) {
               insignia(ctx, f, p, Fino.f(s[0]), Fino.f(s[1]), tam);
            }
         }
      }
   }

   /** Al señalar un Pokémon del PC: su ficha de cría (grupos y tamaño) y quién de la caja puede criar con él. */
   static void alPasar(PCGUI g, class_332 ctx, class_327 f, double mxMc, double myMc) {
      if (!Config.actual.grupoAlPasar || Motor.activo) {
         return;
      }
      // 1-dic-2026: con una ventana del mod encima del hueco (Así quedará, vista previa de Juntar, Ordenar) no sale su ficha.
      if (Ui.tapa(Fino.rx(), Fino.ry(), g)) {
         return;
      }
      int h = Seleccion.hueco(g, mxMc, myMc);
      if (h < 0) {
         return;
      }
      List<Pokemon> huecos;
      try {
         huecos = g.getPc().getBoxes().get(g.getStorage().getBox()).getSlots();
      } catch (Throwable t) {
         return;
      }
      Pokemon p = h < huecos.size() ? huecos.get(h) : null;
      if (p == null) {
         return;
      }
      int tam = Fino.f(Guia.TAM);
      for (int i = 0; i < huecos.size(); i++) {
         Pokemon q = huecos.get(i);
         if (q != null && i != h && Crianza.compatibles(p, q)) {
            int[] s = hueco(g, i);
            int sx = Fino.f(s[0]), sy = Fino.f(s[1]);
            int d = Math.max(4, tam / 8);
            Estilo.relleno(ctx, sx + 2, sy + 2, sx + 2 + d, sy + 2 + d, d / 2, Estilo.VERDE);
         }
      }
      List<String> l = new ArrayList<>();
      List<String> gs = Crianza.esDitto(p) ? List.of("ditto") : Crianza.grupos(p);
      for (String gr : gs) {
         l.add(Crianza.nombreGrupo(gr));
      }
      if (l.isEmpty()) {
         l.add("Desconocido");
      }
      l.add("Tamaño " + tamano(p));
      String titulo = "Cría con";
      int w = f.method_1727(titulo);
      for (String s : l) {
         w = Math.max(w, f.method_1727(s) + 10);
      }
      w += 10;
      int alto = 14 + l.size() * 10 + 3;
      int mx = Fino.rx(), my = Fino.ry(); // el ratón exacto, como el clic
      int x = Math.min(mx + 12, Fino.ancho - w - 2);
      int y = Math.max(2, my - alto - 6);
      ctx.method_51448().method_22903();
      ctx.method_51448().method_46416(0F, 0F, 300F);
      Estilo.caja(ctx, x, y, x + w, y + alto, 0xF2101216, Estilo.alfa(Paleta.MORADO, 200));
      ctx.method_25294(x + 1, y + 3, x + 3, y + alto - 3, Paleta.MORADO);
      Estilo.textoPeque(ctx, titulo, x + 7, y + 4, com.lobosnocturnos.nucleo.Paleta.PLATA);
      for (int i = 0; i < l.size(); i++) {
         boolean ultimo = i == l.size() - 1;
         if (!ultimo) {
            Estilo.relleno(ctx, x + 7, y + 17 + i * 10, x + 11, y + 21 + i * 10, 2, Estilo.VERDE);
         }
         ctx.method_51433(f, l.get(i), x + 14, y + 15 + i * 10, ultimo ? com.lobosnocturnos.nucleo.Paleta.PLATA : 0xFFF0F2F6, false);
      }
      ctx.method_51448().method_22909();
   }

   /** Tamaño del Pokémon (modificador de escala de Cobblemon), p. ej. "×1,05". */
   static String tamano(Pokemon p) {
      float s = p.getScaleModifier();
      return "×" + String.format(java.util.Locale.ROOT, "%.2f", s).replace('.', ',');
   }

   /** Cuántos IVs a 31 (y cuáles faltan) encima de tus Pokémon sacados (los del equipo que están en el mundo). */
   static void mundo(net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext wctx) {
      if (!Config.actual.marcasMundo) {
         return;
      }
      class_310 mc = class_310.method_1551();
      if (mc.field_1687 == null || mc.field_1724 == null || mc.field_1690.field_1842) {
         return;
      }
      java.util.Map<java.util.UUID, Pokemon> mios = new java.util.HashMap<>();
      try {
         for (Pokemon p : CobblemonClient.INSTANCE.getStorage().getParty().getSlots()) {
            if (p != null) {
               mios.put(p.getUuid(), p);
            }
         }
      } catch (Throwable t) {
         return;
      }
      if (mios.isEmpty()) {
         return;
      }
      net.minecraft.class_4184 cam = wctx.camera();
      net.minecraft.class_243 c = cam.method_19326();
      class_4587 m = wctx.matrixStack() != null ? wctx.matrixStack() : new class_4587();
      net.minecraft.class_4597.class_4598 buf = mc.method_22940().method_23000();
      class_327 f = mc.field_1772;
      for (net.minecraft.class_1297 e : mc.field_1687.method_18112()) {
         if (!(e instanceof com.cobblemon.mod.common.entity.pokemon.PokemonEntity pe)) {
            continue;
         }
         Pokemon p;
         try {
            p = mios.get(pe.getPokemon().getUuid());
         } catch (Throwable t) {
            continue;
         }
         if (p == null || e.method_5858(mc.field_1724) > 24 * 24) {
            continue;
         }
         int n = Criterio.perfectos(p);
         net.minecraft.class_5250 linea = net.minecraft.class_2561.method_43470(n + "×31").method_54663(colorCuenta(n));
         if (n == 4 || n == 5) {
            linea.method_10852(net.minecraft.class_2561.method_43470(" -" + faltan(p)).method_54663(0xA0A4AE));
         }
         m.method_22903();
         m.method_22904(e.method_23317() - c.field_1352, e.method_23318() + e.method_17682() + 0.75 - c.field_1351, e.method_23321() - c.field_1350);
         m.method_22907(cam.method_23767());
         m.method_22905(0.025F, -0.025F, 0.025F);
         float x = -f.method_27525(linea) / 2F;
         f.method_30882(linea, x, 0, 0xFFFFFFFF, false, m.method_23760().method_23761(), buf,
            net.minecraft.class_327.class_6415.field_33993, 0x40000000, 0xF000F0);
         m.method_22909();
      }
      buf.method_22993();
   }

   /** Insignias junto a los Pokémon del equipo en el HUD (mismo sitio en que Cobblemon pinta el retrato). */
   static void equipo(class_332 ctx) {
      if (!Config.actual.ivsEquipo) {
         return;
      }
      class_310 mc = class_310.method_1551();
      if (mc.field_1724 == null || mc.field_1755 != null || mc.field_1690.field_1842) {
         return;
      }
      try {
         ClientParty party = CobblemonClient.INSTANCE.getStorage().getParty();
         List<Pokemon> slots = party.getSlots();
         int total = slots.size() * 30;
         int inicio = ctx.method_51443() / 2 - total / 2 - 10;
         int elegido = CobblemonClient.INSTANCE.getStorage().getSelectedSlot();
         Fino.preparar();
         com.lobosnocturnos.nucleo.PantallaFina.empezarCapa(ctx, Fino.k, Fino.ancho, Fino.alto);
         try {
            for (int i = 0; i < slots.size(); i++) {
               Pokemon p = slots.get(i);
               if (p != null) {
                  int x = 22 + (i == elegido ? 6 : 0);
                  int y = inicio + 34 * i + 2;
                  insignia(ctx, mc.field_1772, p, Fino.f(x), Fino.f(y), Fino.f(21));
               }
            }
         } finally {
            com.lobosnocturnos.nucleo.PantallaFina.terminarCapa(ctx);
         }
      } catch (Throwable ignorado) {
      }
   }
}
