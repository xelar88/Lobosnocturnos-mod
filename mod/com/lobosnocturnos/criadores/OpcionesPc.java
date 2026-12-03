package com.lobosnocturnos.criadores;

import com.lobosnocturnos.nucleo.Opcion;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Los ajustes del PC del clan y del Centro de crianza, para la pantalla de Ajustes única. Cada
 * opción sale una sola vez (antes estaban repartidas entre la ventana del PC y la pestaña del Centro).
 * Solo toca Config: no carga nada de Cobblemon.
 */
public final class OpcionesPc {
   private OpcionesPc() {
   }

   private static Opcion si(String nombre, String ayuda, BooleanSupplier v, Runnable cambiar) {
      return new Opcion.Interruptor(nombre, ayuda, v, () -> {
         cambiar.run();
         Config.guardar();
      });
   }

   private static Opcion num(String nombre, String ayuda, java.util.function.IntSupplier v, int min, int max, int paso,
         java.util.function.IntConsumer poner) {
      return new Opcion.Numero(nombre, ayuda, v, min, max, paso, x -> {
         poner.accept(x);
         Config.guardar();
      });
   }

   /** Se rehace en cada fotograma: lo que depende de otra opción (la herencia) aparece y desaparece solo. */
   public static List<Opcion> lista() {
      Config c = Config.actual;
      List<Opcion> l = new ArrayList<>();
      l.add(new Opcion.Titulo("En el PC"));
      l.add(si("IVs en cada hueco", "Insignia con cuántos IVs tiene a 31 (y cuáles le faltan si son uno o dos) y punto morado si tiene la habilidad oculta.",
         () -> c.insignias, () -> c.insignias = !c.insignias));
      l.add(si("Ficha de cría al señalar", "Al poner el ratón sobre un Pokémon: con qué grupos cría, su tamaño y un punto verde en los de la caja que pueden criar con él.",
         () -> c.grupoAlPasar, () -> c.grupoAlPasar = !c.grupoAlPasar));
      l.add(si("Guía Dex en el PC", "Marca en rojo lo mal colocado en las cajas DEX y pinta la sombra de lo que falta.",
         () -> c.guiaDex, () -> c.guiaDex = !c.guiaDex));
      l.add(new Opcion.Eleccion("Panel de cajas", "A qué lado del PC va el panel «Cajas». Su tamaño se cambia arrastrando sus bordes; B lo muestra u oculta.",
         List.of("Derecha", "Izquierda"), () -> c.cajasLado == 1 ? 1 : 0, i -> {
            c.cajasLado = i == 1 ? 1 : 0;
            Config.guardar();
         }));
      l.add(si("Sonidos del PC del clan", "Los botones y lo que se mueve suenan con los sonidos del PC de Cobblemon.", () -> c.sonidos, () -> c.sonidos = !c.sonidos));

      l.add(new Opcion.Titulo("Lo capturado"));
      l.add(new Opcion.Nota("Lo capturado no se coloca solo: se coloca cuando pulsas el botón Capturas del PC, y se cancela con ESC."));
      l.add(si("Reemplazar en la Dex si es mejor", "Si lo nuevo tiene más IVs o nivel que el de la Dex, ocupa su hueco y el viejo va a REPETIDOS.",
         () -> c.reemplazarDexSiMejor, () -> c.reemplazarDexSiMejor = !c.reemplazarDexSiMejor));

      l.add(new Opcion.Nota("Qué va a ESPECIAL (shiny, skins, regionales, fusiones, variantes) se elige en el Centro de crianza › Mapa, en la fila ESPECIAL."));

      l.add(new Opcion.Titulo("Herencia en la crianza (para el Plan)"));
      l.add(new Opcion.Eleccion("Reglas", "Servidor: los 31 de los dos padres más el brazalete de cada uno. Estándar: las de los juegos (gen 6+).",
         List.of("Servidor (brazaletes)", "Estándar gen 6+"), () -> c.herenciaModo, i -> {
            c.herenciaModo = i == 1 ? 1 : 0;
            Config.guardar();
         }));
      if (c.herenciaModo == 0) {
         l.add(new Opcion.Nota("31 de la cría = los 31 que tienen LOS DOS padres + la stat del brazalete de cada padre. "
            + "Lo que solo tiene un padre y no va con brazalete se pierde. Con Piedra eterna ese padre no lleva brazalete."));
      } else {
         l.add(num("IVs heredados sin objeto", "Cuántos IVs pasan de los padres a la cría.", () -> c.herenciaBase, 0, 6, 1, v -> c.herenciaBase = v));
         l.add(num("IVs heredados con Lazo destino", "Cuántos pasan si un padre lleva Lazo destino.", () -> c.herenciaLazo, 0, 6, 1,
            v -> c.herenciaLazo = v));
         l.add(si("Objetos recios", "Pesa, Brazal, Cinto, Lente, Banda y Franja recios fijan que esa stat venga del padre que lo lleva.",
            () -> c.objetosRecios, () -> c.objetosRecios = !c.objetosRecios));
         l.add(si("Piedra eterna pasa la naturaleza", "La cría saca la naturaleza del padre que lleva la Piedra eterna.",
            () -> c.eternaNaturaleza, () -> c.eternaNaturaleza = !c.eternaNaturaleza));
         l.add(num("IV al azar: 31 entre", "Un IV no heredado sale a 31 con probabilidad 1 entre este número.", () -> c.azar31, 1, 64, 1,
            v -> c.azar31 = v));
      }
      l.add(si("Elegir el sexo de la cría (pagando)", "El plan te dice qué sexo pedir en cada cruce y el sexo no resta probabilidad.",
         () -> c.elegirSexo, () -> c.elegirSexo = !c.elegirSexo));
      l.add(num("Habilidad oculta (%)", "Probabilidad de que la cría saque la habilidad oculta de la madre (o del que cría con Ditto).",
         () -> c.probOculta, 0, 100, 10, v -> c.probOculta = v));
      l.add(si("Criar gasta a los dos padres", "En este servidor sí: cada Pokémon se usa una sola vez en el plan.",
         () -> c.padresSePierden, () -> c.padresSePierden = !c.padresSePierden));

      l.add(new Opcion.Titulo("Movimientos"));
      l.add(new Opcion.Nota("Ritmo fijo: 0,6 segundos entre un movimiento y el siguiente, y un nombre de caja por segundo, siempre de uno en uno. No se puede acelerar."));
      l.add(num("Espera (ticks)", "Lo que se espera la confirmación de un movimiento antes de reintentarlo (20 = 1 s).", () -> c.esperaTicks, 20, 200, 10,
         v -> c.esperaTicks = v));
      l.add(num("Reintentos", "Reintentos sin respuesta antes de rendirse.", () -> c.maxReintentos, 1, 20, 1, v -> c.maxReintentos = v));

      l.add(new Opcion.Titulo("Guía"));
      l.add(new Opcion.Boton("Visita guiada del PC del clan", "Ver", "Vuelve al PC y repasa el dock, los filtros y la ventana de cajas.", true,
         () -> TutorialPc.empezar(true)));
      return l;
   }
}
