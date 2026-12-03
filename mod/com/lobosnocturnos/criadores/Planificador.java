package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Planificador de crianza: con lo que hay en el PC, la cadena de cruces que lleva a la especie objetivo
 * con 31 en las stats pedidas, maximizando la probabilidad total. Regla del servidor: cada cría CONSUME
 * a los dos progenitores, así que cada Pokémon del PC sale como mucho una vez y la cría de un paso es
 * el progenitor "de la línea" del siguiente (y se consume ahí). Un intento por cruce: la probabilidad
 * total es el producto de las de cada paso.
 *
 * Búsqueda en haz (beam) sobre cadenas: estado = el progenitor que lleva la línea (del PC o la cría
 * anterior) y lo ya gastado; en cada paso se prueba cada pareja compatible del PC (agrupadas por lo que
 * aportan, quedándose con la más barata de cada grupo) y los objetos que mejor van. Se calcula en un
 * hilo aparte con una foto del PC, así que no congela el juego.
 */
final class Planificador {
   /** Un progenitor posible: del PC (id != null) o la cría de un paso anterior (id == null). */
   record Cand(UUID id, String nombre, int dex, int mask, Gender genero, List<String> grupos, boolean ditto, boolean linea,
               boolean oculta, boolean natOk, int caja, int hueco, int coste, int paso) {
      boolean cria() {
         return id == null;
      }
   }

   record Paso(int n, Cand a, Cand b, Herencia.Objeto oa, Herencia.Objeto ob, int objetivo, double p, String nota,
               boolean natOk, boolean oculta, int dexCria) {
   }

   record Pedido(int dexElegido, int base, int stats, String naturaleza, boolean oculta) {
   }

   record Resultado(Pedido pedido, List<Paso> pasos, double p, boolean completo, int conseguido, Cand inicio, List<String> avisos,
                    String mensaje, int gastados) {
   }

   private record Nodo(Cand portador, double p, List<Paso> pasos, Set<UUID> usados, int coste) {
   }

   private static final ExecutorService HILO = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "Lobos-Cria-plan");
      t.setDaemon(true);
      return t;
   });
   private static final int HAZ = 30;
   private static final int PROFUNDIDAD = 8;

   /** Pokémon marcados en el PC: uuid → nº de cruce en el que se usan. */
   static final Map<UUID, Integer> marcas = new LinkedHashMap<>();
   static Future<Resultado> enCurso;
   static Resultado ultimo;

   private Planificador() {
   }

   // ---------------------------------------------------------------- foto del PC (hilo del juego)

   static final class Foto {
      final List<Cand> todos = new ArrayList<>();
      int excluidos;
      /** Aviso extra para el plan (p. ej. se usa el de la Dex viva porque es el único de la línea). */
      String aviso;
      /** Por línea (nº de Dex de la forma base): proporción de machos, grupos huevo y nombre. */
      final Map<Integer, Float> machos = new HashMap<>();
      final Map<Integer, List<String>> grupos = new HashMap<>();
      final Map<Integer, String> nombres = new HashMap<>();
      /** Líneas cuya forma base nace bebé y no cría hasta evolucionar (Togepi, Pichu, Riolu...). */
      final Set<Integer> bebes = new HashSet<>();

      /** Rellena los datos de una línea (en el hilo del juego: lee el registro de especies). */
      void linea(int base, int dexEjemplo) {
         if (!machos.containsKey(base)) {
            machos.put(base, Crianza.machos(dexEjemplo));
            grupos.put(base, Crianza.gruposLinea(base));
            nombres.put(base, Guia.nombre(base));
            List<String> gb = Crianza.grupos(base);
            if (gb.contains("undiscovered") && !Crianza.gruposLinea(base).contains("undiscovered")) {
               bebes.add(base);
            }
         }
      }
   }

   private static Foto foto(ClientPC pc, Pedido pd) {
      Config c = Config.actual;
      Foto f = new Foto();
      List<ClientBox> cajas = pc.getBoxes();
      List<Cand> reservaLinea = new ArrayList<>();
      for (int k = 0; k < cajas.size(); k++) {
         String tipo = Mapa.tipoDeNombre(cajas.get(k));
         boolean comp = Mapa.COMP.equals(tipo);
         boolean dex = Mapa.DEX.equals(tipo);
         List<Pokemon> huecos = cajas.get(k).getSlots();
         for (int h = 0; h < huecos.size(); h++) {
            Pokemon p = huecos.get(h);
            if (p == null) {
               continue;
            }
            boolean valioso = p.isLegendary() || p.isMythical() || p.isUltraBeast() || Mapa.tipoEspecial(p) != null;
            if ((comp && !c.planComp) || (dex && !c.planDex) || (valioso && !c.planValiosos)) {
               f.excluidos++;
               int de = Criterio.dex(p);
               if (dex && !comp && !valioso && Crianza.cria(p) && !Crianza.esDitto(p) && Crianza.base(de) == pd.base()) {
                  reservaLinea.add(new Cand(p.getUuid(), Criterio.nombre(p), de, Criterio.mascara31(p), p.getGender(), Crianza.grupos(p), false,
                     true, Crianza.oculta(p), false, k, h, Criterio.perfectos(p) * 3 + Criterio.ivs(p) / 31, 0));
               }
               continue;
            }
            if (!Crianza.cria(p)) {
               continue;
            }
            int d = Criterio.dex(p);
            boolean ditto = Crianza.esDitto(p);
            boolean natOk = pd.naturaleza() != null && p.getNature() != null && pd.naturaleza().equals(Filtros.clave(p.getNature()));
            if (!ditto) {
               f.linea(Crianza.base(d), d);
            }
            f.todos.add(new Cand(p.getUuid(), Criterio.nombre(p), d, Criterio.mascara31(p), p.getGender(), Crianza.grupos(p), ditto,
               !ditto && Crianza.base(d) == pd.base(), Crianza.oculta(p), natOk, k, h, Criterio.perfectos(p) * 3 + Criterio.ivs(p) / 31, 0));
         }
      }
      // 1-dic-2026: del equipo solo cuentan los de la línea que se cría (la cría recién nacida va al equipo); el resto
      // del equipo nunca se gasta. Caja -1, hueco = puesto.
      try {
         List<Pokemon> equipo = com.cobblemon.mod.common.client.CobblemonClient.INSTANCE.getStorage().getParty().getSlots();
         for (int h = 0; h < equipo.size(); h++) {
            Pokemon p = equipo.get(h);
            if (p == null || !Crianza.cria(p)) {
               continue;
            }
            boolean valioso = p.isLegendary() || p.isMythical() || p.isUltraBeast() || Mapa.tipoEspecial(p) != null;
            if (valioso && !c.planValiosos) {
               f.excluidos++;
               continue;
            }
            int d = Criterio.dex(p);
            if (Crianza.esDitto(p) || Crianza.base(d) != pd.base()) {
               continue;
            }
            boolean natOk = pd.naturaleza() != null && p.getNature() != null && pd.naturaleza().equals(Filtros.clave(p.getNature()));
            f.linea(Crianza.base(d), d);
            f.todos.add(new Cand(p.getUuid(), Criterio.nombre(p), d, Criterio.mascara31(p), p.getGender(), Crianza.grupos(p), false,
               true, Crianza.oculta(p), natOk, -1, h, Criterio.perfectos(p) * 3 + Criterio.ivs(p) / 31, 0));
         }
      } catch (Throwable ignored) {
      }
      boolean hayLinea = false;
      for (Cand x : f.todos) {
         hayLinea |= !x.ditto() && Crianza.base(x.dex()) == pd.base();
      }
      if (!hayLinea && !reservaLinea.isEmpty()) {
         f.aviso = "El único de la línea está en tu Dex viva y no se toca: atrapa otro (mejor hembra) y déjalo en REPETIDOS o CRIANZA.";
      }
      return f;
   }

   /** Lanza el cálculo en segundo plano. */
   static void calcular(ClientPC pc, Pedido pd) {
      if (enCurso != null && !enCurso.isDone()) {
         enCurso.cancel(true);
      }
      Foto f = foto(pc, pd);
      f.linea(pd.base(), pd.dexElegido());
      if (Config.actual.herenciaModo == 0) {
         enCurso = HILO.submit(() -> PlanServidor.buscar(pd, f));
         return;
      }
      String nombreBase = Guia.nombre(pd.base());
      List<String> gruposLinea = Crianza.gruposLinea(pd.base());
      float machos = Crianza.machos(pd.dexElegido());
      boolean sePierden = Config.actual.padresSePierden;
      enCurso = HILO.submit(() -> buscar(pd, f, nombreBase, gruposLinea, machos, sePierden));
   }

   /** Recoge el resultado si ya terminó (se llama al pintar). */
   static Resultado resultado() {
      if (enCurso != null && enCurso.isDone()) {
         try {
            ultimo = enCurso.get();
            registrar(ultimo);
         } catch (Throwable t) {
            Registro.log("PLAN: el planificador falló: " + t);
            System.err.println("[Lobos] El planificador falló: " + t);
            ultimo = null;
         }
         enCurso = null;
      }
      return ultimo;
   }

   private static String cand(Cand c) {
      if (c == null) {
         return "-";
      }
      if (c.cria()) {
         return "cría del cruce " + c.paso() + " (" + c.nombre() + " " + Herencia.stats(c.mask()) + ")";
      }
      return c.nombre() + (c.ditto() ? " [Ditto]" : "") + " " + (c.genero() == null ? "?" : c.genero().name().charAt(0)) + " 31[" + Herencia.stats(c.mask())
         + "] grupos" + c.grupos() + (c.oculta() ? " HO" : "") + " c" + (c.caja() + 1) + " h" + (c.hueco() + 1);
   }

   private static void registrar(Resultado r) {
      if (r == null) {
         Registro.log("PLAN: sin resultado");
         return;
      }
      Pedido pd = r.pedido();
      Registro.log("=== PLAN " + Guia.nombre(pd.dexElegido()) + " (#" + pd.dexElegido() + ", base #" + pd.base() + ") 31 en [" + Herencia.stats(pd.stats())
         + "] nat=" + pd.naturaleza() + " HO=" + pd.oculta() + " modo=" + (Config.actual.herenciaModo == 0 ? "servidor" : "gen6"));
      Registro.log("   " + r.mensaje());
      for (String a : r.avisos()) {
         Registro.log("   aviso: " + a);
      }
      if (r.inicio() != null) {
         Registro.log("   inicio: " + cand(r.inicio()));
      }
      for (Paso p : r.pasos()) {
         Registro.log("   cruce " + p.n() + ": " + cand(p.a()) + " [" + p.oa().nombre() + "] x " + cand(p.b()) + " [" + p.ob().nombre() + "] => #" + p.dexCria()
            + " 31[" + Herencia.stats(p.objetivo()) + "] p=" + p.p() + (p.nota() == null || p.nota().isEmpty() ? "" : " nota: " + p.nota()));
      }
   }

   static boolean calculando() {
      return enCurso != null && !enCurso.isDone();
   }

   static void marcar(Resultado r) {
      marcas.clear();
      if (r == null) {
         return;
      }
      if (r.pasos().isEmpty() && r.inicio() != null && r.inicio().id() != null) {
         marcas.put(r.inicio().id(), 0);
      }
      for (Paso p : r.pasos()) {
         if (!p.a().cria()) {
            marcas.put(p.a().id(), p.n());
         }
         if (!p.b().cria()) {
            marcas.put(p.b().id(), p.n());
         }
      }
   }

   // ---------------------------------------------------------------- búsqueda (hilo aparte)

   static boolean comparten(List<String> a, List<String> b) {
      for (String g : a) {
         if (!g.equals("ditto") && !g.equals("undiscovered") && b.contains(g)) {
            return true;
         }
      }
      return false;
   }

   static Resultado buscar(Pedido pd, Foto f, String nombreBase, List<String> gruposLinea, float machos, boolean sePierden) {
      int W = pd.stats();
      boolean quiereNat = pd.naturaleza() != null;
      List<String> avisos = new ArrayList<>();
      if (f.excluidos > 0) {
         avisos.add(f.excluidos + " Pokémon no se tocan (COMP, Dex viva, legendarios o especiales: shiny, skin, regional...): actívalos en \"Se puede gastar\" si quieres.");
      }
      if (gruposLinea.isEmpty() || gruposLinea.contains("undiscovered")) {
         return new Resultado(pd, List.of(), 0, false, 0, null, avisos, nombreBase + " no puede criar (grupo Desconocido).", 0);
      }
      // portadores iniciales: los de la línea; parejas: todos, sin repetir lo que aportan (el más barato de cada grupo)
      List<Cand> linea = new ArrayList<>();
      Map<String, List<Cand>> parejas = new HashMap<>();
      for (Cand c : f.todos) {
         if (c.linea()) {
            linea.add(c);
         }
         String clave = (c.mask() & W) + "|" + c.ditto() + "|" + c.genero() + "|" + c.linea() + "|" + c.natOk() + "|" + c.oculta() + "|"
            + comparten(c.grupos(), gruposLinea);
         parejas.computeIfAbsent(clave, x -> new ArrayList<>()).add(c);
      }
      if (linea.isEmpty()) {
         return new Resultado(pd, List.of(), 0, false, 0, null, avisos,
            "No tienes en el PC (que se pueda gastar) ningún Pokémon de la línea de " + nombreBase + ": hace falta al menos uno.", 0);
      }
      // ¿ya hay uno que cumple?
      Cand listo = null;
      for (Cand c : linea) {
         if ((c.mask() & W) == W && (!quiereNat || c.natOk()) && (!pd.oculta() || c.oculta()) && (listo == null || c.coste() < listo.coste())) {
            listo = c;
         }
      }
      if (listo != null) {
         return new Resultado(pd, List.of(), 1, true, W, listo, avisos, "Ya lo tienes: " + listo.nombre() + " cumple todo. No hace falta criar.", 0);
      }

      // de cada grupo, los 3 más baratos (por si el plan necesita dos iguales, p. ej. dos Ditto 6x31)
      List<Cand> pool = new ArrayList<>();
      for (List<Cand> l : parejas.values()) {
         l.sort(Comparator.comparingInt(Cand::coste));
         pool.addAll(l.subList(0, Math.min(3, l.size())));
      }
      List<Nodo> haz = new ArrayList<>();
      for (Cand c : linea) {
         Set<UUID> u = new HashSet<>();
         u.add(c.id());
         haz.add(new Nodo(c, 1, List.of(), u, c.coste()));
      }
      haz = podar(haz, W);
      Nodo mejorCompleto = null;
      Nodo mejorParcial = haz.isEmpty() ? null : haz.get(0);
      Map<String, Herencia.Eleccion> cache = new HashMap<>();
      for (int prof = 0; prof < PROFUNDIDAD && !haz.isEmpty(); prof++) {
         if (Thread.currentThread().isInterrupted()) {
            return null;
         }
         List<Nodo> hijos = new ArrayList<>();
         for (Nodo n : haz) {
            for (Cand q : pool) {
               expandir(n, q, f, pd, W, gruposLinea, machos, sePierden, nombreBase, cache, hijos);
            }
         }
         List<Nodo> parciales = new ArrayList<>();
         for (Nodo h : hijos) {
            Cand c = h.portador();
            boolean completo = (c.mask() & W) == W && (!pd.oculta() || c.oculta()) && (!quiereNat || c.natOk() || ultimoFinal(h));
            if (completo) {
               if (mejorCompleto == null || mejorQue(h, mejorCompleto)) {
                  mejorCompleto = h;
               }
            } else {
               parciales.add(h);
            }
         }
         haz = podar(parciales, W);
         // si ya hay un plan completo, las cadenas que no pueden mejorarlo se descartan
         if (mejorCompleto != null) {
            double tope = mejorCompleto.p();
            haz.removeIf(x -> x.p() <= tope);
         }
         for (Nodo h : haz) {
            if (mejorParcial == null || masAlcanza(h, mejorParcial, W)) {
               mejorParcial = h;
            }
         }
      }
      if (mejorCompleto != null) {
         Nodo n = mejorCompleto;
         return new Resultado(pd, n.pasos(), n.p(), true, n.portador().mask() & W, inicio(n), avisos,
            "Plan de " + n.pasos().size() + (n.pasos().size() == 1 ? " cruce" : " cruces") + ": probabilidad total " + Herencia.porcentaje(n.p()) + ".",
            gastados(n));
      }
      // no se llega: el mejor alcanzable y lo que falta
      Nodo n = mejorParcial;
      int tiene = n == null ? 0 : n.portador().mask() & W;
      int falta = W & ~tiene;
      for (Cand c : f.todos) {
         falta &= ~c.mask(); // ¿alguien del PC tiene 31 en lo que falta?
      }
      List<String> l = new ArrayList<>();
      if ((W & ~tiene) != 0) {
         if (falta != 0) {
            l.add("nadie en el PC (que se pueda gastar) tiene 31 en " + Herencia.stats(falta)
               + ": te falta un Ditto o una pareja compatible con 31 en " + Herencia.stats(falta));
         } else {
            l.add("las 31 en " + Herencia.stats(W & ~tiene) + " las tienen Pokémon que no pueden criar con la línea"
               + " (otro grupo huevo, mismo sexo o ya gastados): te falta un Ditto o una pareja compatible con 31 en " + Herencia.stats(W & ~tiene));
         }
      }
      if (pd.oculta() && (n == null || !n.portador().oculta())) {
         l.add("ninguno de la línea con habilidad oculta puede hacer de madre (o criar con Ditto)");
      }
      if (l.isEmpty()) {
         l.add(pd.naturaleza() != null ? "un progenitor con la naturaleza pedida (con Piedra eterna)" : "una pareja compatible más");
      }
      String msg = "Con lo que tienes no se llega a todo. Lo mejor: " + (tiene == 0 ? "nada" : Herencia.stats(tiene) + " a 31")
         + (n == null || n.pasos().isEmpty() ? "" : " en " + n.pasos().size() + (n.pasos().size() == 1 ? " cruce (" : " cruces (") + Herencia.porcentaje(n.p()) + ")")
         + ". Falta: " + String.join("; ", l) + ".";
      return new Resultado(pd, n == null ? List.of() : n.pasos(), n == null ? 0 : n.p(), false, tiene, n == null ? null : inicio(n), avisos, msg,
         n == null ? 0 : gastados(n));
   }

   private static boolean ultimoFinal(Nodo h) {
      return !h.pasos().isEmpty() && h.pasos().get(h.pasos().size() - 1).natOk();
   }

   private static Cand inicio(Nodo n) {
      return n.pasos().isEmpty() ? n.portador() : n.pasos().get(0).a();
   }

   private static int gastados(Nodo n) {
      int g = 0;
      for (Paso p : n.pasos()) {
         g += (p.a().cria() ? 0 : 1) + (p.b().cria() ? 0 : 1);
      }
      return g;
   }

   /** Para "lo mejor alcanzable": más stats pedidas a 31; a igualdad, más probabilidad. */
   private static boolean masAlcanza(Nodo a, Nodo b, int W) {
      int ca = Integer.bitCount(a.portador().mask() & W);
      int cb = Integer.bitCount(b.portador().mask() & W);
      return ca != cb ? ca > cb : a.p() > b.p();
   }

   private static boolean mejorQue(Nodo a, Nodo b) {
      if (Math.abs(a.p() - b.p()) > 1e-9) {
         return a.p() > b.p();
      }
      if (a.pasos().size() != b.pasos().size()) {
         return a.pasos().size() < b.pasos().size();
      }
      return a.coste() < b.coste();
   }

   /** Lo que podría acabar valiendo una cadena: su probabilidad y ~1/2 por cada stat que aún falta. */
   private static double estimar(Nodo n, int W) {
      int falta = Integer.bitCount(W & ~n.portador().mask());
      return n.p() * Math.pow(0.5, falta) * (1 + Integer.bitCount(n.portador().mask() & W) * 1e-3);
   }

   private static List<Nodo> podar(List<Nodo> l, int W) {
      l.sort(Comparator.<Nodo>comparingDouble(n -> -estimar(n, W)).thenComparingInt(Nodo::coste));
      List<Nodo> out = new ArrayList<>();
      Map<String, Integer> porEstado = new HashMap<>();
      for (Nodo n : l) {
         Cand c = n.portador();
         String k = (c.mask() & W) + "|" + c.oculta() + "|" + c.natOk() + "|" + c.cria();
         int v = porEstado.merge(k, 1, Integer::sum);
         if (v <= 3) {
            out.add(n);
         }
         if (out.size() >= HAZ) {
            break;
         }
      }
      return out;
   }

   private static void expandir(Nodo n, Cand q, Foto f, Pedido pd, int W, List<String> gruposLinea, float machos, boolean sePierden,
                                String nombreBase, Map<String, Herencia.Eleccion> cache, List<Nodo> out) {
      Cand c = n.portador();
      if (q.id().equals(c.id()) || (sePierden && n.usados().contains(q.id()))) {
         return;
      }
      // pareja y quién es la madre (la que da especie y habilidad oculta); factor de sexo si el portador es una cría
      double fSexo = 1;
      Cand madre;
      String nota = "";
      if (q.ditto()) {
         madre = c;
      } else if (c.cria()) {
         if (machos < 0 || !comparten(q.grupos(), gruposLinea)) {
            return;
         }
         if (q.genero() == Gender.MALE) {
            madre = c;
            fSexo = 1 - machos;
            nota = "la cría " + c.paso() + " tiene que salir hembra (" + Herencia.porcentaje(fSexo) + ")";
            if (Config.actual.elegirSexo && fSexo > 0) {
               fSexo = 1;
               nota = "pide HEMBRA para la cría " + c.paso() + " (pagando)";
            }
         } else if (q.genero() == Gender.FEMALE && q.linea()) {
            madre = q;
            fSexo = machos;
            nota = "la cría " + c.paso() + " tiene que salir macho (" + Herencia.porcentaje(fSexo) + ")";
            if (Config.actual.elegirSexo && fSexo > 0) {
               fSexo = 1;
               nota = "pide MACHO para la cría " + c.paso() + " (pagando)";
            }
         } else {
            return;
         }
      } else {
         if (c.genero() == Gender.GENDERLESS || q.genero() == Gender.GENDERLESS || c.genero() == q.genero()
            || !comparten(c.grupos(), q.grupos())) {
            return;
         }
         madre = c.genero() == Gender.FEMALE ? c : q;
         if (!madre.linea()) {
            return;
         }
      }
      if (fSexo <= 0) {
         return;
      }
      boolean quiereNat = pd.naturaleza() != null;
      int cm = c.mask() & W;
      int union = (c.mask() | q.mask()) & W;
      boolean mejoraNat = quiereNat && !c.natOk() && q.natOk();
      boolean mejoraOculta = pd.oculta() && !c.oculta() && madre == q && q.oculta();
      if (union == cm && !mejoraNat && !mejoraOculta) {
         return;
      }
      List<Integer> objetivos = new ArrayList<>();
      objetivos.add(union);
      if (Integer.bitCount(union) > Integer.bitCount(cm) + 1) {
         for (int t = 0; t < 6; t++) {
            if (((union & ~cm) >> t & 1) == 1) {
               objetivos.add(union & ~(1 << t));
            }
         }
      }
      boolean oculta = madre.oculta();
      double fOculta = pd.oculta() && oculta ? Config.actual.probOculta / 100.0 : 1;
      int numero = n.pasos().size() + 1;
      for (int g : objetivos) {
         boolean fin = g == W;
         int[] modos = !quiereNat ? new int[]{0} : fin ? new int[]{2} : new int[]{0, 1};
         for (int modo : modos) {
            String k = c.mask() + "|" + q.mask() + "|" + c.natOk() + "|" + q.natOk() + "|" + g + "|" + modo;
            Herencia.Eleccion e = cache.computeIfAbsent(k, x -> {
               Herencia.Eleccion r = Herencia.mejor(c.mask(), q.mask(), c.natOk(), q.natOk(), g, modo);
               return r == null ? new Herencia.Eleccion(Herencia.Objeto.NADA, Herencia.Objeto.NADA, -1) : r;
            });
            if (e.p() <= 0) {
               continue;
            }
            double p = e.p() * fSexo * fOculta;
            boolean natOk = modo == 1 || (modo == 2);
            Cand hijo = new Cand(null, nombreBase, pd.base(), g, null, gruposLinea, false, true, oculta, modo == 1, -1, -1, 0, numero);
            Paso paso = new Paso(numero, c, q, e.a(), e.b(), g, p, nota, natOk && modo == 2, oculta, pd.base());
            List<Paso> pasos = new ArrayList<>(n.pasos());
            pasos.add(paso);
            Set<UUID> usados = new HashSet<>(n.usados());
            usados.add(q.id());
            out.add(new Nodo(hijo, n.p() * p, pasos, usados, n.coste() + q.coste()));
         }
      }
   }
}
