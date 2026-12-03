package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.class_327;
import net.minecraft.class_332;

/**
 * Crianza en marcha (1-dic-2026). Un plan «activo» se sigue solo: cada vez que cambia lo que hay en el PC o en el
 * equipo (nace una cría, se gastan los padres) se recalcula en segundo plano y se cuenta cuántos cruces quedan.
 * Así se lee el progreso sin apuntar nada a mano. También lleva:
 *  - el color de cada pareja (cruce) y el objeto que lleva cada padre, para pintarlos en los huecos del PC;
 *  - «Preparar caja»: junta en una caja a todos los padres del plan, por parejas (A y B seguidos, tres parejas por
 *    fila), dejando vacío el hueco de las crías que aún no han nacido.
 * Todo es del cliente: recalcular no manda nada al servidor; mover lo hace el Motor de siempre, tras la vista previa.
 */
final class Seguimiento {
   /** Un color por pareja (cruce 1, 2, 3...), que se repite a partir del 12. */
   static final int[] COLORES = {
      0xFF6CC982, 0xFF74B4FF, 0xFFFFA94D, 0xFFE98ECC, 0xFF4DD9E0, 0xFFFFE066,
      0xFFB082F7, 0xFFFB8C8A, 0xFFA3E635, 0xFFBFA157, 0xFF94A3B8, 0xFFE879F9,
   };
   static final int ORO = 0xFFF2C14E;

   /** Objeto que lleva cada padre marcado. */
   static final Map<UUID, Herencia.Objeto> objetos = new HashMap<>();
   /** Cruces que se pueden hacer ya: los dos padres existen (ninguno es una cría por nacer). */
   static final Set<Integer> listos = new HashSet<>();
   /** Letra de cada padre en su pareja (A o B). */
   static final Map<UUID, Character> letras = new HashMap<>();

   private static long proxima;
   private static long huella;
   private static boolean esperando;
   private static boolean avisadoSinPlan;

   private Seguimiento() {
   }

   static int color(int paso) {
      return paso <= 0 ? ORO : COLORES[(paso - 1) % COLORES.length];
   }

   /** Guarda colores, letras y objetos del plan para pintarlos en el PC (y marca a los padres). */
   static void anotar(Planificador.Resultado r) {
      Planificador.marcar(r);
      objetos.clear();
      listos.clear();
      letras.clear();
      sexos.clear();
      ultimoPlan = r;
      if (r == null) {
         return;
      }
      Config.PlanActivo act = activo();
      boolean fijo = act != null && act.plan != null && es(r.pedido());
      for (Planificador.Paso p : r.pasos()) {
         com.cobblemon.mod.common.pokemon.Gender s = fijo ? sexoCria(act, p.n()) : sexoCria(r, p.n());
         if (s != null) {
            sexos.put(p.n(), s);
         }
      }
      for (Planificador.Paso p : r.pasos()) {
         if (!p.a().cria()) {
            objetos.put(p.a().id(), p.oa());
            letras.put(p.a().id(), 'A');
         }
         if (!p.b().cria()) {
            objetos.put(p.b().id(), p.ob());
            letras.put(p.b().id(), 'B');
         }
         if (!p.a().cria() && !p.b().cria()) {
            listos.add(p.n());
         }
      }
   }

   /** Un plan que se puede seguir: completo y con cruces, o ya cumplido. (El de servidor trae inicio null.) */
   static boolean valido(Planificador.Resultado r) {
      return r != null && r.completo() && (!r.pasos().isEmpty() || r.inicio() != null);
   }

   static boolean terminado(Planificador.Resultado r) {
      return r != null && r.completo() && r.pasos().isEmpty() && r.inicio() != null;
   }

   /**
    * Sexo con el que tiene que salir la cría del cruce n (2-dic-2026): lo decide su pareja en el cruce donde se usa
    * (si es macho, la cría hembra y al revés). null = da igual (el último cruce, o su pareja es Ditto).
    */
   static com.cobblemon.mod.common.pokemon.Gender sexoCria(Planificador.Resultado r, int n) {
      if (r == null) {
         return null;
      }
      // 2-dic-2026: primero lo que pide el propio planificador en sus notas (vale también cuando la pareja es otra
      // cría por nacer, que no tiene sexo todavía: antes solo salían las hembras)
      for (Planificador.Paso p : r.pasos()) {
         com.cobblemon.mod.common.pokemon.Gender s = deNota(p.nota(), p.n(), n);
         if (s != null) {
            return s;
         }
      }
      for (Planificador.Paso p : r.pasos()) {
         Planificador.Cand cria = p.a().cria() && p.a().paso() == n ? p.a() : p.b().cria() && p.b().paso() == n ? p.b() : null;
         if (cria == null) {
            continue;
         }
         Planificador.Cand pareja = cria == p.a() ? p.b() : p.a();
         if (pareja.ditto() || pareja.genero() == null) {
            return null;
         }
         return pareja.genero() == com.cobblemon.mod.common.pokemon.Gender.MALE ? com.cobblemon.mod.common.pokemon.Gender.FEMALE : pareja.genero() == com.cobblemon.mod.common.pokemon.Gender.FEMALE ? com.cobblemon.mod.common.pokemon.Gender.MALE : null;
      }
      return null;
   }

   /** El último plan leído del que se sigue (para reconocer las crías al nacer). */
   static Planificador.Resultado ultimoPlan;
   private static Set<UUID> equipoVisto;
   private static long proxEquipo;

   /**
    * 2-dic-2026: al eclosionar un huevo (/hatch) la cría entra en el equipo. Se mira si es la que pide algún cruce del
    * plan (misma línea, sus 31 y el sexo pedido): si lo es, ese cruce queda hecho y la cría ocupa su puesto en el
    * cruce siguiente (con su color y su objeto); si es de la línea pero no sirve, se dice por qué. Con el PC cerrado.
    */
   static void vigilarEquipo() {
      Config.PlanActivo a = activo();
      if (a == null || a.plan == null || a.conocidos == null) {
         return;
      }
      long ahora = System.currentTimeMillis();
      if (ahora < proxEquipo) {
         return;
      }
      proxEquipo = ahora + 1000L;
      List<Pokemon> equipo = new ArrayList<>();
      try {
         for (Pokemon p : CobblemonClient.INSTANCE.getStorage().getParty().getSlots()) {
            if (p != null) {
               equipo.add(p);
            }
         }
      } catch (Throwable t) {
         return;
      }
      nuevas(a, equipo);
   }

   /** Mira los que no se conocían: si alguno es la cría de un cruce, ese cruce queda hecho. */
   private static void nuevas(Config.PlanActivo a, List<Pokemon> lista) {
      if (conocidos == null) {
         conocidos = new HashSet<>(a.conocidos);
      }
      boolean cambio = false;
      for (Pokemon p : lista) {
         String u = p.getUuid().toString();
         if (conocidos.add(u)) {
            a.conocidos.add(u);
            cambio = true;
            if (!a.criasDe.containsValue(u)) {
               revisarCria(a, p);
            }
         }
      }
      if (cambio) {
         Config.guardar();
      }
   }

   private static Set<String> conocidos;

   private static boolean hecho(Config.PlanActivo a, int n) {
      return a.criasDe != null && a.criasDe.containsKey(String.valueOf(n));
   }

   private static void revisarCria(Config.PlanActivo a, Pokemon p) {
      int base = Crianza.base(Criterio.dex(p));
      int m = Criterio.mascara31(p);
      Config.PasoPlan sirve = null;
      String porQue = null;
      for (Config.PasoPlan s : a.plan) {
         if (hecho(a, s.n) || Crianza.base(s.dexCria) != base) {
            continue;
         }
         com.cobblemon.mod.common.pokemon.Gender pide = sexoCria(a, s.n);
         boolean ivs = (m & s.objetivo) == s.objetivo;
         boolean sexo = pide == null || pide == p.getGender();
         if (ivs && sexo) {
            sirve = s;
            break;
         }
         if (porQue == null) {
            porQue = !ivs ? "le falta 31 en " + Herencia.stats(s.objetivo & ~m) + " para el cruce " + s.n
               : "tenía que salir " + (pide == com.cobblemon.mod.common.pokemon.Gender.FEMALE ? "hembra" : "macho") + " para el cruce " + s.n;
         }
      }
      String nombre = Guia.nombre(Criterio.dex(p));
      if (sirve == null) {
         if (porQue != null) {
            decir("Ha nacido " + nombre + ", pero no sirve para la crianza: " + porQue + ".", 0xFFF2C14E);
         }
         return;
      }
      a.criasDe.put(String.valueOf(sirve.n), p.getUuid().toString());
      contar(a);
      apuntarProgreso();
      Config.guardar();
      huella = 0; // se vuelve a pintar el PC con la cría en su puesto
      boolean fin = a.criasDe.size() >= a.plan.size();
      decir("✔ Cruce " + sirve.n + " hecho: ha nacido " + nombre + " con 31 en " + Herencia.stats(m)
         + (fin ? ". ¡Crianza terminada!" : ". Crianza: " + a.hechos + " de " + a.total + " cruces; la cría ya sale marcada en su pareja."), 0xFF2EBD59);
   }

   private static void contar(Config.PlanActivo a) {
      a.hechos = a.hechosPrevios + (a.criasDe == null ? 0 : a.criasDe.size());
      a.total = a.hechosPrevios + (a.plan == null ? 0 : a.plan.size());
   }

   /** Sexo con el que tiene que salir la cría del cruce n, según el plan guardado. */
   static com.cobblemon.mod.common.pokemon.Gender sexoCria(Config.PlanActivo a, int n) {
      for (Config.PasoPlan s : a.plan) {
         com.cobblemon.mod.common.pokemon.Gender x = deNota(s.nota, s.n, n);
         if (x != null) {
            return x;
         }
      }
      for (Config.PasoPlan s : a.plan) {
         Config.PadrePlan cria = s.a.cria == n ? s.a : s.b.cria == n ? s.b : null;
         if (cria == null) {
            continue;
         }
         Config.PadrePlan pareja = cria == s.a ? s.b : s.a;
         if (pareja.ditto || pareja.genero == null) {
            return null;
         }
         return "MALE".equals(pareja.genero) ? com.cobblemon.mod.common.pokemon.Gender.FEMALE : "FEMALE".equals(pareja.genero) ? com.cobblemon.mod.common.pokemon.Gender.MALE : null;
      }
      return null;
   }

   private static final java.util.regex.Pattern NOTA_CRIA = java.util.regex.Pattern.compile("cr[ií]a (\\d+)");

   /**
    * Sexo pedido en la nota de un cruce: «… la cría 3 tiene que salir macho» / «pide HEMBRA para la cría 3» se
    * refieren a la cría 3; «tiene que salir hembra» o «pide MACHO» sin número, a la cría de ese mismo cruce.
    */
   static com.cobblemon.mod.common.pokemon.Gender deNota(String nota, int paso, int n) {
      if (nota == null || nota.isEmpty()) {
         return null;
      }
      String t = nota.toLowerCase(java.util.Locale.ROOT);
      boolean hembra = t.contains("hembra");
      boolean macho = t.contains("macho");
      if (hembra == macho) {
         return null;
      }
      java.util.regex.Matcher m = NOTA_CRIA.matcher(t);
      int de = m.find() ? Integer.parseInt(m.group(1)) : paso;
      return de != n ? null : hembra ? com.cobblemon.mod.common.pokemon.Gender.FEMALE : com.cobblemon.mod.common.pokemon.Gender.MALE;
   }

   // ---------------------------------------------------------------- plan fijo

   private static Config.PadrePlan padre(Planificador.Cand c) {
      Config.PadrePlan p = new Config.PadrePlan();
      p.id = c.cria() ? null : c.id().toString();
      p.cria = c.cria() ? c.paso() : 0;
      p.nombre = c.nombre();
      p.dex = c.dex();
      p.mask = c.mask();
      p.genero = c.genero() == null ? null : c.genero().name();
      p.ditto = c.ditto();
      p.linea = c.linea();
      p.oculta = c.oculta();
      p.natOk = c.natOk();
      return p;
   }

   /** Guarda los cruces de r como el plan fijo que se sigue (sin cruces hechos todavía). */
   private static void guardarPlan(Config.PlanActivo a, Planificador.Resultado r, ClientPC pc) {
      a.plan = new ArrayList<>();
      for (Planificador.Paso s : r.pasos()) {
         Config.PasoPlan g = new Config.PasoPlan();
         g.n = s.n();
         g.a = padre(s.a());
         g.b = padre(s.b());
         g.oa = s.oa().name();
         g.ob = s.ob().name();
         g.objetivo = s.objetivo();
         g.natOk = s.natOk();
         g.oculta = s.oculta();
         g.dexCria = s.dexCria();
         g.nota = s.nota();
         a.plan.add(g);
      }
      a.criasDe = new java.util.LinkedHashMap<>();
      a.conocidos = new ArrayList<>();
      if (pc != null) {
         for (UUID u : presentes(pc)) {
            a.conocidos.add(u.toString());
         }
      }
      conocidos = null;
      contar(a);
   }

   private static Pokemon buscarPokemon(ClientPC pc, UUID u) {
      try {
         if (pc != null) {
            for (ClientBox b : pc.getBoxes()) {
               for (Pokemon p : b.getSlots()) {
                  if (p != null && p.getUuid().equals(u)) {
                     return p;
                  }
               }
            }
         }
         for (Pokemon p : CobblemonClient.INSTANCE.getStorage().getParty().getSlots()) {
            if (p != null && p.getUuid().equals(u)) {
               return p;
            }
         }
      } catch (Throwable ignored) {
      }
      return null;
   }

   private static Planificador.Cand cand(Config.PlanActivo a, Config.PadrePlan d, Map<Integer, UUID[]> foto, ClientPC pc) {
      String id = d.id;
      boolean deCria = false;
      if (id == null && d.cria > 0) {
         id = a.criasDe.get(String.valueOf(d.cria)); // la cría ya nació: ocupa su puesto
         deCria = id != null;
      }
      if (id == null) {
         Config.PasoPlan origen = null;
         for (Config.PasoPlan s : a.plan) {
            if (s.n == d.cria) {
               origen = s;
            }
         }
         return new Planificador.Cand(null, "cría del cruce " + d.cria, origen == null ? d.dex : origen.dexCria, origen == null ? d.mask : origen.objetivo,
            null, List.of(), false, d.linea, d.oculta, d.natOk, -1, -1, 0, d.cria);
      }
      UUID u = UUID.fromString(id);
      int[] donde = foto == null ? null : Plan.buscar(foto, u);
      Pokemon p = deCria ? buscarPokemon(pc, u) : null;
      String nombre = p != null ? Criterio.nombre(p) : d.nombre;
      int dex = p != null ? Criterio.dex(p) : d.dex;
      int mask = p != null ? Criterio.mascara31(p) : d.mask;
      com.cobblemon.mod.common.pokemon.Gender gen = p != null ? p.getGender() : d.genero == null ? null : com.cobblemon.mod.common.pokemon.Gender.valueOf(d.genero);
      return new Planificador.Cand(u, nombre, dex, mask, gen, List.of(), d.ditto, d.linea, d.oculta, d.natOk,
         donde == null ? -1 : donde[0], donde == null ? -1 : donde[1], 0, 0);
   }

   /** El plan que se sigue, tal como está ahora: sin los cruces hechos y con las crías nacidas en su puesto. */
   static Planificador.Resultado vivo(ClientPC pc) {
      Config.PlanActivo a = activo();
      if (a == null || a.plan == null) {
         return null;
      }
      Map<Integer, UUID[]> foto = pc == null ? null : Plan.foto(pc);
      List<Planificador.Paso> pasos = new ArrayList<>();
      Planificador.Cand inicio = null;
      int ultimo = 0;
      for (Config.PasoPlan s : a.plan) {
         ultimo = Math.max(ultimo, s.n);
      }
      for (Config.PasoPlan s : a.plan) {
         if (hecho(a, s.n)) {
            continue;
         }
         Herencia.Objeto oa, ob;
         try {
            oa = Herencia.Objeto.valueOf(s.oa);
            ob = Herencia.Objeto.valueOf(s.ob);
         } catch (Throwable t) {
            oa = Herencia.Objeto.NADA;
            ob = Herencia.Objeto.NADA;
         }
         pasos.add(new Planificador.Paso(s.n, cand(a, s.a, foto, pc), cand(a, s.b, foto, pc), oa, ob, s.objetivo, 1.0,
            s.nota == null ? "" : s.nota, s.natOk, s.oculta, s.dexCria));
      }
      if (pasos.isEmpty() && hecho(a, ultimo)) {
         UUID u = UUID.fromString(a.criasDe.get(String.valueOf(ultimo)));
         int[] donde = foto == null ? null : Plan.buscar(foto, u);
         inicio = new Planificador.Cand(u, Guia.nombre(Crianza.base(a.dex)), a.dex, a.stats, null, List.of(), false, true, a.oculta, true,
            donde == null ? -1 : donde[0], donde == null ? -1 : donde[1], 0, 0);
      }
      String msg = pasos.isEmpty() ? "¡Crianza terminada!" : "Plan en marcha: llevas " + a.hechos + " de " + a.total + " cruces; quedan " + pasos.size() + ".";
      return new Planificador.Resultado(pedido(a), pasos, 1.0, true, a.stats, inicio, List.of(), msg, 0);
   }

   /** «Rehacer el plan»: el cálculo nuevo pasa a ser el que se sigue; lo hecho hasta ahora se conserva en la cuenta. */
   static void reemplazar(Planificador.Resultado r, ClientPC pc) {
      Config.PlanActivo a = activo();
      if (a == null || !es(r.pedido()) || !valido(r)) {
         return;
      }
      a.hechosPrevios = a.hechos;
      guardarPlan(a, r, pc);
      apuntarProgreso();
      Config.guardar();
      anotar(vivo(pc));
      huella = 0;
   }

   /** En el PC sale arriba; fuera del PC, en el chat (solo para ti, no se envía nada al servidor). */
   private static void decir(String t, int color) {
      Motor.aviso(t, color);
      try {
         net.minecraft.class_310 mc = net.minecraft.class_310.method_1551();
         if (mc.field_1724 != null) {
            mc.field_1724.method_7353(net.minecraft.class_2561.method_43470("[Crianza] " + t).method_54663(color & 0xFFFFFF), false);
         }
      } catch (Throwable ignored) {
      }
   }

   /** Sexo de la cría de cada cruce del plan seguido (para marcarlo en el PC). */
   static final Map<Integer, com.cobblemon.mod.common.pokemon.Gender> sexos = new HashMap<>();

   /** El plan guardado que corresponde a un plan en marcha (o null). */
   static Config.PlanGuardado guardadoDe(Config.PlanActivo a) {
      if (a == null || Config.actual.planes == null) {
         return null;
      }
      for (Config.PlanGuardado g : Config.actual.planes) {
         if (g.igual(a.dex, a.stats, a.naturaleza, a.oculta)) {
            return g;
         }
      }
      return null;
   }

   /** Apunta el progreso del plan en marcha en su plan guardado (así no se pierde al cambiar de plan). */
   static void apuntarProgreso() {
      Config.PlanActivo a = activo();
      Config.PlanGuardado g = guardadoDe(a);
      if (g != null) {
         g.hechos = a.hechos;
         g.total = a.total;
      }
   }

   /** Borra un plan guardado (el de prueba que no quieres); si era el que se seguía, deja de seguirse. */
   static void borrarPlan(Config.PlanGuardado g) {
      Config.PlanActivo a = activo();
      if (a != null && g.igual(a.dex, a.stats, a.naturaleza, a.oculta)) {
         Config.actual.activo = null;
         anotar(null);
         esperando = false;
      }
      if (Config.actual.planes != null) {
         Config.actual.planes.remove(g);
      }
      Config.guardar();
   }

   static Config.PlanActivo activo() {
      return Config.actual.activo;
   }

   static boolean es(Planificador.Pedido pd) {
      Config.PlanActivo a = activo();
      return a != null && pd != null && Crianza.base(a.dex) == pd.base() && a.stats == pd.stats() && a.oculta == pd.oculta()
         && java.util.Objects.equals(a.naturaleza, pd.naturaleza());
   }

   /** Empieza a seguir este plan (o sigue el mismo si ya lo era: no pierde lo hecho). */
   static void empezar(Planificador.Resultado r) {
      empezar(r, null);
   }

   static void empezar(Planificador.Resultado r, ClientPC pc) {
      if (!valido(r)) {
         return;
      }
      Planificador.Pedido pd = r.pedido();
      int quedan = r.pasos().size();
      Config.PlanActivo a = activo();
      if (es(pd)) {
         a.total = Math.max(a.total, a.hechos + quedan);
      } else {
         apuntarProgreso(); // el que se seguía se queda guardado con lo que llevaba
         a = new Config.PlanActivo();
         a.dex = pd.dexElegido();
         a.stats = pd.stats();
         a.naturaleza = pd.naturaleza();
         a.oculta = pd.oculta();
         a.desde = System.currentTimeMillis();
         // 2-dic-2026: todo plan que se sigue queda en «Planes guardados» (no se pierde) y recupera lo que llevaba
         Config.PlanGuardado g = guardadoDe(a);
         if (g == null) {
            if (Config.actual.planes == null) {
               Config.actual.planes = new ArrayList<>();
            }
            g = new Config.PlanGuardado(a.dex, a.stats, a.naturaleza, a.oculta, System.currentTimeMillis());
            Config.actual.planes.add(0, g);
         }
         a.hechos = g.hechos;
         a.total = Math.max(g.total, a.hechos + quedan);
         Config.actual.activo = a;
      }
      a.parejas = parejasListas(r);
      if (a.plan == null) {
         guardarPlan(a, r, pc); // 2-dic-2026: desde aquí el plan queda fijo
      }
      contar(a);
      apuntarProgreso();
      Config.guardar();
      anotar(vivo(pc));
      avisadoSinPlan = false;
   }

   /** Las parejas que se pueden criar ya, como "uuidA|uuidB". */
   private static List<String> parejasListas(Planificador.Resultado r) {
      List<String> l = new ArrayList<>();
      for (Planificador.Paso p : r.pasos()) {
         if (!p.a().cria() && !p.b().cria() && !p.a().id().equals(p.b().id())) {
            l.add(p.a().id() + "|" + p.b().id());
         }
      }
      return l;
   }

   /** Todos los UUID del PC y del equipo. */
   private static Set<UUID> presentes(ClientPC pc) {
      Set<UUID> s = new HashSet<>();
      for (ClientBox b : pc.getBoxes()) {
         for (Pokemon p : b.getSlots()) {
            if (p != null) {
               s.add(p.getUuid());
            }
         }
      }
      try {
         for (Pokemon p : CobblemonClient.INSTANCE.getStorage().getParty().getSlots()) {
            if (p != null) {
               s.add(p.getUuid());
            }
         }
      } catch (Throwable ignored) {
      }
      return s;
   }

   static void parar() {
      conocidos = null;
      apuntarProgreso(); // deja de seguirse, pero el plan y lo hecho siguen en «Planes guardados»
      Config.actual.activo = null;
      Config.guardar();
      anotar(null);
      esperando = false;
   }

   static Planificador.Pedido pedido(Config.PlanActivo a) {
      return new Planificador.Pedido(a.dex, Crianza.base(a.dex), a.stats, a.naturaleza, a.oculta);
   }

   /** Qué Pokémon hay (PC y equipo): si cambia, algo se ha criado o gastado. */
   private static long huella(ClientPC pc) {
      long h = 17;
      int n = 0;
      for (ClientBox b : pc.getBoxes()) {
         for (Pokemon p : b.getSlots()) {
            if (p != null) {
               h += p.getUuid().getLeastSignificantBits() * 31 + p.getUuid().getMostSignificantBits();
               n++;
            }
         }
      }
      try {
         for (Pokemon p : CobblemonClient.INSTANCE.getStorage().getParty().getSlots()) {
            if (p != null) {
               h += p.getUuid().getLeastSignificantBits() * 7 + p.getUuid().getMostSignificantBits() * 3;
               n++;
            }
         }
      } catch (Throwable ignored) {
      }
      return h * 131 + n;
   }

   /** Con el PC abierto (se llama al pintar; trabaja como mucho una vez por segundo). */
   static void tick(PCGUI g) {
      Config.PlanActivo a = activo();
      if (a == null || Motor.activo) {
         return;
      }
      long ahora = System.currentTimeMillis();
      if (ahora < proxima) {
         return;
      }
      proxima = ahora + 1000L;
      ClientPC pc = g.getPc();
      if (a.plan == null) {
         // plan de antes de 6.0.8 (sin guardar): se calcula una vez y queda fijo
         if (esperando) {
            if (Planificador.calculando()) {
               return;
            }
            esperando = false;
            Planificador.Resultado r = Planificador.resultado();
            if (r != null && es(r.pedido()) && valido(r)) {
               a.hechosPrevios = a.hechos;
               guardarPlan(a, r, pc);
               Config.guardar();
            } else {
               huella = 0;
            }
            return;
         }
         if (!Planificador.calculando()) {
            Planificador.calcular(pc, pedido(a));
            esperando = true;
         }
         return;
      }
      if (a.conocidos == null) {
         a.conocidos = new ArrayList<>();
         for (UUID u : presentes(pc)) {
            a.conocidos.add(u.toString());
         }
         Config.guardar();
      }
      long h = huella(pc);
      if (h == huella) {
         return;
      }
      huella = h;
      // crías que han entrado (en el PC o en el equipo) desde la última vez
      List<Pokemon> todos = new ArrayList<>();
      for (ClientBox b : pc.getBoxes()) {
         for (Pokemon p : b.getSlots()) {
            if (p != null) {
               todos.add(p);
            }
         }
      }
      try {
         for (Pokemon p : CobblemonClient.INSTANCE.getStorage().getParty().getSlots()) {
            if (p != null) {
               todos.add(p);
            }
         }
      } catch (Throwable ignored) {
      }
      nuevas(a, todos);
      Planificador.Resultado r = vivo(pc);
      if (terminado(r)) {
         anotar(r);
         contar(a);
         Config.actual.activo = null;
         if (Config.actual.planes != null) {
            Config.actual.planes.removeIf(gu -> gu.igual(a.dex, a.stats, a.naturaleza, a.oculta));
         }
         Config.guardar();
         Motor.aviso("¡Crianza terminada! Ya tienes " + Guia.nombre(Crianza.base(a.dex)) + " con " + Integer.bitCount(a.stats) + "×31: está marcado en dorado.", Paleta.VERDE);
         return;
      }
      anotar(r);
   }

   /** Al abrir el PC de nuevo, se vuelve a leer (lo criado mientras estaba cerrado cuenta). */
   static void alAbrir() {
      huella = 0;
      proxima = 0;
      esperando = false;
   }

   /** Devuelve false si el resultado no era de este plan (hay que volver a leer). */
   private static boolean aplicar(Planificador.Resultado r, ClientPC pc) {
      Config.PlanActivo a = activo();
      if (a == null) {
         return true;
      }
      if (r == null || !es(r.pedido())) {
         return false;
      }
      String nombre = Guia.nombre(Crianza.base(a.dex));
      // un cruce cuenta como hecho solo si sus dos padres (los de una pareja lista) ya no están ni en el PC ni en el equipo
      Set<UUID> hay = presentes(pc);
      int nuevos = 0;
      List<String> quedanParejas = new ArrayList<>();
      for (String par : a.parejas == null ? List.<String>of() : a.parejas) {
         String[] uu = par.split("\\|");
         try {
            if (uu.length == 2 && !hay.contains(UUID.fromString(uu[0])) && !hay.contains(UUID.fromString(uu[1]))) {
               nuevos++;
               continue;
            }
         } catch (IllegalArgumentException ignored) {
            continue;
         }
         quedanParejas.add(par);
      }
      a.hechos += nuevos;
      if (terminado(r)) {
         anotar(r);
         a.total = Math.max(a.total, a.hechos);
         Config.actual.activo = null;
         if (Config.actual.planes != null) {
            Config.actual.planes.removeIf(gu -> gu.igual(a.dex, a.stats, a.naturaleza, a.oculta));
         }
         Config.guardar();
         Motor.aviso("¡Crianza terminada! Ya tienes " + nombre + " con " + Integer.bitCount(a.stats) + "×31: está marcado en dorado.", Paleta.VERDE);
         return true;
      }
      if (!r.completo() || r.pasos().isEmpty()) {
         a.parejas = quedanParejas;
         Config.guardar();
         anotar(null);
         if (!avisadoSinPlan) {
            avisadoSinPlan = true;
            Motor.aviso("La crianza de " + nombre + " ya no sale con lo que hay ahora en el PC. Mira el Centro de crianza.", Paleta.AMBAR);
         }
         return true;
      }
      avisadoSinPlan = false;
      a.total = a.hechos + r.pasos().size();
      a.parejas = parejasListas(r);
      apuntarProgreso();
      Config.guardar();
      anotar(r);
      if (nuevos > 0) {
         Motor.aviso((nuevos == 1 ? "Cruce hecho" : nuevos + " cruces hechos") + ": llevas " + a.hechos + " de " + a.total + ". Siguiente pareja marcada en color.", Paleta.VERDE);
      }
      return true;
   }

   /** Tira de progreso encima del PC: qué se cría, cruces hechos y una barra. */
   static void dibujarProgreso(PCGUI g, class_332 ctx, class_327 f) {
      Config.PlanActivo a = activo();
      if (a == null) {
         return;
      }
      // encima del PC, fuera de su textura; si no cabe (pantalla muy baja), no se pinta: el Centro lo enseña igual
      int x = (g.field_22789 - PCGUI.BASE_WIDTH) / 2 + Guia.OFF_X - 2;
      int y = (g.field_22790 - PCGUI.BASE_HEIGHT) / 2 - 14;
      if (y < 1) {
         return;
      }
      String t = "Crianza: " + Guia.nombre(Crianza.base(a.dex)) + " " + Integer.bitCount(a.stats) + "×31 · " + a.hechos + "/" + Math.max(1, a.total)
         + " cruces" + (esperando ? " · leyendo…" : "");
      int bw = 60;
      int w = f.method_1727(t) + bw + 14;
      ctx.method_25294(x, y, x + w, y + 12, 0xD0101018);
      ctx.method_49601(x, y, w, 12, Paleta.BORDE);
      ctx.method_51433(f, t, x + 4, y + 2, Paleta.TITULO, false);
      int bx = x + w - bw - 5;
      ctx.method_25294(bx, y + 4, bx + bw, y + 8, 0xFF2A2A35);
      int lleno = a.total <= 0 ? 0 : Math.round(bw * Math.min(1F, a.hechos / (float) a.total));
      ctx.method_25294(bx, y + 4, bx + lleno, y + 8, Paleta.VERDE);
   }

   // ---------------------------------------------------------------- preparar caja

   /**
    * Junta a los padres del plan en una caja libre (o que solo tenga Pokémon del plan), por parejas: el cruce n
    * ocupa los huecos 2(n−1) y 2(n−1)+1. Si un padre es una cría que aún no ha nacido, o está en el equipo, su hueco
    * se queda vacío. Si no caben en una caja (más de 15 cruces), sigue en la siguiente libre.
    */
   static void prepararCaja(PCGUI gui, Planificador.Resultado r) {
      if (!valido(r) || r.pasos().isEmpty()) {
         Motor.aviso("No hay cruces que preparar.", Paleta.PLATA);
         return;
      }
      ClientPC pc = gui.getPc();
      List<ClientBox> cajas = pc.getBoxes();
      Set<UUID> delPlan = new HashSet<>();
      for (Planificador.Paso p : r.pasos()) {
         if (!p.a().cria()) {
            delPlan.add(p.a().id());
         }
         if (!p.b().cria()) {
            delPlan.add(p.b().id());
         }
      }
      int porCaja = 15;
      int necesarias = (r.pasos().size() + porCaja - 1) / porCaja;
      List<Integer> destinos = new ArrayList<>();
      // 2-dic-2026: primero las cajas PLAN (vacías o ya de este plan); si no hay, la que estás viendo y luego las demás.
      // Una caja PLAN con Pokémon de otro plan no sirve: cada plan tiene la suya.
      int vista = gui.getStorage().getBox();
      List<Integer> orden = new ArrayList<>();
      boolean hayPlan = false;
      for (int k = 0; k < cajas.size(); k++) {
         if (Mapa.PLAN.equals(Mapa.tipoDeNombre(cajas.get(k)))) {
            hayPlan = true;
            if (k == vista) {
               orden.add(0, k);
            } else {
               orden.add(k);
            }
         }
      }
      if (!hayPlan) {
         orden.add(vista);
         for (int k = 0; k < cajas.size(); k++) {
            if (k != vista) {
               orden.add(k);
            }
         }
      }
      for (int k : orden) {
         if (destinos.size() >= necesarias || k < 0 || k >= cajas.size()) {
            continue;
         }
         ClientBox b = cajas.get(k);
         String tipo = Mapa.tipoDeNombre(b);
         if (Mapa.DEX.equals(tipo) || Mapa.COMP.equals(tipo) || bloqueada(k) || b.getSlots().size() < 30) {
            continue;
         }
         boolean sirve = true;
         for (Pokemon p : b.getSlots()) {
            if (p != null && !delPlan.contains(p.getUuid())) {
               sirve = false;
               break;
            }
         }
         if (sirve) {
            destinos.add(k);
         }
      }
      if (destinos.size() < necesarias) {
         Motor.aviso(hayPlan
            ? "Tus cajas PLAN están ocupadas por otros planes: necesito " + (necesarias == 1 ? "una caja PLAN vacía" : necesarias + " cajas PLAN vacías") + ". Súbele cajas a PLAN en la plantilla del mapa o termina otro plan."
            : "Necesito " + (necesarias == 1 ? "una caja vacía" : necesarias + " cajas vacías") + " (que no sea DEX ni COMP) para juntar las parejas. Haz sitio y vuelve a probar.", Paleta.AMBAR);
         return;
      }
      Map<Integer, UUID[]> antes = Plan.foto(pc);
      Map<Integer, UUID[]> obj = Plan.foto(pc);
      // se sacan todos los del plan de donde estén; luego se colocan por parejas
      for (UUID u : delPlan) {
         int[] de = Plan.buscar(obj, u);
         if (de != null) {
            obj.get(de[0])[de[1]] = null;
         }
      }
      for (int k : destinos) { // en las cajas destino solo había gente del plan, ya sacada: quedan vacías
         java.util.Arrays.fill(obj.get(k), null);
      }
      int enEquipo = 0;
      int i = 0;
      Set<UUID> colocados = new HashSet<>();
      for (Planificador.Paso p : r.pasos()) {
         int caja = destinos.get(i / porCaja);
         int hueco = (i % porCaja) * 2;
         for (Planificador.Cand c : List.of(p.a(), p.b())) {
            if (!c.cria() && !colocados.contains(c.id())) {
               // se mira dónde está DE VERDAD ahora (el plan puede ser de antes): fuera del PC, no se mueve
               int[] real = Plan.buscar(antes, c.id());
               if (real == null) {
                  enEquipo++;
               } else if (bloqueada(real[0])) {
                  obj.get(real[0])[real[1]] = c.id(); // de una caja bloqueada no sale nadie: se queda donde está
               } else {
                  obj.get(caja)[hueco] = c.id();
               }
               colocados.add(c.id());
            }
            hueco++;
         }
         i++;
      }
      // lo que estaba en el PC y no entra en ningún hueco vuelve a su sitio de antes (o a uno libre de una caja normal)
      for (Map.Entry<Integer, UUID[]> e : antes.entrySet()) {
         UUID[] arr = e.getValue();
         for (int h = 0; h < arr.length; h++) {
            UUID u = arr[h];
            if (u == null || Plan.buscar(obj, u) != null) {
               continue;
            }
            UUID[] suyo = obj.get(e.getKey());
            if (suyo != null && h < suyo.length && suyo[h] == null) {
               suyo[h] = u;
               continue;
            }
            int[] libre = libre(obj, destinos, cajas);
            if (libre == null) {
               Motor.aviso("No hay sitio para colocar a todos: haz hueco en el PC.", Paleta.AMBAR);
               return;
            }
            obj.get(libre[0])[libre[1]] = u;
         }
      }
      int c0 = destinos.get(0);
      String txt = "Así quedará: " + r.pasos().size() + (r.pasos().size() == 1 ? " pareja" : " parejas") + " en la caja " + (c0 + 1)
         + (destinos.size() > 1 ? " y siguientes" : "") + ", por orden de cruce. Los huecos vacíos son para las crías"
         + (enEquipo > 0 ? " y para " + enEquipo + " que tienes en el equipo" : "") + ".";
      Acciones.ir(gui, c0, -1);
      Organizar.mostrar(obj, null, () -> empezar(r, pc), txt, "Preparando la caja de crianza…");
   }

   private static boolean bloqueada(int k) {
      List<Integer> l = Config.actual.cajasBloqueadas;
      return l != null && l.contains(k);
   }

   private static int[] libre(Map<Integer, UUID[]> obj, List<Integer> evitar, List<ClientBox> cajas) {
      for (Map.Entry<Integer, UUID[]> e : obj.entrySet()) {
         int k = e.getKey();
         if (evitar.contains(k) || bloqueada(k) || k >= cajas.size()) {
            continue;
         }
         String tipo = Mapa.tipoDeNombre(cajas.get(k));
         if (Mapa.DEX.equals(tipo) || Mapa.COMP.equals(tipo) || Mapa.PLAN.equals(tipo)) { // lo apartado no cae en la caja de otro plan
            continue;
         }
         UUID[] a = e.getValue();
         for (int h = 0; h < a.length; h++) {
            if (a[h] == null) {
               return new int[]{e.getKey(), h};
            }
         }
      }
      return null;
   }
}
