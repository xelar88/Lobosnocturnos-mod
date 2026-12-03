package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_4587;

/**
 * Capas sobre la rejilla de la caja actual del PC:
 *  - Guía Dex: en las cajas DEX compara lo que hay con lo que el mapa pondría y marca en rojo los
 *    huecos con el Pokémon equivocado escribiendo en pequeño cuál debería estar.
 *  - Resaltado del hueco al que llevan "Ir" y "Siguiente hueco".
 *  - Filtros de criador: atenúan lo que no cumple, enmarcan lo que sí y cuentan cuántos hay.
 *  - Insignias: nº de IVs a 31 (esquina superior izquierda) y punto morado si tiene habilidad oculta.
 */
final class Guia {
   static final int OFF_X = 85 + 7;   // StorageWidget + BOX_SLOT_START_OFFSET_X
   static final int OFF_Y = 27 + 11;  // StorageWidget + BOX_SLOT_START_OFFSET_Y
   static final int TAM = 25;         // StorageSlot.SIZE
   static final int PASO = TAM + 2;   // BOX_SLOT_PADDING
   static final int COLUMNAS = 6;

   private static Map<Integer, UUID[]> ultimaFoto;
   private static List<String> ultimosNombres;
   /** Reparto cacheado; null = recalcular (también al renombrar o al guardar la plantilla). */
   static Mapa.Resultado ultimo;
   /** Hueco resaltado: caja, hueco y hasta cuándo (ms). */
   private static int resaltarCaja = -1;
   private static int resaltarHueco;
   private static long resaltarHasta;
   /** Total de los que cumplen el filtro en el PC, recalculado 4 veces por segundo. */
   private static int totalCache;
   private static long totalHasta;
   private static ClientPC totalPc;

   private Guia() {
   }

   static void limpiar() {
      ultimaFoto = null;
      ultimo = null;
      pintarPc = null;
   }

   static void resaltar(int caja, int hueco) {
      resaltarCaja = caja;
      resaltarHueco = hueco;
      resaltarHasta = System.currentTimeMillis() + 4000L;
   }

   private static long pintarHasta;
   private static ClientPC pintarPc;

   /** Para pintar: como resultado(), pero comprobando si cambió el PC como mucho cada 200 ms. */
   static Mapa.Resultado resultadoParaPintar(ClientPC pc) {
      long ahora = System.currentTimeMillis();
      if (ultimo != null && pc == pintarPc && ahora < pintarHasta) {
         return ultimo;
      }
      pintarPc = pc;
      pintarHasta = ahora + 200L;
      return resultado(pc);
   }

   /** Reparto del mapa para el estado actual del PC, recalculado solo cuando cambian el PC o los nombres. */
   static Mapa.Resultado resultado(ClientPC pc) {
      Map<Integer, UUID[]> foto = Plan.foto(pc);
      List<String> nombresAhora = Motor.actuales(pc);
      if (ultimo == null || !igual(foto, ultimaFoto) || !nombresAhora.equals(ultimosNombres)) {
         ultimaFoto = foto;
         ultimosNombres = nombresAhora;
         ultimo = Mapa.calcular(pc);
      }
      return ultimo;
   }

   private static boolean igual(Map<Integer, UUID[]> a, Map<Integer, UUID[]> b) {
      if (b == null || a.size() != b.size()) {
         return false;
      }
      for (Map.Entry<Integer, UUID[]> e : a.entrySet()) {
         if (!Arrays.equals(e.getValue(), b.get(e.getKey()))) {
            return false;
         }
      }
      return true;
   }

   static void dibujar(PCGUI g, class_332 ctx) {
      ClientPC pc = g.getPc();
      int caja;
      try {
         caja = g.getStorage().getBox();
      } catch (Throwable t) {
         return;
      }
      List<ClientBox> cajas = pc.getBoxes();
      if (caja < 0 || caja >= cajas.size()) {
         return;
      }
      int x0 = (g.field_22789 - PCGUI.BASE_WIDTH) / 2 + OFF_X;
      int y0 = (g.field_22790 - PCGUI.BASE_HEIGHT) / 2 + OFF_Y;
      class_327 f = class_310.method_1551().field_1772;
      List<Pokemon> huecos = cajas.get(caja).getSlots();

      // la caja DEX la decide la posición del mapa, no su nombre; mientras el Motor mueve no se pinta
      // (sería ruido y obligaría a recalcular el reparto en cada lote)
      if (Config.actual.guiaDex && !Motor.activo && Mapa.mapaAplicado(pc)) {
         Mapa.Resultado r = resultadoParaPintar(pc);
         if (r != null && r.disp().esDex(caja)) {
            UUID[] esperado = r.objetivo().get(caja);
            for (int i = 0; i < huecos.size() && i < esperado.length; i++) {
               Pokemon p = huecos.get(i);
               UUID e = esperado[i];
               int sx = x0 + (i % COLUMNAS) * PASO;
               int sy = y0 + (i / COLUMNAS) * PASO;
               int especie = r.dexFija() ? Mapa.dexEnHueco(r.disp(), caja, i, huecos.size()) : -1;
               if (especie > 0) {
                  // hueco fijo: vale CUALQUIER ejemplar de esa especie
                  if (p == null) {
                     texto(ctx, f, nombre(especie), sx, sy, 0xFFB0B0B0); // la sombra la pinta CapaSombras
                  } else if (Criterio.dex(p) != especie) {
                     ctx.method_25294(sx, sy, sx + TAM, sy + TAM, 0x60FF3030);
                     texto(ctx, f, nombre(especie), sx, sy, 0xFFFF6060);
                  }
                  continue;
               }
               if (e == null ? p == null : (p != null && e.equals(p.getUuid()))) {
                  continue;
               }
               ctx.method_25294(sx, sy, sx + TAM, sy + TAM, 0x60FF3030);
               Pokemon debe = e == null ? null : r.porUuid().get(e);
               texto(ctx, f, debe == null ? "sobra" : Criterio.nombre(debe), sx, sy, 0xFFFF6060);
            }
         }
      }

      if (resaltarCaja == caja && System.currentTimeMillis() < resaltarHasta && resaltarHueco < huecos.size()) {
         int sx = x0 + (resaltarHueco % COLUMNAS) * PASO;
         int sy = y0 + (resaltarHueco / COLUMNAS) * PASO;
         int color = (System.currentTimeMillis() / 250) % 2 == 0 ? Paleta.AMBAR : Paleta.MORADO_TX;
         ctx.method_49601(sx - 2, sy - 2, TAM + 4, TAM + 4, color);
         ctx.method_49601(sx - 1, sy - 1, TAM + 2, TAM + 2, color);
      }

      if (Config.actual.insignias && !Motor.activo) {
         for (int i = 0; i < huecos.size(); i++) {
            Pokemon p = huecos.get(i);
            if (p != null) {
               insignia(ctx, f, p, x0 + (i % COLUMNAS) * PASO, y0 + (i / COLUMNAS) * PASO);
            }
         }
      }

      if (!Planificador.marcas.isEmpty() && !Motor.activo) {
         for (int i = 0; i < huecos.size(); i++) {
            Pokemon p = huecos.get(i);
            Integer paso = p == null ? null : Planificador.marcas.get(p.getUuid());
            if (paso != null) {
               marcaPlan(ctx, f, p, paso, x0 + (i % COLUMNAS) * PASO, y0 + (i / COLUMNAS) * PASO);
            }
         }
      }

      if (Filtros.hay()) {
         totalPc = pc;
         int aqui = 0;
         for (int i = 0; i < huecos.size(); i++) {
            Pokemon p = huecos.get(i);
            if (p == null) {
               continue;
            }
            int sx = x0 + (i % COLUMNAS) * PASO;
            int sy = y0 + (i / COLUMNAS) * PASO;
            if (Filtros.cumple(p)) {
               aqui++;
               ctx.method_49601(sx - 1, sy - 1, TAM + 2, TAM + 2, Paleta.VERDE);
            } else if (!Planificador.marcas.containsKey(p.getUuid())) {
               ctx.method_25294(sx, sy, sx + TAM, sy + TAM, 0xB0000000);
            }
         }
         totalPc = pc;
         String t = "Filtro: " + aqui + " aquí · " + totalFiltro() + " en el PC";
         int ty = y0 + 5 * PASO;
         ctx.method_25294(x0 - 2, ty - 1, x0 + f.method_1727(t) + 2, ty + 9, 0xC0000000);
         ctx.method_51433(f, t, x0, ty, Paleta.VERDE, false);
      }
   }

   /** Cuántos cumplen el filtro en todo el PC (recalculado como mucho 4 veces por segundo). */
   static int totalFiltro() {
      long ahora = System.currentTimeMillis();
      if (ahora > totalHasta && totalPc != null) {
         totalHasta = ahora + 250L;
         totalCache = 0;
         for (int n : Filtros.porCajaCache(totalPc)) {
            totalCache += n;
         }
      }
      return totalCache;
   }

   /**
    * Pokémon del plan de crianza (1-dic-2026): cada pareja de un color (el de su cruce), con su número y letra (1A, 1B)
    * y el icono del objeto que hay que darle. Las parejas que se pueden criar ya, con marco doble y fondo; las que
    * esperan a una cría, solo con un marco fino. El que ya está listo (objetivo cumplido), en dorado con «OK».
    */
   private static void marcaPlan(class_332 ctx, class_327 f, Pokemon p, int paso, int sx, int sy) {
      int color = Seguimiento.color(paso);
      boolean ya = paso == 0 || Seguimiento.listos.contains(paso);
      if (ya) {
         ctx.method_25294(sx, sy, sx + TAM, sy + TAM, (color & 0x00FFFFFF) | 0x38000000);
         ctx.method_49601(sx - 1, sy - 1, TAM + 2, TAM + 2, color);
         ctx.method_49601(sx - 2, sy - 2, TAM + 4, TAM + 4, color);
      } else {
         ctx.method_49601(sx - 1, sy - 1, TAM + 2, TAM + 2, (color & 0x00FFFFFF) | 0x90000000);
      }
      Character letra = Seguimiento.letras.get(p.getUuid());
      com.cobblemon.mod.common.pokemon.Gender sc = paso > 0 ? Seguimiento.sexos.get(paso) : null;
      String s = paso == 0 ? "OK" : paso + (letra == null ? "" : String.valueOf(letra));
      class_4587 m = ctx.method_51448();
      m.method_22903();
      m.method_46416(sx + 1.0F, sy + 1.0F, 0.0F);
      m.method_22905(0.5F, 0.5F, 1.0F);
      int w = f.method_1727(s);
      ctx.method_25294(-1, -1, w + 1, 8, ya ? color : 0xE0202028);
      ctx.method_51433(f, s, 0, 0, ya ? 0xFF101010 : color, false);
      if (sc != null) {
         // 2-dic-2026: sexo con el que tiene que salir la cría, pegado a la etiqueta (abajo lo tapaba la tira de IVs)
         String st = sc == com.cobblemon.mod.common.pokemon.Gender.FEMALE ? "♀" : "♂";
         int sw = f.method_1727(st);
         ctx.method_25294(w + 1, -1, w + sw + 3, 8, 0xE0101018);
         ctx.method_51433(f, st, w + 2, 0, sc == com.cobblemon.mod.common.pokemon.Gender.FEMALE ? 0xFFFF7FB0 : 0xFF6FA8FF, false);
      }
      m.method_22909();
      Herencia.Objeto o = Seguimiento.objetos.get(p.getUuid());
      if (o != null && o != Herencia.Objeto.NADA && o.id != null) {
         int ix = sx + TAM - 10;
         int iy = sy + 9;
         ctx.method_25294(ix - 1, iy - 1, ix + 10, iy + 10, 0xC0101018);
         com.lobosnocturnos.nucleo.Estilo.icono(ctx, "cobblemon:" + o.id, null, ix, iy, 9);
      }
   }

   /** Insignias pequeñas en las esquinas de arriba: no tapan el modelo (que se dibuja centrado y abajo). */
   private static void insignia(class_332 ctx, class_327 f, Pokemon p, int sx, int sy) {
      int n = 0; // el número de 31 va en la insignia de IVs (Marcas)
      if (n > 0) {
         String s = String.valueOf(n);
         class_4587 m = ctx.method_51448();
         m.method_22903();
         m.method_46416(sx + 1.0F, sy + 1.0F, 0.0F);
         m.method_22905(0.5F, 0.5F, 1.0F);
         int w = f.method_1727(s);
         ctx.method_25294(-1, -1, w + 1, 8, n == 6 ? 0xD0F2C14E : 0xC0000000);
         ctx.method_51433(f, s, 0, 0, n == 6 ? 0xFF101010 : n >= 5 ? Paleta.AMBAR : Paleta.CUERPO, false);
         m.method_22909();
      }
      if (Crianza.oculta(p)) {
         ctx.method_25294(sx + TAM - 5, sy + 1, sx + TAM - 1, sy + 5, 0xFF000000);
         ctx.method_25294(sx + TAM - 4, sy + 2, sx + TAM - 2, sy + 4, Paleta.MORADO_TX);
      }
   }

   private static final Map<Integer, String> nombres = new java.util.HashMap<>();

   /** Nombre traducido de una especie por número de Dex (cacheado). */
   static String nombre(int dex) {
      return nombres.computeIfAbsent(dex, d -> {
         try {
            com.cobblemon.mod.common.pokemon.Species s = com.cobblemon.mod.common.api.pokemon.PokemonSpecies.getByPokedexNumber(d, "cobblemon");
            if (s != null) {
               return s.getTranslatedName().getString();
            }
         } catch (Throwable ignored) {
         }
         return "#" + d;
      });
   }

   /** Texto a mitad de tamaño, centrado en la parte baja del hueco. */
   private static void texto(class_332 ctx, class_327 f, String s, int sx, int sy, int color) {
      int maximo = (TAM + 2) * 2; // ancho disponible en unidades de fuente al 50 %
      while (s.length() > 1 && f.method_1727(s) > maximo) {
         s = s.substring(0, s.length() - 1);
      }
      int w = f.method_1727(s);
      class_4587 m = ctx.method_51448();
      m.method_22903();
      m.method_46416(sx + TAM / 2.0F - w / 4.0F, sy + TAM - 5.0F, 0.0F);
      m.method_22905(0.5F, 0.5F, 1.0F);
      ctx.method_25294(-2, -1, w + 2, 10, 0xA0000000);
      ctx.method_51433(f, s, 0, 0, color, false);
      m.method_22909();
   }
}
