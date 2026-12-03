package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.api.moves.BenchedMove;
import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.IVs;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Vuelca el contenido del PC a config/lobosnocturnos_criadores/pc.json (y las especies que faltan en la Dex
 * viva a faltan.txt) cada vez que se abre o cierra el PC y al terminar una ordenación. Solo lectura
 * local: no se envía a ningún sitio.
 */
final class Exportar {
   /** Un único hilo de escritura: los volcados salen en orden y nunca se pisan. */
   private static final ExecutorService HILO = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "Lobos-Cria-export");
      t.setDaemon(true);
      return t;
   });

   private Exportar() {
   }

   static Path carpeta() {
      return FabricLoader.getInstance().getConfigDir().resolve("lobosnocturnos_criadores");
   }

   /** Escribe a un .tmp y lo mueve encima: un cierre a medias nunca deja el archivo corrupto. */
   static void escribir(Path destino, String contenido) throws IOException {
      Files.createDirectories(destino.getParent());
      Path tmp = destino.resolveSibling(destino.getFileName() + ".tmp");
      Files.writeString(tmp, contenido);
      try {
         Files.move(tmp, destino, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
         Files.move(tmp, destino, StandardCopyOption.REPLACE_EXISTING);
      }
   }

   /** Tarea en el hilo de escritura (el registro va por aquí para no mezclar líneas). */
   static void enHilo(Runnable r) {
      HILO.execute(r);
   }

   /** Escritura en segundo plano (en el hilo único). */
   static void enSegundoPlano(Path destino, String contenido) {
      HILO.execute(() -> {
         try {
            escribir(destino, contenido);
         } catch (Exception e) {
            System.err.println("[Lobos] No se pudo escribir " + destino.getFileName() + ": " + e);
         }
      });
   }

   static void pc(ClientPC pc, String motivo) {
      try {
         Map<String, Object> raiz = new LinkedHashMap<>();
         raiz.put("fecha", LocalDateTime.now().withNano(0).toString());
         raiz.put("motivo", motivo);
         List<ClientBox> cajas = pc.getBoxes();
         raiz.put("cajas", cajas.size());
         List<Map<String, Object>> lista = new ArrayList<>();
         int total = 0;
         for (int c = 0; c < cajas.size(); c++) {
            ClientBox caja = cajas.get(c);
            Map<String, Object> mc = new LinkedHashMap<>();
            mc.put("caja", c + 1);
            String nombre = null;
            try {
               nombre = caja.getName() == null ? null : caja.getName().getString();
            } catch (Throwable ignored) {
            }
            mc.put("nombre", nombre);
            List<Map<String, Object>> huecos = new ArrayList<>();
            List<Pokemon> slots = caja.getSlots();
            for (int h = 0; h < slots.size(); h++) {
               Pokemon p = slots.get(h);
               if (p != null) {
                  huecos.add(ficha(p, h + 1));
                  total++;
               }
            }
            mc.put("pokemon", huecos);
            lista.add(mc);
         }
         raiz.put("total", total);
         raiz.put("contenido", lista);
         // el JSON (cientos de KB con el PC lleno) se escribe en el hilo de escritura, no en el de render:
         // raiz solo lleva copias (textos, numeros, listas nuevas), nada vivo del PC
         Path destino = carpeta().resolve("pc.json");
         HILO.execute(() -> {
            try {
               String texto = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(raiz);
               escribir(destino, texto);
            } catch (Throwable e) {
               System.err.println("[Lobos] No se pudo escribir pc.json: " + e);
            }
         });
      } catch (Throwable e) {
         System.err.println("[Lobos] Error preparando la exportación: " + e);
      }
      try {
         enSegundoPlano(carpeta().resolve("faltan.txt"), faltan(pc));
      } catch (Throwable e) {
         System.err.println("[Lobos] Error preparando faltan.txt: " + e);
      }
   }

   /** Especies de la Dex viva (1-721 sin legendarios) cuyo hueco fijo está vacío, con su caja y hueco. */
   private static String faltan(ClientPC pc) {
      StringBuilder sb = new StringBuilder();
      sb.append("Especies que faltan en la Dex viva (").append(LocalDateTime.now().withNano(0)).append(")%n".formatted());
      Mapa.Resultado r = Guia.resultado(pc);
      if (r == null) {
         return sb.append("El PC no tiene cajas suficientes para el mapa.%n".formatted()).toString();
      }
      Mapa.Disposicion d = r.disp();
      int tam = r.objetivo().get(d.dex0()).length;
      List<String> nombres = r.nombres();
      int n = 0;
      for (int idx = 0; idx < Mapa.HUECOS_FIJOS; idx++) {
         int dex = Mapa.dexDeIndice(idx);
         if (r.dexFija()) {
            int caja = d.dex0() + idx / tam;
            int hueco = idx % tam;
            UUID[] u = r.objetivo().get(caja);
            if (u != null && hueco < u.length && u[hueco] == null) {
               sb.append(String.format("#%03d %s - caja %d (%s), hueco %d%n", dex, Guia.nombre(dex), caja + 1,
                  caja < nombres.size() ? nombres.get(caja) : "", hueco + 1));
               n++;
            }
         } else if (!r.tenidas().contains(dex)) {
            sb.append(String.format("#%03d %s%n", dex, Guia.nombre(dex)));
            n++;
         }
      }
      if (!r.dexFija()) {
         sb.append("(Dex compacta: la sección DEX no llega para los huecos fijos, sin caja ni hueco.)%n".formatted());
      }
      sb.append("Total: ").append(n).append(System.lineSeparator());
      return sb.toString();
   }

   private static Map<String, Object> ficha(Pokemon p, int hueco) {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("hueco", hueco);
      m.put("especie", Criterio.nombre(p));
      m.put("id", p.getSpecies().getName());
      m.put("dex", Criterio.dex(p));
      String forma = Criterio.forma(p);
      if (!forma.isEmpty() && !forma.equalsIgnoreCase("normal")) {
         m.put("forma", forma);
      }
      try {
         String mote = p.getNickname() == null ? null : p.getNickname().getString();
         if (mote != null && !mote.isBlank()) {
            m.put("mote", mote);
         }
      } catch (Throwable ignored) {
      }
      m.put("nivel", p.getLevel());
      m.put("shiny", p.getShiny());
      m.put("genero", String.valueOf(p.getGender()));
      try {
         m.put("naturaleza", p.getNature().getName().method_12832());
      } catch (Throwable ignored) {
      }
      try {
         m.put("habilidad", p.getAbility().getName());
      } catch (Throwable ignored) {
      }
      try {
         m.put("tipo", p.getPrimaryType().getName() + (p.getSecondaryType() != null ? "/" + p.getSecondaryType().getName() : ""));
      } catch (Throwable ignored) {
      }
      IVs iv = p.getIvs();
      Map<String, Integer> ivs = new LinkedHashMap<>();
      ivs.put("hp", iv.getOrDefault(Stats.HP));
      ivs.put("atk", iv.getOrDefault(Stats.ATTACK));
      ivs.put("def", iv.getOrDefault(Stats.DEFENCE));
      ivs.put("spa", iv.getOrDefault(Stats.SPECIAL_ATTACK));
      ivs.put("spd", iv.getOrDefault(Stats.SPECIAL_DEFENCE));
      ivs.put("spe", iv.getOrDefault(Stats.SPEED));
      m.put("ivs", ivs);
      m.put("ivs_total", Criterio.ivs(p));
      m.put("ivs_31", Criterio.perfectos(p));
      try {
         m.put("habilidad_oculta", Crianza.oculta(p));
         m.put("grupos_huevo", Crianza.grupos(p));
         List<String> huevo = Crianza.huevoQueConoce(p);
         if (!huevo.isEmpty()) {
            m.put("movimientos_huevo", huevo);
         }
      } catch (Throwable ignored) {
      }
      List<String> movs = new ArrayList<>();
      try {
         for (Move mv : p.getMoveSet().getMoves()) {
            if (mv != null) {
               movs.add(mv.getName());
            }
         }
      } catch (Throwable ignored) {
      }
      m.put("movimientos", movs);
      List<String> banco = new ArrayList<>();
      try {
         for (BenchedMove b : p.getBenchedMoves()) {
            banco.add(b.getMoveTemplate().getName());
         }
      } catch (Throwable ignored) {
      }
      if (!banco.isEmpty()) {
         m.put("movimientos_banco", banco);
      }
      try {
         m.put("ball", p.getCaughtBall().getName().method_12832());
      } catch (Throwable ignored) {
      }
      m.put("legendario", p.isLegendary() || p.isMythical() || p.isUltraBeast());
      try {
         m.put("aspects", new java.util.TreeSet<>(p.getAspects()));
         java.util.Set<String> raros = Mapa.aspectosRaros(p);
         if (!raros.isEmpty()) {
            m.put("skin", raros);
         }
      } catch (Throwable ignored) {
      }
      m.put("uuid", p.getUuid().toString());
      return m;
   }
}
