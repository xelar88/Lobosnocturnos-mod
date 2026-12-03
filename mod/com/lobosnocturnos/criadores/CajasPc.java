package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.lobosnocturnos.nucleo.Estilo;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_4587;
import org.joml.Quaternionf;
import org.lwjgl.glfw.GLFW;

/**
 * Panel «Cajas» junto al PC (propuesta D, 2-dic-2026; sustituye a la ventana Cajas del clan): secciones
 * plegables del mapa (DEX, LEGEND, ESPECIAL, CRIANZA, PLAN, COMP, REPETIDOS y las que no tienen sección) con su color
 * e icono, cuántos cumplen la búsqueda y cuántas cajas tienen; una fila por caja con su asa, nombre, resultados,
 * candado y n/30. Clic = ir a la caja; clic derecho = bloquear o desbloquear; ↑↓ al pasar el ratón o arrastrar la fila
 * la cambia de sitio dentro de su sección. Mover una caja es mover de verdad su contenido y su nombre (Motor), con
 * vista previa y confirmación (Organizar.mostrar); las cajas bloqueadas no se mueven. DEX no se reordena (va en el
 * orden de la Pokédex). Por defecto DEX y REPETIDOS van plegadas. Va a la DERECHA del PC (o a la izquierda, en Ajustes);
 * su alto se ajusta al contenido y se cambia arrastrando sus bordes; se oculta en una pestaña (botón » o tecla B). Sin
 * sitio al lado, flota sobre la ficha del Pokémon sin tapar la rejilla ni el equipo (Disposicion.panelCajas).
 */
final class CajasPc {
   private static final String[] SECCIONES = {Mapa.DEX, Mapa.LEGEND, Mapa.ESPECIAL, Mapa.CRIANZA, Mapa.PLAN, Mapa.COMP, Mapa.REPETIDOS, null};
   private static final int CAB = 18;
   private static final int FILA = 16;
   private static final int PASO = 17;
   private static final String LISTA = "cajas-d";

   /** Secciones plegadas ("OTRAS" = sin sección). */
   private static final Set<String> plegadas = new HashSet<>(Set.of(Mapa.DEX, Mapa.REPETIDOS));
   /** Solo cajas con resultados de la búsqueda. */
   private static boolean soloResultados;

   // ---- arrastre de una fila
   private static int cogida = -1;
   private static int cogidaY;
   private static int cogidaDy;
   private static boolean moviendo;
   private static List<Integer> grupoCogida;
   /** Puesto de destino entre las otras cajas de la sección (-1 = fuera: no se mueve). */
   private static int destino = -1;
   /** Fila para pintar la caja agarrada {x, w}. */
   private static int filaX, filaW;
   private static String nombreCogida = "";
   private static String cuentaCogida = "";

   private CajasPc() {
   }

   private static String clave(String tipo) {
      return tipo == null ? "OTRAS" : tipo;
   }

   private static void tocar(PCGUI g, Runnable r) {
      r.run();
      Acciones.sonido(g, CobblemonSounds.PC_CLICK);
   }

   static int colorSeccion(String tipo) {
      if (tipo == null) {
         return Paleta.D_PLATA;
      }
      return switch (tipo) {
         case Mapa.DEX -> Paleta.AZUL;
         case Mapa.LEGEND -> Paleta.AMBAR;
         case Mapa.ESPECIAL -> Paleta.ROSA;
         case Mapa.CRIANZA -> Paleta.VERDE;
         case Mapa.PLAN -> Paleta.TURQUESA;
         case Mapa.COMP -> Paleta.ROJO;
         default -> Paleta.NARANJA; // REPETIDOS
      };
   }

   private static String iconoSeccion(String tipo) {
      if (tipo == null) {
         return "pc";
      }
      return switch (tipo) {
         case Mapa.DEX -> "pk";
         case Mapa.LEGEND -> "legendario";
         case Mapa.ESPECIAL -> "shiny";
         case Mapa.CRIANZA -> "huevo";
         case Mapa.PLAN -> "minecraft:filled_map";
         case Mapa.COMP -> "stat-ataque";
         default -> "copiar";
      };
   }

   private static String nombreSeccion(String tipo) {
      if (tipo == null) {
         return "Sin sección";
      }
      return switch (tipo) {
         case Mapa.DEX -> "Dex viva";
         case Mapa.LEGEND -> "Legendarios";
         case Mapa.ESPECIAL -> "Especiales";
         case Mapa.CRIANZA -> "Crianza";
         case Mapa.PLAN -> "Planes de cría";
         case Mapa.COMP -> "Competitivos";
         default -> "Repetidos";
      };
   }

   private static int ocupados(ClientBox caja) {
      int n = 0;
      for (Pokemon p : caja.getSlots()) {
         if (p != null) {
            n++;
         }
      }
      return n;
   }

   private static String nombre(ClientBox caja, int c) {
      String n = "";
      try {
         n = caja.getName() == null ? "" : caja.getName().getString();
      } catch (Throwable ignored) {
      }
      return n.isBlank() ? "Caja " + (c + 1) : n;
   }

   /** ¿Se puede cambiar de sitio una caja de esta sección? DEX va en el orden de la Pokédex. */
   private static boolean reordenable(String tipo) {
      return !Mapa.DEX.equals(tipo) && !soloResultados;
   }

   // ------------------------------------------------------------------ dibujo

   /** Lo que pide la lista: las cajas de cada sección, resultados por caja y el alto total de las filas. */
   private record Contenido(List<List<Integer>> grupos, int[] por, int alto) {
   }

   private static Contenido contenido(ClientPC pc, List<ClientBox> todas) {
      int[] por = Filtros.hay() ? Filtros.porCajaCache(pc) : null;
      List<String> conocidas = java.util.Arrays.asList(SECCIONES);
      String[] tipos = new String[todas.size()];
      for (int c = 0; c < todas.size(); c++) {
         String t = Mapa.tipoDeNombre(todas.get(c));
         tipos[c] = conocidas.contains(t) ? t : null;
      }
      List<List<Integer>> grupos = new ArrayList<>();
      int alto = 0;
      for (String s : SECCIONES) {
         List<Integer> l = new ArrayList<>();
         for (int c = 0; c < todas.size(); c++) {
            if (s == null ? tipos[c] == null : s.equals(tipos[c])) {
               l.add(c);
            }
         }
         grupos.add(l);
         int visibles = 0;
         int hits = 0;
         for (int c : l) {
            int n = por != null && c < por.length ? por[c] : 0;
            hits += n;
            if (!soloResultados || n > 0) {
               visibles++;
            }
         }
         if (l.isEmpty() || soloResultados && hits == 0) {
            continue;
         }
         alto += CAB + 2 + (plegadas.contains(clave(s)) ? 0 : visibles * PASO) + 2;
      }
      return new Contenido(grupos, por, alto);
   }

   /** Cabecera y pie del panel, alrededor de la lista. */
   private static final int CABECERA = 26;
   private static final int PIE = 15;
   /** Grosor de los bordes que se arrastran para cambiar el tamaño. */
   private static final int ASA = 4;

   static int anchoPestana(class_327 f, int n) {
      return 4 + 14 + 4 + f.method_1727("Cajas") + 4 + Math.round(f.method_1727(String.valueOf(n)) * 0.75F) + 6;
   }

   static void dibujar(PCGUI g, class_332 ctx, class_327 f, int arriba) {
      Config cf = Config.actual;
      List<ClientBox> todas = g.getPc().getBoxes();
      boolean hayBusqueda = Filtros.hay();
      if (!hayBusqueda) {
         soloResultados = false;
      }
      Contenido cont = contenido(g.getPc(), todas);
      int rejillaX = Fino.f((g.field_22789 - PCGUI.BASE_WIDTH) / 2 + Guia.OFF_X);
      Disposicion.Panel d = Disposicion.panelCajas(Fino.ancho, Fino.alto, arriba, Fino.pcX(g), Fino.pcAncho(), rejillaX, cf.cajasLado != 1,
         cf.cajasOculto, cf.cajasAncho, cf.cajasAlto, CABECERA + cont.alto() + PIE, anchoPestana(f, todas.size()));
      if (d.pestana()) {
         pestana(g, ctx, f, d, todas.size(), cf.cajasOculto);
         soltarSinMover();
         terminarTamano();
         cursor(0);
         return;
      }
      int x = d.x();
      int y = d.y();
      int w = d.w();
      int h = d.h();
      EstiloPc.panel(ctx, x, y, x + w, y + h);
      if (d.modo() == Disposicion.FLOTANTE) {
         Estilo.borde(ctx, x, y, x + w, y + h, Estilo.RADIO_VENTANA, 0xFF4B3D72);
      }
      Ui.zona(x, y, w, h, () -> { }); // el fondo del panel se queda los clics, no el PC de debajo
      com.lobosnocturnos.nucleo.Tutorial.marcar("cajas", x, y, w, h);

      // cabecera: Cajas N, buscar (solo con resultados), + (desplegar o plegar todo) y ocultar (a la pestaña)
      EstiloPc.icono(ctx, "pc", x + 6, y + 5, 16);
      if (w >= 150) {
         EstiloPc.texto(ctx, f, "Cajas", x + 26, y + 7, 1.25F, Paleta.D_TEXTO);
         Estilo.textoPeque(ctx, String.valueOf(todas.size()), x + 30 + Math.round(f.method_1727("Cajas") * 1.25F), y + 11, Paleta.D_TENUE);
      } else {
         ctx.method_51433(f, "Cajas", x + 25, y + 9, Paleta.D_TEXTO, false);
      }
      int mb = 16;
      int mx3 = x + w - 6 - mb;
      int mx2 = mx3 - 3 - mb;
      int mx1 = mx2 - 3 - mb;
      mini(g, ctx, f, mx1, y + 4, "buscar", null, soloResultados, hayBusqueda, () -> {
            soloResultados = !soloResultados;
            Ui.reiniciarScroll(LISTA);
         }, !hayBusqueda ? "Solo cajas con resultados: escribe antes algo en el buscador."
            : soloResultados ? "Ver todas las cajas." : "Ver solo las cajas con resultados de la búsqueda.");
      boolean algunaPlegada = !plegadas.isEmpty();
      mini(g, ctx, f, mx2, y + 4, "mas", null, false, true, () -> {
         if (algunaPlegada) {
            plegadas.clear();
         } else {
            for (String s : SECCIONES) {
               plegadas.add(clave(s));
            }
         }
      }, algunaPlegada ? "Desplegar todas las secciones." : "Plegar todas las secciones.");
      mini(g, ctx, f, mx3, y + 4, null, d.derecha() ? "»" : "«", false, true, () -> ocultar(true),
         "Ocultar el panel en una pestaña pegada al borde (tecla B).");

      int lx = x + 5, ly = y + CABECERA, lw = w - 10, lh = h - CABECERA - PIE;
      lista(g, ctx, f, todas, cont, lx, ly, lw, lh);
      String pie = cogida >= 0 && moviendo ? "Suelta en su sección para moverla" : "Arrastra cajas para cambiarlas de sitio";
      int pieX = d.asaDerecha() ? x + 6 : x + 16;
      Estilo.textoPeque(ctx, EstiloPc.cortar(f, pie, (int) ((w - 22) / 0.75F)), pieX, y + h - 11, Paleta.D_TENUE);
      asas(ctx, d);
   }

   // ------------------------------------------------------------------ tamaño, ocultar y pestaña

   /** Borde que se arrastra: 0 ninguno, 1 el de abajo (alto), 2 el lateral (ancho), 3 la esquina (los dos). */
   private static int tamano;
   private static int tamRatonX, tamRatonY, tamW, tamH;

   /** Bordes que cambian el tamaño, con su marca de agarre; se registran los últimos para que ganen a las filas. */
   private static void asas(class_332 ctx, Disposicion.Panel d) {
      int x = d.x(), y = d.y(), w = d.w(), h = d.h();
      int ladoX = d.asaDerecha() ? x + w - ASA : x;
      int esq = 10;
      int esqX = d.asaDerecha() ? x + w - esq : x;
      Config cf = Config.actual;
      if (tamano != 0) {
         if (!pulsado()) {
            terminarTamano();
         } else {
            if ((tamano & 2) != 0) {
               int dx = d.asaDerecha() ? Ui.mx - tamRatonX : tamRatonX - Ui.mx;
               cf.cajasAncho = Math.max(Disposicion.CAJAS_MIN, Math.min(Disposicion.CAJAS_MAX, tamW + dx));
            }
            if ((tamano & 1) != 0) {
               int nh = Math.max(Disposicion.CAJAS_ALTO_MIN, tamH + Ui.my - tamRatonY);
               cf.cajasAlto = nh >= d.altoMax() ? 0 : nh; // hasta el pie = sin tope
            }
         }
      }
      boolean sobreAbajo = Ui.encima(x, y + h - ASA, w, ASA);
      boolean sobreLado = Ui.encima(ladoX, y, ASA, h);
      boolean sobreEsq = Ui.encima(esqX, y + h - esq, esq, esq);
      int activo = tamano != 0 ? tamano : sobreEsq ? 3 : sobreLado ? 2 : sobreAbajo ? 1 : 0;
      // marcas de agarre: puntos en el borde lateral, raya abajo y rayas en la esquina (violeta al pasar o arrastrar)
      int cLado = (activo & 2) != 0 ? Paleta.VIOLETA : 0xFF4A5266;
      int cAbajo = (activo & 1) != 0 ? Paleta.VIOLETA : 0xFF4A5266;
      int my = y + h / 2;
      int px = d.asaDerecha() ? x + w - 3 : x + 2;
      for (int i = -2; i <= 2; i++) {
         ctx.method_25294(px, my + i * 3, px + 1, my + i * 3 + 2, cLado);
      }
      int cEsq = activo == 3 ? Paleta.VIOLETA : activo != 0 ? 0xFF6A7386 : 0xFF4A5266;
      for (int i = 0; i < 3; i++) {
         int t = 3 + i * 3; // tres rayas diagonales en la esquina
         for (int j = 0; j < t; j++) {
            int ex = d.asaDerecha() ? x + w - 3 - j : x + 2 + j;
            int ey = y + h - 3 - (t - 1 - j);
            ctx.method_25294(ex, ey, ex + 1, ey + 1, cEsq);
         }
      }
      int mxAbajo = x + w / 2;
      ctx.method_25294(mxAbajo - 8, y + h - 3, mxAbajo + 8, y + h - 2, cAbajo);
      Ui.zona(x, y + h - ASA, w, ASA, () -> empezarTamano(1, d), "Arrastra para cambiar el alto del panel.");
      Ui.zona(ladoX, y, ASA, h, () -> empezarTamano(2, d), "Arrastra para cambiar el ancho del panel.");
      Ui.zona(esqX, y + h - esq, esq, esq, () -> empezarTamano(3, d), "Arrastra para cambiar el tamaño del panel.");
      cursor(activo);
   }

   private static void empezarTamano(int que, Disposicion.Panel d) {
      tamano = que;
      tamRatonX = Ui.mx;
      tamRatonY = Ui.my;
      tamW = d.w();
      tamH = d.h();
   }

   private static void terminarTamano() {
      if (tamano != 0) {
         tamano = 0;
         Config.guardar();
      }
   }

   static void ocultar(boolean si) {
      Config.actual.cajasOculto = si;
      Config.guardar();
      soltarSinMover();
      terminarTamano();
   }

   /** Tecla B: mostrar u ocultar el panel. */
   static void alternar(PCGUI g) {
      tocar(g, () -> ocultar(!Config.actual.cajasOculto));
   }

   /** Al cerrar el PC: sin arrastres a medias y con el cursor normal. */
   static void cerrar() {
      soltarSinMover();
      terminarTamano();
      cursor(0);
   }

   private static void pestana(PCGUI g, class_332 ctx, class_327 f, Disposicion.Panel d, int n, boolean oculto) {
      int x = d.tx(), y = d.ty(), w = d.tw(), h = d.th();
      boolean hov = Ui.encima(x, y, w, h);
      Estilo.relleno(ctx, x, y, x + w, y + h, 4, hov ? Paleta.D_BOTON_HOV : Paleta.D_FONDO);
      Estilo.borde(ctx, x, y, x + w, y + h, 4, hov ? Paleta.VIOLETA : Paleta.D_BORDE);
      EstiloPc.icono(ctx, "minecraft:chest", x + 4, y + 3, 14);
      String num = String.valueOf(n);
      int nw = Math.round(f.method_1727(num) * 0.75F);
      if (d.compacta()) {
         Estilo.textoPeque(ctx, num, x + w - 3 - nw, y + h - 8, Paleta.D_TEXTO);
      } else {
         ctx.method_51433(f, "Cajas", x + 22, y + 6, Paleta.D_TEXTO, false);
         Estilo.textoPeque(ctx, num, x + 22 + f.method_1727("Cajas") + 4, y + 8, Paleta.D_TENUE);
      }
      Ui.zona(x, y, w, h, oculto ? () -> tocar(g, () -> ocultar(false)) : null, oculto ? "Cajas: " + n + " cajas. Clic (o B) para abrir el panel."
         : "Cajas: no hay sitio para el panel con esta ventana y escala de interfaz.");
      com.lobosnocturnos.nucleo.Tutorial.marcar("cajas", x, y, w, h);
   }

   /** Cursor de cambiar tamaño (0 = el normal). Solo se toca cuando cambia. */
   private static int cursorPuesto;
   private static long cursorV, cursorH, cursorD;

   private static void cursor(int tipo) {
      if (tipo == cursorPuesto) {
         return;
      }
      cursorPuesto = tipo;
      try {
         long v = class_310.method_1551().method_22683().method_4490();
         long c = 0L;
         if (tipo == 1) {
            if (cursorV == 0L) {
               cursorV = GLFW.glfwCreateStandardCursor(GLFW.GLFW_VRESIZE_CURSOR);
            }
            c = cursorV;
         } else if (tipo == 2) {
            if (cursorH == 0L) {
               cursorH = GLFW.glfwCreateStandardCursor(GLFW.GLFW_HRESIZE_CURSOR);
            }
            c = cursorH;
         } else if (tipo == 3) {
            if (cursorD == 0L) {
               cursorD = GLFW.glfwCreateStandardCursor(GLFW.GLFW_RESIZE_NWSE_CURSOR);
            }
            c = cursorD != 0L ? cursorD : cursorV;
         }
         GLFW.glfwSetCursor(v, c);
      } catch (Throwable ignored) {
      }
   }

   private static void mini(PCGUI g, class_332 ctx, class_327 f, int x, int y, String icono, String texto, boolean on, boolean activo, Runnable r,
                            String ayuda) {
      boolean hov = activo && Ui.encima(x, y, 16, 16);
      Estilo.relleno(ctx, x, y, x + 16, y + 16, 3, on ? Paleta.D_ON : hov ? Paleta.D_BOTON_HOV : Paleta.D_BOTON);
      Estilo.borde(ctx, x, y, x + 16, y + 16, 3, on || hov ? Paleta.VIOLETA : Paleta.D_BORDE_BOTON);
      if (icono != null) {
         EstiloPc.icono(ctx, icono, x + 2, y + 2, 12);
      } else {
         ctx.method_51433(f, texto, x + (16 - f.method_1727(texto)) / 2 + 1, y + 4, hov ? Paleta.D_TEXTO : Paleta.D_PLATA, false);
      }
      if (!activo) {
         ctx.method_25294(x + 1, y + 1, x + 15, y + 15, 0x900D0F15);
      }
      Ui.zona(x, y, 16, 16, activo ? () -> tocar(g, r) : null, ayuda);
   }

   private static void lista(PCGUI g, class_332 ctx, class_327 f, List<ClientBox> todas, Contenido cont, int x, int y, int w, int h) {
      int actual = -1;
      try {
         actual = g.getStorage().getBox();
      } catch (Throwable ignored) {
      }
      int[] por = cont.por();
      List<List<Integer>> grupos = cont.grupos();
      int alto = cont.alto();
      // arrastrando cerca del borde: la lista se desplaza sola
      if (cogida >= 0 && moviendo) {
         if (Ui.my < y + 12) {
            Ui.desplazar(LISTA, -4);
         } else if (Ui.my > y + h - 12) {
            Ui.desplazar(LISTA, 4);
         }
      }
      Ui.vistaScroll(LISTA, x, y, w, h, alto);
      Ui.recortar(x, y, w - 4, h);
      int yy = y - Ui.desplazamiento(LISTA);
      int rw = w - 5;
      boolean arrastrando = cogida >= 0 && moviendo;
      for (int k = 0; k < SECCIONES.length; k++) {
         List<Integer> l = grupos.get(k);
         String tipo = SECCIONES[k];
         int hits = 0;
         for (int c : l) {
            hits += por != null && c < por.length ? por[c] : 0;
         }
         if (l.isEmpty() || soloResultados && hits == 0) {
            continue;
         }
         boolean plegada = plegadas.contains(clave(tipo));
         if (Ui.visible(yy, CAB)) {
            cabecera(g, ctx, f, tipo, l, todas, hits, por != null, plegada, x, yy, rw);
         }
         yy += CAB + 2;
         if (!plegada) {
            boolean esta = arrastrando && grupoCogida != null && grupoCogida.equals(l);
            List<int[]> otras = new ArrayList<>(); // {caja, y} de las filas de esta sección menos la agarrada
            for (int c : l) {
               int n = por != null && c < por.length ? por[c] : 0;
               if (soloResultados && n == 0) {
                  continue;
               }
               if (esta && c == cogida) {
                  // hueco punteado donde estaba
                  if (Ui.visible(yy, FILA)) {
                     punteado(ctx, x + 7, yy, x + rw, yy + FILA, 0xFF4A5266);
                  }
                  filaX = x + 7;
                  filaW = rw - 7;
               } else {
                  otras.add(new int[]{c, yy});
                  if (Ui.visible(yy, FILA)) {
                     fila(g, ctx, f, todas.get(c), c, tipo, l, c == actual, por != null ? n : -1, x + 7, yy, rw - 7, !arrastrando);
                  }
               }
               yy += PASO;
            }
            if (esta) {
               destino(ctx, otras, x + 7, rw - 7, yy);
            }
         } else if (arrastrando && grupoCogida != null && grupoCogida.equals(l)) {
            destino = -1;
         }
         yy += 2;
      }
      Ui.sinRecorte();
   }

   /** Calcula el puesto de destino de la caja agarrada y pinta la línea donde caerá. */
   private static void destino(class_332 ctx, List<int[]> otras, int x, int w, int fin) {
      int[] ys = new int[otras.size()];
      for (int i = 0; i < ys.length; i++) {
         ys[i] = otras.get(i)[1];
      }
      int p = PlanCajas.destino(Ui.my, ys, fin, FILA, PASO);
      destino = p;
      if (p < 0) {
         return; // fuera de su sección: al soltar no se mueve
      }
      int ly = p < otras.size() ? otras.get(p)[1] - 1 : otras.get(otras.size() - 1)[1] + FILA;
      Estilo.relleno(ctx, x - 1, ly - 2, x + w + 1, ly + 2, 2, Estilo.alfa(Paleta.VIOLETA, 60));
      ctx.method_25294(x, ly - 1, x + w, ly + 1, Paleta.VIOLETA);
   }

   private static void punteado(class_332 ctx, int x0, int y0, int x1, int y1, int c) {
      for (int x = x0 + 2; x < x1 - 2; x += 4) {
         ctx.method_25294(x, y0, Math.min(x + 2, x1 - 2), y0 + 1, c);
         ctx.method_25294(x, y1 - 1, Math.min(x + 2, x1 - 2), y1, c);
      }
      for (int y = y0 + 2; y < y1 - 2; y += 4) {
         ctx.method_25294(x0, y, x0 + 1, Math.min(y + 2, y1 - 2), c);
         ctx.method_25294(x1 - 1, y, x1, Math.min(y + 2, y1 - 2), c);
      }
   }

   private static void cabecera(PCGUI g, class_332 ctx, class_327 f, String tipo, List<Integer> l, List<ClientBox> todas, int hits,
                                boolean busqueda, boolean plegada, int x, int y, int w) {
      int color = colorSeccion(tipo);
      boolean hov = Ui.encima(x, y, w, CAB);
      // degradado del color de la sección hacia la derecha y borde izquierdo
      int tramos = 12;
      int fin = w * 85 / 100;
      for (int i = 0; i < tramos; i++) {
         int a = (hov ? 0x50 : 0x38) * (tramos - i) / tramos;
         int x0 = x + fin * i / tramos, x1 = x + fin * (i + 1) / tramos;
         ctx.method_25294(x0, y, x1, y + CAB, Estilo.alfa(color, a));
      }
      Estilo.relleno(ctx, x, y, x + 2, y + CAB, 1, color);
      Estilo.textoPeque(ctx, plegada ? "▸" : "▾", x + 5, y + 6, Paleta.D_TENUE);
      EstiloPc.icono(ctx, iconoSeccion(tipo), x + 12, y + 3, 12);
      String cod = tipo == null ? "OTRAS" : tipo;
      ctx.method_51433(f, cod, x + 28, y + 5, color, false);
      String n = String.valueOf(l.size());
      int nw = Math.round(f.method_1727(n) * 0.75F);
      int der = x + w - 5 - nw;
      Estilo.textoPeque(ctx, n, der, y + 7, Paleta.D_TENUE);
      if (hits > 0) {
         int pw = EstiloPc.anchoPastilla(f, String.valueOf(hits));
         der -= pw + 4;
         EstiloPc.pastilla(ctx, f, String.valueOf(hits), der, y + 4, Paleta.VIOLETA);
      }
      int total = 0;
      for (int c : l) {
         total += ocupados(todas.get(c));
      }
      final String k = clave(tipo);
      Ui.zona(x, y, w, CAB, () -> tocar(g, () -> {
            if (!plegadas.remove(k)) {
               plegadas.add(k);
            }
         }), cod + " · " + nombreSeccion(tipo) + " · " + l.size() + (l.size() == 1 ? " caja · " : " cajas · ") + total + " Pokémon"
            + (busqueda ? " · " + hits + " con la búsqueda" : ""), plegada ? "Clic: desplegar" : "Clic: plegar");
   }

   private static void fila(PCGUI g, class_332 ctx, class_327 f, ClientBox caja, int c, String tipo, List<Integer> grupo, boolean actual,
                            int encontrados, int x, int y, int w, boolean flechas) {
      boolean hov = Ui.encima(x, y, w, FILA);
      if (actual) {
         Estilo.relleno(ctx, x, y, x + w, y + FILA, 3, Paleta.D_ON);
         ctx.method_25294(x, y + 1, x + 2, y + FILA - 1, Paleta.VIOLETA);
      } else if (hov) {
         Estilo.relleno(ctx, x, y, x + w, y + FILA, 3, 0xFF232835);
      }
      boolean bloq = Config.bloqueada(c);
      boolean mueve = reordenable(tipo) && grupo.size() > 1;
      if (mueve) {
         EstiloPc.asa(ctx, x + 4, y + 5, hov ? Paleta.D_TENUE : Paleta.D_ASA);
      }
      String nombre = nombre(caja, c);
      int n = ocupados(caja);
      int cap = caja.getSlots().size();
      String cuenta = n + "/" + cap;
      int cw = Math.round(f.method_1727(cuenta) * 0.75F);
      int der = x + w - 4 - Math.max(cw, Math.round(f.method_1727("30/30") * 0.75F));
      Estilo.textoPeque(ctx, cuenta, x + w - 4 - cw, y + 6, n >= cap ? Paleta.D_TENUE : Paleta.D_PLATA);
      if (bloq || actual || hov) {
         der -= 11;
         EstiloPc.icono(ctx, "candado", der, y + 4, 8);
         if (!bloq) {
            ctx.method_25294(der, y + 4, der + 8, y + 12, actual ? 0xB03B2D5C : 0xB0232835); // apagado: aún sin bloquear
         }
      }
      int pastX = -1, pastW = 0;
      if (encontrados > 0) {
         String e = String.valueOf(encontrados);
         int pw = EstiloPc.anchoPastilla(f, e);
         der -= pw + 3;
         EstiloPc.pastilla(ctx, f, e, der, y + 3, Paleta.VIOLETA);
         pastX = der;
         pastW = pw;
      }
      int idx = grupo.indexOf(c);
      boolean flechasAqui = flechas && hov && mueve;
      if (flechasAqui) {
         der -= 2 * 11 + 2;
      }
      int nx = x + 12;
      ctx.method_51433(f, EstiloPc.cortar(f, nombre, der - nx - 3), nx, y + 4, actual ? Paleta.D_TEXTO : n == 0 ? Paleta.D_TENUE : 0xFFD5D9E2, false);
      String info = "Caja " + (c + 1) + " · " + nombre + " · " + n + " Pokémon" + (bloq ? " · bloqueada" : "")
         + (encontrados >= 0 ? " · " + encontrados + " con la búsqueda" : "");
      final int destinoCaja = c;
      Ui.zonaDoble(x, y, w, FILA, () -> pulsar(c, tipo, grupo, y, nombre, cuenta), () -> {
            boolean b = Config.alternarBloqueo(destinoCaja);
            Motor.aviso(b ? "Caja " + (destinoCaja + 1) + " bloqueada: al organizar no entra ni sale nada de ella y no se mueve."
                  : "Caja " + (destinoCaja + 1) + " desbloqueada.", b ? com.lobosnocturnos.nucleo.Paleta.AMBAR : com.lobosnocturnos.nucleo.Paleta.PLATA);
            Acciones.sonido(g, CobblemonSounds.PC_CLICK);
         }, info, (bloq ? "Clic: ir · Clic derecho: desbloquear" : "Clic: ir · Clic derecho: bloquear") + (mueve ? " · Arrastra para moverla" : ""));
      if (pastX >= 0 && flechas) {
         // la pastilla de resultados: ir a la caja señalando el primero que cumple
         Ui.zona(pastX - 1, y + 1, pastW + 2, FILA - 2, () -> Acciones.ir(g, destinoCaja, Buscador.primerHueco(g.getPc(), destinoCaja)),
            encontrados + (encontrados == 1 ? " cumple" : " cumplen") + " la búsqueda en esta caja.", "Clic: ir y señalar el primero");
      }
      if (flechasAqui) {
         int ax = der + 3;
         flecha(g, ctx, ax, y + 3, "arriba", idx > 0, () -> mover(g, grupo, idx, idx - 1), "Subir esta caja un puesto.");
         flecha(g, ctx, ax + 11, y + 3, "abajo", idx < grupo.size() - 1, () -> mover(g, grupo, idx, idx + 1), "Bajar esta caja un puesto.");
      }
   }

   private static void flecha(PCGUI g, class_332 ctx, int x, int y, String icono, boolean activo, Runnable r, String ayuda) {
      boolean hov = activo && Ui.encima(x, y, 10, 10);
      Estilo.relleno(ctx, x, y, x + 10, y + 10, 2, hov ? 0xFF4A5266 : Paleta.D_BORDE_BOTON);
      EstiloPc.icono(ctx, icono, x + 1, y + 1, 8);
      if (!activo) {
         ctx.method_25294(x, y, x + 10, y + 10, 0xA0232835);
      }
      Ui.zona(x, y, 10, 10, activo ? () -> tocar(g, r) : null, ayuda);
   }

   /** La fila agarrada, siguiendo al ratón (encima de todo). */
   static void dibujarArrastre(PCGUI g, class_332 ctx, class_327 f) {
      if (cogida < 0) {
         return;
      }
      if (!pulsado()) {
         soltar(g); // el "soltar" se perdió (fuera de la ventana): se cierra igual
         return;
      }
      if (!moviendo && Math.abs(Ui.my - cogidaY) > 3 && grupoCogida != null && grupoCogida.size() > 1) {
         moviendo = true;
      }
      if (!moviendo || filaW <= 0) {
         return;
      }
      int x = filaX + 10;
      int w = Math.max(40, filaW - 12);
      int y = Ui.my - cogidaDy;
      class_4587 m = ctx.method_51448();
      m.method_22903();
      m.method_46416(x, y, 50F);
      m.method_22907(new Quaternionf().rotationZ((float) Math.toRadians(-2)));
      Estilo.relleno(ctx, 2, 4, w + 2, FILA + 4, 3, 0x70000000);
      Estilo.relleno(ctx, 0, 0, w, FILA, 3, Paleta.D_BOTON_HOV);
      Estilo.borde(ctx, 0, 0, w, FILA, 3, Paleta.VIOLETA);
      EstiloPc.asa(ctx, 5, 5, Paleta.D_TENUE);
      int cw = Math.round(f.method_1727(cuentaCogida) * 0.75F);
      ctx.method_51433(f, EstiloPc.cortar(f, nombreCogida, w - 20 - cw - 6), 13, 4, Paleta.D_TEXTO, false);
      Estilo.textoPeque(ctx, cuentaCogida, w - 4 - cw, 6, Paleta.D_TENUE);
      m.method_22909();
   }

   private static boolean pulsado() {
      try {
         long v = class_310.method_1551().method_22683().method_4490();
         return GLFW.glfwGetMouseButton(v, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
      } catch (Throwable t) {
         return false;
      }
   }

   // ------------------------------------------------------------------ clic, arrastre y mover

   private static String tipoCogida;

   private static void pulsar(int c, String tipo, List<Integer> grupo, int y, String nombre, String cuenta) {
      cogida = c;
      cogidaY = Ui.my;
      cogidaDy = Ui.my - y;
      moviendo = false;
      grupoCogida = reordenable(tipo) ? new ArrayList<>(grupo) : null;
      tipoCogida = tipo;
      destino = -1;
      nombreCogida = nombre;
      cuentaCogida = cuenta;
      filaW = 0;
   }

   private static void soltarSinMover() {
      cogida = -1;
      moviendo = false;
      grupoCogida = null;
   }

   /** Se suelta el botón izquierdo (sobre el PC o fuera): ir a la caja o moverla a su sitio nuevo. */
   static void soltar(PCGUI g) {
      terminarTamano();
      if (cogida < 0) {
         return;
      }
      int c = cogida;
      boolean movida = moviendo;
      List<Integer> grupo = grupoCogida;
      int d = destino;
      soltarSinMover();
      if (!movida) {
         Acciones.ir(g, c, -1);
         return;
      }
      if (grupo == null || d < 0) {
         Motor.aviso("Suelta la caja dentro de su sección" + (tipoCogida == null ? "" : " (" + tipoCogida + ")") + " para moverla.", Paleta.PLATA);
         return;
      }
      mover(g, grupo, grupo.indexOf(c), d);
   }

   /**
    * Lleva la caja que está en el puesto "de" de su sección al puesto "a" (contando sin ella): las de en medio corren
    * un puesto. Mover = el contenido y el nombre de cada caja van a su posición nueva (Motor), con vista previa.
    */
   static void mover(PCGUI g, List<Integer> grupo, int de, int a) {
      if (Motor.activo) {
         return;
      }
      ClientPC pc = g.getPc();
      List<ClientBox> cajas = pc.getBoxes();
      PlanCajas.Resultado r = PlanCajas.mover(Plan.foto(pc), Motor.actuales(pc), grupo, de, a, Config::bloqueada,
         c -> nombre(cajas.get(c), c));
      if (r == null) {
         return; // se queda donde estaba
      }
      if (r.error() != null) {
         Motor.aviso(r.error(), Paleta.AMBAR);
         return;
      }
      int mov = Plan.faltan(pc, r.objetivo());
      int ren = r.renombradas();
      String quien = nombre(cajas.get(r.caja()), r.caja());
      String t = "Así quedará: " + quien + " al puesto " + (r.puesto() + 1) + " · "
         + (mov == 1 ? "se mueve 1 Pokémon" : "se mueven " + mov + " Pokémon") + (ren == 0 ? "." : ren == 1 ? " y se renombra 1 caja." : " y se renombran " + ren + " cajas.");
      Organizar.mostrar(r.objetivo(), r.nombres(), null, t, "Moviendo cajas…", "Mover");
      Acciones.sonido(g, CobblemonSounds.PC_CLICK);
   }

   static boolean arrastrando() {
      return cogida >= 0 && moviendo;
   }
}
