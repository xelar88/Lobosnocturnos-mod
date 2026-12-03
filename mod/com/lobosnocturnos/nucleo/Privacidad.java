package com.lobosnocturnos.nucleo;

/**
 * Consentimiento de privacidad (6.1.0, revisión de Diosesmon del 3-dic-2026). Punto único que consulta todo lo que sale
 * a la red: nada del mod envía datos al worker ni a lobosmon.es si el jugador no ha aceptado la política VERSION o si
 * no está en Diosesmon. Se guarda en config/lobosnocturnos.json (privacidadAceptada, rankingParticipa).
 */
public final class Privacidad {
   /** Versión de la política. Si cambia el texto de forma que haya que volver a aceptarla, se sube. */
   public static final int VERSION = 1;
   /** Política pública (se abre fuera del juego, con la confirmación de enlaces de Minecraft). */
   public static final String URL_POLITICA = "https://lobosmon.es/privacidad";

   private Privacidad() {
   }

   /** true solo si el jugador aceptó la política VERSION actual. */
   public static boolean aceptada() {
      return Preferencias.privacidadAceptada() == VERSION;
   }

   /** Aceptar la política incluye aparecer en el ranking del clan (decisión del clan, 3-dic-2026): no hay casilla aparte. */
   public static boolean ranking() {
      return aceptada();
   }

   /**
    * La comprobación que hace todo envío a la red: política aceptada Y conexión actual a Diosesmon (la misma
    * comprobación de presencia que usa el nick, Presencia.enDiosesmon). Vale desde cualquier hilo.
    */
   public static boolean puedeEnviar() {
      return aceptada() && com.lobosnocturnos.chat.Presencia.enDiosesmon();
   }

   /** Guarda la aceptación (pantalla nativa de privacidad). El aviso al worker lo hace quien llama. */
   public static void aceptar(boolean ranking) {
      Preferencias.ponerPrivacidad(VERSION, true);
   }

   /** Cambia solo la participación en el ranking (no hace nada si no hay política aceptada). */
   public static void ponerRanking(boolean ranking) {
      if (aceptada()) {
         Preferencias.ponerPrivacidad(VERSION, ranking);
      }
   }

   /** Retira el consentimiento: desde aquí el mod deja de enviar nada (y no vuelve a preguntar solo). */
   public static void retirar() {
      Preferencias.ponerPrivacidad(-VERSION, false);
   }

   /** «No aceptar» en la pantalla de privacidad: no se envía nada y no se vuelve a preguntar sola esta versión. */
   public static void rechazar() {
      Preferencias.ponerPrivacidad(-VERSION, false);
   }

   /** true si el jugador ya vio esta versión de la política y no la aceptó (o la retiró). */
   public static boolean rechazada() {
      return Preferencias.privacidadAceptada() == -VERSION;
   }
}
