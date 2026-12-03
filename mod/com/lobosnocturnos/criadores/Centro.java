package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.api.pokemon.Natures;
import com.cobblemon.mod.common.client.gui.PokemonGuiUtilsKt;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Nature;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.util.math.QuaternionUtilsKt;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_332;
import net.minecraft.class_3414;
import net.minecraft.class_437;
import net.minecraft.class_4587;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/**
 * Centro de crianza: pantalla propia a pantalla completa que se abre desde el botón del PC.
 *
 * Salir del PCGUI con setScreen(otra) NO desenlaza el PC en el servidor (Cobblemon solo envía
 * UnlinkPlayerFromPCPacket con ESC, la tecla de inventario o closeNormally; PCGUI no sobrescribe
 * removed()), así que aquí se puede mirar y planear con calma y volver con setScreen(pcgui). Todo lo
 * que mueve o renombra vuelve antes al PC y se ejecuta allí con su barra de progreso.
 *
 * El diseño se adapta al tamaño escalado (probado de cabeza para 427x240, gui 3 a 720p / gui 4 a 1080p,
 * y 640x360): barra lateral de pestañas, botones de 20 px, chips de 16 px, márgenes de 6 px, columnas
 * con rueda cuando no cabe, y texto que salta de línea en vez de cortarse.
 */
final class Centro extends com.lobosnocturnos.nucleo.PantallaFina {
   enum Pestana {
      MAPA("Mapa", "Mapa del PC: secciones, Dex viva, aplicar y deshacer."),
      CRIADERO("Criadero", "Elige un Pokémon: sus datos de cría y las parejas compatibles de tu PC."),
      PLAN("Plan", "Planificador: dime qué quieres criar y te digo los cruces, con qué Pokémon de tu PC y qué objeto lleva cada uno."),
      FILTROS("Filtros", "Filtros de criador que resaltan en la rejilla del PC.");

      final String nombre;
      final String ayuda;

      Pestana(String nombre, String ayuda) {
         this.nombre = nombre;
         this.ayuda = ayuda;
      }
   }

   private interface Bloque {
      /** Dibuja en (x, y) con ancho w y devuelve el alto usado. */
      int dibujar(int x, int y, int w);
   }

   private static final int M = 6;
   private static Pestana pestana = Pestana.MAPA;
   /** Pokémon elegido en el Criadero (se recuerda entre aperturas). */
   private static UUID elegido;
   private static String busqueda = "";
   /** 0 = todos, 1 = solo los que crían, 2 = solo Ditto, 3 = los que cumplen los filtros. */
   private static int listaModo;
   /** Planificador: especie elegida (cualquiera de la línea; 0 = ninguna), stats a 31, naturaleza (clave) y oculta. */
   private static int planDex;
   private static int planStats = 63;
   private static String planNat;
   private static boolean planOculta;
   private static boolean planVerNat;
   private static String planBusqueda = "";

   private final PCGUI gui;
   private final ClientPC pc;
   private final int cajaAntes;

   private int sbW;
   private int cx;
   private int cy;
   private int cw;
   private int ch;

   private List<Config.Seccion> borrador;
   private List<Integer> borradorGens;

   private String confirmar;
   private long confirmarHasta;
   private String[] confirmarTexto;
   private String pendiente;

   private boolean buscando;
   private boolean buscandoPlan;
   /** Plan de crianza: árbol (true) o lista de cruces. */
   private static boolean verArbol = true;
   private final List<Pokemon> todos = new ArrayList<>();
   private final Map<UUID, int[]> donde = new HashMap<>();
   private List<Pokemon> lista = new ArrayList<>();
   private List<Crianza.Pareja> parejas = Collections.emptyList();
   private UUID parejasDe;
   private int ticks;
   private boolean modeloActivo = true;
   private final FloatingState estadoModelo = new FloatingState();

   private Centro(PCGUI gui) {
      super(class_2561.method_43470("Centro de crianza"));
      this.gui = gui;
      this.pc = gui.getPc();
      int c = 0;
      try {
         c = gui.getStorage().getBox();
      } catch (Throwable ignored) {
      }
      this.cajaAntes = c;
      this.borrador = Config.copiar(Config.actual.plantilla);
      this.borradorGens = new ArrayList<>(Config.actual.generaciones);
   }

   /** Abre el Centro desde el PC. El Pokémon que se estaba mirando en el PC queda elegido en el Criadero. */
   static void abrir(PCGUI gui) {
      if (Motor.activo) {
         return;
      }
      try {
         if (gui.getStorage().getGrabbedSlot() != null) {
            Motor.aviso("Suelta primero el Pokémon que tienes agarrado.", Paleta.AMBAR);
            return;
         }
      } catch (Throwable ignored) {
      }
      try {
         Pokemon visto = gui.getPreviewPokemon$common();
         if (visto != null) {
            elegido = visto.getUuid();
         }
      } catch (Throwable ignored) {
      }
      Acciones.sonido(gui, CobblemonSounds.PC_CLICK);
      CriaClient.salirTemporal(new Centro(gui));
   }

   /** Vuelve al PC (sigue enlazado), a la caja donde se estaba, y ejecuta "despues" allí. */
   private void volver(Runnable despues) {
      class_310.method_1551().method_1507(gui);
      try {
         gui.getStorage().setBox(cajaAntes);
      } catch (Throwable ignored) {
      }
      if (despues != null) {
         try {
            despues.run();
         } catch (Throwable t) {
            CriaClient.fallo("una acción del Centro", t);
         }
      }
   }

   @Override
   public void method_25419() {
      volver(null);
   }

   @Override
   public boolean method_25421() {
      return false;
   }

   @Override
   protected void montar() {
      sbW = Math.max(78, Math.min(110, field_22789 / 6));
      cx = M + sbW + M;
      cy = M + 20 + M;
      cw = field_22789 - cx - M;
      ch = field_22790 - cy - M - 14;
      refrescar();
      TutorialCentro.empezar(false);
   }

   /** Para la visita guiada: abre una pestaña. */
   static void irA(Pestana p) {
      pestana = p;
   }

   @Override
   public void method_25393() {
      if (++ticks % 20 == 0) {
         refrescar();
      }
   }

   /** Rehace la lista de Pokémon del PC con su caja y hueco. */
   private void refrescar() {
      todos.clear();
      donde.clear();
      List<ClientBox> cajas = pc.getBoxes();
      for (int c = 0; c < cajas.size(); c++) {
         List<Pokemon> huecos = cajas.get(c).getSlots();
         for (int h = 0; h < huecos.size(); h++) {
            Pokemon p = huecos.get(h);
            if (p != null) {
               todos.add(p);
               donde.put(p.getUuid(), new int[]{c, h});
            }
         }
      }
      todos.sort(Criterio.POR_DEX);
      filtrarLista();
      parejasDe = null;
   }

   private void filtrarLista() {
      String q = Criterio.comparable(busqueda.trim());
      List<Pokemon> l = new ArrayList<>();
      for (Pokemon p : todos) {
         if (listaModo == 1 && !Crianza.cria(p)) {
            continue;
         }
         if (listaModo == 2 && !Crianza.esDitto(p)) {
            continue;
         }
         if (listaModo == 3 && !Filtros.cumple(p)) {
            continue;
         }
         if (!q.isEmpty() && !Criterio.comparable(Criterio.nombre(p)).contains(q) && !Criterio.comparable(p.getSpecies().getName()).contains(q)) {
            continue;
         }
         l.add(p);
      }
      lista = l;
   }

   private Pokemon pokemon(UUID u) {
      if (u == null || !donde.containsKey(u)) {
         return null;
      }
      int[] pos = donde.get(u);
      try {
         return pc.getBoxes().get(pos[0]).getSlots().get(pos[1]);
      } catch (Throwable t) {
         return null;
      }
   }

   // ---------------------------------------------------------------- confirmación de acciones grandes

   private boolean confirmando(String accion) {
      return accion.equals(confirmar) && System.currentTimeMillis() < confirmarHasta;
   }

   /** true si es el segundo clic seguido sobre la misma acción; si no, la deja pendiente 6 s y avisa abajo. */
   private boolean confirmado(String accion, String linea1, String linea2) {
      if (accion.equals(pendiente)) {
         pendiente = null;
         // 1-dic-2026: un doble clic no confirma la acción grande: el segundo clic cuenta solo pasado medio segundo
         if (System.currentTimeMillis() < confirmarHasta - 6000L + 450L) {
            confirmar = accion;
            return false;
         }
         return true;
      }
      confirmar = accion;
      confirmarHasta = System.currentTimeMillis() + 6000L;
      confirmarTexto = new String[]{linea1, linea2};
      sonido(CobblemonSounds.PC_CLICK);
      return false;
   }

   private void sonido(class_3414 s) {
      Acciones.sonido(gui, s);
   }

   // ---------------------------------------------------------------- entrada

   @Override
   protected boolean clic(double x, double y, int boton) {
      pendiente = confirmar != null && System.currentTimeMillis() < confirmarHasta ? confirmar : null;
      confirmar = null;
      boolean estabaBuscando = buscando || buscandoPlan;
      buscando = false;
      buscandoPlan = false;
      if (boton != 0) {
         return true;
      }
      try {
         if (Ui.clic(x, y, this)) {
            return true;
         }
      } catch (Throwable t) {
         CriaClient.fallo("un clic del Centro", t);
         return true;
      }
      if (estabaBuscando) {
         sonido(CobblemonSounds.PC_CLICK);
      }
      return true;
   }

   @Override
   protected boolean rueda(double x, double y, double h, double v) {
      return Ui.rueda(x, y, v, this);
   }

   @Override
   public boolean method_25404(int tecla, int scan, int mods) {
      if (buscandoPlan) {
         if (tecla == GLFW.GLFW_KEY_BACKSPACE && !planBusqueda.isEmpty()) {
            planBusqueda = (mods & GLFW.GLFW_MOD_CONTROL) != 0 ? "" : planBusqueda.substring(0, planBusqueda.length() - 1);
            return true;
         }
         if (tecla == GLFW.GLFW_KEY_ESCAPE || tecla == GLFW.GLFW_KEY_ENTER || tecla == GLFW.GLFW_KEY_KP_ENTER) {
            buscandoPlan = false;
         }
         return true;
      }
      if (buscando) {
         if (tecla == GLFW.GLFW_KEY_BACKSPACE && !busqueda.isEmpty()) {
            busqueda = (mods & GLFW.GLFW_MOD_CONTROL) != 0 ? "" : busqueda.substring(0, busqueda.length() - 1);
            filtrarLista();
            Ui.reiniciarScroll("cria.lista");
            return true;
         }
         if (tecla == GLFW.GLFW_KEY_ESCAPE || tecla == GLFW.GLFW_KEY_ENTER || tecla == GLFW.GLFW_KEY_KP_ENTER) {
            buscando = false;
            return true;
         }
         return true;
      }
      if (tecla == GLFW.GLFW_KEY_ESCAPE) {
         method_25419();
         return true;
      }
      if (tecla >= GLFW.GLFW_KEY_1 && tecla <= GLFW.GLFW_KEY_4) {
         cambiar(Pestana.values()[tecla - GLFW.GLFW_KEY_1]);
         return true;
      }
      return super.method_25404(tecla, scan, mods);
   }

   @Override
   public boolean method_25400(char c, int mods) {
      if (buscandoPlan && c >= ' ' && planBusqueda.length() < 24) {
         planBusqueda += c;
         return true;
      }
      if (buscando && c >= ' ' && busqueda.length() < 24) {
         busqueda += c;
         filtrarLista();
         Ui.reiniciarScroll("cria.lista");
         return true;
      }
      return false;
   }

   private void cambiar(Pestana p) {
      if (pestana != p) {
         pestana = p;
         sonido(CobblemonSounds.PC_CLICK);
      }
   }

   // ---------------------------------------------------------------- dibujo general

   @Override
   protected void pintar(class_332 ctx, int mx, int my, float delta) {
      Ui.empezar(ctx, field_22793, mx, my, this);
      try {
         dibujarTodo(ctx);
      } catch (Throwable t) {
         Ui.sinRecorte();
         CriaClient.fallo("pintar el Centro", t);
         return;
      }
      Ui.terminar();
   }

   private void dibujarTodo(class_332 ctx) {
      int W = field_22789;
      int H = field_22790;
      ctx.method_25294(0, 0, W, H, 0xF00A0614);

      // cabecera
      ctx.method_25294(M, M, W - M, M + 20, Paleta.CABECERA);
      ctx.method_25294(M, M + 20, W - M, M + 21, Paleta.MORADO);
      String t = "Centro de crianza";
      Ui.texto(t, M + 6, M + 6, Paleta.TITULO);
      String volver = "Volver al PC";
      int vw = Ui.anchoBoton(volver);
      String info = "PC: " + pc.getBoxes().size() + " cajas · " + todos.size() + " Pokémon";
      int libre = W - M - vw - 6 - (M + 6 + field_22793.method_1727(t) + 12);
      if (field_22793.method_1727(info) <= libre) {
         Ui.texto(info, M + 6 + field_22793.method_1727(t) + 12, M + 6, Paleta.PLATA);
      }
      Ui.boton(W - M - vw, M, vw, 20, volver, Paleta.FONDO_2, true, () -> volver(null),
         "Vuelve al PC de Cobblemon (también con ESC). El PC sigue abierto y enlazado.");

      // barra lateral
      ctx.method_25294(M, cy, M + sbW, cy + ch, Paleta.FONDO);
      ctx.method_49601(M, cy, sbW, ch, Paleta.BORDE);
      int ty = cy + M;
      Pestana[] ps = Pestana.values();
      for (int i = 0; i < ps.length; i++) {
         Pestana p = ps[i];
         boolean act = p == pestana;
         int bx = M + 4;
         int bw = sbW - 8;
         ctx.method_25294(bx, ty, bx + bw, ty + 22, act ? Paleta.MORADO : Ui.encima(bx, ty, bw, 22) ? Paleta.CHIP_HOVER : Paleta.FONDO_2);
         if (act) {
            ctx.method_25294(bx, ty, bx + 3, ty + 22, Paleta.MORADO_TX);
         }
         Ui.texto((i + 1) + "  " + p.nombre, bx + 8, ty + 7, act ? Paleta.TITULO : Paleta.CUERPO);
         Ui.zona(bx, ty, bw, 22, () -> cambiar(p), p.ayuda, "Atajo: tecla " + (i + 1) + ".");
         com.lobosnocturnos.nucleo.Tutorial.marcar("c-" + p.name().toLowerCase(java.util.Locale.ROOT), bx, ty, bw, 22);
         ty += 26;
      }
      // 3-dic-2026: visita guiada del Centro (sale sola la primera vez)
      Ui.boton(M + 4, ty + 4, sbW - 8, 16, "Visita guiada", Paleta.CABECERA, !com.lobosnocturnos.nucleo.Tutorial.activo(),
         () -> TutorialCentro.empezar(true), "Te enseña cómo se usa el Centro de crianza, paso a paso.");
      ty += 24;
      com.lobosnocturnos.nucleo.Tutorial.marcar("c-lado", M, cy, sbW, ty - cy);
      if (Config.importado != null) {
         int hh = Ui.altoParrafo(Config.importado, sbW - 12);
         if (ty + 6 + hh < cy + ch - 4) {
            Ui.parrafo(Config.importado, M + 6, cy + ch - 4 - hh, sbW - 12, Paleta.TENUE);
         }
      }

      // contenido
      ctx.method_25294(cx, cy, cx + cw, cy + ch, Paleta.FONDO);
      ctx.method_49601(cx, cy, cw, ch, Paleta.BORDE);
      switch (pestana) {
         case MAPA -> pestanaMapa();
         case CRIADERO -> pestanaCriadero();
         case PLAN -> pestanaPlan();
         default -> pestanaFiltros();
      }

      // pie: confirmación pendiente, aviso del Motor o ayuda
      int py = cy + ch + 3;
      String pie;
      int color;
      if (confirmar != null && System.currentTimeMillis() < confirmarHasta) {
         pie = confirmarTexto[0] + " " + confirmarTexto[1];
         color = Paleta.AMBAR;
      } else if (Motor.mensaje != null && System.currentTimeMillis() < Motor.mensajeHasta) {
         pie = Motor.mensaje;
         color = Motor.mensajeColor;
      } else {
         pie = "Nada se libera nunca. Lo que mueve se hace en el PC, con Deshacer.";
         color = Paleta.TENUE;
      }
      // el pie es una sola línea: si no cabe, se reparte en dos sobre el borde inferior
      List<String> l = Ui.lineas(pie, W - 2 * M);
      if (l.size() == 1) {
         Ui.texto(pie, M, py, color);
      } else {
         ctx.method_25294(M - 2, py - 11, W - M + 2, py + 10, 0xF0000000);
         Ui.texto(l.get(0), M, py - 9, color);
         Ui.texto(l.get(1), M, py + 1, color);
      }
   }

   /** Una o dos columnas con rueda según el ancho disponible. */
   private void columnas(String clave, List<Bloque> izq, List<Bloque> der) {
      if (cw >= 470 && der != null) {
         int w1 = (cw - M) / 2;
         columna(clave + ".izq", cx, cy, w1, ch, izq);
         columna(clave + ".der", cx + w1 + M, cy, cw - w1 - M, ch, der);
         ctx().method_25294(cx + w1 + M / 2, cy + 4, cx + w1 + M / 2 + 1, cy + ch - 4, Paleta.BORDE);
      } else {
         List<Bloque> todosB = new ArrayList<>(izq);
         if (der != null) {
            todosB.addAll(der);
         }
         columna(clave, cx, cy, cw, ch, todosB);
      }
   }

   private class_332 ctx() {
      return Ui.ctx;
   }

   private void columna(String clave, int x, int y, int w, int h, List<Bloque> bloques) {
      int off = Ui.desplazamiento(clave);
      Ui.recortar(x + 1, y + 1, w - 2, h - 2);
      int yy = y + M - off;
      int ancho = w - 2 * M - Ui.BARRA - 2;
      for (Bloque b : bloques) {
         yy += b.dibujar(x + M, yy, ancho) + 10;
      }
      Ui.sinRecorte();
      Ui.vistaScroll(clave, x, y + 1, w - 1, h - 2, yy + off - y - 10 + M);
   }

   // ---------------------------------------------------------------- pestaña Mapa

   private boolean plantillaCambiada() {
      if (!borradorGens.equals(Config.actual.generaciones) || borrador.size() != Config.actual.plantilla.size()) {
         return true;
      }
      for (int i = 0; i < borrador.size(); i++) {
         Config.Seccion a = borrador.get(i);
         Config.Seccion b = Config.actual.plantilla.get(i);
         if (!a.tipo.equals(b.tipo) || a.cajas != b.cajas || a.protegida != b.protegida) {
            return true;
         }
      }
      return false;
   }

   private int tamCaja() {
      return pc.getBoxes().isEmpty() ? 30 : Math.max(1, pc.getBoxes().get(0).getSlots().size());
   }

   private int huecosDexBorrador() {
      Mapa.Resultado r = Guia.resultadoParaPintar(pc); // hasta 4 veces por frame: foto del PC como mucho cada 200 ms (6.0.1)
      int extras = r != null ? Math.max(0, r.huecosDex() - Mapa.HUECOS_FIJOS - tamCaja()) : 0;
      return Mapa.huecosFijos(borradorGens) + extras + tamCaja();
   }

   private int dexAutoBorrador(int n) {
      int a = Mapa.dexAuto(n, huecosDexBorrador(), tamCaja(), borrador);
      return a < 1 ? 1 : a;
   }

   private void pestanaMapa() {
      columnas("mapa", List.of(this::bloqueAcciones, this::bloqueReparto), List.of(this::bloquePlantilla, this::bloqueGeneraciones, this::bloqueExportar));
   }

   private int cambiosNombre(List<String> nombres) {
      List<String> ahora = Motor.actuales(pc);
      int n = 0;
      for (int c = 0; c < nombres.size() && c < ahora.size(); c++) {
         if (nombres.get(c) != null && !nombres.get(c).equals(ahora.get(c))) {
            n++;
         }
      }
      return n;
   }

   private void botonAccion(Ui.Flujo fl, String clave, String texto, int color, boolean habilitado, Runnable accion, String ayuda) {
      int w = Ui.anchoBoton(texto);
      int[] p = fl.siguiente(w);
      if (confirmando(clave)) {
         Ui.botonConfirmar(p[0], p[1], w, Ui.ALTO_BOTON, accion, "Pulsa otra vez para confirmar.");
      } else {
         Ui.boton(p[0], p[1], w, Ui.ALTO_BOTON, texto, color, habilitado, accion, ayuda);
      }
   }

   private int bloqueAcciones(int x, int y, int w) {
      int y0 = y;
      Ui.titulo("Mapa del clan", x, y, w);
      y += 14;
      Mapa.Resultado r = Guia.resultadoParaPintar(pc);
      boolean aplicado = Mapa.mapaAplicado(pc);
      boolean cambiada = plantillaCambiada();
      String estado;
      int color;
      if (r == null) {
         estado = "Tu PC tiene " + pc.getBoxes().size() + " cajas; el mapa necesita " + Mapa.MINIMO + ".";
         color = Paleta.ROJO;
      } else if (aplicado && !Mapa.coincide(pc)) {
         estado = "Las cajas no siguen este mapa: pulsa Aplicar mapa.";
         color = Paleta.AMBAR;
      } else if (r.disp().aviso() != null) {
         estado = r.disp().aviso();
         color = Paleta.AMBAR;
      } else if (!r.dexFija()) {
         estado = "Dex compacta: la sección DEX no llega para un hueco por especie.";
         color = Paleta.AMBAR;
      } else if (!aplicado) {
         estado = "Aún sin aplicar: revisa el reparto y pulsa Aplicar mapa.";
         color = Paleta.MORADO_TX;
      } else {
         estado = "Mapa aplicado. En la Dex va el mejor de cada especie; los demás, a REPETIDOS.";
         color = Paleta.VERDE;
      }
      y += Ui.parrafo(estado, x, y, w, color) + 2;
      if (cambiada) {
         y += Ui.parrafo("Hay cambios sin guardar en la plantilla: guárdalos (a la derecha o abajo) para poder aplicarlos.", x, y, w, Paleta.AMBAR) + 2;
      }
      y += 4;
      Ui.Flujo fl = new Ui.Flujo(x, y, w, Ui.ALTO_BOTON, 6);
      boolean ok = r != null && !cambiada;
      botonAccion(fl, "mapa", "Aplicar mapa", Paleta.MORADO, ok, this::aplicarMapa,
         "Reparte todo el PC por secciones y pone nombre a las cajas. Vuelve al PC y lo hace allí, con barra de progreso.");
      botonAccion(fl, "renombrar", "Solo renombrar", Paleta.CABECERA, ok, this::soloRenombrar,
         "Pone los nombres del mapa a las cajas sin mover a nadie.");
      botonAccion(fl, "crianza", "Ordenar crianza", Paleta.CABECERA, r != null && aplicado && r.disp().tramo(Mapa.CRIANZA).cajas() > 0,
         this::ordenarCrianza,
         "Reordena SOLO las cajas de CRIANZA como un criador: primero los Ditto (más IVs a 31 primero), luego por grupo huevo, especie e IVs. Renombra esas cajas por lo que llevan (CRIA DITTO, CRIA MONSTRUO...).");
      botonAccion(fl, "deshacer", "Deshacer", Paleta.CABECERA, Acciones.hayDeshacer(pc), () -> volver(() -> Acciones.deshacer(gui)),
         "Vuelve a como estaba antes de la última acción en este PC. Pulsarlo otra vez la rehace.");
      botonAccion(fl, "hueco", "Siguiente hueco Dex", Paleta.CABECERA, r != null && aplicado, () -> volver(() -> Acciones.siguienteHueco(gui)),
         "Te lleva en el PC a la primera especie que falta en tu Dex viva y resalta su hueco.");
      y += fl.altoTotal(y);
      return y - y0;
   }

   private void aplicarMapa() {
      Mapa.Resultado r = Guia.resultado(pc);
      if (r == null || plantillaCambiada()) {
         return;
      }
      List<String> nombres = Motor.filtrar(r.nombres());
      int mov = r.movimientos();
      int ren = cambiosNombre(nombres);
      if (mov == 0 && ren == 0) {
         Motor.aviso("Ya está todo en su sitio y con su nombre.", Paleta.VERDE);
         return;
      }
      if (!confirmado("mapa", "Moverá " + mov + " Pokémon" + (ren == 0 ? "." : " y renombrará " + ren + (ren == 1 ? " caja." : " cajas.")), "Pulsa Confirmar: nada se libera y hay Deshacer.")) {
         return;
      }
      Acciones.congelarDex(r);
      volver(() -> Acciones.lanzar(gui, r.objetivo(), nombres, "Aplicando el mapa…"));
   }

   private void soloRenombrar() {
      Mapa.Resultado r = Guia.resultado(pc);
      if (r == null || plantillaCambiada()) {
         return;
      }
      List<String> nombres = Motor.filtrar(r.nombres());
      int ren = cambiosNombre(nombres);
      if (ren == 0) {
         Motor.aviso("Las cajas ya tenían su nombre.", Paleta.VERDE);
         return;
      }
      if (!confirmado("renombrar", "Renombrará " + ren + (ren == 1 ? " caja" : " cajas") + " sin mover nada.", "Pulsa Confirmar; Deshacer recupera los nombres.")) {
         return;
      }
      Acciones.congelarDex(r);
      volver(() -> Acciones.renombrar(gui, nombres));
   }

   /** Reordena solo las cajas de CRIANZA (aunque estén protegidas) y les pone nombre por su contenido. */
   private void ordenarCrianza() {
      Mapa.Resultado r = Guia.resultado(pc);
      if (r == null) {
         return;
      }
      Mapa.Tramo t = r.disp().tramo(Mapa.CRIANZA);
      if (t == null || t.cajas() == 0) {
         return;
      }
      Map<Integer, UUID[]> obj = Plan.foto(pc);
      List<Pokemon> cria = new ArrayList<>();
      for (int c : t.indices()) {
         for (Pokemon p : pc.getBoxes().get(c).getSlots()) {
            if (p != null) {
               cria.add(p);
            }
         }
      }
      cria.sort(Crianza.ORDEN_CRIANZA);
      int i = 0;
      Map<UUID, Pokemon> porUuid = new HashMap<>();
      for (Pokemon p : cria) {
         porUuid.put(p.getUuid(), p);
      }
      for (int c : t.indices()) {
         UUID[] u = obj.get(c);
         for (int h = 0; h < u.length; h++) {
            u[h] = i < cria.size() ? cria.get(i++).getUuid() : null;
         }
      }
      List<String> nombres = new ArrayList<>(Motor.actuales(pc));
      java.util.Set<String> usados = new java.util.HashSet<>();
      for (int c : t.indices()) {
         nombres.set(c, Mapa.nombreCrianza(obj.get(c), porUuid, usados));
      }
      List<String> filtrados = Motor.filtrar(nombres);
      // solo se envían los nombres de las cajas de crianza que cambian
      List<String> ahora = Motor.actuales(pc);
      for (int c = 0; c < filtrados.size(); c++) {
         if (!t.contiene(c)) {
            filtrados.set(c, ahora.get(c));
         }
      }
      int mov = Plan.faltan(pc, obj);
      int ren = cambiosNombre(filtrados);
      if (mov == 0 && ren == 0) {
         Motor.aviso("La crianza ya estaba en orden.", Paleta.VERDE);
         return;
      }
      if (!confirmado("crianza", "Ordenará la crianza: " + mov + (mov == 1 ? " movimiento y " : " movimientos y ") + ren + (ren == 1 ? " nombre de caja." : " nombres de caja."), "Pulsa Confirmar; hay Deshacer.")) {
         return;
      }
      volver(() -> Acciones.lanzar(gui, obj, filtrados, "Ordenando la crianza…"));
   }

   private static int colorSeccion(String tipo) {
      return switch (tipo) {
         case Mapa.DEX -> 0xFF4FA3E0;
         case Mapa.LEGEND -> Paleta.AMBAR;
         case Mapa.ESPECIAL -> 0xFFE070C0;
         case Mapa.CRIANZA -> Paleta.VERDE;
         case Mapa.REPETIDOS -> Paleta.PLATA;
         case Mapa.PLAN -> 0xFFB48CFF;
         default -> Paleta.ROJO;
      };
   }

   private int bloqueReparto(int x, int y, int w) {
      int y0 = y;
      Mapa.Resultado r = Guia.resultadoParaPintar(pc);
      if (r == null) {
         return 0;
      }
      Ui.titulo("Reparto previsto (" + r.movimientos() + " movimientos)", x, y, w);
      y += 15;
      for (Mapa.Tramo t : r.disp().tramos()) {
         if (t.cajas() == 0) {
            continue;
         }
         String cuenta = switch (t.tipo()) {
            case Mapa.DEX -> r.dex() + " Pokémon" + (r.dexFija() ? ", faltan " + r.dexFaltan() : ", compacta");
            case Mapa.LEGEND -> r.legend() + " Pokémon";
            case Mapa.ESPECIAL -> r.especial() + " Pokémon";
            case Mapa.CRIANZA -> "+" + r.crianza() + (t.protegida() ? " (protegida)" : "");
            case Mapa.REPETIDOS -> r.revisar() + " Pokémon";
            default -> t.protegida() ? "protegida" : "";
         };
         String txt = t.tipo() + "  cajas " + t.rango() + (cuenta.isEmpty() ? "" : "  ·  " + cuenta);
         ctx().method_25294(x, y + 1, x + 6, y + 8, colorSeccion(t.tipo()));
         y += Ui.parrafo(txt, x + 10, y, w - 10, Paleta.CUERPO) + 2;
      }
      if (r.sinSitio() > 0) {
         y += Ui.parrafo(r.sinSitio() + " Pokémon sin sitio: se quedan donde están. Haz más grande REPETIDOS o libera cajas.", x, y, w, Paleta.AMBAR) + 2;
      }
      y += 6;
      Ui.titulo("Dex viva por generación", x, y, w);
      y += 15;
      int[][] g = Mapa.porGeneracion(r);
      for (int i = 0; i < g.length; i++) {
         if (!Mapa.generacionActiva(i + 1) || g[i][1] == 0) {
            continue;
         }
         String et = "G" + (i + 1);
         String num = g[i][0] + "/" + g[i][1];
         int nw = field_22793.method_1727(num);
         Ui.texto(et, x, y + 1, Paleta.PLATA);
         int bx = x + 22;
         int bw = Math.max(20, w - 22 - nw - 6);
         ctx().method_25294(bx, y + 2, bx + bw, y + 8, Paleta.BORDE);
         ctx().method_25294(bx, y + 2, bx + bw * g[i][0] / g[i][1], y + 8, g[i][0] == g[i][1] ? Paleta.VERDE : Paleta.MORADO_TX);
         Ui.texto(num, bx + bw + 6, y + 1, g[i][0] == g[i][1] ? Paleta.VERDE : Paleta.CUERPO);
         y += 12;
      }
      return y - y0;
   }

   private boolean filaHabilitada(int fila, int col) {
      Config.Seccion s = borrador.get(fila);
      boolean rep = s.tipo.equals(Mapa.REPETIDOS);
      boolean dex = s.tipo.equals(Mapa.DEX);
      return switch (col) {
         case 0 -> fila > 0;
         case 1 -> fila < borrador.size() - 1;
         case 2 -> !rep && (dex ? s.cajas < 0 || s.cajas > 1 : s.cajas > 0);
         case 3 -> !rep && s.cajas < pc.getBoxes().size();
         default -> !rep && !dex && !s.tipo.equals(Mapa.PLAN); // PLAN va siempre protegida
      };
   }

   private void tocarFila(int fila, int col) {
      int n = pc.getBoxes().size();
      Config.Seccion s = borrador.get(fila);
      switch (col) {
         case 0 -> Collections.swap(borrador, fila, fila - 1);
         case 1 -> Collections.swap(borrador, fila, fila + 1);
         case 2 -> s.cajas = s.cajas < 0 ? Math.max(1, dexAutoBorrador(n) - 1) : s.cajas - 1;
         case 3 -> s.cajas = s.cajas < 0 ? Math.min(n, dexAutoBorrador(n) + 1) : s.cajas + 1;
         default -> s.protegida = !s.protegida;
      }
      sonido(CobblemonSounds.PC_CLICK);
   }

   private static String ayudaSeccion(String tipo) {
      return switch (tipo) {
         case Mapa.DEX -> "DEX: Dex viva, un hueco fijo por especie (sin legendarios). Si falta una, se pinta su sombra.";
         case Mapa.LEGEND -> "LEGEND: legendarios, singulares y ultraentes.";
         case Mapa.ESPECIAL -> "ESPECIAL: lo que marques debajo (shiny, skins, regionales, fusiones, variantes). Lo marcado tampoco lo gasta el Plan.";
         case Mapa.CRIANZA -> "CRIANZA: los Ditto y lo que guardes para criar. Usa Ordenar crianza para colocarla como un criador.";
         case Mapa.REPETIDOS -> "REPETIDOS: el resto de cajas, una por grupo huevo (REPETIDOS CAMPO...) con los de más 31 delante; los que no tienen ningún 31, todos juntos al final (SIN 31). Nunca se libera nada.";
         case Mapa.PLAN -> "PLAN: cajas para tus planes de crianza (una por plan). «Preparar caja» junta ahí las parejas, y el mapa nunca las toca. Súbele cajas con +.";
         default -> "COMP: tus equipos para combatir (protegida: no se mueve nada).";
      };
   }

   private int bloquePlantilla(int x, int y, int w) {
      int y0 = y;
      Ui.titulo("Plantilla: orden y tamaño de las secciones", x, y, w);
      y += 15;
      int n = pc.getBoxes().size();
      int tam = tamCaja();
      Mapa.Disposicion d = Mapa.distribuir(n, huecosDexBorrador(), tam, borrador);
      String[] et = {"↑", "↓", "-", "+", "P"};
      String[] ay = {"Sube la sección en el orden de cajas.", "Baja la sección en el orden de cajas.", "Una caja menos.", "Una caja más.",
         "Protegida: lo que hay en sus cajas lo pones tú y el mapa no lo reordena."};
      int ctrlW = 5 * 16 + 4 * 3;
      int nomW = 64;
      for (int i = 0; i < borrador.size(); i++) {
         Config.Seccion s = borrador.get(i);
         Mapa.Tramo t = d == null ? null : d.tramo(s.tipo);
         int cajas = t != null ? t.cajas() : Math.max(0, s.cajas);
         String rango = t != null && t.cajas() > 0 ? " (" + t.rango() + ")" : "";
         String info;
         if (s.tipo.equals(Mapa.REPETIDOS)) {
            info = "el resto: " + cajas + rango;
         } else if (s.tipo.equals(Mapa.DEX) && s.cajas < 0) {
            info = "auto: " + cajas + rango;
         } else {
            info = cajas + (cajas == 1 ? " caja" : " cajas") + rango;
         }
         int infoW = w - nomW - ctrlW - 6;
         boolean abajo = infoW < 50 || field_22793.method_1727(info) > infoW;
         int fila = abajo ? 30 : 18;
         if (Ui.encima(x - 2, y - 1, w + 4, fila)) {
            ctx().method_25294(x - 2, y - 1, x + w + 2, y + fila - 1, 0x20FFFFFF);
         }
         ctx().method_25294(x, y + 4, x + 3, y + 12, colorSeccion(s.tipo));
         Ui.texto(s.tipo, x + 6, y + 4, Paleta.TITULO);
         Ui.zona(x, y, nomW, 16, null, ayudaSeccion(s.tipo));
         if (abajo) {
            Ui.texto(info, x + 6, y + 18, Paleta.CUERPO);
         } else {
            Ui.texto(info, x + nomW, y + 4, Paleta.CUERPO);
         }
         int bx = x + w - ctrlW;
         for (int col = 0; col < 5; col++) {
            final int fi = i;
            final int co = col;
            boolean activo = col == 4 && Mapa.esProtegida(borrador, s.tipo);
            Ui.chip(bx + col * 19, y, 16, 16, et[col], activo, filaHabilitada(i, col), () -> tocarFila(fi, co), ay[col]);
         }
         y += fila + 2;
         if (s.tipo.equals(Mapa.ESPECIAL) && cajas > 0) {
            y += menuEspecial(x + 6, y, w - 6) + 6;
         }
      }
      String error = Mapa.validar(n, huecosDexBorrador(), tam, borrador);
      String msg;
      int color;
      if (error != null) {
         msg = error;
         color = Paleta.ROJO;
      } else if (d != null && d.tramo(Mapa.DEX).cajas() * tam < huecosDexBorrador() - tam) {
         msg = "DEX corta: la Dex viva pide " + ((huecosDexBorrador() - tam + tam - 1) / tam) + " cajas.";
         color = Paleta.AMBAR;
      } else {
         msg = "Cabe. REPETIDOS se queda " + (d == null ? 0 : d.tramo(Mapa.REPETIDOS).cajas()) + " cajas.";
         color = Paleta.VERDE;
      }
      y += 2 + Ui.parrafo(msg, x, y + 2, w, color) + 4;
      boolean cambiada = plantillaCambiada();
      Ui.Flujo fl = new Ui.Flujo(x, y, w, Ui.ALTO_BOTON, 6);
      int[] p = fl.siguiente(Ui.anchoBoton("Guardar"));
      Ui.boton(p[0], p[1], Ui.anchoBoton("Guardar"), Ui.ALTO_BOTON, "Guardar", Paleta.MORADO, cambiada && error == null, this::guardarPlantilla,
         "Usa esta plantilla. Después, Aplicar mapa para colocar el PC.");
      p = fl.siguiente(Ui.anchoBoton("Descartar"));
      Ui.boton(p[0], p[1], Ui.anchoBoton("Descartar"), Ui.ALTO_BOTON, "Descartar", Paleta.CABECERA, cambiada, () -> {
         borrador = Config.copiar(Config.actual.plantilla);
         borradorGens = new ArrayList<>(Config.actual.generaciones);
         sonido(CobblemonSounds.PC_CLICK);
      }, "Vuelve a la plantilla guardada.");
      p = fl.siguiente(Ui.anchoBoton("Por defecto"));
      Ui.boton(p[0], p[1], Ui.anchoBoton("Por defecto"), Ui.ALTO_BOTON, "Por defecto", Paleta.CABECERA, true, () -> {
         borrador = Config.plantillaPorDefecto();
         borradorGens = new ArrayList<>(List.of(1, 2, 3, 4, 5, 6));
         sonido(CobblemonSounds.PC_CLICK);
      }, "La plantilla del clan (falta Guardar).");
      y += fl.altoTotal(y);
      return y - y0;
   }

   /** Chips de qué va a ESPECIAL. Se aplica al momento (sin Guardar). Devuelve el alto. */
   private int menuEspecial(int x, int y, int w) {
      Config c = Config.actual;
      String[] nom = {"Shiny", "Skins", "Regionales", "Fusiones", "Variantes"};
      String[] ay = {"Shinies a ESPECIAL. Si lo quitas, van como uno normal (Dex o REPETIDOS) y el Plan puede gastarlos.",
         "Skins y trajes del servidor a ESPECIAL.",
         "Formas regionales (Arcanine de Hisui, Vulpix de Alola...) a ESPECIAL. Las demás formas (Floette, Shellos...) nunca lo son.",
         "Fusiones a ESPECIAL. Las que no tienen nº de Dex van siempre.",
         "Variantes naturales: Mareep esquilado, cola de Smeargle, ojos de Gyarados, dibujos de Magikarp..."};
      boolean[] v = {c.especialShiny, c.especialSkin, c.especialRegional, c.especialFusion, c.rarosAEspecial};
      Ui.Flujo fl = new Ui.Flujo(x, y, w, Ui.ALTO_CHIP, 3);
      for (int i = 0; i < nom.length; i++) {
         final int k = i;
         int cw = Ui.anchoChip((v[i] ? "✔ " : "") + nom[i]);
         int[] p = fl.siguiente(cw);
         Ui.chip(p[0], p[1], cw, Ui.ALTO_CHIP, (v[i] ? "✔ " : "") + nom[i], v[i], true, () -> {
            switch (k) {
               case 0 -> c.especialShiny = !c.especialShiny;
               case 1 -> c.especialSkin = !c.especialSkin;
               case 2 -> c.especialRegional = !c.especialRegional;
               case 3 -> c.especialFusion = !c.especialFusion;
               default -> c.rarosAEspecial = !c.rarosAEspecial;
            }
            Config.guardar();
            Guia.ultimo = null;
            sonido(CobblemonSounds.PC_CLICK);
         }, ay[i]);
      }
      return fl.altoTotal(y);
   }

   private void guardarPlantilla() {
      int n = pc.getBoxes().size();
      if (Mapa.validar(n, huecosDexBorrador(), tamCaja(), borrador) != null) {
         return;
      }
      Config.Seccion dex = Config.seccion(borrador, Mapa.DEX);
      if (dex != null && dex.cajas < 0) {
         dex.cajas = dexAutoBorrador(n); // se congela: el tamaño no cambia con cada especie nueva
      }
      Config.actual.plantilla = Config.copiar(borrador);
      Config.actual.generaciones = new ArrayList<>(borradorGens);
      Mapa.recalcular(Config.actual.generaciones);
      Config.guardar();
      Guia.ultimo = null;
      borrador = Config.copiar(Config.actual.plantilla);
      borradorGens = new ArrayList<>(Config.actual.generaciones);
      Motor.aviso("Plantilla guardada. Revisa el reparto y pulsa Aplicar mapa.", Paleta.VERDE);
      sonido(CobblemonSounds.PC_DROP);
   }

   private int bloqueGeneraciones(int x, int y, int w) {
      int y0 = y;
      Ui.titulo("Generaciones con hueco fijo en la Dex", x, y, w);
      y += 15;
      Ui.Flujo fl = new Ui.Flujo(x, y, w, Ui.ALTO_CHIP, 4);
      for (int g = 1; g <= 9; g++) {
         final int gen = g;
         int[] p = fl.siguiente(28);
         int[] rango = Mapa.GENERACIONES[g - 1];
         Ui.chip(p[0], p[1], 28, Ui.ALTO_CHIP, "G" + g, borradorGens.contains(g), true, () -> {
            if (borradorGens.contains(gen)) {
               if (borradorGens.size() > 1) {
                  borradorGens.remove(Integer.valueOf(gen));
               }
            } else {
               borradorGens.add(gen);
               Collections.sort(borradorGens);
            }
            Config.Seccion dex = Config.seccion(borrador, Mapa.DEX);
            if (dex != null) {
               dex.cajas = -1; // con otras generaciones la DEX vuelve a automático (se congela al guardar)
            }
            sonido(CobblemonSounds.PC_CLICK);
         }, "Generación " + g + " (#" + rango[0] + "-#" + rango[1] + "): con hueco fijo en la Dex viva. Las demás van compactas detrás.");
      }
      y += fl.altoTotal(y) + 4;
      y += Ui.parrafo("Al cambiar las generaciones, la DEX vuelve a tamaño automático. Guarda para usarlo.", x, y, w, Paleta.TENUE);
      return y - y0;
   }

   // ---------------------------------------------------------------- pestaña Criadero

   private void pestanaCriadero() {
      int lw = Math.max(130, Math.min(200, cw * 2 / 5));
      if (cw - lw < 190) {
         lw = Math.max(120, cw - 190);
      }
      int x = cx + M;
      int y = cy + M;
      // buscador
      int bw = lw - M;
      Ui.ctx.method_25294(x, y, x + bw, y + 18, 0xFF05030A);
      Ui.ctx.method_49601(x, y, bw, 18, buscando ? Paleta.MORADO_TX : Paleta.BORDE);
      String q = busqueda.isEmpty() && !buscando ? "Buscar por nombre…" : busqueda + (buscando && (ticks / 6) % 2 == 0 ? "_" : "");
      String visible = q;
      while (visible.length() > 1 && field_22793.method_1727(visible) > bw - 8) {
         visible = visible.substring(1); // se ve el final de lo escrito, como en un campo de texto
      }
      Ui.texto(visible, x + 4, y + 5, busqueda.isEmpty() && !buscando ? Paleta.TENUE : Paleta.TITULO);
      Ui.zona(x, y, bw, 18, () -> buscando = true, "Escribe parte del nombre. Borrar: retroceso (Ctrl+retroceso lo borra todo).");
      y += 22;
      // modo de la lista
      String[] modos = {"Todos", "Crían", "Ditto", "Filtro"};
      String[] ayudas = {"Todos los Pokémon del PC.", "Solo los que pueden criar (no Desconocido).", "Solo los Ditto.",
         "Solo los que cumplen los filtros de la pestaña Filtros."};
      Ui.Flujo fl = new Ui.Flujo(x, y, bw, Ui.ALTO_CHIP, 3);
      for (int i = 0; i < modos.length; i++) {
         final int m = i;
         int w = Ui.anchoChip(modos[i]);
         int[] p = fl.siguiente(w);
         Ui.chip(p[0], p[1], w, Ui.ALTO_CHIP, modos[i], listaModo == i, true, () -> {
            listaModo = m;
            filtrarLista();
            Ui.reiniciarScroll("cria.lista");
            sonido(CobblemonSounds.PC_CLICK);
         }, ayudas[i]);
      }
      y += fl.altoTotal(y) + 4;
      Ui.texto(lista.size() + (lista.size() == 1 ? " Pokémon" : " Pokémon"), x, y, Paleta.TENUE);
      y += 11;
      // lista
      int lx = cx + 1;
      int lwid = lw - 1;
      int lh = cy + ch - 1 - y;
      String clave = "cria.lista";
      int off = Ui.desplazamiento(clave);
      Ui.recortar(lx, y, lwid, lh);
      int fila = 20;
      int ry = y - off;
      for (Pokemon p : lista) {
         if (Ui.visible(ry, fila)) {
            filaLista(p, x, ry, bw, fila);
         }
         ry += fila;
      }
      Ui.sinRecorte();
      Ui.vistaScroll(clave, lx, y, lwid, lh, lista.size() * fila);
      Ui.ctx.method_25294(cx + lw, cy + 4, cx + lw + 1, cy + ch - 4, Paleta.BORDE);
      // detalle
      int dx = cx + lw + 1;
      Pokemon sel = pokemon(elegido);
      List<Bloque> bloques = new ArrayList<>();
      if (sel == null) {
         bloques.add((bx, by, w) -> Ui.parrafo("Elige un Pokémon de la lista para ver sus grupos huevo, IVs, habilidad, "
            + "movimientos huevo y las parejas compatibles de tu PC. Truco: si lo miras en el PC antes de entrar, sale ya elegido.", bx, by, w, Paleta.PLATA));
      } else {
         Pokemon s = sel;
         bloques.add((bx, by, w) -> bloqueFicha(s, bx, by, w));
         bloques.add((bx, by, w) -> bloqueIvs(s, bx, by, w));
         bloques.add((bx, by, w) -> bloqueMovHuevo(s, bx, by, w));
         bloques.add((bx, by, w) -> bloqueParejas(s, bx, by, w));
      }
      columna("cria.det", dx, cy, cx + cw - dx, ch, bloques);
   }

   private void filaLista(Pokemon p, int x, int y, int w, int h) {
      boolean sel = p.getUuid().equals(elegido);
      if (sel) {
         Ui.ctx.method_25294(x - 2, y, x + w, y + h - 2, Paleta.MORADO);
      } else if (Ui.encima(x - 2, y, w + 2, h - 2)) {
         Ui.ctx.method_25294(x - 2, y, x + w, y + h - 2, Paleta.CHIP);
      }
      int n31 = Criterio.perfectos(p);
      String ivs = n31 + "×31";
      int iw = field_22793.method_1727(ivs);
      boolean ho = Crianza.oculta(p);
      int derecha = x + w - 4 - iw - (ho ? 8 : 0);
      String nom = Criterio.nombre(p) + (p.getShiny() ? " ★" : "");
      String gen = Crianza.genero(p);
      int gw = gen.isEmpty() ? 0 : field_22793.method_1727(gen) + 3;
      // si el nombre no cabe, se reduce a la mitad de tamaño en vez de cortarse
      int disponible = derecha - x - 4 - gw;
      int nw = field_22793.method_1727(nom);
      if (nw <= disponible) {
         Ui.texto(nom, x, y + 5, sel ? Paleta.TITULO : Paleta.CUERPO);
      } else {
         class_4587 m = Ui.ctx.method_51448();
         m.method_22903();
         m.method_46416(x, y + 3, 0.0F);
         m.method_22905(0.5F, 0.5F, 1.0F);
         for (int i = 0, ly = 0; i < Ui.lineas(nom, disponible * 2).size() && i < 2; i++, ly += 10) {
            Ui.texto(Ui.lineas(nom, disponible * 2).get(i), 0, ly, sel ? Paleta.TITULO : Paleta.CUERPO);
         }
         m.method_22909();
         nw = Math.min(nw / 2, disponible);
      }
      if (!gen.isEmpty()) {
         Ui.texto(gen, x + Math.min(nw, disponible) + 3, y + 5, Crianza.colorGenero(p));
      }
      Ui.texto(ivs, x + w - 4 - iw - (ho ? 8 : 0), y + 5, n31 == 6 ? Paleta.AMBAR : n31 >= 4 ? Paleta.VERDE : Paleta.PLATA);
      if (ho) {
         Ui.ctx.method_25294(x + w - 9, y + 6, x + w - 4, y + 11, Paleta.MORADO_TX);
      }
      int[] pos = donde.get(p.getUuid());
      String sitio = pos == null ? "" : "Caja " + (pos[0] + 1) + ", hueco " + (pos[1] + 1);
      Ui.zona(x - 2, y, w + 2, h - 2, () -> {
         elegido = p.getUuid();
         parejasDe = null;
         Ui.reiniciarScroll("cria.det");
         sonido(CobblemonSounds.PC_CLICK);
      }, Criterio.nombre(p) + " · Nv. " + p.getLevel(), sitio, "Naturaleza: " + Crianza.naturaleza(p),
         "Habilidad: " + Crianza.habilidad(p) + (ho ? " (oculta)" : ""), "IVs: " + ivsTexto(p));
   }

   private static String ivsTexto(Pokemon p) {
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < 6; i++) {
         sb.append(i > 0 ? " / " : "").append(Criterio.STAT_CORTO[i]).append(' ').append(Criterio.iv(p, i));
      }
      return sb.toString();
   }

   private int bloqueFicha(Pokemon p, int x, int y, int w) {
      int y0 = y;
      int tam = w >= 220 ? 48 : 36;
      Ui.ctx.method_25294(x, y, x + tam, y + tam, Paleta.FONDO_2);
      Ui.ctx.method_49601(x, y, tam, tam, Paleta.BORDE);
      if (Ui.visible(y, tam)) {
         modelo(p, x, y, tam);
      }
      int tx = x + tam + 8;
      int tw = w - tam - 8;
      String nom = Criterio.nombre(p);
      int hNom = Ui.parrafo(nom, tx, y, tw, Paleta.TITULO);
      int gx = tx + Math.min(tw, field_22793.method_1727(Ui.lineas(nom, tw).get(Ui.lineas(nom, tw).size() - 1))) + 4;
      String extra = Crianza.genero(p) + (p.getShiny() ? " ★" : "");
      if (!extra.isEmpty() && gx + field_22793.method_1727(extra) <= tx + tw) {
         Ui.texto(extra, gx, y + hNom - 10, p.getShiny() ? Paleta.AMBAR : Crianza.colorGenero(p));
      }
      int ly = y + hNom + 1;
      int[] pos = donde.get(p.getUuid());
      String linea = "Nv. " + p.getLevel() + (pos == null ? "" : " · Caja " + (pos[0] + 1) + ", hueco " + (pos[1] + 1));
      ly += Ui.parrafo(linea, tx, ly, tw, Paleta.PLATA) + 3;
      if (pos != null) {
         String ir = "Ir en el PC";
         int bw = Ui.anchoBoton(ir);
         Ui.boton(tx, ly, Math.min(bw, tw), Ui.ALTO_BOTON, ir, Paleta.MORADO, true, () -> volver(() -> Acciones.ir(gui, pos[0], pos[1])),
            "Vuelve al PC en su caja y resalta su hueco.");
         ly += Ui.ALTO_BOTON;
      }
      y = Math.max(y + tam, ly) + 8;

      // datos de cría
      int lw = 70;
      int vw = w - lw;
      if (vw < 80) {
         lw = 0;
         vw = w;
      }
      List<String> gs = Crianza.ordenGrupos(Crianza.grupos(p));
      String grupos;
      int cg = Paleta.CUERPO;
      if (Crianza.esDitto(p)) {
         grupos = "Ditto: cría con cualquiera salvo Desconocido y otro Ditto.";
         cg = Paleta.VERDE;
      } else if (gs.isEmpty()) {
         grupos = "Sin datos (¿fusión o especie nueva?).";
         cg = Paleta.AMBAR;
      } else if (gs.contains("undiscovered")) {
         grupos = "Desconocido: no puede criar.";
         cg = Paleta.ROJO;
      } else {
         List<String> n = new ArrayList<>();
         for (String g : gs) {
            n.add(Crianza.nombreGrupo(g));
         }
         grupos = String.join(" · ", n);
      }
      y += fila("Grupos huevo", grupos, cg, x, y, lw, vw);
      Gender g = p.getGender();
      y += fila("Género", g == Gender.MALE ? "Macho ♂" : g == Gender.FEMALE ? "Hembra ♀" : "Sin género (solo cría con Ditto)",
         g == Gender.MALE || g == Gender.FEMALE ? Crianza.colorGenero(p) : Paleta.PLATA, x, y, lw, vw);
      y += fila("Naturaleza", Crianza.naturaleza(p) + " (" + Crianza.efectoNaturaleza(p.getNature()) + ")", Paleta.CUERPO, x, y, lw, vw);
      boolean ho = Crianza.oculta(p);
      y += fila("Habilidad", Crianza.habilidad(p) + (ho ? "  · OCULTA" : ""), ho ? Paleta.MORADO_TX : Paleta.CUERPO, x, y, lw, vw);
      return y - y0;
   }

   /** Etiqueta a la izquierda y valor (con salto de línea) a la derecha; con poco ancho, uno debajo del otro. */
   private int fila(String etiqueta, String valor, int color, int x, int y, int lw, int vw) {
      if (lw == 0) {
         Ui.texto(etiqueta, x, y, Paleta.PLATA);
         return 10 + Ui.parrafo(valor, x, y + 10, vw, color) + 3;
      }
      Ui.texto(etiqueta, x, y, Paleta.PLATA);
      return Ui.parrafo(valor, x + lw, y, vw, color) + 3;
   }

   private int bloqueIvs(Pokemon p, int x, int y, int w) {
      int y0 = y;
      Ui.titulo("IVs (" + Criterio.perfectos(p) + " a 31)", x, y, w);
      y += 15;
      int porFila = w >= 6 * 34 ? 6 : 3;
      int cw2 = (w - (porFila - 1) * 4) / porFila;
      for (int i = 0; i < 6; i++) {
         int fx = x + (i % porFila) * (cw2 + 4);
         int fy = y + (i / porFila) * 30;
         int v = Criterio.iv(p, i);
         boolean top = v >= 31;
         Ui.ctx.method_25294(fx, fy, fx + cw2, fy + 26, top ? 0xFF1F6B3A : Paleta.FONDO_2);
         Ui.ctx.method_49601(fx, fy, cw2, 26, top ? Paleta.VERDE : Paleta.BORDE);
         String et = Criterio.STAT_CORTO[i];
         Ui.texto(et, fx + (cw2 - field_22793.method_1727(et)) / 2, fy + 3, top ? Paleta.TITULO : Paleta.PLATA);
         String vs = String.valueOf(v);
         Ui.texto(vs, fx + (cw2 - field_22793.method_1727(vs)) / 2, fy + 14, top ? Paleta.TITULO : v == 0 ? Paleta.ROJO : Paleta.CUERPO);
         Ui.zona(fx, fy, cw2, 26, null, Criterio.STAT_LARGO[i] + ": " + v + (top ? " (perfecto)" : v == 0 ? " (0: útil para Espacio Raro o Velocidad baja)" : ""));
      }
      y += (6 / porFila) * 30;
      return y - y0;
   }

   private int bloqueMovHuevo(Pokemon p, int x, int y, int w) {
      int y0 = y;
      Ui.titulo("Movimientos huevo", x, y, w);
      y += 15;
      List<String> todosMov = Crianza.movHuevo(Criterio.dex(p));
      List<String> conoce = Crianza.huevoQueConoce(p);
      if (todosMov.isEmpty()) {
         return y - y0 + Ui.parrafo("Su especie no tiene movimientos huevo.", x, y, w, Paleta.PLATA);
      }
      List<String> n = new ArrayList<>();
      for (String m : conoce) {
         n.add(Crianza.nombreMovimiento(m));
      }
      y += Ui.parrafo(conoce.isEmpty() ? "No conoce ninguno." : "Conoce: " + String.join(", ", n), x, y, w,
         conoce.isEmpty() ? Paleta.PLATA : Paleta.VERDE) + 3;
      List<String> resto = new ArrayList<>();
      for (String m : todosMov) {
         if (!conoce.contains(m)) {
            resto.add(Crianza.nombreMovimiento(m));
         }
      }
      if (!resto.isEmpty()) {
         y += Ui.parrafo("Puede heredar por huevo: " + String.join(", ", resto) + ".", x, y, w, Paleta.TENUE);
      }
      return y - y0;
   }

   private int bloqueParejas(Pokemon p, int x, int y, int w) {
      int y0 = y;
      if (!p.getUuid().equals(parejasDe)) {
         parejas = Crianza.parejas(p, todos, donde);
         parejasDe = p.getUuid();
      }
      Ui.titulo("Parejas compatibles en el PC (" + parejas.size() + ")", x, y, w);
      y += 15;
      if (!Crianza.cria(p)) {
         return y - y0 + Ui.parrafo("No puede criar: no hay parejas.", x, y, w, Paleta.ROJO);
      }
      if (parejas.isEmpty()) {
         return y - y0 + Ui.parrafo(Crianza.esDitto(p)
            ? "No hay en el PC ningún Pokémon que pueda criar con este Ditto."
            : "No hay en el PC ningún Ditto ni ningún Pokémon de su grupo huevo y del otro sexo.", x, y, w, Paleta.PLATA);
      }
      y += Ui.parrafo("Ordenadas por lo que aportan: Ditto 6×31 primero, luego quien trae IVs a 31 que le faltan, "
         + "más 31 en total, la misma naturaleza y habilidad oculta.", x, y, w, Paleta.TENUE) + 4;
      int max = Math.min(parejas.size(), 80);
      for (int i = 0; i < max; i++) {
         Crianza.Pareja pa = parejas.get(i);
         Pokemon c = pa.p();
         int irW = 30;
         int tw = w - irW - 6;
         String l1 = Criterio.nombre(c) + " " + Crianza.genero(c) + "  " + Criterio.perfectos(c) + "×31";
         String l2 = (pa.motivo().isEmpty() ? "" : pa.motivo() + " · ") + Crianza.naturaleza(c)
            + (pa.caja() >= 0 ? " · Caja " + (pa.caja() + 1) + ", hueco " + (pa.hueco() + 1) : "");
         int h1 = Ui.altoParrafo(l1, tw);
         int h2 = Ui.altoParrafo(l2, tw);
         int alto = Math.max(Ui.ALTO_BOTON + 4, h1 + h2 + 4);
         if (Ui.visible(y, alto)) {
            boolean ditto6 = Crianza.esDitto(c) && Criterio.perfectos(c) == 6;
            Ui.ctx.method_25294(x - 2, y - 1, x + w, y + alto - 1, i % 2 == 0 ? 0x18FFFFFF : 0x0CFFFFFF);
            if (ditto6) {
               Ui.ctx.method_25294(x - 2, y - 1, x, y + alto - 1, Paleta.AMBAR);
            }
            Ui.parrafo(l1, x + 2, y + 1, tw, pa.nuevos31() > 0 || ditto6 ? Paleta.TITULO : Paleta.CUERPO);
            Ui.parrafo(l2, x + 2, y + 1 + h1, tw, pa.nuevos31() > 0 ? Paleta.VERDE : Paleta.PLATA);
            Ui.zona(x - 2, y - 1, w - irW - 4, alto, null, Criterio.nombre(c) + " · Nv. " + c.getLevel(),
               "IVs: " + ivsTexto(c), "Habilidad: " + Crianza.habilidad(c) + (Crianza.oculta(c) ? " (oculta)" : ""));
            if (pa.caja() >= 0) {
               Ui.boton(x + w - irW, y + (alto - Ui.ALTO_BOTON) / 2 - 1, irW, Ui.ALTO_BOTON, "Ir", Paleta.MORADO, true,
                  () -> volver(() -> Acciones.ir(gui, pa.caja(), pa.hueco())), "Vuelve al PC en la caja " + (pa.caja() + 1) + " y resalta su hueco.");
            }
         }
         y += alto + 2;
      }
      if (parejas.size() > max) {
         y += Ui.parrafo("…y " + (parejas.size() - max) + " más con menos utilidad.", x, y, w, Paleta.TENUE);
      }
      return y - y0;
   }

   /** Modelo 3D del Pokémon en un recuadro, con la misma transformación que los huecos del PC. */
   private void modelo(Pokemon p, int x, int y, int tam) {
      if (!modeloActivo) {
         return;
      }
      try {
         class_4587 m = Ui.ctx.method_51448();
         com.lobosnocturnos.nucleo.PantallaFina.recortar(Ui.ctx, Math.max(x + 1, 0), y + 1, x + tam - 1, y + tam - 1);
         m.method_22903();
         try {
            float k = tam / 25.0F;
            m.method_22904(x + tam / 2.0, y + 1.0 * k, 0.0);
            m.method_22905(2.5F * k, 2.5F * k, 1.0F);
            Quaternionf rot = QuaternionUtilsKt.fromEulerXYZDegrees(new Quaternionf(), new Vector3f(13.0F, 35.0F, 0.0F));
            PokemonGuiUtilsKt.drawProfilePokemon(p.asRenderablePokemon(), m, rot, PoseType.PROFILE, estadoModelo, 0.0F, 4.5F, true, true,
               1.0F, 1.0F, 1.0F, 1.0F, 0.0F, 0.0F);
         } finally {
            m.method_22909();
            Ui.ctx.method_44380();
         }
         Ui.ctx.method_51452();
      } catch (Throwable t) {
         modeloActivo = false;
         System.err.println("[Lobos] Modelo del Criadero desactivado: " + t);
      }
   }

   // ---------------------------------------------------------------- pestaña Plan

   /** Campo de texto propio (se ve el final de lo escrito). */
   private void campo(int x, int y, int w, String texto, boolean activo, String vacio, Runnable alPulsar, String ayuda) {
      Ui.ctx.method_25294(x, y, x + w, y + 18, 0xFF05030A);
      Ui.ctx.method_49601(x, y, w, 18, activo ? Paleta.MORADO_TX : Paleta.BORDE);
      String q = texto.isEmpty() && !activo ? vacio : texto + (activo && (ticks / 6) % 2 == 0 ? "_" : "");
      String visible = q;
      while (visible.length() > 1 && field_22793.method_1727(visible) > w - 8) {
         visible = visible.substring(1);
      }
      Ui.texto(visible, x + 4, y + 5, texto.isEmpty() && !activo ? Paleta.TENUE : Paleta.TITULO);
      Ui.zona(x, y, w, 18, alPulsar, ayuda);
   }

   private void pestanaPlan() {
      columnas("plan", List.of(this::bloquePlanObjetivo, this::bloquePlanOpciones), List.of(this::bloquePlanResultado));
   }

   private static List<com.cobblemon.mod.common.pokemon.Species> sugerencias(String q) {
      List<com.cobblemon.mod.common.pokemon.Species> l = new ArrayList<>();
      String c = Criterio.comparable(q.trim());
      if (c.isEmpty()) {
         return l;
      }
      try {
         for (com.cobblemon.mod.common.pokemon.Species s : com.cobblemon.mod.common.api.pokemon.PokemonSpecies.getSpecies()) {
            String n = Criterio.comparable(s.getTranslatedName().getString());
            if (n.contains(c) || Criterio.comparable(s.getName()).contains(c)) {
               l.add(s);
            }
         }
      } catch (Throwable ignored) {
      }
      l.sort(Comparator.comparingInt((com.cobblemon.mod.common.pokemon.Species s) ->
         Criterio.comparable(s.getTranslatedName().getString()).startsWith(c) ? 0 : 1).thenComparingInt(s -> s.getNationalPokedexNumber()));
      return l.size() > 10 ? l.subList(0, 10) : l;
   }

   private void elegirObjetivo(int dex) {
      planDex = dex;
      planBusqueda = "";
      sonido(CobblemonSounds.PC_CLICK);
   }

   private int bloquePlanObjetivo(int x, int y, int w) {
      int y0 = y;
      Ui.titulo("1. Qué quieres criar", x, y, w);
      y += 15;
      campo(x, y, w, planBusqueda, buscandoPlan, "Escribe la especie…", () -> buscandoPlan = true,
         "Escribe parte del nombre y elige abajo. Vale cualquier miembro de la línea: se cría la forma base.");
      y += 22;
      List<com.cobblemon.mod.common.pokemon.Species> sug = sugerencias(planBusqueda);
      if (!sug.isEmpty()) {
         Ui.Flujo fl = new Ui.Flujo(x, y, w, Ui.ALTO_CHIP, 3);
         for (com.cobblemon.mod.common.pokemon.Species s : sug) {
            String t = s.getTranslatedName().getString();
            int cw2 = Math.min(w, Ui.anchoChip(t));
            int[] p = fl.siguiente(cw2);
            int d = s.getNationalPokedexNumber();
            Ui.chip(p[0], p[1], cw2, Ui.ALTO_CHIP, t, d == planDex, true, () -> elegirObjetivo(d), "#" + d + " " + t);
         }
         y += fl.altoTotal(y) + 4;
      } else if (!planBusqueda.isBlank()) {
         y += Ui.parrafo("Ninguna especie se llama así.", x, y, w, Paleta.AMBAR) + 4;
      }
      Pokemon sel = pokemon(elegido);
      if (sel != null && Criterio.dex(sel) > 0 && Criterio.dex(sel) != planDex) {
         String t = "Usar " + Criterio.nombre(sel) + " (del Criadero)";
         if (field_22793.method_1727(t) + 16 > w) {
            t = "Usar el del Criadero";
         }
         int bw = Math.min(w, Ui.anchoBoton(t));
         int d = Criterio.dex(sel);
         Ui.boton(x, y, bw, Ui.ALTO_BOTON, t, Paleta.CABECERA, true, () -> elegirObjetivo(d), "La especie del Pokémon elegido en la pestaña Criadero.");
         y += Ui.ALTO_BOTON + 4;
      }
      if (planDex > 0) {
         int base = Crianza.base(planDex);
         String linea = "Objetivo: " + Guia.nombre(planDex) + (base != planDex ? " → del huevo sale " + Guia.nombre(base) : "");
         y += Ui.parrafo(linea, x, y, w, Paleta.TITULO) + 1;
         List<String> gs = Crianza.ordenGrupos(Crianza.gruposLinea(base));
         List<String> n = new ArrayList<>();
         for (String g : gs) {
            n.add(Crianza.nombreGrupo(g));
         }
         float m = Crianza.machos(planDex);
         String sexo = m < 0 ? "sin género: solo cría con Ditto" : Math.round(m * 100) + " % machos";
         y += Ui.parrafo("Grupos: " + String.join(" · ", n) + " · " + sexo, x, y, w, Paleta.PLATA) + 1;
         if (base != planDex && Crianza.grupos(base).contains("undiscovered")) {
            y += Ui.parrafo("Las crías salen como " + Guia.nombre(base) + " (bebé): hay que evolucionarlas antes de volver a criar con ellas.",
               x, y, w, Paleta.AMBAR) + 1;
         }
      }
      y += 6;
      Ui.titulo("2. Qué IVs quieres a 31", x, y, w);
      y += 15;
      Ui.Flujo fl = new Ui.Flujo(x, y, w, Ui.ALTO_BOTON, 4);
      int[] p = fl.siguiente(48);
      Ui.chip(p[0], p[1], 48, Ui.ALTO_BOTON, "Las 6", planStats == 63, true, () -> {
         planStats = 63;
         sonido(CobblemonSounds.PC_CLICK);
      }, "6×31: las seis stats perfectas.");
      for (int i = 0; i < 6; i++) {
         final int bit = 1 << i;
         p = fl.siguiente(34);
         Ui.chip(p[0], p[1], 34, Ui.ALTO_BOTON, Criterio.STAT_CORTO[i], (planStats & bit) != 0, true, () -> {
            int v = planStats ^ bit;
            if (v != 0) {
               planStats = v;
            }
            sonido(CobblemonSounds.PC_CLICK);
         }, "Quieres " + Criterio.STAT_LARGO[i] + " a 31. Desmárcala si te da igual (por ejemplo Ataque en un atacante especial).");
      }
      y += fl.altoTotal(y) + 8;
      Ui.titulo("3. Extras (opcional)", x, y, w);
      y += 15;
      fl = new Ui.Flujo(x, y, w, Ui.ALTO_CHIP, 3);
      String nt = "Naturaleza: " + (planNat == null ? "da igual" : nombreNat(planNat));
      int nw = Math.min(w, Ui.anchoChip(nt));
      p = fl.siguiente(nw);
      Ui.chip(p[0], p[1], nw, Ui.ALTO_CHIP, nt, planNat != null || planVerNat, true, () -> {
         planVerNat = !planVerNat;
         sonido(CobblemonSounds.PC_CLICK);
      }, "Pulsa para elegir la naturaleza que quieres (se pasa con Piedra eterna).");
      String ho = "Habilidad oculta";
      p = fl.siguiente(Ui.anchoChip(ho));
      Ui.chip(p[0], p[1], Ui.anchoChip(ho), Ui.ALTO_CHIP, ho, planOculta, true, () -> {
         planOculta = !planOculta;
         sonido(CobblemonSounds.PC_CLICK);
      }, "La quieres con habilidad oculta: la pasa la madre (o el que cría con Ditto), " + Config.actual.probOculta + " % por cruce.");
      y += fl.altoTotal(y) + 4;
      if (planVerNat) {
         List<Nature> ns = Crianza.naturalezasOrdenadas();
         fl = new Ui.Flujo(x, y, w, Ui.ALTO_CHIP, 3);
         String dt = "Da igual";
         p = fl.siguiente(Ui.anchoChip(dt));
         Ui.chip(p[0], p[1], Ui.anchoChip(dt), Ui.ALTO_CHIP, dt, planNat == null, true, () -> {
            planNat = null;
            planVerNat = false;
            sonido(CobblemonSounds.PC_CLICK);
         }, "Cualquier naturaleza.");
         for (Nature nn : ns) {
            String t = Crianza.naturaleza(nn);
            String k = Filtros.clave(nn);
            p = fl.siguiente(Ui.anchoChip(t));
            Ui.chip(p[0], p[1], Ui.anchoChip(t), Ui.ALTO_CHIP, t, k.equals(planNat), true, () -> {
               planNat = k;
               planVerNat = false;
               sonido(CobblemonSounds.PC_CLICK);
            }, t + ": " + Crianza.efectoNaturaleza(nn) + ".");
         }
         y += fl.altoTotal(y) + 4;
      }
      return y - y0;
   }

   private static String nombreNat(String clave) {
      for (Nature n : Natures.all()) {
         if (Filtros.clave(n).equals(clave)) {
            return Crianza.naturaleza(n);
         }
      }
      return clave;
   }

   private int bloquePlanOpciones(int x, int y, int w) {
      int y0 = y;
      Ui.titulo("4. Qué se puede gastar", x, y, w);
      y += 15;
      y += Ui.parrafo("En este servidor cada cría gasta a los DOS padres. El plan usa cada Pokémon una sola vez y elige los que menos valen.",
         x, y, w, Config.actual.padresSePierden ? Paleta.AMBAR : Paleta.PLATA) + 4;
      Config c = Config.actual;
      Ui.Flujo fl = new Ui.Flujo(x, y, w, Ui.ALTO_CHIP, 3);
      String[] t = {"Shiny, skins y legendarios", "Cajas COMP", "Dex viva"};
      String[] ay = {"Permite gastar legendarios y especiales: shinies, skins, regionales (por defecto no se tocan).", "Permite gastar lo que hay en las cajas COMP (tus equipos).",
         "Permite gastar los de las cajas DEX (el de tu Dex viva de cada especie)."};
      for (int i = 0; i < 3; i++) {
         final int k = i;
         boolean v = i == 0 ? c.planValiosos : i == 1 ? c.planComp : c.planDex;
         int cw2 = Math.min(w, Ui.anchoChip(t[i]));
         int[] p = fl.siguiente(cw2);
         Ui.chip(p[0], p[1], cw2, Ui.ALTO_CHIP, t[i], v, true, () -> {
            if (k == 0) {
               c.planValiosos = !c.planValiosos;
            } else if (k == 1) {
               c.planComp = !c.planComp;
            } else {
               c.planDex = !c.planDex;
            }
            Config.guardar();
            sonido(CobblemonSounds.PC_CLICK);
         }, ay[i]);
      }
      y += fl.altoTotal(y) + 8;
      String calc = Planificador.calculando() ? "Calculando…" : "Calcular plan";
      Ui.boton(x, y, Math.min(w, Math.max(120, Ui.anchoBoton(calc))), 24, calc, Paleta.MORADO, planDex > 0 && !Planificador.calculando(), () -> {
         Planificador.calcular(pc, new Planificador.Pedido(planDex, Crianza.base(planDex), planStats, planNat, planOculta));
         Ui.reiniciarScroll("plan.der");
         Ui.reiniciarScroll("plan");
         sonido(CobblemonSounds.PC_GRAB);
      }, planDex > 0 ? "Lee tu PC y busca la cadena de cruces con más probabilidad de salir bien." : "Elige antes la especie (paso 1).");
      y += 24;
      y += bloquePlanesGuardados(x, y + 6, w) + 6;
      return y - y0;
   }

   // ---------------------------------------------------------------- planes guardados (29-nov-2026)

   private static boolean siguiendoFijo(Planificador.Resultado r) {
      return Seguimiento.activo() != null && Seguimiento.activo().plan != null && Seguimiento.es(r.pedido());
   }

   /** «Rehacer el plan» pedido: al llegar el cálculo, sustituye al que se sigue. */
   private static boolean rehacer;

   private static String sexoTexto(Gender g) {
      return g == Gender.FEMALE ? " · tiene que salir HEMBRA ♀" : g == Gender.MALE ? " · tiene que salir MACHO ♂" : "";
   }

   /** El plan guardado que se quiere borrar (pide un segundo clic para confirmar). */
   private static Config.PlanGuardado borrando;
   private static long borrandoDesde;

   private static String textoPlan(Config.PlanGuardado g) {
      return Guia.nombre(Crianza.base(g.dex)) + " " + Integer.bitCount(g.stats) + "×31"
         + (g.naturaleza != null ? " · " + nombreNat(g.naturaleza) : "") + (g.oculta ? " · h. oculta" : "");
   }

   private int bloquePlanesGuardados(int x, int y, int w) {
      int y0 = y;
      List<Config.PlanGuardado> planes = Config.actual.planes == null ? new ArrayList<>() : Config.actual.planes;
      boolean yaEsta = planes.stream().anyMatch(g -> g.igual(planDex, planStats, planNat, planOculta));
      String gt = yaEsta ? "Guardado" : "Guardar plan";
      Ui.boton(x, y, Math.min(w, Ui.anchoBoton(gt)), Ui.ALTO_BOTON, gt, Paleta.CABECERA, planDex > 0 && !yaEsta, () -> {
         if (Config.actual.planes == null) {
            Config.actual.planes = new ArrayList<>();
         }
         Config.actual.planes.add(0, new Config.PlanGuardado(planDex, planStats, planNat, planOculta, System.currentTimeMillis()));
         while (Config.actual.planes.size() > Config.MAX_PLANES) {
            Config.actual.planes.remove(Config.actual.planes.size() - 1);
         }
         Config.guardar();
         Motor.aviso("Plan guardado: lo tienes en «Planes guardados» para seguir otro día.", Paleta.VERDE);
         sonido(CobblemonSounds.PC_CLICK);
      }, "Guarda lo que pides (especie, IVs, naturaleza) para reanudarlo otro día. Al reanudar se recalcula con lo que tengas entonces en el PC.");
      y += Ui.ALTO_BOTON + 6;
      if (planes.isEmpty()) {
         return y - y0;
      }
      Ui.titulo("Planes guardados", x, y, w);
      com.lobosnocturnos.nucleo.Tutorial.marcar("c-guardados", x, y, w, 14);
      y += 15;
      for (Config.PlanGuardado g : new ArrayList<>(planes)) {
         int bw = 64;
         int xw = 20;
         int tw = w - bw - xw - 8;
         Config.PlanActivo seg = Seguimiento.activo();
         boolean siguiendo = seg != null && g.igual(seg.dex, seg.stats, seg.naturaleza, seg.oculta);
         int hechos = siguiendo ? seg.hechos : g.hechos;
         int total = siguiendo ? seg.total : g.total;
         String t = textoPlan(g) + (total > 0 ? " · " + hechos + "/" + total + " cruces" : "") + (siguiendo ? " · en marcha" : "");
         boolean activo = g.igual(planDex, planStats, planNat, planOculta);
         Ui.parrafo(t, x + 2, y + 6, tw, activo ? Paleta.TITULO : Paleta.CUERPO);
         Ui.boton(x + w - bw - xw - 4, y, bw, Ui.ALTO_BOTON, "Reanudar", Paleta.MORADO, !Planificador.calculando(), () -> {
            planDex = g.dex;
            planStats = g.stats;
            planNat = g.naturaleza;
            planOculta = g.oculta;
            planBusqueda = "";
            Planificador.calcular(pc, new Planificador.Pedido(g.dex, Crianza.base(g.dex), g.stats, g.naturaleza, g.oculta));
            Ui.reiniciarScroll("plan.der");
            sonido(CobblemonSounds.PC_GRAB);
         }, "Vuelve a calcular este plan con lo que tienes ahora en el PC: lo ya criado cuenta.");
         boolean confirma = borrando == g && System.currentTimeMillis() - borrandoDesde < 5000L;
         Ui.boton(x + w - xw, y, xw, Ui.ALTO_BOTON, confirma ? "¿Sí?" : "×", confirma ? Paleta.AMBAR : Paleta.CABECERA, true, () -> {
            long ahora = System.currentTimeMillis();
            if (borrando == g && ahora - borrandoDesde >= 450L && ahora - borrandoDesde < 5000L) {
               borrando = null;
               Seguimiento.borrarPlan(g);
               Motor.aviso("Plan borrado: " + textoPlan(g) + ".", Paleta.PLATA);
               sonido(CobblemonSounds.PC_CLICK);
            } else if (borrando != g || ahora - borrandoDesde >= 5000L) {
               borrando = g;
               borrandoDesde = ahora;
            }
         }, "Borrar este plan (por ejemplo, uno de prueba). Pulsa otra vez para confirmar; si lo seguías en el PC, deja de seguirse.");
         y += Ui.ALTO_BOTON + 3;
      }
      return y - y0;
   }

   /** Si el resultado dice que el objetivo ya está en el PC, el plan guardado igual se da por acabado y se borra. */
   private static Planificador.Resultado acabadoVisto;

   private static void borrarSiAcabado(Planificador.Resultado r) {
      if (r == null || r == acabadoVisto || !Seguimiento.terminado(r) || Config.actual.planes == null) {
         return;
      }
      acabadoVisto = r;
      Planificador.Pedido pd = r.pedido();
      if (Config.actual.planes.removeIf(g -> Crianza.base(g.dex) == pd.base() && g.stats == pd.stats()
         && java.util.Objects.equals(g.naturaleza, pd.naturaleza()) && g.oculta == pd.oculta())) {
         Config.guardar();
         Motor.aviso("¡Cadena completada! Ya tienes " + Guia.nombre(pd.base()) + " como pedías: plan guardado borrado.", Paleta.VERDE);
      }
   }

   private int bloquePlanResultado(int x, int y, int w) {
      int y0 = y;
      Ui.titulo("Plan de crianza", x, y, w);
      y += 15;
      Planificador.Resultado r0 = Planificador.resultado();
      // 2-dic-2026: el plan que se sigue está fijo; si se pidió «Rehacer», el cálculo nuevo pasa a ser el seguido
      if (rehacer && !Planificador.calculando() && r0 != null && Seguimiento.es(r0.pedido())) {
         rehacer = false;
         Seguimiento.reemplazar(r0, pc);
      }
      Planificador.Resultado vivo = r0 != null && Seguimiento.es(r0.pedido()) ? Seguimiento.vivo(pc) : null;
      final Planificador.Resultado r = vivo != null ? vivo : r0;
      if (!Planificador.calculando()) {
         borrarSiAcabado(r);
      }
      if (Planificador.calculando()) {
         return y - y0 + Ui.parrafo("Calculando… (puedes seguir mirando: no se congela el juego)", x, y, w, Paleta.MORADO_TX);
      }
      if (r == null) {
         return y - y0 + Ui.parrafo("Elige qué quieres criar, qué IVs a 31 y pulsa Calcular plan. Se simulan los cruces con lo que tienes en el PC, "
            + "te digo qué objeto lleva cada padre y la probabilidad de cada paso (es un intento por cruce: los padres se pierden).", x, y, w, Paleta.PLATA);
      }
      Planificador.Pedido pd = r.pedido();
      String pide = Guia.nombre(pd.base()) + " con 31 en " + Herencia.stats(pd.stats())
         + (pd.naturaleza() != null ? ", " + nombreNat(pd.naturaleza()) : "") + (pd.oculta() ? ", habilidad oculta" : "");
      y += Ui.parrafo("Para: " + pide, x, y, w, Paleta.PLATA) + 2;
      y += Ui.parrafo(r.mensaje(), x, y, w, r.completo() ? Paleta.VERDE : Paleta.AMBAR) + 2;
      // 2-dic-2026: «Reanudar» sin plan (p. ej. el único de la línea pasó a la Dex viva al aplicar el mapa): un botón lo arregla
      if (!r.completo() && !Config.actual.planDex && r.avisos().stream().anyMatch(t -> t.contains("Dex viva"))) {
         String ud = "Usar el de la Dex viva y recalcular";
         Ui.boton(x, y + 2, Math.min(w, Ui.anchoBoton(ud)), Ui.ALTO_BOTON, ud, Paleta.AMBAR, !Planificador.calculando(), () -> {
            Config.actual.planDex = true;
            Config.guardar();
            Planificador.calcular(pc, new Planificador.Pedido(pd.dexElegido(), pd.base(), pd.stats(), pd.naturaleza(), pd.oculta()));
            sonido(CobblemonSounds.PC_GRAB);
         }, "Permite gastar los de tu Dex viva («Se puede gastar» › Dex viva) y vuelve a calcular. Se puede quitar luego.");
         y += Ui.ALTO_BOTON + 6;
      }
      if (!r.pasos().isEmpty()) {
         y += Ui.parrafo("Se gastan " + r.gastados() + " Pokémon de tu PC (y las crías intermedias).", x, y, w, Paleta.AMBAR) + 2;
      }
      for (String a : r.avisos()) {
         y += Ui.parrafo(a, x, y, w, Paleta.TENUE) + 2;
      }
      y += 4;
      // 1-dic-2026: crianza en marcha (se sigue sola en el PC), caja preparada por parejas y árbol de cruces
      boolean siguiendo = Seguimiento.es(pd);
      if (siguiendo) {
         Config.PlanActivo a = Seguimiento.activo();
         String t = "En marcha: " + a.hechos + " de " + Math.max(1, a.total) + " cruces hechos";
         Ui.texto(t, x, y + 1, Paleta.VERDE);
         int bx = x + Ui.f.method_1727(t) + 8;
         int bw = Math.max(30, w - (bx - x));
         Ui.ctx.method_25294(bx, y + 3, bx + bw, y + 7, 0xFF2A2A35);
         Ui.ctx.method_25294(bx, y + 3, bx + Math.round(bw * Math.min(1F, a.hechos / (float) Math.max(1, a.total))), y + 7, Paleta.VERDE);
         Ui.zona(x, y, w, 10, null, "El plan se lee solo cada vez que abres el PC o cambia lo que hay en él: al nacer una cría y gastarse los padres, el cruce cuenta como hecho.");
         y += 14;
      }
      Ui.Flujo fl = new Ui.Flujo(x, y, w, Ui.ALTO_BOTON, 6);
      String mt = siguiendo ? "Siguiendo" : "Seguir en el PC";
      int[] p = fl.siguiente(Ui.anchoBoton(mt));
      com.lobosnocturnos.nucleo.Tutorial.marcar("c-seguir", p[0], p[1], Ui.anchoBoton(mt), Ui.ALTO_BOTON);
      Ui.boton(p[0], p[1], Ui.anchoBoton(mt), Ui.ALTO_BOTON, mt, Paleta.MORADO, Seguimiento.valido(r) && !siguiendo, () -> {
         Seguimiento.empezar(r, pc);
         Motor.aviso("Crianza en marcha: cada pareja sale en el PC de su color, con el objeto que hay que darle. Se actualiza sola.", Paleta.VERDE);
         sonido(CobblemonSounds.PC_CLICK);
      }, "Marca el plan en el PC (cada pareja de un color, con su objeto) y lo va siguiendo solo: cuando críes, cuenta el cruce como hecho.");
      if (siguiendo) {
         String rh = Planificador.calculando() && rehacer ? "Rehaciendo…" : "Rehacer plan";
         int[] q = fl.siguiente(Ui.anchoBoton(rh));
         Ui.boton(q[0], q[1], Ui.anchoBoton(rh), Ui.ALTO_BOTON, rh, Paleta.CABECERA, !Planificador.calculando(), () -> {
            rehacer = true;
            Planificador.calcular(pc, Seguimiento.pedido(Seguimiento.activo()));
            sonido(CobblemonSounds.PC_GRAB);
         }, "El plan en marcha está fijo (las crías ocupan su puesto al nacer). Si algo cambió mucho en tu PC, rehazlo con lo que hay ahora: lo ya hecho se conserva en la cuenta.");
      }
      String pc2 = "Preparar caja";
      p = fl.siguiente(Ui.anchoBoton(pc2));
      com.lobosnocturnos.nucleo.Tutorial.marcar("c-preparar", p[0], p[1], Ui.anchoBoton(pc2), Ui.ALTO_BOTON);
      Ui.boton(p[0], p[1], Ui.anchoBoton(pc2), Ui.ALTO_BOTON, pc2, Paleta.MORADO, Seguimiento.valido(r) && !r.pasos().isEmpty() && !Motor.activo, () -> {
         volver(() -> Seguimiento.prepararCaja(gui, r));
      }, "Junta en una caja libre a todos los padres del plan, ordenados por parejas (1A 1B, 2A 2B...). Antes te enseña cómo queda.");
      String qt = "Dejar de seguir";
      p = fl.siguiente(Ui.anchoBoton(qt));
      Ui.boton(p[0], p[1], Ui.anchoBoton(qt), Ui.ALTO_BOTON, qt, Paleta.CABECERA, siguiendo || !Planificador.marcas.isEmpty(), () -> {
         Seguimiento.parar();
         sonido(CobblemonSounds.PC_CLICK);
      }, "Quita los colores del PC y deja de contar los cruces de este plan.");
      String vt = verArbol ? "Ver lista" : "Ver árbol";
      p = fl.siguiente(Ui.anchoBoton(vt));
      Ui.boton(p[0], p[1], Ui.anchoBoton(vt), Ui.ALTO_BOTON, vt, Paleta.CABECERA, !r.pasos().isEmpty(), () -> {
         verArbol = !verArbol;
         sonido(CobblemonSounds.PC_CLICK);
      }, "Cambia entre el árbol de cruces y la lista paso a paso.");
      y += fl.altoTotal(y) + 8;
      if (verArbol && !r.pasos().isEmpty()) {
         y += arbol(r, x, y, w) + 6;
         if (r.completo() && r.pasos().size() > 1) {
            y += Ui.parrafo("Probabilidad total (todos los cruces bien a la primera): " + Herencia.porcentaje(r.p()) + ".", x, y, w, Paleta.TITULO);
         }
         return y - y0;
      }
      if (r.pasos().isEmpty() && r.inicio() != null) {
         y += filaProgenitor("Ya listo", r.inicio(), Herencia.Objeto.NADA, false, x, y, w);
         return y - y0;
      }
      for (Planificador.Paso ps : r.pasos()) {
         Ui.ctx.method_25294(x - 2, y, x + w, y + 13, Paleta.CABECERA);
         Ui.ctx.method_25294(x - 2, y, x + 1, y + 13, Seguimiento.color(ps.n()));
         String cab = "Cruce " + ps.n() + (ps.p() < 0.9995 ? "  ·  " + Herencia.porcentaje(ps.p()) : "");
         Ui.texto(cab, x + 2, y + 3, Paleta.TITULO);
         Ui.zona(x - 2, y, w + 2, 13, null, Config.actual.herenciaModo == 0
            ? "Con los brazaletes, la cría saca los 31 que tienen los dos padres más la stat de cada brazalete. Los padres se pierden."
               + (ps.nota().isEmpty() ? "" : " La cría " + ps.nota() + ".")
            : "Probabilidad de que la cría de este cruce salga como se necesita (31 en " + Herencia.stats(ps.objetivo())
               + (ps.nota().isEmpty() ? "" : "; " + ps.nota()) + "). Un único intento: los padres se pierden.");
         y += 16;
         y += filaProgenitor("A", ps.a(), ps.oa(), true, x, y, w);
         y += filaProgenitor("B", ps.b(), ps.ob(), true, x, y, w);
         String va = "";
         for (Planificador.Paso otro : r.pasos()) {
            if ((otro.a().cria() && otro.a().paso() == ps.n()) || (otro.b().cria() && otro.b().paso() == ps.n())) {
               va = " → se usa en el cruce " + otro.n();
            }
         }
         String hijo = "→ Cría " + ps.n() + ": " + Guia.nombre(ps.dexCria()) + " " + Integer.bitCount(ps.objetivo()) + "×31 (" + Herencia.stats(ps.objetivo()) + ")"
            + (ps.natOk() ? ", " + nombreNat(pd.naturaleza()) : "") + (pd.oculta() && ps.oculta() ? ", h. oculta (" + Config.actual.probOculta + " %)" : "")
            + sexoTexto(siguiendoFijo(r) ? Seguimiento.sexoCria(Seguimiento.activo(), ps.n()) : Seguimiento.sexoCria(r, ps.n()))
            + (va.isEmpty() ? (ps.n() == r.pasos().size() && r.completo() ? " · ¡objetivo!" : "") : va);
         y += Ui.parrafo(hijo, x + 4, y, w - 4, Paleta.VERDE) + 8;
      }
      if (r.completo() && r.pasos().size() > 1) {
         y += Ui.parrafo("Probabilidad total (todos los cruces bien a la primera): " + Herencia.porcentaje(r.p()) + ".", x, y, w, Paleta.TITULO);
      }
      return y - y0;
   }

   // ---------------------------------------------------------------- árbol de cruces (1-dic-2026)

   /** Un nodo del árbol: un cruce (paso) o un padre que ya existe (hoja), con el cruce en el que se usa. */
   private record NodoArbol(Planificador.Paso paso, Planificador.Cand hoja, int pasoPadre, List<NodoArbol> hijos) {
   }

   private static NodoArbol nodoDe(Planificador.Paso ps, Map<Integer, Planificador.Paso> porN) {
      List<NodoArbol> h = new ArrayList<>();
      for (Planificador.Cand c : List.of(ps.a(), ps.b())) {
         Planificador.Paso hijo = c.cria() ? porN.get(c.paso()) : null;
         h.add(hijo != null ? nodoDe(hijo, porN) : new NodoArbol(null, c, ps.n(), List.of()));
      }
      return new NodoArbol(ps, null, ps.n(), h);
   }

   private static int profundidad(NodoArbol n) {
      int d = 0;
      for (NodoArbol h : n.hijos()) {
         d = Math.max(d, profundidad(h) + 1);
      }
      return d;
   }

   private static String recorta(String s, int w) {
      if (w <= 0) {
         return "";
      }
      if (Ui.f.method_1727(s) <= w) {
         return s;
      }
      while (s.length() > 1 && Ui.f.method_1727(s + "…") > w) {
         s = s.substring(0, s.length() - 1);
      }
      return s + "…";
   }

   /**
    * Árbol de todos los cruces: a la izquierda los Pokémon que ya tienes, a la derecha la cría final. Cada pareja va
    * del color de su cruce (el mismo que en el PC); cada padre con su sexo y el icono del objeto que lleva. Clic en un
    * padre: vuelve al PC y lo resalta.
    */
   private int arbol(Planificador.Resultado r, int x, int y, int w) {
      Map<Integer, Planificador.Paso> porN = new HashMap<>();
      java.util.Set<Integer> usados = new java.util.HashSet<>();
      for (Planificador.Paso ps : r.pasos()) {
         porN.put(ps.n(), ps);
         for (Planificador.Cand c : List.of(ps.a(), ps.b())) {
            if (c.cria()) {
               usados.add(c.paso());
            }
         }
      }
      List<NodoArbol> raices = new ArrayList<>();
      for (Planificador.Paso ps : r.pasos()) {
         if (!usados.contains(ps.n())) {
            raices.add(nodoDe(ps, porN));
         }
      }
      int prof = 0;
      for (NodoArbol n : raices) {
         prof = Math.max(prof, profundidad(n));
      }
      int cw = Math.max(30, w / (prof + 1));
      int fila = 22;
      int[] siguiente = {0};
      int ultimo = r.pasos().get(r.pasos().size() - 1).n();
      for (NodoArbol n : raices) {
         colocar(n, x, y, cw, fila, siguiente, ultimo, r);
      }
      int alto = siguiente[0] * fila;
      Ui.texto(r.pasos().size() + (r.pasos().size() == 1 ? " cruce en total" : " cruces en total") + " · gasta " + r.gastados() + " de tu PC",
         x, y + alto + 3, Paleta.PLATA);
      return alto + 14;
   }

   /** Coloca un nodo y devuelve su centro vertical: las hojas en filas seguidas; un cruce, entre sus dos padres. */
   private int colocar(NodoArbol n, int x0, int y0, int cw, int fila, int[] siguiente, int ultimo, Planificador.Resultado r) {
      if (n.paso() == null) {
         int fy = y0 + siguiente[0]++ * fila;
         hojaArbol(n.hoja(), n.pasoPadre(), x0 + 2, fy + 2, cw - 10, fila - 4, r);
         return fy + fila / 2;
      }
      int c1 = colocar(n.hijos().get(0), x0, y0, cw, fila, siguiente, ultimo, r);
      int c2 = colocar(n.hijos().get(1), x0, y0, cw, fila, siguiente, ultimo, r);
      int cy = (c1 + c2) / 2;
      Planificador.Paso ps = n.paso();
      int color = Seguimiento.color(ps.n());
      int nx = x0 + profundidad(n) * cw + 2;
      int nw = cw - 10;
      int nh = 18;
      int mid = nx - 4;
      for (int k = 0; k < 2; k++) {
         NodoArbol h = n.hijos().get(k);
         int hc = k == 0 ? c1 : c2;
         int hx = x0 + (h.paso() == null ? 0 : profundidad(h)) * cw + cw - 8;
         Ui.ctx.method_25294(hx, hc, mid + 1, hc + 1, color);
         Ui.ctx.method_25294(mid, Math.min(hc, cy), mid + 1, Math.max(hc, cy) + 1, color);
      }
      Ui.ctx.method_25294(mid, cy, nx, cy + 1, color);
      int ny = cy - nh / 2;
      boolean fin = ps.n() == ultimo;
      Ui.ctx.method_25294(nx, ny, nx + nw, ny + nh, (color & 0x00FFFFFF) | 0x50000000);
      Ui.ctx.method_49601(nx, ny, nw, nh, fin ? Seguimiento.ORO : color);
      Ui.texto(recorta("C" + ps.n() + " · " + Integer.bitCount(ps.objetivo()) + "×31", nw - 6), nx + 3, ny + 5, Paleta.TITULO);
      Ui.zona(nx, ny, nw, nh, null, "Cruce " + ps.n() + (ps.p() < 0.9995 ? " · " + Herencia.porcentaje(ps.p()) : ""),
         "Sale: " + Guia.nombre(ps.dexCria()) + " con 31 en " + Herencia.stats(ps.objetivo()) + (ps.nota().isEmpty() ? "" : " (" + ps.nota() + ")"),
         fin ? "Es la cría que buscas." : "Su cría es padre de otro cruce.");
      return cy;
   }

   private void hojaArbol(Planificador.Cand c, int paso, int x, int y, int w, int h, Planificador.Resultado r) {
      Planificador.Paso ps = null;
      for (Planificador.Paso q : r.pasos()) {
         if (q.n() == paso) {
            ps = q;
         }
      }
      boolean esA = ps != null && c == ps.a();
      boolean ya = ps != null && !ps.a().cria() && !ps.b().cria();
      int color = Seguimiento.color(paso);
      Ui.ctx.method_25294(x, y, x + w, y + h, 0xC0181820);
      Ui.ctx.method_25294(x, y, x + 3, y + h, ya ? color : (color & 0x00FFFFFF) | 0x70000000);
      Ui.ctx.method_49601(x, y, w, h, (color & 0x00FFFFFF) | (ya ? 0xC0000000 : 0x50000000));
      Herencia.Objeto o = ps == null ? Herencia.Objeto.NADA : (esA ? ps.oa() : ps.ob());
      if (o != Herencia.Objeto.NADA && o.id != null) {
         com.lobosnocturnos.nucleo.Estilo.icono(Ui.ctx, "cobblemon:" + o.id, null, x + w - 13, y + (h - 11) / 2, 11);
      }
      int tx = x + 6;
      String sexo = c.genero() == Gender.MALE ? "♂" : c.genero() == Gender.FEMALE ? "♀" : "";
      if (!sexo.isEmpty()) {
         Ui.texto(sexo, tx, y + (h - 8) / 2, c.genero() == Gender.MALE ? 0xFF6FA8FF : 0xFFFF7FB0);
         tx += Ui.f.method_1727(sexo) + 2;
      }
      Ui.texto(recorta(c.nombre() + (c.ditto() ? " (Ditto)" : ""), x + w - 16 - tx), tx, y + (h - 8) / 2, Paleta.CUERPO);
      int[] pos = donde.get(c.id());
      String dondeTxt = pos != null ? "Caja " + (pos[0] + 1) + ", hueco " + (pos[1] + 1) + ". Clic: ir allí."
         : c.caja() < 0 ? "En tu equipo: déjalo en el PC." : "Ya no está en el PC.";
      Ui.zona(x, y, w, h, pos == null ? null : () -> volver(() -> Acciones.ir(gui, pos[0], pos[1])),
         c.nombre() + (sexo.isEmpty() ? "" : " " + sexo) + " · pareja " + paso + (esA ? "A" : "B") + (ya ? "" : " (espera a una cría)"),
         "31 en " + Herencia.stats(c.mask()) + (o != Herencia.Objeto.NADA ? " · lleva: " + o.nombre() : ""), dondeTxt);
   }

   /** Un progenitor del plan: quién es, dónde está, qué objeto lleva y sus 31; botón Ir si está en el PC. */
   private int filaProgenitor(String letra, Planificador.Cand c, Herencia.Objeto o, boolean conObjeto, int x, int y, int w) {
      int irW = 30;
      int tw = w - irW - 8;
      String l1;
      String l2;
      int[] pos = c.cria() ? null : donde.get(c.id());
      if (c.cria()) {
         l1 = letra + " · Cría del cruce " + c.paso() + " (" + Guia.nombre(c.dex()) + ")";
         l2 = "31 en " + Herencia.stats(c.mask());
      } else {
         String g = c.genero() == Gender.MALE ? " ♂" : c.genero() == Gender.FEMALE ? " ♀" : "";
         l1 = letra + " · " + c.nombre() + g + " · " + Integer.bitCount(c.mask()) + "×31: " + Herencia.stats(c.mask());
         l2 = pos != null ? "Caja " + (pos[0] + 1) + ", hueco " + (pos[1] + 1)
            : c.caja() < 0 ? "En tu equipo (puesto " + (c.hueco() + 1) + "): déjalo en el PC" : "Ya no está en el PC";
      }
      if (conObjeto) {
         l2 += " · lleva: " + o.nombre();
      }
      // 29-nov-2026: con objeto, su icono real del juego a la izquierda (pesa, brazal, lazo...)
      boolean conIcono = conObjeto && o != Herencia.Objeto.NADA && o.id != null;
      int dx = conIcono ? 18 : 0;
      tw -= dx;
      int h1 = Ui.altoParrafo(l1, tw);
      int h2 = Ui.altoParrafo(l2, tw);
      int alto = Math.max(Ui.ALTO_BOTON + 2, h1 + h2 + 2);
      if (conIcono) {
         com.lobosnocturnos.nucleo.Estilo.icono(Ui.ctx, "cobblemon:" + o.id, null, x + 2, y + (alto - 16) / 2, 16);
         Ui.zona(x + 2, y + (alto - 16) / 2, 16, 16, null, "Lleva: " + o.nombre());
      }
      Ui.parrafo(l1, x + 4 + dx, y, tw, Paleta.CUERPO);
      Ui.parrafo(l2, x + 4 + dx, y + h1, tw, o != Herencia.Objeto.NADA && conObjeto ? Paleta.AMBAR : Paleta.PLATA);
      if (pos != null) {
         Ui.boton(x + w - irW, y + (alto - Ui.ALTO_BOTON) / 2, irW, Ui.ALTO_BOTON, "Ir", Paleta.MORADO, true,
            () -> volver(() -> Acciones.ir(gui, pos[0], pos[1])), "Vuelve al PC en la caja " + (pos[0] + 1) + " y resalta su hueco.");
      }
      return alto + 3;
   }

   // ---------------------------------------------------------------- pestaña Filtros

   private void pestanaFiltros() {
      columnas("filtros", List.of(this::bloqueResumenFiltros, this::bloqueGrupos, this::bloqueIvsFiltro),
         List.of(this::bloqueNaturalezas, this::bloqueOtros));
   }

   private void tocarFiltro(Runnable r) {
      r.run();
      if (listaModo == 3) {
         filtrarLista();
      }
      sonido(CobblemonSounds.PC_CLICK);
   }

   private int bloqueResumenFiltros(int x, int y, int w) {
      int y0 = y;
      Ui.titulo("Resultado", x, y, w);
      y += 15;
      if (!Filtros.hay()) {
         y += Ui.parrafo("Sin filtros. Marca abajo lo que buscas: se combina todo (grupo Y stats Y naturaleza...). "
            + "Dentro de grupo huevo y de naturaleza basta con uno de los marcados.", x, y, w, Paleta.PLATA) + 4;
      } else {
         int[] por = Filtros.porCajaCache(pc);
         int total = 0;
         for (int n : por) {
            total += n;
         }
         y += Ui.parrafo("Cumplen " + total + " Pokémon del PC (" + Filtros.descripcion() + ").", x, y, w,
            total > 0 ? Paleta.VERDE : Paleta.AMBAR) + 4;
         if (total > 0) {
            Ui.Flujo fl = new Ui.Flujo(x, y, w, Ui.ALTO_CHIP, 3);
            for (int c = 0; c < por.length; c++) {
               if (por[c] == 0) {
                  continue;
               }
               final int caja = c;
               String t = "Caja " + (c + 1) + ": " + por[c];
               int cw2 = Ui.anchoChip(t);
               int[] p = fl.siguiente(cw2);
               Ui.chip(p[0], p[1], cw2, Ui.ALTO_CHIP, t, false, true, () -> volver(() -> Acciones.ir(gui, caja, -1)),
                  "Vuelve al PC en la caja " + (c + 1) + " con el filtro puesto.");
            }
            y += fl.altoTotal(y) + 6;
         }
      }
      Ui.Flujo fl = new Ui.Flujo(x, y, w, Ui.ALTO_BOTON, 6);
      int[] p = fl.siguiente(Ui.anchoBoton("Ver en el PC"));
      Ui.boton(p[0], p[1], Ui.anchoBoton("Ver en el PC"), Ui.ALTO_BOTON, "Ver en el PC", Paleta.MORADO, true, () -> volver(null),
         "Vuelve al PC con los filtros puestos: lo que cumple sale enmarcado en verde y el resto, oscurecido.");
      p = fl.siguiente(Ui.anchoBoton("Quitar filtros"));
      Ui.boton(p[0], p[1], Ui.anchoBoton("Quitar filtros"), Ui.ALTO_BOTON, "Quitar filtros", Paleta.CABECERA, Filtros.hay(),
         () -> tocarFiltro(Filtros::limpiar), "Quita todos los filtros.");
      y += fl.altoTotal(y);
      return y - y0;
   }

   private int bloqueGrupos(int x, int y, int w) {
      int y0 = y;
      Ui.titulo("Grupo huevo (basta uno)", x, y, w);
      y += 15;
      Ui.Flujo fl = new Ui.Flujo(x, y, w, Ui.ALTO_CHIP, 3);
      for (String g : Crianza.GRUPOS) {
         String t = Crianza.nombreGrupo(g);
         int cw2 = Ui.anchoChip(t);
         int[] p = fl.siguiente(cw2);
         Ui.chip(p[0], p[1], cw2, Ui.ALTO_CHIP, t, Filtros.grupos.contains(g), true, () -> tocarFiltro(() -> {
            if (!Filtros.grupos.remove(g)) {
               Filtros.grupos.add(g);
            }
         }), g.equals("undiscovered") ? "Desconocido: no pueden criar (legendarios, bebés...)." : "Grupo huevo " + t + ".");
      }
      y += fl.altoTotal(y);
      return y - y0;
   }

   private int bloqueIvsFiltro(int x, int y, int w) {
      int y0 = y;
      Ui.titulo("IVs a 31", x, y, w);
      y += 15;
      Ui.texto("En estas stats (todas):", x, y, Paleta.PLATA);
      y += 12;
      Ui.Flujo fl = new Ui.Flujo(x, y, w, Ui.ALTO_CHIP, 3);
      for (int i = 0; i < 6; i++) {
         final int bit = 1 << i;
         String t = Criterio.STAT_CORTO[i];
         int[] p = fl.siguiente(34);
         Ui.chip(p[0], p[1], 34, Ui.ALTO_CHIP, t, (Filtros.stats & bit) != 0, true, () -> tocarFiltro(() -> Filtros.stats ^= bit),
            Criterio.STAT_LARGO[i] + " a 31. Se pueden marcar varias: deben estar todas a 31.");
      }
      y += fl.altoTotal(y) + 6;
      Ui.texto("Cuántos a 31, al menos:", x, y, Paleta.PLATA);
      y += 12;
      fl = new Ui.Flujo(x, y, w, Ui.ALTO_CHIP, 3);
      for (int i = 1; i <= 6; i++) {
         final int n = i;
         int[] p = fl.siguiente(30);
         Ui.chip(p[0], p[1], 30, Ui.ALTO_CHIP, i + "+", Filtros.min31 == i, true,
            () -> tocarFiltro(() -> Filtros.min31 = Filtros.min31 == n ? 0 : n), "Al menos " + i + " IVs a 31 (cualquiera).");
      }
      y += fl.altoTotal(y);
      return y - y0;
   }

   private int bloqueNaturalezas(int x, int y, int w) {
      int y0 = y;
      Ui.titulo("Naturaleza (basta una)", x, y, w);
      y += 15;
      List<Nature> ns = Crianza.naturalezasOrdenadas();
      Ui.Flujo fl = new Ui.Flujo(x, y, w, Ui.ALTO_CHIP, 3);
      for (Nature n : ns) {
         String t = Crianza.naturaleza(n);
         String k = Filtros.clave(n);
         int cw2 = Ui.anchoChip(t);
         int[] p = fl.siguiente(cw2);
         Ui.chip(p[0], p[1], cw2, Ui.ALTO_CHIP, t, Filtros.naturalezas.contains(k), true, () -> tocarFiltro(() -> {
            if (!Filtros.naturalezas.remove(k)) {
               Filtros.naturalezas.add(k);
            }
         }), t + ": " + Crianza.efectoNaturaleza(n) + ".");
      }
      y += fl.altoTotal(y);
      return y - y0;
   }

   private int bloqueOtros(int x, int y, int w) {
      int y0 = y;
      Ui.titulo("Otros", x, y, w);
      y += 15;
      Ui.Flujo fl = new Ui.Flujo(x, y, w, Ui.ALTO_CHIP, 3);
      int[] p;
      String t = "Habilidad oculta";
      p = fl.siguiente(Ui.anchoChip(t));
      Ui.chip(p[0], p[1], Ui.anchoChip(t), Ui.ALTO_CHIP, t, Filtros.oculta, true, () -> tocarFiltro(() -> Filtros.oculta = !Filtros.oculta),
         "Solo los que tienen la habilidad oculta de su forma.");
      t = "Shiny";
      p = fl.siguiente(Ui.anchoChip(t));
      Ui.chip(p[0], p[1], Ui.anchoChip(t), Ui.ALTO_CHIP, t, Filtros.shiny, true, () -> tocarFiltro(() -> Filtros.shiny = !Filtros.shiny),
         "Solo los shiny.");
      Gender[] gs = {Gender.MALE, Gender.FEMALE, Gender.GENDERLESS};
      String[] gt = {"♂ Macho", "♀ Hembra", "Sin género"};
      for (int i = 0; i < 3; i++) {
         Gender g = gs[i];
         p = fl.siguiente(Ui.anchoChip(gt[i]));
         Ui.chip(p[0], p[1], Ui.anchoChip(gt[i]), Ui.ALTO_CHIP, gt[i], Filtros.genero == g, true,
            () -> tocarFiltro(() -> Filtros.genero = Filtros.genero == g ? null : g), "Solo " + gt[i].toLowerCase() + ".");
      }
      y += fl.altoTotal(y) + 8;
      Ui.titulo("En la rejilla del PC", x, y, w);
      y += 15;
      fl = new Ui.Flujo(x, y, w, Ui.ALTO_CHIP, 3);
      t = "Guía Dex";
      p = fl.siguiente(Ui.anchoChip(t));
      Ui.chip(p[0], p[1], Ui.anchoChip(t), Ui.ALTO_CHIP, t, Config.actual.guiaDex, true, () -> {
         Config.actual.guiaDex = !Config.actual.guiaDex;
         Config.guardar();
         sonido(CobblemonSounds.PC_CLICK);
      }, "En las cajas DEX: marca en rojo lo mal colocado y pinta la sombra de lo que falta.");
      t = "Insignias de IVs y oculta";
      p = fl.siguiente(Ui.anchoChip(t));
      Ui.chip(p[0], p[1], Ui.anchoChip(t), Ui.ALTO_CHIP, t, Config.actual.insignias, true, () -> {
         Config.actual.insignias = !Config.actual.insignias;
         Config.guardar();
         sonido(CobblemonSounds.PC_CLICK);
      }, "En cada hueco: el número de IVs a 31 arriba a la izquierda y un punto morado si tiene habilidad oculta.");
      y += fl.altoTotal(y);
      return y - y0;
   }

   private int bloqueExportar(int x, int y, int w) {
      int y0 = y;
      Ui.titulo("Exportar", x, y, w);
      y += 15;
      y += Ui.parrafo("Cada vez que abres o cierras el PC se guarda una copia en config/lobosnocturnos_criadores: pc.json (todo, con IVs, "
         + "habilidad oculta, grupos y movimientos huevo) y faltan.txt (lo que falta en la Dex viva). Solo en tu ordenador.", x, y, w, Paleta.PLATA) + 4;
      String t = "Exportar ahora";
      Ui.boton(x, y, Ui.anchoBoton(t), Ui.ALTO_BOTON, t, Paleta.MORADO, true, () -> {
         Exportar.pc(pc, "manual");
         Motor.aviso("Exportado en config/lobosnocturnos_criadores (pc.json y faltan.txt).", Paleta.VERDE);
         sonido(CobblemonSounds.PC_DROP);
      }, "Escribe ahora pc.json y faltan.txt.");
      y += Ui.ALTO_BOTON + 4;
      y += Ui.parrafo("Los ajustes del PC del clan y de la crianza están en Ajustes (el engranaje del dock, bajo el PC).", x, y, w, Paleta.TENUE);
      return y - y0;
   }
}
