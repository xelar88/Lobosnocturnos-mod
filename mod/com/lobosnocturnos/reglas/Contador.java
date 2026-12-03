package com.lobosnocturnos.reglas;

/**
 * La línea vista por la regex con un contador de lecturas: a las «max» lecturas de carácter corta la búsqueda (una
 * regex que se come la CPU no tumba el juego).
 */
final class Contador implements CharSequence {
   /** Sin traza: se lanza a menudo si una regla es mala y no hace falta saber dónde. */
   static final class Excedido extends RuntimeException {
      Excedido() {
         super("demasiadas lecturas", null, false, false);
      }
   }

   private static final Excedido EXCEDIDO = new Excedido();
   private final String s;
   private final int max;
   private int lecturas;

   Contador(String s, int max) {
      this.s = s;
      this.max = max;
   }

   @Override
   public char charAt(int i) {
      if (++this.lecturas > this.max) {
         throw EXCEDIDO;
      }
      return this.s.charAt(i);
   }

   @Override
   public int length() {
      return this.s.length();
   }

   @Override
   public CharSequence subSequence(int a, int b) {
      return this.s.subSequence(a, b);
   }

   @Override
   public String toString() {
      return this.s;
   }
}
