package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;

/**
 * Registro de todo lo que hace la extensión (clics, planes de crianza, movimientos, nombres de caja) en
 * config/lobosnocturnos_criadores/registro/AAAA-MM-DD.log. Solo local, se guardan 14 días.
 */
final class Registro {
   private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
   private static boolean limpiado;

   private Registro() {
   }

   static Path carpeta() {
      return Exportar.carpeta().resolve("registro");
   }

   static void log(String texto) {
      String linea = LocalTime.now().format(HORA) + "  " + texto + System.lineSeparator();
      Path f = carpeta().resolve(LocalDate.now() + ".log");
      Exportar.enHilo(() -> {
         try {
            Files.createDirectories(f.getParent());
            if (!limpiado) {
               limpiado = true;
               LocalDate tope = LocalDate.now().minusDays(14);
               try (var l = Files.list(f.getParent())) {
                  for (Path p : (Iterable<Path>) l::iterator) {
                     String n = p.getFileName().toString();
                     if (n.endsWith(".log") && n.length() == 14 && n.substring(0, 10).compareTo(tope.toString()) < 0) {
                        Files.deleteIfExists(p);
                     }
                  }
               }
            }
            Files.writeString(f, linea, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
         } catch (Exception e) {
            System.err.println("[Lobos] No se pudo escribir el registro: " + e);
         }
      });
   }

   /** "Arcanine#59 H 3x31[PS,Ata,Vel] grupo:campo (c4 h12) ab12cd34". */
   static String poke(Pokemon p) {
      if (p == null) {
         return "(vacío)";
      }
      try {
         StringBuilder sb = new StringBuilder();
         sb.append(p.getSpecies().getName()).append('#').append(Criterio.dex(p));
         String forma = p.getForm() == null ? "" : p.getForm().getName();
         if (!forma.isEmpty() && !forma.equalsIgnoreCase("normal")) {
            sb.append('(').append(forma).append(')');
         }
         sb.append(' ').append(p.getGender() == null ? "?" : p.getGender().name().charAt(0));
         if (p.getShiny()) {
            sb.append(" shiny");
         }
         sb.append(' ').append(Criterio.perfectos(p)).append("x31[").append(Herencia.stats(Criterio.mascara31(p))).append(']');
         sb.append(" grupo:").append(Crianza.principal(p));
         Mapa.TipoEspecial t = Mapa.tipoEspecial(p);
         if (t != null) {
            sb.append(" especial:").append(t);
         }
         sb.append(' ').append(p.getUuid().toString(), 0, 8);
         return sb.toString();
      } catch (Throwable e) {
         return String.valueOf(p.getUuid());
      }
   }

   /** Pokémon con su posición actual en el PC. */
   static String poke(ClientPC pc, Map<Integer, UUID[]> foto, UUID u) {
      Pokemon p = null;
      try {
         p = pc.findByUUID(u);
      } catch (Throwable ignored) {
      }
      int[] pos = Plan.buscar(foto, u);
      return poke(p) + (pos == null ? " (fuera del PC)" : " (c" + (pos[0] + 1) + " h" + (pos[1] + 1) + ")");
   }
}
