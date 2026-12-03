package com.lobosnocturnos.reglas;

import java.util.List;
import java.util.Map;

/**
 * Una línea que una regla ha convertido en aviso y/o botones («r» + número, único en la sesión de juego). Es lo único
 * que la web devuelve en regla.accion: los argumentos de los comandos salen de «campos», que leyó el mod.
 */
public final class Instancia {
   public final String inst;
   public final String regla;
   public final String cat;
   public final Map<String, String> campos;
   public final String estilo;
   public final String titulo;
   public final String texto;
   public final String narrar;
   public final String icono;
   /** Nick cuya cara se pinta, o null. */
   public final String cara;
   /** Color 0xRRGGBB. */
   public final int color;
   public final int seg;
   public final boolean cuenta;
   public final boolean pliega;
   public final String sonido;
   public final List<Documento.Boton> botones;
   /** Lista y clave del elemento que abrió esta línea (vida y clic), o null. */
   public final String lista;
   public final String clave;
   public final long desde;
   /** Fin de la vida si no va ligada a una lista. */
   final long hasta;
   volatile boolean consumida;
   /** 3-dic-2026: sale de una línea que el jar marcó como susurro (Susurro). */
   volatile boolean deSusurro;
   /** Nick que leyó el jar en ese susurro, o null si no lo reconoció. */
   volatile String susurro;

   /** true si sale de una línea que el jar marcó como susurro: solo la ve y la usa el chat sellado. */
   public boolean deSusurro() {
      return this.deSusurro;
   }

   Instancia(String inst, String regla, String cat, Map<String, String> campos, String estilo, String titulo, String texto,
             String narrar, String icono, String cara, int color, int seg, boolean cuenta, boolean pliega, String sonido,
             List<Documento.Boton> botones, String lista, String clave, long desde, long hasta) {
      this.inst = inst;
      this.regla = regla;
      this.cat = cat;
      this.campos = campos;
      this.estilo = estilo;
      this.titulo = titulo;
      this.texto = texto;
      this.narrar = narrar;
      this.icono = icono;
      this.cara = cara;
      this.color = color;
      this.seg = seg;
      this.cuenta = cuenta;
      this.pliega = pliega;
      this.sonido = sonido;
      this.botones = botones;
      this.lista = lista;
      this.clave = clave;
      this.desde = desde;
      this.hasta = hasta;
   }

   /** El botón con esa tecla («si»/«no»), o null. */
   public Documento.Boton boton(String tecla) {
      for (Documento.Boton b : this.botones) {
         if (tecla.equals(b.tecla)) {
            return b;
         }
      }
      return null;
   }

   public Documento.Boton botonId(String id) {
      for (Documento.Boton b : this.botones) {
         if (b.id.equals(id)) {
            return b;
         }
      }
      return null;
   }
}
