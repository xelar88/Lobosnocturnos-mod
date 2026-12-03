package com.lobosnocturnos.nucleo;

import java.util.Locale;
import java.util.Set;

/**
 * Señal de vida de la app web dentro del juego. La web manda el latido "juego.vivo {canales}" cada 10 s con
 * los canales que está pintando; vale 30 s. Lo usa el chat para no ocultar nada si no hay dónde verlo.
 */
public final class PulsoWeb {
   public static final long VALIDO_MS = 30_000L;
   private static volatile long latido;
   private static volatile Set<String> canales = Set.of();

   private PulsoWeb() {
   }

   /** Latido con los canales que la web pinta ("susurros", "alianza", "tp"). */
   public static void latido(Set<String> pintados) {
      canales = pintados == null ? Set.of() : Set.copyOf(pintados);
      latido = System.currentTimeMillis();
   }

   /** Cualquier petición válida de la web también es señal de vida (no cambia los canales que pinta). */
   public static void senal() {
      if (latido != 0L) {
         latido = System.currentTimeMillis();
      }
   }

   /** La web ha dejado de estar (navegador cerrado, desconexión). */
   public static void parar() {
      latido = 0L;
      canales = Set.of();
   }

   public static boolean viva() {
      return System.currentTimeMillis() - latido < VALIDO_MS;
   }

   /** true si la web está viva y ha dicho que pinta ese canal. */
   public static boolean pinta(Canal c) {
      return pinta(id(c));
   }

   /** Igual, por id de categoría de las reglas (6.0.4: "raid"…). */
   public static boolean pinta(String cat) {
      return viva() && cat != null && canales.contains(cat);
   }

   /** Nombre del canal en la web: "susurros", "clan", "alianza", "tp". */
   public static String id(Canal c) {
      return c == Canal.SUSURRO ? "susurros" : c.name().toLowerCase(Locale.ROOT);
   }
}
