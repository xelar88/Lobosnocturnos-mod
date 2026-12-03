package com.lobosnocturnos.nucleo;

import java.util.List;

/**
 * Tema de colores de las pantallas nativas (receptor, Ajustes, PC y Centro de crianza). Paleta.aplicar() copia
 * sus roles a los colores que usa todo el mod. Desde 6.0.0 no se elige en el juego: se usa el que el jugador tenía
 * guardado (lo visual del clan se elige en la web, Perfil › Apariencia). Los colores de rango (rojos/lilas de la alianza), los
 * verdes, el ambar de las menciones y los emojis no dependen del tema.
 */
public final class Tema {
   public final String id, nombre;
   public final int fondo, fondo2, cabecera, borde;
   public final int acento, acentoTx, acentoClaro;
   public final int supAcento, supAcentoSuave, superficie, burbuja, flotante, campo;
   public final int boton, botonHov, pestana, pestanaHov;
   public final int horaPropia, textoClan, textoClanLider;
   public final int titulo, cuerpo, plata, tenue, apagado;

   private Tema(String id, String nombre, int[] c, int[] texto) {
      this.id = id;
      this.nombre = nombre;
      this.fondo = c[0];
      this.fondo2 = c[1];
      this.cabecera = c[2];
      this.borde = c[3];
      this.acento = c[4];
      this.acentoTx = c[5];
      this.acentoClaro = c[6];
      this.supAcento = c[7];
      this.supAcentoSuave = c[8];
      this.superficie = c[9];
      this.burbuja = c[10];
      this.flotante = c[11];
      this.campo = c[12];
      this.boton = c[13];
      this.botonHov = c[14];
      this.pestana = c[15];
      this.pestanaHov = c[16];
      this.horaPropia = c[17];
      this.textoClan = c[18];
      this.textoClanLider = c[19];
      this.titulo = texto[0];
      this.cuerpo = texto[1];
      this.plata = texto[2];
      this.tenue = texto[3];
      this.apagado = texto[4];
   }

   private static final int[] TEXTO_NORMAL = {0xFFF0F0F0, 0xFFDDDEE1, 0xFFB0B0B0, 0xFF808080, 0xFF606060};

   /** El de siempre: los colores exactos que tenia el mod antes de los temas. */
   public static final Tema NOCTURNO = new Tema("nocturno", "Nocturno", new int[]{
      0xF0100020, 0xF0160A2A, 0xF02A0055, 0xFF2A1145,
      0xFF9000F0, 0xFFC77DFF, 0xFFE0A8FF,
      0xFF3A1D6E, 0xFF221438, 0xFF14141E, 0xFF191926, 0xF0120A22, 0xC0060A12,
      0xFF2A1450, 0xFF4A2A80, 0xF0130426, 0xF0230A42,
      0xFFB9A6DA, 0xFFDCC4FF, 0xFFEAD8FF}, TEXTO_NORMAL);

   public static final List<Tema> TODOS = List.of(
      NOCTURNO,
      // superficies gris medio y acento turquesa / morado del clan: lucen mejor con el estilo de paneles
      derivado("grafito", "Grafito", 0xF04E545A, 0xF0585E64, 0xFF14BBC2, 0xFF8FE3EA, 0xFFB8F0F4, 0xFF2F5A60, TEXTO_NORMAL),
      derivado("lobo", "Lobo morado", 0xF033264A, 0xF03E2F58, 0xFFB082F7, 0xFFD2B5FF, 0xFFE6D6FF, 0xFF4A3670, TEXTO_NORMAL),
      derivado("luna", "Luna plateada", 0xF00E1117, 0xF0232B38, 0xFF8FA8C8, 0xFFC9D6E6, 0xFFDDE6F0, 0xFF2F3D52, TEXTO_NORMAL),
      // rojo tirando a naranja: el rojo puro es el de los clanes aliados en la pestana Alianza
      derivado("pokeball", "Pokeball", 0xF0140A0C, 0xF0A8141C, 0xFFF05A28, 0xFFFFA07A, 0xFFFFC4A8, 0xFF4A1F14, TEXTO_NORMAL),
      derivado("aurora", "Aurora", 0xF0081416, 0xF0103A3A, 0xFF1FC8A8, 0xFF7FE8D3, 0xFFB4F5E8, 0xFF16443F, TEXTO_NORMAL),
      derivado("eclipse", "Eclipse", 0xF0120C06, 0xF03A2408, 0xFFF28C28, 0xFFFFC07A, 0xFFFFD9A8, 0xFF4A2E10, TEXTO_NORMAL),
      altoContraste(),
      // por generacion: la pareja de legendarios de portada, cada uno en su lado y su color
      legendario("g1", "Gen 1 - Mewtwo y Mew", "mewtwo", "mew", 0xFF7A5AA8, 0xFFE89AC0, 0xFFB07CE8),
      legendario("g2", "Gen 2 - Ho-Oh y Lugia", "hooh", "lugia", 0xFFC0302A, 0xFFDCE4F0, 0xFFE8A93A),
      legendario("g3", "Gen 3 - Groudon y Kyogre", "groudon", "kyogre", 0xFFB0402A, 0xFF2E64C8, 0xFF4A8CE8),
      legendario("g4", "Gen 4 - Dialga y Palkia", "dialga", "palkia", 0xFF4A6E9A, 0xFFD88AB0, 0xFF7CA6E0),
      legendario("g5", "Gen 5 - Reshiram y Zekrom", "reshiram", "zekrom", 0xFFE6E8EE, 0xFF22283A, 0xFF5AB4F0),
      legendario("g6", "Gen 6 - Xerneas e Yveltal", "xerneas", "yveltal", 0xFF3A7AD0, 0xFFA8243A, 0xFF5AA0F0),
      legendario("g7", "Gen 7 - Solgaleo y Lunala", "solgaleo", "lunala", 0xFFE89A3A, 0xFF5A3AA8, 0xFFF0B050),
      legendario("g8", "Gen 8 - Zacian y Zamazenta", "zacian", "zamazenta", 0xFF3A8EC8, 0xFFB83A4A, 0xFF4AB0E8),
      legendario("g9", "Gen 9 - Koraidon y Miraidon", "koraidon", "miraidon", 0xFFC8402A, 0xFF6A4AD0, 0xFF9A7CF0)
   );

   public static Tema porId(String id) {
      for (Tema t : TODOS) {
         if (t.id.equals(id)) {
            return t;
         }
      }
      return NOCTURNO; // id desconocido o config vieja
   }

   /** Tema oscuro a partir de fondo, cabecera y acento: el resto de superficies sale de mezclarlos. */
   private static Tema derivado(String id, String nombre, int fondo, int cabecera, int acento, int acentoTx,
         int acentoClaro, int supAcento, int[] texto) {
      int f = opaco(fondo);
      return new Tema(id, nombre, new int[]{
         fondo, alfa(mezcla(f, acento, 0.06F), 0xF0), cabecera, opaco(mezcla(f, acento, 0.25F)),
         acento, acentoTx, acentoClaro,
         supAcento, opaco(mezcla(f, supAcento, 0.55F)), opaco(mezcla(f, 0xFFFFFFFF, 0.04F)),
         opaco(mezcla(f, 0xFFFFFFFF, 0.06F)), alfa(mezcla(f, acento, 0.05F), 0xF0), alfa(mezcla(f, 0xFF000000, 0.45F), 0xC0),
         opaco(mezcla(f, acento, 0.22F)), opaco(mezcla(f, acento, 0.38F)),
         alfa(mezcla(f, opaco(cabecera), 0.3F), 0xF0), alfa(mezcla(f, opaco(cabecera), 0.65F), 0xF0),
         opaco(mezcla(acentoTx, 0xFFB0B0B0, 0.5F)), opaco(mezcla(acentoClaro, 0xFFFFFFFF, 0.55F)),
         opaco(mezcla(acentoClaro, 0xFFFFFFFF, 0.75F))}, texto);
   }

   /**
    * Tema de generacion: oscuro y neutro para que se lea bien, con la cabecera teñida del color
    * de la izquierda. El acento no es rojo puro (ese es el de los clanes aliados). Las siluetas de los
    * legendarios eran del chat nativo (salió en 6.0.0): izq y der quedan solo como nombre de la pareja.
    */
   private static Tema legendario(String id, String nombre, String izq, String der, int colorIzq, int colorDer, int acento) {
      int base = mezcla(0xFF0B0B12, mezcla(colorIzq, colorDer, 0.5F), 0.10F);
      Tema t = derivado(id, nombre, alfa(base, 0xF0), alfa(mezcla(0xFF0B0B12, colorIzq, 0.42F), 0xF0), acento,
         mezcla(acento, 0xFFFFFFFF, 0.45F), mezcla(acento, 0xFFFFFFFF, 0.7F), mezcla(0xFF0B0B12, acento, 0.32F), TEXTO_NORMAL);
      int[] c = {t.fondo, t.fondo2, t.cabecera, t.borde, t.acento, t.acentoTx, t.acentoClaro, t.supAcento, t.supAcentoSuave,
         t.superficie, t.burbuja, t.flotante, t.campo, t.boton, t.botonHov, t.pestana, t.pestanaHov, t.horaPropia, t.textoClan,
         t.textoClanLider};
      return new Tema(id, nombre, c, TEXTO_NORMAL);
   }

   private static Tema altoContraste() {
      return new Tema("contraste", "Alto contraste", new int[]{
         0xFA000000, 0xFA0A0A0A, 0xFF000000, 0xFFFFFFFF,
         0xFFFFD400, 0xFFFFE45C, 0xFFFFF09A,
         0xFF3A3000, 0xFF221C00, 0xFF101010, 0xFF161616, 0xFA050505, 0xE0000000,
         0xFF2A2400, 0xFF4A4000, 0xFA0A0A0A, 0xFA1C1C1C,
         0xFFE0D890, 0xFFFFFFFF, 0xFFFFF4C0}, new int[]{0xFFFFFFFF, 0xFFFFFFFF, 0xFFDDDEE1, 0xFFB8B8B8, 0xFF9A9A9A});
   }

   public static int mezcla(int a, int b, float t) {
      int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
      int g = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
      int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
      return 0xFF000000 | (r << 16) | (g << 8) | bl;
   }

   private static int opaco(int c) {
      return 0xFF000000 | (c & 0xFFFFFF);
   }

   private static int alfa(int c, int a) {
      return (a << 24) | (c & 0xFFFFFF);
   }
}
