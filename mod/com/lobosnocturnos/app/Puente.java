package com.lobosnocturnos.app;

import com.cinemamod.mcef.MCEF;
import com.lobosnocturnos.puente.Despacho;
import com.lobosnocturnos.puente.Eventos;
import com.lobosnocturnos.puente.OpsSesion;
import com.lobosnocturnos.puente.Permisos;
import com.lobosnocturnos.puente.Puerta;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.browser.CefMessageRouter;
import org.cef.callback.CefQueryCallback;
import org.cef.handler.CefMessageRouterHandlerAdapter;

/**
 * Instala el canal entre la app web del clan y el juego en MCEF (window.lobosQuery) y cierra el navegador a
 * lobosmon.es. Lo que se puede pedir y quién lo decide el paquete puente (API 2, docs/rediseno/v3/puente-v2.md):
 * aquí solo se mira que la petición venga de nuestro navegador y se le pasa la URL del marco y si es el
 * principal. Los eventos salen por window.lobosEvento(tipo, datos, {n, t}) al marco principal.
 * El navegador del mod solo carga lobosmon.es: cualquier otra página o ventana emergente se corta y, si es un
 * enlace https que ha pulsado el jugador, se le ofrece abrirlo fuera (cerrarNavegador).
 *
 * 6.1.0 (3-dic-2026, 23-chat-sellado.md): además el chat sellado, https://chat.lobosnocturnos.invalid/chat/, que
 * contesta el propio mod (Servidor) sin red. Desde esa página solo se llega a su host: cualquier otra petición se
 * cancela y solo se sale de ella cuando lo pide el mod (Navegador.cargar). En un iframe nunca se carga.
 */
public final class Puente {
   static final String ORIGEN = "https://lobosmon.es/";
   private static boolean puesto;
   private static boolean cerrado;

   private Puente() {
   }

   /** Se instala una vez, con MCEF ya arrancado y antes de abrir la app. Si falla, se reintenta la próxima vez. */
   static void instalar() {
      if (!MCEF.isInitialized()) {
         return;
      }
      cerrarNavegador();
      if (puesto) {
         return;
      }
      try {
         CefMessageRouter r = CefMessageRouter.create(new CefMessageRouter.CefMessageRouterConfig("lobosQuery", "lobosQueryCancel"));
         r.addHandler(new CefMessageRouterHandlerAdapter() {
            @Override
            public boolean onQuery(CefBrowser b, CefFrame f, long id, String peticion, boolean persistente, CefQueryCallback cb) {
               Despacho.Respuesta resp = new Despacho.Respuesta() {
                  @Override
                  public void ok(String texto) {
                     cb.success(texto);
                  }

                  @Override
                  public void fallo(int codigo, String motivo) {
                     cb.failure(codigo, motivo);
                  }
               };
               if (b == null || b != Navegador.actual()) {
                  resp.fallo(403, "origen"); // el router es global de MCEF: otros navegadores no tienen puente
                  return true;
               }
               // revisión 3-dic-2026 (punto 5): con la pantalla de la app cerrada la página no puede pedir nada (ni PC,
               // ni equipo, ni inventario, ni historial), aunque el navegador siga vivo para abrir rápido
               String cerrada = OpsSesion.siCerrada(peticion);
               if (cerrada != null) {
                  resp.ok(cerrada);
                  return true;
               }
               String url = f != null ? f.getURL() : b.getURL();
               boolean principal = f == null || f.isMain();
               Puerta.atender(peticion, Permisos.papel(url, principal), principal, resp);
               return true;
            }
         }, true);
         MCEF.getClient().getHandle().addMessageRouter(r);
         Eventos.pagina(Puente::paginaActual);
         Eventos.salidaConPapel(Puente::ejecutar);
         puesto = true;
      } catch (Throwable e) {
         System.err.println("[Lobos] No se pudo abrir el canal con la app web: " + e);
      }
   }

   /** Papel de la página que enseña el navegador ahora (CHAT, APP o null). */
   private static Permisos.Papel paginaActual() {
      com.cinemamod.mcef.MCEFBrowser n = Navegador.actual();
      return n == null ? null : Permisos.destino(n.getURL());
   }

   /**
    * JS hacia el marco principal, solo si sigue ahí la página a la que va el evento (la app en lobosmon.es o el chat
    * sellado). Siempre en el hilo del juego (los eventos pueden salir de una subida u otro hilo): así no choca con el
    * cierre del navegador, que también va en él.
    */
   private static void ejecutar(String js, Permisos.Papel para) {
      net.minecraft.class_310.method_1551().execute(() -> ejecutarYa(js, para));
   }

   private static void ejecutarYa(String js, Permisos.Papel para) {
      com.cinemamod.mcef.MCEFBrowser n = Navegador.actual();
      if (n == null) {
         return;
      }
      String url = n.getURL();
      if (para != null && para == Permisos.destino(url)) {
         n.executeJavaScript(js, url, 0);
      }
   }

   /** true si la URL es de lobosmon.es (y por https). */
   static boolean nuestro(String url) {
      return Permisos.nuestro(url) || "https://lobosmon.es".equals(url);
   }

   /** Contesta el mod (origen sellado). */
   private static final org.cef.handler.CefResourceRequestHandler SERVIR = new org.cef.handler.CefResourceRequestHandlerAdapter() {
      @Override
      public org.cef.handler.CefResourceHandler getResourceHandler(CefBrowser b, CefFrame f, org.cef.network.CefRequest req) {
         return new RespuestaCef();
      }
   };

   /** Se cancela antes de salir. */
   private static final org.cef.handler.CefResourceRequestHandler CANCELAR = new org.cef.handler.CefResourceRequestHandlerAdapter() {
      @Override
      public boolean onBeforeResourceLoad(CefBrowser b, CefFrame f, org.cef.network.CefRequest req) {
         return true;
      }
   };

   /**
    * Quién contesta una petición de nuestro navegador:
    *   al host sellado: el mod, si la pide la propia página sellada o es la navegación del marco principal; si no, nada;
    *   desde la página sellada a cualquier otro host: cancelada (las navegaciones del marco principal las decide
    *   onBeforeBrowse); data: y blob: no salen a la red;
    *   el resto: a la red (null = CEF) solo si el destino está en la lista blanca de Sellado.permitida (lobosmon.es y
    *   el WebSocket del worker del clan); cualquier otro host se cancela. MCEF arranca CEF con --disable-web-security
    *   (CefUtil.init de MCEF, no este mod): quien limita adónde llega la página es este filtro.
    */
   static org.cef.handler.CefResourceRequestHandler recursos(CefBrowser b, CefFrame f, String url, boolean navegacion, String iniciador) {
      boolean principal = f == null || f.isMain();
      // 3-dic-2026: la decisión está en Sellado.quien (probada en PruebaSellado); manda el iniciador sobre la URL del marco
      switch (Sellado.quien(url, navegacion, principal, iniciador, f != null ? f.getURL() : null, b.getURL())) {
         case MOD:
            return SERVIR;
         case NADIE:
            if (Navegador.cargaNativa() && Permisos.nuestro(url)) {
               // justo tras una carga pedida por el mod, se cancela algo de lobosmon.es: la app remota puede no arrancar
               System.err.println("[Lobos nav] recurso cancelado " + sinConsulta(url) + " (navegacion=" + navegacion + ", principal="
                  + principal + ", iniciador=" + sinConsulta(iniciador) + ", marco=" + sinConsulta(f != null ? f.getURL() : null) + ")");
            }
            if (!Sellado.permitida(url) && ajenas < 40) {
               ajenas++; // un host que no es nuestro: se anota (pocas veces) para ver qué deja de cargarse
               System.err.println("[Lobos nav] destino fuera de la lista blanca, cancelado: " + sinConsulta(url) + " (navegacion="
                  + navegacion + ", iniciador=" + sinConsulta(iniciador) + ")");
            }
            return CANCELAR;
         default:
            return null;
      }
   }

   private static volatile int ajenas;

   /**
    * El navegador del mod solo carga lobosmon.es: se corta cualquier otra navegación (también en marcos)
    * y toda ventana emergente. Si es un enlace https que ha pulsado el jugador, se le ofrece abrirlo en
    * el navegador del sistema con la confirmación de Minecraft. Se pone una vez, antes de crear el navegador.
    */
   /** URL sin consulta ni hash (el billete de /entrar va en la consulta: nunca al log). */
   static String sinConsulta(String u) {
      if (u == null) {
         return "";
      }
      int i = u.indexOf('?'), j = u.indexOf('#');
      int k = i < 0 ? j : j < 0 ? i : Math.min(i, j);
      return k < 0 ? u : u.substring(0, k);
   }

   /** Errores y avisos de la página del mod y fallos de carga, a logs/latest.log («[Lobos web]»), para diagnosticar. */
   private static void instalarRegistro() {
      try {
         MCEF.getClient().addDisplayHandler(new org.cef.handler.CefDisplayHandlerAdapter() {
            @Override
            public boolean onConsoleMessage(CefBrowser b, org.cef.CefSettings.LogSeverity nivel, String msg, String fuente, int linea) {
               if (b != null && b == Navegador.actual() && nivel != null
                  && nivel.ordinal() >= org.cef.CefSettings.LogSeverity.LOGSEVERITY_WARNING.ordinal()) {
                  String m = msg == null ? "" : msg.length() > 400 ? msg.substring(0, 400) + "…" : msg;
                  System.err.println("[Lobos web] " + nivel + " " + sinConsulta(fuente) + ":" + linea + " " + m);
               }
               return false;
            }
         });
         MCEF.getClient().addLoadHandler(new org.cef.handler.CefLoadHandlerAdapter() {
            @Override
            public void onLoadError(CefBrowser b, CefFrame f, org.cef.handler.CefLoadHandler.ErrorCode e, String texto, String url) {
               if (b != null && b == Navegador.actual() && e != org.cef.handler.CefLoadHandler.ErrorCode.ERR_ABORTED) {
                  System.err.println("[Lobos web] carga fallida " + e + " " + sinConsulta(url) + " (" + texto + ")");
               }
            }
         });
      } catch (Throwable t) {
         System.err.println("[Lobos] sin registro de la web: " + t);
      }
   }

   /** Traza de una navegación del marco principal que se corta (sin consulta ni hash: el billete nunca va al log). */
   private static void cortada(CefBrowser b, String url, String motivo, boolean gesto, boolean redireccion) {
      String desde;
      try {
         desde = sinConsulta(b.getURL());
      } catch (Throwable e) {
         desde = "?";
      }
      System.err.println("[Lobos nav] navegación cortada (" + motivo + "): " + sinConsulta(url) + " desde " + desde + " gesto=" + gesto
         + " redireccion=" + redireccion + " cargaNativa=" + Navegador.cargaNativa());
   }

   static void cerrarNavegador() {
      if (cerrado) {
         return;
      }
      try {
         org.cef.CefClient c = MCEF.getClient().getHandle();
         instalarRegistro();
         c.addRequestHandler(new org.cef.handler.CefRequestHandlerAdapter() {
            @Override
            public boolean onBeforeBrowse(CefBrowser b, CefFrame f, org.cef.network.CefRequest req, boolean gesto, boolean redireccion) {
               if (b == null || b != Navegador.actual()) {
                  return false; // solo nuestro navegador (otros mods pueden usar MCEF para lo suyo)
               }
               String url = req != null ? req.getURL() : null;
               boolean principal = f == null || f.isMain();
               if (Permisos.sellado(url)) {
                  boolean corta = !(principal && Permisos.paginaSellada(url)); // el chat sellado: solo arriba y solo /chat/
                  if (corta && principal) {
                     cortada(b, url, "sellado fuera de /chat/", gesto, redireccion);
                  }
                  return corta;
               }
               if (Permisos.sellado(b.getURL())) {
                  // desde el chat sellado solo se sale cuando lo pide el mod (pestaña, app.ir…), nunca por la página
                  if (principal && nuestro(url) && Navegador.cargaNativa()) {
                     return false;
                  }
                  if (principal) {
                     cortada(b, url, nuestro(url) ? "salida del sellado sin orden del mod" : "salida del sellado a otro sitio", gesto, redireccion);
                  }
                  if (gesto && principal) {
                     OpsSesion.abrirFuera(url);
                  }
                  return true;
               }
               if (nuestro(url) || url != null && !principal && (url.equals("about:blank") || url.equals("about:srcdoc"))) {
                  return false;
               }
               if (principal) {
                  cortada(b, url, "no es lobosmon.es", gesto, redireccion);
               }
               if (gesto && principal) {
                  OpsSesion.abrirFuera(url);
               }
               return true; // cortado
            }

            @Override
            public org.cef.handler.CefResourceRequestHandler getResourceRequestHandler(CefBrowser b, CefFrame f,
                  org.cef.network.CefRequest req, boolean navegacion, boolean descarga, String iniciador, org.cef.misc.BoolRef sinDefecto) {
               if (b == null || b != Navegador.actual() || req == null) {
                  return null;
               }
               return recursos(b, f, req.getURL(), navegacion, iniciador);
            }
         });
         c.addLifeSpanHandler(new org.cef.handler.CefLifeSpanHandlerAdapter() {
            @Override
            public boolean onBeforePopup(CefBrowser b, CefFrame f, String destino, String nombre) {
               if (b == null || b != Navegador.actual()) {
                  return false;
               }
               OpsSesion.abrirFuera(destino); // un enlace con target=_blank: nunca se abre otra ventana dentro del juego
               return true;
            }
         });
         cerrado = true;
      } catch (Throwable e) {
         System.err.println("[Lobos] No se pudo cerrar el navegador a lobosmon.es: " + e);
      }
   }
}
