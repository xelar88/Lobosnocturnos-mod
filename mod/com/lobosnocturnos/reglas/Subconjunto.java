package com.lobosnocturnos.reglas;

import java.util.ArrayDeque;
import java.util.List;

/**
 * Subconjunto de regex que admiten las reglas (17-reglas-remotas.md §6.2): lo que Java y JavaScript leen igual y no
 * se come la CPU. Anclada (^…$), ≤ 400 caracteres; literales, . \. \( \) \[ \] \d \s \w \b, clases [...] sin clases
 * dentro ni &&, (?:…) y (?&lt;nombre&gt;…), |, ? * + {m} {m,n} con n ≤ 256. Fuera: (?i) y demás modificadores,
 * lookaround, referencias atrás, \p{…}, perezosos y posesivos, {m,} y un grupo con cuantificador sin tope dentro que
 * se repite ((a+)+, (\s*x)*). El worker hace la misma comprobación.
 */
public final class Subconjunto {
   public static final int MAX = 400;
   private static final String ESCAPES = ".()[]{}*+?|^$\\/-dswbDSW";
   private static final String ESCAPES_CLASE = ".()[]{}*+?|^$\\/-dswDSW";

   private Subconjunto() {
   }

   private static final class Marco {
      boolean sinTope;
   }

   /** null si vale; si no, el motivo. Apunta en grupos los nombres de los grupos con nombre. */
   public static String revisar(String p, List<String> grupos) {
      if (p == null || p.isEmpty()) {
         return "patron vacío";
      }
      if (p.length() > MAX) {
         return "patron de más de " + MAX;
      }
      if (p.charAt(0) != '^' || p.charAt(p.length() - 1) != '$' || escapado(p, p.length() - 1)) {
         return "patron sin anclar (^…$)";
      }
      ArrayDeque<Marco> pila = new ArrayDeque<>();
      pila.push(new Marco());
      boolean cuantificable = false;
      Marco ultimoGrupo = null;
      int i = 1;
      int fin = p.length() - 1; // el $ final
      while (i < fin) {
         char c = p.charAt(i);
         if (c == '\\') {
            if (i + 1 >= fin) {
               return "\\ al final";
            }
            char n = p.charAt(i + 1);
            if (ESCAPES.indexOf(n) < 0) {
               return "escape \\" + n + " no admitido";
            }
            i += 2;
            cuantificable = n != 'b';
            ultimoGrupo = null;
         } else if (c == '[') {
            int j = i + 1;
            if (j < fin && p.charAt(j) == '^') {
               j++;
            }
            if (j < fin && p.charAt(j) == ']') {
               j++;
            }
            boolean cerrada = false;
            while (j < fin) {
               char d = p.charAt(j);
               if (d == '\\') {
                  if (j + 1 >= fin || ESCAPES_CLASE.indexOf(p.charAt(j + 1)) < 0) {
                     return "escape no admitido en una clase";
                  }
                  j += 2;
                  continue;
               }
               if (d == '[') {
                  return "clase dentro de una clase";
               }
               if (d == '&' && j + 1 < fin && p.charAt(j + 1) == '&') {
                  return "&& en una clase";
               }
               if (d == ']') {
                  cerrada = true;
                  break;
               }
               j++;
            }
            if (!cerrada) {
               return "clase sin cerrar";
            }
            i = j + 1;
            cuantificable = true;
            ultimoGrupo = null;
         } else if (c == '(') {
            if (i + 1 < fin && p.charAt(i + 1) == '?') {
               if (i + 2 < fin && p.charAt(i + 2) == ':') {
                  i += 3;
               } else if (i + 3 < fin && p.charAt(i + 2) == '<' && Character.isLetter(p.charAt(i + 3))) {
                  int j = i + 3;
                  while (j < fin && (Character.isLetterOrDigit(p.charAt(j)) && p.charAt(j) < 128)) {
                     j++;
                  }
                  if (j >= fin || p.charAt(j) != '>') {
                     return "nombre de grupo no válido";
                  }
                  String nombre = p.substring(i + 3, j);
                  if (Tipos.tipo(nombre) == null) {
                     return "grupo " + nombre + ": el nombre tiene que ser un tipo (nick, texto, numero, palabra, rango, clan)";
                  }
                  if (grupos.contains(nombre)) {
                     return "grupo " + nombre + " repetido";
                  }
                  grupos.add(nombre);
                  i = j + 1;
               } else {
                  return "grupo (?… no admitido";
               }
            } else {
               i++;
            }
            pila.push(new Marco());
            cuantificable = false;
            ultimoGrupo = null;
         } else if (c == ')') {
            if (pila.size() <= 1) {
               return ") sin abrir";
            }
            Marco m = pila.pop();
            if (m.sinTope) {
               pila.peek().sinTope = true;
            }
            ultimoGrupo = m;
            cuantificable = true;
            i++;
         } else if (c == '*' || c == '+' || c == '?' || c == '{') {
            if (!cuantificable) {
               return "cuantificador suelto en " + i;
            }
            boolean sinTope;
            boolean repite;
            if (c == '{') {
               int j = p.indexOf('}', i);
               if (j < 0 || j >= fin) {
                  return "{ sin cerrar";
               }
               String dentro = p.substring(i + 1, j);
               if (!dentro.matches("[0-9]{1,3}(,[0-9]{1,3})?")) {
                  return "cuantificador {" + dentro + "} no admitido";
               }
               String[] mn = dentro.split(",");
               int m = Integer.parseInt(mn[0]);
               int n = mn.length > 1 ? Integer.parseInt(mn[1]) : m;
               if (n > 256 || m > n) {
                  return "cuantificador {" + dentro + "} fuera de límites";
               }
               sinTope = false;
               repite = n > 1;
               i = j + 1;
            } else {
               sinTope = c != '?';
               repite = c != '?';
               i++;
            }
            if (i < fin && (p.charAt(i) == '?' || p.charAt(i) == '+')) {
               return "cuantificador perezoso o posesivo";
            }
            if (ultimoGrupo != null && ultimoGrupo.sinTope && repite) {
               return "cuantificador anidado sobre un grupo sin tope";
            }
            if (sinTope) {
               pila.peek().sinTope = true;
            }
            cuantificable = false;
            ultimoGrupo = null;
         } else if (c == '^' || c == '$') {
            return c + " en medio del patrón";
         } else if (c == '|') {
            cuantificable = false;
            ultimoGrupo = null;
            i++;
         } else {
            cuantificable = true;
            ultimoGrupo = null;
            i++;
         }
      }
      if (pila.size() != 1) {
         return "grupo sin cerrar";
      }
      return null;
   }

   private static boolean escapado(String p, int pos) {
      int n = 0;
      for (int k = pos - 1; k >= 0 && p.charAt(k) == '\\'; k--) {
         n++;
      }
      return n % 2 == 1;
   }
}
