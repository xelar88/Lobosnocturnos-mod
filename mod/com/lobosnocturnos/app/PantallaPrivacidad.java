package com.lobosnocturnos.app;

import com.lobosnocturnos.chat.Presencia;
import com.lobosnocturnos.nucleo.BotonLobos;
import com.lobosnocturnos.nucleo.Paleta;
import com.lobosnocturnos.nucleo.Privacidad;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.class_2561;
import net.minecraft.class_332;
import net.minecraft.class_437;
import net.minecraft.class_5481;

/**
 * Pantalla NATIVA de privacidad (6.1.0, revisión de Diosesmon del 3-dic-2026, punto 6). No es web: la pinta Minecraft.
 *
 * Sin política aceptada enseña qué datos envía el mod y para qué, el enlace a la política pública, el aviso de que
 * aceptar incluye aparecer en el ranking del clan y los botones «Aceptar» y «No aceptar». Sale la primera vez que se va
 * a abrir la app o a enviar algo en Diosesmon (arranque.Entradas) y desde Ajustes › General › Privacidad. Hasta que no
 * se acepta, el mod no envía nada y la app no se abre.
 *
 * Con la política aceptada (desde Ajustes) sirve para leerla, retirar el consentimiento y pedir
 * el borrado de los datos (POST /privacidad/borrar).
 */
public final class PantallaPrivacidad extends class_437 {
   /** Lo que se envía, tal cual lo hace el código (Presencia, Puntos, ConexionClan, Medios, MiCara, Avistamientos). */
   static final String[] DATOS = {
      "Tu nick y una firma de esta instalación, para saber que eres tú.",
      "Que estás conectado, con qué versión del mod y en qué clan (presencia).",
      "Tu tiempo de juego: días y minutos.",
      "Los Pokémon salvajes y entrenadores que derrotas (especie y nivel), para los puntos.",
      "Lo que escribes en el chat del clan, y las imágenes y vídeos que subas.",
      "La cara de tu skin, para tu avatar.",
      "Los salvajes que ves, solo si lo activas aparte en Ajustes › Recolector.",
   };
   static final String INTRO = "Lobos Nocturnos solo funciona en Diosesmon. Si aceptas, envía estos datos al servidor del clan "
      + "(lobosmon.es y su servicio en Cloudflare):";
   static final String PARA_QUE = "Se usan para la app del clan, los puntos y el chat. Aceptar la política es obligatorio para usar el mod: sin "
      + "aceptarla queda desactivado entero (app, chat, avisos y PC) y no envía nada. Dudas: Discord xelar88 (Rosado).";
   static final String DESPUES = "Puedes retirar el consentimiento o pedir el borrado de tus datos cuando quieras en "
      + "Ajustes › General › Privacidad.";

   private final class_437 padre;
   /** Qué hacer tras «Aceptar» (abrir la app); null = volver a la pantalla anterior. */
   private final Runnable alAceptar;
   private boolean ranking;
   private String estado;
   private int colorEstado = Paleta.APAGADO;
   private long confirmarBorradoHasta;
   private boolean borrando;

   public PantallaPrivacidad(class_437 padre, Runnable alAceptar) {
      super(class_2561.method_43470("Privacidad de Lobos Nocturnos"));
      this.padre = padre;
      this.alAceptar = alAceptar;
      this.ranking = Privacidad.ranking();
   }

   private int ancho() {
      return Math.min(360, this.field_22789 - 24);
   }

   @Override
   protected void method_25426() {
      int cx = this.field_22789 / 2;
      int y = this.field_22790 - 28;
      this.method_37063(new BotonLobos(cx - 164, y - 24, 328, 20, "Leer la política completa", b -> politica(), false));
      if (Privacidad.aceptada()) {
         this.method_37063(new BotonLobos(cx - 164, y, 104, 20, "Retirar permiso", b -> retirar(), false));
         BotonLobos borrar = new BotonLobos(cx - 56, y, 112, 20, borrarTexto(), b -> borrar(), false);
         borrar.field_22763 = !this.borrando;
         this.method_37063(borrar);
         this.method_37063(new BotonLobos(cx + 60, y, 104, 20, "Volver", b -> volver(), true));
      } else {
         this.method_37063(new BotonLobos(cx - 164, y, 160, 20, "No aceptar", b -> rechazar(), false));
         this.method_37063(new BotonLobos(cx + 4, y, 160, 20, "Aceptar", b -> aceptar(), true));
      }
   }

   private String borrarTexto() {
      return this.borrando ? "Borrando…" : System.currentTimeMillis() < this.confirmarBorradoHasta ? "¿Seguro? Pulsa otra vez" : "Borrar mis datos";
   }

   private void decir(String t, int color) {
      this.estado = t;
      this.colorEstado = color;
   }

   /** La política pública, fuera del juego, con la confirmación de enlaces de Minecraft. */
   private void politica() {
      net.minecraft.class_407.method_49623(this, Privacidad.URL_POLITICA);
   }

   private void aceptar() {
      Privacidad.aceptar(true);
      Presencia.privacidadCambiada(); // POST /privacidad {version, ranking} al worker
      if (this.alAceptar != null) {
         this.field_22787.method_1507(this.padre);
         this.alAceptar.run();
      } else {
         volver();
      }
   }

   private void rechazar() {
      if (!Privacidad.aceptada()) {
         Privacidad.rechazar();
      }
      volver();
   }

   private void retirar() {
      Presencia.retirarPrivacidad();
      PantallaApp.cerrarNavegador();
      this.ranking = false;
      decir("Consentimiento retirado: el mod queda desactivado y no envía nada. Tus datos guardados siguen ahí hasta que pidas el borrado.", Paleta.AMBAR);
      this.method_41843();
   }

   private void borrar() {
      if (this.borrando) {
         return;
      }
      if (!Presencia.enDiosesmon()) {
         decir("Para pedir el borrado tienes que estar conectado a Diosesmon.", Paleta.AMBAR);
         return;
      }
      if (System.currentTimeMillis() >= this.confirmarBorradoHasta) {
         this.confirmarBorradoHasta = System.currentTimeMillis() + 6000L;
         decir("Se borrarán todos tus datos del servidor del clan (puntos, tiempo de juego, perfil) y se retirará el consentimiento.", Paleta.AMBAR);
         this.method_41843();
         return;
      }
      this.confirmarBorradoHasta = 0L;
      this.borrando = true;
      decir("Pidiendo el borrado…", Paleta.APAGADO);
      this.method_41843();
      Presencia.pedirBorrado(ok -> {
         this.borrando = false;
         if (ok) {
            PantallaApp.cerrarNavegador();
            this.ranking = false;
            decir("Datos borrados y consentimiento retirado. El mod ya no envía nada.", Paleta.VERDE);
         } else {
            decir("No se pudo pedir el borrado (sin conexión o el servidor no contesta). Prueba otra vez en un rato.", Paleta.AMBAR);
         }
         if (this.field_22787 != null && this.field_22787.field_1755 == this) {
            this.method_41843();
         }
      });
   }

   private void volver() {
      this.field_22787.method_1507(this.padre);
   }

   @Override
   public void method_25419() {
      // Esc: como «No aceptar» si aún no se había decidido nada; con la política aceptada, solo vuelve
      if (!Privacidad.aceptada() && !Privacidad.rechazada()) {
         Privacidad.rechazar();
      }
      volver();
   }

   @Override
   public void method_25393() {
      // el «¿Seguro?» del borrado caduca solo
      if (this.confirmarBorradoHasta != 0L && System.currentTimeMillis() >= this.confirmarBorradoHasta) {
         this.confirmarBorradoHasta = 0L;
         this.method_41843();
      }
   }

   private List<class_5481> partir(String t, int w) {
      return this.field_22793.method_1728(class_2561.method_43470(t), Math.max(40, w));
   }

   @Override
   public void method_25394(class_332 ctx, int mx, int my, float delta) {
      super.method_25394(ctx, mx, my, delta);
      int w = ancho();
      int x = (this.field_22789 - w) / 2;
      List<Object[]> lineas = new ArrayList<>(); // {texto partido, color, sangría}; null = hueco
      if (Privacidad.aceptada()) {
         for (class_5481 l : partir("Has aceptado la política de privacidad (versión " + Privacidad.VERSION + "). Mientras estás en Diosesmon, "
            + "el mod envía al servidor del clan (lobosmon.es y su servicio en Cloudflare):", w)) {
            lineas.add(new Object[]{l, Paleta.TITULO, 0});
         }
      } else {
         for (class_5481 l : partir(INTRO, w)) {
            lineas.add(new Object[]{l, Paleta.TITULO, 0});
         }
      }
      for (String d : DATOS) {
         for (class_5481 l : partir("· " + d, w - 8)) {
            lineas.add(new Object[]{l, Paleta.CUERPO, 8});
         }
      }
      lineas.add(null);
      for (class_5481 l : partir(PARA_QUE, w)) {
         lineas.add(new Object[]{l, Paleta.CUERPO, 0});
      }
      lineas.add(null);
      for (class_5481 l : partir("Aceptar incluye aparecer en el ranking de puntos del clan, que es público (nick y puntos). " + DESPUES, w)) {
         lineas.add(new Object[]{l, Paleta.APAGADO, 0});
      }
      if (this.estado != null) {
         lineas.add(null);
         for (class_5481 l : partir(this.estado, w)) {
            lineas.add(new Object[]{l, this.colorEstado, 0});
         }
      }
      int libre = this.field_22790 - 60 - 26;
      int paso = lineas.size() * 10 > libre ? 9 : 10;
      int y = Math.max(22, 26 + (libre - lineas.size() * paso) / 2);
      String tit = "Privacidad de Lobos Nocturnos";
      ctx.method_51433(this.field_22793, tit, (this.field_22789 - this.field_22793.method_1727(tit)) / 2, Math.max(6, y - 16), Paleta.TITULO, false);
      for (Object[] l : lineas) {
         if (l != null) {
            ctx.method_51430(this.field_22793, (class_5481) l[0], x + (Integer) l[2], y, (Integer) l[1], false);
         }
         y += l == null ? paso / 2 : paso;
      }
   }
}
