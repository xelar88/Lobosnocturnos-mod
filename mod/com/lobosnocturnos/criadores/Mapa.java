package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Mapa de cajas del clan. Las secciones y su orden salen de la plantilla (Config.plantilla), y cada
 * sección ocupa cajas seguidas. Por defecto, desde la caja 1:
 *  DEX (Dex viva: un hueco FIJO por cada especie 1-721 salvo legendarios y singulares, seguidos sin saltos
 *  de generación; si falta la especie el hueco queda vacío y se pinta su sombra; gen 7+ y extras van
 *  compactos detrás; si la sección no llega, modo compacto) · LEGEND · ESPECIAL (skins, shiny, fusiones,
 *  regionales y formas raras) · CRIANZA (protegida: lo que hay se respeta y se añade; Dittos) · REPETIDOS
 *  (el resto de cajas: TODOS los repetidos, para que el jugador decida; el mod NUNCA libera nada) · COMP
 *  (protegida: equipos, al final).
 * Lo capturado después lo coloca el botón Capturas (colocarNuevos), sin rehacer el resto; nada se coloca solo.
 */
final class Mapa {
   static final int MINIMO = 6;

   static final String DEX = "DEX";
   static final String LEGEND = "LEGEND";
   static final String ESPECIAL = "ESPECIAL";
   static final String CRIANZA = "CRIANZA";
   static final String REPETIDOS = "REPETIDOS";
   static final String COMP = "COMP";
   /** Cajas para los planes de crianza (2-dic-2026): «Preparar caja» junta ahí las parejas; el mapa no las toca. */
   static final String PLAN = "PLAN";
   static final List<String> TIPOS = List.of(DEX, LEGEND, ESPECIAL, CRIANZA, REPETIDOS, COMP, PLAN);
   /** Para reconocer el tipo por el nombre de la caja: los más largos primero. */
   private static final List<String> TIPOS_POR_LARGO = List.of(REPETIDOS, ESPECIAL, CRIANZA, LEGEND, COMP, PLAN, DEX);

   /** Una sección colocada: cajas [desde, desde+cajas) en índices 0-based. */
   record Tramo(String tipo, int desde, int cajas, boolean protegida) {
      boolean contiene(int c) {
         return c >= desde && c < desde + cajas;
      }

      int[] indices() {
         int[] a = new int[cajas];
         for (int i = 0; i < cajas; i++) {
            a[i] = desde + i;
         }
         return a;
      }

      String rango() {
         return cajas == 1 ? String.valueOf(desde + 1) : (desde + 1) + "-" + (desde + cajas);
      }
   }

   /** Reparto del PC en secciones, en el orden de la plantilla. aviso != null si hubo que reducir. */
   record Disposicion(List<Tramo> tramos, String aviso) {
      Tramo tramo(String tipo) {
         for (Tramo t : tramos) {
            if (t.tipo.equals(tipo)) {
               return t;
            }
         }
         return null;
      }

      Tramo de(int caja) {
         for (Tramo t : tramos) {
            if (t.contiene(caja)) {
               return t;
            }
         }
         return null;
      }

      boolean esDex(int caja) {
         Tramo t = tramo(DEX);
         return t != null && t.contiene(caja);
      }

      int dex0() {
         return tramo(DEX).desde;
      }

      String nombre(int caja) {
         Tramo t = de(caja);
         if (t == null) {
            return "";
         }
         return t.cajas == 1 && !t.tipo.equals(DEX) ? t.tipo : t.tipo + " " + (caja - t.desde + 1);
      }

      /** "DEX 1-24", "LEGEND 25-28"... de las secciones con cajas, en el orden de la plantilla (1-based). */
      List<String> partes() {
         List<String> l = new ArrayList<>();
         for (Tramo t : tramos) {
            if (t.cajas > 0) {
               l.add(t.tipo + " " + t.rango());
            }
         }
         return l;
      }

   }

   record Resultado(Disposicion disp, Map<Integer, UUID[]> objetivo, List<String> nombres, Map<UUID, Pokemon> porUuid,
                    int legend, int especial, int dex, int crianza, int revisar, int sinSitio, int movimientos,
                    boolean dexFija, int dexFaltan, int huecosDex, Set<Integer> tenidas) {
   }

   /** Legendarios, singulares y ultraentes de gen 1-9: van a LEGEND y nunca tienen hueco en la Dex viva. */
   private static final int[] LEGENDARIOS = {
      144, 145, 146, 150, 151,
      243, 244, 245, 249, 250, 251,
      377, 378, 379, 380, 381, 382, 383, 384, 385, 386,
      480, 481, 482, 483, 484, 485, 486, 487, 488, 489, 490, 491, 492, 493,
      494, 638, 639, 640, 641, 642, 643, 644, 645, 646, 647, 648, 649,
      716, 717, 718, 719, 720, 721,
      772, 773, 785, 786, 787, 788, 789, 790, 791, 792, 793, 794, 795, 796, 797, 798, 799, 800, 801, 802,
      803, 804, 805, 806, 807, 808, 809,
      888, 889, 890, 891, 892, 893, 894, 895, 896, 897, 898, 905,
      1001, 1002, 1003, 1004, 1007, 1008, 1014, 1015, 1016, 1017, 1020, 1021, 1022, 1023, 1024, 1025
   };
   static final int ULTIMO_DEX = 1025;
   /** Primera y última especie de cada generación (G1..G9). */
   static final int[][] GENERACIONES = {{1, 151}, {152, 251}, {252, 386}, {387, 493}, {494, 649}, {650, 721},
      {722, 809}, {810, 905}, {906, 1025}};
   /** Huecos fijos de la Dex viva con las generaciones activas (sin legendarios). */
   static int HUECOS_FIJOS;
   /** Especie de cada hueco fijo, e índice de hueco de cada especie (-1 si no tiene). */
   private static int[] DEX_DE_INDICE = new int[0];
   private static final int[] INDICE_DE_DEX = new int[ULTIMO_DEX + 1];
   private static boolean[] activas = new boolean[GENERACIONES.length];

   static {
      recalcular(java.util.List.of(1, 2, 3, 4, 5, 6));
   }

   /** Rehace la tabla de huecos fijos para las generaciones activas (lista de 1..9). */
   static synchronized void recalcular(java.util.List<Integer> gens) {
      boolean[] a = new boolean[GENERACIONES.length];
      if (gens != null) {
         for (Integer g : gens) {
            if (g != null && g >= 1 && g <= GENERACIONES.length) {
               a[g - 1] = true;
            }
         }
      }
      activas = a;
      HUECOS_FIJOS = huecosFijos(gens);
      DEX_DE_INDICE = new int[HUECOS_FIJOS];
      Arrays.fill(INDICE_DE_DEX, -1);
      int i = 0;
      for (int g = 0; g < GENERACIONES.length; g++) {
         if (!a[g]) {
            continue;
         }
         for (int dex = GENERACIONES[g][0]; dex <= GENERACIONES[g][1]; dex++) {
            if (!esLegendario(dex)) {
               INDICE_DE_DEX[dex] = i;
               DEX_DE_INDICE[i++] = dex;
            }
         }
      }
   }

   /** Cuántos huecos fijos tendría la Dex con esas generaciones (para validar la plantilla sin aplicarla). */
   static int huecosFijos(java.util.List<Integer> gens) {
      int n = 0;
      if (gens == null) {
         return 0;
      }
      for (int g = 0; g < GENERACIONES.length; g++) {
         if (!gens.contains(g + 1)) {
            continue;
         }
         for (int dex = GENERACIONES[g][0]; dex <= GENERACIONES[g][1]; dex++) {
            if (!esLegendario(dex)) {
               n++;
            }
         }
      }
      return n;
   }

   static boolean generacionActiva(int g) {
      return g >= 1 && g <= activas.length && activas[g - 1];
   }

   static boolean esLegendario(int dex) {
      return Arrays.binarySearch(LEGENDARIOS, dex) >= 0;
   }

   /** Índice (0-based) del hueco fijo de una especie dentro de la sección DEX, o -1 si no tiene. */
   static int indiceFijo(int dex) {
      return dex < 1 || dex > ULTIMO_DEX ? -1 : INDICE_DE_DEX[dex];
   }

   /** Especie que corresponde a un índice fijo de la sección DEX, o -1. */
   static int dexDeIndice(int idx) {
      int[] t = DEX_DE_INDICE;
      return idx < 0 || idx >= t.length ? -1 : t[idx];
   }

   /** Especie que debería ocupar un hueco de una caja DEX en modo Dex viva, o -1 si es zona de extras. */
   static int dexEnHueco(Disposicion d, int caja, int hueco, int tam) {
      if (!d.esDex(caja)) {
         return -1;
      }
      return dexDeIndice((caja - d.dex0()) * tam + hueco);
   }

   private Mapa() {
   }

   // ---------------------------------------------------------------- plantilla

   /** null si la plantilla tiene cada tipo exactamente una vez; si no, el problema. */
   private static String validarEstructura(List<Config.Seccion> pl) {
      if (pl == null) {
         return "Plantilla vacía.";
      }
      for (String t : TIPOS) {
         int n = 0;
         for (Config.Seccion s : pl) {
            if (t.equals(s.tipo)) {
               n++;
            }
         }
         if (n != 1) {
            return n == 0 ? "Falta la sección " + t + "." : "La sección " + t + " está repetida.";
         }
      }
      return pl.size() == TIPOS.size() ? null : "La plantilla tiene secciones desconocidas.";
   }

   private static int cajasDexAuto(int libres, int huecosDex, int tam) {
      return Math.max(1, Math.min(libres, (huecosDex + tam - 1) / tam));
   }

   /** Cajas que tendría DEX en automático con la plantilla dada (para congelarla). */
   static int dexAuto(int n, int huecosDex, int tam, List<Config.Seccion> pl) {
      Disposicion d = distribuir(n, huecosDex, tam, pl);
      return d == null ? -1 : d.tramo(DEX).cajas();
   }

   /** null si la plantilla cabe tal cual en n cajas (con al menos 1 de REPETIDOS); si no, el motivo. */
   static String validar(int n, int huecosDex, int tam, List<Config.Seccion> pl) {
      String e = validarEstructura(pl);
      if (e != null) {
         return e;
      }
      if (n < MINIMO) {
         return "Tu PC tiene " + n + " cajas; el mapa necesita " + MINIMO + ".";
      }
      int otros = 0;
      int dex = 0;
      for (Config.Seccion s : pl) {
         if (s.tipo.equals(DEX)) {
            dex = s.cajas;
         } else if (!s.tipo.equals(REPETIDOS)) {
            otros += Math.max(0, s.cajas);
         }
      }
      if (dex < 0) {
         dex = cajasDexAuto(n - otros - 1, huecosDex, tam);
      }
      int pide = otros + dex + 1;
      return pide > n ? "No cabe: pide " + pide + " cajas y tu PC tiene " + n + "." : null;
   }

   /**
    * Reparte n cajas siguiendo la plantilla en orden; cada sección son cajas seguidas y REPETIDOS se
    * queda con el resto (al menos 1). DEX automática = las cajas que necesitan los huecos fijos, los
    * extras y una caja de margen. Si la plantilla no cabe, se reducen las secciones más grandes (con aviso).
    */
   static Disposicion distribuir(int n, int huecosDex, int tam, List<Config.Seccion> pl) {
      if (n < MINIMO || validarEstructura(pl) != null) {
         return null;
      }
      int k = pl.size();
      int[] t = new int[k];
      int iDex = -1;
      int iRep = -1;
      for (int i = 0; i < k; i++) {
         Config.Seccion s = pl.get(i);
         if (s.tipo.equals(DEX)) {
            iDex = i;
            t[i] = s.cajas;
         } else if (s.tipo.equals(REPETIDOS)) {
            iRep = i;
         } else {
            t[i] = Math.max(0, s.cajas);
         }
      }
      boolean auto = t[iDex] < 0;
      boolean reducido = false;
      if (auto) {
         // que quepan las demás dejando al menos 1 caja para DEX y 1 para REPETIDOS
         while (suma(t, iDex, iRep) > n - 2 && reducir(t, pl, iDex, iRep, false)) {
            reducido = true;
         }
         t[iDex] = cajasDexAuto(n - 1 - suma(t, iDex, iRep), huecosDex, tam);
      } else {
         while (suma(t, iDex, iRep) + t[iDex] > n - 1 && reducir(t, pl, iDex, iRep, true)) {
            reducido = true;
         }
      }
      t[iRep] = n - suma(t, iDex, iRep) - t[iDex];
      List<Tramo> tramos = new ArrayList<>();
      int c = 0;
      for (int i = 0; i < k; i++) {
         Config.Seccion s = pl.get(i);
         tramos.add(new Tramo(s.tipo, c, t[i], esProtegida(pl, s.tipo)));
         c += t[i];
      }
      return new Disposicion(tramos, reducido ? "No cabe en " + n + " cajas: secciones reducidas." : null);
   }

   /** Suma de las secciones de tamaño fijo (todas menos DEX y REPETIDOS). */
   private static int suma(int[] t, int iDex, int iRep) {
      int s = 0;
      for (int i = 0; i < t.length; i++) {
         if (i != iDex && i != iRep) {
            s += t[i];
         }
      }
      return s;
   }

   /** Quita una caja a la sección más grande que pueda encoger (ESPECIAL hasta 0, el resto hasta 1). */
   private static boolean reducir(int[] t, List<Config.Seccion> pl, int iDex, int iRep, boolean conDex) {
      int mejor = -1;
      for (int i = 0; i < t.length; i++) {
         if (i == iRep || (i == iDex && !conDex)) {
            continue;
         }
         int min = pl.get(i).tipo.equals(ESPECIAL) ? 0 : 1;
         if (t[i] > min && (mejor < 0 || t[i] > t[mejor])) {
            mejor = i;
         }
      }
      if (mejor < 0) {
         return false;
      }
      t[mejor]--;
      return true;
   }

   static boolean esProtegida(List<Config.Seccion> pl, String tipo) {
      if (tipo.equals(DEX) || tipo.equals(REPETIDOS)) {
         return false;
      }
      if (tipo.equals(PLAN)) {
         return true; // lo que hay en una caja PLAN es de una crianza en marcha: nunca se reordena
      }
      Config.Seccion s = Config.seccion(pl, tipo);
      return s != null && s.protegida;
   }

   /** n empieza por la palabra t entera (seguida de fin, espacio o cifra): «COMP 2», «DEX12», no «PLANTA». */
   static boolean palabra(String n, String t) {
      return n.startsWith(t) && (n.length() == t.length() || !Character.isLetter(n.charAt(t.length())));
   }

   /** Tipo de sección por el nombre que YA lleva la caja ("COMP 2" → COMP), o null. */
   static String tipoDeNombre(ClientBox caja) {
      try {
         if (caja.getName() == null) {
            return null;
         }
         String n = caja.getName().getString().trim().toUpperCase(Locale.ROOT);
         for (String t : TIPOS_POR_LARGO) {
            if (palabra(n, t)) { // la palabra entera: «PLANTA» no es PLAN (2-dic-2026)
               return t;
            }
         }
         // las cajas de crianza se llaman por lo que llevan: "CRIA DITTO", "CRIA AGUA1-BICHO"...
         if (n.equals("CRIA") || n.startsWith("CRIA ")) {
            return CRIANZA;
         }
      } catch (Throwable ignored) {
      }
      return null;
   }

   /** Cajas que llevan el nombre de una sección protegida: el mapa no las reordena. */
   static Set<Integer> protegidas(ClientPC pc) {
      Set<Integer> s = new HashSet<>();
      List<ClientBox> cajas = pc.getBoxes();
      for (int c = 0; c < cajas.size(); c++) {
         String t = tipoDeNombre(cajas.get(c));
         if (t != null && esProtegida(Config.actual.plantilla, t) || Config.bloqueada(c)) {
            s.add(c);
         }
      }
      return s;
   }

   /** Especies con hueco fijo que hay en la Dex / total de cada generación (sin legendarios). */
   static int[][] porGeneracion(Resultado r) {
      int[][] g = new int[GENERACIONES.length][2];
      for (int i = 0; i < GENERACIONES.length; i++) {
         if (!generacionActiva(i + 1)) {
            continue;
         }
         for (int dex = GENERACIONES[i][0]; dex <= GENERACIONES[i][1]; dex++) {
            if (!esLegendario(dex)) {
               g[i][1]++;
               if (r.tenidas().contains(dex)) {
                  g[i][0]++;
               }
            }
         }
      }
      return g;
   }

   // ---------------------------------------------------------------- reparto completo

   /** Sección a la que va un Pokémon (sin contar repetidos): DEX, LEGEND, ESPECIAL o CRIANZA. */
   static String clasificar(Pokemon p) {
      if (esDitto(p)) {
         return CRIANZA;
      }
      if (p.isLegendary() || p.isMythical() || p.isUltraBeast() || esLegendario(Criterio.dex(p))) {
         return LEGEND;
      }
      if (tipoEspecial(p) != null) {
         return ESPECIAL;
      }
      return DEX;
   }

   static Resultado calcular(ClientPC pc) {
      return calcular(pc, Config.actual.plantilla);
   }

   static Resultado calcular(ClientPC pc, List<Config.Seccion> plantilla) {
      List<ClientBox> cajas = pc.getBoxes();
      int n = cajas.size();
      if (n < MINIMO) {
         return null;
      }
      Map<Integer, UUID[]> ahora = Plan.foto(pc);
      Map<Integer, UUID[]> obj = new LinkedHashMap<>();
      for (int c = 0; c < n; c++) {
         obj.put(c, new UUID[ahora.get(c).length]);
      }
      Map<UUID, Pokemon> porUuid = new HashMap<>();
      List<Pokemon> candidatos = new ArrayList<>();
      // Una caja protegida solo se respeta si YA lleva el nombre de su sección (el mapa ya se aplicó
      // y lo que hay lo puso el jugador). La primera vez se reparte todo.
      String[] protegidaComo = new String[n];
      for (int c = 0; c < n; c++) {
         String t = tipoDeNombre(cajas.get(c));
         if (t != null && esProtegida(plantilla, t)) {
            protegidaComo[c] = t;
         }
         for (Pokemon p : cajas.get(c).getSlots()) {
            if (p == null) {
               continue;
            }
            porUuid.put(p.getUuid(), p);
            if (protegidaComo[c] == null) {
               candidatos.add(p);
            }
         }
      }

      Map<String, List<Pokemon>> listas = new HashMap<>();
      listas.put(LEGEND, new ArrayList<>());
      listas.put(ESPECIAL, new ArrayList<>());
      listas.put(CRIANZA, new ArrayList<>());
      List<Pokemon> revisar = new ArrayList<>();
      Map<Integer, List<Pokemon>> porEspecie = new HashMap<>();
      boolean sinEspecial = Config.seccion(plantilla, ESPECIAL) == null || Config.seccion(plantilla, ESPECIAL).cajas <= 0;
      for (Pokemon p : candidatos) {
         String s = clasificar(p);
         if (sinEspecial && s.equals(ESPECIAL)) {
            s = DEX;
         }
         if (s.equals(DEX)) {
            porEspecie.computeIfAbsent(Criterio.dex(p), k -> new ArrayList<>()).add(p);
         } else {
            listas.get(s).add(p);
         }
      }
      // un RARO no deja su hueco de la Dex vacío: si no hay ningún ejemplar normal de su especie,
      // el mejor raro ocupa el hueco (los demás raros siguen en ESPECIAL)
      Map<Integer, List<Pokemon>> rarosPorEspecie = new HashMap<>();
      for (Pokemon p : listas.get(ESPECIAL)) {
         if (tipoEspecial(p) == TipoEspecial.RARO) {
            rarosPorEspecie.computeIfAbsent(Criterio.dex(p), k -> new ArrayList<>()).add(p);
         }
      }
      for (Map.Entry<Integer, List<Pokemon>> e : rarosPorEspecie.entrySet()) {
         if (!porEspecie.containsKey(e.getKey())) {
            Pokemon mejorRaro = elegirMejor(e.getValue());
            listas.get(ESPECIAL).remove(mejorRaro);
            porEspecie.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(mejorRaro);
         }
      }
      int nExtras = 0;
      for (int dex : porEspecie.keySet()) {
         if (indiceFijo(dex) < 0) {
            nExtras++;
         }
      }
      int tamCaja = ahora.get(0).length;
      int huecosDex = HUECOS_FIJOS + nExtras + tamCaja;
      Disposicion d = distribuir(n, huecosDex, tamCaja, plantilla);
      if (d == null) {
         return null;
      }

      // cajas protegidas: si su sección sigue ahí, todo queda en su sitio; si la sección se ha movido
      // (otro orden, otro tamaño, más cajas), su contenido viaja: COMP conserva el hueco exacto (las
      // filas de equipo no se mueven), las demás se añaden a su sección
      List<UUID[]> compMovidos = new ArrayList<>();
      List<UUID[]> planMovidos = new ArrayList<>();
      for (int c = 0; c < n; c++) {
         String t = protegidaComo[c];
         if (t == null) {
            continue;
         }
         UUID[] u = ahora.get(c);
         Tramo aqui = d.de(c);
         if (aqui != null && aqui.tipo().equals(t)) {
            System.arraycopy(u, 0, obj.get(c), 0, u.length);
         } else if (t.equals(COMP)) {
            compMovidos.add(u.clone());
         } else if (t.equals(PLAN)) {
            planMovidos.add(u.clone());
         } else {
            for (UUID x : u) {
               if (x != null) {
                  listas.get(t).add(porUuid.get(x));
               }
            }
         }
      }
      if (d.tramo(ESPECIAL).cajas() == 0) {
         revisar.addAll(listas.get(ESPECIAL));
         listas.get(ESPECIAL).clear();
      }

      // DEX: el mejor ejemplar de cada especie; TODOS los demás a REPETIDOS (el jugador decide)
      List<Pokemon> dexLista = new ArrayList<>();
      List<Pokemon> extras = new ArrayList<>();
      for (Map.Entry<Integer, List<Pokemon>> e : porEspecie.entrySet()) {
         List<Pokemon> lista = e.getValue();
         Pokemon mejor = elegirMejor(lista);
         (indiceFijo(e.getKey()) >= 0 ? dexLista : extras).add(mejor);
         for (Pokemon p : lista) {
            if (p != mejor) {
               revisar.add(p);
            }
         }
      }

      Comparator<Pokemon> porDex = Criterio.POR_DEX;
      // LEGEND: primero los que tienen skin o son shiny; ESPECIAL: por tipo (skin, shiny, fusión, regional, forma)
      List<Pokemon> legend = listas.get(LEGEND);
      List<Pokemon> especial = listas.get(ESPECIAL);
      List<Pokemon> crianza = listas.get(CRIANZA);
      legend.sort(Comparator.<Pokemon, Boolean>comparing(p -> aspectosRaros(p).isEmpty() && !p.getShiny()).thenComparing(porDex));
      especial.sort(Comparator.<Pokemon>comparingInt(p -> tipoEspecial(p) == null ? 9 : tipoEspecial(p).ordinal()).thenComparing(porDex));
      dexLista.sort(porDex);
      extras.sort(porDex);
      crianza.sort(Crianza.ORDEN_CRIANZA);

      int nLegend = rellenar(obj, d.tramo(LEGEND).indices(), legend, revisar);
      int nEspecial = rellenar(obj, d.tramo(ESPECIAL).indices(), especial, revisar);
      int nCrianza = rellenar(obj, d.tramo(CRIANZA).indices(), crianza, revisar);
      // PLAN que cambia de sitio: cada caja viaja entera (las parejas no se separan); si no caben, a REPETIDOS
      int[] aPlan = d.tramo(PLAN).indices();
      for (int k = 0; k < planMovidos.size(); k++) {
         UUID[] viejo = planMovidos.get(k);
         UUID[] nuevo = k < aPlan.length ? obj.get(aPlan[k]) : null;
         for (int h = 0; h < viejo.length; h++) {
            if (viejo[h] == null) {
               continue;
            }
            if (nuevo != null && h < nuevo.length && nuevo[h] == null) {
               nuevo[h] = viejo[h];
            } else if (porUuid.get(viejo[h]) != null) {
               revisar.add(porUuid.get(viejo[h]));
            }
         }
      }
      int[] aComp = d.tramo(COMP).indices();
      for (int k = 0; k < compMovidos.size(); k++) {
         UUID[] viejo = compMovidos.get(k);
         UUID[] nuevo = k < aComp.length ? obj.get(aComp[k]) : null;
         for (int h = 0; h < viejo.length; h++) {
            if (viejo[h] == null) {
               continue;
            }
            if (nuevo != null && h < nuevo.length && nuevo[h] == null) {
               nuevo[h] = viejo[h];
            } else if (porUuid.get(viejo[h]) != null) {
               revisar.add(porUuid.get(viejo[h])); // no cabe en COMP: a REPETIDOS, nunca se pierde
            }
         }
      }

      Set<Integer> tenidas = new HashSet<>();
      for (Pokemon p : dexLista) {
         tenidas.add(Criterio.dex(p));
      }
      // Dex viva si caben los huecos fijos más los extras; si no, todo seguido sin huecos
      int[] aDex = d.tramo(DEX).indices();
      int tam = obj.get(aDex[0]).length;
      boolean dexFija = aDex.length * tam >= HUECOS_FIJOS + extras.size();
      int nDex;
      if (dexFija) {
         nDex = 0;
         for (Pokemon p : dexLista) {
            int idx = indiceFijo(Criterio.dex(p));
            obj.get(aDex[idx / tam])[idx % tam] = p.getUuid();
            nDex++;
         }
         // extras compactos a partir del primer hueco tras la Dex fija
         int i = 0;
         for (int idx = HUECOS_FIJOS; idx < aDex.length * tam && i < extras.size(); idx++) {
            obj.get(aDex[idx / tam])[idx % tam] = extras.get(i++).getUuid();
            nDex++;
         }
         while (i < extras.size()) {
            revisar.add(extras.get(i++));
         }
      } else {
         dexLista.addAll(extras);
         dexLista.sort(porDex);
         nDex = rellenar(obj, aDex, dexLista, revisar);
      }
      int dexFaltan = dexFija ? HUECOS_FIJOS - tenidas.size() : 0;
      List<Pokemon> sinSitio = new ArrayList<>();
      String[] nomRep = repartirRepetidos(obj, d.tramo(REPETIDOS).indices(), revisar, sinSitio);
      int nRevisar = revisar.size() - sinSitio.size();

      List<String> nombres = new ArrayList<>();
      Set<String> usados = new HashSet<>();
      for (int c = 0; c < n; c++) {
         Tramo t = d.de(c);
         String nom;
         if (dexFija && d.esDex(c)) {
            nom = nombreDex(d, c, tam);
         } else if (t != null && t.tipo().equals(CRIANZA)) {
            nom = nombreCrianza(obj.get(c), porUuid, usados);
         } else if (t != null && t.tipo().equals(REPETIDOS)) {
            nom = nomRep[c - t.desde()];
         } else {
            nom = d.nombre(c);
         }
         nombres.add(nom);
      }
      return new Resultado(d, obj, nombres, porUuid, nLegend, nEspecial, nDex, nCrianza, nRevisar, sinSitio.size(),
         Plan.faltan(pc, obj), dexFija, dexFaltan, huecosDex, tenidas);
   }

   /** Nombre de una caja CRIANZA por su contenido; si ya hay otra igual, se numera ("CRIA CAMPO 2"). */
   static String nombreCrianza(UUID[] caja, Map<UUID, Pokemon> porUuid, Set<String> usados) {
      List<Pokemon> l = new ArrayList<>();
      for (UUID u : caja) {
         Pokemon p = u == null ? null : porUuid.get(u);
         if (p != null) {
            l.add(p);
         }
      }
      String base = Crianza.nombreCaja(l);
      String nom = base;
      for (int k = 2; !usados.add(nom) && k < 100; k++) {
         String suf = " " + k;
         nom = (base.length() + suf.length() > 19 ? base.substring(0, 19 - suf.length()).trim() : base) + suf;
      }
      return nom;
   }

   /** "DEX 3 061-091": número de caja y rango de Pokédex de sus huecos fijos ("EX" si lleva extras). */
   static String nombreDex(Disposicion d, int caja, int tam) {
      int base = (caja - d.dex0()) * tam;
      int primero = dexDeIndice(base);
      int ultimo = -1;
      for (int h = tam - 1; h >= 0 && ultimo < 0; h--) {
         ultimo = dexDeIndice(base + h);
      }
      // solo ASCII: el servidor rechaza caracteres como "·" (U+00B7) en los nombres de caja
      String n = "DEX " + (caja - d.dex0() + 1);
      if (primero < 0) {
         return n + " EXTRA";
      }
      boolean extras = base + tam > HUECOS_FIJOS;
      return n + " " + String.format("%03d-%03d", primero, ultimo) + (extras ? " EX" : "");
   }

   /** Coloca la lista en las cajas dadas, seguida y sin huecos; lo que no cabe pasa a "sobrante". */
   private static int rellenar(Map<Integer, UUID[]> obj, int[] cajas, List<Pokemon> lista, List<Pokemon> sobrante) {
      int i = 0;
      for (int c : cajas) {
         UUID[] u = obj.get(c);
         for (int h = 0; h < u.length && i < lista.size(); h++) {
            if (u[h] == null) {
               u[h] = lista.get(i++).getUuid();
            }
         }
      }
      int colocados = i;
      while (i < lista.size()) {
         sobrante.add(lista.get(i++));
      }
      return colocados;
   }

   /** true si a es mejor ejemplar que b: más IVs, luego más nivel. */
   private static boolean mejor(Pokemon a, Pokemon b) {
      int c = Integer.compare(Criterio.ivs(a), Criterio.ivs(b));
      if (c == 0) {
         c = Integer.compare(a.getLevel(), b.getLevel());
      }
      return c > 0;
   }

   private static Pokemon elegirMejor(List<Pokemon> lista) {
      Pokemon m = null;
      for (Pokemon p : lista) {
         if (m == null || mejor(p, m)) {
            m = p;
         }
      }
      return m;
   }

   // ---------------------------------------------------------------- lo nuevo

   /**
    * Coloca solo los Pokémon nuevos (capturados con el PC cerrado) sin rehacer el resto: parte del PC
    * tal cual. DEX: a su hueco fijo si está vacío; si ya hay uno de esa especie, a REPETIDOS (o, con
    * reemplazarDexSiMejor, el mejor ocupa el hueco y el viejo va a REPETIDOS). Extras: primer hueco libre
    * de la zona de extras. LEGEND/ESPECIAL/CRIANZA: primer hueco libre de su sección. Sin sitio: REPETIDOS;
    * si tampoco hay, se queda donde cayó. Los huecos fijos de la Dex nunca cuentan como libres para otros.
    * Devuelve la disposición objetivo, o null si no hay nada que hacer.
    */
   static Map<Integer, UUID[]> colocarNuevos(ClientPC pc, Collection<UUID> nuevos) {
      Resultado r = Guia.resultado(pc);
      if (r == null || nuevos.isEmpty()) {
         return null;
      }
      Disposicion d = r.disp();
      boolean fija = r.dexFija();
      Map<Integer, UUID[]> obj = Plan.foto(pc);
      int tam = obj.get(d.dex0()).length;
      List<Pokemon> lista = new ArrayList<>();
      Map<UUID, int[]> origen = new HashMap<>();
      // se levantan todos primero: así el hueco fijo donde cayó uno queda libre para su especie
      for (UUID u : nuevos) {
         int[] pos = Plan.buscar(obj, u);
         if (pos == null) {
            continue;
         }
         Pokemon p = pc.getBoxes().get(pos[0]).getSlots().get(pos[1]);
         if (p == null) {
            continue;
         }
         origen.put(u, pos);
         lista.add(p);
         obj.get(pos[0])[pos[1]] = null;
      }
      if (lista.isEmpty()) {
         return null;
      }
      lista.sort(Criterio.POR_DEX);
      Tramo repetidos = d.tramo(REPETIDOS);
      List<Pokemon> sinSitio = new ArrayList<>();
      for (Pokemon p : lista) {
         UUID u = p.getUuid();
         String s = clasificar(p);
         if (s.equals(ESPECIAL) && d.tramo(ESPECIAL).cajas() == 0) {
            s = DEX;
         }
         int[] o = origen.get(u);
         Tramo donde = d.de(o[0]);
         if (!s.equals(DEX) && donde != null && donde.tipo().equals(s)) {
            obj.get(o[0])[o[1]] = u; // ya cayó en su sección
            continue;
         }
         boolean ok = s.equals(DEX) ? colocarDex(pc, obj, d, fija, tam, p) : alPrimerHueco(obj, d, d.tramo(s), u, tam, fija, 0);
         if (!ok && donde != null && donde == repetidos) {
            obj.get(o[0])[o[1]] = u; // va a REPETIDOS y ya está en REPETIDOS
            ok = true;
         }
         if (!ok) {
            ok = alPrimerHueco(obj, d, repetidos, u, tam, fija, 0);
         }
         if (!ok) {
            sinSitio.add(p);
         }
      }
      // REPETIDOS se rehace entero: por grupo huevo y con los de más 31 delante (un 5x31 nuevo se pone el primero)
      ultimosNombres = null;
      if (repetidos != null && repetidos.cajas() > 0) {
         int[] aRep = repetidos.indices();
         List<Pokemon> enRep = new ArrayList<>();
         for (int c : aRep) {
            UUID[] arr = obj.get(c);
            for (int h = 0; h < arr.length; h++) {
               Pokemon q = arr[h] == null ? null : pc.findByUUID(arr[h]);
               if (q != null) {
                  enRep.add(q);
                  arr[h] = null;
               }
            }
         }
         List<Pokemon> sobra = new ArrayList<>();
         String[] nom = repartirRepetidos(obj, aRep, enRep, sobra);
         sinSitio.addAll(sobra);
         ultimosNombres = new ArrayList<>();
         for (int c = 0; c < obj.size(); c++) {
            ultimosNombres.add(repetidos.contiene(c) ? nom[c - repetidos.desde()] : null);
         }
      }
      // sin sitio: vuelve a donde cayó; si ese hueco ya lo ocupa otro nuevo, al primer hueco vacío que haya
      for (Pokemon p : sinSitio) {
         int[] o = origen.get(p.getUuid());
         if (obj.get(o[0])[o[1]] == null) {
            obj.get(o[0])[o[1]] = p.getUuid();
            continue;
         }
         boolean puesto = false;
         for (int c = 0; c < obj.size() && !puesto; c++) {
            UUID[] arr = obj.get(c);
            for (int h = 0; h < arr.length && !puesto; h++) {
               if (arr[h] == null) {
                  arr[h] = p.getUuid();
                  puesto = true;
               }
            }
         }
      }
      return obj;
   }

   /** Nombres de las cajas REPETIDOS tras el último colocarNuevos (null en las demás), o null. */
   static List<String> ultimosNombres;

   /** Grupo de REPETIDOS: su grupo huevo principal, o "sin31" si no tiene ningún IV a 31. */
   static String grupoRepetido(Pokemon p) {
      return Criterio.perfectos(p) == 0 ? "sin31" : Crianza.principal(p);
   }

   private static int ordenGrupoRep(String g) {
      if (g.equals("sin31")) {
         return 1000;
      }
      int i = Crianza.GRUPOS.indexOf(g);
      return i < 0 ? 900 : i;
   }

   /** Por grupo huevo; dentro, más IVs a 31 primero, luego por Dex. Los que no tienen ningún 31, al final por Dex. */
   static final Comparator<Pokemon> ORDEN_REPETIDOS = Comparator
      .<Pokemon>comparingInt(p -> ordenGrupoRep(grupoRepetido(p)))
      .thenComparing(Comparator.comparingInt(Criterio::perfectos).reversed())
      .thenComparing(Criterio.POR_DEX);

   /**
    * Coloca REPETIDOS (cajas vacías en obj): cada grupo huevo empieza en caja nueva si así cabe todo;
    * si no, seguidos en el mismo orden. Devuelve el nombre de cada caja ("REPETIDOS CAMPO", "REPETIDOS SIN 31"...).
    */
   static String[] repartirRepetidos(Map<Integer, UUID[]> obj, int[] cajas, List<Pokemon> lista, List<Pokemon> sobrante) {
      List<Pokemon> l = new ArrayList<>(lista);
      l.sort(ORDEN_REPETIDOS);
      String[] nombres = new String[cajas.length];
      if (cajas.length == 0) {
         sobrante.addAll(l);
         return nombres;
      }
      int tam = obj.get(cajas[0]).length;
      List<List<Pokemon>> tramos = new ArrayList<>();
      List<String> claves = new ArrayList<>();
      for (Pokemon p : l) {
         String g = grupoRepetido(p);
         if (claves.isEmpty() || !claves.get(claves.size() - 1).equals(g)) {
            claves.add(g);
            tramos.add(new ArrayList<>());
         }
         tramos.get(tramos.size() - 1).add(p);
      }
      int necesarias = 0;
      for (List<Pokemon> t : tramos) {
         necesarias += (t.size() + tam - 1) / tam;
      }
      boolean separados = necesarias <= cajas.length;
      List<List<String>> enCaja = new ArrayList<>();
      for (int i = 0; i < cajas.length; i++) {
         enCaja.add(new ArrayList<>());
      }
      int c = 0;
      int h = 0;
      for (int k = 0; k < tramos.size(); k++) {
         if (separados && h > 0) {
            c++;
            h = 0;
         }
         for (Pokemon p : tramos.get(k)) {
            if (h >= tam) {
               c++;
               h = 0;
            }
            if (c >= cajas.length) {
               sobrante.add(p);
               continue;
            }
            obj.get(cajas[c])[h++] = p.getUuid();
            if (!enCaja.get(c).contains(claves.get(k))) {
               enCaja.get(c).add(claves.get(k));
            }
         }
      }
      Set<String> usados = new HashSet<>();
      for (int i = 0; i < cajas.length; i++) {
         List<String> gs = enCaja.get(i);
         String base = gs.isEmpty() ? "REPETIDOS"
            : "REPETIDOS " + (gs.get(0).equals("sin31") ? "SIN 31" : Crianza.cajaGrupo(gs.get(0))) + (gs.size() > 1 ? "+" : "");
         if (base.length() > 19) {
            base = base.substring(0, 19).trim();
         }
         String nom = base;
         for (int k = 2; !usados.add(nom) && k < 100; k++) {
            String suf = " " + k;
            nom = (base.length() + suf.length() > 19 ? base.substring(0, 19 - suf.length()).trim() : base) + suf;
         }
         nombres[i] = nom;
      }
      return nombres;
   }

   private static boolean esHuecoFijo(Disposicion d, boolean fija, int tam, int caja, int hueco) {
      return fija && d.esDex(caja) && (caja - d.dex0()) * tam + hueco < HUECOS_FIJOS;
   }

   /** Pone u en el primer hueco vacío de la sección, contando desde el índice "desde" dentro de ella. */
   private static boolean alPrimerHueco(Map<Integer, UUID[]> obj, Disposicion d, Tramo t, UUID u, int tam, boolean fija, int desde) {
      if (t == null) {
         return false;
      }
      for (int idx = desde; idx < t.cajas() * tam; idx++) {
         int c = t.desde() + idx / tam;
         int h = idx % tam;
         UUID[] arr = obj.get(c);
         if (arr != null && h < arr.length && arr[h] == null && !esHuecoFijo(d, fija, tam, c, h)) {
            arr[h] = u;
            return true;
         }
      }
      return false;
   }

   private static boolean colocarDex(ClientPC pc, Map<Integer, UUID[]> obj, Disposicion d, boolean fija, int tam, Pokemon p) {
      UUID u = p.getUuid();
      int dex = Criterio.dex(p);
      Tramo t = d.tramo(DEX);
      int idx = indiceFijo(dex);
      if (fija && idx >= 0) {
         if (idx >= t.cajas() * tam) {
            return false;
         }
         UUID[] arr = obj.get(t.desde() + idx / tam);
         int h = idx % tam;
         if (arr[h] == null) {
            arr[h] = u;
            return true;
         }
         Pokemon viejo = pc.findByUUID(arr[h]);
         if (Config.actual.reemplazarDexSiMejor && viejo != null && Criterio.dex(viejo) == dex && mejor(p, viejo)) {
            UUID v = arr[h];
            arr[h] = u;
            if (alPrimerHueco(obj, d, d.tramo(REPETIDOS), v, tam, fija, 0)) {
               return true;
            }
            arr[h] = v; // el viejo no tiene sitio en REPETIDOS: no se cambia
         }
         return false;
      }
      // extras (o Dex compacta): un ejemplar por especie en la sección DEX; el resto a REPETIDOS
      int desde = fija ? HUECOS_FIJOS : 0;
      for (int i = desde; i < t.cajas() * tam; i++) {
         UUID[] arr = obj.get(t.desde() + i / tam);
         UUID x = arr == null || i % tam >= arr.length ? null : arr[i % tam];
         if (x != null) {
            Pokemon q = pc.findByUUID(x);
            if (q != null && Criterio.dex(q) == dex) {
               return false;
            }
         }
      }
      return alPrimerHueco(obj, d, t, u, tam, fija, desde);
   }

   // ---------------------------------------------------------------- utilidades

   /**
    * true si cada caja lleva el nombre de la sección que le da la plantilla actual. Si no (plantilla
    * guardada sin aplicar, cajas renombradas a mano, otro número de cajas), colocar lo nuevo con la
    * plantilla actual lo mandaría a cajas que no son las suyas.
    */
   static boolean coincide(ClientPC pc) {
      Resultado r = Guia.resultado(pc);
      if (r == null) {
         return false;
      }
      List<ClientBox> cajas = pc.getBoxes();
      for (int c = 0; c < cajas.size(); c++) {
         Tramo t = r.disp().de(c);
         if (t == null || !t.tipo().equals(tipoDeNombre(cajas.get(c)))) {
            return false;
         }
      }
      return true;
   }

   /** true si alguna caja ya lleva nombre del mapa (para avisar de que ordenar todo lo rompe). */
   static boolean mapaAplicado(ClientPC pc) {
      for (ClientBox b : pc.getBoxes()) {
         if (DEX.equals(tipoDeNombre(b))) {
            return true;
         }
      }
      return false;
   }

   /** Skins conocidas del resource pack del servidor DiosesMon (respaldo explícito, manda siempre). */
   private static final Set<String> SKINS_SERVIDOR = Set.of("halloween", "halloween_witch", "halloween_zombi", "nether",
      "colegio", "colegio_chica", "colegio_chico", "zeus", "bingo", "rocket", "safari", "montana", "aqua", "magma", "taxi",
      "taxi_safari", "sleeping", "pokepad", "gigantamax", "lab");
   /** Aspects que Cobblemon u otros mods ponen por código (no salen de species_features de datos). */
   private static final String[] RUIDO_CODIGO = {"bucket-", "fished", "rainbow-", "male", "female", "genderless", "shiny",
      "-breed", "tree-", "color-", "standard"};
   private static final String[] PREFIJOS_NATURALES = {"gyarados-eye-color-", "magikarp-jump-", "regrown-tail-",
      "mooshtank-", "maushold-family-", "character-", "face-spots", "left-ear-spots", "right-ear-spots", "special-spots"};
   private static final String[] SUFIJOS_NATURALES = {"-forme", "-form", "-mode", "-cloak", "-sea", "-percent", "-striped",
      "-flower", "-color"};
   private static final Set<String> REGIONALES = Set.of("alolan", "galarian", "hisuian", "paldean");
   private static final Map<String, Set<String>> CACHE_FEAT = new HashMap<>();
   private static final Map<String, Set<String>> CACHE_RES = new HashMap<>();

   enum TipoEspecial { SKIN, SHINY, RARO, FUSION, REGIONAL, FORMA }

   /** Variaciones naturales que cambian cómo se ve y no son el valor por defecto (siempre RARO). */
   private static final String[] RAROS_SIEMPRE = {"sheared", "rainbow-"};

   /**
    * Variantes raras: aspect de una species feature (o de la lista RAROS_SIEMPRE) que cambia el modelo
    * (alguna variación de la especie lo usa) y que no es el valor por defecto de su feature.
    * Ej.: Mareep esquilado, cola pintada de Smeargle, ojos de Gyarados, dibujos de Magikarp.
    */
   static Set<String> aspectosRarosNaturales(Pokemon p) {
      Set<String> out = new java.util.TreeSet<>();
      if (!Config.actual.rarosAEspecial) {
         return out;
      }
      try {
         com.cobblemon.mod.common.pokemon.Species sp = p.getSpecies();
         Set<String> pintados = aspectosConResolver(sp);
         Map<String, Boolean> porDefecto = defectosDeFeatures(sp);
         for (String a : p.getAspects()) {
            String l = a.toLowerCase(Locale.ROOT);
            boolean siempre = false;
            for (String r : RAROS_SIEMPRE) {
               if (r.endsWith("-") ? l.startsWith(r) : l.equals(r)) {
                  siempre = true;
               }
            }
            if (l.contains("flower")) {
               continue; // colores de flor (Flabebe, Floette...): no son raros
            }
            if (siempre) {
               out.add(a);
            } else if (porDefecto.containsKey(l) && !porDefecto.get(l) && pintados.contains(l)) {
               out.add(a);
            }
         }
      } catch (Throwable ignored) {
      }
      return out;
   }

   private static final Map<String, Map<String, Boolean>> CACHE_DEF = new HashMap<>();

   /** Aspects de las features de una especie y si son el valor por defecto. */
   private static Map<String, Boolean> defectosDeFeatures(com.cobblemon.mod.common.pokemon.Species sp) {
      return CACHE_DEF.computeIfAbsent(sp.getName(), k -> {
         Map<String, Boolean> out = new HashMap<>();
         try {
            for (Object f : com.cobblemon.mod.common.api.pokemon.feature.SpeciesFeatures.getFeaturesFor(sp)) {
               if (f instanceof com.cobblemon.mod.common.api.pokemon.feature.ChoiceSpeciesFeatureProvider c) {
                  String def = c.getDefault() == null ? "" : c.getDefault().toLowerCase(Locale.ROOT);
                  for (String x : c.getAllAspects()) {
                     String l = x.toLowerCase(Locale.ROOT);
                     out.put(l, !def.isEmpty() && (l.equals(def) || l.endsWith("-" + def)));
                  }
               } else if (f instanceof com.cobblemon.mod.common.api.pokemon.feature.FlagSpeciesFeatureProvider fl && fl.isAspect()) {
                  boolean defTrue = "true".equalsIgnoreCase(String.valueOf(fl.getDefault()));
                  for (String x : fl.getKeys()) {
                     out.put(x.toLowerCase(Locale.ROOT), defTrue);
                  }
               }
            }
         } catch (Throwable ignored) {
         }
         return out;
      });
   }

   /** Por qué un Pokémon va a ESPECIAL, o null si no es especial. */
   static TipoEspecial tipoEspecial(Pokemon p) {
      Config c = Config.actual;
      if (Criterio.dex(p) <= 0 || (c.especialFusion && etiquetaFusion(p))) {
         return TipoEspecial.FUSION; // sin nº de Dex no cabe en otro sitio
      }
      if (c.especialSkin && !aspectosRaros(p).isEmpty()) {
         return TipoEspecial.SKIN;
      }
      if (c.especialShiny && p.getShiny()) {
         return TipoEspecial.SHINY;
      }
      if (!aspectosRarosNaturales(p).isEmpty()) {
         return TipoEspecial.RARO;
      }
      if (c.especialRegional && formaRara(p)) {
         for (String a : p.getAspects()) {
            if (REGIONALES.contains(a.toLowerCase(Locale.ROOT)) && !regionalPorDefecto(p)) {
               return TipoEspecial.REGIONAL;
            }
         }
         // el resto de formas (flores de Floette, Shellos, Basculin...) no son especiales: van como uno normal
      }
      return null;
   }

   /** Especies que solo existen en su forma regional (Mr. Rime, Obstagoon...): no cuentan como especial. */
   private static boolean regionalPorDefecto(Pokemon p) {
      try {
         FormData std = p.getSpecies().getStandardForm();
         return std != null && p.getForm() != null && std.getName().equalsIgnoreCase(p.getForm().getName());
      } catch (Throwable t) {
         return false;
      }
   }

   /**
    * Skins de verdad. Un aspect es skin si está en la lista del servidor, o si NO lo genera una species feature
    * ni es de una forma, y además alguna variación del modelo de esa especie lo usa (cambia cómo se ve).
    * Sin datos de modelos (fallo) se usa el filtro de prefijos/sufijos naturales.
    */
   static Set<String> aspectosRaros(Pokemon p) {
      Set<String> skins = new java.util.TreeSet<>();
      try {
         com.cobblemon.mod.common.pokemon.Species sp = p.getSpecies();
         Set<String> ruido = aspectosDeFeatures(sp);
         Set<String> formas = new HashSet<>();
         for (FormData f : sp.getForms()) {
            for (String a : f.getAspects()) {
               formas.add(a.toLowerCase(Locale.ROOT));
            }
         }
         if (sp.getStandardForm() != null) {
            for (String a : sp.getStandardForm().getAspects()) {
               formas.add(a.toLowerCase(Locale.ROOT));
            }
         }
         Set<String> pintados = aspectosConResolver(sp);
         for (String a : p.getAspects()) {
            String l = a.toLowerCase(Locale.ROOT);
            if (SKINS_SERVIDOR.contains(l)) {
               skins.add(a);
               continue;
            }
            if (contieneAlguno(l, RUIDO_CODIGO) || ruido.contains(l) || formas.contains(l) || REGIONALES.contains(l) || natural(l)) {
               continue;
            }
            if (pintados.isEmpty() || pintados.contains(l)) {
               skins.add(a);
            }
         }
      } catch (Throwable ignored) {
      }
      return skins;
   }

   private static boolean contieneAlguno(String l, String[] partes) {
      for (String x : partes) {
         if (x.startsWith("-") ? l.contains(x) : (x.endsWith("-") ? l.startsWith(x) : l.equals(x) || l.startsWith(x + "-"))) {
            return true;
         }
      }
      return false;
   }

   private static boolean natural(String l) {
      for (String pre : PREFIJOS_NATURALES) {
         if (l.startsWith(pre)) {
            return true;
         }
      }
      for (String suf : SUFIJOS_NATURALES) {
         if (l.endsWith(suf)) {
            return true;
         }
      }
      return false;
   }

   private static Set<String> aspectosDeFeatures(com.cobblemon.mod.common.pokemon.Species sp) {
      return CACHE_FEAT.computeIfAbsent(sp.getName(), k -> {
         Set<String> out = new HashSet<>();
         try {
            for (Object f : com.cobblemon.mod.common.api.pokemon.feature.SpeciesFeatures.getFeaturesFor(sp)) {
               if (f instanceof com.cobblemon.mod.common.api.pokemon.feature.ChoiceSpeciesFeatureProvider c) {
                  for (String x : c.getAllAspects()) {
                     out.add(x.toLowerCase(Locale.ROOT));
                  }
               } else if (f instanceof com.cobblemon.mod.common.api.pokemon.feature.FlagSpeciesFeatureProvider fl && fl.isAspect()) {
                  for (String x : fl.getKeys()) {
                     out.add(x.toLowerCase(Locale.ROOT));
                  }
               }
            }
         } catch (Throwable ignored) {
         }
         return out;
      });
   }

   private static Set<String> aspectosConResolver(com.cobblemon.mod.common.pokemon.Species sp) {
      return CACHE_RES.computeIfAbsent(sp.getName(), k -> {
         Set<String> out = new HashSet<>();
         try {
            var res = com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository.INSTANCE
               .getVariations().get(sp.getResourceIdentifier());
            if (res != null) {
               for (com.cobblemon.mod.common.client.render.ModelAssetVariation v : res.getVariations()) {
                  for (String a : v.getAspects()) {
                     out.add(a.toLowerCase(Locale.ROOT));
                  }
               }
            }
         } catch (Throwable ignored) {
         }
         return out;
      });
   }

   private static boolean esDitto(Pokemon p) {
      return "ditto".equalsIgnoreCase(p.getSpecies().getName());
   }

   private static boolean formaRara(Pokemon p) {
      try {
         FormData f = p.getForm();
         FormData std = p.getSpecies().getStandardForm();
         return f != null && std != null && !f.getName().equalsIgnoreCase(std.getName());
      } catch (Throwable t) {
         return false;
      }
   }

   private static boolean etiquetaFusion(Pokemon p) {
      try {
         for (String l : p.getSpecies().getLabels()) {
            if (l.toLowerCase(Locale.ROOT).contains("fusion")) {
               return true;
            }
         }
      } catch (Throwable ignored) {
      }
      return false;
   }

}
