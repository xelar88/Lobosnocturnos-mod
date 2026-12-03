package com.lobosnocturnos.app;

import com.cinemamod.mcef.MCEF;
import com.cinemamod.mcef.MCEFBrowser;
import com.lobosnocturnos.nucleo.PantallaFina;
import com.lobosnocturnos.nucleo.PulsoWeb;
import com.lobosnocturnos.puente.OpsApp;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.class_286;
import net.minecraft.class_287;
import net.minecraft.class_289;
import net.minecraft.class_290;
import net.minecraft.class_293;
import net.minecraft.class_332;
import net.minecraft.class_757;
import org.joml.Matrix4f;

/**
 * El único navegador del mod, con presupuesto (parte 09, 5.2): se crea la primera vez, se oculta al cerrar la
 * pantalla (no pinta ni gasta en segundo plano), se cierra del todo tras 10 min sin abrirse y nunca se
 * renderiza a más de 1920 píxeles de ancho (por encima se estira la textura). Solo lo usa el receptor.
 *
 * 6.1.0 (revisión de Diosesmon, 3-dic-2026): esos 10 min el navegador sigue vivo solo para abrir rápido. Con la pantalla
 * cerrada la página no puede pedir nada al puente (OpsSesion.siCerrada: ni PC, ni equipo, ni inventario, ni historial)
 * ni recibe eventos (Eventos.abierta), y solo llega a nuestros hosts (Sellado.permitida). Al salir de DiosesMon o
 * retirar el consentimiento se cierra del todo (PantallaApp.cerrarNavegador).
 *
 * Tamaño (6.0.3): CEF pinta 1 px de CSS = 1 px del navegador, así que sin más la web salía a la mitad que la interfaz
 * de Minecraft (texto de 12-15 px reales junto a letra de 24-32). Ahora se aplica zoom de página: «Auto» = escala de
 * interfaz de Minecraft / 2 (entre 1 y 2,5), o el % elegido en Ajustes › General › Tamaño de la app; si la textura
 * ya va estirada (ventanas de más de 1920 px de ancho), ese estirado cuenta. CEF convierte solo las coordenadas del
 * ratón: la entrada no cambia.
 */
public final class Navegador {
   public static final int TOPE_ANCHO = 1920;
   static final long CIERRE_MS = 10 * 60_000L;
   private static volatile MCEFBrowser nav; // lo leen también los hilos de CEF (puente, cierre del navegador)
   private static int[] tamano;
   private static boolean aLaVista;
   private static boolean ocultaCef;
   private static long ocultoDesde;
   /** Píxeles reales por píxel del navegador (más de 1 cuando la textura se estira por el tope de 1920). */
   private static double estirado = 1D;
   private static double zoomPuesto = Double.NaN;
   private static long zoomPagina = -1L;
   private static int zoomTicks;

   private Navegador() {
   }

   /** El navegador (o null si no se ha creado o se cerró por inactividad). */
   public static MCEFBrowser actual() {
      return nav;
   }

   /** Crea el navegador en url (con el puente puesto). Lanza si MCEF no puede crearlo. */
   static MCEFBrowser crear(String url) {
      Puente.instalar();
      OpsApp.paginaNueva();
      LienzoCef l = LienzoCef.crear(url); // como MCEF.createBrowser, pero sin subir cuadros con la pantalla cerrada
      nav = l;
      try {
         l.arrancar();
      } catch (RuntimeException | Error e) {
         nav = null;
         throw e;
      }
      tamano = null;
      ocultaCef = false;
      zoomPuesto = Double.NaN;
      return nav;
   }

   /** Carga otra URL en el mismo navegador (entrar de nuevo con un billete, o el chat sellado). */
   static void cargar(String url) {
      if (nav != null) {
         OpsApp.paginaNueva();
         // salir del chat sellado solo vale si lo pide el mod; 3-dic-2026: la ventana solo al ir a la app remota (al cargar
         // el chat sellado no hace falta, y dejarla abierta permitiría a la página salir de él esos 10 s)
         cargaNativaHasta = com.lobosnocturnos.puente.Permisos.sellado(url) ? 0L : System.currentTimeMillis() + 10_000L;
         String desde;
         try {
            desde = Puente.sinConsulta(nav.getURL());
         } catch (Throwable e) {
            desde = "?";
         }
         System.err.println("[Lobos nav] cargar " + Puente.sinConsulta(url) + " desde " + desde + " cargaNativa=" + cargaNativa());
         nav.loadURL(url);
      } else {
         System.err.println("[Lobos nav] cargar " + Puente.sinConsulta(url) + ": no hay navegador");
      }
   }

   private static volatile long cargaNativaHasta;

   /** true unos segundos tras cargar() (cuenta también la redirección de /entrar a /app2/). */
   static boolean cargaNativa() {
      return System.currentTimeMillis() < cargaNativaHasta;
   }

   /** true si el navegador enseña ahora el chat sellado. */
   public static boolean enSellado() {
      MCEFBrowser n = nav;
      return n != null && com.lobosnocturnos.puente.Permisos.sellado(n.getURL());
   }

   /**
    * Ajusta el tamaño del navegador a una zona de w × h unidades finas. Devuelve los píxeles del navegador por
    * unidad (con el tope de 1920 de ancho puede ser menos que los píxeles reales: la textura se estira).
    */
   static double ajustar(int w, int h) {
      int e = PantallaFina.pixelesPorUnidad();
      double k = e;
      int rw = Math.max(1, w * e), rh = Math.max(1, h * e);
      if (rw > TOPE_ANCHO) {
         k = e * (TOPE_ANCHO / (double) rw);
         rw = TOPE_ANCHO;
         rh = Math.max(1, (int) Math.round(h * k));
      }
      estirado = e / k;
      int[] t = tamano;
      if (nav != null && (t == null || rw != t[0] || rh != t[1])) {
         nav.resize(rw, rh);
         tamano = new int[]{rw, rh};
      }
      ponerZoom(false);
      return k;
   }

   /** La pantalla que lo enseña se abre o se quita. Oculto, CEF deja de pintar (si el CEF lo respeta: F0-22). */
   static void mostrar(boolean si) {
      aLaVista = si;
      if (!si) {
         ocultoDesde = System.currentTimeMillis();
      }
      if (nav == null) {
         return;
      }
      nav.setFocus(si);
      if (nav instanceof LienzoCef l) {
         l.ocultar(!si);
      }
      if (si && !ocultaCef) {
         return;
      }
      try {
         nav.setWindowVisibility(si);
         ocultaCef = !si;
      } catch (Throwable e) {
         // un CEF sin esta llamada sigue igual que antes (solo pierde el ahorro)
      }
   }

   /** Zoom que toca ahora (factor, 1 = 100 %). */
   public static double zoomDeseado() {
      int t = com.lobosnocturnos.nucleo.Preferencias.tamApp();
      double objetivo;
      if (t == 0) {
         double g = net.minecraft.class_310.method_1551().method_22683().method_4495();
         objetivo = Math.max(1D, Math.min(2.5D, g / 2D));
      } else {
         objetivo = t / 100D;
      }
      return Math.max(0.5D, Math.min(3D, objetivo / Math.max(1D, estirado)));
   }

   /** Aplica el zoom si ha cambiado (escala, opción) o si la página es nueva (CEF lo pierde al navegar a veces). */
   private static void ponerZoom(boolean forzar) {
      MCEFBrowser n = nav;
      if (n == null) {
         return;
      }
      double z = zoomDeseado();
      long pagina = OpsApp.lista();
      if (!forzar && Math.abs(z - zoomPuesto) < 0.001D && pagina == zoomPagina) {
         return;
      }
      try {
         n.setZoomLevel(Math.log(z) / Math.log(1.2D)); // nivel de Chromium: 1,2^nivel
         zoomPuesto = z;
         zoomPagina = pagina;
      } catch (Throwable e) {
         zoomPuesto = z; // un CEF sin zoom sigue como antes
         zoomPagina = pagina;
         System.err.println("[Lobos] No se pudo poner el zoom del navegador: " + e);
      }
   }

   /** Tick del cliente: tras 10 min sin abrirse, se cierra y libera memoria. Al abrir se vuelve a crear. */
   public static void tick() {
      if (nav != null && aLaVista && ++zoomTicks % 10 == 0) {
         ponerZoom(false);
      }
      if (nav != null && !aLaVista && System.currentTimeMillis() - ocultoDesde > CIERRE_MS) {
         cerrar();
      }
   }

   static void cerrar() {
      MCEFBrowser n = nav;
      nav = null;
      tamano = null;
      ocultaCef = false;
      zoomPuesto = Double.NaN;
      PulsoWeb.parar(); // sin página no hay quien pinte los canales: el chat de Minecraft vuelve a enseñarlo todo
      OpsApp.paginaNueva();
      if (n != null) {
         try {
            n.close();
         } catch (Throwable e) {
            System.err.println("[Lobos] No se pudo cerrar el navegador: " + e);
         }
      }
   }

   static boolean disponible() {
      return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("mcef");
   }

   static boolean listo() {
      return disponible() && MCEF.isInitialized();
   }

   /** Pinta la textura del navegador estirada entre (x0, y0) y (x1, y1). */
   static void pintar(class_332 ctx, int textura, int x0, int y0, int x1, int y1) {
      if (textura <= 0) {
         return;
      }
      Matrix4f m = ctx.method_51448().method_23760().method_23761();
      RenderSystem.setShader(class_757::method_34543);
      RenderSystem.setShaderTexture(0, textura);
      class_287 b = class_289.method_1348().method_60827(class_293.class_5596.field_27382, class_290.field_1575);
      b.method_22918(m, x0, y1, 0F).method_22913(0F, 1F).method_1336(255, 255, 255, 255);
      b.method_22918(m, x1, y1, 0F).method_22913(1F, 1F).method_1336(255, 255, 255, 255);
      b.method_22918(m, x1, y0, 0F).method_22913(1F, 0F).method_1336(255, 255, 255, 255);
      b.method_22918(m, x0, y0, 0F).method_22913(0F, 0F).method_1336(255, 255, 255, 255);
      class_286.method_43433(b.method_60800());
      RenderSystem.setShaderTexture(0, 0);
   }
}
