package com.lobosnocturnos.puente;

import com.google.gson.JsonObject;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Function;

/**
 * Una operación del puente: nombre con ámbito, revisión, efecto, quién puede llamarla, grupo de límite, hilo
 * y manejador. El registro está en Ops y de él sale "capacidades".
 *
 * Efecto: L solo lee; R deja un recado o cambia estado del mod; S manda algo al servidor en nombre del jugador.
 * R y S solo desde el marco principal y con la app a la vista; S además con un gesto del jugador (clic o tecla)
 * en los últimos 2 s, que se GASTA: un gesto, una operación S (3-dic-2026).
 */
public final class Op {
   public enum Efecto { L, R, S }

   /** CEF: contesta en el hilo en que llega (no lee nada del juego). JUEGO: se encola con mc.execute. */
   public enum Hilo { CEF, JUEGO }

   /** Devuelve JsonElement (respuesta ya) o CompletableFuture&lt;JsonElement&gt; (respuesta desde otro hilo). */
   @FunctionalInterface
   public interface Manejador {
      Object atender(JsonObject args, Contexto c) throws Exception;
   }

   /**
    * Quién llama, por si una operación lo necesita. gesto (3-dic-2026): gasta el clic o tecla vigente del jugador; lo
    * usan las operaciones que no son S pero publican algo (clan.enviar). Un gesto vale para UNA acción.
    */
   public record Contexto(Permisos.Papel papel, boolean principal, java.util.function.BooleanSupplier gesto) {
      public Contexto(Permisos.Papel papel, boolean principal) {
         this(papel, principal, () -> false);
      }

      /** true si había un gesto reciente sin usar (y lo gasta). */
      public boolean gastarGesto() {
         return this.gesto != null && this.gesto.getAsBoolean();
      }
   }

   public final String nombre;
   public final int rev;
   public final Efecto efecto;
   public final Set<Permisos.Papel> papeles;
   public final String grupo;
   /** Clave del cubo de límite a partir de los argumentos (p. ej. el canal); null = una por grupo. */
   public final Function<JsonObject, String> subclave;
   public final Hilo hilo;
   /** true = vale también con la cuenta bloqueada (capacidades, sesion.yo). */
   public final boolean conBloqueo;
   public final Manejador manejador;

   private Op(String nombre, int rev, Efecto efecto, Set<Permisos.Papel> papeles, String grupo,
              Function<JsonObject, String> subclave, Hilo hilo, boolean conBloqueo, Manejador manejador) {
      this.nombre = nombre;
      this.rev = rev;
      this.efecto = efecto;
      this.papeles = papeles;
      this.grupo = grupo;
      this.subclave = subclave;
      this.hilo = hilo;
      this.conBloqueo = conBloqueo;
      this.manejador = manejador;
   }

   public static Op de(String nombre, int rev, Efecto efecto, String grupo, Manejador m) {
      return new Op(nombre, rev, efecto, EnumSet.of(Permisos.Papel.APP), grupo, null, Hilo.JUEGO, false, m);
   }

   public Op papeles(Permisos.Papel... ps) {
      EnumSet<Permisos.Papel> s = EnumSet.noneOf(Permisos.Papel.class);
      for (Permisos.Papel p : ps) {
         s.add(p);
      }
      return new Op(this.nombre, this.rev, this.efecto, s, this.grupo, this.subclave, this.hilo, this.conBloqueo, this.manejador);
   }

   /** La misma operación con un papel más (6.1.0: el chat sellado). */
   public Op mas(Permisos.Papel p) {
      EnumSet<Permisos.Papel> s = this.papeles.isEmpty() ? EnumSet.noneOf(Permisos.Papel.class) : EnumSet.copyOf(this.papeles);
      s.add(p);
      return new Op(this.nombre, this.rev, this.efecto, s, this.grupo, this.subclave, this.hilo, this.conBloqueo, this.manejador);
   }

   public Op subclave(Function<JsonObject, String> f) {
      return new Op(this.nombre, this.rev, this.efecto, this.papeles, this.grupo, f, this.hilo, this.conBloqueo, this.manejador);
   }

   public Op enCef() {
      return new Op(this.nombre, this.rev, this.efecto, this.papeles, this.grupo, this.subclave, Hilo.CEF, this.conBloqueo, this.manejador);
   }

   public Op conBloqueo() {
      return new Op(this.nombre, this.rev, this.efecto, this.papeles, this.grupo, this.subclave, this.hilo, true, this.manejador);
   }
}
