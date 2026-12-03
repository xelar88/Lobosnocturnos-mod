package com.lobosnocturnos.criadores;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * Cuentas de «Traer aquí» (2-dic-2026), sin nada de Minecraft para poder probarlas fuera del juego: qué se trae a la
 * caja que miras, cuánto cabe y adónde ir si no cabe. Nunca se saca nada de DEX, COMP, PLAN ni de las cajas
 * bloqueadas, ni se trae nada a ellas (el Motor tampoco movería las bloqueadas: la vista previa mentiría).
 */
final class Traer {
   private Traer() {
   }

   /** Cajas que el buscador no toca por su nombre (como el resto del PC del clan: por cómo empieza). */
   static boolean intocable(String nombre) {
      String n = nombre == null ? "" : nombre.trim().toUpperCase(Locale.ROOT);
      return palabra(n, "DEX") || palabra(n, "COMP") || palabra(n, "PLAN");
   }

   /** Igual que Mapa.palabra (aquí sin depender de Minecraft, para el banco de pruebas): «PLANTA» no es PLAN. */
   private static boolean palabra(String n, String t) {
      return n.startsWith(t) && (n.length() == t.length() || !Character.isLetter(n.charAt(t.length())));
   }

   /** Por qué no se toca una caja (null = se puede). */
   static String porQue(String nombre, boolean bloqueada) {
      if (intocable(nombre)) {
         return "es DEX, COMP o PLAN";
      }
      return bloqueada ? "está bloqueada" : null;
   }

   /**
    * Lo que enseña el botón: candidatos = resultados que se pueden traer (fuera de esta caja y de las protegidas);
    * caben = huecos de esta caja que pueden recibirlos (vacíos o con algo que no cumple, que sale a cambio);
    * fuera = todos los resultados fuera de esta caja (también los protegidos).
    */
   record Resumen(int candidatos, int caben, int fuera, String aquiNo) {
      int traeria() {
         return Math.min(this.candidatos, this.caben);
      }

      /** ¿Se enseña el botón? Solo si hay resultados fuera de la caja que miras. */
      boolean visible() {
         return this.fuera > 0;
      }

      /** ¿Se puede pulsar? */
      boolean activo() {
         return this.aquiNo == null && this.candidatos > 0;
      }

      /** Texto del botón, largo o corto. */
      String etiqueta(boolean corto) {
         if (!activo()) {
            return corto ? "Traer" : "Traer aquí";
         }
         if (this.caben >= this.candidatos) {
            return corto ? "Traer " + this.candidatos : "Traer aquí (" + this.candidatos + ")";
         }
         return corto ? this.caben + " de " + this.candidatos : "Caben " + this.caben + " de " + this.candidatos;
      }

      /** Ayuda del botón (y aviso si se pulsa sin poder). */
      String ayuda(int cajaLibre) {
         if (this.aquiNo != null) {
            return "No se puede traer aquí: esta caja " + this.aquiNo + ". Ve a otra caja y vuelve a pulsar.";
         }
         if (this.candidatos == 0) {
            return "Lo que buscas fuera de esta caja está solo en cajas DEX, COMP, PLAN o bloqueadas, que no se tocan.";
         }
         String base = "Trae a esta caja lo que encuentra la búsqueda (Enter en el buscador hace lo mismo). Antes ves qué entra y qué sale.";
         if (this.caben >= this.candidatos) {
            return base;
         }
         String libre = cajaLibre >= 0 ? " La caja " + (cajaLibre + 1) + " está vacía: en la vista previa puedes ir allí." : "";
         if (this.caben == 0) {
            return "Aquí no cabe ninguno: esta caja ya está llena de lo que buscas." + libre;
         }
         return "Caben " + this.caben + " de " + this.candidatos + ": se traen los que caben." + libre;
      }
   }

   /**
    * @param por cuántos cumplen en cada caja
    * @param tam huecos de la caja que miras
    * @param noSe por qué no se toca cada caja (null = se puede)
    */
   static Resumen resumen(int[] por, int caja, int tam, IntFunction<String> noSe) {
      int cand = 0;
      int fuera = 0;
      for (int c = 0; c < por.length; c++) {
         if (c == caja || por[c] <= 0) {
            continue;
         }
         fuera += por[c];
         if (noSe.apply(c) == null) {
            cand += por[c];
         }
      }
      String aqui = caja < 0 || caja >= por.length ? "no existe" : noSe.apply(caja);
      int caben = aqui != null ? 0 : Math.max(0, tam - por[caja]);
      return new Resumen(cand, caben, fuera, aqui);
   }

   /** Vista previa calculada: disposición objetivo, huecos de la caja que reciben y los que además sueltan algo. */
   record Resultado(Map<Integer, UUID[]> objetivo, List<Integer> entran, List<Integer> salen, int candidatos, String error) {
      int movidos() {
         return this.entran.size();
      }

      int quedan() {
         return this.candidatos - this.entran.size();
      }
   }

   /**
    * Calcula «Traer aquí» sobre una foto del PC (no la cambia). Entran por orden de Dex en los huecos vacíos y luego en
    * los que tienen algo que no cumple (ese sale al sitio que deja el que entra: intercambio).
    */
   static Resultado calcular(Map<Integer, UUID[]> foto, int caja, Predicate<UUID> cumple, Comparator<UUID> orden, IntFunction<String> noSe) {
      UUID[] aqui0 = foto.get(caja);
      if (aqui0 == null) {
         return new Resultado(null, List.of(), List.of(), 0, "No hay caja que mirar.");
      }
      String no = noSe.apply(caja);
      if (no != null) {
         return new Resultado(null, List.of(), List.of(), 0, "No se puede traer aquí: esta caja " + no + ". Ve a otra caja.");
      }
      Map<Integer, UUID[]> obj = new LinkedHashMap<>();
      for (Map.Entry<Integer, UUID[]> e : foto.entrySet()) {
         obj.put(e.getKey(), e.getValue().clone());
      }
      List<UUID> candidatos = new ArrayList<>();
      boolean protegidos = false;
      for (Map.Entry<Integer, UUID[]> e : obj.entrySet()) {
         int c = e.getKey();
         if (c == caja) {
            continue;
         }
         boolean vale = noSe.apply(c) == null;
         for (UUID u : e.getValue()) {
            if (u != null && cumple.test(u)) {
               if (vale) {
                  candidatos.add(u);
               } else {
                  protegidos = true;
               }
            }
         }
      }
      candidatos.sort(orden);
      UUID[] aqui = obj.get(caja);
      List<Integer> libres = new ArrayList<>();
      for (int h = 0; h < aqui.length; h++) {
         if (aqui[h] == null) {
            libres.add(h);
         }
      }
      for (int h = 0; h < aqui.length; h++) {
         if (aqui[h] != null && !cumple.test(aqui[h])) {
            libres.add(h); // lo que no cumple sale al sitio del que entra
         }
      }
      int n = Math.min(libres.size(), candidatos.size());
      if (n == 0) {
         String e = !candidatos.isEmpty() ? "Esta caja ya está llena de lo que buscas."
            : protegidos ? "Lo que buscas fuera de aquí está solo en cajas DEX, COMP, PLAN o bloqueadas, que no se tocan."
            : "Nada que traer: lo que buscas ya está todo aquí.";
         return new Resultado(null, List.of(), List.of(), candidatos.size(), e);
      }
      List<Integer> entran = new ArrayList<>();
      List<Integer> salen = new ArrayList<>();
      for (int i = 0; i < n; i++) {
         UUID u = candidatos.get(i);
         int h = libres.get(i);
         int[] de = Plan.buscar(obj, u);
         UUID sale = aqui[h];
         aqui[h] = u;
         obj.get(de[0])[de[1]] = sale; // intercambio (o hueco que queda libre)
         entran.add(h);
         if (sale != null) {
            salen.add(h);
         }
      }
      return new Resultado(obj, entran, salen, candidatos.size(), null);
   }

   /** Texto de la vista previa. */
   static String texto(Resultado r) {
      int quedan = r.quedan();
      return "Entran " + r.movidos() + (r.salen().isEmpty() ? "" : " · salen " + r.salen().size() + " a los huecos que dejan")
         + (quedan > 0 ? " · no caben " + quedan : "");
   }

   /** Primera caja vacía después de "desde" (dando la vuelta) que se pueda tocar; -1 si no hay. */
   static int cajaLibre(Map<Integer, UUID[]> foto, int desde, IntFunction<String> noSe) {
      List<Integer> ks = new ArrayList<>(foto.keySet());
      ks.sort(null);
      int n = ks.size();
      int inicio = Math.max(0, ks.indexOf(desde));
      for (int i = 1; i <= n; i++) {
         int c = ks.get((inicio + i) % n);
         if (c == desde || noSe.apply(c) != null) {
            continue;
         }
         boolean vacia = true;
         for (UUID u : foto.get(c)) {
            if (u != null) {
               vacia = false;
               break;
            }
         }
         if (vacia) {
            return c;
         }
      }
      return -1;
   }

   /** Siguiente caja con resultados después de la actual (dando la vuelta); la actual solo si es la única; -1 si ninguna. */
   static int siguienteConResultados(int[] por, int actual) {
      int n = por.length;
      for (int i = 1; i <= n; i++) {
         int c = ((actual < 0 ? -1 : actual) + i) % n;
         if (c < 0) {
            c += n;
         }
         if (por[c] > 0) {
            return c;
         }
      }
      return -1;
   }

   /** Primer hueco que cumple en una caja (-1 si ninguno). */
   static int primerHueco(UUID[] caja, Predicate<UUID> cumple) {
      for (int h = 0; caja != null && h < caja.length; h++) {
         if (caja[h] != null && cumple.test(caja[h])) {
            return h;
         }
      }
      return -1;
   }

   // ------------------------------------------------------------------ búsquedas recientes (flecha arriba / abajo)

   /** Últimas búsquedas, la más reciente primero, sin repetir; se recorren con ↑ y ↓ en el buscador. */
   static final class Recientes {
      private final int max;
      private final List<String> lista = new ArrayList<>();
      /** Posición al recorrer: -1 = lo que se estaba escribiendo. */
      private int pos = -1;
      private String borrador = "";

      Recientes(int max) {
         this.max = max;
      }

      void anotar(String q) {
         String t = q == null ? "" : q.trim();
         this.pos = -1;
         if (t.isEmpty()) {
            return;
         }
         this.lista.remove(t);
         this.lista.add(0, t);
         while (this.lista.size() > this.max) {
            this.lista.remove(this.lista.size() - 1);
         }
      }

      /** ↑: la anterior (más vieja); null si no hay más. */
      String anterior(String escrito) {
         if (this.pos + 1 >= this.lista.size()) {
            return null;
         }
         if (this.pos == -1) {
            this.borrador = escrito == null ? "" : escrito;
         }
         this.pos++;
         return this.lista.get(this.pos);
      }

      /** ↓: la siguiente (más nueva) o, al final, lo que se estaba escribiendo; null si ya se estaba ahí. */
      String siguiente() {
         if (this.pos < 0) {
            return null;
         }
         this.pos--;
         return this.pos < 0 ? this.borrador : this.lista.get(this.pos);
      }

      void reiniciar() {
         this.pos = -1;
      }

      List<String> lista() {
         return List.copyOf(this.lista);
      }
   }
}
