package com.lobosnocturnos.app;

import com.cinemamod.mcef.MCEF;
import com.cinemamod.mcef.MCEFBrowser;
import com.lobosnocturnos.chat.Medios;
import com.lobosnocturnos.chat.Pestanas;
import com.lobosnocturnos.nucleo.Afk;
import com.lobosnocturnos.nucleo.Estilo;
import com.lobosnocturnos.nucleo.Medidor;
import com.lobosnocturnos.nucleo.PantallaFina;
import com.lobosnocturnos.nucleo.Paleta;
import com.lobosnocturnos.nucleo.Rutas;
import com.lobosnocturnos.puente.Menu;
import com.lobosnocturnos.puente.OpsApp;
import com.lobosnocturnos.puente.OpsChat;
import com.lobosnocturnos.puente.OpsSesion;
import com.lobosnocturnos.puente.Permisos;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.class_2561;
import net.minecraft.class_304;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import org.lwjgl.glfw.GLFW;

/**
 * El receptor (6.0.0): la única pantalla del juego que enseña el clan. A un lado la barra lateral nativa
 * (BarraNativa; sus pestañas las da el worker y la web pone el lado y las cifras) y, en el resto de la ventana, el
 * navegador a sangre con /app/v2/ (sesión v2). Mientras la web no dice «lista» (juego.lista) se pinta la pantalla
 * de arranque con la causa y sus botones: desde ella siempre se llega a Ajustes y siempre se puede cerrar. No hay
 * chat nativo ni pantalla vieja de respaldo.
 *
 * Teclas (parte 02, apartado 6): Esc cierra si la web no tiene capas abiertas (o no se sabe), dos Esc en 400 ms
 * o Mayús+Esc cierran siempre; la tecla de abrir (Z) cierra solo si la web dice que no hay capas ni campo con
 * foco; todo lo demás va a la web.
 *
 * Chat sellado (6.1.0, 3-dic-2026, 23-chat-sellado.md): las rutas #/chat… se abren en la página del jar
 * (https://chat.lobosnocturnos.invalid/chat/index.html#/chat/…) en el mismo navegador; desde ella, otra pestaña o
 * app.ir vuelve a la app remota por /entrar con un billete nuevo. La pantalla de arranque vale igual para las dos (la
 * página sellada también dice juego.lista). Si el jar no trae el chat sellado, todo sigue como en 6.0.8.
 */
public final class PantallaApp extends PantallaFina {
   private static final java.util.regex.Pattern RUTA_ENTRAR = java.util.regex.Pattern.compile("[a-z0-9][a-z0-9/-]{0,59}");
   private static final java.util.regex.Pattern RUTA = java.util.regex.Pattern.compile("#/[a-z0-9_-]{1,30}(/[a-z0-9_-]{1,30}){0,4}");
   private static final long NO_RESPONDE_MS = 10_000L, REINTENTO_MS = 5_000L, DOBLE_ESC_MS = 400L;

   private static class_304 teclaAbrir;
   private static Runnable alPedirAjustes;
   /** Donde lo dejaste (la última ruta que dijo la web); null = la primera vez de la sesión (Inicio). */
   private static String ultimaRuta;
   /** Ruta a la que ir en cuanto la web diga «lista». */
   private static String pendiente;
   private static long cargadaEn;
   private static boolean falloAlCrear;
   private static long ultimoAuto;

   private enum Causa { PREPARANDO, ENTRANDO, SIN_RED, NO_MIEMBRO, SIN_V2, OTRO, NO_RESPONDE, NO_ARRANCA }

   private final String ruta;
   private final BarraNativa barra = new BarraNativa();
   private int bx0, bx1, cx, cy, cw, ch;
   private boolean derecha;
   private double k = 1;
   /** Botones pulsados dentro de la web (bit por botón): cada uno se suelta una vez y al cerrar se sueltan todos. */
   private int pulsados;
   /** El ratón está encima de la web (para avisarla una vez cuando sale). */
   private boolean ratonDentro;
   private int ultX;
   private int ultY;
   /** La ruta pedida ya se mandó (al recolocar o volver de Ajustes no se vuelve a navegar). */
   private boolean rutaHecha;
   private long ultimoEsc;
   private final List<int[]> botones = new ArrayList<>();
   private final List<Runnable> acciones = new ArrayList<>();

   private PantallaApp(String ruta) {
      super(class_2561.method_43470("Lobos Nocturnos"));
      this.ruta = ruta;
   }

   /** El arranque dice qué tecla abre la app (para cerrar con ella) y cómo se abren los Ajustes. */
   public static void configurar(class_304 abrir, Runnable ajustes) {
      teclaAbrir = abrir;
      alPedirAjustes = ajustes;
      boolean sellado = Servidor.hayChat();
      com.lobosnocturnos.puente.Ops.rasgo("chat.sellado", sellado); // la web remota pide «abrir» en vez de pintar #/chat
      // 3-dic-2026: sin chat sellado en el jar, los susurros siguen yendo a la app remota como en 6.0.8
      com.lobosnocturnos.puente.Permisos.chatSellado(sellado);
      // 6.1.1: Funciones también va en la página sellada; la web remota, al ir a #/funciones, deja que el mod cambie de página
      com.lobosnocturnos.puente.OpsClan.funcionesSelladas(Servidor.hayFunciones());
      // 3-dic-2026: los medios del chat se bajan al llegar el sobre del clan, nunca porque la página los pida
      com.lobosnocturnos.chat.ConexionClan.alMedio(Servidor::precargar);
      OpsApp.navegacion(new OpsApp.Navegacion() {
         @Override
         public void abrir(String ruta) {
            PantallaApp.irRuta(ruta);
         }

         @Override
         public void salirDelChat(String ruta) {
            if (sellado(ruta)) {
               PantallaApp.irRuta(ruta); // app.ir a otra vista sellada (del chat a Funciones o al revés): sin salir
            } else {
               PantallaApp.volverRemota(ruta, null);
            }
         }
      });
   }

   /** true si esa ruta se pinta en la página sellada del jar: #/chat… y, desde 6.1.1, #/funciones (Sellado.rutaSellada). */
   static boolean sellado(String ruta) {
      return Sellado.rutaSellada(ruta, Servidor.hayChat(), Servidor.hayFunciones());
   }

   /**
    * Abre la app en ruta ("#/wiki", "#/perfil/de/pepe"); null = donde lo dejaste. Única puerta de la app (tecla, Inicio,
    * /lobos, Ajustes, puente). 6.1.0 (revisión de Diosesmon, puntos 2 y 6): solo en DiosesMon —fuera no se abre, no se
    * pide permiso al worker y no sale nada a la red— y solo con la política de privacidad aceptada; si falta, sale la
    * pantalla nativa de privacidad y, al aceptar, se abre la app.
    */
   public static void abrir(String ruta) {
      String r = ruta != null && RUTA.matcher(ruta).matches() ? ruta : null;
      class_310 mc = class_310.method_1551();
      if (!com.lobosnocturnos.chat.Presencia.enDiosesmon()) {
         if (mc.field_1724 != null) {
            mc.field_1724.method_7353(class_2561.method_43470("Lobos Nocturnos: solo disponible en Diosesmon."), true);
         }
         return;
      }
      if (!com.lobosnocturnos.nucleo.Privacidad.aceptada()) {
         mc.method_1507(new PantallaPrivacidad(null, () -> abrir(r)));
         return;
      }
      mc.method_1507(new PantallaApp(r));
   }

   /**
    * Al salir de DiosesMon o retirar el consentimiento: se cierra la pantalla de la app si está abierta y el navegador
    * (la página deja de existir: ni peticiones ni eventos). Hilo del juego.
    */
   public static void cerrarNavegador() {
      class_310 mc = class_310.method_1551();
      if (mc.field_1755 instanceof PantallaApp) {
         mc.method_1507(null);
      }
      if (Navegador.actual() != null) {
         System.err.println("[Lobos nav] se cierra el navegador: fuera de DiosesMon o sin política de privacidad aceptada");
         Navegador.cerrar();
      }
   }

   /** Última ruta de la wiki que enseñó la web (tecla Inicio: «la wiki, donde la dejaste»), o null. */
   public static String ultimaWiki() {
      return ultimaWiki;
   }

   private static String ultimaWiki;

   // ---------------------------------------------------------------- montaje

   @Override
   protected void montar() {
      Pestanas.pedir(OpsApp::listaDelWorker); // la lista de pestañas del worker (como mucho una vez por minuto)
      Menu.Datos d = OpsApp.menu();
      this.derecha = d.derecha();
      int bw = BarraNativa.ANCHO;
      this.bx0 = this.derecha ? this.field_22789 - bw : 0;
      this.bx1 = this.bx0 + bw;
      this.cx = this.derecha ? 0 : bw;
      this.cy = 0;
      this.cw = Math.max(1, this.field_22789 - bw);
      this.ch = Math.max(1, this.field_22790);
      if (!com.lobosnocturnos.nucleo.Privacidad.puedeEnviar()) {
         return; // ya no se está en DiosesMon (o se retiró el consentimiento): Entradas cierra la pantalla en este tick
      }
      if (!Navegador.listo()) {
         return; // pantalla de arranque: «preparando el navegador»
      }
      MCEFBrowser n = Navegador.actual();
      String destino = this.ruta != null ? this.ruta : ultimaRuta != null ? ultimaRuta : "#/inicio";
      if (n == null) {
         if (!Medios.hayBillete()) {
            if (Medios.pidiendo()) {
               return;
            }
            if (pedidoV2 && Medios.webToken() != null && Medios.webError == null) {
               return; // el worker contestó con el permiso v1 (no conoce la sesión nueva): causa SIN_V2
            }
            pedidoV2 = true;
            Medios.pedirWebToken(true, () -> this.field_22787.execute(this::remontarSiSigue));
            return;
         }
         String b = Medios.tomarBillete();
         if (b == null) {
            return;
         }
         pedidoV2 = false;
         this.rutaHecha = true;
         // 6.1.0: el chat sellado no usa el billete (solo confirma que eres miembro; caduca solo en 60 s sin usarse)
         String url = sellado(destino) ? Sellado.url(destino) : urlEntrar(b, destino);
         if (sellado(destino)) {
            pendiente = null;
         }
         try {
            if (n == null) {
               Navegador.crear(url);
            } else {
               Navegador.cargar(url);
            }
            falloAlCrear = false;
            cargadaEn = System.currentTimeMillis();
         } catch (Throwable e) {
            falloAlCrear = true;
            System.err.println("[Lobos] El navegador del juego no ha podido arrancar: " + e);
            return;
         }
      } else if (this.ruta != null && !this.rutaHecha) {
         irRuta(this.ruta);
      }
      this.rutaHecha = true;
      this.k = Navegador.ajustar(this.cw, this.ch);
      Navegador.mostrar(true);
      OpsSesion.visible(true);
      OpsApp.pedirMenu(); // la web contesta con «menu» (puede haber cambiado el lado en el Taller)
   }

   private static boolean pedidoV2;

   /** URL de /entrar con el billete; lo que /entrar no admite en r (un nick con _) queda pendiente para luego. */
   private static String urlEntrar(String b, String destino) {
      String r = destino.substring(2);
      String rEntrar = RUTA_ENTRAR.matcher(r).matches() ? r : "inicio";
      pendiente = rEntrar.equals(r) ? null : destino;
      return Puente.ORIGEN + "entrar?b=" + java.net.URLEncoder.encode(b, StandardCharsets.UTF_8) + "&r=" + rEntrar;
   }

   /**
    * Ir a una ruta con el navegador ya creado (en el hilo del juego): #/chat… a la página sellada; lo demás, a la app
    * remota (si se está en el chat sellado, volviendo por /entrar).
    */
   static void irRuta(String ruta) {
      if (ruta == null || !RUTA.matcher(ruta).matches()) {
         return;
      }
      if (Navegador.actual() == null) {
         ultimaRuta = ruta; // al montar se entra ahí
         return;
      }
      if (sellado(ruta)) {
         if (Navegador.enSellado()) {
            irA(ruta); // la página sellada cambia de vista con el evento «ir»
         } else {
            pendiente = null;
            Navegador.cargar(Sellado.url(ruta));
            cargadaEn = System.currentTimeMillis();
         }
      } else if (Navegador.enSellado()) {
         volverRemota(ruta, null);
      } else {
         irA(ruta);
      }
   }

   /** Última ruta de la app remota (fuera del chat): a ella se vuelve desde el chat sellado si no se dice otra. */
   private static String ultimaRemota;

   /**
    * Del chat sellado a la app remota en ruta (o donde estaba), con un billete nuevo. entrada = pestaña de la barra con
    * acción (buscar, avisos…): la acción se le pide a la web cuando cargue. Si el worker no da billete, se cierra el
    * navegador y la pantalla de arranque dice por qué (como al abrir).
    */
   static void volverRemota(String ruta, Menu.Entrada entrada) {
      String destino = ruta != null && RUTA.matcher(ruta).matches() && !sellado(ruta) ? ruta
         : ultimaRemota != null ? ultimaRemota : "#/inicio";
      class_310 mc = class_310.method_1551();
      System.err.println("[Lobos nav] volverRemota ruta=" + ruta + " destino=" + destino + " entrada=" + (entrada == null ? null : entrada.id())
         + " billete=" + Medios.hayBillete() + " pidiendo=" + Medios.pidiendo() + " enSellado=" + Navegador.enSellado());
      Runnable seguir = () -> {
         String b = Medios.tomarBillete();
         if (Navegador.actual() == null) {
            System.err.println("[Lobos nav] volverRemota: ya no hay navegador (se entrará en " + destino + " al abrir)");
            ultimaRuta = destino;
            return;
         }
         if (b == null) {
            System.err.println("[Lobos nav] volverRemota: sin billete (" + Medios.webError + "): se cierra el navegador");
            Navegador.cerrar(); // sin billete: la pantalla de arranque dice la causa y lo reintenta
            ultimaRuta = destino;
            if (mc.field_1755 instanceof PantallaApp p) {
               p.method_41843();
            }
            return;
         }
         Navegador.cargar(urlEntrar(b, destino));
         cargadaEn = System.currentTimeMillis();
         if (entrada != null && entrada.accion() != null) {
            OpsApp.ir(entrada); // espera en la cola hasta que la app remota diga «lista»
         }
      };
      if (Medios.hayBillete()) {
         seguir.run();
         return;
      }
      Medios.pedirWebToken(true, () -> mc.execute(seguir));
      if (!Medios.pidiendo() && !Medios.hayBillete()) {
         seguir.run(); // no se pidió (otra petición en marcha o espera tras un fallo): se va por la pantalla de arranque
      }
   }

   /**
    * Vuelve a montar solo si esta pantalla sigue abierta: la respuesta del worker puede llegar con el receptor ya
    * cerrado, y montarlo entonces crearía el navegador a la vista sin pantalla (nunca se ocultaría ni se cerraría).
    */
   private void remontarSiSigue() {
      if (this.field_22787 != null && this.field_22787.field_1755 == this) {
         this.method_41843();
      }
   }

   private static void irA(String ruta) {
      if (OpsApp.lista() > 0L) {
         OpsApp.irA(ruta);
      } else {
         pendiente = ruta;
      }
   }

   private Causa causa() {
      if (falloAlCrear || !Navegador.disponible()) {
         return Causa.NO_ARRANCA;
      }
      if (!MCEF.isInitialized()) {
         return Causa.PREPARANDO;
      }
      if (Navegador.actual() == null) {
         String err = Medios.webError;
         if (err == null && pedidoV2 && !Medios.pidiendo() && !Medios.hayBillete() && Medios.webToken() != null) {
            return Causa.SIN_V2;
         }
         if (err == null || Medios.pidiendo()) {
            return Causa.ENTRANDO;
         }
         return switch (err) {
            case "sin conexión" -> Causa.SIN_RED;
            case "no miembro" -> Causa.NO_MIEMBRO;
            default -> Causa.OTRO;
         };
      }
      if (OpsApp.lista() == 0L) {
         if (System.currentTimeMillis() - cargadaEn <= NO_RESPONDE_MS) {
            return Causa.ENTRANDO;
         }
         if (noRespondeDicho != cargadaEn) { // una vez por carga
            noRespondeDicho = cargadaEn;
            String url;
            try {
               url = Puente.sinConsulta(Navegador.actual().getURL());
            } catch (Throwable e) {
               url = "?";
            }
            System.err.println("[Lobos nav] NO_RESPONDE: " + (System.currentTimeMillis() - cargadaEn) + " ms sin juego.lista; url=" + url
               + " lista=" + OpsApp.lista() + " cargaNativa=" + Navegador.cargaNativa() + " pendiente=" + pendiente);
         }
         return Causa.NO_RESPONDE;
      }
      return null;
   }

   private static long noRespondeDicho;

   // ---------------------------------------------------------------- pintado

   @Override
   protected void pintar(class_332 ctx, int mx, int my, float delta) {
      Menu.Datos d = OpsApp.menu();
      if (d.derecha() != this.derecha) {
         this.method_41843(); // la web cambió el lado: se recoloca
         return;
      }
      String viendo = OpsSesion.viendo();
      if (!viendo.isEmpty()) {
         ultimaRuta = viendo;
         if (viendo.startsWith("#/wiki")) {
            ultimaWiki = viendo;
         }
         if (!Sellado.rutaChat(viendo) && !sellado(viendo) && RUTA.matcher(viendo).matches()) {
            ultimaRemota = viendo;
         }
      }
      if (pendiente != null && OpsApp.lista() > 0L) {
         String p = pendiente;
         pendiente = null;
         irRuta(p); // 6.1.0: una ruta del chat pendiente abre la página sellada
      }
      Causa c = causa();
      this.botones.clear();
      this.acciones.clear();
      if (c == null) {
         MCEFBrowser n = Navegador.actual();
         long t0 = Medidor.empieza();
         Navegador.pintar(ctx, n.getRenderer().getTextureID(), this.cx, this.cy, this.cx + this.cw, this.cy + this.ch);
         Medidor.fin(Medidor.Zona.NAVEGADOR, t0);
      } else {
         arranque(ctx, c, mx, my);
         long ahora = System.currentTimeMillis();
         // ya se puede entrar (MCEF listo, sin pedir y sin fallo): se monta solo, como mucho una vez cada 5 s
         if (c == Causa.ENTRANDO && Navegador.actual() == null && !Medios.pidiendo()
            && ahora - ultimoAuto > REINTENTO_MS) {
            ultimoAuto = ahora;
            this.field_22787.execute(this::remontarSiSigue);
         }
      }
      boolean apagada = c != null;
      this.barra.pintar(ctx, this.bx0, this.bx1, this.field_22790, this.derecha, d, viendo, apagada, mx, my);
   }

   private void arranque(class_332 ctx, Causa c, int mx, int my) {
      class_327 f = this.field_22793;
      Estilo.relleno(ctx, this.cx, this.cy, this.cx + this.cw, this.cy + this.ch, 0, 0xFF0B0D10);
      int mxc = this.cx + this.cw / 2, myc = this.cy + this.ch / 2;
      ctx.method_25293(Rutas.WATERMARK, mxc - 24, myc - 74, 48, 48, 0, 0, 256, 256, 256, 256);
      String frase, linea = null;
      List<String> bots = new ArrayList<>();
      switch (c) {
         case PREPARANDO -> {
            frase = "Preparando el navegador del juego. La primera vez tarda un poco más.";
            bots.add("Ajustes");
         }
         case ENTRANDO -> frase = "Entrando en el clan…";
         case SIN_RED -> {
            frase = "No hay conexión con el clan.";
            bots.add("Reintentar");
            bots.add("Ajustes");
         }
         case NO_MIEMBRO -> {
            frase = "Todavía no eres miembro del clan.";
            linea = "Pide la entrada a un admin del clan en el chat del servidor.";
            bots.add("Reintentar");
         }
         case SIN_V2 -> {
            frase = "El servidor del clan aún no tiene la entrada nueva.";
            linea = "Avisa a un admin del clan; mientras, el chat de Minecraft sigue funcionando.";
            bots.add("Reintentar");
         }
         case NO_RESPONDE -> {
            frase = "La web del clan no responde.";
            bots.add("Reintentar");
            bots.add("Ajustes");
         }
         case NO_ARRANCA -> {
            frase = "El navegador del juego no ha podido arrancar.";
            linea = "El motivo está en logs/latest.log (busca «[Lobos]»).";
            bots.add("Ajustes");
         }
         default -> {
            // los motivos que da el worker en /web-token, dichos en claro
            String err = Medios.webError;
            switch (err == null ? "" : err) {
               case "bloqueado" -> frase = "Tu cuenta está bloqueada en el clan.";
               case "sin alta" -> {
                  frase = "Tu nick aún no está dado de alta en el clan.";
                  linea = "Entra en DiosesMon con el mod, espera unos segundos y vuelve a intentarlo.";
               }
               case "firma" -> {
                  frase = "Este equipo no está reconocido para tu nick.";
                  linea = "Pide a un admin del clan que lo revise.";
               }
               case "sin medios" -> frase = "El servidor del clan no está disponible ahora mismo.";
               default -> frase = "No se ha podido entrar (" + err + ").";
            }
            bots.add("Reintentar");
         }
      }
      bots.add("Cerrar");
      ctx.method_51433(f, frase, mxc - f.method_1727(frase) / 2, myc - 16, Paleta.TITULO, false);
      int y = myc - 2;
      if (linea != null) {
         ctx.method_51433(f, linea, mxc - f.method_1727(linea) / 2, y, Paleta.PLATA, false);
         y += 14;
      }
      if (c == Causa.PREPARANDO || c == Causa.ENTRANDO) {
         // barra indeterminada (MCEF no da el porcentaje de su descarga: prueba 7 de la parte 02)
         int w = 160, x0 = mxc - w / 2;
         Estilo.relleno(ctx, x0, y + 2, x0 + w, y + 6, 2, Paleta.LINEA);
         int p = (int) (System.currentTimeMillis() / 8 % (w + 40)) - 40;
         Estilo.relleno(ctx, x0 + Math.max(0, p), y + 2, x0 + Math.min(w, p + 40), y + 6, 2, Paleta.MORADO);
         y += 14;
      }
      int bw = 74, gap = 6, total = bots.size() * bw + (bots.size() - 1) * gap;
      int bx = mxc - total / 2, by = y + 8;
      for (String b : bots) {
         int[] r = {bx, by, bx + bw, by + 18};
         boolean hov = mx >= r[0] && mx < r[2] && my >= r[1] && my < r[3];
         Estilo.boton(ctx, r[0], r[1], bw, 18, b, "Reintentar".equals(b) ? Estilo.Tipo.PRINCIPAL : Estilo.Tipo.NORMAL, hov, true);
         this.botones.add(r);
         this.acciones.add(switch (b) {
            case "Reintentar" -> this::reintentar;
            case "Ajustes" -> PantallaApp::ajustes;
            default -> this::method_25419;
         });
         bx += bw + gap;
      }
   }

   private void reintentar() {
      long ahora = System.currentTimeMillis();
      if (ahora - ultimoAuto < REINTENTO_MS) {
         return; // nunca más de un intento cada 5 s
      }
      ultimoAuto = ahora;
      Medios.reintentar();
      Medios.webError = null;
      pedidoV2 = false;
      falloAlCrear = false;
      if (Navegador.actual() != null && OpsApp.lista() == 0L) {
         Navegador.cerrar(); // la página no contestó: navegador nuevo con billete nuevo
      }
      this.method_41843();
   }

   private static void ajustes() {
      Runnable r = alPedirAjustes;
      if (r != null) {
         r.run();
      }
   }

   // ---------------------------------------------------------------- ratón

   private boolean enContenido(double x, double y) {
      return x >= this.cx && y >= this.cy && x < this.cx + this.cw && y < this.cy + this.ch;
   }

   private boolean conWeb() {
      return Navegador.actual() != null && causa() == null;
   }

   // 3-dic-2026: píxel del navegador bajo el ratón = parte entera (con round, medio píxel de desfase y, en el borde
   // derecho o inferior, una coordenada igual al ancho o al alto: fuera de la página).
   private int ex(double x) {
      return Math.max(0, Math.min((int) Math.floor((x - this.cx) * this.k), Math.max(0, (int) Math.round(this.cw * this.k) - 1)));
   }

   private int ey(double y) {
      return Math.max(0, Math.min((int) Math.floor((y - this.cy) * this.k), Math.max(0, (int) Math.round(this.ch * this.k) - 1)));
   }

   @Override
   protected boolean clic(double x, double y, int boton) {
      if (x >= this.bx0 && x < this.bx1) {
         Menu.Entrada e = boton == 0 ? this.barra.en(x, y) : null;
         if (e != null) {
            pulsar(e);
         }
         return true;
      }
      for (int i = 0; i < this.botones.size(); i++) {
         int[] r = this.botones.get(i);
         if (boton == 0 && x >= r[0] && x < r[2] && y >= r[1] && y < r[3]) {
            this.acciones.get(i).run();
            return true;
         }
      }
      MCEFBrowser n = Navegador.actual();
      if (n != null && conWeb() && enContenido(x, y)) {
         if (boton == 3 || boton == 4) { // botones laterales del ratón: atrás y adelante
            if (boton == 3 && n.canGoBack()) {
               n.goBack();
            } else if (boton == 4 && n.canGoForward()) {
               n.goForward();
            }
            return true;
         }
         OpsSesion.marcarGesto();
         n.setFocus(true);
         n.sendMousePress(ex(x), ey(y), boton);
         this.ratonDentro = true; // un clic sin haber movido antes (pantalla recién abierta): al salir se avisa igual
         this.pulsados |= 1 << (boton & 7);
         this.ultX = ex(x);
         this.ultY = ey(y);
         return true;
      }
      return super.clic(x, y, boton);
   }

   private void pulsar(Menu.Entrada e) {
      String a = e.accion();
      if ("cerrar".equals(a)) {
         this.method_25419();
      } else if ("ajustes".equals(a)) {
         ajustes();
      } else if ("afk".equals(a)) {
         Afk.alternar();
      } else if (e.ruta() != null && sellado(e.ruta()) && !Navegador.enSellado() && Navegador.actual() != null) {
         irRuta(e.ruta()); // 6.1.0: la pestaña del chat abre la página sellada
      } else if (Navegador.enSellado() && (e.ruta() == null || !sellado(e.ruta()))) {
         volverRemota(e.ruta(), e); // otra pestaña desde el chat sellado: de vuelta a la app remota
      } else if (OpsApp.lista() > 0L) {
         OpsApp.ir(e); // la web navega a la ruta o hace la acción (buscar, avisos…)
      } else if (e.ruta() != null) {
         pendiente = e.ruta();
      }
   }

   @Override
   protected boolean soltar(double x, double y, int boton) {
      MCEFBrowser n = Navegador.actual();
      if (n != null && (this.pulsados & (1 << (boton & 7))) != 0) {
         // la suelta se manda aunque el cursor haya salido de la web, si la pulsación (de ESE botón) fue dentro
         this.pulsados &= ~(1 << (boton & 7));
         n.sendMouseRelease(ex(Math.max(this.cx, Math.min(x, this.cx + this.cw - 1))), ey(Math.max(this.cy, Math.min(y, this.cy + this.ch - 1))), boton);
         if (this.pulsados == 0 && !enContenido(x, y)) {
            salirRaton(n); // se soltó fuera de la web tras arrastrar: ya no está encima
         }
         return true;
      }
      return super.soltar(x, y, boton);
   }

   @Override
   protected void mover(double x, double y) {
      MCEFBrowser n = Navegador.actual();
      if (n != null && conWeb() && enContenido(x, y)) {
         n.sendMouseMove(ex(x), ey(y));
         this.ratonDentro = true;
      } else if (this.ratonDentro && this.pulsados == 0) {
         salirRaton(n);
      }
   }

   /** Fuera de la web (barra del mod, botones propios): la web deja de iluminar y el cursor vuelve a la flecha. */
   private void salirRaton(MCEFBrowser n) {
      this.ratonDentro = false;
      if (n instanceof LienzoCef l) {
         l.salirRaton();
      } else {
         LienzoCef.flecha();
      }
   }

   @Override
   protected boolean arrastrar(double x, double y, int boton, double dx, double dy) {
      MCEFBrowser n = Navegador.actual();
      if (n != null && this.pulsados != 0) {
         this.ultX = ex(x);
         this.ultY = ey(y);
         n.sendMouseMove(ex(x), ey(y));
         return true;
      }
      return super.arrastrar(x, y, boton, dx, dy);
   }

   @Override
   protected boolean rueda(double x, double y, double h, double v) {
      MCEFBrowser n = Navegador.actual();
      if (n != null && conWeb() && enContenido(x, y)) {
         boolean mayus = net.minecraft.class_437.method_25442();
         // con Mayús (o rueda horizontal) la página se desplaza de lado
         double cantidad = v != 0 ? v : h;
         n.sendMouseWheel(ex(x), ey(y), cantidad, mayus || v == 0 && h != 0 ? GLFW.GLFW_MOD_SHIFT : 0);
         return true;
      }
      return super.rueda(x, y, h, v);
   }

   // ---------------------------------------------------------------- teclas

   @Override
   public boolean method_25404(int tecla, int scan, int mods) {
      long ahora = System.currentTimeMillis();
      if (tecla == GLFW.GLFW_KEY_ESCAPE) {
         boolean doble = ahora - this.ultimoEsc < DOBLE_ESC_MS;
         this.ultimoEsc = ahora;
         if ((mods & GLFW.GLFW_MOD_SHIFT) != 0 || doble || OpsApp.capas() <= 0 || !conWeb()) {
            this.method_25419();
            return true;
         }
         return aLaWeb(tecla, scan, mods); // la web cierra su capa de arriba
      }
      class_304 z = teclaAbrir;
      boolean sinMods = (mods & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_SUPER)) == 0;
      if (z != null && sinMods && z.method_1417(tecla, scan)
         && (!conWeb() || OpsApp.capas() == 0 && !OpsApp.editando())) {
         this.method_25419();
         return true;
      }
      if (conWeb()) {
         return aLaWeb(tecla, scan, mods);
      }
      return super.method_25404(tecla, scan, mods);
   }

   private boolean aLaWeb(int tecla, int scan, int mods) {
      MCEFBrowser n = Navegador.actual();
      if (n == null) {
         return false;
      }
      OpsSesion.marcarGesto();
      n.sendKeyPress(tecla, scan, mods);
      return true;
   }

   @Override
   public boolean method_16803(int tecla, int scan, int mods) {
      MCEFBrowser n = Navegador.actual();
      if (n != null && conWeb()) {
         n.sendKeyRelease(tecla, scan, mods);
         return true;
      }
      return super.method_16803(tecla, scan, mods);
   }

   @Override
   public boolean method_25400(char c, int mods) {
      MCEFBrowser n = Navegador.actual();
      if (n != null && conWeb()) {
         n.sendKeyTyped(c, mods);
         return true;
      }
      return super.method_25400(c, mods);
   }

   // ---------------------------------------------------------------- cierre

   @Override
   public void method_25432() {
      Navegador.mostrar(false);
      OpsSesion.visible(false); // se quita la pantalla (cerrar u otra encima, como Ajustes)
      soltarTodo();
      super.method_25432();
   }

   /** Al cerrar con un botón aún pulsado, la web lo recibe suelto: si no, al volver seguiría arrastrando o seleccionando. */
   private void soltarTodo() {
      MCEFBrowser n = Navegador.actual();
      if (n != null) {
         for (int b = 0; b < 8; b++) {
            if ((this.pulsados & (1 << b)) != 0) {
               n.sendMouseRelease(this.ultX, this.ultY, b);
            }
         }
      }
      this.pulsados = 0;
      if (this.ratonDentro) {
         salirRaton(n);
      }
      // la web cambia la forma del cursor (la I al escribir, la mano en un enlace); al cerrar se vuelve a la flecha
      try {
         org.lwjgl.glfw.GLFW.glfwSetCursor(net.minecraft.class_310.method_1551().method_22683().method_4490(), 0L);
      } catch (Throwable ignored) {
      }
   }

   /** Archivos soltados sobre la app: se suben y la web recibe el evento "adjunto". */
   @Override
   public void method_29638(List<java.nio.file.Path> archivos) {
      MCEFBrowser n = Navegador.actual();
      Permisos.Papel p = n == null ? null : Permisos.papel(n.getURL(), true);
      if (n != null && !archivos.isEmpty() && (p == Permisos.Papel.APP || p == Permisos.Papel.CHAT)) {
         OpsChat.soltar(archivos.get(0));
      }
   }

   @Override
   public boolean method_25421() {
      return false; // no pausa el juego
   }
}
