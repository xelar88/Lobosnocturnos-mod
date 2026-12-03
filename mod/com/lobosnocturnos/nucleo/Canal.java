package com.lobosnocturnos.nucleo;

/** Los cuatro flujos de mensajes que maneja el mod. */
public enum Canal {
   SUSURRO(0),
   CLAN(1),
   ALIANZA(2),
   TP(3);

   public final int indice;

   Canal(int indice) {
      this.indice = indice;
   }

}
