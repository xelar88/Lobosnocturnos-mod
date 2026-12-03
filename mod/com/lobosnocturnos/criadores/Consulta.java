package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Búsqueda escrita en el PC. Palabras separadas por espacio = Y; " o " o "|" = O; "-" delante = NO.
 * Ejemplos: "charmander shiny", "5x31 grupo:dragon macho", "ata31 vel31 oculta | ditto", "nv>50 -shiny",
 * "tipo:fuego", "nat:firme", "#25", "legend". Lo que no se entiende se busca en el nombre (y mote).
 */
final class Consulta {
   /** Una condición suelta; el texto es para la ayuda ("5×31", "grupo Dragón"...). */
   record Termino(String texto, boolean negado, Predicate<Ficha> prueba) {
      boolean cumple(Ficha p) {
         boolean r;
         try {
            r = prueba.test(p);
         } catch (Throwable t) {
            r = false;
         }
         return negado != r;
      }
   }

   private static final Pattern N31 = Pattern.compile("([1-6])\\s*(?:x|×|\\*)\\s*31|([1-6])iv");
   private static final Pattern NIVEL = Pattern.compile("(?:nv|nivel|lv)\\s*(>=|<=|>|<|=)\\s*(\\d{1,3})");
   private static final String[] STAT = {"ps", "ata", "def", "ate", "dfe", "vel"};
   private static final Map<String, String> TIPOS = Map.ofEntries(
      Map.entry("normal", "normal"), Map.entry("fuego", "fire"), Map.entry("agua", "water"), Map.entry("planta", "grass"),
      Map.entry("electrico", "electric"), Map.entry("hielo", "ice"), Map.entry("lucha", "fighting"), Map.entry("veneno", "poison"),
      Map.entry("tierra", "ground"), Map.entry("volador", "flying"), Map.entry("psiquico", "psychic"), Map.entry("bicho", "bug"),
      Map.entry("roca", "rock"), Map.entry("fantasma", "ghost"), Map.entry("dragon", "dragon"), Map.entry("siniestro", "dark"),
      Map.entry("acero", "steel"), Map.entry("hada", "fairy"));

   /** Alternativas (O); cada una es una lista de términos (Y). Vacía = no hay búsqueda. */
   private final List<List<Termino>> alternativas;
   final String texto;

   private Consulta(String texto, List<List<Termino>> alternativas) {
      this.texto = texto;
      this.alternativas = alternativas;
   }

   boolean vacia() {
      return this.alternativas.isEmpty();
   }

   boolean cumple(Pokemon p) {
      return cumple(Ficha.de(p));
   }

   /** Lo mismo con datos simples (también lo usa el banco de pruebas). */
   boolean cumple(Ficha p) {
      for (List<Termino> y : this.alternativas) {
         boolean todos = true;
         for (Termino t : y) {
            if (!t.cumple(p)) {
               todos = false;
               break;
            }
         }
         if (todos) {
            return true;
         }
      }
      return false;
   }

   /** Resumen legible: "5×31 y macho · o · Ditto". */
   String resumen() {
      List<String> partes = new ArrayList<>();
      for (List<Termino> y : this.alternativas) {
         List<String> ts = new ArrayList<>();
         for (Termino t : y) {
            ts.add((t.negado() ? "no " : "") + t.texto());
         }
         partes.add(String.join(" y ", ts));
      }
      return String.join("  ·  o  ·  ", partes);
   }

   static Consulta de(String texto) {
      String limpio = texto == null ? "" : texto.trim();
      List<List<Termino>> alt = new ArrayList<>();
      // " o " y "|" separan alternativas; "5x31" etc. se normaliza antes para no partirlo
      for (String parte : Criterio.comparable(limpio).split("\\s+o\\s+|\\|")) {
         List<Termino> y = new ArrayList<>();
         String p = parte.trim();
         // "5 x 31" -> "5x31", "nv > 50" -> "nv>50"
         p = p.replaceAll("([1-6])\\s*(x|×|\\*)\\s*31", "$1x31").replaceAll("(nv|nivel|lv)\\s*(>=|<=|>|<|=)\\s*", "$1$2")
            .replaceAll("(\\w+):\\s+", "$1:");
         for (String palabra : p.split("\\s+")) {
            if (palabra.isEmpty() || palabra.equals("y")) {
               continue;
            }
            boolean neg = false;
            while (palabra.length() > 1 && (palabra.charAt(0) == '-' || palabra.charAt(0) == '!')) {
               neg = !neg;
               palabra = palabra.substring(1);
            }
            Termino t = termino(palabra, neg);
            if (t != null) {
               y.add(t);
            }
         }
         if (!y.isEmpty()) {
            alt.add(y);
         }
      }
      return new Consulta(limpio, alt);
   }

   private static Termino termino(String w, boolean neg) {
      switch (w) {
         case "shiny", "variocolor" -> {
            return new Termino("shiny", neg, Ficha::shiny);
         }
         case "macho" -> {
            return new Termino("macho", neg, p -> p.sexo() == Gender.MALE);
         }
         case "hembra" -> {
            return new Termino("hembra", neg, p -> p.sexo() == Gender.FEMALE);
         }
         case "sinsexo", "sinGenero", "singenero", "neutro" -> {
            return new Termino("sin sexo", neg, p -> p.sexo() == Gender.GENDERLESS);
         }
         case "oculta", "ho", "ha" -> {
            return new Termino("habilidad oculta", neg, Ficha::oculta);
         }
         case "legend", "legendario", "legendarios", "legendaria" -> {
            return new Termino("legendario", neg, Ficha::legendario);
         }
         case "ditto" -> {
            return new Termino("Ditto", neg, Ficha::ditto);
         }
         case "grande", "grandes" -> {
            return new Termino("grande", neg, p -> p.escala() > 1.05F);
         }
         case "pequeno", "pequenos", "pequena", "pequenas", "enano" -> {
            return new Termino("pequeño", neg, p -> p.escala() < 0.95F);
         }
         case "mote" -> {
            return new Termino("con mote", neg, p -> p.mote() != null);
         }
         default -> {
         }
      }
      Matcher m = N31.matcher(w);
      if (m.matches()) {
         int n = Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(2));
         return new Termino(n + "×31", neg, p -> p.perfectos() >= n);
      }
      for (int i = 0; i < 6; i++) {
         if (w.equals(STAT[i] + "31") || w.equals("31" + STAT[i])) {
            int bit = 1 << i;
            return new Termino("31 en " + Criterio.STAT_CORTO[i], neg, p -> (p.mascara31() & bit) != 0);
         }
      }
      m = NIVEL.matcher(w);
      if (m.matches()) {
         String op = m.group(1);
         int v = Integer.parseInt(m.group(2));
         return new Termino("nivel " + op + " " + v, neg, p -> compara(p.nivel(), op, v));
      }
      if (w.length() > 1 && w.charAt(0) == '#') {
         try {
            int dex = Integer.parseInt(w.substring(1));
            return new Termino("#" + dex, neg, p -> p.dex() == dex);
         } catch (NumberFormatException ignorado) {
         }
      }
      int dp = w.indexOf(':');
      if (dp > 0 && dp < w.length() - 1) {
         String clave = w.substring(0, dp), valor = w.substring(dp + 1);
         switch (clave) {
            case "grupo", "g", "huevo" -> {
               return new Termino("grupo " + valor, neg, p -> grupoCoincide(p, valor));
            }
            case "tipo", "t" -> {
               String en = TIPOS.getOrDefault(valor, valor);
               return new Termino("tipo " + valor, neg, p -> tipoCoincide(p, en));
            }
            case "nat", "naturaleza" -> {
               return new Termino("naturaleza " + valor, neg, p -> Criterio.comparable(p.naturaleza()).startsWith(valor)
                  || p.naturalezaId().startsWith(valor));
            }
            case "caja" -> {
               return null; // reservado: la caja la marca el PC, no el Pokémon
            }
            default -> {
            }
         }
      }
      String letras = soloLetras(w);
      return new Termino("\"" + w + "\"", neg, p -> contiene(p.nombre(), w, letras) || contiene(p.especie(), w, letras)
         || p.mote() != null && contiene(p.mote(), w, letras));
   }

   /**
    * ¿El nombre contiene lo escrito? Sin mayúsculas ni tildes y, si hace falta, sin signos: "farfetchd" encuentra
    * Farfetch'd, "mrmime" a Mr. Mime y "porygonz" a Porygon-Z.
    */
   static boolean contiene(String nombre, String w, String letras) {
      if (nombre == null || nombre.isEmpty()) {
         return false;
      }
      String n = Criterio.comparable(nombre);
      return n.contains(w) || !letras.isEmpty() && soloLetras(n).contains(letras);
   }

   static String soloLetras(String s) {
      StringBuilder sb = new StringBuilder(s.length());
      for (int i = 0; i < s.length(); i++) {
         char c = s.charAt(i);
         if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') {
            sb.append(c);
         }
      }
      return sb.toString();
   }

   private static boolean compara(int a, String op, int b) {
      return switch (op) {
         case ">" -> a > b;
         case "<" -> a < b;
         case ">=" -> a >= b;
         case "<=" -> a <= b;
         default -> a == b;
      };
   }

   private static boolean grupoCoincide(Ficha p, String valor) {
      List<String> gs = p.grupos();
      for (String g : gs) {
         if (g.startsWith(valor) || Criterio.comparable(Crianza.nombreGrupo(g)).startsWith(valor)) {
            return true;
         }
      }
      return false;
   }

   private static boolean tipoCoincide(Ficha p, String en) {
      return en.equals(p.tipo1()) || en.equals(p.tipo2());
   }
}
