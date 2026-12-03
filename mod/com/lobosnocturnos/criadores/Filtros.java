package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Nature;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Filtros de criador sobre el PC. Se combinan con Y entre apartados; dentro de "grupo huevo" y de
 * "naturaleza" basta con uno de los marcados. Siguen activos al volver al PC: resaltan en la rejilla.
 */
final class Filtros {
   static final Set<String> grupos = new LinkedHashSet<>();
   /** Stats que deben estar a 31 (bit i = Criterio.SEIS[i]). */
   static int stats;
   /** Mínimo de IVs a 31 (0 = sin mínimo). */
   static int min31;
   static final Set<String> naturalezas = new LinkedHashSet<>();
   static boolean oculta;
   static boolean shiny;
   /** Solo los que llevan un objeto (desplegable Filtros del PC, 2-dic-2026). */
   static boolean conObjeto;
   /** null = cualquiera. */
   static Gender genero;
   /** Búsqueda escrita en el PC (Buscador); vacía = sin búsqueda. */
   static Consulta consulta = Consulta.de("");

   private Filtros() {
   }

   static boolean hay() {
      return !grupos.isEmpty() || stats != 0 || min31 > 0 || !naturalezas.isEmpty() || oculta || shiny || conObjeto || genero != null || !consulta.vacia();
   }

   static void limpiar() {
      grupos.clear();
      stats = 0;
      min31 = 0;
      naturalezas.clear();
      oculta = false;
      shiny = false;
      conObjeto = false;
      genero = null;
      consulta = Consulta.de("");
      Buscador.borrarTexto();
   }

   static String clave(Nature n) {
      return n.getName().toString();
   }

   static boolean cumple(Pokemon p) {
      return cumple(Ficha.de(p));
   }

   /** Con datos simples (también lo usa el banco de pruebas). */
   static boolean cumple(Ficha p) {
      if (!consulta.vacia() && !consulta.cumple(p)) {
         return false;
      }
      if (shiny && !p.shiny()) {
         return false;
      }
      if (conObjeto && !p.conObjeto()) {
         return false;
      }
      if (genero != null && p.sexo() != genero) {
         return false;
      }
      if (min31 > 0 && p.perfectos() < min31) {
         return false;
      }
      if (stats != 0 && (p.mascara31() & stats) != stats) {
         return false;
      }
      if (!naturalezas.isEmpty() && (p.naturalezaClave() == null || !naturalezas.contains(p.naturalezaClave()))) {
         return false;
      }
      if (!grupos.isEmpty()) {
         boolean alguno = false;
         for (String g : p.grupos()) {
            if (grupos.contains(g)) {
               alguno = true;
               break;
            }
         }
         if (!alguno) {
            return false;
         }
      }
      return !oculta || p.oculta();
   }

   /** Resumen corto para el contador de la rejilla. */
   static String descripcion() {
      List<String> l = new ArrayList<>();
      for (String g : grupos) {
         l.add(Crianza.nombreGrupo(g));
      }
      if (stats != 0) {
         StringBuilder sb = new StringBuilder();
         for (int i = 0; i < 6; i++) {
            if ((stats & (1 << i)) != 0) {
               sb.append(sb.length() > 0 ? "+" : "").append(Criterio.STAT_CORTO[i]);
            }
         }
         l.add(sb + " 31");
      }
      if (min31 > 0) {
         l.add(min31 + "x31+");
      }
      if (!naturalezas.isEmpty()) {
         l.add(naturalezas.size() == 1 ? "1 naturaleza" : naturalezas.size() + " naturalezas");
      }
      if (oculta) {
         l.add("H. oculta");
      }
      if (shiny) {
         l.add("Shiny");
      }
      if (conObjeto) {
         l.add("Con objeto");
      }
      if (genero != null) {
         l.add(genero == Gender.MALE ? "♂" : genero == Gender.FEMALE ? "♀" : "Sin género");
      }
      if (!consulta.vacia()) {
         l.add("\"" + consulta.texto + "\"");
      }
      return String.join(", ", l);
   }

   private static int[] cachePor;
   private static String cacheFirma;
   private static Object cachePc;
   private static long cacheHasta;

   /** Estado del filtro en una cadena: si cambia algo, cambia la firma. */
   private static String firma() {
      return grupos + "|" + stats + "|" + min31 + "|" + naturalezas + "|" + oculta + "|" + shiny + "|" + conObjeto + "|" + genero + "|" + consulta.texto;
   }

   /** Como porCaja, pero recalculado como mucho 4 veces por segundo (o al cambiar el filtro): para pintar. */
   static int[] porCajaCache(ClientPC pc) {
      long ahora = System.currentTimeMillis();
      String f = firma();
      if (cachePor == null || pc != cachePc || ahora > cacheHasta || !f.equals(cacheFirma)) {
         cachePor = porCaja(pc);
         cachePc = pc;
         cacheFirma = f;
         cacheHasta = ahora + 250L;
      }
      return cachePor;
   }

   /** Cuántos cumplen en cada caja (índice = caja). */
   static int[] porCaja(ClientPC pc) {
      List<ClientBox> cajas = pc.getBoxes();
      int[] n = new int[cajas.size()];
      for (int c = 0; c < cajas.size(); c++) {
         for (Pokemon p : cajas.get(c).getSlots()) {
            if (p != null && cumple(p)) {
               n[c]++;
            }
         }
      }
      return n;
   }
}
