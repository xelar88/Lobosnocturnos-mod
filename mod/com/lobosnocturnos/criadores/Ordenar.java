package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.lobosnocturnos.nucleo.Estilo;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.class_327;
import net.minecraft.class_332;

/**
 * Ventana "Ordenar" del dock del PC: hasta dos criterios (insignia 1 y 2), mayor o menor primero, y
 * alcance (esta caja o las cajas libres). No mueve nada: calcula y pasa a la vista previa de Organizar.
 */
final class Ordenar {
   enum Criterio2 {
      DEX("Pokédex", p -> Criterio.dex(p)),
      NOMBRE("Nombre", p -> Criterio.comparable(Criterio.nombre(p))),
      NIVEL("Nivel", Pokemon::getLevel),
      IVS("IVs totales", p -> Criterio.ivs(p)),
      PERFECTOS("IVs a 31", p -> Criterio.perfectos(p)),
      SHINY("Shiny", p -> p.getShiny() ? 1 : 0),
      GENERO("Género", p -> String.valueOf(p.getGender())),
      TIPO("Tipo", p -> p.getPrimaryType().getName()),
      TAMANO("Tamaño", p -> p.getScaleModifier()),
      NATURALEZA("Naturaleza", p -> Criterio.comparable(Crianza.naturaleza(p))),
      GRUPO("Grupo huevo", p -> {
         List<String> g = Crianza.esDitto(p) ? List.of("ditto") : Crianza.grupos(p);
         return g.isEmpty() ? "" : Crianza.nombreGrupo(g.get(0));
      });

      final String nombre;
      @SuppressWarnings("rawtypes")
      final Function<Pokemon, Comparable> clave;

      @SuppressWarnings("rawtypes")
      Criterio2(String nombre, Function<Pokemon, Comparable> clave) {
         this.nombre = nombre;
         this.clave = clave;
      }
   }

   private static boolean abierta;
   private static Criterio2 primero = Criterio2.DEX;
   private static Criterio2 segundo;
   private static boolean mayorPrimero;
   private static boolean libres;

   private Ordenar() {
   }

   static void abrir() {
      abierta = !abierta;
   }

   static void cerrar() {
      abierta = false;
   }

   static boolean abierta() {
      return abierta;
   }

   private static void tocar(PCGUI g, Runnable r) {
      r.run();
      Acciones.sonido(g, CobblemonSounds.PC_CLICK);
   }

   @SuppressWarnings({"unchecked", "rawtypes"})
   private static Comparator<Pokemon> comparador() {
      Comparator<Pokemon> c = Comparator.comparing(p -> (Comparable) primero.clave.apply(p));
      if (segundo != null) {
         Criterio2 s = segundo;
         c = c.thenComparing(p -> (Comparable) s.clave.apply(p));
      }
      if (mayorPrimero) {
         c = c.reversed();
      }
      return c.thenComparing(Criterio.POR_DEX);
   }

   private static boolean intocable(String tipo) {
      return Mapa.DEX.equals(tipo) || Mapa.COMP.equals(tipo) || Mapa.PLAN.equals(tipo);
   }

   private static void calcular(PCGUI g) {
      ClientPC pc = g.getPc();
      List<ClientBox> cajas = pc.getBoxes();
      List<Integer> destino;
      if (libres) {
         destino = Organizar.cajasLibres(pc);
         if (destino.isEmpty()) {
            Motor.aviso("No hay cajas libres (REPETIDOS o sin sección).", Paleta.AMBAR);
            return;
         }
      } else {
         int c = g.getStorage().getBox();
         if (c < 0 || c >= cajas.size()) {
            return;
         }
         if (intocable(Mapa.tipoDeNombre(cajas.get(c)))) {
            Motor.aviso("Las cajas DEX y COMP tienen su orden fijo: elige otra caja.", Paleta.AMBAR);
            return;
         }
         destino = List.of(c);
      }
      List<Pokemon> todos = new ArrayList<>();
      for (int c : destino) {
         for (Pokemon p : cajas.get(c).getSlots()) {
            if (p != null) {
               todos.add(p);
            }
         }
      }
      todos.sort(comparador());
      Map<Integer, UUID[]> obj = Plan.foto(pc);
      for (int c : destino) {
         Arrays.fill(obj.get(c), null);
      }
      int i = 0;
      for (int c : destino) {
         UUID[] u = obj.get(c);
         for (int h = 0; h < u.length && i < todos.size(); h++) {
            u[h] = todos.get(i++).getUuid();
         }
      }
      int mov = Plan.faltan(pc, obj);
      if (mov == 0) {
         Motor.aviso("Ya estaba ordenado así.", Paleta.VERDE);
         return;
      }
      String como = primero.nombre + (segundo != null ? ", luego " + segundo.nombre : "") + (mayorPrimero ? " (mayor primero)" : "");
      Organizar.mostrar(obj, null, null, "Así quedará por " + como + ": se mueven " + mov + " Pokémon.", "Ordenando…");
      abierta = false;
   }

   static void dibujar(PCGUI g, class_332 ctx, class_327 f) {
      if (!abierta) {
         return;
      }
      if (Motor.activo) {
         abierta = false;
         return;
      }
      int w = 214, h = 176;
      int x = Fino.pcX(g) + (Fino.pcAncho() - w) / 2;
      int y = Fino.pcY(g) + (Fino.pcAlto() - h) / 2;
      Estilo.ventana(ctx, x, y, x + w, y + h, 20);
      Estilo.icono(ctx, "minecraft:hopper", null, x + 5, y + 4, 12);
      ctx.method_51433(f, "Ordenar", x + 21, y + 6, com.lobosnocturnos.nucleo.Paleta.TITULO, false);
      Ui.zona(x, y, w, h, () -> { }); // la ventana tapa el PC: sus huecos no reciben el clic
      boolean hx = Ui.encima(x + w - 17, y + 3, 13, 13);
      Estilo.boton(ctx, x + w - 17, y + 3, 13, 13, "✕", Estilo.Tipo.FANTASMA, hx, true);
      Ui.zona(x + w - 17, y + 3, 13, 13, () -> tocar(g, Ordenar::cerrar), "Cerrar");

      Estilo.textoPeque(ctx, "Pulsa uno (1) y otro (2). Pulsa de nuevo para quitarlo.", x + 6, y + 24, com.lobosnocturnos.nucleo.Paleta.PLATA);
      int cx = x + 6, cy = y + 34;
      int cw = (w - 12 - 4) / 2;
      Criterio2[] todos = Criterio2.values();
      for (int i = 0; i < todos.length; i++) {
         Criterio2 c = todos[i];
         int px = cx + (i % 2) * (cw + 4), py = cy + (i / 2) * 15;
         boolean es1 = c == primero, es2 = c == segundo;
         boolean hov = Ui.encima(px, py, cw, 13);
         Estilo.boton(ctx, px, py, cw, 13, c.nombre, es1 || es2 ? Estilo.Tipo.ELEGIDO : Estilo.Tipo.NORMAL, hov, true);
         if (es1 || es2) {
            int bc = es1 ? Estilo.ORO : 0xFFB082F7;
            Estilo.relleno(ctx, px + 2, py + 2, px + 11, py + 11, 3, bc);
            ctx.method_51433(f, es1 ? "1" : "2", px + 4, py + 3, 0xFF0D0F15, false);
         }
         Ui.zona(px, py, cw, 13, () -> tocar(g, () -> elegir(c)), null);
      }
      int oy = cy + 5 * 15 + 4;
      ctx.method_51433(f, "Mayor primero", x + 8, oy + 1, com.lobosnocturnos.nucleo.Paleta.CUERPO, false);
      Estilo.interruptor(ctx, x + w - 28, oy, mayorPrimero);
      Ui.zona(x + 6, oy - 2, w - 12, 13, () -> tocar(g, () -> mayorPrimero = !mayorPrimero), "Del mayor al menor (o shiny primero).");
      int ay = oy + 15;
      String[] alc = {"Esta caja", "Cajas libres"};
      for (int i = 0; i < 2; i++) {
         final boolean lib = i == 1;
         int px = cx + i * (cw + 4);
         boolean hov = Ui.encima(px, ay, cw, 15);
         Estilo.boton(ctx, px, ay, cw, 15, alc[i], libres == lib ? Estilo.Tipo.ELEGIDO : Estilo.Tipo.NORMAL, hov, true);
         Ui.zona(px, ay, cw, 15, () -> tocar(g, () -> libres = lib), lib ? "Todas las cajas REPETIDOS o sin sección, seguidas." : "Solo la caja que estás viendo.");
      }
      Ui.boton(x + 6, y + h - 23, w - 12, 18, "Ver cómo queda", Paleta.MORADO, true, () -> tocar(g, () -> calcular(g)),
         "Calcula el orden y te enseña cuánto se mueve antes de mover nada.");
   }

   private static void elegir(Criterio2 c) {
      if (c == primero) {
         primero = segundo != null ? segundo : Criterio2.DEX;
         segundo = null;
      } else if (c == segundo) {
         segundo = null;
      } else if (segundo == null && primero != null) {
         segundo = c;
      } else {
         primero = c;
         segundo = null;
      }
   }
}
