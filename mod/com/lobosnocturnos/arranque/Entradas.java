package com.lobosnocturnos.arranque;

import com.lobosnocturnos.ajustes.PantallaAjustes;
import com.lobosnocturnos.app.PantallaApp;
import com.lobosnocturnos.chat.Presencia;
import com.lobosnocturnos.criadores.CriaClient;
import com.lobosnocturnos.nucleo.Medidor;
import com.lobosnocturnos.nucleo.Privacidad;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_437;

/**
 * Tabla única de puertas: teclas, comandos, el engranaje del PC y el puente pasan por aquí. Desde 6.0.0 todas
 * las puertas de la app abren el receptor (PantallaApp): no hay pantalla vieja ni interruptor. Siempre: sin
 * mundo no se abre nada; con la cuenta bloqueada no se abre el receptor; Ajustes vuelve a la pantalla desde la
 * que se abrió.
 */
public final class Entradas {
   public enum Destino { APP, WIKI, PERFIL, AJUSTES, AJUSTES_PC, RENDIMIENTO }

   /** Sección de la app pedida por comando: letras, números, guion y barra; nada más. */
   static final java.util.regex.Pattern SECCION = java.util.regex.Pattern.compile("[a-z0-9][a-z0-9/-]{0,39}");

   /** true si la capa del PC arrancó (lo pone LobosNocturnos). */
   static boolean pcActivo;

   private static Destino pendiente;
   private static String pendienteArg;

   private Entradas() {
   }

   /** Para comandos: se abre en el siguiente tick, cuando el chat ya se ha cerrado. */
   static void pedir(Destino d, String arg) {
      pendiente = d;
      pendienteArg = arg;
   }

   static void tick(class_310 mc) {
      if (pendiente != null) {
         Destino d = pendiente;
         String a = pendienteArg;
         pendiente = null;
         pendienteArg = null;
         abrir(d, a);
      }
      privacidad(mc);
   }

   /** true mientras se puede enviar (en DiosesMon y con la política aceptada): al dejar de serlo se tira todo. */
   private static boolean podia;
   /** La pantalla de privacidad (o su recordatorio) sale sola como mucho una vez por arranque del juego. */
   private static boolean preguntado;
   private static int ticksDentro;

   /**
    * 6.1.0 (revisión de Diosesmon, puntos 2 y 6), cada tick:
    *   al salir de DiosesMon (otro servidor, un mundo propio, el menú) o retirar el consentimiento se tiran los permisos
    *   que hay en memoria y se cierra el navegador;
    *   la primera vez que el mod iría a enviar algo en DiosesMon sin política aceptada (unos segundos después de entrar,
    *   sin otra pantalla abierta) sale la pantalla nativa de privacidad; si ya se dijo que no, solo una línea en el chat.
    */
   private static void privacidad(class_310 mc) {
      boolean puede = Privacidad.puedeEnviar();
      if (podia && !puede) {
         com.lobosnocturnos.chat.Medios.olvidarTodo();
         PantallaApp.cerrarNavegador();
      }
      podia = puede;
      if (puede || mc.field_1687 == null || mc.field_1724 == null || !Presencia.enDiosesmon()) {
         ticksDentro = 0;
         return;
      }
      if (preguntado || ++ticksDentro < 100 || mc.field_1755 != null) {
         return;
      }
      preguntado = true;
      if (Privacidad.rechazada()) {
         avisar(mc, "Lobos Nocturnos: no has aceptado la política de privacidad, así que el mod está desactivado. "
            + "Para verla y aceptarla, pulsa la tecla de Lobos Nocturnos o escribe /lobos. Dudas: Discord xelar88 (Rosado).", false);
      } else {
         mc.method_1507(new com.lobosnocturnos.app.PantallaPrivacidad(null, null));
      }
   }

   public static void abrir(Destino d, String arg) {
      class_310 mc = class_310.method_1551();
      if (mc == null || mc.field_1687 == null) {
         return;
      }
      class_437 desde = mc.field_1755;
      if (!Privacidad.aceptada()) {
         // sin la política aceptada no hay mod: cualquier entrada lleva a la pantalla de privacidad (o al aviso fuera de Diosesmon)
         com.lobosnocturnos.app.PantallaApp.abrir(null);
         return;
      }
      switch (d) {
         case RENDIMIENTO -> {
            boolean on = Medidor.alternar();
            avisar(mc, "Lobos Nocturnos: medidor de rendimiento " + (on ? "encendido" : "apagado") + ".", false);
         }
         case AJUSTES -> {
            if (desde instanceof PantallaAjustes) {
               return; // ya está abierta: no se apila otra encima
            }
            mc.method_1507(new PantallaAjustes(desde, null, pcActivo));
         }
         case AJUSTES_PC -> {
            if (!pcActivo) {
               return;
            }
            PantallaAjustes p = new PantallaAjustes(desde, PantallaAjustes.PC, true);
            p.alCerrar(CriaClient.salirTemporal(p));
         }
         case WIKI -> {
            if (!bloqueado(mc)) {
               String w = PantallaApp.ultimaWiki();
               PantallaApp.abrir(w != null ? w : "#/wiki"); // la wiki, donde la dejaste
            }
         }
         case PERFIL -> {
            if (!bloqueado(mc)) {
               PantallaApp.abrir(arg == null ? "#/perfil" : "#/perfil/de/" + arg.toLowerCase(java.util.Locale.ROOT));
            }
         }
         default -> {
            if (!bloqueado(mc)) {
               PantallaApp.abrir(arg == null || arg.isEmpty() ? null : "#/" + arg); // la web decide qué es cada sección
            }
         }
      }
   }

   private static boolean bloqueado(class_310 mc) {
      if (Presencia.bloqueado()) {
         avisar(mc, "Lobos Nocturnos esta desactivado para tu cuenta.", true);
         return true;
      }
      return false;
   }

   private static void avisar(class_310 mc, String t, boolean barra) {
      if (mc.field_1724 != null) {
         mc.field_1724.method_7353(class_2561.method_43470(t), barra);
      }
   }
}
