package com.lobosnocturnos.chat;

import com.google.gson.JsonObject;
import com.lobosnocturnos.nucleo.Canal;
import com.lobosnocturnos.nucleo.Preferencias;
import com.lobosnocturnos.nucleo.PulsoWeb;
import com.lobosnocturnos.nucleo.Tonos;
import com.lobosnocturnos.puente.Eventos;
import com.lobosnocturnos.reglas.Documento;
import com.lobosnocturnos.reglas.Instancia;
import com.lobosnocturnos.reglas.Motor;
import com.lobosnocturnos.reglas.Reglas;
import com.lobosnocturnos.reglas.Salida;
import java.util.function.Consumer;
import net.minecraft.class_310;

/**
 * Lo que los efectos de las reglas hacen en el juego (6.0.4): guardar en la Bandeja, avisar en el HUD con su sonido,
 * emitir a la web y mandar comandos. Las cuatro categorías de siempre (susurros, clan, alianza, tp) siguen usando sus
 * ajustes y el «estoy viendo ese canal» de 6.0.3.
 */
public final class SalidaJuego implements Salida {
   public static final SalidaJuego I = new SalidaJuego();
   private static volatile Consumer<String> abridor = r -> {
   };

   private SalidaJuego() {
   }

   /** Quién abre el receptor en una ruta (lo pone el arranque). */
   public static void abridor(Consumer<String> a) {
      abridor = a == null ? r -> {
      } : a;
   }

   @Override
   public String yo() {
      return LectorChat.miNombre();
   }

   @Override
   public String servidor() {
      class_310 mc = class_310.method_1551();
      if (mc == null || mc.field_1724 == null) {
         return null;
      }
      if (Presencia.enDiosesmon()) {
         return "diosesmon";
      }
      return mc.method_1496() ? "local" : "otro";
   }

   @Override
   public void guardar(String canal, String con, String texto, boolean propio, String rango, String clan) {
      if ("susurros".equals(canal)) {
         Bandeja.get().anotarSusurro(con, texto, propio);
      } else if ("alianza".equals(canal)) {
         Bandeja.get().anotarAlianza(con, texto, propio, rango == null || rango.isEmpty() ? null : rango, clan == null ? "" : clan);
      }
   }

   private static boolean sinPantalla() {
      class_310 mc = class_310.method_1551();
      return mc != null && mc.field_1755 == null && !mc.field_1690.field_1842;
   }

   @Override
   public boolean aviso(Instancia i) {
      if ("corto".equals(i.estilo)) {
         AvisosHud.regla(i);
         return Preferencias.avisoPremios() && sinPantalla();
      }
      Canal c = Preferencias.canalDe(i.cat);
      if (c != null && Avisador.viendo(c, i.cara)) {
         // lo está viendo en la web: leído, sin sonido ni aviso (como en 6.0.3)
         if (c == Canal.CLAN) {
            AvisosHud.leidoClan();
         } else if (c == Canal.SUSURRO) {
            Bandeja.get().limpiarConversacion(i.cara); // 6.1.0: solo esa conversación, no todas las de susurros
         } else {
            Bandeja.get().limpiar(c);
         }
         return false;
      }
      Documento.Categoria dc = Reglas.categorias().get(i.cat);
      boolean son = c != null ? Preferencias.sonido(c) : Preferencias.sonido(i.cat, dc != null && dc.sonido != null);
      if (son) {
         Tonos.sonar(tono(c, i.sonido), Preferencias.volumen(i.cat));
      }
      AvisosHud.regla(i);
      return Preferencias.avisoPanel(i.cat, AvisosHud.panelDeSerie(i.cat)) && sinPantalla();
   }

   /** Tono de un aviso: el elegido para el canal si es de los de siempre; si no, el del sonido que dice el documento. */
   private static int tono(Canal c, String sonido) {
      if (c != null) {
         return Preferencias.tono(c);
      }
      if (sonido == null) {
         return Preferencias.tono(Canal.TP);
      }
      return switch (sonido) {
         case "susurro" -> Preferencias.tono(Canal.SUSURRO);
         case "alianza" -> Preferencias.tono(Canal.ALIANZA);
         case "clan" -> Preferencias.tono(Canal.CLAN);
         case "puntos" -> Preferencias.tonoPuntos();
         default -> Preferencias.tono(Canal.TP); // "tp" y los minecraft:… (sin registro en 6.0.4)
      };
   }

   @Override
   public void evento(String tipo, JsonObject datos) {
      Eventos.emitir(tipo, datos);
   }

   @Override
   public void evento(String tipo, JsonObject datos, boolean soloChat) {
      Eventos.emitir(tipo, datos, soloChat);
   }

   @Override
   public boolean enviar(String comando) {
      return Envio.comando(comando);
   }

   @Override
   public void abrir(String ruta) {
      if (ruta != null && ruta.startsWith("#/")) {
         abridor.accept(ruta.substring(2));
      }
   }

   @Override
   public void leido(String cat) {
      AvisosHud.leido(cat);
   }

   @Override
   public boolean ocultarCat(String cat) {
      return Preferencias.ocultar(cat);
   }

   @Override
   public boolean pintaWeb(String cat) {
      return PulsoWeb.pinta(cat);
   }

   @Override
   public void corto(String cat, String titulo, String texto, boolean error) {
      Documento.Categoria dc = cat == null ? null : Reglas.categorias().get(cat);
      int color = 0;
      if (!error && dc != null && dc.color != null) {
         try {
            color = 0xFF000000 | Integer.parseInt(dc.color.substring(1), 16);
         } catch (RuntimeException ignorado) {
            color = 0;
         }
      }
      if (color == 0) {
         AvisosHud.rapido(error ? AvisosHud.Clase.ERROR : AvisosHud.Clase.TP, titulo, null, texto);
      } else {
         AvisosHud.rapido(AvisosHud.Clase.TP, color, titulo, null, texto);
      }
   }

   @Override
   public void lista(String lista) {
      Eventos.emitir("lista", Reglas.listaJson(lista));
      if (SolicitudesTp.esDeTp(lista)) {
         SolicitudesTp.cambio(); // el evento «tp» de 6.0.3
      }
   }

   @Override
   public void documento(Motor m, String origen) {
      JsonObject d = new JsonObject();
      d.addProperty("version", m.version);
      d.addProperty("origen", origen);
      Eventos.emitir("reglas", d);
   }
}
