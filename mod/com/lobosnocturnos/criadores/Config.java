package com.lobosnocturnos.criadores;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Ajustes en config/lobosnocturnos_criadores.json. Se crea con valores por defecto si no existe y se
 * reescribe tras cargar, para que aparezcan los campos nuevos de cada versión. En el primer arranque,
 * si existe la config de PokéBox (config/lobosnocturnos_pc.json), se importan su plantilla y generaciones.
 */
final class Config {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
   static Config actual = new Config();

   /** Una sección de la plantilla del mapa, en el orden en que se colocan las cajas. */
   static final class Seccion {
      /** DEX, LEGEND, ESPECIAL, CRIANZA, REPETIDOS o COMP. */
      String tipo;
      /** Cajas de la sección. DEX: -1 = automático. REPETIDOS: se ignora (es el resto). */
      int cajas;
      /** Lo que hay en sus cajas lo pone el jugador y el mapa no lo reordena. */
      boolean protegida;

      Seccion() {
      }

      Seccion(String tipo, int cajas, boolean protegida) {
         this.tipo = tipo;
         this.cajas = cajas;
         this.protegida = protegida;
      }

      Seccion copia() {
         return new Seccion(tipo, cajas, protegida);
      }
   }

   /**
    * SIN EFECTO desde el 3-dic-2026: el ritmo es fijo en el código (Cadencia: 600 ms entre movimientos, un nombre de caja por segundo, de uno en uno).
    * Los dos campos siguen aquí solo para leer sin fallar los archivos antiguos; lo que digan se ignora.
    */
   int movimientosPorLote = 1;
   int pausaTicks = 12;
   /** Ticks (20 = 1 s) que se espera la confirmación de un movimiento antes de reintentarlo (mínimo 20). */
   int esperaTicks = 60;
   /** Reintentos por falta de respuesta antes de rendirse (1-20). */
   int maxReintentos = 5;
   boolean sonidos = true;
   // ---- panel «Cajas» junto al PC (2-dic-2026)
   /** 0 = a la derecha del PC (por defecto), 1 = a la izquierda. */
   int cajasLado = 0;
   /** Ancho elegido arrastrando el borde (0 = el de siempre). */
   int cajasAncho = 0;
   /** Alto máximo elegido arrastrando el borde de abajo (0 = hasta el pie de la pantalla); si hay menos, se ajusta al contenido. */
   int cajasAlto = 0;
   /** Panel recogido en su pestaña. */
   boolean cajasOculto = false;
   /** SIN EFECTO desde el 3-dic-2026: nada se coloca solo al abrir el PC. Se lee por compatibilidad y vale siempre false. */
   boolean autoColocar = false;
   /** Al colocar lo nuevo: si es mejor (IVs, nivel) que el de la Dex, ocupa su hueco y el viejo va a REPETIDOS. */
   boolean reemplazarDexSiMejor = false;
   /** Generaciones con hueco fijo en la Dex viva (1..9). Se activan desde el editor de plantilla. */
   List<Integer> generaciones = new ArrayList<>(List.of(1, 2, 3, 4, 5, 6));
   /** Categorías del panel lateral: regla con el lenguaje del buscador, en orden de prioridad. */
   static final class Categoria {
      String nombre;
      String regla;
      int color;
      boolean activa = true;

      Categoria() {
      }
   }

   List<Categoria> categorias = new ArrayList<>();
   boolean panelAbierto = true;
   int panelPestana = 0;
   /** Un plan de crianza guardado: lo que se pidió. Al reanudarlo se recalcula con el PC de ese momento. */
   static final class PlanGuardado {
      int dex;
      int stats;
      String naturaleza;
      boolean oculta;
      long fecha;
      /** Progreso de la crianza cuando se siguió en el PC (2-dic-2026): al cambiar de plan no se pierde. */
      int hechos;
      int total;

      PlanGuardado() {
      }

      PlanGuardado(int dex, int stats, String naturaleza, boolean oculta, long fecha) {
         this.dex = dex;
         this.stats = stats;
         this.naturaleza = naturaleza;
         this.oculta = oculta;
         this.fecha = fecha;
      }

      boolean igual(int d, int s, String n, boolean o) {
         return dex == d && stats == s && oculta == o && java.util.Objects.equals(naturaleza, n);
      }
   }

   /** Crianza en marcha (1-dic-2026): el plan que se sigue solo en el PC, con los cruces hechos y el total. */
   static final class PlanActivo {
      int dex;
      int stats;
      String naturaleza;
      boolean oculta;
      int total;
      int hechos;
      long desde;
      /** Parejas listas para criar ("uuidA|uuidB"): cuando faltan las dos del PC y del equipo, ese cruce se ha hecho. */
      java.util.List<String> parejas = new java.util.ArrayList<>();
      /** Crías que ya contaron como cruce hecho al nacer (UUID), 2-dic-2026. */
      java.util.List<String> crias = new java.util.ArrayList<>();
      /** 2-dic-2026: el plan que se sigue, fijo (no se rehace solo): cruces con sus padres y objetos. */
      java.util.List<PasoPlan> plan;
      /** Cría que ya ha nacido de cada cruce: "n" -> UUID. Ocupa su puesto en el cruce siguiente. */
      java.util.Map<String, String> criasDe = new java.util.LinkedHashMap<>();
      /** Pokémon que ya estaban al empezar (para reconocer los que nacen). */
      java.util.List<String> conocidos;
      /** Cruces hechos antes de rehacer el plan. */
      int hechosPrevios;
   }

   /** Un padre de un cruce guardado: del PC (id) o la cría del cruce «cria». */
   static final class PadrePlan {
      String id;
      int cria;
      String nombre;
      int dex;
      int mask;
      String genero;
      boolean ditto;
      boolean linea;
      boolean oculta;
      boolean natOk;
   }

   /** Un cruce guardado del plan que se sigue. */
   static final class PasoPlan {
      int n;
      PadrePlan a;
      PadrePlan b;
      String oa;
      String ob;
      int objetivo;
      boolean natOk;
      boolean oculta;
      int dexCria;
      String nota;
   }

   /** null = ninguna crianza en marcha. */
   PlanActivo activo;
   /** ♂/♀ en cada hueco del PC. */
   boolean sexoPc = true;

   static final int MAX_PLANES = 30;
   /** Planes de crianza guardados, el más nuevo primero. Se borran solos al calcularlos y salir «ya listo». */
   List<PlanGuardado> planes = new ArrayList<>();

   /** Cajas sueltas bloqueadas con clic derecho (índice desde 0): nada entra ni sale de ellas al ordenar. */
   List<Integer> cajasBloqueadas = new ArrayList<>();

   static boolean bloqueada(int caja) {
      return actual.cajasBloqueadas != null && actual.cajasBloqueadas.contains(caja);
   }

   /** Bloquea o desbloquea una caja y guarda. Devuelve el estado nuevo. */
   static boolean alternarBloqueo(int caja) {
      if (actual.cajasBloqueadas == null) {
         actual.cajasBloqueadas = new ArrayList<>();
      }
      boolean ahora = !actual.cajasBloqueadas.remove(Integer.valueOf(caja));
      if (ahora) {
         actual.cajasBloqueadas.add(caja);
      }
      guardar();
      return ahora;
   }

   /** Búsquedas guardadas del buscador del PC (texto de la consulta), la más nueva primero. */
   List<String> busquedas = new ArrayList<>();
   /** Variantes raras naturales (Mareep esquilado, cola de Smeargle, ojos de Gyarados...) van a ESPECIAL. */
   boolean rarosAEspecial = false;
   /** Qué va a ESPECIAL (y el plan no gasta): shinies, skins, regionales y fusiones. */
   boolean especialShiny = true;
   boolean especialSkin = true;
   boolean especialRegional = true;
   boolean especialFusion = true;
   /** Guía Dex en las cajas DEX del PC (marca lo mal colocado y pinta la sombra de lo que falta). */
   boolean guiaDex = true;
   /** Insignias en los huecos del PC: nº de IVs a 31 y punto si tiene habilidad oculta. */
   boolean insignias = true;
   /** Insignia de IVs junto a los Pokémon del equipo en el HUD. */
   boolean ivsEquipo = true;
   /** Al pasar el ratón por un Pokémon del PC: grupos huevo y parejas compatibles de la caja. */
   boolean grupoAlPasar = true;
   /** Línea de IVs encima de tus Pokémon sacados en el mundo. */
   boolean marcasMundo = true;
   boolean tutorialPcVisto = false;
   boolean tutorialCentroVisto = false;
   /** Barra rápida de IVs abierta (solo cuenta cuando no cabe al lado del PC y va plegada). */
   boolean barraIvsAbierta = true;

   // ---- herencia de la crianza (estándar gen 6+; el servidor puede tener otra: se ajusta en Ajustes)
   /** 0 = la del servidor (brazaletes, determinista); 1 = estándar gen 6+ con probabilidades. */
   int herenciaModo = 0;
   /** En el servidor se puede elegir el sexo de la cría pagando: el plan dice qué pedir y el sexo no resta probabilidad. */
   boolean elegirSexo = true;
   /** IVs que se heredan de los padres sin objeto. */
   int herenciaBase = 3;
   /** IVs que se heredan si un padre lleva Lazo destino. */
   int herenciaLazo = 5;
   /** Un objeto recio (Pesa, Brazal...) garantiza que esa stat viene del padre que lo lleva. */
   boolean objetosRecios = true;
   /** La Piedra eterna pasa la naturaleza del padre que la lleva. */
   boolean eternaNaturaleza = true;
   /** Probabilidad (%) de que la cría herede la habilidad oculta de la madre. */
   int probOculta = 60;
   /** Un IV que no se hereda sale a 31 con probabilidad 1 entre este número (32 = IVs de 0 a 31). */
   int azar31 = 32;
   /** En este servidor cada cría consume a los dos progenitores: cada Pokémon se usa una sola vez en el plan. */
   boolean padresSePierden = true;
   /** El planificador puede gastar shinies, skins y legendarios. */
   boolean planValiosos = false;
   /** El planificador puede gastar lo que hay en cajas COMP. */
   boolean planComp = false;
   /** El planificador puede gastar los de las cajas DEX (los de tu Dex viva). */
   boolean planDex = false;

   /** Orden y tamaño de las secciones del mapa. */
   List<Seccion> plantilla = plantillaPorDefecto();
   /** 2 = orden de criadores (DEX, LEGEND, ESPECIAL, COMP, CRIANZA, REPETIDOS). Las anteriores se reordenan una vez. */
   int versionPlantilla = 0;
   private static final List<String> ORDEN_CRIADORES = List.of(Mapa.DEX, Mapa.LEGEND, Mapa.ESPECIAL, Mapa.COMP, Mapa.CRIANZA, Mapa.REPETIDOS);

   /** Reordena la plantilla al orden de criadores conservando el tamaño y la protección de cada sección. */
   private static void migrarPlantilla(Config c) {
      if (c.versionPlantilla < 2) {
         List<Seccion> l = new ArrayList<>();
         for (String t : ORDEN_CRIADORES) {
            Seccion s = seccion(c.plantilla, t);
            l.add(s != null ? s : seccion(plantillaPorDefecto(), t));
         }
         c.plantilla = l;
      }
      if (c.versionPlantilla < 3) {
         c.rarosAEspecial = false; // 3: las variantes (Mareep esquilado...) ya no son especiales por defecto
      }
      if (c.versionPlantilla < 4) {
         c.movimientosPorLote = 1; // 4: ritmo prudente (el servidor puede vigilar cambios rápidos en el PC)
         c.pausaTicks = Math.max(12, c.pausaTicks);
      }
      if (c.versionPlantilla < 5) {
         c.pausaTicks = Math.max(20, c.pausaTicks); // 5: el servidor vigila el envío de paquetes: 1 por segundo y nada automático
         c.autoColocar = false;
      }
      if (c.versionPlantilla < 6) {
         c.movimientosPorLote = 4; // 6: vuelta a la velocidad de siempre (con ella no salta nada, dicho por Rosado)
         c.pausaTicks = 0;
         c.autoColocar = true;
      }
      if (c.versionPlantilla < 7) {
         // 7 (2-dic-2026): sección PLAN para los planes de crianza, con 0 cajas, justo antes de REPETIDOS
         if (seccion(c.plantilla, Mapa.PLAN) == null) {
            int i = 0;
            while (i < c.plantilla.size() && !Mapa.REPETIDOS.equals(c.plantilla.get(i).tipo)) {
               i++;
            }
            c.plantilla.add(i, new Seccion(Mapa.PLAN, 0, true));
         }
      }
      c.versionPlantilla = 8;
      ritmoFijo(c);
   }

   /**
    * 8 (3-dic-2026, pedido por el revisor de Diosesmon): el ritmo y la colocación automática dejan de ser ajustes.
    * Diga lo que diga el archivo, queda escrito lo que de verdad hace el código (que no lee estos campos).
    */
   static void ritmoFijo(Config c) {
      c.movimientosPorLote = Cadencia.POR_TURNO;
      c.pausaTicks = 12; // 600 ms: solo informa, el código no lo lee
      c.autoColocar = false;
      c.esperaTicks = Math.max(20, c.esperaTicks);
   }

   static List<Seccion> plantillaPorDefecto() {
      List<Seccion> l = new ArrayList<>();
      l.add(new Seccion(Mapa.DEX, -1, false));
      l.add(new Seccion(Mapa.LEGEND, 4, false));
      l.add(new Seccion(Mapa.ESPECIAL, 3, false));
      l.add(new Seccion(Mapa.COMP, 3, true));
      l.add(new Seccion(Mapa.CRIANZA, 3, true));
      l.add(new Seccion(Mapa.PLAN, 0, true));
      l.add(new Seccion(Mapa.REPETIDOS, 0, false));
      return l;
   }

   static List<Seccion> copiar(List<Seccion> l) {
      List<Seccion> c = new ArrayList<>();
      for (Seccion s : l) {
         c.add(s.copia());
      }
      return c;
   }

   static Seccion seccion(List<Seccion> l, String tipo) {
      for (Seccion s : l) {
         if (s.tipo.equals(tipo)) {
            return s;
         }
      }
      return null;
   }

   private static Path ruta() {
      return FabricLoader.getInstance().getConfigDir().resolve("lobosnocturnos_criadores.json");
   }

   /** Mensaje del primer arranque (se enseña una vez en el Centro de crianza), o null. */
   static String importado;

   /** Primer arranque: plantilla y generaciones de PokéBox, y los Pokémon ya conocidos de cada PC (para no recolocar nada). */
   private static void importarPokeBox() {
      Path dir = FabricLoader.getInstance().getConfigDir();
      Path viejo = dir.resolve("lobosnocturnos_pc.json");
      try {
         if (Files.exists(viejo)) {
            Config c = GSON.fromJson(Files.readString(viejo), Config.class);
            if (c != null) {
               if (c.plantilla != null && !c.plantilla.isEmpty()) {
                  actual.plantilla = c.plantilla;
               }
               if (c.generaciones != null && !c.generaciones.isEmpty()) {
                  actual.generaciones = c.generaciones;
               }
               importado = "Importados la plantilla y las generaciones de PokéBox.";
               System.out.println("[Lobos] " + importado);
            }
         }
      } catch (Exception e) {
         System.err.println("[Lobos] No se pudo importar la config de PokéBox: " + e);
      }
      try {
         Path dirViejo = dir.resolve("lobosnocturnos_pc");
         if (Files.isDirectory(dirViejo)) {
            Path dirNuevo = Exportar.carpeta();
            Files.createDirectories(dirNuevo);
            try (var l = Files.list(dirViejo)) {
               for (Path f : (Iterable<Path>) l::iterator) {
                  String n = f.getFileName().toString();
                  if (n.startsWith("conocidos-") && n.endsWith(".json") && !Files.exists(dirNuevo.resolve(n))) {
                     Files.copy(f, dirNuevo.resolve(n));
                  }
               }
            }
         }
      } catch (Exception e) {
         System.err.println("[Lobos] No se pudieron copiar los conocidos de PokéBox: " + e);
      }
   }

   static void cargar() {
      Path p = ruta();
      Config leida;
      try {
         leida = com.lobosnocturnos.nucleo.Almacen.leer(p, Config.class, GSON); // roto: se aparta y queda null
      } catch (Exception e) {
         // el disco no deja leerlo: valores por defecto en esta sesión y sin escribir encima
         System.err.println("[Lobos] No se pudo leer la config del PC; no se toca el archivo: " + e);
         soloLectura = true;
         Mapa.recalcular(actual.generaciones);
         return;
      }
      try {
         if (leida == null) {
            importarPokeBox();
            actual.plantilla = sanear(actual.plantilla);
            migrarPlantilla(actual);
            actual.generaciones.removeIf(g -> g == null || g < 1 || g > 9);
            if (actual.generaciones.isEmpty()) {
               actual.generaciones = new ArrayList<>(List.of(1, 2, 3, 4, 5, 6));
            }
            java.util.Collections.sort(actual.generaciones);
         } else {
            Config c = leida;
            {
               c.esperaTicks = Math.max(20, Math.min(200, c.esperaTicks));
               c.maxReintentos = Math.max(1, Math.min(20, c.maxReintentos));
               if (c.categorias == null) {
                  c.categorias = new ArrayList<>();
               }
               c.herenciaModo = c.herenciaModo == 1 ? 1 : 0;
               c.herenciaBase = Math.max(0, Math.min(6, c.herenciaBase));
               c.herenciaLazo = Math.max(0, Math.min(6, c.herenciaLazo));
               c.probOculta = Math.max(0, Math.min(100, c.probOculta));
               c.azar31 = Math.max(1, Math.min(1000, c.azar31));
               c.plantilla = sanear(c.plantilla);
               migrarPlantilla(c);
               if (c.generaciones == null || c.generaciones.isEmpty()) {
                  c.generaciones = new ArrayList<>(List.of(1, 2, 3, 4, 5, 6));
               }
               c.generaciones.removeIf(g -> g == null || g < 1 || g > 9);
               java.util.Collections.sort(c.generaciones);
               actual = c;
            }
         }
      } catch (Exception e) {
         System.err.println("[Lobos] No se pudo leer la config, uso valores por defecto: " + e);
      }
      Mapa.recalcular(actual.generaciones);
      guardar();
   }

   /** Quita tipos desconocidos o repetidos y añade al final los que falten (con su tamaño por defecto). */
   private static List<Seccion> sanear(List<Seccion> l) {
      if (l == null || l.isEmpty()) {
         return plantillaPorDefecto();
      }
      List<Seccion> out = new ArrayList<>();
      Set<String> vistos = new HashSet<>();
      for (Seccion s : l) {
         if (s == null || s.tipo == null) {
            continue;
         }
         s.tipo = s.tipo.trim().toUpperCase(Locale.ROOT);
         if (!Mapa.TIPOS.contains(s.tipo) || !vistos.add(s.tipo)) {
            continue;
         }
         if (s.tipo.equals(Mapa.DEX)) {
            s.cajas = s.cajas < 0 ? -1 : Math.max(1, s.cajas);
            s.protegida = false;
         } else if (s.tipo.equals(Mapa.REPETIDOS)) {
            s.cajas = 0;
            s.protegida = false;
         } else {
            s.cajas = Math.max(0, s.cajas);
         }
         out.add(s);
      }
      for (Seccion d : plantillaPorDefecto()) {
         if (vistos.add(d.tipo)) {
            out.add(d);
         }
      }
      return out;
   }

   /** true si el archivo existe pero no se pudo leer: no se escribe encima en esta sesión. */
   private static boolean soloLectura;

   static void guardar() {
      if (soloLectura) {
         return;
      }
      try {
         com.lobosnocturnos.nucleo.Almacen.guardar(ruta(), actual, GSON);
      } catch (Exception e) {
         System.err.println("[Lobos] No se pudo guardar la config: " + e);
      }
   }
}
