package com.lobosnocturnos.chat;
import com.lobosnocturnos.nucleo.Preferencias;
import com.lobosnocturnos.nucleo.Canal;
import com.lobosnocturnos.nucleo.Tonos;

/**
 * Aviso de lo que llega por los canales (susurros, clan chat y TP del servidor; el chat privado del clan lo pasa la
 * web con la op «aviso»): suena y, con la app cerrada, sale en pantalla (AvisosHud, 6.0.3). Si el jugador está viendo
 * ese canal en la web, se da por leído y ni suena ni avisa.
 */
public final class Avisador {
   private Avisador() {
   }

   /** Llega un mensaje. Si estás viendo ese canal, se da por leído; si no, suena y se apunta para el aviso en pantalla. */
   public static void entra(Canal c, String quien, String texto) {
      if (viendo(c, quien)) {
         if (c == Canal.CLAN) {
            AvisosHud.leidoClan();
         } else if (c == Canal.SUSURRO) {
            Bandeja.get().limpiarConversacion(quien); // 6.1.0: solo esa conversación, no todas las de susurros
         } else {
            Bandeja.get().limpiar(c);
         }
         return;
      }
      if (Preferencias.sonido(c)) {
         Tonos.sonar(Preferencias.tono(c), Preferencias.volumen(c));
      }
      AvisosHud.entra(c, quien, texto);
   }

   /** Quién puede estar enseñando un canal: la app web (lo pone el puente). */
   public interface Visor {
      /** En Susurros solo cuenta la conversacion abierta: si te escribe otro, suena y se marca. */
      boolean viendo(Canal c, String quien);
   }

   private static final java.util.List<Visor> VISORES = new java.util.concurrent.CopyOnWriteArrayList<>();

   public static void ponerVisor(Visor v) {
      VISORES.add(v);
   }

   /** true si el jugador esta viendo ahora ese canal (y, en susurros, esa conversacion). */
   public static boolean viendo(Canal c, String quien) {
      for (Visor v : VISORES) {
         try {
            if (v.viendo(c, quien)) {
               return true;
            }
         } catch (Throwable ignorado) {
            // un visor roto no puede tirar el aviso
         }
      }
      return false;
   }
}
