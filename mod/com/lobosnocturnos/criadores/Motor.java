package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.CobblemonNetwork;
import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.api.storage.pc.PCPosition;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.net.messages.server.storage.pc.MovePCPokemonPacket;
import com.cobblemon.mod.common.net.messages.server.storage.pc.RequestRenamePCBoxPacket;
import com.cobblemon.mod.common.net.messages.server.storage.pc.SwapPCPokemonPacket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.class_2561;
import net.minecraft.class_310;

/**
 * Ejecuta una disposición objetivo enviando al servidor los mismos paquetes que usa el PC al
 * arrastrar (mover a hueco vacío / intercambiar). Va de uno en uno: manda UN movimiento
 * calculado sobre una copia del estado, espera a que el PC del cliente refleje el resultado
 * (o agota la espera), y vuelve a calcular sobre el estado real. Así no se acumulan errores.
 * Los nombres de caja se envían al TERMINAR, y solo si todo quedó colocado.
 *
 * Ritmo: todo paquete sale por {@link Cadencia}: 600 ms entre movimientos y un nombre de caja por
 * segundo, fijo en el código. Nada empieza solo: iniciar() y renombrar() solo se llaman desde un clic del jugador, y
 * solo con el PC normal en pantalla ({@link PcNormal}).
 */
final class Motor {
   private record Envio(int caja, int hueco, UUID esperado) {
   }

   static final String TITULO = "Recolocando tus Pokémon…";
   /** Ticks que se espera tras renombrar antes de comprobar que el servidor aplicó los nombres. */
   private static final int ESPERA_NOMBRES = 40;

   static boolean activo;
   static int total;
   static int hechos;
   static int reintentos;
   static String titulo = TITULO;
   static String mensaje;
   static int mensajeColor;
   static long mensajeHasta;

   private static PCGUI gui;
   private static ClientPC pc;
   private static Map<Integer, UUID[]> objetivo;
   private static List<String> nombresFinal;
   private static Runnable alTerminar;
   private static final List<Envio> lote = new ArrayList<>();
   private static final Map<UUID, Integer> fallos = new HashMap<>();
   /** Pokémon que han fallado 2 veces: no se reintentan en esta ejecución. */
   private static final Set<UUID> saltar = new HashSet<>();
   private static int ticks;
   private static int tickLote;
   private static int ultimoFaltan;

   private static ClientPC pcNombres;
   private static Map<Integer, String> nombresEnviados;
   private static int tickComprobar = -1;

   private Motor() {
   }

   static boolean iniciar(PCGUI g, Map<Integer, UUID[]> obj, List<String> nombresAlTerminar, Runnable alTerminar) {
      return iniciar(g, obj, nombresAlTerminar, alTerminar, TITULO);
   }

   /**
    * Arranca la ejecución. Devuelve false si no había nada que mover o ya hay una en marcha (en ese
    * caso no renombra nada: lo decide quien llama).
    */
   static boolean iniciar(PCGUI g, Map<Integer, UUID[]> obj, List<String> nombresAlTerminar, Runnable fin, String tit) {
      if (activo) {
         return false;
      }
      if (!PcNormal.es(g)) {
         return false; // PC en modo selección (Guardería, Fusiones...) o de otro mod: no se mueve nada
      }
      ClientPC p = g.getPc();
      obj = respetarBloqueadas(obj, Plan.foto(p));
      if (nombresAlTerminar != null && Config.actual.cajasBloqueadas != null && !Config.actual.cajasBloqueadas.isEmpty()) {
         List<String> n = new java.util.ArrayList<>(nombresAlTerminar);
         for (int c = 0; c < n.size(); c++) {
            if (Config.bloqueada(c)) {
               n.set(c, null); // una caja bloqueada conserva su nombre
            }
         }
         nombresAlTerminar = n;
      }
      int t = Plan.faltan(p, obj);
      if (t == 0) {
         aviso("Ya estaba en orden, no hay nada que mover.", Paleta.PLATA);
         return false;
      }
      gui = g;
      pc = p;
      objetivo = obj;
      try {
         Map<Integer, UUID[]> ahora = Plan.foto(p);
         Registro.log("=== " + tit + ": " + t + " Pokémon fuera de su sitio");
         for (Map.Entry<Integer, UUID[]> e : obj.entrySet()) {
            UUID[] o = e.getValue();
            UUID[] r = ahora.get(e.getKey());
            for (int h = 0; r != null && h < o.length && h < r.length; h++) {
               if (o[h] != null && !o[h].equals(r[h])) {
                  Registro.log("   plan: " + Registro.poke(p, ahora, o[h]) + " -> c" + (e.getKey() + 1) + " h" + (h + 1));
               }
            }
         }
         if (nombresAlTerminar != null) {
            List<String> act = actuales(p);
            for (int c = 0; c < nombresAlTerminar.size() && c < act.size(); c++) {
               String n = nombresAlTerminar.get(c);
               if (n != null && !n.equals(act.get(c))) {
                  Registro.log("   nombre: c" + (c + 1) + " '" + act.get(c) + "' -> '" + n + "'");
               }
            }
         }
      } catch (Throwable ignored) {
      }
      nombresFinal = nombresAlTerminar;
      alTerminar = fin;
      titulo = tit;
      total = t;
      hechos = 0;
      reintentos = 0;
      ultimoFaltan = t;
      lote.clear();
      fallos.clear();
      saltar.clear();
      activo = true;
      tickLote = ticks - Config.actual.esperaTicks; // que el primer lote salga ya
      return true;
   }

   /**
    * Cajas bloqueadas con clic derecho: quedan como están. Lo que el plan metía en ellas va al primer hueco libre
    * de una caja sin bloquear; lo que sacaba de ellas se queda. Vale para todo lo que ordena (mapa, organizar, traer).
    */
   static Map<Integer, UUID[]> respetarBloqueadas(Map<Integer, UUID[]> obj, Map<Integer, UUID[]> ahora) {
      List<Integer> bl = Config.actual.cajasBloqueadas;
      if (bl == null || bl.isEmpty()) {
         return obj;
      }
      Map<Integer, UUID[]> r = new java.util.LinkedHashMap<>();
      java.util.Set<UUID> fijos = new java.util.HashSet<>();
      for (Map.Entry<Integer, UUID[]> e : ahora.entrySet()) {
         if (Config.bloqueada(e.getKey())) {
            for (UUID u : e.getValue()) {
               if (u != null) {
                  fijos.add(u);
               }
            }
         }
      }
      List<UUID> sinSitio = new java.util.ArrayList<>();
      for (Map.Entry<Integer, UUID[]> e : obj.entrySet()) {
         int c = e.getKey();
         UUID[] o = e.getValue();
         if (Config.bloqueada(c) && ahora.containsKey(c)) {
            for (UUID u : o) {
               if (u != null && !fijos.contains(u)) {
                  sinSitio.add(u);
               }
            }
            r.put(c, ahora.get(c).clone());
            continue;
         }
         UUID[] copia = o.clone();
         for (int h = 0; h < copia.length; h++) {
            if (copia[h] != null && fijos.contains(copia[h])) {
               copia[h] = null;
            }
         }
         r.put(c, copia);
      }
      for (UUID u : sinSitio) {
         boolean puesto = false;
         for (Map.Entry<Integer, UUID[]> e : r.entrySet()) {
            if (Config.bloqueada(e.getKey())) {
               continue;
            }
            UUID[] o = e.getValue();
            for (int h = 0; h < o.length && !puesto; h++) {
               if (o[h] == null) {
                  o[h] = u;
                  puesto = true;
               }
            }
            if (puesto) {
               break;
            }
         }
      }
      return r;
   }

   static void cancelar(String motivo) {
      if (!activo) {
         return;
      }
      activo = false;
      lote.clear();
      Registro.log("CANCELADO: " + motivo);
      aviso(motivo, Paleta.AMBAR);
      avisarFin();
   }

   /** Para en seco tras un fallo: sin renombrar, sin "al terminar" y sin comprobar nombres pendientes. */
   static void abortar() {
      activo = false;
      lote.clear();
      colaNombres.clear();
      alTerminar = null;
      nombresFinal = null;
      tickComprobar = -1;
      pcNombres = null;
      nombresEnviados = null;
   }

   static void tick(class_310 mc) {
      ticks++;
      enviarNombres(mc);
      comprobarNombres();
      if (!activo) {
         return;
      }
      if (mc.field_1755 != gui) {
         int h = hechos;
         int t = total;
         cancelar("PC cerrado: movimientos cancelados.");
         // el aviso del panel no se ve con el PC cerrado: va a la barra de acción (sin jugador = desconexión)
         if (mc.field_1724 != null) {
            mc.field_1724.method_7353(class_2561.method_43470(
               "Lobos Nocturnos: el PC se cerró a mitad (" + h + "/" + t + "). Ábrelo y repite, o usa Deshacer."), true);
         }
         return;
      }
      ClientPC vigente = vigente(pc);
      if (vigente != pc) {
         cancelar("El PC se ha recargado: movimientos cancelados.");
         return;
      }
      if (!lote.isEmpty()) {
         if (loteConfirmado()) {
            lote.clear();
         } else if (ticks - tickLote < Config.actual.esperaTicks) {
            return;
         } else {
            reintentos++;
            Map<Integer, UUID[]> ahora = Plan.foto(pc);
            for (Envio e : lote) {
               if (!confirmado(ahora, e)) {
                  Registro.log("   sin confirmar (intento " + reintentos + "): " + Registro.poke(pc, ahora, e.esperado) + " debía ir a c" + (e.caja + 1) + " h" + (e.hueco + 1));
                  if (fallos.merge(e.esperado, 1, Integer::sum) >= 2) {
                     saltar.add(e.esperado);
                     Registro.log("   SALTADO (el servidor lo rechaza): " + Registro.poke(pc, ahora, e.esperado));
                  }
               }
            }
            lote.clear();
            if (reintentos > Config.actual.maxReintentos) {
               terminar("El servidor no responde: quedan " + Plan.faltan(pc, objetivo) + ".", Paleta.ROJO);
               return;
            }
         }
      }
      int faltan = Plan.faltan(pc, objetivo);
      if (faltan < ultimoFaltan) {
         reintentos = 0; // hubo progreso: los fallos anteriores no cuentan
      }
      ultimoFaltan = faltan;
      hechos = Math.max(0, total - faltan);
      int enviados = enviarLote();
      if (enviados < 0) {
         return; // hay un movimiento listo pero aún no han pasado los 600 ms: se espera
      }
      tickLote = ticks;
      if (enviados == 0) {
         if (faltan == 0) {
            terminar("Listo: " + total + " movimiento" + (total == 1 ? "" : "s") + ".", Paleta.VERDE);
         } else if (!saltar.isEmpty()) {
            terminar("Hecho; " + faltan + " rechazados por el servidor.", Paleta.AMBAR);
         } else {
            terminar("Hecho; " + faltan + " ya no están en el PC.", Paleta.AMBAR);
         }
      }
   }

   /** El ClientPC que el cliente tiene ahora para ese UUID (el mismo si no se ha sustituido). */
   private static ClientPC vigente(ClientPC p) {
      try {
         ClientPC v = CobblemonClient.INSTANCE.getStorage().getPcStores().get(p.getUuid());
         return v == null ? p : v;
      } catch (Throwable t) {
         return p;
      }
   }

   private static boolean confirmado(Map<Integer, UUID[]> ahora, Envio e) {
      UUID[] caja = ahora.get(e.caja);
      return caja != null && e.hueco < caja.length && Objects.equals(caja[e.hueco], e.esperado);
   }

   private static boolean loteConfirmado() {
      Map<Integer, UUID[]> ahora = Plan.foto(pc);
      for (Envio e : lote) {
         if (!confirmado(ahora, e)) {
            return false;
         }
      }
      return true;
   }

   /**
    * Calcula el siguiente movimiento sobre una copia del estado real y lo envía. Uno por llamada y uno cada
    * 600 ms (Cadencia). Devuelve 1 si lo envió, 0 si no queda nada que mover y -1 si hay que esperar.
    */
   private static int enviarLote() {
      Map<Integer, UUID[]> modelo = Plan.foto(pc);
      int enviados = 0;
      for (Map.Entry<Integer, UUID[]> e : objetivo.entrySet()) {
         int caja = e.getKey();
         UUID[] obj = e.getValue();
         UUID[] mod = modelo.get(caja);
         if (mod == null) {
            continue;
         }
         for (int h = 0; h < obj.length && h < mod.length; h++) {
            UUID t = obj[h];
            if (t == null || t.equals(mod[h]) || saltar.contains(t) || (mod[h] != null && saltar.contains(mod[h]))) {
               continue;
            }
            int[] origen = Plan.buscar(modelo, t);
            if (origen == null) {
               continue; // ya no está en el PC (equipo, liberado...): se deja
            }
            if (!Cadencia.libre(false)) {
               return -1;
            }
            PCPosition desde = new PCPosition(origen[0], origen[1]);
            PCPosition hasta = new PCPosition(caja, h);
            Registro.log("   " + (mod[h] == null ? "mover " : "intercambiar ") + Registro.poke(pc.findByUUID(t)) + " c" + (origen[0] + 1) + " h" + (origen[1] + 1)
               + " -> c" + (caja + 1) + " h" + (h + 1) + (mod[h] == null ? "" : " (con " + Registro.poke(pc.findByUUID(mod[h])) + ")"));
            if (mod[h] == null) {
               if (!Cadencia.enviar(false, () -> CobblemonNetwork.sendToServer(new MovePCPokemonPacket(t, desde, hasta)))) {
                  return -1;
               }
               mod[h] = t;
               modelo.get(origen[0])[origen[1]] = null;
            } else {
               UUID otro = mod[h];
               if (!Cadencia.enviar(false, () -> CobblemonNetwork.sendToServer(new SwapPCPokemonPacket(t, desde, otro, hasta)))) {
                  return -1;
               }
               mod[h] = t;
               modelo.get(origen[0])[origen[1]] = otro;
            }
            lote.add(new Envio(caja, h, t));
            return ++enviados; // Cadencia.POR_TURNO: nunca más de uno
         }
      }
      return enviados;
   }

   private static void terminar(String texto, int color) {
      activo = false;
      lote.clear();
      if (nombresFinal != null) {
         if (faltanEnPc() == 0) {
            int n = renombrar(pc, nombresFinal);
            if (n > 0) {
               texto += n == 1 ? " Renombrada 1 caja." : " Renombradas " + n + " cajas.";
            }
         } else {
            texto += " Cajas sin renombrar: repite la acción.";
         }
      }
      Registro.log("FIN: " + texto);
      aviso(texto, color);
      Exportar.pc(pc, "ordenado");
      if (Config.actual.sonidos) {
         try {
            gui.playSound(CobblemonSounds.PC_DROP);
         } catch (Throwable ignored) {
         }
      }
      avisarFin();
   }

   /** Como Plan.faltan, sin contar los que ya no están en el PC (equipo, liberados): esos no se pueden colocar. */
   private static int faltanEnPc() {
      Map<Integer, UUID[]> ahora = Plan.foto(pc);
      Set<UUID> hay = new HashSet<>();
      for (UUID[] u : ahora.values()) {
         for (UUID x : u) {
            if (x != null) {
               hay.add(x);
            }
         }
      }
      int n = 0;
      for (Map.Entry<Integer, UUID[]> e : objetivo.entrySet()) {
         UUID[] obj = e.getValue();
         UUID[] real = ahora.get(e.getKey());
         for (int h = 0; real != null && h < obj.length && h < real.length; h++) {
            if (obj[h] != null && !obj[h].equals(real[h]) && hay.contains(obj[h])) {
               n++;
            }
         }
      }
      return n;
   }

   private static void avisarFin() {
      Runnable r = alTerminar;
      alTerminar = null;
      nombresFinal = null;
      if (r != null) {
         try {
            r.run();
         } catch (Throwable t) {
            System.err.println("[Lobos] Error al terminar: " + t);
         }
      }
   }

   // ---------------------------------------------------------------- nombres de caja

   /** Nombre que acepta el servidor: ASCII [A-Za-z0-9 _+-] y como mucho 19 caracteres. */
   static String filtrar(String nombre) {
      String n = nombre.replaceAll("[^A-Za-z0-9 _+-]", " ").replaceAll(" +", " ").trim();
      return n.length() > 19 ? n.substring(0, 19).trim() : n;
   }

   static List<String> filtrar(List<String> nombres) {
      List<String> l = new ArrayList<>();
      for (String n : nombres) {
         l.add(filtrar(n));
      }
      return l;
   }

   static List<String> actuales(ClientPC p) {
      List<String> l = new ArrayList<>();
      for (ClientBox b : p.getBoxes()) {
         String n = null;
         try {
            n = b.getName() == null ? null : b.getName().getString();
         } catch (Throwable ignored) {
         }
         l.add(n == null ? "" : n);
      }
      return l;
   }

   /**
    * Envía (tal cual, sin filtrar) el cambio de nombre de las cajas que no lo tengan ya y programa la
    * comprobación de que el servidor los aplicó. Devuelve cuántas.
    */
   static int renombrar(ClientPC p, List<String> nombres) {
      List<String> ahora = actuales(p);
      Map<Integer, String> enviados = new LinkedHashMap<>();
      for (int c = 0; c < nombres.size() && c < ahora.size(); c++) {
         String nuevo = nombres.get(c);
         if (nuevo != null && !nuevo.equals(ahora.get(c))) {
            enviados.put(c, nuevo);
         }
      }
      if (!enviados.isEmpty()) {
         Guia.ultimo = null; // el reparto depende de los nombres (secciones protegidas, mapa aplicado)
         pcNombres = p;
         nombresEnviados = enviados;
         colaNombres.clear();
         colaNombres.putAll(enviados);
         tickComprobar = -1;
      }
      return enviados.size();
   }

   /** Nombres de caja pendientes: se envían de uno en uno, uno por segundo (Cadencia), nunca dos en el mismo tick. */
   private static final Map<Integer, String> colaNombres = new LinkedHashMap<>();

   private static void enviarNombres(class_310 mc) {
      if (colaNombres.isEmpty() || pcNombres == null) {
         return;
      }
      // solo con ese mismo PC normal en pantalla: si se cierra, lo que quedaba por renombrar se descarta
      if (!(mc.field_1755 instanceof PCGUI g) || g.getPc() != pcNombres || !PcNormal.es(g)) {
         if (mc.field_1755 == null || mc.field_1755 instanceof PCGUI) {
            Registro.log("CANCELADO: PC cerrado con " + colaNombres.size() + " nombres de caja sin enviar");
            colaNombres.clear();
            pcNombres = null;
            nombresEnviados = null;
            tickComprobar = -1;
         }
         return; // en el Centro o en Ajustes (el PC sigue enlazado): se espera a volver
      }
      if (!Cadencia.libre(true)) {
         return;
      }
      var it = colaNombres.entrySet().iterator();
      Map.Entry<Integer, String> e = it.next();
      UUID idPc = pcNombres.getUuid();
      int cajaN = e.getKey();
      String nombreN = e.getValue();
      if (!Cadencia.enviar(true, () -> CobblemonNetwork.sendToServer(new RequestRenamePCBoxPacket(idPc, cajaN, nombreN)))) {
         return;
      }
      it.remove();
      Registro.log("   renombrar c" + (cajaN + 1) + " -> '" + nombreN + "'");
      if (colaNombres.isEmpty()) {
         tickComprobar = ticks + ESPERA_NOMBRES;
      }
   }

   private static void comprobarNombres() {
      if (tickComprobar < 0 || ticks < tickComprobar) {
         return;
      }
      tickComprobar = -1;
      List<String> ahora = actuales(vigente(pcNombres));
      int mal = 0;
      for (Map.Entry<Integer, String> e : nombresEnviados.entrySet()) {
         if (e.getKey() >= ahora.size() || !e.getValue().equals(ahora.get(e.getKey()))) {
            mal++;
         }
      }
      if (mal > 0) {
         aviso("El servidor no aplicó " + mal + " nombre" + (mal == 1 ? "" : "s") + " de caja.", Paleta.AMBAR);
      }
      pcNombres = null;
      nombresEnviados = null;
   }

   static void aviso(String texto, int color) {
      mensaje = texto;
      mensajeColor = color;
      mensajeHasta = System.currentTimeMillis() + (texto.length() > 45 ? 8000L : 5000L);
   }
}
