package com.lobosnocturnos.chat;

import com.lobosnocturnos.nucleo.Preferencias;
import com.lobosnocturnos.nucleo.Tonos;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.class_2561;
import net.minecraft.class_2583;
import net.minecraft.class_310;
import net.minecraft.class_5251;

/**
 * Avisos de premios en el juego (parte 08, tarea 14): la respuesta de /ping y de /kill trae "premios" con las
 * novedades del clan (misión cumplida, logro…) y aquí se enseñan con el prefijo fijo «Lobos Nocturnos» en el chat y
 * como aviso en pantalla (AvisosHud, 6.0.3; si está apagado, en la barra de acción): nunca en
 * combate, una cada vez y con al menos 60 s entre dos. Si se juntan varias, van en un solo aviso con la suma.
 * Los textos vienen del worker: se limpian y se recortan antes de pintarlos.
 */
public final class Premios {
   private static final long ENTRE_MS = 60_000L;
   private static final int COLA_MAX = 20;
   private static final ArrayDeque<Premio> COLA = new ArrayDeque<>();
   private static long ultimo;
   private static int cuenta;
   private static boolean sinCobblemon;

   /** Lo que manda el worker (Gson: los nombres de campo son las claves del JSON). */
   public static final class Premio {
      String texto;
      int monedas;
   }

   private Premios() {
   }

   /** Llegan premios (de cualquier hilo). */
   public static void llegan(List<Premio> l) {
      if (l == null || l.isEmpty()) {
         return;
      }
      synchronized (COLA) {
         for (Premio p : l) {
            if (p == null) {
               continue;
            }
            String t = p.texto == null ? "" : p.texto.replaceAll("[\\p{Cntrl}§\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]", "").trim();
            if (t.isEmpty() && p.monedas <= 0 || COLA.size() >= COLA_MAX) {
               continue;
            }
            Premio q = new Premio();
            q.texto = t.length() > 80 ? t.substring(0, 79) + "…" : t;
            q.monedas = Math.max(0, Math.min(p.monedas, 1_000_000));
            COLA.addLast(q);
         }
      }
   }

   /** Al salir del servidor: lo que quedaba en cola no sale en la próxima partida (ni en otro servidor). */
   public static void olvidar() {
      synchronized (COLA) {
         COLA.clear();
      }
   }

   /** Tick del cliente: enseña lo que haya en cola si no hay combate y ya pasó el minuto desde el último. */
   public static void tick(class_310 mc) {
      if (++cuenta % 20 != 0 || mc.field_1724 == null || System.currentTimeMillis() - ultimo < ENTRE_MS) {
         return;
      }
      if (enCombate(mc)) {
         return;
      }
      int n = 0, monedas = 0;
      String texto = null;
      synchronized (COLA) {
         if (COLA.isEmpty()) {
            return;
         }
         while (!COLA.isEmpty()) {
            Premio p = COLA.removeFirst();
            n++;
            monedas += p.monedas;
            texto = p.texto;
         }
      }
      ultimo = System.currentTimeMillis();
      String cuerpo = n == 1 && texto != null && texto.isEmpty() ? "+" + monedas + " LoboCoins" // solo monedas, sin texto
         : n == 1 ? texto + (monedas > 0 ? " · +" + monedas + " LoboCoins" : "")
         : n + " premios nuevos" + (monedas > 0 ? " · +" + monedas + " LoboCoins" : "");
      class_2561 msg = class_2561.method_43473()
         .method_10852(class_2561.method_43470("Lobos Nocturnos · ").method_10862(class_2583.field_24360
            .method_27703(class_5251.method_27717(0xB39DDB)).method_10982(true)))
         .method_10852(class_2561.method_43470(cuerpo).method_10862(class_2583.field_24360
            .method_27703(class_5251.method_27717(0xF2C14E))));
      mc.field_1724.method_7353(msg, false); // en el chat, para que se pueda leer con calma
      if (Preferencias.avisoPremios()) {
         AvisosHud.rapido(AvisosHud.Clase.PREMIO, n == 1 ? "Premio del clan" : "Premios del clan", null, cuerpo); // 6.0.3
      } else {
         mc.field_1724.method_7353(msg, true); // sin avisos en pantalla, en la barra de acción
      }
      if (Preferencias.sonidoPuntos()) {
         Tonos.sonar(Preferencias.tonoPuntos(), Preferencias.volumenPuntos());
      }
   }

   private static boolean enCombate(class_310 mc) {
      if (sinCobblemon) {
         return false;
      }
      try {
         return com.cobblemon.mod.common.client.CobblemonClient.INSTANCE.getBattle() != null;
      } catch (Throwable e) {
         sinCobblemon = true;
         return false;
      }
   }
}
