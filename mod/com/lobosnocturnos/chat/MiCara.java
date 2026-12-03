package com.lobosnocturnos.chat;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import net.minecraft.class_1011;
import net.minecraft.class_1044;
import net.minecraft.class_2960;
import net.minecraft.class_310;
import net.minecraft.class_634;
import net.minecraft.class_640;
import net.minecraft.class_8685;

/**
 * Foto de perfil = la cabeza de la skin que lleva el jugador (6.0.2). La cara sale de la textura que Minecraft usa
 * de verdad (la del jugador local, o la de alguien de la lista de conectados): capa base 8x8 (opaca) y la capa del
 * sombrero encima, escalada sin suavizar a 64x64 y en PNG.
 *
 *   - La propia se sube a media.py (POST /media/api/cara) firmada con el permiso "media" del worker (solo la suya)
 *     al entrar al juego y cuando cambia (hash del PNG). Se mira cada 2 s qué textura usa Minecraft para ti: una
 *     skin cambiada en caliente (SkinsRestorer y similares rehacen la entrada de la lista) se nota sola.
 *   - La op del puente «cara {nick}» la devuelve al momento (data:image/png) para la web dentro del juego, si es el
 *     propio jugador o alguien conectado; si no, {cara:null} y la web va a /media/api/cara/<nick>.png.
 *
 * Hilos: la textura vive en la GPU, así que leer sus píxeles (una copia de 64x64, una vez por skin) es lo único que
 * pasa en el hilo del cliente; componer, escalar, codificar el PNG, el hash y la subida van en el hilo «Lobos-cara».
 */
public final class MiCara {
   public static final int LADO = 64;
   static final String URL_SUBIR = "https://lobosmon.es/media/api/cara";
   private static final Pattern NICK = Pattern.compile("[A-Za-z0-9_]{2,16}");
   private static final long[] ESPERAS = {60_000L, 300_000L, 1_800_000L};
   private static final int MAX_MEMORIA = 300;

   private static final ExecutorService HILO = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "Lobos-cara");
      t.setDaemon(true);
      return t;
   });
   private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
   /** textura (id) -> data:image/png;base64 de su cara (op «cara»). */
   private static final ConcurrentHashMap<String, String> MEMORIA = new ConcurrentHashMap<>();

   // solo hilo del cliente
   private static int cuenta;
   private static String vista;   // textura del último vistazo
   private static String leida;   // textura de la que salió la última cara mandada a subir
   // hilo «Lobos-cara» (y el reinicio al entrar)
   private static volatile String subida; // hash del último PNG que media.py aceptó en esta conexión
   private static volatile long esperarHasta;
   private static volatile int fallos;

   private MiCara() {
   }

   // ---------------------------------------------------------------- la propia: mirar y subir

   /** Al entrar a un servidor: se vuelve a subir la cara (media.py no la reescribe si es la misma). */
   public static void entrar() {
      HILO.execute(() -> {
         subida = null;
         fallos = 0;
         esperarHasta = 0L;
      });
      class_310.method_1551().execute(() -> {
         vista = null;
         leida = null;
      });
   }

   /** Al salir: olvida las caras de los demás (la próxima vez se leen de sus texturas). */
   public static void salir() {
      MEMORIA.clear();
   }

   /** Tick del cliente: cada 40 ticks mira qué textura de skin usa Minecraft para ti. */
   public static void tick(class_310 mc) {
      if (++cuenta % 40 != 0 || mc.field_1724 == null || !com.lobosnocturnos.nucleo.Privacidad.puedeEnviar()) {
         return;
      }
      class_8685 skin = mc.field_1724.method_52814();
      String id = skin == null || skin.comp_1626() == null ? null : skin.comp_1626().toString();
      if (id == null) {
         return;
      }
      if (!id.equals(vista)) {
         vista = id; // recién cambiada: se espera un vistazo más (la skin real llega poco después de la de reserva)
         return;
      }
      if (id.equals(leida) || System.currentTimeMillis() < esperarHasta) {
         return;
      }
      Cara c = leer(mc, skin.comp_1626());
      if (c == null) {
         return; // textura aún sin cargar: se prueba en el siguiente vistazo
      }
      leida = id;
      String nick = mc.method_1548().method_1676();
      HILO.execute(() -> {
         try {
            byte[] png = png(c.componer(), LADO);
            MEMORIA.put(id, dataUrl(png));
            String hash = hash(png);
            if (!hash.equals(subida)) {
               subir(nick, png, hash);
            }
         } catch (Throwable e) {
            System.err.println("[Lobos] No se pudo preparar la cara: " + e);
         }
      });
   }

   /** Solo en «Lobos-cara». */
   private static void subir(String nick, byte[] png, String hash) {
      String motivo;
      try {
         JsonObject tok = Medios.permisoSubida();
         if (!tok.has("token")) {
            // no es miembro, está bloqueado o el worker no da permiso: no se insiste en esta conexión
            esperarHasta = Long.MAX_VALUE;
            return;
         }
         HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(URL_SUBIR))
            .header("Authorization", "Bearer " + tok.get("token").getAsString())
            .header("Content-Type", "image/png")
            .header("X-Nick", nick)
            .timeout(Duration.ofSeconds(15))
            .POST(HttpRequest.BodyPublishers.ofByteArray(png)).build(), HttpResponse.BodyHandlers.ofString());
         if (r.statusCode() == 200 && JsonParser.parseString(r.body()).getAsJsonObject().has("etag")) {
            subida = hash;
            fallos = 0;
            return;
         }
         motivo = "HTTP " + r.statusCode();
      } catch (Exception e) {
         motivo = "sin conexión";
      }
      int n = fallos++;
      esperarHasta = System.currentTimeMillis() + ESPERAS[Math.min(n, ESPERAS.length - 1)];
      class_310.method_1551().execute(() -> leida = null); // tras la espera se vuelve a leer y a probar
      if (n == 0) {
         System.err.println("[Lobos] No se pudo subir la cara (" + motivo + "); se reintentará más tarde.");
      }
   }

   // ---------------------------------------------------------------- op del puente «cara {nick}»

   /**
    * En el hilo del cliente. {nick, cara:"data:image/png;base64,…"} si es el propio jugador o alguien de la lista de
    * conectados; {nick, cara:null} si no (la web pide entonces /media/api/cara/<nick>.png). JsonObject ya, o un
    * CompletableFuture si hay que codificar el PNG.
    */
   public static Object cara(String nick) {
      JsonObject r = new JsonObject();
      r.addProperty("nick", nick);
      class_310 mc = class_310.method_1551();
      class_8685 skin = skinDe(mc, nick);
      if (skin == null || skin.comp_1626() == null) {
         r.add("cara", JsonNull.INSTANCE);
         return r;
      }
      String id = skin.comp_1626().toString();
      String hecha = MEMORIA.get(id);
      if (hecha != null) {
         r.addProperty("cara", hecha);
         return r;
      }
      Cara c = leer(mc, skin.comp_1626());
      if (c == null) {
         r.add("cara", JsonNull.INSTANCE);
         return r;
      }
      return CompletableFuture.supplyAsync(() -> {
         String d = dataUrl(png(c.componer(), LADO));
         if (MEMORIA.size() >= MAX_MEMORIA) {
            MEMORIA.clear();
         }
         MEMORIA.put(id, d);
         r.addProperty("cara", d);
         return (JsonElement) r;
      }, HILO);
   }

   /** El propio jugador (su skin del momento) o alguien de la lista de conectados; null si no está. */
   static class_8685 skinDe(class_310 mc, String nick) {
      if (nick == null || !NICK.matcher(nick).matches()) {
         return null;
      }
      if (mc.field_1724 != null && nick.equalsIgnoreCase(mc.method_1548().method_1676())) {
         return mc.field_1724.method_52814();
      }
      class_634 red = mc.method_1562();
      if (red == null) {
         return null;
      }
      class_640 e = red.method_2874(nick);
      if (e == null) {
         for (class_640 x : red.method_2880()) {
            if (x.method_2966() != null && nick.equalsIgnoreCase(x.method_2966().getName())) {
               e = x;
               break;
            }
         }
      }
      return e == null ? null : e.method_52810();
   }

   // ---------------------------------------------------------------- leer la textura (hilo del cliente)

   /** Píxeles de la cara (base y sombrero, ARGB) tal como están en la GPU, o null si la textura no vale aún. */
   private static Cara leer(class_310 mc, class_2960 tex) {
      if (!RenderSystem.isOnRenderThread()) {
         return null;
      }
      class_1044 t = mc.method_1531().method_4619(tex);
      if (t == null) {
         return null;
      }
      RenderSystem.bindTexture(t.method_4624());
      int w = GlStateManager._getTexLevelParameter(0x0DE1, 0, 0x1000); // GL_TEXTURE_2D, GL_TEXTURE_WIDTH
      int h = GlStateManager._getTexLevelParameter(0x0DE1, 0, 0x1001); // GL_TEXTURE_HEIGHT
      if (w < 64 || w > 1024 || w % 64 != 0 || h != w) {
         return null; // las de 64x32 ya llegan pasadas a 64x64; otra medida no es una skin
      }
      int s = w / 64;
      int n = 8 * s;
      int[] base = new int[n * n];
      int[] gorro = new int[n * n];
      try (class_1011 img = new class_1011(w, h, false)) {
         img.method_4327(0, false);
         for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
               base[y * n + x] = argb(img.method_4315(8 * s + x, 8 * s + y));
               gorro[y * n + x] = argb(img.method_4315(40 * s + x, 8 * s + y));
            }
         }
      }
      Cara c = new Cara(n, base, gorro);
      return c.vacia() ? null : c;
   }

   /** NativeImage guarda ABGR; aquí todo es ARGB. */
   static int argb(int abgr) {
      return (abgr & 0xFF00FF00) | ((abgr & 0xFF) << 16) | ((abgr >>> 16) & 0xFF);
   }

   // ---------------------------------------------------------------- componer y codificar (sin Minecraft)

   /** Cara de n x n (8 en una skin normal): base y sombrero en ARGB. */
   record Cara(int n, int[] base, int[] gorro) {
      /** Textura sin datos todavía (todo transparente): no se usa. */
      boolean vacia() {
         for (int p : this.base) {
            if ((p >>> 24) != 0) {
               return false;
            }
         }
         return true;
      }

      /** Base opaca y el sombrero encima con su transparencia, escalado sin suavizar a LADO x LADO. */
      int[] componer() {
         int[] cara = new int[this.n * this.n];
         for (int i = 0; i < cara.length; i++) {
            cara[i] = encima(this.base[i] | 0xFF000000, this.gorro[i]);
         }
         int[] r = new int[LADO * LADO];
         for (int y = 0; y < LADO; y++) {
            for (int x = 0; x < LADO; x++) {
               r[y * LADO + x] = cara[(y * this.n / LADO) * this.n + x * this.n / LADO];
            }
         }
         return r;
      }
   }

   /** a sobre b opaco (alfa normal). */
   static int encima(int fondo, int arriba) {
      int a = arriba >>> 24;
      if (a == 0) {
         return fondo;
      }
      if (a == 255) {
         return arriba;
      }
      int r = mezcla((arriba >> 16) & 0xFF, (fondo >> 16) & 0xFF, a);
      int g = mezcla((arriba >> 8) & 0xFF, (fondo >> 8) & 0xFF, a);
      int b = mezcla(arriba & 0xFF, fondo & 0xFF, a);
      return 0xFF000000 | r << 16 | g << 8 | b;
   }

   private static int mezcla(int c1, int c0, int a) {
      return (c1 * a + c0 * (255 - a) + 127) / 255;
   }

   /** PNG RGBA de lado x lado (sin AWT ni ImageIO: en macOS AWT junto a GLFW puede colgar el juego). */
   static byte[] png(int[] argb, int lado) {
      byte[] filas = new byte[lado * (1 + lado * 4)];
      int k = 0;
      for (int y = 0; y < lado; y++) {
         filas[k++] = 0; // sin filtro
         for (int x = 0; x < lado; x++) {
            int p = argb[y * lado + x];
            filas[k++] = (byte) (p >> 16);
            filas[k++] = (byte) (p >> 8);
            filas[k++] = (byte) p;
            filas[k++] = (byte) (p >>> 24);
         }
      }
      Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
      d.setInput(filas);
      d.finish();
      ByteArrayOutputStream z = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      while (!d.finished()) {
         z.write(buf, 0, d.deflate(buf));
      }
      d.end();
      ByteArrayOutputStream o = new ByteArrayOutputStream();
      o.writeBytes(new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
      byte[] ihdr = new byte[13];
      escribir32(ihdr, 0, lado);
      escribir32(ihdr, 4, lado);
      ihdr[8] = 8; // bits por canal
      ihdr[9] = 6; // RGBA
      trozo(o, "IHDR", ihdr);
      trozo(o, "IDAT", z.toByteArray());
      trozo(o, "IEND", new byte[0]);
      return o.toByteArray();
   }

   private static void trozo(ByteArrayOutputStream o, String tipo, byte[] datos) {
      byte[] t = tipo.getBytes(StandardCharsets.US_ASCII);
      byte[] largo = new byte[4];
      escribir32(largo, 0, datos.length);
      o.writeBytes(largo);
      o.writeBytes(t);
      o.writeBytes(datos);
      CRC32 crc = new CRC32();
      crc.update(t);
      crc.update(datos);
      byte[] c = new byte[4];
      escribir32(c, 0, (int) crc.getValue());
      o.writeBytes(c);
   }

   private static void escribir32(byte[] b, int i, int v) {
      b[i] = (byte) (v >>> 24);
      b[i + 1] = (byte) (v >>> 16);
      b[i + 2] = (byte) (v >>> 8);
      b[i + 3] = (byte) v;
   }

   static String dataUrl(byte[] png) {
      return "data:image/png;base64," + Base64.getEncoder().encodeToString(png);
   }

   static String hash(byte[] datos) {
      try {
         return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(datos)).toLowerCase(Locale.ROOT);
      } catch (Exception e) {
         return Integer.toHexString(java.util.Arrays.hashCode(datos));
      }
   }
}
