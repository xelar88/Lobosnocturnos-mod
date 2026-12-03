package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.pokemon.Gender;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Planificador con la crianza REAL del servidor (modo "Servidor (brazaletes)"), determinista:
 *
 *   31 de la cría = (31 que tienen LOS DOS padres) ∪ {stat del brazalete de A} ∪ {stat del brazalete de B}
 *
 * Cada padre lleva el objeto recio de UNA stat en la que él tiene 31. Lo que solo tiene un padre y no va
 * con brazalete se pierde. Receta para n×31 en S: un padre con S\{b} (brazalete de a), otro con S\{a}
 * (brazalete de b); comparten S\{a,b}. Los dos padres se pierden, así que el plan es un ÁRBOL: para 6×31
 * hacen falta dos 5×31 que compartan 4, cada uno de dos 4×31...
 *
 * Búsqueda recursiva con vuelta atrás: conseguir(S, línea, sexo) prueba primero una hoja del PC con ⊇S (la
 * que menos vale), luego cruces de dos hojas, y si no, cruces con ramas criadas. Cada Pokémon del PC sale
 * una sola vez en todo el árbol. Gana el que gasta menos Pokémon (y de menos valor); luego, más
 * probabilidad (solo cuentan el sexo de las crías, la habilidad oculta y la naturaleza). Ditto nunca se
 * cría: siempre es hoja. Límite de tiempo: se queda con lo mejor encontrado.
 */
final class PlanServidor {
   static final int CUALQUIERA = 0;
   static final int HEMBRA = 1;
   static final int MACHO = 2;
   private static final long TIEMPO_MS = 5000;
   private static final int PROFUNDIDAD = 9;

   /** Hoja (hoja != null) o cruce madre × pareja con los brazaletes ba / bb (-1 = Piedra eterna). */
   record Arbol(Planificador.Cand hoja, Arbol madre, Arbol pareja, int ba, int bb, int mask, double p, int hojas, int valor, int base,
                boolean oculta, String nota) {
      void usados(Set<UUID> s) {
         if (hoja != null) {
            s.add(hoja.id());
         } else {
            madre.usados(s);
            pareja.usados(s);
         }
      }
   }

   private final Planificador.Foto foto;
   private final Planificador.Pedido pd;
   private final Map<UUID, Integer> bases = new HashMap<>();
   /** Por grupos de una línea: las líneas del PC que crían con ella (la propia primero, luego las de más miembros). */
   private final Map<Integer, List<Integer>> parejasDe = new HashMap<>();
   private long limite;
   boolean agotado;
   /** 3-dic-2026: no volver a criar con crías que nacen bebé (no crían hasta evolucionar); recortado = se dejó algo por eso. */
   boolean evitarBebes;
   boolean recortado;

   PlanServidor(Planificador.Foto foto, Planificador.Pedido pd) {
      this.foto = foto;
      this.pd = pd;
      for (Planificador.Cand c : foto.todos) {
         if (!c.ditto()) {
            bases.put(c.id(), Crianza.base(c.dex()));
         }
      }
   }

   // ---------------------------------------------------------------- datos de línea

   private float machos(int base) {
      Float m = foto.machos.get(base);
      return m == null ? 0.5F : m;
   }

   private List<String> grupos(int base) {
      List<String> g = foto.grupos.get(base);
      if (g != null && !g.isEmpty()) {
         return g;
      }
      for (Planificador.Cand c : foto.todos) {
         if (!c.ditto() && bases.get(c.id()) == base) {
            return c.grupos();
         }
      }
      return List.of();
   }

   private String nombre(int base) {
      String n = foto.nombres.get(base);
      return n != null ? n : "#" + base;
   }

   // ---------------------------------------------------------------- cota inferior (sin contar lo ya usado)

   private static final int INF = 1 << 20;
   private final Map<Long, Integer> cotas = new HashMap<>();
   private final Map<Long, Integer> cotasPareja = new HashMap<>();
   private final Map<Integer, List<Integer>> compat = new HashMap<>();

   /** Líneas del PC que crían con la de baseMadre (comparten grupo huevo), ella incluida. */
   private List<Integer> lineasCompat(int baseMadre) {
      return compat.computeIfAbsent(baseMadre, k -> {
         List<String> g = grupos(baseMadre);
         Set<Integer> s = new java.util.LinkedHashSet<>();
         for (Planificador.Cand c : foto.todos) {
            if (!c.ditto() && Planificador.comparten(grupos(bases.get(c.id())), g)) {
               s.add(bases.get(c.id()));
            }
         }
         return new ArrayList<>(s);
      });
   }

   /** Las 4 líneas compatibles más baratas para criar una pareja con 31 en S. */
   private List<Integer> lineasPorCota(int S, int baseMadre) {
      List<Integer> l = new ArrayList<>();
      for (int b : lineasCompat(baseMadre)) {
         if (cota(S, b) < INF) {
            l.add(b);
         }
      }
      l.sort(java.util.Comparator.comparingInt(b -> cota(S, b)));
      return l.size() > 4 ? new ArrayList<>(l.subList(0, 4)) : l;
   }

   /**
    * Mínimo de Pokémon del PC para tener uno de la línea con 31 en S, sin mirar sexo ni lo ya gastado (nunca se
    * pasa: sirve para podar y ordenar). INF = imposible con lo que hay.
    */
   int cota(int S, int base) {
      long k = ((long) base << 6) | S;
      Integer v = cotas.get(k);
      if (v != null) {
         return v;
      }
      boolean hay = false;
      int mejor = INF;
      for (Planificador.Cand c : foto.todos) {
         if (!c.ditto() && bases.get(c.id()) == base) {
            hay = true;
            if ((c.mask() & S) == S) {
               mejor = 1;
               break;
            }
         }
      }
      if (hay && mejor > 1) {
         if (S == 0) {
            mejor = 2;
         } else if (Integer.bitCount(S) == 1) {
            mejor = alcanzable(S, base) ? 2 : INF;
         } else {
            for (int[] ab : pares(S)) {
               if (ab[0] < 0 || ab[1] < 0) {
                  continue;
               }
               int m = cota(quitar(S, ab[1]), base);
               if (m >= INF) {
                  continue;
               }
               int p = cotaPareja(quitar(S, ab[0]), base);
               if (p < INF) {
                  mejor = Math.min(mejor, m + p);
               }
            }
         }
      }
      cotas.put(k, mejor);
      return mejor;
   }

   /** Algún Ditto, o algún Pokémon de las líneas enlazadas por grupos huevo con la de base, tiene ese 31. */
   private boolean alcanzable(int S, int base) {
      Set<Integer> vistas = new HashSet<>();
      java.util.ArrayDeque<Integer> cola = new java.util.ArrayDeque<>();
      cola.add(base);
      vistas.add(base);
      while (!cola.isEmpty()) {
         int b = cola.poll();
         for (int x : lineasCompat(b)) {
            if (vistas.add(x)) {
               cola.add(x);
            }
         }
      }
      for (Planificador.Cand c : foto.todos) {
         if ((c.mask() & S) == S && (c.ditto() || vistas.contains(bases.get(c.id())))) {
            return true;
         }
      }
      return false;
   }

   /** Mínimo para una pareja con 31 en S que críe con la línea baseMadre (hoja compatible, Ditto o criada en otra línea). */
   int cotaPareja(int S, int baseMadre) {
      long k = ((long) baseMadre << 6) | S;
      Integer v = cotasPareja.get(k);
      if (v != null) {
         return v;
      }
      List<String> g = grupos(baseMadre);
      int mejor = INF;
      for (Planificador.Cand c : foto.todos) {
         if ((c.mask() & S) == S && (c.ditto() || Planificador.comparten(c.grupos(), g))) {
            mejor = 1;
            break;
         }
      }
      if (mejor > 1) {
         for (int b : lineasCompat(baseMadre)) {
            mejor = Math.min(mejor, cota(S, b));
         }
      }
      cotasPareja.put(k, mejor);
      return mejor;
   }

   private static boolean sexo(Planificador.Cand c, int sexo) {
      return sexo == CUALQUIERA || (sexo == HEMBRA && c.genero() == Gender.FEMALE) || (sexo == MACHO && c.genero() == Gender.MALE);
   }

   // ---------------------------------------------------------------- hojas

   private Arbol hoja(Planificador.Cand c, int base) {
      return new Arbol(c, null, null, -1, -1, c.mask(), 1, 1, c.coste(), base, c.oculta(), "");
   }

   private Arbol hojaLinea(int S, int base, int sexo, boolean ho, Set<UUID> usados) {
      Planificador.Cand mejor = null;
      for (Planificador.Cand c : foto.todos) {
         if (!c.ditto() && (c.mask() & S) == S && !usados.contains(c.id()) && bases.get(c.id()) == base && sexo(c, sexo)
            && (!ho || c.oculta()) && (mejor == null || c.coste() < mejor.coste())) {
            mejor = c;
         }
      }
      return mejor == null ? null : hoja(mejor, base);
   }

   private Arbol hojaPareja(int S, List<String> g, int sexo, Set<UUID> usados) {
      Planificador.Cand mejor = null;
      for (Planificador.Cand c : foto.todos) {
         if (!c.ditto() && (c.mask() & S) == S && !usados.contains(c.id()) && sexo(c, sexo) && Planificador.comparten(c.grupos(), g)
            && (mejor == null || c.coste() < mejor.coste())) {
            mejor = c;
         }
      }
      return mejor == null ? null : hoja(mejor, bases.get(mejor.id()));
   }

   private Arbol hojaDitto(int S, Set<UUID> usados) {
      Planificador.Cand mejor = null;
      for (Planificador.Cand c : foto.todos) {
         if (c.ditto() && (c.mask() & S) == S && !usados.contains(c.id()) && (mejor == null || c.coste() < mejor.coste())) {
            mejor = c;
         }
      }
      return mejor == null ? null : hoja(mejor, 0);
   }

   // ---------------------------------------------------------------- cruces

   private static int quitar(int S, int b) {
      return b < 0 ? S : S & ~(1 << b);
   }

   private static boolean mejor(Arbol a, Arbol b) {
      if (b == null) {
         return a != null;
      }
      if (a == null) {
         return false;
      }
      if (a.hojas != b.hojas) {
         return a.hojas < b.hojas;
      }
      if (a.valor != b.valor) {
         return a.valor < b.valor;
      }
      return a.p > b.p + 1e-12;
   }

   /** P(la cría sale del sexo pedido). Pagando se elige: 1 si la especie puede tener ese sexo (no sin sexo, no 100 % del otro). */
   private double factorSexo(int base, int sexo) {
      float m = machos(base);
      if (sexo == CUALQUIERA) {
         return 1;
      }
      if (m < 0) {
         return 0;
      }
      double p = sexo == HEMBRA ? 1 - m : m;
      return Config.actual.elegirSexo ? (p > 0 ? 1 : 0) : p;
   }

   private String notaSexo(int base, int sexo) {
      if (sexo == CUALQUIERA || machos(base) < 0) {
         return "";
      }
      String s = sexo == HEMBRA ? "hembra" : "macho";
      return Config.actual.elegirSexo ? "pide " + s.toUpperCase(java.util.Locale.ROOT) + " (pagando)"
         : "tiene que salir " + s + " (" + Herencia.porcentaje(factorSexo(base, sexo)) + ")";
   }

   /** Monta el cruce: la cría es de la línea de la madre; sus 31 = comunes ∪ brazaletes. */
   private Arbol cruce(Arbol madre, Arbol pareja, int ba, int bb, int base, int sexo, boolean ho) {
      int mask = (madre.mask & pareja.mask) | (ba >= 0 ? 1 << ba : 0) | (bb >= 0 ? 1 << bb : 0);
      double f = factorSexo(base, sexo) * (ho ? Config.actual.probOculta / 100.0 : 1);
      return new Arbol(null, madre, pareja, ba, bb, mask, madre.p * pareja.p * f, madre.hojas + pareja.hojas, madre.valor + pareja.valor,
         base, ho && madre.oculta, notaSexo(base, sexo));
   }

   /** Pares (a, b) de S: a lo lleva la madre, b la pareja. Con |S| = 1, b = -1 (la pareja no aporta: solo cambia línea o sexo). */
   private static List<int[]> pares(int S) {
      List<int[]> l = new ArrayList<>();
      for (int a = 0; a < 6; a++) {
         if ((S >> a & 1) == 0) {
            continue;
         }
         if (Integer.bitCount(S) == 1) {
            l.add(new int[]{a, -1});
            l.add(new int[]{-1, a}); // la madre no tiene ningún 31 (Pawniard 0x31): la pareja trae el suyo con brazalete
         }
         for (int b = 0; b < 6; b++) {
            if (b != a && (S >> b & 1) == 1) {
               l.add(new int[]{a, b});
            }
         }
      }
      return l;
   }

   /** Un Pokémon de la línea "base" con 31 en S (al menos) y ese sexo, con como mucho "tope" Pokémon del PC. */
   Arbol linea(int S, int base, int sexo, boolean ho, Set<UUID> usados, int tope, int prof) {
      Arbol h = hojaLinea(S, base, sexo, ho, usados);
      // prof > 0: este Pokémon es padre de otro cruce; si su línea nace bebé, solo vale uno que ya esté en el PC
      if (h == null && evitarBebes && prof > 0 && foto.bebes.contains(base)) {
         recortado = true;
         return null;
      }
      if (h != null || tope < 2 || prof >= PROFUNDIDAD || S == 0 || factorSexo(base, sexo) <= 0) {
         return h;
      }
      if (cota(S, base) > tope) {
         return null; // ni sin contar lo ya usado se puede con tan pocos
      }
      if (System.currentTimeMillis() > limite) {
         agotado = true;
         return null;
      }
      boolean sinGenero = machos(base) < 0;
      List<String> g = grupos(base);
      Arbol mejorA = null;
      // 1) cruces de dos hojas (lo más barato posible tras una hoja)
      for (int[] ab : pares(S)) {
         int sm = quitar(S, ab[1]);
         int sp = quitar(S, ab[0]);
         if (!sinGenero) {
            Arbol m = hojaLinea(sm, base, HEMBRA, ho, usados);
            if (m != null) {
               Set<UUID> u = new HashSet<>(usados);
               u.add(m.hoja.id());
               Arbol p = hojaPareja(sp, g, MACHO, u);
               if (p != null) {
                  Arbol c = cruce(m, p, ab[0], ab[1], base, sexo, ho);
                  mejorA = mejor(c, mejorA) ? c : mejorA;
               }
            }
         }
         Arbol d = hojaDitto(sp, usados);
         if (d != null) {
            Set<UUID> u = new HashSet<>(usados);
            u.add(d.hoja.id());
            Arbol m = hojaLinea(sm, base, CUALQUIERA, ho, u);
            if (m != null) {
               Arbol c = cruce(m, d, ab[0], ab[1], base, sexo, ho);
               mejorA = mejor(c, mejorA) ? c : mejorA;
            }
         }
      }
      if (mejorA != null || tope < 3) {
         return mejorA;
      }
      // 2) con ramas criadas; primero los repartos más baratos según la cota
      int cota = tope;
      List<int[]> orden = new ArrayList<>(pares(S));
      orden.sort(java.util.Comparator.comparingInt(ab -> cota(quitar(S, ab[1]), base) + cotaPareja(quitar(S, ab[0]), base)));
      for (int[] ab : orden) {
         int sm = quitar(S, ab[1]);
         int sp = quitar(S, ab[0]);
         // con Ditto (siempre hoja): la madre puede ser de cualquier sexo
         Arbol d = hojaDitto(sp, usados);
         if (d != null && sm != S) {
            Set<UUID> u = new HashSet<>(usados);
            u.add(d.hoja.id());
            Arbol m = linea(sm, base, CUALQUIERA, ho, u, cota - 1, prof + 1);
            if (m != null) {
               Arbol c = cruce(m, d, ab[0], ab[1], base, sexo, ho);
               if (mejor(c, mejorA)) {
                  mejorA = c;
                  cota = Math.min(cota, c.hojas);
               }
            }
         }
         if (!sinGenero && cota >= 3 && sm != S && cota(sm, base) + cotaPareja(sp, base) <= cota) {
            // madre primero
            Arbol m = linea(sm, base, HEMBRA, ho, usados, cota - cotaPareja(sp, base), prof + 1);
            if (m != null && m.hojas < cota) {
               Set<UUID> u = new HashSet<>(usados);
               m.usados(u);
               Arbol p = pareja(sp, base, MACHO, u, cota - m.hojas, prof + 1);
               if (p != null) {
                  Arbol c = cruce(m, p, ab[0], ab[1], base, sexo, ho);
                  if (mejor(c, mejorA)) {
                     mejorA = c;
                     cota = Math.min(cota, c.hojas);
                  }
               }
            }
            // pareja primero: la madre puede gastarse justo lo que la pareja necesita, y al reves
            if (prof <= 1 && mejorA == null && cota >= 3 && System.currentTimeMillis() <= limite) {
               Arbol p = pareja(sp, base, MACHO, usados, cota - cota(sm, base), prof + 1);
               if (p != null && p.hojas < cota) {
                  Set<UUID> u = new HashSet<>(usados);
                  p.usados(u);
                  Arbol m2 = linea(sm, base, HEMBRA, ho, u, cota - p.hojas, prof + 1);
                  if (m2 != null) {
                     Arbol c = cruce(m2, p, ab[0], ab[1], base, sexo, ho);
                     if (mejor(c, mejorA)) {
                        mejorA = c;
                        cota = Math.min(cota, c.hojas);
                     }
                  }
               }
            }
         }
         if (System.currentTimeMillis() > limite) {
            agotado = true;
            break;
         }
      }
      return mejorA;
   }

   /** Pareja (no Ditto) que cría con los grupos g, de ese sexo y con 31 en S: hoja o criada en alguna línea compatible. */
   private Arbol pareja(int S, int baseMadre, int sexo, Set<UUID> usados, int tope, int prof) {
      Arbol h = hojaPareja(S, grupos(baseMadre), sexo, usados);
      if (h != null || tope < 2 || prof >= PROFUNDIDAD) {
         return h;
      }
      Arbol mejorA = null;
      for (int b : lineasPorCota(S, baseMadre)) {
         if (cota(S, b) > (mejorA == null ? tope : mejorA.hojas - 1)) {
            break;
         }
         Arbol a = linea(S, b, sexo, false, usados, mejorA == null ? tope : mejorA.hojas - 1, prof);
         if (mejor(a, mejorA)) {
            mejorA = a;
         }
      }
      return mejorA;
   }

   // ---------------------------------------------------------------- naturaleza en el último cruce

   /**
    * El último cruce con Piedra eterna en un padre que tenga la naturaleza pedida (ese padre no lleva brazalete):
    * ese padre con S\{b}, el otro con S y brazalete de b. Devuelve null si no cabe.
    */
   private Arbol conNaturaleza(int S, int base, boolean ho, int tope) {
      Arbol mejorA = null;
      List<String> g = grupos(base);
      boolean sinGenero = machos(base) < 0;
      for (Planificador.Cand x : foto.todos) {
         if (!x.natOk()) {
            continue;
         }
         Integer bx = bases.get(x.id());
         for (int b = 0; b < 6; b++) {
            if ((S >> b & 1) == 0 || (x.mask() & quitar(S, b)) != quitar(S, b)) {
               continue;
            }
            Set<UUID> u = new HashSet<>();
            u.add(x.id());
            Arbol hx = hoja(x, x.ditto() ? 0 : bx);
            int cota = mejorA == null ? tope : mejorA.hojas - 1;
            // x hace de madre (de la línea; hembra o con Ditto)
            if (!x.ditto() && bx == base && (!ho || x.oculta())) {
               if (x.genero() == Gender.FEMALE && !sinGenero) {
                  Arbol o = pareja(S, base, MACHO, u, cota, 1);
                  if (o != null) {
                     Arbol c = cruce(hx, o, -1, b, base, CUALQUIERA, ho);
                     mejorA = mejor(c, mejorA) ? c : mejorA;
                  }
               }
               Arbol d = hojaDitto(S, u);
               if (d != null) {
                  Arbol c = cruce(hx, d, -1, b, base, CUALQUIERA, ho);
                  mejorA = mejor(c, mejorA) ? c : mejorA;
               }
            }
            // x hace de pareja: macho que cría con la línea, o Ditto
            boolean vale = x.ditto() || (!sinGenero && x.genero() == Gender.MALE && Planificador.comparten(x.grupos(), g));
            if (vale) {
               Arbol m = linea(S, base, x.ditto() ? CUALQUIERA : HEMBRA, ho, u, cota, 1);
               if (m != null) {
                  Arbol c = cruce(m, hx, b, -1, base, CUALQUIERA, ho);
                  mejorA = mejor(c, mejorA) ? c : mejorA;
               }
            }
         }
      }
      return mejorA;
   }

   // ---------------------------------------------------------------- entrada

   /**
    * Primero sin volver a criar con crías que nacen bebé (Togepi no cría hasta ser Togetic). Solo si así no se llega
    * y con ellas sí (o más lejos), se usa ese plan avisando de que hay que evolucionarlas.
    */
   static Planificador.Resultado buscar(Planificador.Pedido pd, Planificador.Foto f) {
      if (f.bebes.isEmpty()) {
         return new PlanServidor(f, pd).resolver();
      }
      PlanServidor sin = new PlanServidor(f, pd);
      sin.evitarBebes = true;
      Planificador.Resultado r = sin.resolver();
      if (r.completo() || !sin.recortado) {
         return r;
      }
      PlanServidor con = new PlanServidor(f, pd);
      Planificador.Resultado r2 = con.resolver();
      if (!r2.completo() && Integer.bitCount(r2.conseguido()) <= Integer.bitCount(r.conseguido())) {
         return r;
      }
      r2.avisos().add(0, "Con lo que tienes solo se llega volviendo a criar con crías de " + sin.nombre(pd.base())
         + ", que nacen bebé y no crían hasta evolucionar: evoluciónalas antes de usarlas. Si atrapas más padres, vuelve a calcular.");
      return r2;
   }

   Planificador.Resultado resolver() {
      int W = pd.stats();
      int base = pd.base();
      boolean quiereNat = pd.naturaleza() != null;
      List<String> avisos = new ArrayList<>();
      String nb = nombre(base);
      if (foto.aviso != null) {
         avisos.add(foto.aviso);
      }
      if (foto.excluidos > 0) {
         avisos.add(foto.excluidos + " Pokémon no se tocan (COMP, Dex viva, legendarios o especiales: shiny, skin, regional...): actívalos en \"Se puede gastar\" si quieres.");
      }
      List<String> g = grupos(base);
      if (g.isEmpty() || g.contains("undiscovered")) {
         return new Planificador.Resultado(pd, List.of(), 0, false, 0, null, avisos, nb + " no puede criar (grupo Desconocido).", 0);
      }
      boolean hayLinea = false;
      for (Planificador.Cand c : foto.todos) {
         hayLinea |= !c.ditto() && bases.get(c.id()) == base;
      }
      if (!hayLinea) {
         return new Planificador.Resultado(pd, List.of(), 0, false, 0, null, avisos,
            "No tienes en el PC (que se pueda gastar) ningún Pokémon de la línea de " + nb + ": atrapa uno (mejor hembra) o libéralo de la Dex/COMP en \"Se puede gastar\".", 0);
      }
      int hay = 0;
      for (Planificador.Cand c : foto.todos) {
         hay |= c.mask();
      }
      limite = System.currentTimeMillis() + TIEMPO_MS;
      // si nadie tiene 31 en alguna stat pedida, ni se intenta: directo a lo mejor alcanzable
      Arbol a = (hay & W) == W && cota(W, base) < INF ? linea(W, base, CUALQUIERA, pd.oculta(), new HashSet<>(), 64, 0) : null;
      boolean natSegura = false;
      if (a != null && quiereNat && !(a.hoja != null && a.hoja.natOk())) {
         limite = System.currentTimeMillis() + TIEMPO_MS;
         Arbol n = conNaturaleza(W, base, pd.oculta(), a.hojas + 2);
         if (n != null) {
            a = n;
            natSegura = true;
         } else {
            avisos.add("La naturaleza saldrá al azar (1 entre 25): ningún Pokémon con esa naturaleza puede llevar la Piedra eterna en el último cruce sin perder un 31 (con la piedra no lleva brazalete).");
         }
      } else if (a != null && quiereNat) {
         natSegura = true;
      }
      if (agotado) {
         avisos.add("Búsqueda cortada por tiempo: es el mejor plan encontrado, puede haber otro que gaste menos.");
      }
      if (a != null) {
         double p = a.p * (quiereNat && !natSegura ? 1.0 / 25 : 1);
         if (a.hoja != null) {
            return new Planificador.Resultado(pd, List.of(), p, true, W, a.hoja, avisos,
               "Ya lo tienes: " + a.hoja.nombre() + " cumple todo. No hace falta criar.", 0);
         }
         List<Planificador.Paso> pasos = new ArrayList<>();
         aplanar(a, pasos, natSegura);
         bebes(pasos);
         String msg = "Plan de " + pasos.size() + (pasos.size() == 1 ? " cruce" : " cruces") + ": gasta " + a.hojas + " Pokémon del PC"
            + (p < 0.9995 ? "; probabilidad " + Herencia.porcentaje(p) + " (por el sexo de las crías" + (pd.oculta() ? ", la habilidad oculta" : "")
            + (quiereNat && !natSegura ? ", la naturaleza" : "") + ")" : "; sale seguro") + ".";
         return new Planificador.Resultado(pd, pasos, p, true, W, null, avisos, msg, a.hojas);
      }
      // no se llega: el mayor S ⊆ W alcanzable
      Arbol mejorA = null;
      int mejorS = 0;
      long finRespaldo = System.currentTimeMillis() + 4000;
      // de menos a más 31: si ningún k sale, con más tampoco; así siempre se da lo mejor que hay a mano
      for (int k = 1; k < Integer.bitCount(W) && System.currentTimeMillis() < finRespaldo; k++) {
         Arbol mejorK = null;
         int sK = 0;
         for (int s = W; s > 0; s = (s - 1) & W) {
            if (Integer.bitCount(s) != k || System.currentTimeMillis() >= finRespaldo) {
               continue;
            }
            limite = Math.min(finRespaldo, System.currentTimeMillis() + 300);
            Arbol x = linea(s, base, CUALQUIERA, false, new HashSet<>(), 64, 0);
            if (mejor(x, mejorK)) {
               mejorK = x;
               sK = s;
            }
         }
         if (mejorK == null) {
            break;
         }
         mejorA = mejorK;
         mejorS = sK;
      }
      int falta = W & ~mejorS;
      int nadie = falta;
      for (Planificador.Cand c : foto.todos) {
         nadie &= ~c.mask();
      }
      String que = nadie != 0
         ? "nadie en el PC (que se pueda gastar) tiene 31 en " + Herencia.stats(nadie) + ": te falta un Pokémon compatible o un Ditto con 31 en " + Herencia.stats(nadie)
         : "te falta un Pokémon compatible (o Ditto) con 31 en " + Herencia.stats(falta) + " que comparta los demás 31 (cada uno se gasta al criar)";
      if (machos(base) < 0) {
         que = nb + " no tiene sexo: solo cría con Ditto, así que cada cruce necesita un Ditto con los 31 que aporta (y lo que comparte). "
            + Character.toUpperCase(que.charAt(0)) + que.substring(1);
      } else if (machos(base) >= 1) {
         que += " (" + nb + " es siempre macho: su especie solo pasa criando con Ditto)";
      }
      if (pd.oculta()) {
         que += "; y para la habilidad oculta, una madre de la línea que la tenga";
      }
      que += ". Tienes que atrapar " + atrapar(g, falta);
      List<Planificador.Paso> pasos = new ArrayList<>();
      if (mejorA != null && mejorA.hoja == null) {
         aplanar(mejorA, pasos, false);
         bebes(pasos);
      }
      String msg = "Con lo que tienes no se llega a todo. Lo mejor: " + (mejorS == 0 ? "nada" : Herencia.stats(mejorS) + " a 31")
         + (pasos.isEmpty() ? "" : " en " + pasos.size() + (pasos.size() == 1 ? " cruce" : " cruces")) + ". Falta: " + que + ".";
      return new Planificador.Resultado(pd, pasos, mejorA == null ? 0 : mejorA.p, false, mejorS, mejorA != null && mejorA.hoja != null ? mejorA.hoja : null,
         avisos, msg, mejorA == null ? 0 : mejorA.hojas);
   }

   /**
    * Qué atrapar: el grupo huevo, cuántos Pokémon con 31 hacen falta (cada cruce gasta dos) y, por stat, cuántos
    * compatibles tienes con ese 31, para ir a por los que menos hay.
    */
   private String atrapar(List<String> g, int falta) {
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < g.size(); i++) {
         sb.append(i == 0 ? "Pokémon del grupo " : " o ").append(Crianza.nombreGrupo(g.get(i)));
      }
      sb.append(" (o Ditto)");
      int W = pd.stats();
      int[] por = new int[6];
      int utiles = 0;
      for (Planificador.Cand c : foto.todos) {
         if ((c.ditto() || Planificador.comparten(c.grupos(), g)) && (c.mask() & W) != 0) {
            utiles++;
            for (int b = 0; b < 6; b++) {
               if ((c.mask() & W & (1 << b)) != 0) {
                  por[b]++;
               }
            }
         }
      }
      int n = Integer.bitCount(W);
      int hacen = 1 << (n - 1);
      int min = Integer.MAX_VALUE;
      for (int b = 0; b < 6; b++) {
         if ((W >> b & 1) == 1) {
            min = Math.min(min, por[b]);
         }
      }
      StringBuilder cuenta = new StringBuilder();
      int poco = 0;
      for (int b = 0; b < 6; b++) {
         if ((W >> b & 1) == 0) {
            continue;
         }
         cuenta.append(cuenta.length() == 0 ? "" : ", ").append(Herencia.stats(1 << b)).append(' ').append(por[b]);
         if (por[b] == min) {
            poco |= 1 << b;
         }
      }
      sb.append(" con 31, sobre todo en ").append(Herencia.stats(poco)).append(min == 0 ? " (no tienes ninguno). Para " : " (los que menos tienes). Para ").append(n)
         .append("x31 partiendo de Pokémon de 1x31 hacen falta unos ").append(hacen).append(" con 31 bien repartidos; tienes ")
         .append(utiles).append(" compatibles con algún 31 (").append(cuenta).append(")");
      return sb.toString();
   }

   /** Las crías intermedias que nacen bebé (Pichu, Mime Jr....) no crían hasta evolucionar: se avisa en su cruce. */
   private static void bebes(List<Planificador.Paso> pasos) {
      for (int i = 0; i < pasos.size() - 1; i++) {
         Planificador.Paso x = pasos.get(i);
         List<String> g = Crianza.grupos(x.dexCria());
         if (g.contains("undiscovered")) {
            String nota = (x.nota() == null || x.nota().isEmpty() ? "" : x.nota() + "; ") + "sale bebé: evoluciónalo antes de volver a criar con él";
            pasos.set(i, new Planificador.Paso(x.n(), x.a(), x.b(), x.oa(), x.ob(), x.objetivo(), x.p(), nota, x.natOk(), x.oculta(), x.dexCria()));
         }
      }
   }

   /** Orden de ejecución: primero las ramas (madre, luego pareja) y al final el cruce que las junta. */
   private Planificador.Cand aplanar(Arbol a, List<Planificador.Paso> pasos, boolean natRaiz) {
      if (a.hoja != null) {
         return a.hoja;
      }
      Planificador.Cand m = aplanar(a.madre, pasos, false);
      Planificador.Cand p = aplanar(a.pareja, pasos, false);
      int n = pasos.size() + 1;
      boolean raiz = natRaiz && (a.ba < 0 || a.bb < 0);
      Herencia.Objeto om = a.ba >= 0 ? Herencia.Objeto.recio(a.ba) : raiz ? Herencia.Objeto.ETERNA : Herencia.Objeto.NADA;
      Herencia.Objeto op = a.bb >= 0 ? Herencia.Objeto.recio(a.bb) : raiz ? Herencia.Objeto.ETERNA : Herencia.Objeto.NADA;
      double local = factorSexo(a.base, sexoNota(a)) * (a.oculta ? Config.actual.probOculta / 100.0 : 1);
      pasos.add(new Planificador.Paso(n, m, p, om, op, a.mask, a.nota.isEmpty() && !a.oculta ? 1 : local, a.nota, raiz, a.oculta, a.base));
      return new Planificador.Cand(null, nombre(a.base), a.base, a.mask, null, grupos(a.base), false, a.base == pd.base(), a.oculta, raiz,
         -1, -1, 0, n);
   }

   private static int sexoNota(Arbol a) {
      String n = a.nota.toLowerCase(java.util.Locale.ROOT);
      return n.contains("hembra") ? HEMBRA : n.contains("macho") ? MACHO : CUALQUIERA;
   }
}
