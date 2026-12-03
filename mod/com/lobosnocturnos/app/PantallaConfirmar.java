package com.lobosnocturnos.app;

import com.lobosnocturnos.puente.Confirmacion;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_332;
import net.minecraft.class_437;

/**
 * Confirmación nativa de un comando que pide la web (revisión de Diosesmon, 3-dic-2026). Es una pantalla de Minecraft,
 * no web: la página no la pinta, no la ve y no puede pulsarla (mientras está abierta, la app no recibe ratón ni teclas).
 * Enseña el comando EXACTO que se va a mandar, entero y literal (en varias líneas si es largo), con «Enviar» y
 * «Cancelar». Solo el clic del jugador en «Enviar» lo manda; Esc, «Cancelar», quitar la pantalla o 30 s sin decidir lo
 * cancelan. Ninguna tecla acepta (ni Intro ni espacio: el jugador puede estar escribiendo en la web cuando aparece) y
 * «Enviar» tarda 0,8 s en activarse, para que un clic que iba a la web no acepte sin querer. Al cerrar se vuelve a la app.
 */
public final class PantallaConfirmar extends class_437 {
   private static final long ACTIVAR_MS = 800L;
   private static final long CADUCA_MS = 30_000L;
   private static final int ANCHO_MAX = 340;
   private static final int LINEA = 11;
   private static final String TITULO = "¿Enviar este comando al servidor?";
   private static final String EXPLICA = "Lo pide la app de Lobos Nocturnos. Se mandará en tu nombre, exactamente así:";
   private static final String AVISO = "Si no lo has pedido tú, cancela.";

   private final class_437 padre;
   private final Confirmacion.Pendiente pendiente;
   private final long desde = System.currentTimeMillis();
   private List<String> explica = List.of();
   private List<String> lineas = List.of();
   private int x0, y0, ancho, alto;
   private final int[] bEnviar = new int[4];
   private final int[] bCancelar = new int[4];
   private boolean hecho;

   private PantallaConfirmar(class_437 padre, Confirmacion.Pendiente pendiente) {
      super(class_2561.method_43470("Confirmar comando"));
      this.padre = padre;
      this.pendiente = pendiente;
   }

   /** La pone el arranque: desde entonces Confirmacion abre esta pantalla. */
   public static void registrar() {
      Confirmacion.pantalla(PantallaConfirmar::abrir);
   }

   private static boolean abrir(Confirmacion.Pendiente p) {
      class_310 mc = class_310.method_1551();
      if (mc.field_1724 == null) {
         return false;
      }
      mc.method_1507(new PantallaConfirmar(mc.field_1755, p));
      return true;
   }

   @Override
   protected void method_25426() {
      this.ancho = Math.max(120, Math.min(ANCHO_MAX, this.field_22789 - 24));
      int dentro = this.ancho - 20;
      this.explica = Confirmacion.partir(EXPLICA, this.field_22793::method_1727, dentro);
      // el comando entero, sin recortar: las líneas que hagan falta (256 caracteres caben de sobra)
      this.lineas = new ArrayList<>(Confirmacion.partir(this.pendiente.texto(), this.field_22793::method_1727, dentro - 10));
      this.alto = 14 + LINEA + 6 + this.explica.size() * LINEA + 6 + this.lineas.size() * LINEA + 10 + 6 + LINEA + 10 + 20 + 12;
      this.x0 = (this.field_22789 - this.ancho) / 2;
      this.y0 = Math.max(4, (this.field_22790 - this.alto) / 2);
      int by = this.y0 + this.alto - 32;
      int bw = (this.ancho - 30) / 2;
      poner(this.bCancelar, this.x0 + 10, by, bw);
      poner(this.bEnviar, this.x0 + 20 + bw, by, bw);
   }

   private static void poner(int[] b, int x, int y, int w) {
      b[0] = x;
      b[1] = y;
      b[2] = x + w;
      b[3] = y + 20;
   }

   private boolean activo() {
      return System.currentTimeMillis() - this.desde >= ACTIVAR_MS;
   }

   private static boolean en(int[] b, double x, double y) {
      return x >= b[0] && x < b[2] && y >= b[1] && y < b[3];
   }

   @Override
   public void method_25394(class_332 ctx, int mx, int my, float delta) {
      ctx.method_25294(0, 0, this.field_22789, this.field_22790, 0xD0000000);
      ctx.method_25294(this.x0 - 1, this.y0 - 1, this.x0 + this.ancho + 1, this.y0 + this.alto + 1, 0xFF8E5CF0);
      ctx.method_25294(this.x0, this.y0, this.x0 + this.ancho, this.y0 + this.alto, 0xFF15121C);
      int x = this.x0 + 10;
      int y = this.y0 + 14;
      ctx.method_51433(this.field_22793, TITULO, x, y, 0xFFFFFFFF, false);
      y += LINEA + 6;
      for (String l : this.explica) {
         ctx.method_51433(this.field_22793, l, x, y, 0xFFB9B4C6, false);
         y += LINEA;
      }
      y += 6;
      int cajaAlto = this.lineas.size() * LINEA + 10;
      ctx.method_25294(x, y, this.x0 + this.ancho - 10, y + cajaAlto, 0xFF000000);
      int ty = y + 6;
      for (String l : this.lineas) {
         ctx.method_51433(this.field_22793, l, x + 5, ty, 0xFFFFE27A, false);
         ty += LINEA;
      }
      y += cajaAlto + 6;
      ctx.method_51433(this.field_22793, AVISO, x, y, 0xFFB9B4C6, false);
      boton(ctx, this.bCancelar, "Cancelar", true, en(this.bCancelar, mx, my), 0xFF3A3546);
      long falta = ACTIVAR_MS - (System.currentTimeMillis() - this.desde);
      boton(ctx, this.bEnviar, "Enviar", falta <= 0L, en(this.bEnviar, mx, my), 0xFF2E7D4F);
   }

   private void boton(class_332 ctx, int[] b, String texto, boolean activo, boolean encima, int color) {
      ctx.method_25294(b[0], b[1], b[2], b[3], !activo ? 0xFF24212C : encima ? color | 0xFF404040 : color);
      ctx.method_51433(this.field_22793, texto, (b[0] + b[2] - this.field_22793.method_1727(texto)) / 2, b[1] + 6,
         activo ? 0xFFFFFFFF : 0xFF77738A, false);
   }

   @Override
   public boolean method_25402(double x, double y, int boton) {
      if (boton == 0 && en(this.bCancelar, x, y)) {
         decidir(false);
      } else if (boton == 0 && en(this.bEnviar, x, y) && activo()) {
         decidir(true);
      }
      return true;
   }

   @Override
   public boolean method_25404(int tecla, int scan, int mods) {
      if (tecla == 256) { // Esc: cancela. Ninguna otra tecla hace nada (ni Intro ni espacio aceptan)
         decidir(false);
      }
      return true;
   }

   @Override
   public void method_25393() {
      if (!this.hecho && System.currentTimeMillis() - this.desde > CADUCA_MS) {
         decidir(false);
      }
   }

   /** Una sola decisión; después se vuelve a la pantalla de antes (la app). */
   private void decidir(boolean enviar) {
      if (this.hecho) {
         return;
      }
      this.hecho = true;
      if (enviar) {
         this.pendiente.aceptar();
      } else {
         this.pendiente.cancelar();
      }
      if (this.field_22787 != null && this.field_22787.field_1755 == this) {
         this.field_22787.method_1507(this.padre);
      }
   }

   @Override
   public void method_25419() {
      decidir(false);
   }

   /** La pantalla se quita por lo que sea (otra encima, salir del mundo) sin haber decidido: cancelado. */
   @Override
   public void method_25432() {
      if (!this.hecho) {
         this.hecho = true;
         this.pendiente.cancelar();
      }
      super.method_25432();
   }

   @Override
   public boolean method_25421() {
      return false;
   }
}
