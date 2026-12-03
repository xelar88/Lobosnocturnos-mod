package com.lobosnocturnos.chat;

import java.util.Locale;

/** Reconoce el rango de clan a partir del texto de una etiqueta, sin tildes ni idioma. */
public final class Rangos {
   public static final String LIDER = "lider";
   public static final String COLIDER = "colider";
   public static final String MIEMBRO = "miembro";

   private Rangos() {
   }

   /** Devuelve lider/colider/miembro, o null si la etiqueta no es un rango. */
   public static String desde(String etiqueta) {
      if (etiqueta == null) {
         return null;
      }
      String t = quitarTildes(etiqueta.toLowerCase(Locale.ROOT)).replace(" ", "").replace("-", "");
      if (t.contains("colider") || t.contains("sublider") || t.contains("subjefe")) {
         return COLIDER;
      }
      if (t.contains("lider") || t.contains("leader") || t.contains("jefe") || t.contains("fundador")) {
         return LIDER;
      }
      if (t.contains("miembro") || t.contains("member") || t.contains("recluta")
            || t.contains("oficial") || t.contains("novato")) {
         return MIEMBRO;
      }
      return null;
   }

   /** true si la etiqueta es un rango conocido (para no confundirla con un nombre de clan). */
   public static boolean esRango(String etiqueta) {
      return desde(etiqueta) != null;
   }

   private static String quitarTildes(String s) {
      return s.replace('á', 'a').replace('é', 'e').replace('í', 'i')
              .replace('ó', 'o').replace('ú', 'u');
   }
}
