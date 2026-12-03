package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.IVs;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.text.Collator;
import java.util.Comparator;
import java.util.Locale;

/** Datos básicos de un Pokémon y el orden por Dex que usa el mapa (sin la función Ordenar de PokéBox). */
final class Criterio {
   static final Stats[] SEIS = {Stats.HP, Stats.ATTACK, Stats.DEFENCE, Stats.SPECIAL_ATTACK, Stats.SPECIAL_DEFENCE, Stats.SPEED};
   /** Abreviaturas de las stats en español, en el orden de SEIS. */
   static final String[] STAT_CORTO = {"PS", "Ata", "Def", "AtE", "DfE", "Vel"};
   static final String[] STAT_LARGO = {"PS", "Ataque", "Defensa", "Ataque Esp.", "Defensa Esp.", "Velocidad"};

   private static final Collator COLLATOR = Collator.getInstance(Locale.forLanguageTag("es-ES"));

   /** Número de Dex y forma; desempate estable por nivel, IVs y UUID. */
   static final Comparator<Pokemon> POR_DEX = Comparator.comparingInt(Criterio::dex)
      .thenComparing(Criterio::forma, COLLATOR)
      .thenComparing(Comparator.comparingInt(Pokemon::getLevel).reversed())
      .thenComparing(Comparator.comparingInt(Criterio::ivs).reversed())
      .thenComparing(p -> p.getUuid().toString());

   private Criterio() {
   }

   static int dex(Pokemon p) {
      return p.getSpecies().getNationalPokedexNumber();
   }

   static String forma(Pokemon p) {
      FormData f = p.getForm();
      return f == null ? "" : f.getName();
   }

   static String nombre(Pokemon p) {
      try {
         return p.getSpecies().getTranslatedName().getString();
      } catch (Throwable t) {
         return p.getSpecies().getName();
      }
   }

   static int iv(Pokemon p, int stat) {
      return p.getIvs().getOrDefault(SEIS[stat]);
   }

   static int ivs(Pokemon p) {
      IVs iv = p.getIvs();
      int n = 0;
      for (Stats s : SEIS) {
         n += iv.getOrDefault(s);
      }
      return n;
   }

   /** Cuántos IVs están a 31. */
   static int perfectos(Pokemon p) {
      IVs iv = p.getIvs();
      int n = 0;
      for (Stats s : SEIS) {
         if (iv.getOrDefault(s) >= 31) {
            n++;
         }
      }
      return n;
   }

   /** Máscara de bits (bit i = SEIS[i]) de los IVs a 31. */
   static int mascara31(Pokemon p) {
      IVs iv = p.getIvs();
      int m = 0;
      for (int i = 0; i < SEIS.length; i++) {
         if (iv.getOrDefault(SEIS[i]) >= 31) {
            m |= 1 << i;
         }
      }
      return m;
   }

   private static final java.util.regex.Pattern MARCAS = java.util.regex.Pattern.compile("\\p{M}");
   /** Nombres de especie, motes y naturalezas se repiten mucho: se guardan ya normalizados. */
   private static final java.util.Map<String, String> COMPARABLE = new java.util.concurrent.ConcurrentHashMap<>();

   static String comparable(String s) {
      String r = COMPARABLE.get(s);
      if (r != null) {
         return r;
      }
      boolean ascii = true;
      for (int i = 0; i < s.length() && ascii; i++) {
         ascii = s.charAt(i) < 128;
      }
      r = ascii ? s.toLowerCase(Locale.ROOT)
         : MARCAS.matcher(java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
      if (COMPARABLE.size() > 8192) {
         COMPARABLE.clear();
      }
      COMPARABLE.put(s, r);
      return r;
   }
}
