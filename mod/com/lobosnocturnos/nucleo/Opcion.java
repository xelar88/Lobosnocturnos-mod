package com.lobosnocturnos.nucleo;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Descripción de una fila de ajustes. Quien tiene los datos (p. ej. el PC del clan) da la lista y
 * la pantalla de Ajustes la pinta: así ninguna capa de abajo depende de la pantalla.
 */
public interface Opcion {
   /** Encabezado de un grupo de filas. */
   record Titulo(String texto) implements Opcion {
   }

   /** Texto de ayuda en gris, partido en líneas. */
   record Nota(String texto) implements Opcion {
   }

   record Interruptor(String nombre, String ayuda, BooleanSupplier valor, Runnable cambiar) implements Opcion {
   }

   record Numero(String nombre, String ayuda, IntSupplier valor, int min, int max, int paso, IntConsumer poner) implements Opcion {
   }

   record Eleccion(String nombre, String ayuda, List<String> opciones, IntSupplier valor, IntConsumer elegir) implements Opcion {
   }

   /** Botón; si `cierra`, la pantalla de Ajustes se cierra antes de la acción. */
   record Boton(String nombre, String texto, String ayuda, boolean cierra, Runnable accion) implements Opcion {
   }
}
