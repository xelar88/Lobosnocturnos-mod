package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.lobosnocturnos.nucleo.Estilo;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.class_327;
import net.minecraft.class_332;

/**
 * Organizar con vista previa "Así quedará": por el mapa del clan (botón Organizar de la barra), por las categorías de
 * Guardadas o al reordenar cajas desde el panel de cajas. Enseña cuánto se mueve y, en la caja que miras, en dorado los huecos que cambian. El
 * botón de confirmar se arma a los 450 ms para que un doble clic no lo dispare sin querer.
 */
final class Organizar {
   private static Map<Integer, UUID[]> objetivo;
   private static List<String> nombres;
   private static Runnable antes;
   private static String texto;
   private static String titulo;
   private static long desde;
   /** Texto del botón que confirma ("Organizar"; "Mover" al reordenar cajas). */
   private static String boton = "Organizar";

   private Organizar() {
   }

   static void cancelar() {
      objetivo = null;
      nombres = null;
      antes = null;
      texto = null;
   }

   static void mostrar(Map<Integer, UUID[]> obj, List<String> n, Runnable a, String t, String tit) {
      mostrar(obj, n, a, t, tit, "Organizar");
   }

   static void mostrar(Map<Integer, UUID[]> obj, List<String> n, Runnable a, String t, String tit, String textoBoton) {
      Buscador.cancelarPrevia();
      boton = textoBoton;
      objetivo = obj;
      nombres = n;
      antes = a;
      texto = t;
      titulo = tit;
      desde = System.currentTimeMillis();
   }

   /** Por el mapa del clan. */
   static void pedir(PCGUI g) {
      cancelar();
      Buscador.cancelarPrevia();
      ClientPC pc = g.getPc();
      Mapa.Resultado r = Guia.resultado(pc);
      if (r == null) {
         Motor.aviso("El mapa del clan necesita al menos " + Mapa.MINIMO + " cajas en el PC.", Paleta.ROJO);
         return;
      }
      List<String> n = Motor.filtrar(r.nombres());
      List<String> ahora = Motor.actuales(pc);
      int ren = 0;
      for (int c = 0; c < n.size() && c < ahora.size(); c++) {
         if (n.get(c) != null && !n.get(c).equals(ahora.get(c))) {
            ren++;
         }
      }
      int mov = r.movimientos();
      if (mov == 0 && ren == 0) {
         Motor.aviso("Ya está todo en su sitio y con su nombre.", Paleta.VERDE);
         return;
      }
      mostrar(r.objetivo(), n, () -> Acciones.congelarDex(r), "Así quedará: " + (mov == 1 ? "se mueve 1 Pokémon" : "se mueven " + mov + " Pokémon") + (ren == 0 ? "." : ren == 1 ? " y se renombra 1 caja." : " y se renombran " + ren + " cajas."),
         "Aplicando el mapa…");
   }

   /** Cajas que el reparto por categorías puede tocar: sin sección del mapa o REPETIDOS. */
   static List<Integer> cajasLibres(ClientPC pc) {
      List<Integer> l = new ArrayList<>();
      List<ClientBox> cajas = pc.getBoxes();
      for (int c = 0; c < cajas.size(); c++) {
         String t = Mapa.tipoDeNombre(cajas.get(c));
         if (t == null || Mapa.REPETIDOS.equals(t)) {
            l.add(c);
         }
      }
      return l;
   }

   /** Por las categorías activas del panel lateral, solo dentro de las cajas libres. */
   static void pedirCategorias(PCGUI g) {
      cancelar();
      Buscador.cancelarPrevia();
      ClientPC pc = g.getPc();
      List<Config.Categoria> cats = new ArrayList<>();
      for (Config.Categoria c : Config.actual.categorias) {
         if (c.activa && c.regla != null && !Consulta.de(c.regla).vacia()) {
            cats.add(c);
         }
      }
      if (cats.isEmpty()) {
         Motor.aviso("No hay categorías activas: crea una desde una búsqueda.", Paleta.AMBAR);
         return;
      }
      List<Integer> libres = cajasLibres(pc);
      if (libres.isEmpty()) {
         Motor.aviso("No hay cajas libres (todas son DEX, LEGEND, ESPECIAL, CRIA o COMP).", Paleta.AMBAR);
         return;
      }
      List<Consulta> reglas = new ArrayList<>();
      for (Config.Categoria c : cats) {
         reglas.add(Consulta.de(c.regla));
      }
      List<List<Pokemon>> grupos = new ArrayList<>();
      for (int i = 0; i <= cats.size(); i++) {
         grupos.add(new ArrayList<>());
      }
      List<ClientBox> cajas = pc.getBoxes();
      int cap = cajas.get(libres.get(0)).getSlots().size();
      for (int c : libres) {
         for (Pokemon p : cajas.get(c).getSlots()) {
            if (p == null) {
               continue;
            }
            int gi = cats.size();
            for (int i = 0; i < reglas.size(); i++) {
               if (reglas.get(i).cumple(p)) {
                  gi = i;
                  break;
               }
            }
            grupos.get(gi).add(p);
         }
      }
      int necesarias = 0;
      for (List<Pokemon> gr : grupos) {
         gr.sort(Criterio.POR_DEX);
         necesarias += (gr.size() + cap - 1) / cap;
      }
      boolean cajaPorGrupo = necesarias <= libres.size(); // cada categoría empieza caja si cabe
      Map<Integer, UUID[]> obj = Plan.foto(pc);
      for (int c : libres) {
         java.util.Arrays.fill(obj.get(c), null);
      }
      int ci = 0;
      int h = 0;
      int[] porGrupo = new int[grupos.size()];
      for (int gi = 0; gi < grupos.size(); gi++) {
         List<Pokemon> gr = grupos.get(gi);
         if (gr.isEmpty()) {
            continue;
         }
         if (cajaPorGrupo && h > 0) {
            ci++;
            h = 0;
         }
         for (Pokemon p : gr) {
            if (h >= cap) {
               ci++;
               h = 0;
            }
            obj.get(libres.get(ci))[h++] = p.getUuid();
            porGrupo[gi]++;
         }
      }
      int mov = Plan.faltan(pc, obj);
      if (mov == 0) {
         Motor.aviso("Las cajas libres ya están ordenadas por categorías.", Paleta.VERDE);
         return;
      }
      int sin = porGrupo[grupos.size() - 1];
      mostrar(obj, null, null, "Así quedará: se mueven " + mov + " Pokémon en " + libres.size() + " cajas libres"
         + (sin > 0 ? " (" + sin + " sin categoría, al final)." : "."), "Organizando por categorías…");
   }

   static void dibujar(PCGUI g, class_332 ctx, class_327 f) {
      if (objetivo == null) {
         return;
      }
      if (Motor.activo) {
         cancelar();
         return;
      }
      ClientPC pc = g.getPc();
      int caja;
      try {
         caja = g.getStorage().getBox();
      } catch (Throwable t) {
         return;
      }
      UUID[] obj = objetivo.get(caja);
      List<ClientBox> cajas = pc.getBoxes();
      if (obj != null && caja >= 0 && caja < cajas.size()) {
         List<Pokemon> huecos = cajas.get(caja).getSlots();
         int x0 = (g.field_22789 - PCGUI.BASE_WIDTH) / 2 + Guia.OFF_X;
         int y0 = (g.field_22790 - PCGUI.BASE_HEIGHT) / 2 + Guia.OFF_Y;
         ctx.method_51448().method_22903();
         ctx.method_51448().method_22905(1F / Fino.k, 1F / Fino.k, 1F);
         for (int h = 0; h < obj.length && h < huecos.size(); h++) {
            Pokemon p = huecos.get(h);
            UUID ahora = p == null ? null : p.getUuid();
            if (obj[h] == null ? ahora == null : obj[h].equals(ahora)) {
               continue;
            }
            int sx = x0 + (h % Guia.COLUMNAS) * Guia.PASO, sy = y0 + (h / Guia.COLUMNAS) * Guia.PASO;
            ctx.method_25294(sx, sy, sx + Guia.TAM, sy + Guia.TAM, 0x30FFC857);
            ctx.method_49601(sx - 1, sy - 1, Guia.TAM + 2, Guia.TAM + 2, Estilo.ORO);
         }
         ctx.method_51448().method_22909();
      }
      int bw = 84;
      int w = Math.max(f.method_1727(texto) + 16, 2 * bw + 20);
      int h = 46;
      int px = Fino.pcX(g) + (Fino.pcAncho() - w) / 2;
      int py = Fino.pcY(g) + Fino.pcAlto() / 2 - h / 2;
      Estilo.ventana(ctx, px, py, px + w, py + h, 0);
      Ui.zona(px, py, w, h, () -> { }); // la ventana tapa el PC: el clic en ella (o en el botón aún apagado) no llega a los huecos
      ctx.method_51433(f, texto, px + (w - f.method_1727(texto)) / 2, py + 7, com.lobosnocturnos.nucleo.Paleta.TITULO, false);
      boolean armado = System.currentTimeMillis() - desde > 450L;
      int by = py + h - 24;
      Ui.boton(px + w / 2 - bw - 4, by, bw, 18, boton, armado ? Paleta.MORADO : Paleta.CABECERA, armado, () -> {
         Map<Integer, UUID[]> o = objetivo;
         List<String> n = nombres;
         Runnable a = antes;
         String t = titulo;
         cancelar();
         if (a != null) {
            a.run();
         }
         Acciones.lanzar(g, o, n, t);
      }, "Mover ahora. Nada se libera y se puede deshacer.");
      Ui.boton(px + w / 2 + 4, by, bw, 18, "Cancelar", Paleta.CABECERA, true, () -> {
         cancelar();
         Acciones.sonido(g, com.cobblemon.mod.common.CobblemonSounds.PC_CLICK);
      }, "No mover nada.");
   }

   /** Cuántos del PC cumplen cada regla (para el panel), recalculado como mucho una vez por segundo. */
   private static final Map<String, Integer> CUENTAS = new java.util.HashMap<>();
   private static long cuentasHasta;
   private static Set<String> reglasCache = new HashSet<>();

   static int cuenta(ClientPC pc, String regla) {
      long ahora = System.currentTimeMillis();
      Set<String> reglas = new HashSet<>();
      for (Config.Categoria c : Config.actual.categorias) {
         reglas.add(c.regla);
      }
      if (ahora > cuentasHasta || !reglas.equals(reglasCache)) {
         cuentasHasta = ahora + 1000L;
         reglasCache = reglas;
         CUENTAS.clear();
         for (String r : reglas) {
            Consulta q = Consulta.de(r);
            int n = 0;
            if (!q.vacia()) {
               for (ClientBox b : pc.getBoxes()) {
                  for (Pokemon p : b.getSlots()) {
                     if (p != null && q.cumple(p)) {
                        n++;
                     }
                  }
               }
            }
            CUENTAS.put(r, n);
         }
      }
      return CUENTAS.getOrDefault(regla, 0);
   }
}
