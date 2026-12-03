package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.lobosnocturnos.nucleo.Estilo;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_437;

/**
 * Selección múltiple en el PC: Ctrl+clic en un hueco marca o desmarca (en cualquier caja). Con algo
 * marcado sale una barra bajo el dock del PC: "Traer aquí" mete lo marcado en los huecos libres de la caja que
 * estás viendo (con vista previa) y "Quitar selección".
 */
final class Seleccion {
   private static final Set<UUID> MARCADOS = new LinkedHashSet<>();

   private Seleccion() {
   }

   static boolean vacia() {
      return MARCADOS.isEmpty();
   }

   /** Hueco de la caja actual bajo el ratón (coordenadas de Minecraft), o -1. */
   static int hueco(PCGUI g, double mx, double my) {
      int x0 = (g.field_22789 - PCGUI.BASE_WIDTH) / 2 + Guia.OFF_X;
      int y0 = (g.field_22790 - PCGUI.BASE_HEIGHT) / 2 + Guia.OFF_Y;
      if (mx < x0 || my < y0) {
         return -1;
      }
      int col = (int) ((mx - x0) / Guia.PASO), fila = (int) ((my - y0) / Guia.PASO);
      if (col >= Guia.COLUMNAS || fila >= 5 || (mx - x0) - col * Guia.PASO >= Guia.TAM || (my - y0) - fila * Guia.PASO >= Guia.TAM) {
         return -1;
      }
      return fila * Guia.COLUMNAS + col;
   }

   /** Ctrl+clic en un hueco con Pokémon: marca/desmarca. true = consumido (el PC no lo coge). */
   static boolean clic(PCGUI g, double mx, double my) {
      if (!class_437.method_25441()) {
         return false;
      }
      int h = hueco(g, mx, my);
      if (h < 0) {
         return false;
      }
      try {
         List<Pokemon> huecos = g.getPc().getBoxes().get(g.getStorage().getBox()).getSlots();
         Pokemon p = h < huecos.size() ? huecos.get(h) : null;
         if (p == null) {
            return true;
         }
         if (!MARCADOS.remove(p.getUuid())) {
            MARCADOS.add(p.getUuid());
         }
         Acciones.sonido(g, CobblemonSounds.PC_CLICK);
      } catch (Throwable ignored) {
      }
      return true;
   }

   /** Marcas sobre los huecos de la caja actual (escala del PC). */
   static void dibujarMarcas(PCGUI g, class_332 ctx, class_327 f) {
      if (MARCADOS.isEmpty()) {
         return;
      }
      List<Pokemon> huecos;
      try {
         huecos = g.getPc().getBoxes().get(g.getStorage().getBox()).getSlots();
      } catch (Throwable t) {
         return;
      }
      int x0 = (g.field_22789 - PCGUI.BASE_WIDTH) / 2 + Guia.OFF_X;
      int y0 = (g.field_22790 - PCGUI.BASE_HEIGHT) / 2 + Guia.OFF_Y;
      List<UUID> orden = new ArrayList<>(MARCADOS);
      for (int h = 0; h < huecos.size(); h++) {
         Pokemon p = huecos.get(h);
         if (p == null || !MARCADOS.contains(p.getUuid())) {
            continue;
         }
         int sx = x0 + (h % Guia.COLUMNAS) * Guia.PASO, sy = y0 + (h / Guia.COLUMNAS) * Guia.PASO;
         ctx.method_25294(sx, sy, sx + Guia.TAM, sy + Guia.TAM, Estilo.alfa(Paleta.MORADO, 0x40));
         ctx.method_49601(sx - 1, sy - 1, Guia.TAM + 2, Guia.TAM + 2, Paleta.MORADO);
         String n = String.valueOf(orden.indexOf(p.getUuid()) + 1);
         ctx.method_25294(sx, sy, sx + f.method_1727(n) + 3, sy + 9, 0xD0000000);
         ctx.method_51433(f, n, sx + 2, sy + 1, Paleta.MORADO_TX, false);
      }
   }

   /** Barra de la selección (escala fina): bajo el PC si cabe; si no, sobre la parte de abajo del PC, a la derecha. */
   static void dibujarBarra(PCGUI g, class_332 ctx, class_327 f) {
      if (MARCADOS.isEmpty()) {
         return;
      }
      String t = MARCADOS.size() + (MARCADOS.size() == 1 ? " seleccionado" : " seleccionados");
      int w = f.method_1727(t) + 10 + 84 + 4 + 100 + 10;
      int x = Fino.pcX(g) + 4;
      int y = Fino.pcY(g) + Fino.pcAlto() + 4;
      if (y + 20 > Fino.alto) {
         x = Math.max(4, Fino.pcX(g) + Fino.pcAncho() - w - 4);
         y = Math.max(1, Fino.pcY(g) + Fino.pcAlto() - 24); // no cabe abajo: encima del borde de abajo del PC
      }
      Estilo.caja(ctx, x, y, x + w, y + 20, com.lobosnocturnos.nucleo.Paleta.FONDO, Paleta.MORADO);
      Ui.zona(x, y, w, 20, () -> { }); // 1-dic-2026: el fondo de la barra se queda los clics, no el PC de debajo
      ctx.method_51433(f, t, x + 6, y + 6, com.lobosnocturnos.nucleo.Paleta.TITULO, false);
      int bx = x + 6 + f.method_1727(t) + 6;
      Ui.boton(bx, y + 2, 84, 16, "Traer aquí", Paleta.MORADO, true, () -> traer(g),
         "Mete lo seleccionado en los huecos libres de la caja que estás viendo (antes te enseña cómo queda).");
      Ui.boton(bx + 88, y + 2, 100, 16, "Quitar selección", Paleta.CABECERA, true, () -> {
         MARCADOS.clear();
         Acciones.sonido(g, CobblemonSounds.PC_CLICK);
      }, "Desmarcar todo. Ctrl+clic en un hueco marca o desmarca.");
   }

   private static void traer(PCGUI g) {
      ClientPC pc = g.getPc();
      int caja = g.getStorage().getBox();
      List<ClientBox> cajas = pc.getBoxes();
      if (caja < 0 || caja >= cajas.size()) {
         return;
      }
      if (Mapa.DEX.equals(Mapa.tipoDeNombre(cajas.get(caja)))) {
         Motor.aviso("La Dex viva tiene huecos fijos: elige otra caja.", Paleta.AMBAR);
         return;
      }
      Map<Integer, UUID[]> obj = Plan.foto(pc);
      UUID[] aqui = obj.get(caja);
      List<UUID> traer = new ArrayList<>();
      for (UUID u : MARCADOS) {
         int[] de = Plan.buscar(obj, u);
         if (de != null && de[0] != caja) {
            traer.add(u);
         }
      }
      if (traer.isEmpty()) {
         Motor.aviso("Lo seleccionado ya está en esta caja.", Paleta.PLATA);
         return;
      }
      int metidos = 0;
      for (int h = 0; h < aqui.length && metidos < traer.size(); h++) {
         if (aqui[h] == null) {
            UUID u = traer.get(metidos++);
            int[] de = Plan.buscar(obj, u);
            obj.get(de[0])[de[1]] = null;
            aqui[h] = u;
         }
      }
      if (metidos == 0) {
         Motor.aviso("Esta caja está llena: haz hueco o elige otra.", Paleta.AMBAR);
         return;
      }
      int quedan = traer.size() - metidos;
      List<UUID> movidos = new ArrayList<>(traer.subList(0, metidos));
      Organizar.mostrar(obj, null, () -> MARCADOS.removeAll(movidos), "Así quedará: entran " + metidos + " en la caja " + (caja + 1)
         + (quedan > 0 ? " (no caben " + quedan + ")." : "."), "Trayendo la selección…");
   }
}
