package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.class_2561;
import net.minecraft.class_310;

/**
 * Lo capturado (o recibido) con el PC cerrado. Guarda por PC los UUID conocidos en
 * config/lobosnocturnos_criadores/conocidos-<pcId>.json; lo que haya en el PC y no esté ahí es nuevo.
 * Con el PC cerrado avisa en la barra de acción. Al abrirlo NO se coloca nada solo: el jugador pulsa el
 * botón Capturas (colocarAhora) y entonces lo coloca el Motor (Mapa.colocarNuevos), a un movimiento cada
 * 600 ms y cancelable. Al cerrar el PC y al terminar el Motor, lo que hay pasa a conocido: lo que el
 * jugador mueva a mano no se vuelve a tocar.
 */
final class Nuevos {
   private static final Gson GSON = new Gson();
   private static final Map<UUID, Set<UUID>> conocidos = new HashMap<>();
   /** Último número de nuevos avisado por PC, para no repetir el aviso. */
   private static final Map<UUID, Integer> avisados = new HashMap<>();
   private static PCGUI ultimaPantalla;
   private static int ticks;

   private Nuevos() {
   }

   private static Path ruta(UUID pcId) {
      return Exportar.carpeta().resolve("conocidos-" + pcId + ".json");
   }

   private static Set<UUID> enPc(ClientPC pc) {
      Set<UUID> s = new LinkedHashSet<>();
      for (ClientBox b : pc.getBoxes()) {
         for (Pokemon p : b.getSlots()) {
            if (p != null) {
               s.add(p.getUuid());
            }
         }
      }
      return s;
   }

   /**
    * Conocidos del PC. Si no hay archivo y crearBase, la línea base es el PC actual (no se mueve nada);
    * solo se crea con el PC abierto, cuando el cliente ya lo tiene entero (al entrar al mundo llega por partes).
    */
   private static Set<UUID> conocidos(ClientPC pc, boolean crearBase) {
      UUID id = pc.getUuid();
      Set<UUID> s = conocidos.get(id);
      if (s != null) {
         return s;
      }
      Path p = ruta(id);
      try {
         if (Files.exists(p)) {
            List<String> l = GSON.fromJson(Files.readString(p), new TypeToken<List<String>>() {
            }.getType());
            s = new HashSet<>();
            if (l != null) {
               for (String x : l) {
                  try {
                     s.add(UUID.fromString(x));
                  } catch (IllegalArgumentException ignored) {
                  }
               }
            }
            conocidos.put(id, s);
            return s;
         }
      } catch (Exception e) {
         System.err.println("[Lobos] No se pudo leer " + p.getFileName() + ": " + e);
      }
      if (!crearBase) {
         return null;
      }
      actualizar(pc);
      return conocidos.get(id);
   }

   /** Lo que hay en el PC y no se conocía (vacío si aún no hay línea base y no se crea). */
   static List<UUID> pendientes(ClientPC pc, boolean crearBase) {
      Set<UUID> c = conocidos(pc, crearBase);
      List<UUID> l = new ArrayList<>();
      if (c == null) {
         return l;
      }
      for (UUID u : enPc(pc)) {
         if (!c.contains(u)) {
            l.add(u);
         }
      }
      return l;
   }

   /** Todo lo que hay ahora en el PC pasa a conocido (y se guarda). */
   static void actualizar(ClientPC pc) {
      try {
         Set<UUID> s = enPc(pc);
         conocidos.put(pc.getUuid(), new HashSet<>(s));
         avisados.remove(pc.getUuid());
         List<String> l = new ArrayList<>();
         for (UUID u : s) {
            l.add(u.toString());
         }
         Exportar.enSegundoPlano(ruta(pc.getUuid()), GSON.toJson(l));
      } catch (Throwable t) {
         System.err.println("[Lobos] No se pudieron guardar los conocidos: " + t);
      }
   }

   /** Solo para el aviso de la barra de acción: hay mapa aplicado, así que el botón Capturas sabrá dónde va cada uno. */
   private static boolean activo(ClientPC pc) {
      return Mapa.mapaAplicado(pc) && Mapa.coincide(pc);
   }

   /** Cada segundo con el PC cerrado: si hay nuevos, un aviso en la barra de acción (una vez por cada nuevo). */
   static void tick(class_310 mc) {
      if (++ticks % 20 != 0 || mc.field_1724 == null || mc.field_1755 instanceof PCGUI) {
         return;
      }
      try {
         for (ClientPC pc : CobblemonClient.INSTANCE.getStorage().getPcStores().values()) {
            if (pc == null || !activo(pc)) {
               continue;
            }
            int n = pendientes(pc, false).size();
            int antes = avisados.getOrDefault(pc.getUuid(), 0);
            if (n > antes) {
               mc.field_1724.method_7353(class_2561.method_43470(
                  "Lobos Nocturnos: " + n + (n == 1 ? " captura nueva" : " capturas nuevas") + " sin colocar (botón Capturas del PC)"), true);
            }
            avisados.put(pc.getUuid(), n);
         }
      } catch (Throwable t) {
         // el almacenamiento del cliente puede no estar listo (cargando mundo): se reintenta luego
      }
   }

   /** Botón Capturas del dock del PC: coloca lo nuevo. Es la única forma de colocarlo (no hay colocación automática). */
   static void colocarAhora(PCGUI gui) {
      if (Motor.activo) {
         return;
      }
      ClientPC pc = gui.getPc();
      if (!Mapa.mapaAplicado(pc)) {
         Motor.aviso("Primero organiza el PC (botón Organizar): lo nuevo se coloca según el mapa.", Paleta.AMBAR);
         return;
      }
      List<UUID> nuevos = pendientes(pc, true);
      if (nuevos.isEmpty()) {
         Motor.aviso("No hay capturas nuevas que colocar.", Paleta.PLATA);
         return;
      }
      Map<Integer, UUID[]> antes = Plan.foto(pc);
      Map<Integer, UUID[]> obj = Mapa.colocarNuevos(pc, nuevos);
      if (obj == null) {
         Motor.aviso("No se pudieron colocar: revisa el mapa en el Centro.", Paleta.AMBAR);
         return;
      }
      int n = nuevos.size();
      Registro.log("Capturas colocadas a mano: " + n);
      if (Motor.iniciar(gui, obj, Mapa.ultimosNombres, () -> actualizar(pc), "Colocando " + n + (n == 1 ? " captura…" : " capturas…"))) {
         Acciones.guardarDeshacer(pc, antes, null);
      } else {
         actualizar(pc);
      }
   }

   /**
    * Al abrir el PC (no en un cambio de tamaño de la ventana): solo cuenta lo nuevo para el botón Capturas.
    * NO coloca nada: toda colocación empieza con un clic del jugador (colocarAhora) y se cancela con ESC.
    */
   static void alAbrir(PCGUI gui) {
      if (gui == ultimaPantalla) {
         return; // AFTER_INIT de un resize: misma pantalla
      }
      ultimaPantalla = gui;
      ClientPC pc = gui.getPc();
      try {
         pendientes(pc, true); // crea la línea base si no la había; no mueve nada
         avisados.remove(pc.getUuid());
      } catch (Throwable t) {
         System.err.println("[Lobos] No se pudo contar lo nuevo: " + t);
      }
   }
}
