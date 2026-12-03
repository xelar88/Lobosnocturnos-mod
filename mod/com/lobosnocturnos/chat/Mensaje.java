package com.lobosnocturnos.chat;

/**
 * Una linea ya interpretada. Inmutable salvo el momento de creacion.
 * `etiquetaClan` solo se rellena en la alianza (p. ej. "Aullido"); en el resto va vacia.
 */
public final class Mensaje {
   private static final java.util.concurrent.atomic.AtomicLong SEQ = new java.util.concurrent.atomic.AtomicLong();
   /** Identificador de la sesión de juego (no se guarda): evita duplicar entre evento e historial en la web. */
   public final String id;
   public final String autor;
   public final String texto;
   public final long momento;
   public final boolean propio;
   public final String rango;        // null si no se detecto
   public final String etiquetaClan; // "" salvo mensajes de otro clan en la alianza

   public Mensaje(String autor, String texto, boolean propio, String rango, String etiquetaClan) {
      this(autor, texto, propio, rango, etiquetaClan, System.currentTimeMillis());
   }

   public Mensaje(String autor, String texto, boolean propio, String rango, String etiquetaClan, long momento) {
      this.autor = autor == null ? "?" : autor;
      this.texto = texto == null ? "" : texto;
      this.propio = propio;
      this.rango = rango;
      this.etiquetaClan = etiquetaClan == null ? "" : etiquetaClan;
      this.momento = momento;
      this.id = momento + "-" + SEQ.incrementAndGet();
   }
}
