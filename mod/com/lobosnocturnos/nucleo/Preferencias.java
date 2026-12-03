package com.lobosnocturnos.nucleo;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Path;

/**
 * Preferencias del cliente, en config/lobosnocturnos.json. Un solo archivo con todo. Desde 6.0.0 muchos
 * campos ya no se usan (chat nativo, tamaños, interruptor de la app nueva): se leen y se vuelven a guardar tal cual,
 * para no borrar nada del archivo del jugador. Los avisos en pantalla vuelven en 6.0.3 con sus campos de 5.17
 * (avisoX, xX/xY, pctAviso), así que quien venía de 5.17 recupera lo que tenía.
 */
public final class Preferencias {
   private static final Path ARCHIVO = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("lobosnocturnos.json");
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static Datos d = new Datos();
   /** true si el archivo existe pero el disco no dejó leerlo: no se escribe encima en esta sesión. */
   private static boolean soloLectura;

   private Preferencias() {
   }

   public static void cargar() {
      try {
         Datos leidos = Almacen.leer(ARCHIVO, Datos.class, GSON);
         if (leidos != null) {
            d = leidos;
         } else {
            guardar(); // no existía o estaba roto (ya apartado): se escribe uno nuevo
         }
      } catch (Throwable e) {
         soloLectura = true;
         System.err.println("[Lobos] No se pudieron leer los ajustes (no se tocarán en esta sesión): " + e.getMessage());
      }
   }

   public static void guardar() {
      if (soloLectura) {
         return;
      }
      try {
         Almacen.guardar(ARCHIVO, d, GSON);
      } catch (Throwable e) {
         System.err.println("[Lobos] No se pudieron guardar los ajustes: " + e.getMessage());
      }
   }

   // --- avisos en pantalla (6.0.3, los campos de 5.17) ---
   public static boolean avisoPanel(Canal c) {
      return switch (c) {
         case CLAN -> d.avisoClan;
         case ALIANZA -> d.avisoAlianza;
         case TP -> d.avisoTp;
         default -> d.avisoSusurro;
      };
   }

   public static void alternarAvisoPanel(Canal c) {
      switch (c) {
         case CLAN -> d.avisoClan = !d.avisoClan;
         case ALIANZA -> d.avisoAlianza = !d.avisoAlianza;
         case TP -> d.avisoTp = !d.avisoTp;
         default -> d.avisoSusurro = !d.avisoSusurro;
      }
      guardar();
   }

   /** Premios, logros y respuestas a tus TP (avisos cortos). */
   public static boolean avisoPremios() {
      return d.avisoPremios;
   }

   public static void alternarAvisoPremios() {
      d.avisoPremios = !d.avisoPremios;
      guardar();
   }

   /** El narrador de Minecraft lee cada aviso (si el narrador está encendido). */
   public static boolean narrarAvisos() {
      return d.narrarAvisos;
   }

   public static void alternarNarrarAvisos() {
      d.narrarAvisos = !d.narrarAvisos;
      guardar();
   }

   /** Sin fundidos ni pliegue animado (movimiento reducido). */
   public static boolean avisoSinFundido() {
      return d.avisoSinFundido;
   }

   public static void alternarAvisoSinFundido() {
      d.avisoSinFundido = !d.avisoSinFundido;
      guardar();
   }

   /** Segundos que un aviso se ve entero antes de plegarse (3..15). */
   public static int segundosAviso() {
      return Math.max(3, Math.min(15, d.segAviso));
   }

   public static void ponerSegundosAviso(int s) {
      d.segAviso = Math.max(3, Math.min(15, s));
   }

   public static final int[] RANGO_AVISO = {60, 200};

   /** Tamaño de los avisos en % (quien venía de la versión de 3 niveles conserva el suyo). */
   public static int pctAviso() {
      int v = d.pctAviso < 0 ? new int[]{80, 100, 125}[Math.max(0, Math.min(2, d.nivelAviso))] : d.pctAviso;
      return Math.max(RANGO_AVISO[0], Math.min(RANGO_AVISO[1], v));
   }

   public static void ponerPctAviso(int v) {
      d.pctAviso = Math.max(RANGO_AVISO[0], Math.min(RANGO_AVISO[1], v));
   }

   public static float escalaAviso() {
      return pctAviso() / 100F;
   }

   /** Posición del aviso de cada canal, fracción 0..1 de la pantalla. */
   public static float avisoX(Canal c) {
      return clamp01(switch (c) {
         case CLAN -> d.clanX;
         case ALIANZA -> d.alianzaX;
         case TP -> d.tpX;
         default -> d.susurroX;
      });
   }

   public static float avisoY(Canal c) {
      return clamp01(switch (c) {
         case CLAN -> d.clanY;
         case ALIANZA -> d.alianzaY;
         case TP -> d.tpY;
         default -> d.susurroY;
      });
   }

   public static void ponerPos(Canal c, float x, float y) {
      x = clamp01(x);
      y = clamp01(y);
      switch (c) {
         case CLAN -> { d.clanX = x; d.clanY = y; }
         case ALIANZA -> { d.alianzaX = x; d.alianzaY = y; }
         case TP -> { d.tpX = x; d.tpY = y; }
         default -> { d.susurroX = x; d.susurroY = y; }
      }
   }

   public static void reiniciarPos() {
      d.tpX = 0.99F; d.tpY = 0.02F;
      d.susurroX = 0.99F; d.susurroY = 0.17F;
      d.clanX = 0.99F; d.clanY = 0.32F;
      d.alianzaX = 0.99F; d.alianzaY = 0.47F;
      for (PrefCat p : reglas().values()) {
         p.x = null;
         p.y = null;
      }
      guardar();
   }

   private static float clamp01(float v) {
      return Float.isNaN(v) ? 0.99F : v < 0 ? 0 : Math.min(v, 1);
   }

   // --- tamaño de la app (zoom del navegador del receptor) ---
   public static final int[] TAMANOS_APP = {0, 100, 125, 150, 175, 200};

   /** 0 = auto (según la escala de interfaz de Minecraft); si no, % de zoom de la web. */
   public static int tamApp() {
      for (int t : TAMANOS_APP) {
         if (t == d.tamApp) {
            return t;
         }
      }
      return 0;
   }

   public static void ponerTamApp(int v) {
      d.tamApp = v;
      guardar();
   }

   // --- sonidos ---
   public static boolean sonido(Canal c) {
      return switch (c) {
         case CLAN -> d.sonClan;
         case ALIANZA -> d.sonAlianza;
         case TP -> d.sonTp;
         default -> d.sonSusurro;
      };
   }

   public static void alternarSonido(Canal c) {
      switch (c) {
         case CLAN -> d.sonClan = !d.sonClan;
         case ALIANZA -> d.sonAlianza = !d.sonAlianza;
         case TP -> d.sonTp = !d.sonTp;
         default -> d.sonSusurro = !d.sonSusurro;
      }
      guardar();
   }

   /** Tono elegido para el canal (indice de Tonos). */
   public static int tono(Canal c) {
      return Tonos.valido(switch (c) {
         case CLAN -> d.tonoClan;
         case ALIANZA -> d.tonoAlianza;
         case TP -> d.tonoTp;
         default -> d.tonoSusurro;
      });
   }

   /** Elige el tono del canal (-1 = sin sonido) y lo hace sonar para oirlo. */
   public static void ponerTono(Canal c, int t) {
      boolean on = t >= 0;
      if (on != sonido(c)) {
         alternarSonido(c);
      }
      if (on) {
         switch (c) {
            case CLAN -> d.tonoClan = t;
            case ALIANZA -> d.tonoAlianza = t;
            case TP -> d.tonoTp = t;
            default -> d.tonoSusurro = t;
         }
         guardar();
         Tonos.sonar(t, volumen(c));
      }
   }

   /** Volumen propio de cada aviso, 0..100 (se multiplica por el general). */
   public static int volumen(Canal c) {
      return clamp100(switch (c) {
         case CLAN -> d.volClan;
         case ALIANZA -> d.volAlianza;
         case TP -> d.volTp;
         default -> d.volSusurro;
      });
   }

   public static void ponerVolumen(Canal c, int v) {
      switch (c) {
         case CLAN -> d.volClan = clamp100(v);
         case ALIANZA -> d.volAlianza = clamp100(v);
         case TP -> d.volTp = clamp100(v);
         default -> d.volSusurro = clamp100(v);
      }
   }

   // --- puntos del clan ---
   public static boolean sonidoPuntos() {
      return d.sonPuntos;
   }

   public static int tonoPuntos() {
      return Tonos.valido(d.tonoPuntos);
   }

   public static void ponerTonoPuntos(int t) {
      d.sonPuntos = t >= 0;
      if (t >= 0) {
         d.tonoPuntos = t;
      }
      guardar();
      if (t >= 0) {
         Tonos.sonar(t, volumenPuntos());
      }
   }

   public static int volumenPuntos() {
      return clamp100(d.volPuntos);
   }

   public static void ponerVolumenPuntos(int v) {
      d.volPuntos = clamp100(v);
   }

   /** Volumen general de los avisos, 0..100. */
   public static int volumen() {
      return d.volumen < 0 ? 0 : Math.min(d.volumen, 100);
   }

   public static void ponerVolumen(int v) {
      d.volumen = v < 0 ? 0 : Math.min(v, 100);
   }

   // --- 6.0.4: avisos por categoría de las reglas remotas (las cuatro de siempre siguen en sus campos de 6.0.3) ---

   /** Canal de 6.0.3 de una categoría del documento (susurros, clan, alianza, tp), o null si es nueva (raid…). */
   public static Canal canalDe(String cat) {
      if (cat == null) {
         return null;
      }
      return switch (cat) {
         case "susurros" -> Canal.SUSURRO;
         case "clan" -> Canal.CLAN;
         case "alianza" -> Canal.ALIANZA;
         case "tp" -> Canal.TP;
         default -> null;
      };
   }

   private static java.util.Map<String, PrefCat> reglas() {
      if (d.reglas == null) {
         d.reglas = new java.util.HashMap<>();
      }
      return d.reglas;
   }

   private static PrefCat pref(String cat) {
      return reglas().computeIfAbsent(cat, k -> new PrefCat());
   }

   public static boolean avisoPanel(String cat, boolean defecto) {
      Canal c = canalDe(cat);
      if (c != null) {
         return avisoPanel(c);
      }
      PrefCat p = reglas().get(cat);
      return p != null && p.panel != null ? p.panel : defecto;
   }

   public static void alternarAvisoPanel(String cat, boolean defecto) {
      Canal c = canalDe(cat);
      if (c != null) {
         alternarAvisoPanel(c);
         return;
      }
      pref(cat).panel = !avisoPanel(cat, defecto);
      guardar();
   }

   public static boolean ocultar(String cat) {
      Canal c = canalDe(cat);
      if (c != null) {
         return ocultar(c);
      }
      PrefCat p = reglas().get(cat);
      return p != null && Boolean.TRUE.equals(p.ocultar);
   }

   public static void alternarOcultar(String cat) {
      Canal c = canalDe(cat);
      if (c != null) {
         alternarOcultar(c);
         return;
      }
      pref(cat).ocultar = !ocultar(cat);
      guardar();
   }

   public static boolean sonido(String cat, boolean defecto) {
      Canal c = canalDe(cat);
      if (c != null) {
         return sonido(c);
      }
      PrefCat p = reglas().get(cat);
      return p != null && p.sonido != null ? p.sonido : defecto;
   }

   public static void alternarSonido(String cat, boolean defecto) {
      Canal c = canalDe(cat);
      if (c != null) {
         alternarSonido(c);
         return;
      }
      pref(cat).sonido = !sonido(cat, defecto);
      guardar();
   }

   public static int volumen(String cat) {
      Canal c = canalDe(cat);
      if (c != null) {
         return volumen(c);
      }
      PrefCat p = reglas().get(cat);
      return p != null && p.volumen != null ? clamp100(p.volumen) : 100;
   }

   public static float avisoX(String cat) {
      Canal c = canalDe(cat);
      if (c != null) {
         return avisoX(c);
      }
      PrefCat p = reglas().get(cat);
      return p != null && p.x != null ? clamp01(p.x) : 0.99F;
   }

   /** indice = puesto entre las categorías nuevas (la primera sale debajo de las cuatro de siempre). */
   public static float avisoY(String cat, int indice) {
      Canal c = canalDe(cat);
      if (c != null) {
         return avisoY(c);
      }
      PrefCat p = reglas().get(cat);
      return p != null && p.y != null ? clamp01(p.y) : clamp01(0.62F + 0.15F * Math.max(0, indice));
   }

   public static void ponerPos(String cat, float x, float y) {
      Canal c = canalDe(cat);
      if (c != null) {
         ponerPos(c, x, y);
         return;
      }
      PrefCat p = pref(cat);
      p.x = clamp01(x);
      p.y = clamp01(y);
   }

   // --- ocultar en el chat de Minecraft ---
   public static boolean ocultar(Canal c) {
      return switch (c) {
         case CLAN -> d.ocultarClan;
         case ALIANZA -> d.ocultarAlianza;
         case TP -> d.ocultarTp;
         default -> d.ocultarSusurro;
      };
   }

   public static void alternarOcultar(Canal c) {
      switch (c) {
         case CLAN -> d.ocultarClan = !d.ocultarClan;
         case ALIANZA -> d.ocultarAlianza = !d.ocultarAlianza;
         case TP -> d.ocultarTp = !d.ocultarTp;
         default -> d.ocultarSusurro = !d.ocultarSusurro;
      }
      guardar();
   }

   // --- tema de colores ---
   public static String tema() {
      return Tema.porId(d.tema).id;
   }

   // --- wiki del clan: compartir los salvajes que ves. Qué se envía exactamente: chat.Avistamientos.CAMPOS ---
   /** Interruptor. Por sí solo NO basta: hace falta además el consentimiento (avistamientosConsentidos). */
   public static boolean avistamientos() {
      return d.avistamientos;
   }

   /** Versión del aviso de avistamientos que el jugador aceptó en la pantalla nativa (0 = nunca lo ha aceptado). */
   public static int avistamientosConsentidos() {
      return d.avistamientosConsentidos;
   }

   /** Lo llama la pantalla del aviso al aceptar (versión > 0: enciende) y Ajustes al apagar (0: apaga y retira). */
   public static void consentirAvistamientos(int version) {
      d.avistamientosConsentidos = Math.max(0, version);
      d.avistamientos = version > 0;
      guardar();
   }

   /** Recolector ampliado (paradas, NPC con nombre y aspectos de evento): apagado salvo que el jugador lo encienda. */
   public static boolean recolector() {
      return d.recolector;
   }

   public static void alternarRecolector() {
      d.recolector = !d.recolector;
      guardar();
   }

   public static void alternarAvistamientos() {
      d.avistamientos = !d.avistamientos;
      guardar();
   }

   // --- apariencia ---

   // Tamanos en %, con barra. Quien venia de la version de 3 niveles conserva el suyo (-1 = sin elegir).
   /** Definición de las pantallas de la app: 0 = automática (fina), 1..4 = píxeles reales por unidad. */
   public static int escalaInterfaz() {
      return Math.max(0, Math.min(4, d.escalaInterfaz));
   }

   public static void ponerEscalaInterfaz(int v) {
      d.escalaInterfaz = Math.max(0, Math.min(4, v));
   }

   public static String comandoAfk() {
      return d.afkComando == null || d.afkComando.isBlank() ? "afk" : d.afkComando;
   }

   public static void ponerComandoAfk(String c) {
      d.afkComando = c;
      guardar();
   }

   public static boolean tutorialAppVisto() {
      return d.tutorialAppVisto;
   }

   public static void marcarTutorialApp() {
      d.tutorialAppVisto = true;
      guardar();
   }

   // --- privacidad (6.1.0): solo se leen y escriben a través de nucleo.Privacidad ---
   /** Versión de la política que aceptó el jugador (0 = ninguna; negativa = esa versión, vista y no aceptada). */
   public static int privacidadAceptada() {
      return d.privacidadAceptada;
   }

   public static boolean rankingParticipa() {
      return d.rankingParticipa;
   }

   public static void ponerPrivacidad(int version, boolean ranking) {
      d.privacidadAceptada = version;
      d.rankingParticipa = version > 0 && ranking;
      guardar();
   }

   private static int clamp100(int v) {
      return v < 0 ? 0 : Math.min(v, 100);
   }

   /** Estructura que Gson serializa. Los nombres de campo son las claves del JSON (el .pro los conserva). Ningún campo se quita, aunque ya no se use. */
   private static final class Datos {
      boolean avisoSusurro = true, avisoClan = true, avisoAlianza = true, avisoTp = true;
      boolean sonSusurro = true, sonClan = true, sonAlianza = true, sonTp = true, sonPuntos = true;
      int volumen = 80;
      int tonoSusurro = Tonos.POKEDEX, tonoClan = Tonos.PC, tonoAlianza = Tonos.CLIC_POKEDEX, tonoTp = Tonos.CAPTURA,
         tonoPuntos = Tonos.SUBIDA;
      boolean ocultarSusurro = false, ocultarClan = true, ocultarAlianza = true, ocultarTp = false;
      boolean mostrarHora = false;
      int nivelVentana = 1, nivelTexto = 1, nivelAviso = 1; // version vieja, solo para heredar el tamano
      String tema = "nocturno";
      int pctFondo = 35, tamLegendarios = 100;
      int pctVentana = -1, pctTexto = -1, pctAviso = -1, pctEmoji = 150;
      int escalaInterfaz = 0; // 0 = auto (fina); 1..4 = pixeles reales por unidad
      String afkComando = "afk";
      boolean tutorialAppVisto = false;
      boolean avistamientos = false; // de serie apagado; quien lo traía encendido necesita además avistamientosConsentidos
      int avistamientosConsentidos = 0; // 6.1.0: versión del aviso aceptado en pantalla (0 = no); sin esto no se envía nada
      boolean appNueva = false; // 5.17.0: interruptor de la app nueva; sin uso desde 6.0.0 (el receptor siempre)
      boolean recolector = false; // 5.17.0: paradas, NPC y aspectos de evento para la wiki (05-W17), apagado de serie
      int volSusurro = 100, volClan = 100, volAlianza = 100, volTp = 100, volPuntos = 100;
      float susurroX = 0.99F, susurroY = 0.17F;
      float clanX = 0.99F, clanY = 0.32F;
      float alianzaX = 0.99F, alianzaY = 0.47F;
      float tpX = 0.99F, tpY = 0.02F;
      // 6.0.3
      boolean avisoPremios = true, narrarAvisos = false, avisoSinFundido = false;
      int segAviso = 5;
      int tamApp = 0; // 0 = auto (escala de interfaz de Minecraft / 2); 100..200 = % fijo
      // 6.0.4: lo que elige el jugador para cada categoría nueva de las reglas (raid…), por su id
      java.util.Map<String, PrefCat> reglas = new java.util.HashMap<>();
      // 6.1.0: política de privacidad aceptada (0 = no; ver nucleo.Privacidad.VERSION) y participación en el ranking
      int privacidadAceptada = 0;
      boolean rankingParticipa = false;

   }

   /** Ajustes de una categoría de las reglas (null = lo que diga el documento). Gson: el .pro conserva los nombres. */
   private static final class PrefCat {
      Boolean panel;
      Boolean sonido;
      Integer volumen;
      Boolean ocultar;
      Float x;
      Float y;
   }
}
