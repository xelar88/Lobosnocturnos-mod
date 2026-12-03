package com.lobosnocturnos.criadores;

/**
 * Ritmo FIJO de todo lo que el PC del clan envía al servidor (acordado con el revisor de Diosesmon, 3-dic-2026):
 * entre un movimiento (mover o intercambiar) y el siguiente paquete, 600 ms como mínimo; los nombres de caja,
 * uno por segundo (1000 ms antes y después de cada uno). Son constantes del código: no hay ajuste, archivo de
 * configuración, plantilla ni petición de la web que las acelere. Se mide con el reloj real (no con ticks, que
 * el cliente puede ejecutar en ráfaga para ponerse al día), así que nunca salen dos paquetes en el mismo tick.
 * Todo paquete del organizador pasa por {@link #enviar}.
 */
final class Cadencia {
   /** Milisegundos mínimos tras un movimiento antes del siguiente paquete. */
   static final long MOVIMIENTO_MS = 600L;
   /** Milisegundos mínimos antes y después de renombrar una caja. */
   static final long NOMBRE_MS = 1000L;
   /** Paquetes por turno: uno, siempre. */
   static final int POR_TURNO = 1;

   interface Reloj {
      long ms();
   }

   private static final Reloj REAL = () -> System.nanoTime() / 1_000_000L;
   private static Reloj reloj = REAL;
   private static boolean alguno;
   private static long ultimo;
   /** Lo que hay que esperar tras el último paquete, según lo que fue. */
   private static long espera;
   /** Paquetes enviados en la sesión (diagnóstico y pruebas). */
   static long enviados;

   private Cadencia() {
   }

   /** true si ya puede salir un paquete de ese tipo (nombre = renombrar una caja; si no, un movimiento). */
   static synchronized boolean libre(boolean nombre) {
      return !alguno || reloj.ms() - ultimo >= Math.max(espera, nombre ? NOMBRE_MS : MOVIMIENTO_MS);
   }

   /**
    * Envía un paquete si toca. Devuelve false (y no ejecuta nada) si aún no ha pasado su intervalo.
    * El turno se gasta aunque el envío falle: un error nunca abre la puerta a otro paquete inmediato.
    */
   static synchronized boolean enviar(boolean nombre, Runnable paquete) {
      if (!libre(nombre)) {
         return false;
      }
      alguno = true;
      espera = nombre ? NOMBRE_MS : MOVIMIENTO_MS;
      ultimo = reloj.ms();
      enviados++;
      paquete.run();
      return true;
   }

   /** Solo para las pruebas: reloj simulado (null = el real). Reinicia el estado. */
   static synchronized void relojDePrueba(Reloj r) {
      reloj = r == null ? REAL : r;
      alguno = false;
      enviados = 0;
   }
}
