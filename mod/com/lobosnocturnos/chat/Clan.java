package com.lobosnocturnos.chat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import net.minecraft.class_266;
import net.minecraft.class_268;
import net.minecraft.class_269;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_8646;
import net.minecraft.class_9011;

/**
 * Si el jugador esta en Lobos Nocturnos. Solo se usa para el registro (ver quien tiene el
 * mod sin ser del clan); no bloquea nada. Mira primero el panel propio de DiosesMon y, si
 * no esta, el marcador lateral de Minecraft. Corre en el hilo del juego cada 2 s.
 */
public final class Clan {
   private static final String MARCA = "lobosnocturnos";
   private static final long CADA_MS = 2000L;
   private static final String PANEL = "net.diosesmon.client.scoreboard.state.ScoreboardClientState";

   private static volatile Boolean dentro = null; // null = aun no se sabe
   private static long ultima = 0L;
   private static final long FUERA_MS = 600000L;
   private static long vistoMarca = 0L, sinMarcaDesde = 0L;
   private static MethodHandle hayDatos, lineas; // del panel de DiosesMon, si existe
   private static boolean panelBuscado = false;

   private Clan() {
   }

   /** true dentro, false fuera, null si todavia no se ha podido leer ningun panel. */
   public static Boolean dentro() {
      return dentro;
   }

   /** Al salir del servidor: la proxima sesion empieza sin saber nada (y con su margen de 10 min). */
   public static void reiniciar() {
      dentro = null;
      vistoMarca = 0L;
      sinMarcaDesde = 0L;
      ultima = 0L;
   }

   /** Llamar en cada tick del cliente. */
   public static void tick(class_310 mc) {
      long ahora = System.currentTimeMillis();
      if (ahora - ultima < CADA_MS || mc == null || mc.field_1724 == null || mc.field_1687 == null) {
         return;
      }
      ultima = ahora;
      List<String> textos = textosPanel();
      if (textos.isEmpty()) {
         textos = textosMarcador(mc);
      }
      if (textos.isEmpty()) {
         return;
      }
      if (textos.stream().anyMatch(Clan::llevaMarca)) {
         dentro = Boolean.TRUE;
         vistoMarca = ahora;
         return;
      }
      // El panel de DiosesMon va cambiando de pagina y no siempre sale el clan: "fuera" solo
      // si en FUERA_MS seguidos no aparece ni una vez
      if (sinMarcaDesde == 0L || sinMarcaDesde < vistoMarca) {
         sinMarcaDesde = ahora;
      }
      if (ahora - sinMarcaDesde > FUERA_MS) {
         dentro = Boolean.FALSE;
      }
   }

   private static boolean llevaMarca(String texto) {
      StringBuilder limpio = new StringBuilder(texto.length());
      for (int i = 0; i < texto.length(); i++) {
         char c = texto.charAt(i);
         if (c == '§') {
            i++; // codigo de color: fuera el simbolo y su letra
         } else if (Character.isLetterOrDigit(c)) {
            limpio.append(c); // "Lobos Nocturnos" y "LobosNocturnos" cuentan igual
         }
      }
      return limpio.toString().toLowerCase(Locale.ROOT).contains(MARCA);
   }

   private static List<String> textosPanel() {
      List<String> out = new ArrayList<>();
      if (!panelBuscado) {
         panelBuscado = true;
         try {
            Class<?> c = Class.forName(PANEL);
            MethodHandles.Lookup l = MethodHandles.publicLookup();
            hayDatos = l.unreflect(c.getMethod("hasData")).asType(MethodType.methodType(Object.class));
            lineas = l.unreflect(c.getMethod("getLines")).asType(MethodType.methodType(Object.class));
         } catch (Throwable sinPanel) {
            hayDatos = null; // otro servidor u otra version del mod: se usa el marcador vanilla
         }
      }
      try {
         if (hayDatos != null && Boolean.TRUE.equals(hayDatos.invoke()) && lineas.invoke() instanceof Collection<?> col) {
            for (Object o : col) {
               if (o instanceof class_2561 t) {
                  out.add(t.getString());
               }
            }
         }
      } catch (Throwable ignorado) {
         out.clear();
      }
      return out;
   }

   private static List<String> textosMarcador(class_310 mc) {
      List<String> out = new ArrayList<>();
      try {
         class_269 marcador = mc.field_1687.method_8428();
         class_266 lateral = marcador.method_1189(class_8646.field_45157);
         if (lateral == null) {
            return out;
         }
         out.add(lateral.method_1114().getString());
         for (class_9011 fila : marcador.method_1184(lateral)) {
            class_2561 nombre = fila.comp_2129() != null ? fila.comp_2129() : class_2561.method_43470(fila.comp_2127());
            out.add(class_268.method_1142(marcador.method_1164(fila.comp_2127()), nombre).getString());
         }
      } catch (Throwable ignorado) {
         out.clear();
      }
      return out;
   }
}
