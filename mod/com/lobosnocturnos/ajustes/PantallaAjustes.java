package com.lobosnocturnos.ajustes;

import com.lobosnocturnos.chat.AvisosHud;

import com.lobosnocturnos.chat.Presencia;
import com.lobosnocturnos.criadores.OpcionesPc;
import com.lobosnocturnos.nucleo.BotonLobos;
import com.lobosnocturnos.nucleo.Canal;
import com.lobosnocturnos.nucleo.Diagnostico;
import com.lobosnocturnos.nucleo.Estilo;
import com.lobosnocturnos.nucleo.Opcion;
import com.lobosnocturnos.nucleo.Paleta;
import com.lobosnocturnos.nucleo.Preferencias;
import com.lobosnocturnos.nucleo.Tonos;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.class_2561;
import net.minecraft.class_304;
import net.minecraft.class_310;
import net.minecraft.class_332;
import net.minecraft.class_342;
import net.minecraft.class_4185;
import net.minecraft.class_437;
import net.minecraft.class_4587;

/**
 * La única pantalla de Ajustes del mod, mínima desde 6.0.0: solo lo que vive en el juego. Cuatro categorías:
 * Avisos (avisos en pantalla con la app cerrada, 6.0.3; sonidos y qué se ve también en el chat de Minecraft),
 * PC (el PC del clan y el Centro de crianza),
 * Recolector (lo que se comparte para la wiki) y General (teclas, AFK, definición, versión). Lo visual del clan
 * se elige en la web (Perfil › Apariencia), con un acceso desde General. Se abre desde la barra del receptor,
 * desde el engranaje del dock del PC (directo a PC) y con /lobos ajustes, y al cerrarla se vuelve a la
 * pantalla desde la que se abrió. Es nativa porque tiene que abrir aunque la web no cargue.
 */
public class PantallaAjustes extends com.lobosnocturnos.nucleo.PantallaFina {
   public static final String AVISOS = "avisos", PC = "pc", RECOLECTOR = "recolector", GENERAL = "general";
   private static final String[] NOMBRES = {"Avisos", "PC", "Recolector", "General"};
   private static final String[] IDS = {AVISOS, PC, RECOLECTOR, GENERAL};
   /** Canales del servidor que lee el mod (el chat privado del clan es de la web). */
   private static final Canal[] ORDEN = {Canal.TP, Canal.SUSURRO, Canal.ALIANZA};
   /** Canales con aviso en pantalla y sonido: los del servidor y el chat privado del clan (lo pasa la web, op aviso). */
   private static final Canal[] ORDEN_AVISOS = {Canal.TP, Canal.SUSURRO, Canal.CLAN, Canal.ALIANZA};
   private static final String[] NOMBRE_CANAL = {"Susurros", "Clan (app)", "Alianza", "Teletransporte"};
   private static final int OPCION_H = 11; // alto de cada opción en el desplegable
   private static final int FILA = 21;

   private static String ultimaCat = AVISOS;

   /** Barra deslizante: se pulsa o se arrastra; al soltar se guarda (y suena, si es de volumen). */
   private record Barra(int[] r, int min, int max, int paso, IntConsumer poner, Runnable alSoltar) {
   }

   /** Desplegable: opciones por índice; si `ninguno` no es null, es la opción -1 (p. ej. "Sin sonido"). */
   private record Desplegable(int[] r, String clave, int actual, List<String> opciones, String ninguno, IntConsumer elegir) {
      int total() {
         return this.opciones.size() + (this.ninguno != null ? 1 : 0);
      }

      int primera() {
         return this.ninguno != null ? -1 : 0;
      }

      String texto(int op) {
         return op < 0 ? this.ninguno : this.opciones.get(op);
      }
   }

   private record Zona(int[] r, Runnable accion, String ayuda) {
   }

   private final class_437 padre;
   private final boolean conPc;
   private Runnable alCerrar;
   private class_4185 cerrar;
   private class_342 campoAfk;
   private int left, top, ancho, alto;
   private String cat;
   private final List<int[]> rectsCat = new ArrayList<>();
   private final List<Zona> zonas = new ArrayList<>();
   private final List<Barra> barras = new ArrayList<>();
   private final List<Desplegable> desplegables = new ArrayList<>();
   private Barra arrastrandoBarra;
   private String abierto; // clave del desplegable abierto, o null
   private int listaScroll;
   private int scroll, altoContenido, vistaY0, vistaY1;
   private String ayuda;
   private int anchoNota = 300;

   /**
    * @param padre pantalla a la que se vuelve al cerrar (null = al juego)
    * @param categoria la que se abre (null = la última)
    * @param conPc si se enseña la categoría PC (solo con el PC del clan arrancado)
    */
   public PantallaAjustes(class_437 padre, String categoria, boolean conPc) {
      super(class_2561.method_43470("Ajustes"));
      this.padre = padre;
      this.conPc = conPc;
      String c = categoria != null ? categoria : ultimaCat;
      this.cat = PC.equals(c) && !conPc ? AVISOS : c;
   }

   /** Lo que se hace al cerrar en vez de volver a `padre` (p. ej. volver al PC sin desenlazarlo). */
   public void alCerrar(Runnable r) {
      this.alCerrar = r;
   }

   @Override
   protected void montar() {
      this.ancho = Math.min(this.field_22789 - 40, 460);
      this.alto = Math.min(this.field_22790 - 50, 250);
      this.left = (this.field_22789 - this.ancho) / 2;
      this.top = (this.field_22790 - this.alto) / 2 - 6;
      this.cerrar = new BotonLobos(this.left + this.ancho - 78, this.top + this.alto + 6, 78, 18, "Cerrar", b -> this.method_25419(), false);
      this.method_37063(this.cerrar);
      String antes = this.campoAfk != null ? this.campoAfk.method_1882() : Preferencias.comandoAfk();
      this.campoAfk = new class_342(this.field_22793, 0, 0, 110, 14, class_2561.method_43470("Comando AFK"));
      this.campoAfk.method_1880(40);
      this.campoAfk.method_1852(antes);
      this.campoAfk.field_22764 = false;
      this.method_37063(this.campoAfk);
   }

   @Override
   public void method_25419() {
      guardarAfk();
      Preferencias.guardar();
      if (this.alCerrar != null) {
         this.alCerrar.run();
      } else {
         this.field_22787.method_1507(this.padre);
      }
   }

   /** Se sale por donde sea (Cerrar, Esc, la barra de la app): se guarda igual. */
   @Override
   public void method_25432() {
      guardarAfk();
      Preferencias.guardar();
      super.method_25432();
   }

   private void guardarAfk() {
      if (this.campoAfk != null) {
         String c = this.campoAfk.method_1882().trim();
         if (!c.isEmpty() && !c.equals(Preferencias.comandoAfk())) {
            Preferencias.ponerComandoAfk(c.startsWith("/") ? c.substring(1) : c);
         }
      }
   }

   private List<String> categorias() {
      List<String> l = new ArrayList<>();
      for (String id : IDS) {
         if (!PC.equals(id) || this.conPc) {
            l.add(id);
         }
      }
      return l;
   }

   private static String nombreCat(String id) {
      for (int i = 0; i < IDS.length; i++) {
         if (IDS[i].equals(id)) {
            return NOMBRES[i];
         }
      }
      return id;
   }

   // ---------------------------------------------------------------- pintar

   @Override
   protected void pintar(class_332 ctx, int mx, int my, float delta) {
      this.method_25420(ctx, mx, my, delta);
      this.ayuda = null;
      int x0 = this.left, y0 = this.top, x1 = this.left + this.ancho, y1 = this.top + this.alto;
      Estilo.ventana(ctx, x0 - 1, y0 - 1, x1 + 1, y1 + 1, 25);
      Estilo.icono(ctx, "minecraft:comparator", null, x0 + 7, y0 + 6, 12);
      ctx.method_51433(this.field_22793, "Ajustes", x0 + 24, y0 + 8, Paleta.TITULO, false);
      String marca = "Lobos Nocturnos " + Presencia.version();
      ctx.method_51433(this.field_22793, marca, x1 - 8 - this.field_22793.method_1727(marca), y0 + 8, Paleta.TENUE, false);

      // con un desplegable abierto, lo de debajo no reacciona al ratón
      int hx = this.abierto != null ? -1000 : mx, hy = this.abierto != null ? -1000 : my;

      int cuerpoY = y0 + 25, latX = x0 + 84;
      ctx.method_25294(x0 + 2, cuerpoY, latX, y1 - 2, Paleta.FONDO_2);
      ctx.method_25294(latX, cuerpoY, latX + 1, y1 - 2, Paleta.BORDE);
      this.rectsCat.clear();
      int cy = cuerpoY + 6;
      for (String id : categorias()) {
         boolean sel = id.equals(this.cat);
         boolean hov = hx >= x0 + 2 && hx <= latX && hy >= cy && hy <= cy + 18;
         if (sel) {
            ctx.method_25294(x0 + 2, cy, latX, cy + 18, Paleta.SELECCION);
            ctx.method_25294(x0 + 3, cy + 3, x0 + 5, cy + 15, Paleta.MORADO);
         } else if (hov) {
            ctx.method_25294(x0 + 2, cy, latX, cy + 18, Paleta.BORDE_CLARO);
         }
         ctx.method_51433(this.field_22793, nombreCat(id), x0 + 12, cy + 5, sel ? Paleta.TITULO : Paleta.TENUE, false);
         this.rectsCat.add(new int[]{x0 + 2, cy, latX, cy + 18});
         cy += 20;
      }

      this.zonas.clear();
      this.barras.clear();
      this.desplegables.clear();
      this.campoAfk.field_22764 = false;
      int fx0 = latX + 1, fx1 = x1 - 6;
      this.vistaY0 = cuerpoY + 2;
      this.vistaY1 = y1 - 3;
      this.anchoNota = fx1 - fx0 - 14;
      int fy = cuerpoY + 6 - this.scroll;
      com.lobosnocturnos.nucleo.PantallaFina.recortar(ctx, fx0, this.vistaY0, x1 - 1, this.vistaY1);
      try {
         int inicio = fy;
         switch (this.cat) {
            case PC -> fy = pintarOpciones(ctx, hx, hy, fx0, fx1, fy, OpcionesPc.lista());
            case RECOLECTOR -> fy = pintarRecolector(ctx, hx, hy, fx0, fx1, fy);
            case GENERAL -> fy = pintarGeneral(ctx, hx, hy, fx0, fx1, fy);
            default -> fy = pintarAvisos(ctx, hx, hy, fx0, fx1, fy);
         }
         this.altoContenido = fy - inicio + 6;
      } finally {
         ctx.method_44380();
      }
      int vista = this.vistaY1 - this.vistaY0;
      int max = Math.max(0, this.altoContenido - vista);
      if (this.scroll > max) {
         this.scroll = max;
      }
      Estilo.scroll(ctx, x1 - 5, this.vistaY0, vista, this.altoContenido, this.scroll);

      this.cerrar.method_25394(ctx, hx, hy, delta);
      if (this.campoAfk.field_22764) {
         this.campoAfk.method_25394(ctx, hx, hy, delta);
      }
      String firma = "Lobos Nocturnos · __Rosado__";
      if (x0 + this.field_22793.method_1727(firma) < this.cerrar.method_46426() - 4) { // en pantallas estrechas pisaría Cerrar
         ctx.method_51433(this.field_22793, firma, x0, y1 + 11, Paleta.APAGADO, false);
      }
      listaAbierta(ctx, mx, my);
      if (this.ayuda != null && this.abierto == null) {
         Estilo.tooltip(ctx, partir(this.ayuda, 220), mx, my);
      }
   }

   private boolean visible(int y, int h) {
      return y + h > this.vistaY0 && y < this.vistaY1;
   }

   private int pintarAvisos(class_332 ctx, int hx, int hy, int fx0, int fx1, int fy) {
      fy = titulo(ctx, fx0, fx1, fy, "Avisos en pantalla");
      for (Canal c : ORDEN_AVISOS) {
         boolean on = Preferencias.avisoPanel(c);
         fy = fila(ctx, hx, hy, fx0, fx1, fy, canalNombre(c), on ? "Sí" : "No", on, () -> Preferencias.alternarAvisoPanel(c),
            c == Canal.TP ? "Quién te pide TP, con la cuenta atrás y las teclas «Aceptar aviso» y «Rechazar aviso» (Controles)." : null);
      }
      for (String cat : AvisosHud.categorias()) { // 6.0.4: las categorías nuevas de las reglas del clan (raids…)
         if (Preferencias.canalDe(cat) == null) {
            boolean def = AvisosHud.panelDeSerie(cat);
            boolean on = Preferencias.avisoPanel(cat, def);
            fy = fila(ctx, hx, hy, fx0, fx1, fy, AvisosHud.nombre(cat), on ? "Sí" : "No", on, () -> Preferencias.alternarAvisoPanel(cat, def),
               "Llega con las reglas del clan. Si trae cuenta atrás, responden las teclas «Aceptar aviso» y «Rechazar aviso» (Controles).");
         }
      }
      boolean pr = Preferencias.avisoPremios();
      fy = fila(ctx, hx, hy, fx0, fx1, fy, "Premios, logros y respuestas de TP", pr ? "Sí" : "No", pr, Preferencias::alternarAvisoPremios,
         "Avisos cortos: premios y logros del clan, «X aceptó tu TP», «no acepta TP», susurros que no salieron.");
      fy = filaBarra(ctx, hx, hy, fx0, fx1, fy, "Tamaño", Preferencias.pctAviso(), Preferencias.RANGO_AVISO[0], Preferencias.RANGO_AVISO[1], 10,
         Preferencias::ponerPctAviso, null);
      fy = numero(ctx, hx, hy, fx0, fx1, fy, new Opcion.Numero("Segundos a la vista", "Lo que tarda un aviso en plegarse a su contador.",
         Preferencias::segundosAviso, 3, 15, 1, v -> {
            Preferencias.ponerSegundosAviso(v);
            Preferencias.guardar();
         }));
      boolean sf = Preferencias.avisoSinFundido();
      fy = fila(ctx, hx, hy, fx0, fx1, fy, "Sin animaciones", sf ? "Sí" : "No", sf, Preferencias::alternarAvisoSinFundido,
         "Los avisos aparecen y se pliegan de golpe, sin fundidos.");
      boolean na = Preferencias.narrarAvisos();
      fy = fila(ctx, hx, hy, fx0, fx1, fy, "Leer avisos con el narrador", na ? "Sí" : "No", na, Preferencias::alternarNarrarAvisos,
         "Con el narrador de Minecraft encendido (Ctrl+B), lee cada aviso: «Susurro de X: …».");
      fy = boton(ctx, hx, hy, fx0, fx1, fy, "Sitio de cada aviso", "Colocar", "Arrastra cada aviso donde lo quieras ver.", () ->
         this.field_22787.method_1507(new ColocarAvisos(this)));
      fy = boton(ctx, hx, hy, fx0, fx1, fy, "Volver al sitio de serie", "Restablecer", "Todos arriba a la derecha.", Preferencias::reiniciarPos);
      fy += nota(ctx, fx0, fy, "Salen con la app cerrada y sin pantallas abiertas; nunca con F1. Se dan por leídos al verlos en la app.") + 4;

      fy = titulo(ctx, fx0, fx1, fy, "Sonidos");
      fy = filaBarra(ctx, hx, hy, fx0, fx1, fy, "Volumen general", Preferencias.volumen(), 0, 100, 5, Preferencias::ponerVolumen,
         () -> Tonos.sonar(Preferencias.sonidoPuntos() ? Preferencias.tonoPuntos() : 0, 100));
      for (Canal c : ORDEN_AVISOS) {
         fy = filaSonido(ctx, hx, hy, fx0, fx1, fy, canalNombre(c), "c" + c.indice,
            Preferencias.sonido(c) ? Preferencias.tono(c) : -1, t -> Preferencias.ponerTono(c, t),
            Preferencias.volumen(c), v -> Preferencias.ponerVolumen(c, v),
            () -> {
               if (Preferencias.sonido(c)) {
                  Tonos.sonar(Preferencias.tono(c), Preferencias.volumen(c));
               }
            });
      }
      for (String cat : AvisosHud.categorias()) {
         if (Preferencias.canalDe(cat) == null) {
            com.lobosnocturnos.reglas.Documento.Categoria dc = com.lobosnocturnos.reglas.Reglas.categorias().get(cat);
            boolean def = dc != null && dc.sonido != null;
            boolean on = Preferencias.sonido(cat, def);
            fy = fila(ctx, hx, hy, fx0, fx1, fy, "Sonido · " + AvisosHud.nombre(cat), on ? "Sí" : "No", on,
               () -> Preferencias.alternarSonido(cat, def), null);
         }
      }
      fy = filaSonido(ctx, hx, hy, fx0, fx1, fy, "Puntos del clan", "puntos",
         Preferencias.sonidoPuntos() ? Preferencias.tonoPuntos() : -1, Preferencias::ponerTonoPuntos,
         Preferencias.volumenPuntos(), Preferencias::ponerVolumenPuntos,
         () -> {
            if (Preferencias.sonidoPuntos()) {
               Tonos.sonar(Preferencias.tonoPuntos(), Preferencias.volumenPuntos());
            }
         });
      fy += nota(ctx, fx0, fy, "Suenan si no estás viendo ese canal en la web. Al elegir un sonido o soltar la barra, suena para oírlo.") + 4;

      fy = titulo(ctx, fx0, fx1, fy, "Mostrar también en el chat de Minecraft");
      for (Canal c : ORDEN) {
         boolean vis = !Preferencias.ocultar(c);
         fy = fila(ctx, hx, hy, fx0, fx1, fy, canalNombre(c), vis ? "Visible" : "Oculto", vis, () -> Preferencias.alternarOcultar(c), null);
      }
      for (String cat : AvisosHud.categorias()) {
         com.lobosnocturnos.reglas.Documento.Categoria dc = com.lobosnocturnos.reglas.Reglas.categorias().get(cat);
         if (Preferencias.canalDe(cat) == null && dc != null && !Boolean.FALSE.equals(dc.ocultable)) {
            boolean vis = !Preferencias.ocultar(cat);
            fy = fila(ctx, hx, hy, fx0, fx1, fy, AvisosHud.nombre(cat), vis ? "Visible" : "Oculto", vis, () -> Preferencias.alternarOcultar(cat),
               "Oculto: se quita del chat de Minecraft solo si el aviso sale en pantalla o en la web.");
         }
      }
      fy += nota(ctx, fx0, fy, "Oculto solo se quita del chat de Minecraft mientras la web del clan lo está enseñando; si la web no está, se ve igual.") + 4;
      return fy;
   }

   private int pintarRecolector(class_332 ctx, int hx, int hy, int fx0, int fx1, int fy) {
      fy = titulo(ctx, fx0, fx1, fy, "Wiki del clan");
      // apagado de serie; encenderlo abre el aviso nativo que enumera cada dato (el mismo texto que usa el código que envía)
      boolean av = com.lobosnocturnos.chat.Avistamientos.consentidos();
      fy = fila(ctx, hx, hy, fx0, fx1, fy, "Compartir salvajes vistos", av ? "Sí" : "No", av, () -> {
         if (com.lobosnocturnos.chat.Avistamientos.consentidos()) {
            Preferencias.consentirAvistamientos(0);
         } else {
            this.field_22787.method_1507(new PantallaAvistamientos(this));
         }
      }, com.lobosnocturnos.chat.Avistamientos.RESUMEN);
      fy += nota(ctx, fx0, fy, com.lobosnocturnos.chat.Avistamientos.RESUMEN + " Al encenderlo se enseña la lista completa.") + 4;
      boolean rec = Preferencias.recolector();
      fy = fila(ctx, hx, hy, fx0, fx1, fy, "Recolector ampliado", rec ? "Sí" : "No", rec, Preferencias::alternarRecolector,
         "Aparte: paradas y NPC con nombre del servidor, con las coordenadas de la parada o del NPC (no las tuyas), solo en las zonas públicas que fija el clan (nunca el mundo de bases).");
      return fy;
   }

   private int pintarGeneral(class_332 ctx, int hx, int hy, int fx0, int fx1, int fy) {
      // 6.1.0: política de privacidad (leerla, ranking, retirar el consentimiento, pedir el borrado), en pantalla nativa
      fy = titulo(ctx, fx0, fx1, fy, "Privacidad");
      boolean priv = com.lobosnocturnos.nucleo.Privacidad.aceptada();
      fy = boton(ctx, hx, hy, fx0, fx1, fy, "Política de privacidad", priv ? "Aceptada · gestionar" : "Sin aceptar · ver",
         "Qué datos envía el mod y para qué, el ranking, retirar el consentimiento y pedir el borrado de tus datos.",
         () -> this.field_22787.method_1507(new com.lobosnocturnos.app.PantallaPrivacidad(this, null)));
      fy += nota(ctx, fx0, fy, priv
         ? "Incluye aparecer en el ranking del clan. El mod solo envía datos en Diosesmon."
         : "Sin aceptarla el mod no envía nada y la app del clan no se abre.") + 4;

      fy = titulo(ctx, fx0, fx1, fy, "Teclas");
      for (String a : atajos()) {
         fy += nota(ctx, fx0, fy, a) + 1;
      }
      fy += nota(ctx, fx0, fy, "Se cambian en Opciones › Controles › Lobos Nocturnos.") + 4;

      fy = titulo(ctx, fx0, fx1, fy, "AFK");
      if (visible(fy, FILA)) {
         ctx.method_51433(this.field_22793, "Comando AFK", fx0 + 10, fy + 6, Paleta.CUERPO, false);
         this.campoAfk.method_46421(Math.max(fx0 + 100, fx1 - 8 - 110));
         this.campoAfk.method_46419(fy + 3);
         this.campoAfk.field_22764 = fy + 3 >= this.vistaY0 && fy + 17 <= this.vistaY1;
      }
      fy += FILA;
      fy += nota(ctx, fx0, fy, "Comando del servidor para ponerte AFK, sin la barra. Se guarda al cerrar Ajustes.") + 4;

      fy = titulo(ctx, fx0, fx1, fy, "Aspecto");
      fy = boton(ctx, hx, hy, fx0, fx1, fy, "Tema y colores del clan", "Perfil › Apariencia",
         "Se eligen en la web del clan, en tu perfil.", () -> {
            this.method_25419();
            com.lobosnocturnos.app.PantallaApp.abrir("#/perfil/apariencia");
         });
      int[] tams = Preferencias.TAMANOS_APP;
      int tamSel = 0;
      for (int i = 0; i < tams.length; i++) {
         if (tams[i] == Preferencias.tamApp()) {
            tamSel = i;
         }
      }
      int zAuto = (int) Math.round(com.lobosnocturnos.app.Navegador.zoomDeseado() * 100);
      fy = filaDesplegable(ctx, hx, hy, fx0, fx1, fy, "Tamaño de la app", "tamapp", tamSel,
         List.of("Auto (" + (Preferencias.tamApp() == 0 ? zAuto + " %" : "según la interfaz") + ")", "100 %", "125 %", "150 %", "175 %", "200 %"),
         null, i -> Preferencias.ponerTamApp(tams[Math.max(0, Math.min(tams.length - 1, i))]));
      fy += nota(ctx, fx0, fy, "Zoom de la web del clan dentro del juego. Auto la iguala a la escala de interfaz de Minecraft.") + 4;
      fy = filaDesplegable(ctx, hx, hy, fx0, fx1, fy, "Definición", "escala", Preferencias.escalaInterfaz(),
         List.of("Auto (fina)", "x1 (muy fina)", "x2", "x3", "x4"), null, i -> {
            Preferencias.ponerEscalaInterfaz(i);
            Preferencias.guardar();
            this.field_22787.execute(() -> this.method_25423(this.field_22787, this.field_22787.method_22683().method_4486(),
               this.field_22787.method_22683().method_4502()));
         });
      fy += nota(ctx, fx0, fy, "Definición: píxeles reales por unidad en las pantallas de Lobos Nocturnos (receptor, PC y Ajustes); más alto = más grande.") + 4;

      fy = titulo(ctx, fx0, fx1, fy, "Versión y diagnóstico");
      fy += nota(ctx, fx0, fy, "Lobos Nocturnos " + Presencia.version()) + 1;
      for (String l : Diagnostico.lineas()) {
         fy += nota(ctx, fx0, fy, l) + 1;
      }
      // 2-dic-2026 (beta): un clic copia versión, pantalla y últimos errores del mod para pegárselo a __Rosado__
      fy = boton(ctx, hx, hy, fx0, fx1, fy + 2, "¿Algo falla?", System.currentTimeMillis() < this.copiadoHasta ? "¡Copiado!" : "Copiar informe",
         "Copia la versión, tu pantalla y los últimos errores del mod. Pégalo junto a lo que pasó y, si puedes, una captura.", () -> {
            this.field_22787.field_1774.method_1455(Diagnostico.informe());
            this.copiadoHasta = System.currentTimeMillis() + 2500L;
         });
      return fy + 4;
   }

   /** Las teclas del mod leídas de Controles (lo que el jugador tenga puesto de verdad). */
   /** Hasta cuándo el botón dice «¡Copiado!». */
   private long copiadoHasta;

   private List<String> atajos() {
      List<String> l = new ArrayList<>();
      for (class_304 k : this.field_22787.field_1690.field_1839) {
         if ("key.categories.lobosnocturnos".equals(k.method_1423())) {
            l.add((k.method_1415() ? "Sin asignar" : k.method_16007().getString()) + ": " + class_2561.method_43471(k.method_1431()).getString());
         }
      }
      l.add("/lobos: abrir · /lobos <sección> · /lobos perfil [nick] · /lobos ajustes · /lobos rendimiento");
      return l;
   }

   /** Filas que describe otra parte del mod (la categoría PC). */
   private int pintarOpciones(class_332 ctx, int hx, int hy, int fx0, int fx1, int fy, List<Opcion> ops) {
      int n = 0;
      for (Opcion o : ops) {
         if (o instanceof Opcion.Titulo t) {
            fy = titulo(ctx, fx0, fx1, fy, t.texto());
         } else if (o instanceof Opcion.Nota t) {
            fy += nota(ctx, fx0, fy, t.texto()) + 4;
         } else if (o instanceof Opcion.Interruptor t) {
            boolean on = t.valor().getAsBoolean();
            fy = fila(ctx, hx, hy, fx0, fx1, fy, t.nombre(), on ? "Sí" : "No", on, t.cambiar(), t.ayuda());
         } else if (o instanceof Opcion.Numero t) {
            fy = numero(ctx, hx, hy, fx0, fx1, fy, t);
         } else if (o instanceof Opcion.Eleccion t) {
            fy = filaDesplegable(ctx, hx, hy, fx0, fx1, fy, t.nombre(), "op" + n, t.valor().getAsInt(), t.opciones(), null, t.elegir());
         } else if (o instanceof Opcion.Boton t) {
            fy = boton(ctx, hx, hy, fx0, fx1, fy, t.nombre(), t.texto(), t.ayuda(), t.cierra() ? () -> {
               this.method_25419();
               t.accion().run();
            } : t.accion());
         }
         n++;
      }
      return fy;
   }

   // ---------------------------------------------------------------- filas

   private int titulo(class_332 ctx, int x0, int x1, int y, String t) {
      if (visible(y, 16)) {
         ctx.method_51433(this.field_22793, t, x0 + 8, y + 6, Paleta.MORADO_TX, false);
         Estilo.separador(ctx, x0 + 8, x1 - 4, y + 16);
      }
      return y + 20;
   }

   private void zona(int[] r, Runnable acc, String ayuda, int hx, int hy) {
      if (r[3] <= this.vistaY0 || r[1] >= this.vistaY1) {
         return;
      }
      int[] v = {r[0], Math.max(r[1], this.vistaY0), r[2], Math.min(r[3], this.vistaY1)};
      this.zonas.add(new Zona(v, acc, ayuda));
      if (ayuda != null && dentro(hx, hy, v)) {
         this.ayuda = ayuda;
      }
   }

   private int fila(class_332 ctx, int mx, int my, int x0, int x1, int y, String etiq, String valor, boolean on, Runnable acc, String ayuda) {
      int h = FILA;
      if (visible(y, h)) {
         boolean hov = mx >= x0 && mx <= x1 && my >= y && my <= y + h - 2 && my >= this.vistaY0 && my < this.vistaY1;
         if (hov) {
            ctx.method_25294(x0, y, x1, y + h - 2, Paleta.BORDE_CLARO);
            ctx.method_25294(x0, y, x0 + 2, y + h - 2, Paleta.MORADO);
         }
         int vw = this.field_22793.method_1727(valor);
         etiq = recortar(etiq, Math.max(0, x1 - 8 - vw - 6 - (x0 + 10)));
         ctx.method_51433(this.field_22793, etiq, x0 + 10, y + 6, Paleta.CUERPO, false);
         ctx.method_51433(this.field_22793, valor, x1 - 8 - vw, y + 6, on ? Paleta.MORADO_TX : Paleta.APAGADO, false);
         zona(new int[]{x0, y, x1, y + h - 2}, acc, ayuda, mx, my);
      }
      return y + h;
   }

   private int boton(class_332 ctx, int mx, int my, int x0, int x1, int y, String etiq, String texto, String ayuda, Runnable acc) {
      if (visible(y, FILA)) {
         int bw = Math.max(54, this.field_22793.method_1727(texto) + 14);
         int bx = x1 - 8 - bw;
         ctx.method_51433(this.field_22793, recortar(etiq, Math.max(0, bx - 6 - (x0 + 10))), x0 + 10, y + 6, Paleta.CUERPO, false);
         boolean hov = mx >= bx && mx <= bx + bw && my >= y + 2 && my <= y + 17 && my >= this.vistaY0 && my < this.vistaY1;
         Estilo.boton(ctx, bx, y + 2, bw, 15, texto, Estilo.Tipo.NORMAL, hov, true);
         zona(new int[]{bx, y + 2, bx + bw, y + 17}, acc, ayuda, mx, my);
      }
      return y + FILA;
   }

   private int numero(class_332 ctx, int mx, int my, int x0, int x1, int y, Opcion.Numero n) {
      if (visible(y, FILA)) {
         int v = n.valor().getAsInt();
         int bx = x1 - 8 - (16 + 3 + 34 + 3 + 16);
         ctx.method_51433(this.field_22793, recortar(n.nombre(), Math.max(0, bx - 6 - (x0 + 10))), x0 + 10, y + 6, Paleta.CUERPO, false);
         boolean menos = v > n.min(), mas = v < n.max();
         boolean h1 = mx >= bx && mx <= bx + 16 && my >= y + 2 && my <= y + 17;
         boolean h2 = mx >= bx + 56 && mx <= bx + 72 && my >= y + 2 && my <= y + 17;
         Estilo.boton(ctx, bx, y + 2, 16, 15, "-", Estilo.Tipo.NORMAL, h1, menos);
         String t = String.valueOf(v);
         ctx.method_51433(this.field_22793, t, bx + 19 + (34 - this.field_22793.method_1727(t)) / 2, y + 6, Paleta.MORADO_TX, false);
         Estilo.boton(ctx, bx + 56, y + 2, 16, 15, "+", Estilo.Tipo.NORMAL, h2, mas);
         if (menos) {
            zona(new int[]{bx, y + 2, bx + 16, y + 17}, () -> n.poner().accept(Math.max(n.min(), v - n.paso())), n.ayuda(), mx, my);
         }
         if (mas) {
            zona(new int[]{bx + 56, y + 2, bx + 72, y + 17}, () -> n.poner().accept(Math.min(n.max(), v + n.paso())), n.ayuda(), mx, my);
         }
         zona(new int[]{x0, y, bx - 2, y + FILA - 2}, null, n.ayuda(), mx, my);
      }
      return y + FILA;
   }

   private int filaDesplegable(class_332 ctx, int mx, int my, int x0, int x1, int y, String etiq, String clave, int actual,
         List<String> opciones, String ninguno, IntConsumer elegir) {
      if (visible(y, FILA)) {
         ctx.method_51433(this.field_22793, etiq, x0 + 10, y + 6, Paleta.CUERPO, false);
         int dx1 = x1 - 8, dx0 = Math.max(x0 + 20 + this.field_22793.method_1727(etiq), dx1 - 160);
         desplegable(ctx, mx, my, dx0, dx1, y, clave, actual, opciones, ninguno, elegir);
      }
      return y + FILA;
   }

   /** Fila con etiqueta a la izquierda y barra + porcentaje a la derecha. */
   private int filaBarra(class_332 ctx, int mx, int my, int x0, int x1, int y, String etiq, int valor, int min, int max,
         int paso, IntConsumer poner, Runnable alSoltar) {
      if (visible(y, FILA)) {
         int bx1 = x1 - 14 - this.field_22793.method_1727("200%");
         int bx0 = Math.max(x0 + 20 + this.field_22793.method_1727(etiq), bx1 - 150);
         if (bx1 - bx0 < 30) { // panel estrecho: la barra conserva un mínimo y la etiqueta se recorta
            bx0 = bx1 - 30;
            etiq = recortar(etiq, Math.max(0, bx0 - 6 - (x0 + 10)));
         }
         ctx.method_51433(this.field_22793, etiq, x0 + 10, y + 6, Paleta.CUERPO, false);
         barra(ctx, mx, my, bx0, bx1, x1, y, valor, min, max, paso, poner, alSoltar);
      }
      return y + FILA;
   }

   /** Fila de un aviso en Sonidos: etiqueta, desplegable del sonido y barra de su volumen. */
   private int filaSonido(class_332 ctx, int mx, int my, int x0, int x1, int y, String etiq, String clave, int tono,
         IntConsumer elegir, int vol, IntConsumer ponerVol, Runnable alSoltar) {
      if (visible(y, FILA)) {
         ctx.method_51433(this.field_22793, recortar(etiq, 80), x0 + 10, y + 6, Paleta.CUERPO, false);
         int bx1 = x1 - 14 - this.field_22793.method_1727("100%");
         // el desplegable cede sitio a la barra de volumen hasta un mínimo de 60 px
         int dx0 = x0 + 92, dx1 = Math.max(dx0 + 60, Math.min(Math.min(dx0 + 104, x1 - 8), bx1 - 40));
         desplegable(ctx, mx, my, dx0, dx1, y, clave, tono, NOMBRES_TONOS, "Sin sonido", elegir);
         if (bx1 - (dx1 + 10) >= 30) { // sin sitio (pantalla estrecha) queda solo el desplegable
            barra(ctx, mx, my, dx1 + 10, bx1, x1, y, vol, 0, 100, 5, ponerVol, alSoltar);
         }
      }
      return y + FILA;
   }

   private static final List<String> NOMBRES_TONOS = new ArrayList<>();

   static {
      for (int i = 0; i < Tonos.cuantos(); i++) {
         NOMBRES_TONOS.add(Tonos.nombre(i));
      }
   }

   /** Botón de un desplegable; la lista se pinta al final, por encima de todo (listaAbierta). */
   private void desplegable(class_332 ctx, int mx, int my, int dx0, int dx1, int y, String clave, int actual,
         List<String> opciones, String ninguno, IntConsumer elegir) {
      int[] r = {dx0, y + 2, dx1, y + 17};
      Desplegable d = new Desplegable(r, clave, actual, opciones, ninguno, elegir);
      boolean hov = dentro(mx, my, r) || clave.equals(this.abierto);
      Estilo.caja(ctx, r[0], r[1], r[2], r[3], Paleta.SUPERFICIE, hov ? Paleta.MORADO : Paleta.BORDE);
      ctx.method_51433(this.field_22793, recortar(d.texto(actual), dx1 - dx0 - 16), dx0 + 4, y + 6,
         actual < 0 ? Paleta.APAGADO : Paleta.MORADO_TX, false);
      ctx.method_51433(this.field_22793, "▾", dx1 - 9, y + 6, Paleta.TENUE, false);
      if (r[1] >= this.vistaY0 && r[3] <= this.vistaY1) {
         this.desplegables.add(d);
      }
   }

   private void barra(class_332 ctx, int mx, int my, int bx0, int bx1, int x1, int y, int valor, int min, int max,
         int paso, IntConsumer poner, Runnable alSoltar) {
      bx0 = Math.min(bx0, bx1 - 30); // con la ventana estrecha la barra se acorta, nunca se invierte
      int h = FILA, by = y + 9;
      int[] r = {bx0, y, bx1, y + h - 2};
      Barra b = new Barra(r, min, max, paso, poner, alSoltar);
      boolean activa = this.arrastrandoBarra != null && java.util.Arrays.equals(this.arrastrandoBarra.r(), r);
      boolean hov = mx >= bx0 - 3 && mx <= bx1 + 3 && my >= y && my <= y + h - 2;
      ctx.method_25294(bx0, by, bx1, by + 3, Paleta.BORDE_CLARO);
      int lleno = bx0 + Math.round((bx1 - bx0) * (valor - min) / (float) Math.max(1, max - min));
      ctx.method_25294(bx0, by, lleno, by + 3, Paleta.MORADO);
      ctx.method_25294(lleno - 2, by - 3, lleno + 2, by + 6, hov || activa ? Paleta.TITULO : Paleta.MORADO_TX);
      String pct = valor + "%";
      ctx.method_51433(this.field_22793, pct, x1 - 8 - this.field_22793.method_1727(pct), y + 6, Paleta.MORADO_TX, false);
      if (r[1] >= this.vistaY0 && r[3] <= this.vistaY1) {
         this.barras.add(activa ? this.arrastrandoBarra : b);
      }
   }

   private static void moverBarra(Barra b, double mx) {
      int[] r = b.r();
      double f = Math.max(0, Math.min(1, (mx - r[0]) / (double) Math.max(1, r[2] - r[0])));
      int v = b.min() + (int) Math.round(f * (b.max() - b.min()) / b.paso()) * b.paso();
      b.poner().accept(Math.min(b.max(), v));
   }

   // ---------------------------------------------------------------- desplegable abierto

   private Desplegable desplegableAbierto() {
      for (Desplegable d : this.desplegables) {
         if (d.clave().equals(this.abierto)) {
            return d;
         }
      }
      return null;
   }

   private int opcionesVisibles(Desplegable d) {
      return Math.max(1, Math.min(d.total(), (this.field_22790 - 8) / OPCION_H));
   }

   /** x0,y0,x1,y1 de la lista: debajo del botón si cabe, si no encima, y siempre dentro de la pantalla. */
   private int[] geomLista(Desplegable d) {
      int h = opcionesVisibles(d) * OPCION_H + 2;
      int y0 = d.r()[3] + 1;
      if (y0 + h > this.field_22790 - 2) {
         y0 = Math.max(2, d.r()[1] - 1 - h);
      }
      return new int[]{d.r()[0], y0, d.r()[2], y0 + h};
   }

   /** Opción bajo el ratón (-1 = la de "ninguno", si la hay), o MIN_VALUE si ninguna. */
   private int opcionEn(Desplegable d, int[] g, double mx, double my) {
      if (!dentro(mx, my, g)) {
         return Integer.MIN_VALUE;
      }
      int k = (int) ((my - g[1] - 1) / OPCION_H);
      if (k < 0 || k >= opcionesVisibles(d)) {
         return Integer.MIN_VALUE; // el borde de abajo no elige una opción que no se ve
      }
      int fila = k + this.listaScroll;
      return fila < d.total() ? fila + d.primera() : Integer.MIN_VALUE;
   }

   private void listaAbierta(class_332 ctx, int mx, int my) {
      Desplegable d = desplegableAbierto();
      if (d == null) {
         return;
      }
      int[] g = geomLista(d);
      class_4587 mat = ctx.method_51448();
      mat.method_22903();
      mat.method_46416(0, 0, 300);
      Estilo.caja(ctx, g[0] - 1, g[1] - 1, g[2] + 1, g[3] + 1, Paleta.FLOTANTE | 0xF8000000, Paleta.MORADO);
      int sobre = opcionEn(d, g, mx, my);
      int n = opcionesVisibles(d);
      for (int k = 0; k < n; k++) {
         int op = k + this.listaScroll + d.primera();
         if (op >= d.opciones().size()) {
            break;
         }
         int oy = g[1] + 1 + k * OPCION_H;
         if (op == sobre) {
            ctx.method_25294(g[0] + 1, oy, g[2] - 1, oy + OPCION_H, Paleta.SUP_ACENTO);
         } else if (op == d.actual()) {
            ctx.method_25294(g[0] + 1, oy, g[2] - 1, oy + OPCION_H, Paleta.SUP_ACENTO_SUAVE);
         }
         String t = d.texto(op);
         ctx.method_51433(this.field_22793, recortar(t, g[2] - g[0] - 8), g[0] + 4, oy + 2,
            op == d.actual() ? Paleta.AMBAR : (op < 0 ? Paleta.APAGADO : Paleta.CUERPO), false);
      }
      if (d.total() > n) { // barrita: hay más opciones con la rueda
         int alto = g[3] - g[1] - 2, total = d.total();
         int bh = Math.max(6, alto * n / total), by = g[1] + 1 + (alto - bh) * this.listaScroll / (total - n);
         ctx.method_25294(g[2] - 3, by, g[2] - 1, by + bh, Paleta.MORADO);
      }
      mat.method_22909();
   }

   // ---------------------------------------------------------------- textos

   private String canalNombre(Canal c) {
      return NOMBRE_CANAL[c.indice];
   }

   private String recortar(String t, int w) {
      if (this.field_22793.method_1727(t) <= w) {
         return t;
      }
      while (t.length() > 1 && this.field_22793.method_1727(t + "..") > w) {
         t = t.substring(0, t.length() - 1);
      }
      return t + "..";
   }

   /** Parte un texto en líneas de como mucho w de ancho (para el tooltip). */
   private List<String> partir(String t, int w) {
      List<String> out = new ArrayList<>();
      StringBuilder linea = new StringBuilder();
      for (String palabra : t.split(" ")) {
         String prueba = linea.length() == 0 ? palabra : linea + " " + palabra;
         if (linea.length() > 0 && this.field_22793.method_1727(prueba) > w) {
            out.add(linea.toString());
            linea = new StringBuilder(palabra);
         } else {
            linea = new StringBuilder(prueba);
         }
      }
      if (linea.length() > 0) {
         out.add(linea.toString());
      }
      return out;
   }

   /** Nota en gris, partida en líneas si no cabe; devuelve el alto que ocupa. */
   private int nota(class_332 ctx, int x0, int y, String t) {
      List<net.minecraft.class_5481> ls = this.field_22793.method_1728(class_2561.method_43470(t), Math.max(40, this.anchoNota));
      for (int i = 0; i < ls.size(); i++) {
         int ly = y + 4 + i * 10;
         if (ly + 9 > this.vistaY0 && ly < this.vistaY1) {
            ctx.method_51430(this.field_22793, ls.get(i), x0 + 10, ly, Paleta.APAGADO, false);
         }
      }
      return ls.size() * 10;
   }

   // ---------------------------------------------------------------- ratón y teclado

   @Override
   protected boolean clic(double mx, double my, int boton) {
      // 1-dic-2026: si se perdió el "soltar" de una barra (Alt+Tab arrastrando), seguía pegada al ratón y cualquier
      // arrastre posterior la movía. Un clic nuevo la suelta.
      if (this.arrastrandoBarra != null) {
         this.arrastrandoBarra = null;
         Preferencias.guardar();
      }
      if (this.abierto != null) {
         Desplegable d = desplegableAbierto();
         if (d != null && boton == 0) {
            int op = opcionEn(d, geomLista(d), mx, my);
            if (op != Integer.MIN_VALUE) {
               d.elegir().accept(op); // suena al elegirlo
            }
         }
         this.abierto = null; // cualquier clic cierra la lista, dentro o fuera
         return true;
      }
      if (boton == 0) {
         List<String> cats = categorias();
         for (int i = 0; i < this.rectsCat.size() && i < cats.size(); i++) {
            if (dentro(mx, my, this.rectsCat.get(i))) {
               if (!cats.get(i).equals(this.cat)) {
                  this.cat = cats.get(i);
                  ultimaCat = this.cat;
                  this.scroll = 0;
               }
               return true;
            }
         }
         for (Desplegable d : this.desplegables) {
            if (dentro(mx, my, d.r())) {
               this.abierto = d.clave();
               // que la opción elegida salga en la lista sin tener que bajar
               this.listaScroll = Math.max(0, Math.min(d.actual() - d.primera() - opcionesVisibles(d) / 2, d.total() - opcionesVisibles(d)));
               return true;
            }
         }
         for (Barra b : this.barras) {
            int[] r = b.r();
            if (mx >= r[0] - 3 && mx <= r[2] + 3 && my >= r[1] && my <= r[3]) {
               this.arrastrandoBarra = b;
               moverBarra(b, mx);
               return true;
            }
         }
         for (Zona z : this.zonas) {
            if (z.accion() != null && dentro(mx, my, z.r())) {
               z.accion().run();
               return true;
            }
         }
      }
      return super.clic(mx, my, boton);
   }

   @Override
   protected boolean rueda(double mx, double my, double h, double v) {
      Desplegable abiertoD = desplegableAbierto();
      if (abiertoD != null) {
         int max = Math.max(0, abiertoD.total() - opcionesVisibles(abiertoD));
         this.listaScroll = Math.max(0, Math.min(this.listaScroll - (int) Math.signum(v), max));
         return true;
      }
      int max = Math.max(0, this.altoContenido - (this.vistaY1 - this.vistaY0));
      this.scroll = Math.max(0, Math.min(max, this.scroll - (int) Math.round(v * 18)));
      return true;
   }

   @Override
   protected boolean arrastrar(double mx, double my, int boton, double dx, double dy) {
      if (this.arrastrandoBarra != null && boton == 0) { // 1-dic-2026: solo arrastra el botón izquierdo, el que la cogió
         moverBarra(this.arrastrandoBarra, mx);
         return true;
      }
      return super.arrastrar(mx, my, boton, dx, dy);
   }

   @Override
   protected boolean soltar(double mx, double my, int boton) {
      if (this.arrastrandoBarra != null) {
         Barra b = this.arrastrandoBarra;
         this.arrastrandoBarra = null;
         Preferencias.guardar();
         if (b.alSoltar() != null) {
            b.alSoltar().run(); // prueba del volumen nuevo
         }
         return true;
      }
      return super.soltar(mx, my, boton);
   }

   @Override
   public boolean method_25404(int tecla, int scan, int mods) {
      if (tecla == 256 && this.abierto != null) { // Esc cierra primero la lista
         this.abierto = null;
         return true;
      }
      return super.method_25404(tecla, scan, mods);
   }

   @Override
   public boolean method_25421() {
      return false;
   }

   private static boolean dentro(double mx, double my, int[] r) {
      return mx >= r[0] && mx <= r[2] && my >= r[1] && my <= r[3];
   }

}
