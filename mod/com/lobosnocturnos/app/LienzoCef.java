package com.lobosnocturnos.app;

import com.cinemamod.mcef.MCEF;
import com.cinemamod.mcef.MCEFBrowser;
import com.lobosnocturnos.nucleo.Medidor;
import java.awt.Rectangle;
import java.nio.ByteBuffer;
import org.cef.browser.CefBrowser;

/**
 * El navegador de MCEF con un ahorro (6.0.1): con la pantalla cerrada no se sube nada a la textura. MCEF copia cada
 * cuadro que pinta Chromium a la GPU en el hilo de render, y en Windows setWindowVisibility no para el pintado de un
 * navegador sin ventana: una página con animaciones (sprites WebP, CSS) seguía subiendo hasta 30 cuadros por
 * segundo durante los 10 min que el navegador vive oculto. Al volver a enseñarlo se pide un repintado entero
 * (invalidate) para que la textura no quede vieja. Se crea igual que MCEF.createBrowser.
 */
final class LienzoCef extends MCEFBrowser {
   private volatile boolean oculto;
   private volatile boolean saltado;
   /** El ratón está encima de la web: solo entonces manda ella en la forma del cursor. */
   private volatile boolean dentro;
   /** Forma GLFW que pide la web ahora (0 = la flecha del juego). */
   private volatile int forma;
   /** Cursores estándar ya creados (forma GLFW -> cursor; 0 si GLFW no pudo). Solo en el hilo del render. */
   private static final java.util.Map<Integer, Long> CURSORES = new java.util.HashMap<>();

   private LienzoCef(String url) {
      super(MCEF.getClient(), url, false);
   }

   static LienzoCef crear(String url) {
      if (!MCEF.isInitialized()) {
         throw new IllegalStateException("Chromium Embedded Framework was never initialized.");
      }
      LienzoCef b = new LienzoCef(url);
      // 1-dic-2026: Chromium cambia el cursor (la I de un campo de texto) también DESPUÉS de cerrar la pantalla, y se
      // quedaba la I en el juego. Con la pantalla cerrada no se le deja tocar el cursor.
      // 3-dic-2026: el cursor lo pone el mod, no MCEF. El de MCEF (MCEFBrowser.setCursor -> MCEF.getGLFWCursorHandle)
      // llama a glfwCreateStandardCursor(CefCursorType.glfwId) y ese id es 0 para la flecha (POINTER), la espera, la
      // ayuda…: «GL ERROR 65539: Invalid standard cursor 0x00000000» al abrir la app. Además escondía el cursor con
      // cursor:none y dejaba la mano o la I puestas si el cambio llegaba con el ratón ya fuera de la web.
      b.setCursorChangeListener(b::cursorDeLaWeb);
      b.setCloseAllowed();
      return b; // 6.1.0: lo arranca quien lo crea (arrancar), después de apuntarlo como el navegador del mod
   }

   /**
    * Empieza a cargar. Va aparte de crear (6.1.0): los manejadores de MCEF solo atienden a Navegador.actual(), y el
    * chat sellado no existe en internet: si la primera petición llegaba antes de apuntarlo, salía a la red y fallaba.
    */
   void arrancar() {
      this.createImmediately();
   }

   /** La pantalla que lo enseña se quita (true) o vuelve (false). */
   void ocultar(boolean si) {
      this.oculto = si;
      if (si) {
         this.dentro = false;
         flecha();
      }
      if (!si && this.saltado) {
         this.saltado = false;
         try {
            this.invalidate(); // repintado entero: lo que cambió mientras estaba oculto
         } catch (Throwable e) {
            System.err.println("[Lobos] No se pudo repintar el navegador: " + e);
         }
      }
   }

   /**
    * El ratón sale de la web (a la barra del mod o al cerrar): sin esto la web cree que sigue encima del último
    * botón o campo, que se queda iluminado y con su cursor (mano o I). 1-dic-2026.
    */
   void salirRaton() {
      try {
         this.dentro = false;
         this.sendMouseEvent(new org.cef.event.CefMouseEvent(org.cef.event.CefMouseEvent.MOUSE_EXIT, -1, -1, 0, 0, 0));
      } catch (Throwable e) {
         System.err.println("[Lobos] No se pudo avisar a la web de que el ratón salió: " + e);
      }
      flecha();
   }

   @Override
   public void sendMouseMove(int x, int y) {
      super.sendMouseMove(x, y);
      entrarRaton();
   }

   @Override
   public void sendMousePress(int x, int y, int boton) {
      super.sendMousePress(x, y, boton);
      entrarRaton();
   }

   /** El ratón vuelve a estar encima de la web: se pone la forma que ella tenía pedida (Chromium no la repite). */
   private void entrarRaton() {
      if (!this.dentro && !this.oculto) {
         this.dentro = true;
         enRender(this::aplicarCursor);
      }
   }

   /** Chromium cambia de cursor (tipo de CEF, cef_cursor_type_t). Puede llegar en cualquier hilo. */
   private void cursorDeLaWeb(int tipoCef) {
      this.forma = formaGlfw(tipoCef);
      enRender(this::aplicarCursor);
   }

   private void aplicarCursor() {
      if (this.oculto || !this.dentro) {
         return; // con la pantalla cerrada o el ratón en la barra del mod, la web no toca el cursor
      }
      poner(this.forma);
   }

   /**
    * Tipo de cursor de CEF -> forma estándar de GLFW, o 0 = la flecha del juego (no hace falta crear nada). Solo las
    * formas que GLFW tiene en todas partes; lo demás (espera, ayuda, zoom, prohibido, sin cursor…) es la flecha.
    */
   static int formaGlfw(int tipoCef) {
      return switch (tipoCef) {
         case 1 -> org.lwjgl.glfw.GLFW.GLFW_CROSSHAIR_CURSOR;        // CROSS
         case 2, 41, 42 -> org.lwjgl.glfw.GLFW.GLFW_HAND_CURSOR;     // HAND, GRAB, GRABBING
         case 3, 30 -> org.lwjgl.glfw.GLFW.GLFW_IBEAM_CURSOR;        // IBEAM, VERTICAL_IBEAM
         case 6, 13, 15, 18 -> org.lwjgl.glfw.GLFW.GLFW_HRESIZE_CURSOR; // EAST, WEST, EAST_WEST, COLUMN
         case 7, 10, 14, 19 -> org.lwjgl.glfw.GLFW.GLFW_VRESIZE_CURSOR; // NORTH, SOUTH, NORTH_SOUTH, ROW
         default -> 0;                                               // POINTER (0) y todo lo demás
      };
   }

   private static void enRender(Runnable r) {
      try {
         if (com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) {
            r.run();
         } else {
            net.minecraft.class_310.method_1551().execute(r);
         }
      } catch (Throwable ignored) {
      }
   }

   /** Pone el cursor de esa forma GLFW (0 = el del juego). Nunca crea un cursor con forma 0; cada forma, una vez. */
   private static void poner(int forma) {
      try {
         long cursor = 0L;
         if (forma != 0) {
            Long c = CURSORES.get(forma);
            if (c == null) {
               c = org.lwjgl.glfw.GLFW.glfwCreateStandardCursor(forma); // 0 si GLFW no puede: se queda la flecha
               CURSORES.put(forma, c);
            }
            cursor = c;
         }
         org.lwjgl.glfw.GLFW.glfwSetCursor(net.minecraft.class_310.method_1551().method_22683().method_4490(), cursor);
      } catch (Throwable ignored) {
      }
   }

   /** El cursor normal del juego (la flecha). */
   static void flecha() {
      try {
         org.lwjgl.glfw.GLFW.glfwSetCursor(net.minecraft.class_310.method_1551().method_22683().method_4490(), 0L);
      } catch (Throwable ignored) {
      }
   }

   @Override
   public void onPaint(CefBrowser b, boolean popup, Rectangle[] sucios, ByteBuffer buffer, int w, int h) {
      if (this.oculto) {
         this.saltado = true;
         return;
      }
      long t0 = Medidor.empieza();
      try {
         super.onPaint(b, popup, sucios, buffer, w, h);
      } finally {
         Medidor.fin(Medidor.Zona.CEF_SUBIDA, t0);
      }
   }
}
