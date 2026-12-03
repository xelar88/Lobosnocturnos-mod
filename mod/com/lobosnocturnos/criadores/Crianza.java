package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.api.abilities.Ability;
import com.cobblemon.mod.common.api.abilities.PotentialAbility;
import com.cobblemon.mod.common.api.moves.BenchedMove;
import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Nature;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.abilities.HiddenAbilityType;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.class_2561;

/**
 * Lo que sabe un criador. Los grupos huevo NO llegan al cliente, así que salen de egggroups.json
 * (dex → grupos, extraído de Cobblemon); los movimientos huevo, de eggmoves.json. La habilidad
 * oculta sí llega: el AbilityPool de la forma va en la sincronización de especies.
 */
final class Crianza {
   /** Grupos en su orden canónico (el de los juegos): así se ordena la sección CRIANZA. */
   static final List<String> GRUPOS = List.of("monster", "water_1", "bug", "flying", "field", "fairy", "grass",
      "human_like", "water_3", "mineral", "amorphous", "water_2", "ditto", "dragon", "undiscovered");
   private static final Map<String, String> NOMBRE = new HashMap<>();
   /** Nombre de caja (ASCII, corto): el servidor rechaza tildes y símbolos. */
   private static final Map<String, String> CAJA = new HashMap<>();

   static {
      String[][] t = {
         {"monster", "Monstruo", "MONSTRUO"}, {"water_1", "Agua 1", "AGUA1"}, {"bug", "Bicho", "BICHO"},
         {"flying", "Volador", "VOLADOR"}, {"field", "Campo", "CAMPO"}, {"fairy", "Hada", "HADA"},
         {"grass", "Planta", "PLANTA"}, {"human_like", "Humanoide", "HUMANO"}, {"water_3", "Agua 3", "AGUA3"},
         {"mineral", "Mineral", "MINERAL"}, {"amorphous", "Amorfo", "AMORFO"}, {"water_2", "Agua 2", "AGUA2"},
         {"ditto", "Ditto", "DITTO"}, {"dragon", "Dragón", "DRAGON"}, {"undiscovered", "Desconocido", "DESCON"}};
      for (String[] f : t) {
         NOMBRE.put(f[0], f[1]);
         CAJA.put(f[0], f[2]);
      }
   }

   private static Map<String, List<String>> grupos;
   private static Map<String, List<String>> movHuevo;

   private Crianza() {
   }

   private static Map<String, List<String>> leer(String archivo) {
      try (InputStream in = Crianza.class.getResourceAsStream("/assets/lobosnocturnos/crianza/" + archivo)) {
         if (in != null) {
            Map<String, List<String>> m = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8),
               new TypeToken<Map<String, List<String>>>() {
               }.getType());
            if (m != null) {
               return m;
            }
         }
      } catch (Throwable e) {
         System.err.println("[Lobos] No se pudo leer " + archivo + ": " + e);
      }
      return new HashMap<>();
   }

   static synchronized List<String> grupos(int dex) {
      if (grupos == null) {
         grupos = leer("egggroups.json");
      }
      List<String> l = grupos.get(String.valueOf(dex));
      if (l == null) {
         l = gruposDeEspecie(dex);
         grupos.put(String.valueOf(dex), l);
      }
      return l;
   }

   /** Especies que no vienen en egggroups.json (generaciones nuevas): sus grupos según Cobblemon. */
   private static List<String> gruposDeEspecie(int dex) {
      List<String> out = new java.util.ArrayList<>();
      try {
         com.cobblemon.mod.common.pokemon.Species s = com.cobblemon.mod.common.api.pokemon.PokemonSpecies.getByPokedexNumber(dex, "cobblemon");
         if (s != null) {
            for (Object e : s.getEggGroups()) {
               out.add(((Enum<?>) e).name().toLowerCase(Locale.ROOT));
            }
         }
      } catch (Throwable ignored) {
      }
      return out;
   }

   /** Último nº de Dex registrado en el juego (crece con cada generación que añada el servidor). */
   static int ultimoDex() {
      int max = Mapa.ULTIMO_DEX;
      try {
         for (com.cobblemon.mod.common.pokemon.Species s : com.cobblemon.mod.common.api.pokemon.PokemonSpecies.getSpecies()) {
            max = Math.max(max, s.getNationalPokedexNumber());
         }
      } catch (Throwable ignored) {
      }
      return max;
   }

   static List<String> grupos(Pokemon p) {
      return grupos(Criterio.dex(p));
   }

   private static Map<String, Integer> bases;

   /** Forma base de su línea evolutiva (la que sale del huevo), por nº de Dex. base.json sale de los datos de Cobblemon. */
   static synchronized int base(int dex) {
      if (bases == null) {
         bases = new HashMap<>();
         try (InputStream in = Crianza.class.getResourceAsStream("/assets/lobosnocturnos/crianza/base.json")) {
            if (in != null) {
               Map<String, Integer> m = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8),
                  new TypeToken<Map<String, Integer>>() {
                  }.getType());
               if (m != null) {
                  bases.putAll(m);
               }
            }
         } catch (Throwable e) {
            System.err.println("[Lobos] No se pudo leer base.json: " + e);
         }
      }
      return bases.getOrDefault(String.valueOf(dex), dex);
   }

   /** Grupos con los que cría la línea (si la base es un bebé Desconocido, los de su evolución). */
   static List<String> gruposLinea(int base) {
      List<String> g = grupos(base);
      if (!g.isEmpty() && !g.contains("undiscovered")) {
         return g;
      }
      for (int d = 1, fin = ultimoDex(); d <= fin; d++) {
         if (d != base && base(d) == base) {
            List<String> e = grupos(d);
            if (!e.isEmpty() && !e.contains("undiscovered")) {
               return e;
            }
         }
      }
      return g;
   }

   /** Proporción de machos de la especie (0..1), o -1 si no tiene género. */
   static float machos(int dex) {
      try {
         com.cobblemon.mod.common.pokemon.Species s = com.cobblemon.mod.common.api.pokemon.PokemonSpecies.getByPokedexNumber(dex, "cobblemon");
         return s == null ? 0.5F : s.getMaleRatio();
      } catch (Throwable t) {
         return 0.5F;
      }
   }

   static String nombreGrupo(String g) {
      return NOMBRE.getOrDefault(g, g);
   }

   static String cajaGrupo(String g) {
      return CAJA.getOrDefault(g, g.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", ""));
   }

   /**
    * Grupo principal: el primero de la especie (el que da la Pokédex: Woobat = Campo, Quaxly = Volador).
    * Los bebés sin grupo (Pichu, Riolu...) van con el de su línea; "undiscovered" si no cría o no hay datos.
    */
   static String principal(Pokemon p) {
      if (esDitto(p)) {
         return "ditto";
      }
      int dex = Criterio.dex(p);
      return PRINCIPAL.computeIfAbsent(dex, d -> {
         List<String> l = grupos(d);
         if (l.isEmpty() || l.contains("undiscovered")) {
            l = gruposLinea(base(d));
         }
         return l.isEmpty() ? "undiscovered" : l.get(0);
      });
   }

   private static final Map<Integer, String> PRINCIPAL = new java.util.concurrent.ConcurrentHashMap<>();

   static boolean esDitto(Pokemon p) {
      return "ditto".equalsIgnoreCase(p.getSpecies().getName());
   }

   /** Puede poner huevos: tiene grupo y no es Desconocido. */
   static boolean cria(Pokemon p) {
      List<String> l = grupos(p);
      return !l.isEmpty() && !l.contains("undiscovered");
   }

   /** a y b pueden criar juntos: Ditto con todo menos Desconocido y otro Ditto; si no, grupo común y macho + hembra. */
   static boolean compatibles(Pokemon a, Pokemon b) {
      if (a == b || a.getUuid().equals(b.getUuid()) || !cria(a) || !cria(b)) {
         return false;
      }
      boolean da = esDitto(a);
      boolean db = esDitto(b);
      if (da && db) {
         return false;
      }
      if (da || db) {
         return true;
      }
      Gender ga = a.getGender();
      Gender gb = b.getGender();
      boolean sexos = (ga == Gender.MALE && gb == Gender.FEMALE) || (ga == Gender.FEMALE && gb == Gender.MALE);
      if (!sexos) {
         return false;
      }
      for (String g : grupos(a)) {
         if (!g.equals("ditto") && grupos(b).contains(g)) {
            return true;
         }
      }
      return false;
   }

   // ---------------------------------------------------------------- habilidad, naturaleza, movimientos

   /** La habilidad que tiene es la OCULTA de su forma (y no está también entre las normales). */
   static boolean oculta(Pokemon p) {
      try {
         Ability ab = p.getAbility();
         if (ab == null || ab.getTemplate() == null) {
            return false;
         }
         String nombre = ab.getTemplate().getName();
         boolean comoOculta = false;
         boolean comoNormal = false;
         for (PotentialAbility pa : p.getForm().getAbilities()) {
            if (pa.getTemplate() == null || !nombre.equalsIgnoreCase(pa.getTemplate().getName())) {
               continue;
            }
            if (pa.getType() instanceof HiddenAbilityType) {
               comoOculta = true;
            } else {
               comoNormal = true;
            }
         }
         return comoOculta && !comoNormal;
      } catch (Throwable t) {
         return false;
      }
   }

   static String habilidad(Pokemon p) {
      try {
         Ability ab = p.getAbility();
         return class_2561.method_43471(ab.getDisplayName()).getString();
      } catch (Throwable t) {
         return "?";
      }
   }

   static String naturaleza(Nature n) {
      try {
         return class_2561.method_43471(n.getDisplayName()).getString();
      } catch (Throwable t) {
         return n == null ? "?" : n.getName().method_12832();
      }
   }

   private static List<Nature> naturalezasOrdenadas;
   private static String idiomaNaturalezas;

   /** Las 25 naturalezas por su nombre traducido; se ordenan una vez por idioma, no en cada fotograma. */
   static List<Nature> naturalezasOrdenadas() {
      List<Nature> todas = new ArrayList<>(com.cobblemon.mod.common.api.pokemon.Natures.all());
      String idioma = todas.isEmpty() ? "" : naturaleza(todas.get(0)); // si cambia la traduccion, se reordena
      if (naturalezasOrdenadas == null || !idioma.equals(idiomaNaturalezas)) {
         List<Nature> ns = todas;
         ns.sort((a, b) -> naturaleza(a).compareToIgnoreCase(naturaleza(b)));
         naturalezasOrdenadas = List.copyOf(ns);
         idiomaNaturalezas = idioma;
      }
      return naturalezasOrdenadas;
   }

   static String naturaleza(Pokemon p) {
      return naturaleza(p.getNature());
   }

   /** "+Atq -AtE" (vacío si es neutra). */
   static String efectoNaturaleza(Nature n) {
      try {
         if (n.getIncreasedStat() == null || n.getIncreasedStat() == n.getDecreasedStat()) {
            return "neutra";
         }
         return "+" + corto(n.getIncreasedStat()) + " -" + corto(n.getDecreasedStat());
      } catch (Throwable t) {
         return "";
      }
   }

   private static String corto(Object stat) {
      for (int i = 0; i < Criterio.SEIS.length; i++) {
         if (Criterio.SEIS[i] == stat) {
            return Criterio.STAT_CORTO[i];
         }
      }
      return "?";
   }

   static String genero(Pokemon p) {
      Gender g = p.getGender();
      return g == Gender.MALE ? "♂" : g == Gender.FEMALE ? "♀" : "";
   }

   static int colorGenero(Pokemon p) {
      Gender g = p.getGender();
      return g == Gender.MALE ? 0xFF6FA8FF : g == Gender.FEMALE ? 0xFFFF7FB0 : Paleta.PLATA;
   }

   static synchronized List<String> movHuevo(int dex) {
      if (movHuevo == null) {
         movHuevo = leer("eggmoves.json");
      }
      List<String> l = movHuevo.get(String.valueOf(dex));
      return l == null ? List.of() : l;
   }

   /** Ids normalizados ("fakeout") de todo lo que conoce: movimientos activos y del banco. */
   static Set<String> conoce(Pokemon p) {
      Set<String> s = new LinkedHashSet<>();
      try {
         for (Move m : p.getMoveSet().getMoves()) {
            if (m != null) {
               s.add(id(m.getName()));
            }
         }
      } catch (Throwable ignored) {
      }
      try {
         for (BenchedMove b : p.getBenchedMoves()) {
            s.add(id(b.getMoveTemplate().getName()));
         }
      } catch (Throwable ignored) {
      }
      return s;
   }

   static String id(String nombre) {
      return nombre == null ? "" : nombre.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
   }

   /** Movimientos huevo de su especie que ya conoce. */
   static List<String> huevoQueConoce(Pokemon p) {
      Set<String> c = conoce(p);
      List<String> l = new ArrayList<>();
      for (String m : movHuevo(Criterio.dex(p))) {
         if (c.contains(m)) {
            l.add(m);
         }
      }
      return l;
   }

   private static final Map<String, String> NOMBRES_MOV = new HashMap<>();

   static String nombreMovimiento(String id) {
      return NOMBRES_MOV.computeIfAbsent(id, k -> {
         try {
            MoveTemplate t = Moves.getByName(k);
            if (t != null) {
               return t.getDisplayName().getString();
            }
         } catch (Throwable ignored) {
         }
         return k;
      });
   }

   // ---------------------------------------------------------------- parejas

   /** Una pareja posible para el Pokémon elegido, con lo que aporta. */
   record Pareja(Pokemon p, int caja, int hueco, int puntos, int nuevos31, String motivo) {
   }

   /**
    * Parejas compatibles ordenadas por utilidad para criar al objetivo: primero Ditto con 6 IVs a 31,
    * luego quien aporta más IVs a 31 que le faltan, más 31 en total, la misma naturaleza y habilidad oculta.
    */
   static List<Pareja> parejas(Pokemon obj, List<Pokemon> todos, Map<java.util.UUID, int[]> donde) {
      List<Pareja> l = new ArrayList<>();
      if (obj == null || !cria(obj)) {
         return l;
      }
      int mo = Criterio.mascara31(obj);
      for (Pokemon c : todos) {
         if (!compatibles(obj, c)) {
            continue;
         }
         int mc = Criterio.mascara31(c);
         int nuevos = Integer.bitCount(mc & ~mo);
         int total = Integer.bitCount(mc);
         boolean misma = c.getNature() == obj.getNature();
         boolean ho = oculta(c);
         boolean ditto6 = esDitto(c) && total == 6;
         int puntos = (ditto6 ? 1000 : 0) + nuevos * 100 + total * 20 + (misma ? 30 : 0) + (ho ? 15 : 0);
         List<String> m = new ArrayList<>();
         if (nuevos > 0) {
            StringBuilder sb = new StringBuilder("+");
            for (int i = 0; i < 6; i++) {
               if ((mc & ~mo & (1 << i)) != 0) {
                  sb.append(sb.length() > 1 ? " " : "").append(Criterio.STAT_CORTO[i]);
               }
            }
            m.add(sb.toString());
         }
         if (misma) {
            m.add("misma naturaleza");
         }
         if (ho) {
            m.add("hab. oculta");
         }
         int[] pos = donde.get(c.getUuid());
         l.add(new Pareja(c, pos == null ? -1 : pos[0], pos == null ? -1 : pos[1], puntos, nuevos, String.join(" · ", m)));
      }
      l.sort(Comparator.comparingInt(Pareja::puntos).reversed().thenComparing(x -> x.p(), Criterio.POR_DEX));
      return l;
   }

   // ---------------------------------------------------------------- sección CRIANZA del mapa

   /** Orden de criador: Ditto (más 31, luego naturaleza), después por grupo huevo principal, especie y 31. */
   static final Comparator<Pokemon> ORDEN_CRIANZA = Comparator
      .<Pokemon>comparingInt(p -> esDitto(p) ? 0 : 1)
      .thenComparingInt(p -> esDitto(p) ? 0 : GRUPOS.indexOf(principal(p)))
      .thenComparingInt(p -> esDitto(p) ? 0 : Criterio.dex(p))
      .thenComparing(Comparator.comparingInt(Criterio::perfectos).reversed())
      .thenComparing(p -> esDitto(p) ? naturaleza(p) : "")
      .thenComparing(Criterio.POR_DEX);

   /**
    * Nombre de una caja de CRIANZA según lo que lleva: "CRIA DITTO", "CRIA MONSTRUO", "CRIA AGUA1-BICHO",
    * "CRIA CAMPO+2"... siempre ASCII [A-Za-z0-9 _+-] y como mucho 19 caracteres. Vacía: "CRIA LIBRE".
    */
   static String nombreCaja(List<Pokemon> contenido) {
      List<String> gs = new ArrayList<>();
      for (Pokemon p : contenido) {
         String g = principal(p);
         if (!gs.contains(g)) {
            gs.add(g);
         }
      }
      gs.sort(Comparator.comparingInt(GRUPOS::indexOf));
      if (gs.isEmpty()) {
         return "CRIA LIBRE";
      }
      String base = "CRIA " + cajaGrupo(gs.get(0));
      if (gs.size() == 1) {
         return Motor.filtrar(base);
      }
      String dos = base + "-" + cajaGrupo(gs.get(1));
      if (gs.size() == 2 && dos.length() <= 19) {
         return dos;
      }
      if (gs.size() > 2 && dos.length() + 2 <= 19) {
         return dos + "+" + Math.min(9, gs.size() - 2);
      }
      return Motor.filtrar(base + "+" + Math.min(9, gs.size() - 1));
   }

   static List<String> ordenGrupos(List<String> l) {
      List<String> c = new ArrayList<>(l);
      c.sort(Comparator.comparingInt(GRUPOS::indexOf));
      return Collections.unmodifiableList(c);
   }
}
