package com.lobosnocturnos.puente;

/** Fallo de una operación con su código de la lista cerrada (Sobre.CODIGOS). Sin traza: no es un error del mod. */
public final class ErrorPuente extends RuntimeException {
   public final String codigo;

   public ErrorPuente(String codigo, String mensaje) {
      super(mensaje == null ? "" : mensaje, null, false, false);
      if (!Sobre.CODIGOS.contains(codigo)) {
         throw new IllegalArgumentException("código fuera de la lista: " + codigo);
      }
      this.codigo = codigo;
   }

   public static ErrorPuente args(String mensaje) {
      return new ErrorPuente("args", mensaje);
   }

   public static ErrorPuente denegado(String mensaje) {
      return new ErrorPuente("denegado", mensaje);
   }

   public static ErrorPuente noDisponible(String mensaje) {
      return new ErrorPuente("no_disponible", mensaje);
   }
}
