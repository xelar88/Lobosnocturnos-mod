package com.lobosnocturnos.criadores;

/**
 * Colores del Centro de crianza y de las capas del PC. Salen del tema de la app (nucleo.Paleta):
 * sincronizar() se llama cada vez que se aplica un tema.
 */
public final class Paleta {
   static int FONDO;
   static int FONDO_2;
   static int CABECERA;
   static int BORDE;
   static int MORADO;
   static int MORADO_TX;
   static int VERDE = 0xFF6CC982;
   static int AMBAR = 0xFFDCA83C;
   static int ROJO = 0xFFFB8C8A;
   static int TITULO;
   static int CUERPO;
   static int PLATA;
   static int TENUE;
   static int CHIP;
   static int CHIP_HOVER;

   // 2-dic-2026: colores fijos del PC del clan (propuesta D: barra arriba y cajas al lado)
   static final int D_FONDO = 0xF20D0F15;
   static final int D_FONDO_2 = 0xFF12161C;
   static final int D_BORDE = 0xFF2B303C;
   static final int D_LINEA = 0xFF232833;
   static final int D_BOTON = 0xFF1A1F2A;
   static final int D_BOTON_HOV = 0xFF272D3C;
   static final int D_BORDE_BOTON = 0xFF353B49;
   static final int D_ON = 0xFF3B2D5C;
   static final int D_TEXTO = 0xFFF0F2F6;
   static final int D_PLATA = 0xFFC4C9D4;
   static final int D_TENUE = 0xFF8F97A8;
   static final int D_ASA = 0xFF4F5668;
   static final int D_TINTA = 0xFF12161C;
   static final int VIOLETA = 0xFFB082F7;
   static final int AZUL = 0xFF74B4FF;
   static final int ROSA = 0xFFF38BB5;
   static final int TURQUESA = 0xFF00C9DA;
   static final int NARANJA = 0xFFF29857;

   static {
      sincronizar();
      com.lobosnocturnos.nucleo.Paleta.alAplicar(Paleta::sincronizar);
   }

   private Paleta() {
   }

   public static void sincronizar() {
      FONDO = com.lobosnocturnos.nucleo.Paleta.FONDO;
      FONDO_2 = com.lobosnocturnos.nucleo.Paleta.FONDO_2;
      CABECERA = com.lobosnocturnos.nucleo.Paleta.BOTON;
      BORDE = com.lobosnocturnos.nucleo.Paleta.BORDE;
      MORADO = com.lobosnocturnos.nucleo.Paleta.MORADO;
      MORADO_TX = com.lobosnocturnos.nucleo.Paleta.MORADO_TX;
      TITULO = com.lobosnocturnos.nucleo.Paleta.TITULO;
      CUERPO = com.lobosnocturnos.nucleo.Paleta.CUERPO;
      PLATA = com.lobosnocturnos.nucleo.Paleta.PLATA;
      TENUE = com.lobosnocturnos.nucleo.Paleta.TENUE;
      CHIP = com.lobosnocturnos.nucleo.Paleta.ITEM;
      CHIP_HOVER = com.lobosnocturnos.nucleo.Paleta.ITEM_HOVER;
   }
}
