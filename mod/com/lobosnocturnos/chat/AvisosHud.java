package com.lobosnocturnos.chat;

import com.lobosnocturnos.nucleo.Canal;
import com.lobosnocturnos.nucleo.Estilo;
import com.lobosnocturnos.nucleo.Paleta;
import com.lobosnocturnos.nucleo.Preferencias;
import com.lobosnocturnos.nucleo.PulsoWeb;
import com.lobosnocturnos.reglas.Documento;
import com.lobosnocturnos.reglas.Instancia;
import com.lobosnocturnos.reglas.Reglas;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_4587;
import net.minecraft.class_5481;

/**
 * Avisos en pantalla con la app cerrada. Desde 6.0.4, un panel por CATEGORÍA del documento de reglas (Privados, Clan
 * (app), Alianza, Teletransporte, Raids… y las que se publiquen sin jar): nombre, color y textos salen del documento.
 * Al llegar algo se ve entero (cara, título y la primera línea) unos segundos; las categorías que «pliegan» se quedan
 * como cuadrado con el contador, las demás desaparecen. Una instancia viva con cuenta atrás (TP, invitación a raid)
 * mantiene el panel abierto con los segundos que quedan y, debajo, las teclas «Aceptar aviso» / «Rechazar aviso»
 * asignadas («[Y] Aceptar · [N] Rechazar»). Debajo del de TP salen los
 * avisos cortos.
 *
 * Nunca con una pantalla abierta (la app incluida) ni con la interfaz oculta (F1). Posición, tamaño, encendido por
 * categoría, duración y fundidos se eligen en Ajustes › Avisos; el narrador de Minecraft puede leerlos.
 */
public final class AvisosHud {
   public static final int ANCHO = 200, ALTO = 34;
   /** Alto con la tercera línea de teclas («[Y] Aceptar · [N] Rechazar»). */
   private static final int ALTO_TECLAS = ALTO + 11;
   /** Las cuatro de siempre, por si el documento no las trae. */
   private static final String[] LEGADO = {"tp", "susurros", "clan", "alianza"};
   private static final Object BLOQUEO = new Object();
   /** Estado de cada panel por categoría: escrito por cualquier hilo bajo BLOQUEO; alfa y expand, solo del render. */
   private static final Map<String, Panel> PANELES = new HashMap<>();
   private static int clanNoLeidos;
   private static final ArrayDeque<Rapido> RAPIDOS = new ArrayDeque<>();
   private static long ultimoFrame;
   private static volatile Supplier<String> teclaSi = () -> null;
   private static volatile Supplier<String> teclaNo = () -> null;
   /** Código de un adjunto en el texto ([[media:id]]): en el aviso sale «Imagen o vídeo». */
   private static final java.util.regex.Pattern MEDIA = java.util.regex.Pattern.compile("\\[\\[media:[0-9a-f]{12}\\]\\]");

   private static final class Panel {
      String autor, titulo, texto, inst;
      long momento;
      int seg;
      boolean pliega = true, cuenta;
      int noLeidos;
      float alfa, expand = 1F;
   }

   /** Clase de aviso corto: cuánto dura. */
   public enum Clase {
      TP(4000L), PREMIO(7000L), ERROR(5000L);

      final long ms;

      Clase(long ms) {
         this.ms = ms;
      }
   }

   private record Rapido(Clase clase, int acento, String titulo, String quien, String texto, String pista, long desde) {
      int alto() {
         return pista == null ? ALTO : ALTO_TECLAS;
      }
   }

   private AvisosHud() {
   }

   /** Nombres de las teclas «Aceptar aviso» / «Rechazar aviso» (null si no están asignadas); los pone el arranque. */
   public static void teclas(Supplier<String> si, Supplier<String> no) {
      teclaSi = si == null ? () -> null : si;
      teclaNo = no == null ? () -> null : no;
   }

   /**
    * «[Y] Aceptar · [N] Rechazar» con el nombre real de cada tecla asignada, o null. soloSiActua: solo las teclas que
    * actuarían ahora sobre esta instancia (con dos avisos vivos, la pista sale en el que responde, no en los dos).
    */
   static String pista(Instancia i, boolean soloSiActua) {
      StringBuilder sb = new StringBuilder();
      for (String cual : new String[]{"si", "no"}) {
         Documento.Boton b = i.boton(cual);
         String k = b == null ? null : ("si".equals(cual) ? teclaSi : teclaNo).get();
         if (k == null || k.isBlank() || soloSiActua && Reglas.conTecla(cual) != i) {
            continue;
         }
         sb.append(sb.length() == 0 ? "" : " · ").append('[').append(k).append("] ").append(b.texto);
      }
      return sb.length() == 0 ? null : sb.toString();
   }

   private static Panel panelDe(String cat) {
      return PANELES.computeIfAbsent(cat, k -> new Panel());
   }

   private static String sinMedia(String limpio) {
      return MEDIA.matcher(limpio).find() ? ("Imagen o vídeo " + MEDIA.matcher(limpio).replaceAll("")).trim() : limpio;
   }

   // ---------------------------------------------------------------- entradas

   /** Llega algo a un canal que el jugador no está viendo (Avisador: la op «aviso» del chat del clan). */
   public static void entra(Canal c, String quien, String t) {
      String limpio = recortar(t, 120);
      String cat = PulsoWeb.id(c);
      synchronized (BLOQUEO) {
         Panel p = panelDe(cat);
         p.autor = quien;
         p.titulo = null;
         p.texto = sinMedia(limpio);
         p.momento = System.currentTimeMillis();
         p.inst = null;
         p.cuenta = false;
         p.pliega = true;
         p.seg = 0;
         if (c == Canal.CLAN) {
            clanNoLeidos = Math.min(9999, clanNoLeidos + 1);
         }
      }
      if (Preferencias.avisoPanel(c)) {
         narrar(nombre(cat) + (quien != null ? " de " + quien : "") + (limpio.isEmpty() ? "" : ": " + limpio));
      }
   }

   /** Aviso de una regla del documento (SalidaJuego): panel de su categoría o aviso corto. */
   public static void regla(Instancia i) {
      if ("corto".equals(i.estilo)) {
         rapido(Clase.TP, 0xFF000000 | i.color, i.titulo, i.cara, i.texto, pista(i, false));
         return;
      }
      String limpio = recortar(i.texto, 120);
      synchronized (BLOQUEO) {
         Panel p = panelDe(i.cat);
         p.autor = i.cara;
         p.titulo = i.titulo;
         p.texto = sinMedia(limpio);
         p.momento = System.currentTimeMillis();
         p.inst = i.inst;
         p.cuenta = i.cuenta;
         p.pliega = i.pliega;
         p.seg = i.seg;
         p.noLeidos = Math.min(9999, p.noLeidos + 1);
      }
      if (Preferencias.avisoPanel(i.cat, panelDeSerie(i.cat))) {
         narrar(i.narrar != null ? i.narrar : i.titulo + (limpio.isEmpty() ? "" : ": " + limpio));
      }
   }

   /** Efecto «leido» de una regla: esa categoría queda leída. */
   public static void leido(String cat) {
      Canal c = Preferencias.canalDe(cat);
      if (c == Canal.CLAN) {
         leidoClan();
      } else if (c != null) {
         Bandeja.get().limpiar(c);
      }
      synchronized (BLOQUEO) {
         Panel p = PANELES.get(cat);
         if (p != null) {
            p.noLeidos = 0;
         }
      }
   }

   /** «Ver aviso en pantalla» de serie de una categoría (el del documento). */
   public static boolean panelDeSerie(String cat) {
      Documento.Categoria dc = Reglas.categorias().get(cat);
      return dc == null || !Boolean.FALSE.equals(dc.panel);
   }

   /** Aviso corto (respuesta a un TP, susurro que no salió, premio, logro). */
   public static void rapido(Clase clase, String titulo, String quien, String t) {
      rapido(clase, switch (clase) {
         case PREMIO -> Estilo.ORO;
         case ERROR -> Estilo.ROJO;
         default -> Estilo.VERDE;
      }, titulo, quien, t);
   }

   /** Aviso corto con su color (los de las reglas llevan el de su categoría o el suyo). */
   public static void rapido(Clase clase, int acento, String titulo, String quien, String t) {
      rapido(clase, acento, titulo, quien, t, null);
   }

   private static void rapido(Clase clase, int acento, String titulo, String quien, String t, String pista) {
      if (!Preferencias.avisoPremios()) {
         return;
      }
      String limpio = recortar(t, 100);
      synchronized (BLOQUEO) {
         RAPIDOS.addLast(new Rapido(clase, acento, recortar(titulo, 40), quien, limpio, pista, System.currentTimeMillis()));
         while (RAPIDOS.size() > 3) {
            RAPIDOS.removeFirst();
         }
      }
      narrar(titulo + (limpio.isEmpty() ? "" : ": " + limpio));
   }

   /** El chat privado del clan se ha leído en la web (chat.leido {canal:"clan"}) o se está viendo. */
   public static void leidoClan() {
      synchronized (BLOQUEO) {
         clanNoLeidos = 0;
      }
   }

   public static int clanNoLeidos() {
      synchronized (BLOQUEO) {
         return clanNoLeidos;
      }
   }

   /** Al salir del servidor: nada viejo al volver. */
   public static void olvidar() {
      synchronized (BLOQUEO) {
         clanNoLeidos = 0;
         RAPIDOS.clear();
         for (Panel p : PANELES.values()) {
            p.texto = null;
            p.autor = null;
            p.inst = null;
            p.noLeidos = 0;
         }
      }
   }

   private static void narrar(String t) {
      if (!Preferencias.narrarAvisos()) {
         return;
      }
      class_310 mc = class_310.method_1551();
      if (mc == null) {
         return;
      }
      mc.execute(() -> {
         try {
            if (mc.method_44713().method_1791()) {
               mc.method_44713().method_47976(class_2561.method_43470(t)); // narrador: mensaje de sistema
            }
         } catch (Throwable ignorado) {
            // sin narrador (o sin voz en el sistema): el aviso se ve igual
         }
      });
   }

   /** Nombre de la categoría (el del documento; si no lo trae, el de siempre). */
   public static String nombre(String cat) {
      Documento.Categoria dc = Reglas.categorias().get(cat);
      if (dc != null) {
         return dc.nombre;
      }
      return switch (cat) {
         case "clan" -> "Clan (app)";
         case "alianza" -> "Alianza";
         case "tp" -> "Teletransporte";
         case "susurros" -> "Privados";
         default -> cat;
      };
   }

   private static int acento(String cat) {
      Documento.Categoria dc = Reglas.categorias().get(cat);
      if (dc != null && dc.color != null && dc.color.length() == 7) {
         try {
            return 0xFF000000 | Integer.parseInt(dc.color.substring(1), 16);
         } catch (NumberFormatException ignorado) {
            // color raro: el de siempre
         }
      }
      return switch (cat) {
         case "clan" -> Paleta.MORADO;
         case "alianza" -> Paleta.MORADO_CLARO;
         case "tp" -> Estilo.VERDE;
         case "susurros" -> Paleta.AMBAR;
         default -> Paleta.MORADO_TX | 0xFF000000;
      };
   }

   /** Contador de las cuatro de siempre (como en 6.0.3). */
   private static int cuenta(Canal c) {
      return switch (c) {
         case CLAN -> clanNoLeidos();
         case TP -> SolicitudesTp.cuenta();
         default -> Bandeja.get().noLeidos(c);
      };
   }

   /** Categorías con panel, por orden: las del documento y, si faltan, las cuatro de siempre. */
   public static List<String> categorias() {
      List<String> l = new ArrayList<>(Reglas.categorias().keySet());
      for (String c : LEGADO) {
         if (!l.contains(c)) {
            l.add(c);
         }
      }
      return l;
   }

   /** Puesto de una categoría entre las nuevas (para su sitio de serie). */
   public static int indiceNueva(String cat) {
      int k = 0;
      for (String c : categorias()) {
         if (c.equals(cat)) {
            return k;
         }
         if (Preferencias.canalDe(c) == null) {
            k++;
         }
      }
      return k;
   }

   public static float x(String cat) {
      return Preferencias.avisoX(cat);
   }

   public static float y(String cat) {
      return Preferencias.avisoY(cat, indiceNueva(cat));
   }

   // ---------------------------------------------------------------- HUD

   /** Se llama desde el HUD único del mod. */
   public static void pintar(class_332 ctx) {
      class_310 mc = class_310.method_1551();
      if (mc == null || mc.field_1724 == null || mc.field_1755 != null || mc.field_1690.field_1842) {
         ultimoFrame = 0L; // al volver, sin salto de tiempo: entran con fundido
         return;
      }
      long ahora = System.currentTimeMillis();
      float dt = ultimoFrame == 0L ? 0F : Math.min(200F, ahora - ultimoFrame);
      ultimoFrame = ahora;
      boolean sinFundido = Preferencias.avisoSinFundido();
      float esc = Preferencias.escalaAviso();
      int sw = ctx.method_51421(), sh = ctx.method_51443();
      int finTp = -1;
      for (String cat : categorias()) {
         int y = panel(ctx, mc, cat, dt, ahora, esc, sw, sh, sinFundido);
         if ("tp".equals(cat)) {
            finTp = y;
         }
      }
      rapidos(ctx, mc, ahora, esc, sw, sh, finTp);
   }

   /** Devuelve el borde de abajo del panel (o su sitio si no se ve), para colocar los avisos cortos. */
   private static int panel(class_332 ctx, class_310 mc, String cat, float dt, long ahora, float esc, int sw, int sh, boolean sinFundido) {
      Canal c = Preferencias.canalDe(cat);
      String quien, t, cab, inst;
      long cuando;
      int seg, noLeidos;
      boolean pliega, cuentaAtras;
      Panel p;
      synchronized (BLOQUEO) {
         p = panelDe(cat);
         quien = p.autor;
         t = p.texto;
         cab = p.titulo;
         cuando = p.momento;
         inst = p.inst;
         seg = p.seg;
         pliega = p.pliega;
         cuentaAtras = p.cuenta;
         noLeidos = p.noLeidos;
      }
      int n;
      boolean fijo = false;
      String pista = null;
      Instancia vivo = Reglas.masRecienteViva(cat, true);
      if (vivo != null) {
         long rest = Reglas.restante(vivo);
         quien = vivo.cara;
         cab = vivo.titulo;
         String s = Math.max(0L, (rest + 999L) / 1000L) + " s";
         t = vivo.texto == null || vivo.texto.isEmpty() ? s : vivo.texto + " · " + s;
         pista = pista(vivo, true);
         n = c == Canal.TP ? Math.max(1, SolicitudesTp.cuenta()) : Reglas.vivas(cat);
         fijo = true;
      } else if (c != null) {
         // las cuatro de siempre, como en 6.0.3; una petición de TP que ya no vive se lleva el panel
         n = cuentaAtras && inst != null && c == Canal.TP ? 0 : cuenta(c);
      } else {
         boolean caducado = cuentaAtras && inst != null; // su elemento de lista ya no vive
         boolean aun = ahora - cuando < Math.max(1, seg) * 1000L;
         n = caducado ? 0 : pliega ? noLeidos : aun ? Math.max(1, noLeidos) : 0;
      }
      if (cab == null) {
         cab = nombre(cat) + (quien != null ? " · " + quien : "");
      }
      boolean mostrar = Preferencias.avisoPanel(cat, panelDeSerie(cat)) && n > 0 && t != null;
      float paso = sinFundido ? 1F : dt / 220F;
      p.alfa = aproxima(p.alfa, mostrar ? 1F : 0F, paso);
      int h = Math.round((pista != null ? ALTO_TECLAS : ALTO) * esc);
      int w0 = Math.round(ANCHO * esc);
      float fx = x(cat);
      int x0 = clamp(Math.round(fx * (sw - w0)), 0, Math.max(0, sw - w0));
      int y = clamp(Math.round(y(cat) * (sh - h)), 0, Math.max(0, sh - h));
      if (p.alfa <= 0.02F) {
         p.expand = 1F;
         return y;
      }
      long vista = (pliega || c != null ? Preferencias.segundosAviso() : Math.max(1, seg)) * 1000L;
      boolean reciente = fijo || ahora - cuando < vista;
      p.expand = aproxima(p.expand, reciente ? 1F : 0F, sinFundido ? 1F : dt / 200F);
      int w = Math.round((ALTO + (ANCHO - ALTO) * p.expand) * esc);
      // anclado al lado más cercano: si el aviso está a la derecha, se pliega hacia la derecha
      int x = fx > 0.5F ? x0 + (w0 - w) : x0;
      float ta = clamp01((p.expand - 0.4F) / 0.6F);
      dibuja(ctx, mc, cat, cab, x, y, esc, p.alfa, ta, quien, t, pista, n);
      return y + h + 3;
   }

   private static void rapidos(class_332 ctx, class_310 mc, long ahora, float esc, int sw, int sh, int y) {
      List<Rapido> l;
      synchronized (BLOQUEO) {
         RAPIDOS.removeIf(r -> ahora - r.desde > r.clase.ms);
         l = new ArrayList<>(RAPIDOS);
      }
      if (l.isEmpty()) {
         return;
      }
      int w = Math.round(ANCHO * esc);
      int x = clamp(Math.round(x("tp") * (sw - w)), 0, Math.max(0, sw - w));
      if (y < 0) {
         int h0 = Math.round(ALTO * esc);
         y = clamp(Math.round(y("tp") * (sh - h0)), 0, Math.max(0, sh - h0));
      }
      boolean sinFundido = Preferencias.avisoSinFundido();
      for (Rapido r : l) {
         long edad = ahora - r.desde;
         float a = sinFundido ? 1F : clamp01(Math.min(edad / 200F, (r.clase.ms - edad) / 300F));
         int h = Math.round(r.alto() * esc);
         if (y + h > sh) {
            break;
         }
         class_4587 m = ctx.method_51448();
         m.method_22903();
         m.method_46416(x, y, 0F);
         m.method_22905(esc, esc, 1F);
         caja(ctx, mc, ANCHO, r.alto(), r.acento, a, r.quien, r.titulo, r.acento, r.texto, r.pista, 1F);
         m.method_22909();
         y += h + 3;
      }
   }

   /** Dibuja el panel de ejemplo de una categoría (Ajustes › Colocar avisos). */
   public static void dibuja(class_332 ctx, class_310 mc, String cat, int x, int y, float esc, float a, float ta,
                             String quien, String t, int contador) {
      dibuja(ctx, mc, cat, nombre(cat) + (quien != null ? " · " + quien : ""), x, y, esc, a, ta, quien, t, null, contador);
   }

   private static void dibuja(class_332 ctx, class_310 mc, String cat, String cab, int x, int y, float esc, float a, float ta,
                              String quien, String t, String pista, int contador) {
      class_4587 m = ctx.method_51448();
      m.method_22903();
      m.method_46416(x, y, 0F);
      m.method_22905(esc, esc, 1F);
      int w = Math.round(ALTO + (ANCHO - ALTO) * Math.max(ta, 0F));
      int ac = acento(cat);
      caja(ctx, mc, w, pista != null ? ALTO_TECLAS : ALTO, ac, a, quien, cab, "clan".equals(cat) ? Paleta.MORADO_TX : ac, t, pista, ta);
      if (contador > 0) {
         class_327 f = mc.field_1772;
         String s = contador > 99 ? "99+" : Integer.toString(contador);
         int bw = f.method_1727(s) + 5, bx = w - bw + 2;
         ctx.method_25294(bx - 1, -4, bx + bw + 1, 7, conAlfa(ac, a));
         ctx.method_25294(bx, -3, bx + bw, 6, conAlfa(0xFF141414, a));
         ctx.method_51433(f, s, bx + 3, -2, conAlfa(0xFFFFFFFF, a), false);
      }
      m.method_22909();
   }

   private static void caja(class_332 ctx, class_310 mc, int w, int alto, int acento, float a, String quien, String cab,
                            int colorCab, String t, String pista, float ta) {
      ctx.method_25294(2, 2, w + 2, alto + 2, conAlfa(0x8C000000, a));
      ctx.method_25294(-1, -1, w + 1, alto + 1, conAlfa(Paleta.BORDE | 0xFF000000, a));
      ctx.method_25294(0, 0, w, alto, conAlfa(Paleta.FONDO | 0xFF000000, a));
      ctx.method_25294(0, 0, 3, alto, conAlfa(acento, a));
      ctx.method_25294(0, alto - 1, w, alto, conAlfa(acento, a));
      int tx = 8;
      if (quien != null && Envio.nickValido(quien)) {
         RenderSystem.enableBlend();
         RenderSystem.setShaderColor(1F, 1F, 1F, a);
         try {
            Caras.dibujar(ctx, quien, 9, 9, 16);
         } catch (Throwable ignorado) {
         } finally {
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
         }
         tx = 33;
      }
      float at = ta * a;
      int maxW = w - 6 - tx;
      if (at <= 0.05F || maxW <= 10) {
         return; // el color de texto con alfa casi 0 Minecraft lo pinta opaco: mejor no pintarlo
      }
      class_327 f = mc.field_1772;
      ctx.method_51433(f, f.method_27523(cab, maxW), tx, 6, conAlfa(colorCab, at), false);
      if (t != null && !t.isEmpty()) {
         List<class_5481> ls = f.method_1728(class_2561.method_43470(t), maxW);
         if (!ls.isEmpty()) {
            ctx.method_51430(f, ls.get(0), tx, 19, conAlfa(Paleta.CUERPO | 0xFF000000, at), true);
         }
      }
      if (pista != null && alto > ALTO) {
         // la tercera línea, a todo lo ancho (debajo de la cara): las teclas que responden a este aviso
         ctx.method_51433(f, f.method_27523(pista, w - 6 - 8), 8, ALTO - 2, conAlfa(colorCab, at), false);
      }
   }

   // ---------------------------------------------------------------- utilidades

   private static String recortar(String t, int max) {
      if (t == null) {
         return "";
      }
      String s = t.replaceAll("[\\p{Cntrl}\\u00a7\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]", " ").trim();
      return s.length() > max ? s.substring(0, max - 1) + "…" : s;
   }

   static int conAlfa(int c, float a) {
      int base = c >>> 24;
      int na = Math.round(base * clamp01(a));
      return (na << 24) | (c & 0xFFFFFF);
   }

   private static float aproxima(float actual, float destino, float paso) {
      return actual < destino ? Math.min(destino, actual + paso) : Math.max(destino, actual - paso);
   }

   private static float clamp01(float v) {
      return v < 0 ? 0 : Math.min(v, 1);
   }

   private static int clamp(int v, int min, int max) {
      return v < min ? min : Math.min(v, max);
   }
}
