package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.lobosnocturnos.nucleo.Estilo;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.class_327;
import net.minecraft.class_332;

/**
 * Desplegable «Guardadas» de la barra del PC (2-dic-2026; antes pestañas de la ventana Cajas del clan):
 * - Arriba, la búsqueda escrita: Guardar / Olvidar y Juntar aquí (la trae a la caja que miras, con vista previa).
 * - Búsquedas: las guardadas; pulsar una la vuelve a buscar.
 * - Categorías: reglas escritas con el lenguaje del buscador, con color, recuento, interruptor, subir/bajar, editar
 *   y borrar; pulsar una la aplica como búsqueda; "Repartir" coloca las cajas libres por categorías.
 */
final class Guardadas {
   static final int[] COLORES = {Estilo.AZUL, Estilo.VERDE, Estilo.ORO, Estilo.ROJO, 0xFFB082F7, 0xFFF38BB5, 0xFFF29857, 0xFF00C9DA};
   private static final int FILA = 25;
   /** 0 = búsquedas, 1 = categorías. */
   private static int pestana;
   private static int editando = -1;
   private static CampoFino campoNombre;
   private static CampoFino campoRegla;
   private static int borrarArmado = -1;
   private static long borrarHasta;

   private Guardadas() {
   }

   static void cerrar(PCGUI g) {
      terminarEdicion(g, false);
   }

   private static void tocar(PCGUI g, Runnable r) {
      r.run();
      Acciones.sonido(g, CobblemonSounds.PC_CLICK);
   }

   private static void aplicar(String regla) {
      Buscador.ponerTexto(regla);
   }

   static void dibujar(PCGUI g, class_332 ctx, class_327 f, int ax, int ay) {
      int w = 236;
      int x = Math.max(4, Math.min(Fino.ancho - w - 4, ax));
      int y = ay;
      int h = Math.max(120, Math.min(260, Fino.alto - y - 4));
      EstiloPc.panel(ctx, x, y, x + w, y + h);
      Estilo.borde(ctx, x, y, x + w, y + h, Estilo.RADIO_VENTANA, 0xFF4B3D72);
      Ui.zona(x, y, w, h, () -> { });
      com.lobosnocturnos.nucleo.Tutorial.marcar("ventana", x, y, w, h);
      int cx = x + 7, cw = w - 14;
      int yy = y + 7;

      // la búsqueda escrita
      boolean hay = !Filtros.consulta.vacia();
      ctx.method_51433(f, "BÚSQUEDA ACTUAL", cx, yy, Paleta.D_TENUE, false);
      yy += 11;
      String q = hay ? "\"" + Filtros.consulta.texto + "\"" : "Escribe algo en el buscador";
      ctx.method_51433(f, EstiloPc.cortar(f, q, cw), cx, yy, hay ? Paleta.D_TEXTO : Paleta.D_TENUE, false);
      yy += 12;
      int hw = (cw - 4) / 2;
      boolean guardada = Buscador.guardada();
      Ui.boton(cx, yy, hw, 16, guardada ? "Olvidar" : "Guardar", Paleta.CABECERA, hay, () -> Buscador.alternarGuardada(g),
         guardada ? "Quitar esta búsqueda de las guardadas." : "Guardar esta búsqueda en la lista de abajo.");
      Ui.boton(cx + hw + 4, yy, hw, 16, "Juntar aquí", Paleta.MORADO, hay, () -> {
            MenuPc.cerrarDesplegable();
            Buscador.juntar(g);
         },
         "Trae a la caja que estás viendo lo que encuentra la búsqueda (de cualquier caja menos DEX, COMP, PLAN y las bloqueadas). "
            + "Antes te enseña qué entra y qué sale.");
      yy += 22;

      // pestañas
      String[] et = {"Búsquedas", "Categorías"};
      int tw = cw / 2;
      for (int i = 0; i < 2; i++) {
         final int idx = i;
         int px = cx + i * tw;
         boolean sel = pestana == i;
         boolean hov = Ui.encima(px, yy, tw, 14);
         ctx.method_51433(f, et[i], px + (tw - f.method_1727(et[i])) / 2, yy + 3, sel || hov ? Paleta.D_TEXTO : Paleta.D_TENUE, false);
         if (sel) {
            ctx.method_25294(px + 8, yy + 13, px + tw - 8, yy + 15, Paleta.VIOLETA);
         }
         Ui.zona(px, yy, tw, 14, () -> tocar(g, () -> {
            pestana = idx;
            terminarEdicion(g, false);
         }), null);
      }
      yy += 16;
      ctx.method_25294(cx, yy, cx + cw, yy + 1, Paleta.D_LINEA);
      yy += 4;
      if (pestana == 0) {
         busquedas(g, ctx, f, cx, yy, cw, y + h - 6 - yy);
      } else {
         categorias(g, ctx, f, cx, yy, cw, y + h - 28 - yy);
         pieCategorias(g, ctx, f, cx, y + h - 24, cw);
      }
   }

   // ------------------------------------------------------------------ búsquedas guardadas

   private static void busquedas(PCGUI g, class_332 ctx, class_327 f, int x, int y, int w, int h) {
      List<String> l = Config.actual.busquedas == null ? List.of() : Config.actual.busquedas;
      if (l.isEmpty()) {
         int ty = y + 4;
         for (String s : Ui.lineasCon(f, "Aún no hay búsquedas guardadas. Escribe una en el buscador y pulsa Guardar.", w - 4)) {
            ctx.method_51433(f, s, x + 2, ty, Paleta.D_TENUE, false);
            ty += 10;
         }
         return;
      }
      Ui.vistaScroll("guardadas-bus", x, y, w, h, l.size() * 20);
      Ui.recortar(x, y, w, h);
      int yy = y - Ui.desplazamiento("guardadas-bus");
      String actual = Filtros.consulta.texto;
      for (String s : l) {
         if (Ui.visible(yy, 18)) {
            boolean hov = Ui.encima(x, yy, w - 4, 18);
            Estilo.fila(ctx, x, yy, x + w - 4, yy + 18, s.equals(actual), hov);
            ctx.method_51433(f, f.method_27523(s, w - 30), x + 6, yy + 5,
               s.equals(actual) ? com.lobosnocturnos.nucleo.Paleta.TEXTO_SOBRE : com.lobosnocturnos.nucleo.Paleta.TITULO, false);
            Ui.zona(x, yy, w - 22, 18, () -> tocar(g, () -> aplicar(s)), "Buscar otra vez: " + s);
            if (hov) {
               int qx = x + w - 20;
               boolean h2 = Ui.encima(qx, yy + 3, 12, 12);
               Estilo.boton(ctx, qx, yy + 3, 12, 12, "✕", Estilo.Tipo.FANTASMA, h2, true);
               Ui.zona(qx, yy + 3, 12, 12, () -> tocar(g, () -> {
                  List<String> n = new ArrayList<>(l);
                  n.remove(s);
                  Config.actual.busquedas = n;
                  Config.guardar();
               }), "Olvidar esta búsqueda.");
            }
         }
         yy += 20;
      }
      Ui.sinRecorte();
   }

   // ------------------------------------------------------------------ categorías

   private static void categorias(PCGUI g, class_332 ctx, class_327 f, int x, int y, int w, int h) {
      List<Config.Categoria> l = Config.actual.categorias;
      if (editando >= l.size()) {
         terminarEdicion(g, false);
      }
      if (l.isEmpty()) {
         int ty = y + 4;
         for (String s : Ui.lineasCon(f, "Aún no tienes categorías. Escribe una búsqueda (por ejemplo \"5x31 grupo:dragon\") y pulsa "
            + "\"+ Con la búsqueda\". Luego Repartir coloca tus cajas libres (REPETIDOS o sin sección) por categorías.", w - 4)) {
            ctx.method_51433(f, s, x + 2, ty, Paleta.D_TENUE, false);
            ty += 10;
         }
         return;
      }
      int alto = 0;
      for (int i = 0; i < l.size(); i++) {
         alto += i == editando ? 74 : FILA;
      }
      Ui.vistaScroll("guardadas-cat", x, y, w, h, alto);
      Ui.recortar(x, y, w, h);
      int yy = y - Ui.desplazamiento("guardadas-cat");
      String actual = Filtros.consulta.texto;
      for (int i = 0; i < l.size(); i++) {
         Config.Categoria c = l.get(i);
         int alt = i == editando ? 74 : FILA;
         if (Ui.visible(yy, alt)) {
            if (i == editando) {
               edicion(g, ctx, f, c, x, yy, w - 4);
            } else {
               fila(g, ctx, f, c, i, x, yy, w - 4, c.regla != null && c.regla.equals(actual));
            }
         }
         yy += alt;
      }
      Ui.sinRecorte();
   }

   private static void fila(PCGUI g, class_332 ctx, class_327 f, Config.Categoria c, int i, int x, int y, int w, boolean elegida) {
      boolean hov = Ui.encima(x, y, w, FILA - 3);
      Estilo.fila(ctx, x, y, x + w, y + FILA - 3, elegida, hov);
      ctx.method_25294(x + 3, y + 4, x + 6, y + FILA - 7, c.color);
      int n = Organizar.cuenta(g.getPc(), c.regla);
      String nombre = c.nombre == null || c.nombre.isBlank() ? c.regla : c.nombre;
      int texto = c.activa ? com.lobosnocturnos.nucleo.Paleta.TITULO : com.lobosnocturnos.nucleo.Paleta.TENUE;
      int libre = w - 10 - 28 - (hov ? 52 : 0);
      ctx.method_51433(f, f.method_27523(nombre, libre), x + 10, y + 3, elegida ? com.lobosnocturnos.nucleo.Paleta.TEXTO_SOBRE : texto, false);
      String sub = n + " en el PC · " + c.regla;
      Estilo.textoPeque(ctx, f.method_27523(sub, (int) (libre / 0.75F)), x + 10, y + 13, com.lobosnocturnos.nucleo.Paleta.PLATA);
      Ui.zona(x, y, w, FILA - 3, () -> tocar(g, () -> aplicar(c.regla)), "Resalta en el PC lo que entra en esta categoría.");
      int sx = x + w - 22, sy = y + (FILA - 3 - 9) / 2;
      Estilo.interruptor(ctx, sx, sy, c.activa);
      Ui.zona(sx - 2, y, 24, FILA - 3, () -> tocar(g, () -> {
         c.activa = !c.activa;
         Config.guardar();
      }), c.activa ? "Activa: cuenta al organizar. Pulsa para apagarla." : "Apagada: no se usa al organizar.");
      if (!hov) {
         return;
      }
      int bx = sx - 4 - 13 * 4;
      String[] ic = {"▲", "▼", "✎", "✕"};
      String[] ay = {"Subir (manda sobre las de abajo)", "Bajar", "Editar nombre, regla y color", "Borrar (pulsa dos veces)"};
      boolean armado = borrarArmado == i && System.currentTimeMillis() < borrarHasta;
      for (int k = 0; k < 4; k++) {
         final int kk = k;
         int bxx = bx + k * 13;
         boolean h2 = Ui.encima(bxx, y + 5, 12, 12);
         Estilo.boton(ctx, bxx, y + 5, 12, 12, ic[k], k == 3 && armado ? Estilo.Tipo.PELIGRO : Estilo.Tipo.FANTASMA, h2, true);
         Ui.zona(bxx, y + 5, 12, 12, () -> tocar(g, () -> accionFila(g, i, kk)), k == 3 && armado ? "Pulsa otra vez para borrarla" : ay[k]);
      }
   }

   private static void accionFila(PCGUI g, int i, int k) {
      List<Config.Categoria> l = new ArrayList<>(Config.actual.categorias);
      switch (k) {
         case 0 -> {
            if (i > 0) {
               l.add(i - 1, l.remove(i));
            }
         }
         case 1 -> {
            if (i < l.size() - 1) {
               l.add(i + 1, l.remove(i));
            }
         }
         case 2 -> {
            empezarEdicion(g, i);
            return;
         }
         default -> {
            // un doble clic en ✕ no borra: el segundo clic cuenta solo pasado medio segundo
            if (borrarArmado == i && System.currentTimeMillis() < borrarHasta && System.currentTimeMillis() >= borrarHasta - 3000L + 450L) {
               l.remove(i);
               borrarArmado = -1;
            } else {
               borrarArmado = i;
               borrarHasta = System.currentTimeMillis() + 3000L;
               return;
            }
         }
      }
      Config.actual.categorias = l;
      Config.guardar();
   }

   private static void empezarEdicion(PCGUI g, int i) {
      terminarEdicion(g, false);
      Config.Categoria c = Config.actual.categorias.get(i);
      editando = i;
      campoNombre = new CampoFino(g, c.nombre, 40, null);
      campoRegla = new CampoFino(g, c.regla, 120, null);
   }

   private static void terminarEdicion(PCGUI g, boolean guardar) {
      if (editando >= 0 && guardar && editando < Config.actual.categorias.size()) {
         Config.Categoria c = Config.actual.categorias.get(editando);
         String r = campoRegla.texto().trim();
         if (!r.isEmpty()) {
            c.regla = r;
         }
         c.nombre = campoNombre.texto().trim();
         Config.guardar();
      }
      if (campoNombre != null) {
         campoNombre.quitar(g);
      }
      if (campoRegla != null) {
         campoRegla.quitar(g);
      }
      campoNombre = null;
      campoRegla = null;
      editando = -1;
   }

   private static void edicion(PCGUI g, class_332 ctx, class_327 f, Config.Categoria c, int x, int y, int w) {
      Estilo.caja(ctx, x, y, x + w, y + 71, com.lobosnocturnos.nucleo.Paleta.FONDO_2, Paleta.MORADO);
      Estilo.textoPeque(ctx, "Nombre", x + 5, y + 4, com.lobosnocturnos.nucleo.Paleta.PLATA);
      campoNombre.colocar(x + 40, y + 2, w - 45, 14);
      campoNombre.dibujar(ctx, f, c.regla);
      Estilo.textoPeque(ctx, "Regla", x + 5, y + 21, com.lobosnocturnos.nucleo.Paleta.PLATA);
      campoRegla.colocar(x + 40, y + 19, w - 45, 14);
      campoRegla.dibujar(ctx, f, "shiny 5x31 grupo:dragon");
      Ui.zona(x + 40, y + 19, w - 45, 14, null, "Mismo lenguaje que el buscador: espacio = y, \" o \" o | = o, - delante = no.");
      for (int k = 0; k < COLORES.length; k++) {
         final int col = COLORES[k];
         int px = x + 6 + k * 13, py = y + 38;
         boolean sel = c.color == col;
         Estilo.caja(ctx, px, py, px + 10, py + 10, col, sel ? 0xFFFFFFFF : com.lobosnocturnos.nucleo.Paleta.BORDE);
         Ui.zona(px, py, 10, 10, () -> tocar(g, () -> {
            c.color = col;
            Config.guardar();
         }), "Color de la categoría");
      }
      int bw = (w - 15) / 2;
      Ui.boton(x + 5, y + 53, bw, 15, "Listo", Paleta.MORADO, true, () -> tocar(g, () -> terminarEdicion(g, true)), "Guardar los cambios.");
      Ui.boton(x + 10 + bw, y + 53, bw, 15, "Cancelar", Paleta.CABECERA, true, () -> tocar(g, () -> terminarEdicion(g, false)), null);
   }

   private static void pieCategorias(PCGUI g, class_332 ctx, class_327 f, int x, int y, int w) {
      String q = Filtros.consulta.texto;
      boolean puede = !Filtros.consulta.vacia();
      for (Config.Categoria c : Config.actual.categorias) {
         if (q.equals(c.regla)) {
            puede = false;
         }
      }
      int bw = (w - 4) / 2;
      final boolean p = puede;
      Ui.boton(x, y, bw, 18, "+ Con la búsqueda", Paleta.CABECERA, p, () -> tocar(g, () -> {
         List<Config.Categoria> l = new ArrayList<>(Config.actual.categorias);
         Config.Categoria c = new Config.Categoria();
         c.regla = q;
         c.nombre = q;
         c.color = COLORES[l.size() % COLORES.length];
         c.activa = true;
         l.add(c);
         Config.actual.categorias = l;
         Config.guardar();
      }), p ? "Crea una categoría con lo escrito en el buscador." : "Escribe en el buscador una búsqueda nueva para crear una categoría.");
      boolean hay = !Config.actual.categorias.isEmpty();
      Ui.boton(x + bw + 4, y, bw, 18, "Repartir", Paleta.MORADO, hay, () -> {
         terminarEdicion(g, false);
         MenuPc.cerrarDesplegable();
         Organizar.pedirCategorias(g);
      },
         "Reparte por categorías, en su orden, los Pokémon de las cajas libres (REPETIDOS o sin sección). "
            + "DEX, LEGEND, ESPECIAL, CRIA y COMP no se tocan. Antes ves cómo quedará.");
   }
}
