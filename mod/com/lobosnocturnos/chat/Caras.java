package com.lobosnocturnos.chat;

import com.mojang.authlib.GameProfile;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.minecraft.class_1011;
import net.minecraft.class_1043;
import net.minecraft.class_1068;
import net.minecraft.class_2631;
import net.minecraft.class_2960;
import net.minecraft.class_310;
import net.minecraft.class_332;
import net.minecraft.class_4844;
import net.minecraft.class_634;
import net.minecraft.class_640;
import net.minecraft.class_7532;
import net.minecraft.class_8685;

/**
 * Cabezas de jugador. Orden:
 *   0) el jugador local: su skin del momento (la misma que sube MiCara);
 *   1) tablist (skin real al instante si esta conectado en tu servidor);
 *   2) Mojang: perfil por nombre -> skin real (vale aunque este en otro mundo);
 *   3) si Mojang no da nada, cabeza por HTTP (minotar / mc-heads);
 *   4) mientras, Steve/Alex por defecto.
 * Las peticiones que fallan esperan 30 s, 2 min y 10 min antes de reintentar, y
 * despues se dejan (sin red no hay bucle de peticiones).
 */
public final class Caras {
   private static final int RES = 32;
   private static final Pattern NICK = Pattern.compile("[A-Za-z0-9_]{2,16}");
   private static final long[] ESPERAS = {30_000L, 120_000L, 600_000L};
   private static final String[] SERVICIOS = {
      "https://minotar.net/helm/%s/%d.png",
      "https://mc-heads.net/avatar/%s/%d",
   };

   private static final ConcurrentHashMap<String, class_2960> TEXTURAS = new ConcurrentHashMap<>(); // cabezas HTTP
   private static final ConcurrentHashMap<String, class_8685> SKINS = new ConcurrentHashMap<>();    // skins de Mojang
   private static final ConcurrentHashMap<String, class_8685> DEFECTO = new ConcurrentHashMap<>();  // Steve/Alex
   private static final ConcurrentHashMap<String, long[]> REINTENTO = new ConcurrentHashMap<>();   // {cuando, fallos}
   private static final Set<String> EN_CURSO = ConcurrentHashMap.newKeySet();
   private static final HttpClient HTTP = HttpClient.newBuilder()
      .connectTimeout(Duration.ofSeconds(6))
      .followRedirects(HttpClient.Redirect.NORMAL)
      .build();

   private Caras() {
   }

   /** Dibuja la cabeza y, si hace falta, la pide a Mojang/HTTP. */
   public static void dibujar(class_332 ctx, String nombre, int x, int y, int lado) {
      pintar(ctx, nombre, x, y, lado, true);
   }

   private static void pintar(class_332 ctx, String nombre, int x, int y, int lado, boolean pedir) {
      if (nombre == null || nombre.isBlank()) {
         return;
      }
      try {
         class_8685 viva = propia(nombre);
         if (viva == null) {
            viva = skinTablist(nombre);
         }
         if (viva != null) {
            class_7532.method_52722(ctx, viva, x, y, lado);
            return;
         }
         String clave = nombre.toLowerCase(Locale.ROOT);
         class_8685 mj = SKINS.get(clave);
         if (mj != null) {
            class_7532.method_52722(ctx, mj, x, y, lado);
            return;
         }
         class_2960 tex = TEXTURAS.get(clave);
         if (tex != null) {
            ctx.method_25293(tex, x, y, lado, lado, 0.0F, 0.0F, RES, RES, RES, RES);
            return;
         }
         if (pedir && !EN_CURSO.contains(clave) && !esperando(clave) && NICK.matcher(nombre).matches()) {
            pedir(nombre, clave);
         }
         class_8685 def = DEFECTO.computeIfAbsent(clave, k -> class_1068.method_4648(class_4844.method_43344(nombre)));
         class_7532.method_52722(ctx, def, x, y, lado);
      } catch (Throwable ignorado) {
         // una cabeza nunca debe tirar el render de la pantalla
      }
   }

   // nombre -> entrada del tablist (solo hilo de render); buscar por nombre en vanilla recorre la lista entera
   private static final HashMap<String, class_640> TABLIST = new HashMap<>();
   private static class_634 tablistRed;
   private static int tablistN = -1;
   private static long tablistMs = 0L;

   /** La skin que Minecraft usa ahora mismo para el jugador local (cambia en caliente con ella), si es él. */
   private static class_8685 propia(String nombre) {
      class_310 mc = class_310.method_1551();
      return mc != null && mc.field_1724 != null && nombre.equalsIgnoreCase(mc.method_1548().method_1676())
         ? mc.field_1724.method_52814() : null;
   }

   private static class_8685 skinTablist(String nombre) {
      class_310 mc = class_310.method_1551();
      class_634 red = mc == null ? null : mc.method_1562();
      if (red == null) {
         return null;
      }
      Collection<class_640> todos = red.method_2880();
      long ahora = System.currentTimeMillis();
      if (red != tablistRed || todos.size() != tablistN || ahora - tablistMs > 1000L) {
         TABLIST.clear();
         for (class_640 e : todos) {
            String n = e.method_2966() == null ? null : e.method_2966().getName();
            if (n != null) {
               TABLIST.putIfAbsent(n, e);
            }
         }
         tablistRed = red;
         tablistN = todos.size();
         tablistMs = ahora;
      }
      class_640 e = TABLIST.get(nombre);
      return e == null ? null : e.method_52810();
   }

   private static boolean esperando(String clave) {
      long[] r = REINTENTO.get(clave);
      return r != null && System.currentTimeMillis() < r[0];
   }

   private static void pedir(String nombre, String clave) {
      long[] r = REINTENTO.get(clave);
      if (r != null && System.currentTimeMillis() < r[0]) {
         return;
      }
      if (!com.lobosnocturnos.nucleo.Privacidad.puedeEnviar() || !EN_CURSO.add(clave)) {
         return;
      }
      class_310 mc = class_310.method_1551();
      try {
         class_2631.method_52580(nombre)
            .thenComposeAsync(opt -> opt != null && opt.isPresent()
                  ? mc.method_1582().method_52863((GameProfile) opt.get())
                  : CompletableFuture.completedFuture(null), mc)
            .whenComplete((tex, ex) -> {
               if (ex == null && tex != null) {
                  SKINS.put(clave, tex);
                  REINTENTO.remove(clave);
                  EN_CURSO.remove(clave);
               } else {
                  http(nombre, clave, 0); // Mojang no dio nada: prueba por HTTP
               }
            });
      } catch (Throwable e) {
         http(nombre, clave, 0);
      }
   }

   private static void http(String nombre, String clave, int i) {
      if (i >= SERVICIOS.length || !com.lobosnocturnos.nucleo.Privacidad.puedeEnviar()) {
         fallo(nombre, clave);
         return;
      }
      HttpRequest req;
      try {
         req = HttpRequest.newBuilder(URI.create(String.format(SERVICIOS[i], nombre, RES)))
            .timeout(Duration.ofSeconds(8)).header("User-Agent", "lobos-chat").GET().build();
      } catch (Throwable e) {
         fallo(nombre, clave);
         return;
      }
      HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofByteArray()).whenComplete((resp, ex) -> {
         if (ex != null || resp == null || resp.statusCode() != 200 || resp.body() == null || resp.body().length < 64) {
            http(nombre, clave, i + 1);
            return;
         }
         class_310 mc = class_310.method_1551();
         mc.execute(() -> {
            class_1011 img = null;
            try {
               img = class_1011.method_49277(resp.body());
               class_2960 id = mc.method_1531().method_4617("lobos_cabeza", new class_1043(img));
               class_2960 vieja = TEXTURAS.put(clave, id);
               if (vieja != null && !vieja.equals(id)) {
                  mc.method_1531().method_4615(vieja); // dos descargas del mismo nombre: libera la anterior
               }
               REINTENTO.remove(clave);
               EN_CURSO.remove(clave);
            } catch (Throwable e) {
               if (img != null) {
                  img.close();
               }
               http(nombre, clave, i + 1);
            }
         });
      });
   }

   private static void fallo(String nombre, String clave) {
      long[] r = REINTENTO.computeIfAbsent(clave, k -> new long[]{0L, 0L});
      int n = (int) r[1]++;
      r[0] = n < ESPERAS.length ? System.currentTimeMillis() + ESPERAS[n] : Long.MAX_VALUE;
      if (n == 0) {
         System.err.println("[Lobos] No se pudo cargar la cabeza de " + nombre + "; se reintentara mas tarde.");
      }
      EN_CURSO.remove(clave);
   }

   /** Al desconectar: libera las texturas descargadas y olvida el estado. */
   public static void limpiar() {
      class_310 mc = class_310.method_1551();
      if (mc != null) {
         for (class_2960 id : TEXTURAS.values()) {
            try {
               mc.method_1531().method_4615(id);
            } catch (Throwable ignorado) {
            }
         }
      }
      TEXTURAS.clear();
      TABLIST.clear();
      tablistRed = null;
      tablistN = -1;
      SKINS.clear();
      DEFECTO.clear();
      REINTENTO.clear();
      EN_CURSO.clear();
   }
}
