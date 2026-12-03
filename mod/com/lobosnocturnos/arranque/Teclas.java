package com.lobosnocturnos.arranque;

import com.lobosnocturnos.chat.AvisosHud;
import com.lobosnocturnos.chat.Bandeja;
import com.lobosnocturnos.chat.LectorChat;
import com.lobosnocturnos.reglas.Reglas;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.class_304;
import net.minecraft.class_310;
import net.minecraft.class_3675;
import org.lwjgl.glfw.GLFW;

/**
 * Las teclas del mod (se cambian en Controles): abrir la app, abrir la wiki y, desde 6.0.3, las rápidas de los avisos
 * en pantalla (responder al último susurro y, desde 6.0.4, «Aceptar aviso» / «Rechazar aviso» sobre el aviso vivo más
 * reciente), estas sin tecla de serie: Y, N, F6 y F7 ya las usan Diorama, Simple Voice Chat y Cobblemon Raid Dens.
 */
final class Teclas {
   static final String CATEGORIA = "key.categories.lobosnocturnos";
   private static class_304 abrir;
   private static class_304 wiki;
   private static class_304 responder;
   private static class_304 aceptarTp;
   private static class_304 rechazarTp;

   private Teclas() {
   }

   static void registrar() {
      abrir = KeyBindingHelper.registerKeyBinding(new class_304(
         "key.lobosnocturnos.abrir", class_3675.class_307.field_1668, GLFW.GLFW_KEY_Z, CATEGORIA)); // H chocaba con Simple Voice Chat
      wiki = KeyBindingHelper.registerKeyBinding(new class_304(
         "key.lobosnocturnos.wiki", class_3675.class_307.field_1668, GLFW.GLFW_KEY_HOME, CATEGORIA));
      responder = KeyBindingHelper.registerKeyBinding(new class_304(
         "key.lobosnocturnos.responder", class_3675.class_307.field_1668, GLFW.GLFW_KEY_UNKNOWN, CATEGORIA));
      aceptarTp = KeyBindingHelper.registerKeyBinding(new class_304(
         "key.lobosnocturnos.aceptartp", class_3675.class_307.field_1668, GLFW.GLFW_KEY_UNKNOWN, CATEGORIA));
      rechazarTp = KeyBindingHelper.registerKeyBinding(new class_304(
         "key.lobosnocturnos.rechazartp", class_3675.class_307.field_1668, GLFW.GLFW_KEY_UNKNOWN, CATEGORIA));
      AvisosHud.teclas(() -> aceptarTp.method_1415() ? null : aceptarTp.method_16007().getString(),
         () -> rechazarTp.method_1415() ? null : rechazarTp.method_16007().getString());
   }

   /** La tecla de abrir (PantallaApp cierra con ella). */
   static class_304 abrir() {
      return abrir;
   }

   private static int cuenta;

   /** Nombre de cada tecla tal como está asignada, para la web («Pulsa Z»): se refresca cada 2 s. */
   private static void nombres() {
      com.google.gson.JsonObject t = new com.google.gson.JsonObject();
      t.addProperty("abrir", abrir.method_16007().getString());
      t.addProperty("wiki", wiki.method_16007().getString());
      for (Object[] k : new Object[][]{{"responder", responder}, {"aceptarTp", aceptarTp}, {"rechazarTp", rechazarTp}}) {
         class_304 b = (class_304) k[1];
         if (!b.method_1415()) { // sin asignar no se dice
            t.addProperty((String) k[0], b.method_16007().getString());
         }
      }
      com.lobosnocturnos.puente.Ops.teclas(t);
   }

   static void tick(class_310 mc) {
      if (cuenta++ % 40 == 0) {
         nombres();
      }
      while (abrir.method_1436()) {
         Entradas.abrir(Entradas.Destino.APP, null);
      }
      if (!com.lobosnocturnos.nucleo.Privacidad.aceptada()) {
         return; // sin la política aceptada solo vale la tecla de abrir (que enseña la pantalla de privacidad)
      }
      while (wiki.method_1436()) {
         if (mc.field_1755 == null) {
            Entradas.abrir(Entradas.Destino.WIKI, null);
         }
      }
      while (responder.method_1436()) {
         if (mc.field_1755 == null) {
            String n = LectorChat.ultimoEntrante();
            if (n == null && !Bandeja.get().conversaciones().isEmpty()) {
               n = Bandeja.get().conversaciones().get(0);
            }
            Entradas.abrir(Entradas.Destino.APP, n == null ? "chat/susurros" : "chat/susurros/" + n.toLowerCase(java.util.Locale.ROOT));
         }
      }
      while (aceptarTp.method_1436()) {
         rapida(mc, "si");
      }
      while (rechazarTp.method_1436()) {
         rapida(mc, "no");
      }
   }

   /**
    * 6.0.4: «Aceptar aviso» / «Rechazar aviso» (los ids de las teclas de TP de 6.0.3, así cada uno conserva la suya): el botón con
    * esa tecla del aviso vivo más reciente, sea un TP o una raid. La pulsación es el gesto del jugador.
    */
   private static void rapida(class_310 mc, String cual) {
      if (mc.field_1755 != null || mc.field_1724 == null || Reglas.conTecla(cual) == null) {
         return; // con una pantalla abierta, fuera del mundo o sin aviso con esa tecla: nada (ni «Nada pendiente»)
      }
      Reglas.tecla(cual);
   }
}
