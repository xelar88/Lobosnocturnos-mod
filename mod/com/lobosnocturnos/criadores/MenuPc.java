package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.lobosnocturnos.nucleo.Estilo;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.class_327;
import net.minecraft.class_332;

/**
 * Barra del PC del clan (propuesta D, 2-dic-2026): una sola barra ENCIMA del PC de Cobblemon, de lado a lado, con
 * el lobo del clan a la izquierda (abre la visita guiada), el buscador grande («N en M cajas», Ctrl F) y botones de
 * icono con su texto debajo, en grupos: [Filtros · Guardadas] | [Organizar · Capturas · Auto · Ordenar · Deshacer]
 * | [Crianza] | [AFK · Ajustes]; a la derecha, la tarjeta de la crianza en marcha (solo si hay plan en marcha).
 * Filtros despliega el mínimo de 31, «Con 31 en», Shiny y Con objeto; Guardadas, las búsquedas y categorías
 * (Guardadas). Junto al PC (a la derecha por defecto) va el panel de cajas (CajasPc).
 * Se adapta: con poco alto, iconos más pequeños o solo iconos; con poco ancho, sin textos (van en la ayuda), tarjeta
 * corta o sin tarjeta; si no cabe encima del PC, se recoge en un botón con el lobo que la saca flotando.
 */
final class MenuPc {
   /** Desplegable abierto: 0 ninguno, 1 Filtros, 2 Guardadas. */
   private static int desplegable;
   /** Barra recogida y sacada a mano (flota arriba). */
   private static boolean flotando;
   private static int capturas;
   private static long capturasHasta;
   /** Borde de abajo de la barra en el último fotograma (o del botón recogido): debajo va el panel de cajas. */
   static int abajo = 2;
   /** Ancla del desplegable abierto {x, ancho} en este fotograma. */
   private static int anclaX, anclaW;

   private MenuPc() {
   }

   static void cerrar() {
      desplegable = 0;
      flotando = false;
      CajasPc.cerrar();
   }

   static void cerrarDesplegable() {
      desplegable = 0;
   }

   private record Boton(String clave, String icono, String texto, String ayuda, Runnable hacer, boolean activo, boolean on,
                        String insignia, int colorInsignia, boolean punto, boolean flecha) {
   }

   private static void tocar(PCGUI gui, Runnable r) {
      r.run();
      Acciones.sonido(gui, CobblemonSounds.PC_CLICK);
   }

   static int filtrosActivos() {
      return (Filtros.min31 > 0 ? 1 : 0) + Integer.bitCount(Filtros.stats) + (Filtros.shiny ? 1 : 0) + (Filtros.conObjeto ? 1 : 0);
   }

   /** Los botones en sus grupos (null = separador). */
   private static List<Boton> botones(PCGUI gui) {
      ClientPC pc = gui.getPc();
      long ahora = System.currentTimeMillis();
      if (ahora > capturasHasta) {
         capturasHasta = ahora + 500L;
         try {
            capturas = Nuevos.pendientes(pc, false).size();
         } catch (Throwable t) {
            capturas = 0;
         }
      }
      boolean deshacer = Acciones.hayDeshacer(pc);
      int nf = filtrosActivos();
      List<Boton> l = new ArrayList<>();
      l.add(new Boton("filtros", "i-estrella", "Filtros", "Filtros: mínimo de IVs a 31, 31 en stats concretas, shiny y con objeto.",
         () -> desplegable = desplegable == 1 ? 0 : 1, true, desplegable == 1, nf > 0 ? String.valueOf(nf) : null, Paleta.VIOLETA, false, true));
      l.add(new Boton("guardadas", "minecraft:writable_book", "Guardadas", "Guardadas: tus búsquedas guardadas y tus categorías. "
         + "Desde aquí también juntas en esta caja lo que buscas.", () -> {
            desplegable = desplegable == 2 ? 0 : 2;
            if (desplegable != 2) {
               Guardadas.cerrar(gui);
            }
         }, true, desplegable == 2, null, 0, false, true));
      l.add(null);
      l.add(new Boton("organizar", "minecraft:filled_map", "Organizar", "Organizar: reparte el PC entero según el mapa del clan (Dex viva, "
         + "legendarios, especiales, crianza, repetidos y competitivos). Primero ves cuánto se mueve; no se libera nada y se puede deshacer.",
         () -> Organizar.pedir(gui), true, false, null, 0, false, false));
      l.add(new Boton("capturas", "cobblemon:poke_ball", "Capturas", capturas > 0 ? "Capturas: hay " + capturas
         + " sin colocar. Pulsa y cada una va a su sección." : "Capturas: lleva a su sección lo que hayas capturado desde la última vez.",
         () -> Nuevos.colocarAhora(gui), true, false, capturas > 0 ? String.valueOf(capturas) : null, Paleta.ROSA, false, false));
      l.add(new Boton("ordenar", "orden", "Ordenar", "Ordenar: pon en orden esta caja o las cajas libres por uno o dos criterios. "
         + "Con Ctrl+clic en los huecos eliges varios Pokémon para llevarlos juntos a otra caja.", Ordenar::abrir, true, Ordenar.abierta(),
         null, 0, false, false));
      l.add(new Boton("deshacer", "responder", "Deshacer", deshacer ? "Deshacer: devuelve a su sitio lo último que movió el PC del clan."
         : "Deshacer: todavía no hay nada que deshacer.", () -> Acciones.deshacer(gui), deshacer, false, null, 0, false, false));
      l.add(null);
      l.add(new Boton("centro", "huevo", "Crianza", "Centro de crianza: mapa del clan, criadero, plan de cruces y filtros de criador.",
         () -> Centro.abrir(gui), true, false, null, 0, false, false));
      l.add(null);
      boolean afk = com.lobosnocturnos.nucleo.Afk.activo();
      l.add(new Boton("afk", "afk", "AFK", com.lobosnocturnos.nucleo.Afk.ayuda(), com.lobosnocturnos.nucleo.Afk::alternar, true, afk,
         null, 0, false, false));
      l.add(new Boton("ajustes", "ajustes", "Ajustes", "Ajustes de Lobos Nocturnos (se abren en los del PC del clan).", CriaClient::abrirAjustes,
         true, false, null, 0, false, false));
      return l;
   }

   // ------------------------------------------------------------------ dibujo

   static void dibujar(PCGUI gui, class_332 ctx, class_327 f, int mx, int my) {
      Ui.empezar(ctx, f, mx, my, gui);
      CampoFino.empezarFotograma();
      anclaX = -1;
      int pie = barra(gui, ctx, f);
      abajo = pie;
      CajasPc.dibujar(gui, ctx, f, pie + 4);
      if (desplegable == 1 && anclaX >= 0) {
         cerrarFuera(gui);
         filtros(gui, ctx, f, anclaX, pie + 3);
      } else if (desplegable == 2 && anclaX >= 0) {
         cerrarFuera(gui);
         Guardadas.dibujar(gui, ctx, f, anclaX, pie + 3);
      }
      Buscador.dibujarPrevia(gui, ctx, f);
      Seleccion.dibujarBarra(gui, ctx, f);
      Organizar.dibujar(gui, ctx, f);
      Ordenar.dibujar(gui, ctx, f);
      CajasPc.dibujarArrastre(gui, ctx, f);
      if (!CajasPc.arrastrando()) {
         Ui.terminar(); // la ayuda del control bajo el ratón (no mientras se arrastra una caja)
      }
   }

   /** Con un desplegable abierto, un clic fuera de él solo lo cierra (no llega a lo de debajo). */
   private static void cerrarFuera(PCGUI gui) {
      Ui.zona(0, 0, Fino.ancho, Fino.alto, () -> tocar(gui, () -> {
         if (desplegable == 2) {
            Guardadas.cerrar(gui);
         }
         desplegable = 0;
      }));
   }

   /** Pinta la barra (o el botón recogido). Devuelve su borde de abajo. Las posiciones salen de Disposicion.barra. */
   private static int barra(PCGUI gui, class_332 ctx, class_327 f) {
      List<Boton> bs = botones(gui);
      List<String> textos = new ArrayList<>();
      for (Boton b : bs) {
         textos.add(b == null ? null : b.texto());
      }
      Config.PlanActivo plan = Seguimiento.activo();
      String textoTarjeta = plan == null ? null : "Crianza: " + Guia.nombre(Crianza.base(plan.dex)) + " " + Integer.bitCount(plan.stats) + "×31";
      Traer.Resumen tr = Buscador.resumenTraer(gui);
      boolean conTraer = tr != null && tr.visible();
      Disposicion.Barra d = Disposicion.barra(Fino.ancho, Fino.pcY(gui), flotando, textos, f::method_1727, textoTarjeta,
         conTraer ? tr.etiqueta(false) : null, conTraer ? tr.etiqueta(true) : null);
      if (d.recogida()) {
         Buscador.esconder();
         return recogida(gui, ctx);
      }
      if (Fino.pcY(gui) - 3 >= d.h() + 2) {
         flotando = false; // vuelve a caber encima del PC
      }
      int x0 = d.x(), y0 = d.y(), ancho = d.w(), h = d.h();
      int altoB = d.altoB(), by = d.by(), ic = d.ic();
      boolean textosOn = d.textos();

      // ---- la barra
      EstiloPc.panel(ctx, x0, y0, x0 + ancho, y0 + h);
      Ui.zona(x0, y0, ancho, h, () -> { }); // el fondo de la barra se queda los clics: nada llega al PC
      com.lobosnocturnos.nucleo.Tutorial.marcar("dock", x0, y0, ancho, h);
      int x = d.logoX();
      int logo = d.logo();
      boolean hl = Ui.encima(x - 2, by, logo + 4, altoB);
      if (hl) {
         Estilo.relleno(ctx, x - 2, by, x + logo + 2, by + altoB, 3, Paleta.D_BOTON_HOV);
      }
      ctx.method_25293(com.lobosnocturnos.nucleo.Rutas.WATERMARK, x, by + (altoB - logo) / 2, logo, logo, 0, 0, 256, 256, 256, 256);
      if (flotando) {
         Ui.zona(x - 2, by, logo + 4, altoB, () -> tocar(gui, () -> flotando = false), "Recoger la barra del PC del clan.");
      } else {
         Ui.zona(x - 2, by, logo + 4, altoB, () -> tocar(gui, () -> TutorialPc.empezar(true)),
            "PC del clan Lobos Nocturnos. Pulsa para ver la visita guiada.");
      }

      // buscador y, pegado, «Traer aquí»
      Buscador.colocar(d.buscX(), d.buscY(), d.buscW(), d.buscH());
      Buscador.dibujarCampo(gui, ctx, f);
      com.lobosnocturnos.nucleo.Tutorial.marcar("buscador", d.buscX(), d.buscY(), d.buscW(), d.buscH());
      if (conTraer && d.traerW() > 0) {
         Buscador.dibujarTraer(gui, ctx, f, tr, d.traerX(), d.buscY(), d.traerW(), d.buscH(), d.traerCorto());
      }

      // botones
      for (int i = 0; i < bs.size(); i++) {
         Boton b = bs.get(i);
         if (b == null) {
            int sx = i > 0 && d.botonX()[i - 1] >= 0 ? d.botonX()[i - 1] + d.botonW()[i - 1] + 2 : x;
            ctx.method_25294(sx + 4, by + 4, sx + 5, by + altoB - 4, 0xFF2F3544);
            continue;
         }
         int bx = d.botonX()[i], w = d.botonW()[i];
         boton(gui, ctx, f, b, bx, by, w, altoB, ic, textosOn);
         if (b.clave().equals("filtros") && desplegable == 1 || b.clave().equals("guardadas") && desplegable == 2) {
            anclaX = bx;
            anclaW = w;
         }
      }

      // tarjeta de la crianza en marcha, a la derecha
      if (plan != null && d.tarjetaModo() > 0) {
         tarjeta(gui, ctx, f, plan, textoTarjeta, d.tarjetaX(), by, d.tarjetaW(), altoB, d.tarjetaModo() == 2);
      }
      return y0 + h;
   }

   private static void tarjeta(PCGUI gui, class_332 ctx, class_327 f, Config.PlanActivo a, String texto, int x, int y, int w, int h, boolean entera) {
      boolean hov = Ui.encima(x, y, w, h);
      Estilo.relleno(ctx, x, y, x + w, y + h, 4, hov ? 0xFF231C38 : 0xFF1A1729);
      Estilo.borde(ctx, x, y, x + w, y + h, 4, hov ? Paleta.VIOLETA : 0xFF4B3D72);
      int ic = h - 10;
      int ix = x + 6, iy = y + 5;
      if (!Fantasma.retrato(ctx, Crianza.base(a.dex), ix, iy, ic)) {
         EstiloPc.icono(ctx, "huevo", ix + (ic - 16) / 2, iy + (ic - 16) / 2, 16);
      }
      int tx = ix + ic + 6;
      int tw = x + w - 8 - tx;
      String cruces = a.hechos + "/" + Math.max(1, a.total) + " cruces";
      float fr = a.total <= 0 ? 0F : Math.min(1F, a.hechos / (float) a.total);
      if (entera) {
         int ty = y + h / 2 - 9;
         ctx.method_51433(f, EstiloPc.cortar(f, texto, tw), tx, ty, Paleta.D_TEXTO, false);
         int cw = Math.round(f.method_1727(cruces) * 0.75F);
         EstiloPc.barra(ctx, tx, ty + 13, Math.max(10, tw - cw - 6), 4, fr);
         Estilo.textoPeque(ctx, cruces, tx + tw - cw, ty + 12, Paleta.VIOLETA);
      } else {
         String c = a.hechos + "/" + Math.max(1, a.total);
         ctx.method_51433(f, c, tx, y + h / 2 - 8, Paleta.D_TEXTO, false);
         EstiloPc.barra(ctx, tx, y + h / 2 + 3, Math.max(10, tw), 4, fr);
      }
      Ui.zona(x, y, w, h, () -> tocar(gui, () -> Centro.abrir(gui)), texto + " · " + cruces + ". Pulsa para abrir el Centro de crianza.");
      com.lobosnocturnos.nucleo.Tutorial.marcar("crianza", x, y, w, h);
   }

   private static void boton(PCGUI gui, class_332 ctx, class_327 f, Boton b, int x, int y, int w, int h, int ic, boolean textos) {
      boolean hov = b.activo() && Ui.encima(x, y, w, h);
      EstiloPc.fondoBoton(ctx, x, y, w, h, b.on(), hov);
      int iy = textos ? y + 4 : y + (h - ic) / 2;
      EstiloPc.icono(ctx, b.icono(), x + (w - ic) / 2, iy, ic);
      if (!b.activo()) {
         ctx.method_25294(x + (w - ic) / 2, iy, x + (w + ic) / 2, iy + ic, 0xA00D0F15);
      }
      if (textos) {
         int col = !b.activo() ? Paleta.D_TENUE : b.on() ? Paleta.D_TEXTO : Paleta.D_PLATA;
         ctx.method_51433(f, b.texto(), x + (w - f.method_1727(b.texto())) / 2, iy + ic + 3, col, false);
      }
      if (b.insignia() != null) {
         int pw = EstiloPc.anchoPastilla(f, b.insignia());
         EstiloPc.pastilla(ctx, f, b.insignia(), Math.min(x + w - pw - 1, x + (w + ic) / 2 - 2), y + 1, b.colorInsignia());
      }
      if (b.punto()) {
         int px = x + (w + ic) / 2 - 1;
         Estilo.relleno(ctx, px - 1, iy - 1, px + 5, iy + 5, 3, Estilo.alfa(Paleta.VERDE, 70));
         Estilo.relleno(ctx, px, iy, px + 4, iy + 4, 2, Paleta.VERDE);
      }
      if (b.flecha()) {
         Estilo.textoPeque(ctx, "▾", x + w - 6, y + h - 8, Paleta.D_TENUE);
      }
      String ayuda = b.ayuda();
      Ui.zona(x, y, w, h, b.activo() ? () -> tocar(gui, b.hacer()) : null, ayuda);
      com.lobosnocturnos.nucleo.Tutorial.marcar(b.clave(), x, y, w, h);
   }

   /** Sin sitio encima del PC: un botón con el lobo en la esquina que saca la barra flotando. */
   private static int recogida(PCGUI gui, class_332 ctx) {
      int t = 22;
      int bx = 2, by = 2;
      boolean h = Ui.encima(bx, by, t, t);
      Estilo.relleno(ctx, bx, by, bx + t, by + t, 4, h ? Paleta.D_BOTON_HOV : Paleta.D_FONDO);
      Estilo.borde(ctx, bx, by, bx + t, by + t, 4, capturas > 0 ? Paleta.AMBAR : Paleta.VIOLETA);
      ctx.method_25293(com.lobosnocturnos.nucleo.Rutas.WATERMARK, bx + 3, by + 3, t - 6, t - 6, 0, 0, 256, 256, 256, 256);
      if (Filtros.hay()) {
         Estilo.relleno(ctx, bx + t - 6, by + 2, bx + t - 2, by + 6, 2, Paleta.VERDE);
      }
      Ui.zona(bx, by, t, t, () -> tocar(gui, () -> flotando = true),
         "PC del clan (recogido porque no cabe encima del PC). Pulsa para sacar el buscador y los botones.");
      com.lobosnocturnos.nucleo.Tutorial.marcar("dock", bx, by, t, t);
      return by + t;
   }

   // ------------------------------------------------------------------ desplegable de filtros

   private static final String[] STAT_ICONO = {"stat-ps", "stat-ataque", "stat-defensa", "stat-ataque-esp", "stat-defensa-esp", "stat-velocidad"};
   private static final String[] STAT_TEXTO = {"PS", "Atq", "Def", "AtE", "DfE", "Vel"};

   private static void filtros(PCGUI gui, class_332 ctx, class_327 f, int ax, int ay) {
      int w = 202, h = 126;
      int x = Math.max(4, Math.min(Fino.ancho - w - 4, ax));
      int y = Math.min(ay, Fino.alto - h - 2);
      EstiloPc.panel(ctx, x, y, x + w, y + h);
      Estilo.borde(ctx, x, y, x + w, y + h, Estilo.RADIO_VENTANA, 0xFF4B3D72);
      Ui.zona(x, y, w, h, () -> { });
      int cx = x + 7, cw = w - 14;
      int yy = y + 7;
      ctx.method_51433(f, "MÍNIMO DE 31", cx, yy, Paleta.D_TENUE, false);
      yy += 11;
      int pw = (cw - 6 * 3) / 7;
      for (int i = 0; i <= 6; i++) {
         final int v = i;
         int px = cx + i * (pw + 3);
         boolean on = Filtros.min31 == i;
         boolean hov = Ui.encima(px, yy, pw, 18);
         EstiloPc.chip(ctx, px, yy, pw, 18, on, hov);
         String t = String.valueOf(i);
         ctx.method_51433(f, t, px + (pw - f.method_1727(t)) / 2 + 1, yy + 5, on ? Paleta.D_TEXTO : Paleta.D_PLATA, false);
         Ui.zona(px, yy, pw, 18, () -> tocar(gui, () -> Filtros.min31 = v),
            i == 0 ? "Sin mínimo de IVs a 31." : "Solo los que tienen " + i + (i == 1 ? " IV" : " IVs") + " a 31 o más, en cualquier stat.");
      }
      yy += 24;
      ctx.method_51433(f, "CON 31 EN", cx, yy, Paleta.D_TENUE, false);
      yy += 11;
      int sw = (cw - 5 * 3) / 6;
      for (int i = 0; i < 6; i++) {
         final int bit = 1 << i;
         int px = cx + i * (sw + 3);
         boolean on = (Filtros.stats & bit) != 0;
         boolean hov = Ui.encima(px, yy, sw, 30);
         EstiloPc.chip(ctx, px, yy, sw, 30, on, hov);
         EstiloPc.icono(ctx, STAT_ICONO[i], px + (sw - 16) / 2, yy + 3, 16);
         int tw = Math.round(f.method_1727(STAT_TEXTO[i]) * 0.75F);
         Estilo.textoPeque(ctx, STAT_TEXTO[i], px + (sw - tw) / 2 + 1, yy + 21, on ? Paleta.D_TEXTO : Paleta.D_PLATA);
         Ui.zona(px, yy, sw, 30, () -> tocar(gui, () -> Filtros.stats ^= bit), "31 en " + Criterio.STAT_LARGO[i] + " (se piden todas las marcadas).");
      }
      yy += 36;
      int bx = cx;
      bx += chipTexto(gui, ctx, f, "Shiny", Filtros.shiny, bx, yy, () -> Filtros.shiny = !Filtros.shiny, "Solo los shiny.") + 3;
      chipTexto(gui, ctx, f, "Con objeto", Filtros.conObjeto, bx, yy, () -> Filtros.conObjeto = !Filtros.conObjeto, "Solo los que llevan un objeto.");
      String lim = "Limpiar";
      int lw = f.method_1727(lim) + 12;
      int lx = cx + cw - lw;
      boolean hay = Filtros.hay();
      boolean lh = hay && Ui.encima(lx, yy, lw, 18);
      EstiloPc.chip(ctx, lx, yy, lw, 18, false, lh);
      ctx.method_51433(f, lim, lx + 6, yy + 5, hay ? Paleta.ROJO : Paleta.D_TENUE, false);
      Ui.zona(lx, yy, lw, 18, hay ? () -> tocar(gui, Filtros::limpiar) : null,
         "Vacía el buscador y quita todos los filtros, también los del Centro de crianza.");
   }

   private static int chipTexto(PCGUI gui, class_332 ctx, class_327 f, String t, boolean on, int x, int y, Runnable r, String ayuda) {
      int w = f.method_1727(t) + 12;
      boolean hov = Ui.encima(x, y, w, 18);
      EstiloPc.chip(ctx, x, y, w, 18, on, hov);
      ctx.method_51433(f, t, x + 6, y + 5, on ? Paleta.D_TEXTO : Paleta.D_PLATA, false);
      Ui.zona(x, y, w, 18, () -> tocar(gui, r), ayuda);
      return w;
   }

   // ------------------------------------------------------------------ entrada

   /** Clic en la barra, el panel o sus ventanas (true = consumido, no llega al PC). */
   static boolean clic(PCGUI gui, double mx, double my) {
      return Ui.clic(mx, my, gui);
   }

   static boolean clicDerecho(PCGUI gui, double mx, double my) {
      return Ui.clicDerecho(mx, my, gui);
   }
}
