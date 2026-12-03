package com.lobosnocturnos.chat;

import com.lobosnocturnos.reglas.Listas;
import com.lobosnocturnos.reglas.Reglas;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Peticiones de /tpa entrantes y la tuya saliente. Desde 6.0.4 es una fachada de las listas del motor de reglas con
 * legado «tp.entrantes» y «tp.saliente» (17-reglas-remotas.md §4.3): las abren y cierran las reglas del documento y su
 * vida sale de él (30 s, medido en los logs). La usan el puente (chat.tp, chat.estado) y el HUD.
 */
public final class SolicitudesTp {
   public static final long VIDA = 30000L;
   private static volatile Runnable alCambiar;
   private static volatile java.util.function.BiConsumer<String, String> alResponder;

   private SolicitudesTp() {
   }

   private static Listas l() {
      return Reglas.listas();
   }

   private static String entrantes() {
      return l().porLegado(Listas.TP_ENTRANTES);
   }

   private static String saliente() {
      return l().porLegado(Listas.TP_SALIENTE);
   }

   /** true si la lista que cambia es una de las del TP (el puente emite «tp»). */
   public static boolean esDeTp(String lista) {
      return lista != null && (lista.equals(entrantes()) || lista.equals(saliente()));
   }

   /** Aviso al entrar, quitar o caducar una petición (el puente emite «tp»). */
   public static void alCambiar(Runnable r) {
      alCambiar = r;
   }

   /** Quien se entera de las respuestas (pruebas de 6.0.3; las reglas emiten tpRespuesta con su legado). */
   public static void alResponder(java.util.function.BiConsumer<String, String> r) {
      alResponder = r;
   }

   /** Lo llama la salida del motor cuando cambia una lista del TP. */
   public static void cambio() {
      Runnable r = alCambiar;
      if (r != null) {
         try {
            r.run();
         } catch (Throwable e) {
            System.err.println("[Lobos] Aviso de TP: " + e);
         }
      }
   }

   /** nick puede ser null (p. ej. «sin-solicitudes»). */
   public static void respuesta(String nick, String estado) {
      java.util.function.BiConsumer<String, String> r = alResponder;
      if (r != null) {
         try {
            r.accept(nick, estado);
         } catch (Throwable e) {
            System.err.println("[Lobos] Respuesta de TP: " + e);
         }
      }
   }

   /** «Solicitud enviada a X». */
   public static void enviada(String nick) {
      l().abrir(saliente(), nick, Map.of("nick", nick), null, "fachada", null);
   }

   /** Tu petición se cierra: devuelve a quién iba, o null. */
   public static String cerrarSaliente() {
      return l().cerrar(saliente(), "*");
   }

   /** A quién va tu petición viva, o null. */
   public static String salienteViva() {
      Listas.Item x = l().masReciente(saliente());
      return x == null ? null : x.clave;
   }

   /** ms que le quedan a tu petición (0 si no hay). */
   public static long salienteRestante() {
      Listas.Item x = l().masReciente(saliente());
      return x == null ? 0L : x.restante(System.currentTimeMillis());
   }

   /** «Solicitud de teletransporte aceptada» sin nick: si solo había una petición viva, es esa. */
   public static void aceptadaSuelta() {
      l().cerrar(entrantes(), "@unica");
   }

   /** «No hay solicitudes válidas»: lo que se creía vivo ya no lo está. */
   public static void vaciar() {
      l().cerrar(entrantes(), "*");
   }

   /** La petición viva más reciente, o null. */
   public static String masReciente() {
      Listas.Item x = l().masReciente(entrantes());
      return x == null ? null : x.clave;
   }

   public static void anadir(String jugador) {
      if (jugador == null || jugador.isBlank()) {
         return;
      }
      l().abrir(entrantes(), jugador, Map.of("nick", jugador), null, "fachada", null);
   }

   public static void quitar(String jugador) {
      if (jugador != null) {
         l().cerrar(entrantes(), jugador);
      }
   }

   /** true si ese jugador tiene una petición viva (sin mirar mayúsculas). */
   public static boolean viva(String jugador) {
      return l().viva(entrantes(), jugador);
   }

   /** Peticiones vivas, de la que menos tiempo le queda a la que más. */
   public static List<Peticion> activas() {
      long ahora = System.currentTimeMillis();
      List<Peticion> r = new ArrayList<>();
      for (Listas.Item x : l().activas(entrantes())) {
         r.add(new Peticion(x.clave, x.restante(ahora)));
      }
      return r;
   }

   public static int cuenta() {
      return l().cuenta(entrantes());
   }

   public static final class Peticion {
      public final String jugador;
      public final long restanteMs;

      Peticion(String jugador, long restanteMs) {
         this.jugador = jugador;
         this.restanteMs = restanteMs;
      }
   }
}
