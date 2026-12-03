package com.lobosnocturnos.criadores;

import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Dónde va cada cosa alrededor del PC (2-dic-2026), en unidades finas y sin dibujar nada: la barra de arriba
 * (MenuPc: lobo, buscador, «Traer aquí», botones y tarjeta) y el panel de cajas (CajasPc), a la derecha o a la izquierda. Así el
 * banco de pruebas comprueba ventanas y escalas sin abrir Minecraft. Las cuentas son las de siempre de MenuPc/CajasPc.
 */
final class Disposicion {
   static final int MARGEN = 6;
   static final int PAD = 7;
   static final int SEP = 9;
   /** PCGUI.BASE_WIDTH / BASE_HEIGHT de Cobblemon 1.7.3. */
   static final int PC_ANCHO = 349;
   static final int PC_ALTO = 205;

   private Disposicion() {
   }

   // ------------------------------------------------------------------ escala (modelo de Fino + PantallaFina)

   /** Escala de una ventana: e = píxeles por unidad fina; k = finas -> Minecraft; ancho/alto finos; ancho/alto de Minecraft. */
   record Escala(int e, int gui, float k, int ancho, int alto, int mcAncho, int mcAlto) {
      int f(double v) {
         return (int) Math.round(v / this.k);
      }

      int pcX() {
         return f((this.mcAncho - PC_ANCHO) / 2);
      }

      int pcY() {
         return f((this.mcAlto - PC_ALTO) / 2);
      }

      int pcW() {
         return f(PC_ANCHO);
      }

      int pcH() {
         return f(PC_ALTO);
      }
   }

   /** Escala de interfaz más alta que deja Minecraft para esa ventana (320×240 por unidad como mínimo). */
   static int guiMaxima(int w, int h) {
      int s = 1;
      while (w / (s + 1) >= 320 && h / (s + 1) >= 240) {
         s++;
      }
      return s;
   }

   /** Como PantallaFina.pixelesPorUnidad + Fino.preparar (preferida 0 = automática). */
   static Escala escala(int w, int h, int gui, int preferida) {
      int auto = Math.max(2, Math.min(w / 700, h / 400));
      int e = Math.max(1, Math.min(preferida > 0 ? preferida : auto, gui));
      float k = (float) (e / (double) gui);
      return new Escala(e, gui, k, (int) Math.ceil(w / (double) e), (int) Math.ceil(h / (double) e),
         (int) Math.ceil(w / (double) gui), (int) Math.ceil(h / (double) gui));
   }

   // ------------------------------------------------------------------ barra de arriba

   /** Botón de la barra: ancho con o sin texto. */
   static int anchoBoton(ToIntFunction<String> fuente, String texto, int ic, boolean textos, boolean estrecho) {
      if (!textos) {
         return ic + (estrecho ? 6 : 12);
      }
      return Math.max(ic * 2 - 2, fuente.applyAsInt(texto) + 8);
   }

   static int altoBoton(int ic, boolean textos) {
      return ic + (textos ? 20 : 6);
   }

   static int altoBarra(int altoB, boolean textos) {
      return altoB + (textos ? 10 : 6);
   }

   static int anchoTarjeta(ToIntFunction<String> fuente, String t, int h) {
      return Math.min(220, 8 + (h - 10) + 6 + Math.max(96, fuente.applyAsInt(t)) + 10);
   }

   /** Ancho del botón «Traer aquí» con ese texto. */
   static int anchoTraer(ToIntFunction<String> fuente, String t) {
      return fuente.applyAsInt(t) + 14;
   }

   /**
    * Barra calculada. recogida = no cabe encima del PC: solo el botón del lobo (x, y, w, h). botonX/botonW van en el orden
    * de la lista de textos; los separadores (null) llevan -1. traerW = 0 si no hay «Traer aquí». tarjetaModo: 0 sin tarjeta,
    * 1 corta, 2 entera.
    */
   record Barra(boolean recogida, int x, int y, int w, int h, int altoB, int by, int ic, boolean textos, boolean estrecho,
                int logoX, int logo, int buscX, int buscY, int buscW, int buscH, int traerX, int traerW, boolean traerCorto,
                int[] botonX, int[] botonW, int tarjetaX, int tarjetaW, int tarjetaModo) {
      int abajo() {
         return this.y + this.h;
      }
   }

   private static final int[][] MODOS = {{24, 1}, {16, 1}, {16, 0}};
   /** {con textos, ancho del buscador, tarjeta 2 entera / 1 corta / 0 sin}: de más a menos. */
   private static final int[][] OPCIONES = {{1, 156, 2}, {1, 136, 2}, {1, 130, 1}, {0, 150, 2}, {0, 120, 1}, {0, 100, 0}, {0, 72, 0}};

   /**
    * @param ancho      ancho fino de la pantalla
    * @param pcY        borde de arriba del PC (fino)
    * @param flotando   la barra recogida se ha sacado a mano (flota arriba)
    * @param textos     texto de cada botón; null = separador
    * @param tarjeta    texto de la tarjeta de crianza (null = no hay plan)
    * @param traerLargo texto largo de «Traer aquí» (null = no hay botón); traerCorto, el corto
    */
   static Barra barra(int ancho0, int pcY, boolean flotando, List<String> textos, ToIntFunction<String> fuente, String tarjeta,
                      String traerLargo, String traerCorto) {
      int ancho = ancho0 - 2 * MARGEN;
      int x0 = MARGEN;
      int ic = 16;
      boolean textosAlto = false;
      boolean cabe = false;
      for (int[] m : MODOS) {
         int h = altoBarra(altoBoton(m[0], m[1] == 1), m[1] == 1);
         if (pcY - 3 >= h + 2) {
            ic = m[0];
            textosAlto = m[1] == 1;
            cabe = true;
            break;
         }
      }
      if (!cabe && !flotando) {
         return new Barra(true, 2, 2, 22, 22, 22, 2, 16, false, false, 0, 0, 0, 0, 0, 0, 0, 0, false, new int[textos.size()],
            new int[textos.size()], 0, 0, 0);
      }
      boolean conTextos = false;
      boolean estrecho = false;
      int buscW = 72;
      int modoTarjeta = 0;
      int altoB = altoBoton(ic, false);
      int traerW = 0;
      boolean corto = false;
      for (int i = 0; i < OPCIONES.length; i++) {
         int[] o = OPCIONES[i];
         if (o[0] == 1 && !textosAlto) {
            continue;
         }
         boolean t = o[0] == 1;
         int hB = altoBoton(ic, t);
         int logo = Math.min(30, hB - 4) + 8;
         int suma = 2 * PAD + logo + o[1] + 6;
         boolean est = i == OPCIONES.length - 1;
         for (String b : textos) {
            suma += b == null ? SEP : anchoBoton(fuente, b, ic, t, est) + 2;
         }
         boolean c = !t;
         int tr = traerLargo == null ? 0 : anchoTraer(fuente, c ? traerCorto : traerLargo);
         suma += tr == 0 ? 0 : tr + 4;
         int tw = tarjeta == null ? 0 : o[2] == 2 ? anchoTarjeta(fuente, tarjeta, hB) + 8 : o[2] == 1 ? hB + 56 : 0;
         suma += tw;
         if (suma <= ancho || i == OPCIONES.length - 1) {
            conTextos = t;
            estrecho = est;
            buscW = o[1];
            modoTarjeta = tarjeta == null ? 0 : o[2];
            altoB = hB;
            traerW = tr;
            corto = c;
            if (suma > ancho) {
               buscW = Math.max(40, buscW - (suma - ancho)); // ni así: el buscador cede lo que falte
            }
            break;
         }
      }
      int h = altoBarra(altoB, conTextos);
      int y0;
      if (cabe) {
         int hueco = Math.min(9, pcY - h - 2);
         y0 = pcY - hueco - h;
      } else {
         y0 = 2; // recogida y sacada a mano: flota arriba
      }
      int by = y0 + (h - altoB) / 2;
      int x = x0 + PAD;
      int logoX = x;
      int logo = Math.min(30, altoB - 4);
      x += logo + 8;
      int bh = Math.max(20, altoB - 8);
      int buscX = x;
      int buscY = by + (altoB - bh) / 2;
      x += buscW + 6;
      int traerX = 0;
      if (traerW > 0) {
         traerX = buscX + buscW + 4;
         x = traerX + traerW + 6;
      }
      int[] bx = new int[textos.size()];
      int[] bw = new int[textos.size()];
      for (int i = 0; i < textos.size(); i++) {
         String b = textos.get(i);
         if (b == null) {
            bx[i] = -1;
            bw[i] = -1;
            x += SEP;
            continue;
         }
         int w = anchoBoton(fuente, b, ic, conTextos, estrecho);
         bx[i] = x;
         bw[i] = w;
         x += w + 2;
      }
      int tarjetaX = 0;
      int tarjetaW = 0;
      if (tarjeta != null && modoTarjeta > 0) {
         int tw = modoTarjeta == 2 ? anchoTarjeta(fuente, tarjeta, altoB) : altoB + 56;
         int tx = x0 + ancho - PAD - tw;
         if (tx >= x) {
            tarjetaX = tx;
            tarjetaW = tw;
         } else {
            modoTarjeta = 0;
         }
      }
      return new Barra(false, x0, y0, ancho, h, altoB, by, ic, conTextos, estrecho, logoX, logo, buscX, buscY, buscW, bh, traerX, traerW,
         corto, bx, bw, tarjetaX, tarjetaW, modoTarjeta);
   }

   // ------------------------------------------------------------------ panel de cajas (derecha o izquierda del PC)

   /** Ancho del panel: por defecto, mínimo y máximo que se puede elegir arrastrando el borde. */
   static final int CAJAS_ANCHO = 170;
   static final int CAJAS_MIN = 120;
   static final int CAJAS_MAX = 280;
   /** Alto mínimo (cabecera, una sección y el pie). */
   static final int CAJAS_ALTO_MIN = 64;
   /** Pestaña del panel recogido: alto y ancho de la compacta (solo icono y número). */
   static final int PESTANA_ALTO = 20;
   static final int PESTANA_COMPACTA = 30;
   /** Separación con el PC y con el borde de la pantalla. */
   static final int HUECO = 6;
   static final int BORDE = 4;

   /** 0 pegado al PC, 1 flotando sobre el sitio libre (sin tapar la rejilla ni el equipo), 2 recogido en su pestaña. */
   static final int PEGADO = 0, FLOTANTE = 1, PESTANA = 2;

   /**
    * Panel de cajas. modo PEGADO/FLOTANTE: el panel en (x, y, w, h); altoMax = lo más alto que puede ser (para arrastrar
    * su borde); asaDerecha = el borde que cambia el ancho es el derecho. modo PESTANA: la pestaña en (tx, ty, tw, th),
    * compacta = solo icono y número; w = h = 0.
    */
   record Panel(int modo, boolean derecha, int x, int y, int w, int h, int altoMax, boolean asaDerecha, int tx, int ty, int tw, int th,
                boolean compacta) {
      boolean pestana() {
         return this.modo == PESTANA;
      }
   }

   /** Ancho elegido (0 = por defecto) dentro de sus límites. */
   static int anchoElegido(int ancho) {
      return ancho <= 0 ? CAJAS_ANCHO : Math.max(CAJAS_MIN, Math.min(CAJAS_MAX, ancho));
   }

   /**
    * @param ancho     ancho fino de la pantalla
    * @param alto      alto fino de la pantalla
    * @param arriba    primera fila libre bajo la barra
    * @param pcX       borde izquierdo del PC; pcW su ancho
    * @param rejillaX  borde izquierdo de la rejilla de cajas: de ahí al borde derecho del PC van la rejilla y el equipo
    * @param derecha   lado elegido
    * @param oculto    recogido a mano en la pestaña
    * @param anchoPref ancho elegido (0 = por defecto); altoPref, alto máximo elegido (0 = hasta el pie)
    * @param contenido alto que pide el contenido (cabecera + secciones + pie)
    * @param pestanaW  ancho de la pestaña entera (icono, «Cajas» y número)
    */
   static Panel panelCajas(int ancho, int alto, int arriba, int pcX, int pcW, int rejillaX, boolean derecha, boolean oculto, int anchoPref,
                           int altoPref, int contenido, int pestanaW) {
      int y = Math.max(2, arriba);
      int altoDisp = alto - BORDE - y;
      int w0 = anchoElegido(anchoPref);
      // franja libre del lado elegido, entre el PC y el borde de la pantalla
      int libre = derecha ? ancho - BORDE - (pcX + pcW + HUECO) : pcX - HUECO - BORDE;
      int modo;
      int x = 0;
      int w = 0;
      boolean asaDerecha = derecha;
      if (oculto || altoDisp < CAJAS_ALTO_MIN) {
         modo = PESTANA;
      } else if (libre >= CAJAS_MIN) {
         modo = PEGADO;
         w = Math.min(w0, libre);
         x = derecha ? pcX + pcW + HUECO : pcX - HUECO - w;
      } else if (rejillaX - HUECO - BORDE >= CAJAS_MIN) {
         // sin sitio al lado: flota sobre la parte izquierda del PC (ficha del Pokémon), sin tapar la rejilla ni el equipo
         modo = FLOTANTE;
         w = Math.min(w0, rejillaX - HUECO - BORDE);
         x = BORDE;
         asaDerecha = true;
      } else {
         modo = PESTANA;
      }
      if (modo == PESTANA) {
         // pestaña pegada al borde de la pantalla del lado elegido; compacta si no cabe entera junto al PC
         int franja = derecha ? ancho - 2 - (pcX + pcW + 2) : pcX - 2 - 2;
         boolean compacta = pestanaW > franja;
         int tw = compacta ? PESTANA_COMPACTA : pestanaW;
         int tx = derecha ? ancho - 2 - tw : 2;
         return new Panel(PESTANA, derecha, 0, y, 0, 0, 0, asaDerecha, tx, y, tw, PESTANA_ALTO, compacta);
      }
      int hMax = altoPref > 0 ? Math.max(CAJAS_ALTO_MIN, Math.min(altoPref, altoDisp)) : altoDisp;
      int h = Math.max(Math.min(CAJAS_ALTO_MIN, hMax), Math.min(contenido, hMax));
      return new Panel(modo, derecha, x, y, w, h, altoDisp, asaDerecha, 0, 0, 0, 0, false);
   }
}
