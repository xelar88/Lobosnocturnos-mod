package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.class_2561;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_342;
import net.minecraft.class_437;
import org.lwjgl.glfw.GLFW;

/**
 * Buscador del PC del clan, en la barra de arriba del PC (MenuPc lo coloca en cada fotograma; Ctrl+F lo enfoca):
 * resalta lo que cumple la consulta (es un filtro más: se suma a los de IVs y a los del Centro) y enseña cuántos
 * cumplen y en cuántas cajas. «Traer aquí (N)», pegado al buscador (o Enter, o Guardadas > Juntar aquí), trae a la caja actual lo encontrado,
 * con vista previa antes de mover nada (nunca saca nada de DEX, COMP ni PLAN), y "Guardar" la apunta en la lista.
 */
final class Buscador {
   private static final int ALTO = 18;
   /** Ancho del buscador; lo decide el dock en cada fotograma. */
   private static int ANCHO_CAMPO = 150;
   private static final String AYUDA = "Escribe lo que buscas: nombre o mote, shiny, macho/hembra, 5x31, ata31 vel31, oculta, "
      + "grupo:dragon, tipo:fuego, nat:firme, nv>50, #25, legend, ditto. Un espacio suma condiciones, \" o \" o | da "
      + "alternativas y un - delante excluye. Enter: traer aquí lo encontrado · Esc: vaciar · ↑ ↓: búsquedas recientes.";
   /** Búsquedas recientes de esta partida (↑ ↓ en el buscador). */
   static final Traer.Recientes RECIENTES = new Traer.Recientes(10);
   /** Rectángulo de «N en M cajas» (clic = siguiente caja con resultados); w = 0 si no se pinta. */
   private static int cx, cy, cw, ch;
   /** Caja vacía a la que proponer ir desde la vista previa (-1 = ninguna). */
   private static int previaLibre = -1;

   private static class_342 campo;
   private static PCGUI pantalla;
   /** Vista previa de "Juntar aquí": objetivo calculado y qué huecos de la caja cambian. */
   private static Map<Integer, UUID[]> previa;
   private static int previaCaja = -1;
   private static final List<Integer> entran = new ArrayList<>();
   private static final List<Integer> salen = new ArrayList<>();
   private static String previaTexto;

   private Buscador() {
   }

   /** Rectángulo del buscador en unidades finas (lo coloca la barra del PC en cada fotograma). */
   private static int fx, fy, fh = ALTO;
   /** Ancho de la parte que enfoca el campo (sin el ✕ ni el atajo de la derecha). */
   private static int zonaW = 100;
   /** Solo se aceptan clics que manda el propio buscador (el PC reparte clics con sus coordenadas). */
   private static boolean propio;

   private static int[] sitio(PCGUI g) {
      return new int[]{Math.max(40, Fino.pcX(g) + 14), Math.max(2, Fino.pcY(g) - ALTO - 4)};
   }

   /** Se pinta en este fotograma (con la barra recogida no: sus clics no deben enfocar un campo invisible). */
   private static boolean enPantalla;

   /** La barra coloca el buscador (unidades finas): caja de w×h. */
   static void colocar(int x, int y, int w, int h) {
      enPantalla = true;
      fx = x;
      fy = y;
      fh = h;
      ANCHO_CAMPO = w;
   }

   /** Barra recogida: el buscador no está a la vista. */
   static void esconder() {
      enPantalla = false;
      if (escribiendo()) {
         soltar();
      }
   }

   /** Ctrl+F: enfoca el campo (si está a la vista). */
   static boolean enfocar() {
      if (campo == null || pantalla == null || !enPantalla) {
         return false;
      }
      pantalla.method_25395(campo);
      campo.method_25365(true);
      return true;
   }

   /** Al abrir el PC: crea la caja de texto con lo último buscado. */
   static void alAbrir(PCGUI g) {
      pantalla = g;
      cancelarPrevia();
      Fino.preparar();
      int[] s = sitio(g);
      fx = s[0];
      fy = s[1];
      class_327 f = net.minecraft.class_310.method_1551().field_1772;
      campo = new class_342(f, fx + 4, fy + (ALTO - 8) / 2, ANCHO_CAMPO - 8, 9, class_2561.method_43470("Buscar")) {
         @Override
         public boolean method_25402(double x, double y, int boton) {
            return propio && super.method_25402(x, y, boton);
         }

         @Override
         public boolean method_25405(double x, double y) {
            return propio && super.method_25405(x, y);
         }
      };
      campo.method_1858(false); // sin el marco de Minecraft: lo pinta el buscador
      campo.method_1880(120);
      campo.method_1852(Filtros.consulta.texto);
      campo.method_1863(t -> {
         Filtros.consulta = Consulta.de(t);
         cancelarPrevia();
      });
      // solo como hijo seleccionable (recibe letras y foco); el dibujo lo hace la capa fina
      try {
         java.lang.reflect.Method m = net.minecraft.class_437.class.getDeclaredMethod("method_25429", net.minecraft.class_364.class);
         m.setAccessible(true);
         m.invoke(g, campo);
      } catch (ReflectiveOperationException | RuntimeException e) {
         Screens.getButtons(g).add(campo);
      }
   }

   /** Pone una búsqueda (ventana de cajas): dispara el oyente y se aplica como si se hubiera escrito. */
   static void ponerTexto(String t) {
      if (campo != null) {
         campo.method_1852(t == null ? "" : t);
      } else {
         Filtros.consulta = Consulta.de(t);
      }
   }

   /** Al quitar los filtros desde la barra o el Centro, también se vacía la caja de texto. */
   static void borrarTexto() {
      if (campo != null && !campo.method_1882().isEmpty()) {
         campo.method_1852("");
      }
   }

   static boolean escribiendo() {
      return campo != null && campo.method_25370();
   }

   private static void soltar() {
      if (campo != null) {
         campo.method_25365(false);
         if (pantalla != null && pantalla.method_25399() == campo) {
            pantalla.method_25395(null);
         }
      }
   }

   /** Teclas mientras se escribe: van al campo y no al PC (si no, la "e" cerraría el PC). false = consumida. */
   static boolean tecla(int tecla, int scan, int mods) {
      if (tecla == GLFW.GLFW_KEY_F && (mods & GLFW.GLFW_MOD_CONTROL) != 0) {
         return !enfocar(); // Ctrl+F: al buscador
      }
      boolean enter = tecla == GLFW.GLFW_KEY_ENTER || tecla == GLFW.GLFW_KEY_KP_ENTER;
      if (!escribiendo()) {
         // con la vista previa a la vista: Enter = mover, Esc = cancelar; Esc con búsqueda la vacía antes de cerrar el PC
         if (previa != null && pantalla != null && (enter || tecla == GLFW.GLFW_KEY_ESCAPE)) {
            if (enter) {
               confirmarPrevia(pantalla);
            } else {
               cancelarPrevia();
               Acciones.sonido(pantalla, CobblemonSounds.PC_CLICK);
            }
            return false;
         }
         if (tecla == GLFW.GLFW_KEY_ESCAPE && campo != null && !Filtros.consulta.vacia()) {
            RECIENTES.anotar(Filtros.consulta.texto);
            ponerTexto("");
            Motor.aviso("Búsqueda vaciada. Esc otra vez cierra el PC.", Paleta.PLATA);
            return false;
         }
         return true;
      }
      if (tecla == GLFW.GLFW_KEY_ESCAPE) {
         if (!campo.method_1882().isEmpty()) {
            RECIENTES.anotar(campo.method_1882());
            campo.method_1852(""); // primero vacía; otro Esc suelta el teclado
         } else {
            soltar();
         }
         return false;
      }
      if (enter) {
         RECIENTES.anotar(campo.method_1882());
         soltar();
         if (pantalla != null && Filtros.hay()) {
            juntar(pantalla); // Enter = traer aquí (con su vista previa de siempre)
         }
         return false;
      }
      if (tecla == GLFW.GLFW_KEY_UP || tecla == GLFW.GLFW_KEY_DOWN) {
         String t = tecla == GLFW.GLFW_KEY_UP ? RECIENTES.anterior(campo.method_1882()) : RECIENTES.siguiente();
         if (t != null) {
            campo.method_1852(t);
            campo.method_1872(false); // cursor al final
         }
         return false;
      }
      campo.method_25404(tecla, scan, mods);
      return false;
   }

   /** Clic: enfoca o suelta el campo; el resto lo llevan las zonas de Ui. true = consumido. */
   static boolean clic(PCGUI g, double mx, double my) {
      if (campo == null || !enPantalla) {
         return false;
      }
      Fino.preparar();
      double vx = mx / Fino.k, vy = my / Fino.k;
      if (cw > 0 && vx >= cx && vx < cx + cw && vy >= cy && vy < cy + ch) {
         if (escribiendo()) {
            soltar();
         }
         irSiguiente(g);
         return true;
      }
      boolean dentro = vx >= fx && vx < fx + zonaW && vy >= fy && vy < fy + fh;
      if (dentro) {
         g.method_25395(campo);
         campo.method_25365(true);
         propio = true;
         try {
            campo.method_25402(Math.max(campo.method_46426(), vx), campo.method_46427() + 1, 0);
         } finally {
            propio = false;
         }
         return true;
      }
      if (escribiendo()) {
         soltar();
      }
      return false;
   }

   /**
    * Caja de búsqueda de la barra del PC: lupa del clan, lo escrito y, debajo, «N en M cajas»; a la derecha el
    * atajo Ctrl F (o ✕ para vaciar si hay búsqueda o filtros).
    */
   static void dibujarCampo(PCGUI g, class_332 ctx, class_327 f) {
      if (campo == null || pantalla != g) {
         return;
      }
      int x = fx, y = fy, w = ANCHO_CAMPO, h = fh;
      boolean foco = campo.method_25370();
      boolean hay = Filtros.hay();
      int fondo = 0xFF0D0F15;
      if (foco || !Filtros.consulta.vacia()) {
         com.lobosnocturnos.nucleo.Estilo.relleno(ctx, x - 1, y - 1, x + w + 1, y + h + 1, 5, com.lobosnocturnos.nucleo.Estilo.alfa(Paleta.VIOLETA, 60));
      }
      com.lobosnocturnos.nucleo.Estilo.relleno(ctx, x, y, x + w, y + h, 4, fondo);
      com.lobosnocturnos.nucleo.Estilo.borde(ctx, x, y, x + w, y + h, 4, foco || !Filtros.consulta.vacia() ? Paleta.VIOLETA : Paleta.D_BORDE_BOTON);
      int ic = h >= 33 ? 24 : 16;
      if (w < 70) {
         ic = Math.min(ic, h - 6);
      }
      EstiloPc.icono(ctx, "buscar", x + 5, y + (h - ic) / 2, ic);
      int tx = x + 5 + ic + 5;
      // derecha: ✕ si hay algo que quitar; si no, el atajo
      int der = x + w - 4;
      if (hay) {
         int qw = 13;
         int qx = der - qw;
         boolean hov = Ui.encima(qx, y + 3, qw, h - 6);
         if (hov) {
            com.lobosnocturnos.nucleo.Estilo.relleno(ctx, qx, y + 3, qx + qw, y + h - 3, 3, com.lobosnocturnos.nucleo.Estilo.alfa(Paleta.ROJO, 112));
         }
         ctx.method_51433(f, "✕", qx + 3, y + (h - 8) / 2 + 1, hov ? Paleta.D_TEXTO : Paleta.D_PLATA, false);
         Ui.zona(qx, y + 3, qw, h - 6, () -> {
            Filtros.limpiar();
            Acciones.sonido(g, CobblemonSounds.PC_CLICK);
         }, "Vaciar el buscador y quitar todos los filtros.");
         der = qx - 3;
      } else if (w >= 120) {
         String k = "Ctrl F";
         int kw = Math.round(f.method_1727(k) * 0.75F) + 6;
         int kx = der - kw;
         int ky = y + (h - 11) / 2;
         com.lobosnocturnos.nucleo.Estilo.relleno(ctx, kx, ky, kx + kw, ky + 11, 2, 0xFF161A22);
         com.lobosnocturnos.nucleo.Estilo.borde(ctx, kx, ky, kx + kw, ky + 11, 2, 0xFF555D70);
         ctx.method_25294(kx + 2, ky + 10, kx + kw - 2, ky + 11, 0xFF555D70);
         com.lobosnocturnos.nucleo.Estilo.textoPeque(ctx, k, kx + 3, ky + 3, Paleta.D_PLATA);
         der = kx - 3;
      }
      zonaW = Math.max(10, der - x);
      int tw = Math.max(10, der - tx);
      boolean dos = h >= 22;
      int l1 = dos ? y + (h - 17) / 2 : y + (h - 8) / 2;
      campo.method_46421(tx);
      campo.method_46419(l1);
      campo.method_25358(tw);
      if (campo.method_1882().isEmpty() && !foco) {
         ctx.method_51433(f, EstiloPc.cortar(f, "Buscar en el PC…", tw), tx, l1, Paleta.D_TENUE, false);
      }
      com.lobosnocturnos.nucleo.PantallaFina.recortar(ctx, tx, y, tx + tw, y + h);
      try {
         campo.method_25394(ctx, Ui.mx, Ui.my, 0F);
      } finally {
         ctx.method_44380();
      }
      if (dos) {
         String linea;
         int color;
         if (hay) {
            int total = Guia.totalFiltro();
            int[] por = Filtros.porCajaCache(g.getPc());
            int cajas = 0;
            for (int n : por) {
               if (n > 0) {
                  cajas++;
               }
            }
            linea = total == 0 ? "Nada en el PC" : total + " en " + cajas + (cajas == 1 ? " caja" : " cajas");
            color = total == 0 ? Paleta.ROJO : Paleta.AMBAR;
         } else {
            linea = "shiny 5x31 grupo:dragon";
            color = 0xFF5F6676;
         }
         String corto = EstiloPc.cortar(f, linea, (int) (tw / 0.75F));
         com.lobosnocturnos.nucleo.Estilo.textoPeque(ctx, corto, tx, l1 + 11, color);
         cw = 0;
         if (hay && Guia.totalFiltro() > 0) {
            cx = tx - 1;
            cy = l1 + 10;
            cw = Math.round(f.method_1727(corto) * 0.75F) + 3;
            ch = 8;
            if (Ui.encima(cx, cy, cw, ch)) {
               ctx.method_25294(cx + 1, cy + 7, cx + cw - 2, cy + 8, color); // subrayado: se puede pulsar
            }
         }
      } else {
         cw = 0;
      }
      Ui.zona(x, y, zonaW, h, null, AYUDA);
      if (cw > 0) {
         Ui.zona(cx, cy, cw, ch, () -> { }, "Clic: ir a la siguiente caja con resultados (y señalar el primero).");
      }
      if (!Filtros.consulta.vacia() && foco) {
         String r = Filtros.consulta.resumen();
         int ry = y + h + 4;
         com.lobosnocturnos.nucleo.Estilo.relleno(ctx, x, ry - 2, x + f.method_1727(r) + 8, ry + 10, 2, 0xE0000000);
         ctx.method_51433(f, r, x + 4, ry, Paleta.PLATA, false);
      }
   }

   /** ¿La búsqueda escrita está entre las guardadas? */
   static boolean guardada() {
      List<String> l = Config.actual.busquedas;
      return l != null && l.contains(Filtros.consulta.texto);
   }

   /** Guarda la búsqueda escrita (las 12 últimas) o la olvida si ya estaba. */
   static void alternarGuardada(PCGUI g) {
      String q = Filtros.consulta.texto;
      if (Filtros.consulta.vacia()) {
         return;
      }
      List<String> l = new ArrayList<>(Config.actual.busquedas == null ? List.of() : Config.actual.busquedas);
      if (l.contains(q)) {
         l.remove(q);
      } else {
         l.add(0, q);
         while (l.size() > 12) {
            l.remove(l.size() - 1);
         }
      }
      Config.actual.busquedas = l;
      Config.guardar();
      Acciones.sonido(g, CobblemonSounds.PC_CLICK);
   }

   /** Juntar aquí (botón «Traer aquí», Enter o el desplegable Guardadas): calcula y enseña la vista previa. */
   static void juntar(PCGUI g) {
      if (campo != null && pantalla == g && Filtros.hay()) {
         previa(g);
      }
   }

   /** Por qué no se toca una caja para traer (null = se puede): DEX, COMP, PLAN o bloqueada. */
   private static java.util.function.IntFunction<String> noSe(List<String> nombres) {
      return c -> Traer.porQue(c < nombres.size() ? nombres.get(c) : null, Config.bloqueada(c));
   }

   private static Traer.Resumen resumenCache;
   private static long resumenHasta;
   private static int resumenCaja = -2;

   /** Lo que enseña el botón «Traer aquí» (null = sin búsqueda); recalculado como mucho 4 veces por segundo. */
   static Traer.Resumen resumenTraer(PCGUI g) {
      if (!Filtros.hay() || campo == null || pantalla != g) {
         return null;
      }
      try {
         long ahora = System.currentTimeMillis();
         int caja = g.getStorage().getBox();
         if (resumenCache == null || ahora > resumenHasta || caja != resumenCaja) {
            ClientPC pc = g.getPc();
            int[] por = Filtros.porCajaCache(pc);
            List<ClientBox> cajas = pc.getBoxes();
            int tam = caja >= 0 && caja < cajas.size() ? cajas.get(caja).getSlots().size() : 0;
            resumenCache = Traer.resumen(por, caja, tam, noSe(Motor.actuales(pc)));
            resumenCaja = caja;
            resumenHasta = ahora + 250L;
         }
         return resumenCache;
      } catch (RuntimeException e) {
         return null; // sin botón antes que sin capas (un fallo al pintar las apaga)
      }
   }

   /** Botón «Traer aquí (N)» pegado al buscador (lo coloca la barra). */
   static void dibujarTraer(PCGUI g, class_332 ctx, class_327 f, Traer.Resumen r, int x, int y, int w, int h, boolean corto) {
      int libre = -1;
      if (r.activo() && r.caben() < r.candidatos() && Ui.encima(x, y, w, h)) {
         libre = Traer.cajaLibre(Plan.foto(g.getPc()), g.getStorage().getBox(), noSe(Motor.actuales(g.getPc())));
      }
      String ayuda = r.ayuda(libre);
      int color = !r.activo() ? Paleta.CABECERA : r.caben() >= r.candidatos() ? Paleta.MORADO : Paleta.AMBAR;
      Ui.boton(x, y, w, h, r.etiqueta(corto), color, true, () -> {
         if (r.activo()) {
            juntar(g);
         } else {
            Motor.aviso(ayuda, Paleta.AMBAR);
            Acciones.sonido(g, CobblemonSounds.PC_CLICK);
         }
      }, ayuda);
      com.lobosnocturnos.nucleo.Tutorial.marcar("traer", x, y, w, h);
   }

   /** «N en M cajas» pulsado: a la siguiente caja con resultados, señalando el primero. */
   private static void irSiguiente(PCGUI g) {
      ClientPC pc = g.getPc();
      int[] por = Filtros.porCaja(pc);
      int c = Traer.siguienteConResultados(por, g.getStorage().getBox());
      if (c < 0) {
         Motor.aviso("La búsqueda no encuentra nada en el PC.", Paleta.PLATA);
         return;
      }
      Acciones.ir(g, c, primerHueco(pc, c));
   }

   /** Primer hueco de una caja que cumple la búsqueda (-1 si ninguno). */
   static int primerHueco(ClientPC pc, int c) {
      List<Pokemon> slots = pc.getBoxes().get(c).getSlots();
      for (int h = 0; h < slots.size(); h++) {
         if (slots.get(h) != null && Filtros.cumple(slots.get(h))) {
            return h;
         }
      }
      return -1;
   }

   // ------------------------------------------------------------------ juntar aquí

   static void cancelarPrevia() {
      previa = null;
      previaCaja = -1;
      previaLibre = -1;
      entran.clear();
      salen.clear();
      previaTexto = null;
   }

   private static void previa(PCGUI g) {
      cancelarPrevia();
      Organizar.cancelar();
      ClientPC pc = g.getPc();
      int caja = g.getStorage().getBox();
      List<ClientBox> cajas = pc.getBoxes();
      if (caja < 0 || caja >= cajas.size()) {
         return;
      }
      Map<UUID, Pokemon> porUuid = new HashMap<>();
      for (ClientBox b : cajas) {
         for (Pokemon p : b.getSlots()) {
            if (p != null) {
               porUuid.put(p.getUuid(), p);
            }
         }
      }
      java.util.function.IntFunction<String> no = noSe(Motor.actuales(pc));
      Map<Integer, UUID[]> foto = Plan.foto(pc);
      Traer.Resultado r = Traer.calcular(foto, caja, u -> porUuid.containsKey(u) && Filtros.cumple(porUuid.get(u)),
         (a, b) -> Criterio.POR_DEX.compare(porUuid.get(a), porUuid.get(b)), no);
      if (r.error() != null) {
         int libre = r.candidatos() > 0 ? Traer.cajaLibre(foto, caja, no) : -1;
         Motor.aviso(r.error() + (libre >= 0 ? " La caja " + (libre + 1) + " está vacía." : ""), Paleta.AMBAR);
         Acciones.sonido(g, CobblemonSounds.PC_CLICK);
         return;
      }
      previa = r.objetivo();
      previaCaja = caja;
      entran.addAll(r.entran());
      salen.addAll(r.salen());
      previaTexto = Traer.texto(r);
      previaLibre = r.quedan() > 0 ? Traer.cajaLibre(foto, caja, no) : -1;
      Acciones.sonido(g, CobblemonSounds.PC_CLICK);
   }

   private static void confirmarPrevia(PCGUI g) {
      Map<Integer, UUID[]> obj = previa;
      cancelarPrevia();
      if (obj != null) {
         Acciones.lanzar(g, obj, null, "Juntando lo que buscas…");
      }
   }

   static void dibujarPrevia(PCGUI g, class_332 ctx, class_327 f) {
      if (previa == null || campo == null || pantalla != g) {
         return;
      }
      if (Motor.activo || g.getStorage().getBox() != previaCaja) {
         cancelarPrevia(); // cambió de caja: la vista previa ya no vale
         return;
      }
      int x0 = (g.field_22789 - PCGUI.BASE_WIDTH) / 2 + Guia.OFF_X;
      int y0 = (g.field_22790 - PCGUI.BASE_HEIGHT) / 2 + Guia.OFF_Y;
      ctx.method_51448().method_22903();
      ctx.method_51448().method_22905(1F / Fino.k, 1F / Fino.k, 1F); // los huecos van a la escala del PC
      for (int h : entran) {
         int sx = x0 + (h % Guia.COLUMNAS) * Guia.PASO, sy = y0 + (h / Guia.COLUMNAS) * Guia.PASO;
         boolean sale = salen.contains(h);
         ctx.method_25294(sx, sy, sx + Guia.TAM, sy + Guia.TAM, sale ? 0x60FF3030 : 0x40F2C14E);
         ctx.method_49601(sx - 1, sy - 1, Guia.TAM + 2, Guia.TAM + 2, Paleta.AMBAR);
         ctx.method_51433(f, sale ? "⇄" : "+", sx + 2, sy + 2, Paleta.AMBAR, false);
      }
      ctx.method_51448().method_22909();
      int w = f.method_1727(previaTexto) + 12;
      int bw = 70;
      int nb = previaLibre >= 0 ? 3 : 2;
      int ancho = Math.max(w, nb * bw + (nb - 1) * 4);
      int px = Fino.pcX(g) + Fino.f(85) + (Fino.f(263) - ancho) / 2;
      int py = Fino.f(y0 + 5 * Guia.PASO) - 30;
      ctx.method_25294(px - 3, py - 3, px + ancho + 3, py + 36, Paleta.FONDO);
      ctx.method_49601(px - 3, py - 3, ancho + 6, 39, Paleta.AMBAR);
      Ui.zona(px - 3, py - 3, ancho + 6, 39, () -> { }); // la previa tapa la última fila: su clic no coge al de debajo
      ctx.method_51433(f, previaTexto, px + (ancho - f.method_1727(previaTexto)) / 2, py, Paleta.CUERPO, false);
      Ui.boton(px, py + 14, bw, 18, "Mover", Paleta.MORADO, true, () -> confirmarPrevia(g),
         "Mover ahora (Enter). Si no te gusta, Deshacer lo devuelve.");
      if (previaLibre >= 0) {
         final int libre = previaLibre;
         Ui.boton(px + (ancho - bw) / 2, py + 14, bw, 18, "A caja " + (libre + 1), Paleta.CABECERA, true, () -> {
            cancelarPrevia();
            Acciones.ir(g, libre, -1);
            previa(g);
         }, "Aquí no caben todos: ir a la caja " + (libre + 1) + ", que está vacía, y traerlos allí.");
      }
      Ui.boton(px + ancho - bw, py + 14, bw, 18, "Cancelar", Paleta.CABECERA, true, () -> {
         cancelarPrevia();
         Acciones.sonido(g, CobblemonSounds.PC_CLICK);
      }, "No mover nada (Esc).");
   }

   static void cerrar(class_437 s) {
      if (s == pantalla) {
         campo = null;
         pantalla = null;
         cancelarPrevia();
      }
   }
}
