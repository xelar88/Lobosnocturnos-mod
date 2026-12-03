package com.lobosnocturnos.puente;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Límites de frecuencia del puente: ventanas por clave (grupo y, si toca, canal). Un grupo puede tener
 * varios límites a la vez (p. ej. 5 en 5 s y 20 por minuto): o se cumplen todos o no se apunta el uso.
 */
public final class Ritmo {
   /** Como mucho "capacidad" usos en cualquier tramo de "ventanaMs". */
   public record Limite(int capacidad, long ventanaMs) {
   }

   /** Grupos fijos (los mismos números que las partes 06, 07 y 09 y que el worker). */
   public static final Map<String, Limite[]> GRUPOS = Map.ofEntries(
      Map.entry("barata", new Limite[]{new Limite(20, 1000)}),
      Map.entry("lectura", new Limite[]{new Limite(60, 3000)}),          // 20 por segundo de media, ráfaga de 60
      Map.entry("estado", new Limite[]{new Limite(10, 1000)}),
      Map.entry("efecto", new Limite[]{new Limite(2, 1000)}),
      Map.entry("abrir", new Limite[]{new Limite(1, 2000)}),
      Map.entry("enviar", new Limite[]{new Limite(5, 5000), new Limite(20, 60000)}),
      Map.entry("tp.pedir", new Limite[]{new Limite(1, 10000)}),
      Map.entry("tp.aceptar", new Limite[]{new Limite(1, 1000)}),
      Map.entry("tp.rechazar", new Limite[]{new Limite(1, 1000)}),        // 6.0.3
      Map.entry("tp.cancelar", new Limite[]{new Limite(1, 2000)}),        // 6.0.3
      Map.entry("aviso", new Limite[]{new Limite(10, 10000)}),            // 6.0.3: avisos del clan con la app cerrada
      Map.entry("adjuntar", new Limite[]{new Limite(1, 5000)}),
      Map.entry("sesion", new Limite[]{new Limite(1, 30000)}),
      // 6.1.0: chat sellado. clan.enviar por tipo (el worker pone además los suyos); aspecto.poner baja hojas de la web
      Map.entry("clan", new Limite[]{new Limite(10, 1000), new Limite(120, 60000)}),
      Map.entry("aspecto", new Limite[]{new Limite(4, 10000)}));

   private final LongSupplier reloj;
   private final Map<String, java.util.ArrayDeque<Long>> usos = new HashMap<>(); // clave -> momentos de uso, el más nuevo al final

   public Ritmo(LongSupplier reloj) {
      this.reloj = reloj;
   }

   /**
    * Ventanas deslizantes: como mucho "capacidad" usos en cualquier tramo de "ventanaMs". 0 si se puede (y lo
    * apunta); si no, los ms que faltan para poder.
    */
   public synchronized long tomar(String grupo, String clave) {
      Limite[] ls = GRUPOS.get(grupo);
      if (ls == null) {
         return 0L;
      }
      long ahora = this.reloj.getAsLong();
      long mayor = 0L;
      for (Limite l : ls) {
         mayor = Math.max(mayor, l.ventanaMs());
      }
      java.util.ArrayDeque<Long> u = this.usos.computeIfAbsent(clave, k -> new java.util.ArrayDeque<>());
      while (!u.isEmpty() && ahora - u.peekFirst() >= mayor) {
         u.pollFirst();
      }
      long espera = 0L;
      for (Limite l : ls) {
         int dentro = 0;
         long masViejo = Long.MAX_VALUE;
         for (java.util.Iterator<Long> it = u.descendingIterator(); it.hasNext(); ) {
            long t = it.next();
            if (ahora - t >= l.ventanaMs()) {
               break;
            }
            dentro++;
            if (dentro == l.capacidad()) {
               masViejo = t; // el que tiene que salir de la ventana para dejar sitio
            }
         }
         if (dentro >= l.capacidad()) {
            espera = Math.max(espera, masViejo + l.ventanaMs() - ahora);
         }
      }
      if (espera > 0L) {
         return espera;
      }
      if (this.usos.size() > 512) {
         this.usos.keySet().removeIf(k -> !k.equals(clave)); // claves por canal: que no crezca sin fin
      }
      u.addLast(ahora);
      return 0L;
   }
}
