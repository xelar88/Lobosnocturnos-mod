package com.lobosnocturnos.nucleo;

import java.text.Normalizer;
import java.util.Locale;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_746;

/**
 * AFK: la pastilla manda el comando de AFK del servidor (configurable, "afk" por defecto) y enseña si estás
 * AFK (lo lee de los mensajes del servidor) y cuánto llevas sin moverte. No hace nada para evitar el kick.
 */
public final class Afk {
   private static boolean afk;
   private static long ultimaActividad = System.currentTimeMillis();
   private static double lx, ly, lz;
   private static float lyaw, lpitch;

   private Afk() {
   }

   public static void arrancar() {
      ClientTickEvents.END_CLIENT_TICK.register(Afk::tick);
      ClientReceiveMessageEvents.GAME.register((mensaje, overlay) -> {
         if (mensaje != null) {
            leer(mensaje.getString());
         }
      });
      ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> reiniciar());
      ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> reiniciar());
   }

   private static void reiniciar() {
      afk = false;
      ultimaActividad = System.currentTimeMillis();
   }

   /** true si el servidor dijo que estás AFK (o se acaba de pedir). */
   public static boolean activo() {
      return afk;
   }

   public static long segundosQuieto() {
      return (System.currentTimeMillis() - ultimaActividad) / 1000L;
   }

   public static void alternar() {
      class_310 mc = class_310.method_1551();
      if (mc.field_1724 == null || mc.field_1724.field_3944 == null) {
         return;
      }
      String cmd = Preferencias.comandoAfk().trim();
      if (cmd.startsWith("/")) {
         cmd = cmd.substring(1);
      }
      if (!cmd.isEmpty()) {
         mc.field_1724.field_3944.method_45730(cmd);
         afk = !afk; // el mensaje del servidor lo confirma o lo corrige
      }
   }

   private static void tick(class_310 mc) {
      class_746 p = mc.field_1724;
      if (p == null) {
         return;
      }
      if (Math.abs(p.method_23317() - lx) > 0.01 || Math.abs(p.method_23318() - ly) > 0.01 || Math.abs(p.method_23321() - lz) > 0.01
         || Math.abs(p.method_36454() - lyaw) > 0.5F || Math.abs(p.method_36455() - lpitch) > 0.5F) {
         ultimaActividad = System.currentTimeMillis();
         lx = p.method_23317();
         ly = p.method_23318();
         lz = p.method_23321();
         lyaw = p.method_36454();
         lpitch = p.method_36455();
      }
   }

   private static void leer(String texto) {
      String t = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
      if (!t.contains("afk") || t.length() > 160) {
         return;
      }
      if (t.contains("ya no") || t.contains("no estas") || t.contains("vuelto") || t.contains("de vuelta") || t.contains("regres")
         || t.contains("no longer") || t.contains("is back") || t.contains("are back") || t.contains("desactiv")) {
         afk = false;
      } else if (t.contains("estas") || t.contains("ahora") || t.contains("you are") || t.contains("now") || t.contains("activ")) {
         afk = true;
      }
   }

   private static String tiempo(long s) {
      return s >= 3600 ? (s / 3600) + "h" + String.format(Locale.ROOT, "%02d", (s / 60) % 60)
         : (s / 60) + ":" + String.format(Locale.ROOT, "%02d", s % 60);
   }

   /** Ancho de la pastilla (para colocarla). */
   public static int ancho(class_327 f) {
      return 6 + 6 + 4 + f.method_1727("AFK 00:00") + 6;
   }

   /** Pinta la pastilla de AFK; quien llama pone la zona de clic que llama a alternar(). */
   public static void pastilla(class_332 ctx, class_327 f, int x, int y, int alto, boolean hover) {
      long s = segundosQuieto();
      int color = afk ? Estilo.ORO : s >= 120 ? 0xFFFFB347 : Estilo.VERDE;
      int w = ancho(f);
      Estilo.caja(ctx, x, y, x + w, y + alto, Estilo.mezcla(Paleta.BOTON, color, hover ? 0.44F : 0.25F), Estilo.alfa(color, hover ? 255 : 204));
      Estilo.relleno(ctx, x + 6, y + (alto - 6) / 2, x + 12, y + (alto - 6) / 2 + 6, 3, color);
      String t = afk ? "AFK " + tiempo(s) : s >= 60 ? "Quieto " + tiempo(s) : "Activo";
      ctx.method_51433(f, f.method_27523(t, w - 20), x + 16, y + (alto - 8) / 2 + 1, Paleta.TITULO, false);
   }

   public static String ayuda() {
      return (afk ? "Estás AFK. Pulsa para volver" : "Pulsa para ponerte AFK") + " (manda /" + Preferencias.comandoAfk().replaceFirst("^/", "")
         + "). El tiempo es lo que llevas sin moverte.";
   }
}
