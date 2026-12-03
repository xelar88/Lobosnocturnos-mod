package com.lobosnocturnos.chat;

import com.lobosnocturnos.reglas.Reglas;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.class_310;

/**
 * Cada línea del chat del servidor. Desde 6.0.4 aquí solo queda limpiar (glifos, colores, espacios raros), quitar
 * duplicados y decidir si se oculta: lo que significa cada línea, qué se guarda, qué aviso sale y qué botones lleva lo
 * dicen las reglas del documento (reglas.Reglas, 17-reglas-remotas.md). Una línea nueva del servidor ya no pide jar.
 */
public final class LectorChat {
   // codigos de color y caracteres invisibles
   private static final Pattern HEX = Pattern.compile("(?i)\\u00a7x(?:\\u00a7[0-9a-f]){6}");
   // 6.1.0: solo §. El & con letra no es un código que llegue al cliente (el servidor lo traduce antes) y se comía
   // texto de los mensajes («R&D» → «R»)
   private static final Pattern COLOR = Pattern.compile("(?i)\u00a7[0-9a-fk-orz]");
   private static final Pattern ESPACIOS = Pattern.compile("\\s{2,}");
   // glifos de uso privado (iconos custom del servidor) y espacios unicode raros
   private static final Pattern PUA = Pattern.compile("[\\uE000-\\uF8FF]");
   // re-revisión: controles (U+0085 incluido) y separadores de línea → espacio; formato invisible (\p{Cf}) fuera
   private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Zl}\\p{Zp}]");
   private static final Pattern FORMATO = Pattern.compile("\\p{Cf}");
   private static final Pattern ESP_UNI = Pattern.compile("[\\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000]");

   // anti-duplicado (el servidor manda la misma linea por dos canales)
   private static final Map<String, Long> VISTAS = new LinkedHashMap<>();
   private static final long DEDUP = 250L; // solo caza la MISMA linea por dos rutas casi a la vez

   // recuerdo de si una linea se oculto, para que su copia repita la decision
   private static final Map<String, long[]> DECISION = new LinkedHashMap<>();

   private LectorChat() {
   }

   /** El último que te ha susurrado (tecla «Responder»), o null: lo apunta el efecto «recordar» de las reglas. */
   public static String ultimoEntrante() {
      return Reglas.recordado("responder");
   }

   /** true = ocultar la linea del chat de Minecraft. */
   public static boolean lee(String crudo) {
      return lee(crudo, null);
   }

   /** Igual, con el comando run_command que trae la línea (o null): lo usan los botones de las reglas. */
   public static boolean lee(String crudo, String clic) {
      return lee(crudo, clic, false, null, false);
   }

   /**
    * Igual. susurro (re-revisión, 3-dic-2026): el juego dice por el TIPO del mensaje (msg_command_incoming/outgoing) que
    * es un susurro; con = el otro jugador (o null), propio = lo mandaste tú. Así no depende del texto.
    */
   public static synchronized boolean lee(String crudo, String clic, boolean susurro, String con, boolean propio) {
      if (crudo == null) {
         return false;
      }
      String t = limpiar(crudo);
      if (t.isEmpty()) {
         return false;
      }
      if (duplicado(t)) {
         long[] prev = DECISION.get(t);
         return prev != null && System.currentTimeMillis() - prev[1] < 3000L && prev[0] == 1L;
      }
      boolean ocultar = Reglas.lee(t, clic, susurro ? com.lobosnocturnos.reglas.Susurro.porTipo(t, con, propio) : null);
      DECISION.put(t, new long[]{ocultar ? 1L : 0L, System.currentTimeMillis()});
      podar(DECISION, 60);
      return ocultar;
   }

   // ---------- utilidades ----------

   public static String limpiar(String s) {
      if (s == null) {
         return "";
      }
      String t = HEX.matcher(s).replaceAll("");
      t = COLOR.matcher(t).replaceAll("");
      t = t.replace("§", "").replace("​", "").replace("﻿", "")
           .replace("‌", "").replace("‍", "");
      // iconos de fuente privada del servidor (rango/canal), p.ej. U+E102 U+E104
      t = PUA.matcher(t).replaceAll("");
      t = FORMATO.matcher(CONTROL.matcher(t).replaceAll(" ")).replaceAll("");
      // cualquier espacio unicode (incl. no-break U+00A0) -> espacio normal
      t = ESP_UNI.matcher(t).replaceAll(" ");
      return ESPACIOS.matcher(t).replaceAll(" ").trim();
   }

   private static boolean duplicado(String t) {
      long ahora = System.currentTimeMillis();
      VISTAS.entrySet().removeIf(e -> ahora - e.getValue() > DEDUP);
      if (VISTAS.containsKey(t)) {
         return true;
      }
      VISTAS.put(t, ahora);
      podar(VISTAS, 60);
      return false;
   }

   private static void podar(Map<String, ?> m, int tope) {
      while (m.size() > tope) {
         m.remove(m.keySet().iterator().next());
      }
   }

   static String miNombre() {
      class_310 mc = class_310.method_1551();
      return mc != null && mc.method_1548() != null ? mc.method_1548().method_1676() : null;
   }
}
