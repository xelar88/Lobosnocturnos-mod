package com.lobosnocturnos.puente;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Núcleo del puente, sin Minecraft ni MCEF (lo prueba PruebaPuente). Orden de comprobación:
 *   1. en el hilo en que llega: tamaño, origen y papel (los da quien llama), JSON, operación, papel y marco;
 *   2. en el hilo del juego (Estado.enJuego): cuenta bloqueada, pantalla visible (R y S), gesto reciente (S),
 *      límite de frecuencia, el gesto se gasta (S: un gesto, una operación), y la operación. La respuesta sale de ahí o del hilo que acabe el trabajo.
 * Solo las operaciones marcadas CEF (capacidades, eventos) contestan sin pasar por el hilo del juego.
 */
public final class Despacho {
   /** Hechos del juego que el núcleo necesita. En el juego los da puente.Juego; en las pruebas, uno falso. */
   public interface Estado {
      boolean visible();

      boolean bloqueado();

      /** Hora (ms) del último clic o tecla del jugador sobre la app. */
      long gesto();

      long ahora();

      /** Ejecuta en el hilo del cliente. */
      void enJuego(Runnable r);
   }

   /** Respuesta al CefQueryCallback: ok (texto) o fallo (código HTTP y motivo), una sola vez. */
   public interface Respuesta {
      void ok(String texto);

      void fallo(int codigo, String motivo);
   }

   public static final long GESTO_MS = 2000L;
   /**
    * Revisión de Diosesmon (3-dic-2026): el gesto se consume. Momento del último gesto ya usado: una operación S (o
    * una que lo pida con Contexto.gastarGesto) lo apunta aquí y ese mismo clic o tecla no vale para otra.
    */
   private long gestoGastado = Long.MIN_VALUE;

   private final Estado estado;
   private final Ritmo ritmo;
   /** Se llama con cada petición válida (señal de vida de la web). */
   private volatile Runnable alAtender;

   public Despacho(Estado estado) {
      this.estado = estado;
      this.ritmo = new Ritmo(estado::ahora);
   }

   public void alAtender(Runnable r) {
      this.alAtender = r;
   }

   /** papel null = el origen no es lobosmon.es. */
   public void atender(String texto, Permisos.Papel papel, boolean principal, Respuesta r) {
      if (papel == null) {
         r.fallo(403, "origen");
         return;
      }
      Sobre s;
      try {
         s = Sobre.leer(texto);
      } catch (IllegalArgumentException e) {
         r.fallo(400, "peticion");
         return;
      }
      if (s.v != Sobre.API) {
         r.fallo(400, "peticion"); // v1 (app de 5.16): retirada en 6.0.0
         return;
      }
      Op op = Ops.v2(s.op);
      if (op == null) {
         r.ok(Sobre.error(s.id, "op_desconocida", s.op));
         return;
      }
      if (!op.papeles.contains(papel)) {
         r.ok(Sobre.error(s.id, "denegado", "esta página no puede usar " + s.op));
         return;
      }
      if (op.efecto != Op.Efecto.L && !principal) {
         r.ok(Sobre.error(s.id, "denegado", "solo desde el marco principal"));
         return;
      }
      Runnable vivo = this.alAtender;
      if (vivo != null) {
         vivo.run();
      }
      Op.Contexto ctx = new Op.Contexto(papel, principal, this::gastarGesto);
      if (op.hilo == Op.Hilo.CEF) {
         ejecutar(op, s, ctx, r);
      } else {
         this.estado.enJuego(() -> ejecutar(op, s, ctx, r));
      }
   }

   private void ejecutar(Op op, Sobre s, Op.Contexto ctx, Respuesta r) {
      String id = s.id;
      try {
         String negado = negado(op, s.args);
         if (negado != null) {
            r.ok(negado.startsWith("limite:") ? Sobre.error(id, "limite", negado.substring(7)) : Sobre.error(id, "denegado", negado));
            return;
         }
         Object res = op.manejador.atender(s.args, ctx);
         if (res instanceof CompletableFuture<?> f) {
            f.whenComplete((v, e) -> {
               if (e != null) {
                  r.ok(deError(id, op.nombre, e));
               } else {
                  r.ok(Sobre.ok(id, v instanceof JsonElement j ? j : JsonNull.INSTANCE));
               }
            });
         } else {
            r.ok(Sobre.ok(id, res instanceof JsonElement j ? j : new JsonObject()));
         }
      } catch (Throwable e) {
         r.ok(deError(id, op.nombre, e));
      }
   }

   /** null si se puede; si no, el motivo (o "limite:&lt;ms&gt;"). */
   private String negado(Op op, JsonObject args) {
      if (!op.conBloqueo && this.estado.bloqueado()) {
         return "cuenta bloqueada";
      }
      if (!this.estado.visible() && !OpsSesion.SIN_PANTALLA.contains(op.nombre)) {
         return "la app está cerrada"; // revisión 3-dic-2026: con la app cerrada tampoco se lee
      }
      if (op.efecto == Op.Efecto.S && !hayGesto()) {
         return "hace falta que lo pida el jugador (clic o tecla)";
      }
      String sub = op.subclave == null ? null : op.subclave.apply(args);
      // "tp.*": el grupo sale del argumento (tp.pedir, tp.aceptar); si no, la subclave separa cubos (p. ej. por canal)
      String grupo = op.grupo.endsWith(".*") ? op.grupo.substring(0, op.grupo.length() - 1) + (sub == null ? "" : sub) : op.grupo;
      long espera = this.ritmo.tomar(grupo, grupo + "|" + (sub == null ? "" : sub));
      if (espera > 0L) {
         return "limite:" + espera;
      }
      // el gesto se gasta al dejar pasar la operación (no si la paró el límite): un clic, una acción
      if (op.efecto == Op.Efecto.S && !gastarGesto()) {
         return "hace falta que lo pida el jugador (clic o tecla)";
      }
      return null;
   }

   /** true si hay un gesto del jugador en los últimos GESTO_MS que todavía no se ha usado. */
   private synchronized boolean hayGesto() {
      long g = this.estado.gesto();
      long hace = this.estado.ahora() - g;
      return hace >= 0L && hace <= GESTO_MS && g != this.gestoGastado;
   }

   /** Gasta el gesto vigente. false si no lo hay o ya se usó. */
   public synchronized boolean gastarGesto() {
      if (!hayGesto()) {
         return false;
      }
      this.gestoGastado = this.estado.gesto();
      return true;
   }

   private static String deError(String id, String op, Throwable e) {
      Throwable c = e instanceof CompletionException && e.getCause() != null ? e.getCause() : e;
      if (c instanceof ErrorPuente ep) {
         return Sobre.error(id, ep.codigo, ep.getMessage());
      }
      System.err.println("[Lobos] Fallo en la operación " + op + " del puente: " + c);
      c.printStackTrace();
      return Sobre.error(id, "interno", op);
   }
}
