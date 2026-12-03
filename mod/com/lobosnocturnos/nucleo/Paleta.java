package com.lobosnocturnos.nucleo;

/**
 * Colores del mod, en ARGB. Los de fondos, acentos y texto salen del tema elegido en
 * Ajustes (ver Tema) y cambian con aplicar(); el resto son fijos. Solo se cambian desde
 * el hilo del juego, el mismo que pinta.
 */
public final class Paleta {
   private Paleta() {
   }

   // fondos (tema)
   public static int FONDO, FONDO_2, CABECERA, BORDE;
   public static final int BORDE_CLARO = 0x18FFFFFF;

   // acentos (tema)
   public static int MORADO, MORADO_TX, MORADO_CLARO;
   public static int SELECCION, SELECCION_FUERTE; // el acento con poca opacidad, para filas resaltadas

   // superficies (tema)
   public static int SUP_ACENTO, SUP_ACENTO_SUAVE, SUPERFICIE, BURBUJA, FLOTANTE, CAMPO;
   public static int BOTON, BOTON_HOV, PESTANA, PESTANA_HOV;
   public static int HORA_PROPIA, TEXTO_CLAN, TEXTO_CLAN_LIDER;

   // texto (tema)
   public static int TITULO, CUERPO, PLATA, TENUE, APAGADO;
   /** Derivados del estilo: brillo interior, líneas de sección, filas, borde en hover y texto sobre color. */
   public static int BRILLO, LINEA, ITEM, ITEM_HOVER, BORDE_HOVER, TEXTO_SOBRE;

   public static final int VERDE = 0xFF2EBD59;
   public static final int AMBAR = 0xFFF2C14E;

   static {
      aplicar(Tema.NOCTURNO);
   }

   private static final java.util.List<Runnable> OYENTES = new java.util.concurrent.CopyOnWriteArrayList<>();

   /** Quien copia colores de aquí (p. ej. la paleta del PC) se apunta para enterarse de cada tema nuevo. */
   public static void alAplicar(Runnable r) {
      OYENTES.add(r);
   }

   public static void aplicar(Tema t) {
      aplicarBase(t);
      derivar(t);
      if (OYENTES != null) { // el bloque estático aplica el tema antes de crear la lista
         OYENTES.forEach(Runnable::run);
      }
   }

   /**
    * Estilo nuevo: casi todo sale de dos colores del tema (base = su fondo, acento). Se pisan los
    * valores fijos del tema para que todas las pantallas compartan el mismo aspecto.
    */
   private static void derivar(Tema t) {
      if ("contraste".equals(t.id)) {
         BRILLO = 0x40FFFFFF;
         LINEA = BORDE;
         ITEM = SUPERFICIE;
         ITEM_HOVER = PESTANA_HOV;
         BORDE_HOVER = 0xFFFFFFFF;
         TEXTO_SOBRE = 0xFFFFFFFF;
         return; // alto contraste: sus colores fijos, derivar los apagaria
      }
      int base = 0xFF000000 | (t.fondo & 0xFFFFFF);
      int acento = 0xFF000000 | (t.acento & 0xFFFFFF);
      boolean claro = Estilo.claro(base);
      int texto = claro ? 0xFF12161C : 0xFFF0F2F6;
      FONDO = Estilo.alfa(base, 244);
      FONDO_2 = Estilo.tono(base, -0.22F);
      CABECERA = Estilo.alfa(base, 244);
      BORDE = Estilo.tono(base, -0.50F);
      BORDE_HOVER = Estilo.tono(base, claro ? -0.65F : 0.45F);
      BRILLO = Estilo.alfa(Estilo.tono(base, 0.22F), 144);
      LINEA = Estilo.tono(base, -0.32F);
      ITEM = Estilo.tono(base, -0.12F);
      ITEM_HOVER = Estilo.tono(base, 0.05F);
      BOTON = Estilo.tono(base, claro ? -0.06F : 0.08F);
      BOTON_HOV = Estilo.tono(base, claro ? -0.14F : 0.18F);
      PESTANA = BOTON;
      PESTANA_HOV = BOTON_HOV;
      CAMPO = Estilo.tono(base, -0.45F);
      SUPERFICIE = ITEM;
      BURBUJA = ITEM;
      FLOTANTE = FONDO;
      SUP_ACENTO = Estilo.mezcla(base, acento, 0.35F);
      SUP_ACENTO_SUAVE = Estilo.mezcla(base, acento, 0.18F);
      MORADO = acento;
      MORADO_TX = Estilo.mezcla(acento, 0xFFFFFFFF, 0.35F);
      MORADO_CLARO = Estilo.tono(acento, 0.25F);
      SELECCION = (0x22 << 24) | (acento & 0xFFFFFF);
      SELECCION_FUERTE = (0x30 << 24) | (acento & 0xFFFFFF);
      TITULO = texto;
      CUERPO = Estilo.mezcla(texto, base, 0.12F);
      PLATA = Estilo.mezcla(texto, base, 0.42F);
      TENUE = Estilo.mezcla(texto, base, 0.55F);
      APAGADO = Estilo.mezcla(texto, base, 0.68F);
      TEXTO_SOBRE = claro ? 0xFF0D0F15 : 0xFFFFFFFF;
   }

   private static void aplicarBase(Tema t) {
      FONDO = t.fondo;
      FONDO_2 = t.fondo2;
      CABECERA = t.cabecera;
      BORDE = t.borde;
      MORADO = t.acento;
      MORADO_TX = t.acentoTx;
      MORADO_CLARO = t.acentoClaro;
      SELECCION = (0x22 << 24) | (t.acento & 0xFFFFFF);
      SELECCION_FUERTE = (0x30 << 24) | (t.acento & 0xFFFFFF);
      SUP_ACENTO = t.supAcento;
      SUP_ACENTO_SUAVE = t.supAcentoSuave;
      SUPERFICIE = t.superficie;
      BURBUJA = t.burbuja;
      FLOTANTE = t.flotante;
      CAMPO = t.campo;
      BOTON = t.boton;
      BOTON_HOV = t.botonHov;
      PESTANA = t.pestana;
      PESTANA_HOV = t.pestanaHov;
      HORA_PROPIA = t.horaPropia;
      TEXTO_CLAN = t.textoClan;
      TEXTO_CLAN_LIDER = t.textoClanLider;
      TITULO = t.titulo;
      CUERPO = t.cuerpo;
      PLATA = t.plata;
      TENUE = t.tenue;
      APAGADO = t.apagado;
   }
}
