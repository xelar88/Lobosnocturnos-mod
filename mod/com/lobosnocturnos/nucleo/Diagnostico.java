package com.lobosnocturnos.nucleo;

import java.util.ArrayList;
import java.util.List;

/**
 * Autodiagnóstico: ¿se aplicaron los dos ganchos de combate (puntos del clan)? ¿está el PC de Cobblemon
 * que espera el PC del clan? Se comprueba al entrar a un mundo, sin cargar nada que no exista, y se
 * enseña en Ajustes › General y en el log.
 */
public final class Diagnostico {
   private record Prueba(String nombre, String clase, String metodo) {
   }

   private static final Prueba[] PRUEBAS = {
      new Prueba("Gancho de Pokémon debilitado", "com.cobblemon.mod.common.client.net.battle.BattleFaintHandler", "alDebilitar"),
      new Prueba("Gancho de victoria en combate", "com.cobblemon.mod.common.client.net.battle.BattleMessageHandler", "alMensaje"),
      new Prueba("PC de Cobblemon", "com.cobblemon.mod.common.client.gui.pc.PCGUI", null)};

   private static volatile List<String> lineas = List.of("Sin comprobar todavía: entra a un mundo.");
   private static boolean hecho;

   private Diagnostico() {
   }

   /**
    * Informe de fallo para la beta (2-dic-2026): versiones, pantalla, diagnóstico y los últimos errores del mod sacados
    * del log del juego. Solo líneas del mod (nada del chat del servidor); el jugador lo copia y lo pega a quien lo lleva.
    */
   public static String informe() {
      StringBuilder sb = new StringBuilder();
      sb.append("Informe de Lobos Nocturnos ").append(com.lobosnocturnos.chat.Presencia.version()).append('\n');
      try {
         net.fabricmc.loader.api.FabricLoader fl = net.fabricmc.loader.api.FabricLoader.getInstance();
         for (String id : new String[]{"minecraft", "cobblemon", "fabricloader", "lobosnocturnos_util", "lobosnocturnos_museo"}) {
            fl.getModContainer(id).ifPresent(m -> sb.append(id).append(' ').append(m.getMetadata().getVersion().getFriendlyString()).append('\n'));
         }
         net.minecraft.class_310 mc = net.minecraft.class_310.method_1551();
         net.minecraft.class_1041 w = mc.method_22683();
         sb.append("Ventana ").append(w.method_4489()).append('x').append(w.method_4506()).append(" · escala ").append(w.method_4495())
            .append(" · ").append(System.getProperty("os.name")).append(" · Java ").append(System.getProperty("java.version")).append('\n');
      } catch (Throwable ignored) {
      }
      for (String l : lineas()) {
         sb.append("- ").append(l).append('\n');
      }
      sb.append("Errores recientes del mod:\n");
      List<String> errores = erroresDelLog();
      if (errores.isEmpty()) {
         sb.append("(ninguno)\n");
      }
      for (String l : errores) {
         sb.append(l).append('\n');
      }
      return sb.toString();
   }

   /** Últimos errores del mod en logs/latest.log, sin repetir (con cuántas veces salieron). */
   private static List<String> erroresDelLog() {
      java.util.LinkedHashMap<String, Integer> vistos = new java.util.LinkedHashMap<>();
      try {
         java.nio.file.Path p = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("logs").resolve("latest.log");
         if (!java.nio.file.Files.exists(p)) {
            return List.of();
         }
         List<String> todas = java.nio.file.Files.readAllLines(p, java.nio.charset.StandardCharsets.UTF_8);
         int desde = Math.max(0, todas.size() - 20000);
         String cabecera = null;
         for (int i = desde; i < todas.size(); i++) {
            String l = todas.get(i);
            String sin = l.replaceFirst("^\\[[0-9:]+\\] ", "");
            boolean esCabecera = sin.contains("Exception") || sin.contains("Error:") || sin.contains("Error ");
            if (esCabecera && !sin.contains("\tat ")) {
               cabecera = sin;
            }
            String clave = null;
            if (sin.contains("at knot//com.lobosnocturnos") && cabecera != null) {
               clave = cabecera + "  <- " + sin.trim().replace("[Render thread/INFO]: [STDERR]: ", "");
               cabecera = null;
            } else if (sin.contains("[Lobos]") && (sin.contains("No se pudo") || sin.contains("rror") || sin.contains("desactivad") || sin.contains("fallo"))) {
               clave = sin;
            }
            if (clave != null) {
               clave = clave.length() > 300 ? clave.substring(0, 300) : clave;
               vistos.merge(clave, 1, Integer::sum);
            }
         }
      } catch (Throwable e) {
         return List.of("(no se pudo leer el log: " + e.getClass().getSimpleName() + ")");
      }
      List<String> l = new ArrayList<>();
      for (java.util.Map.Entry<String, Integer> e : vistos.entrySet()) {
         l.add((e.getValue() > 1 ? "x" + e.getValue() + " " : "") + e.getKey());
      }
      return l.size() > 25 ? l.subList(l.size() - 25, l.size()) : l;
   }

   /** Resultado de la última comprobación, una línea por prueba. */
   public static List<String> lineas() {
      List<String> l = new ArrayList<>(lineas);
      l.add(reglas());
      return l;
   }

   /** 6.0.4: versión y origen de las reglas del chat, cuántas valen y cuántas se descartaron o apagaron. */
   private static String reglas() {
      com.lobosnocturnos.reglas.Motor m = com.lobosnocturnos.reglas.Reglas.motor();
      if (m == null) {
         return "Reglas del chat: ninguna (el chat no se lee)";
      }
      long apagadas = m.reglas.stream().filter(com.lobosnocturnos.reglas.Motor.Compilada::apagada).count();
      return "Reglas del chat: v" + m.version + " (" + com.lobosnocturnos.reglas.Reglas.origen() + "), " + m.reglas.size()
         + " cargadas, " + m.descartadas.size() + " descartadas" + (apagadas > 0 ? ", " + apagadas + " apagadas por lentas" : "");
   }

   /** Se hace una vez por sesión de juego (al entrar al primer mundo). */
   public static void comprobar() {
      if (hecho) {
         return;
      }
      hecho = true;
      List<String> l = new ArrayList<>();
      ClassLoader cl = Diagnostico.class.getClassLoader();
      for (Prueba p : PRUEBAS) {
         String r;
         try {
            Class<?> c = Class.forName(p.clase(), false, cl);
            if (p.metodo() == null) {
               r = "bien";
            } else {
               boolean esta = false;
               for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                  if (m.getName().contains(p.metodo())) {
                     esta = true;
                     break;
                  }
               }
               r = esta ? "aplicado" : "NO aplicado (el ranking no sumará eso)";
            }
         } catch (Throwable t) {
            r = "no está (" + t.getClass().getSimpleName() + ")";
         }
         l.add(p.nombre() + ": " + r);
      }
      lineas = List.copyOf(l);
      System.out.println("[Lobos] Diagnóstico: " + String.join(" | ", l));
   }
}
