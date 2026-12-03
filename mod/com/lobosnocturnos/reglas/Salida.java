package com.lobosnocturnos.reglas;

import com.google.gson.JsonObject;

/**
 * Lo que el motor necesita del juego para aplicar los efectos. En el juego lo da chat.SalidaJuego; en las pruebas, una
 * falsa que apunta lo que pasa. Así Reglas no toca Minecraft y se prueba en el VPS.
 */
public interface Salida {
   /** Tu nick, o null. */
   String yo();

   /** "diosesmon", "otro", "local" o null. */
   String servidor();

   /** Efecto guardar: historial y no leídos (Bandeja) y el evento chat de 6.0.3. */
   void guardar(String canal, String con, String texto, boolean propio, String rango, String clan);

   /** Aviso en el HUD (panel o corto) con su sonido. true si se ha pintado en pantalla (para ocultar «hud»). */
   boolean aviso(Instancia i);

   /** Evento a la web (regla, lista, reglas, tpRespuesta, chatFallo). */
   void evento(String tipo, JsonObject datos);

   /** 3-dic-2026: igual, y soloChat = sale de un susurro (solo al chat sellado). */
   default void evento(String tipo, JsonObject datos, boolean soloChat) {
      evento(tipo, datos);
   }

   /** Manda un comando (sin barra) como si lo tecleara el jugador. false sin conexión. */
   boolean enviar(String comando);

   /** Abre el receptor en esa ruta («#/chat/susurros/nick»). */
   void abrir(String ruta);

   /** Efecto leido: da por leídos los avisos de esa categoría. */
   void leido(String cat);

   /** El jugador tiene la categoría en «Oculto». */
   boolean ocultarCat(String cat);

   /** La web ha dicho en los últimos 30 s que pinta esa categoría. */
   boolean pintaWeb(String cat);

   /** Aviso corto de respuesta a una acción del jugador (botón o tecla). */
   void corto(String cat, String titulo, String texto, boolean error);

   /** Ha cambiado una lista (la web: evento lista; el HUD y el tp de 6.0.3). */
   void lista(String lista);

   /** Ha cambiado el documento. */
   void documento(Motor m, String origen);

   Salida NULA = new Salida() {
      @Override
      public String yo() {
         return null;
      }

      @Override
      public String servidor() {
         return null;
      }

      @Override
      public void guardar(String canal, String con, String texto, boolean propio, String rango, String clan) {
      }

      @Override
      public boolean aviso(Instancia i) {
         return false;
      }

      @Override
      public void evento(String tipo, JsonObject datos) {
      }

      @Override
      public boolean enviar(String comando) {
         return false;
      }

      @Override
      public void abrir(String ruta) {
      }

      @Override
      public void leido(String cat) {
      }

      @Override
      public boolean ocultarCat(String cat) {
         return false;
      }

      @Override
      public boolean pintaWeb(String cat) {
         return false;
      }

      @Override
      public void corto(String cat, String titulo, String texto, boolean error) {
      }

      @Override
      public void lista(String lista) {
      }

      @Override
      public void documento(Motor m, String origen) {
      }
   };
}
