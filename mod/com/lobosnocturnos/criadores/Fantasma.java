package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.client.gui.PokemonGuiUtilsKt;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.pokemon.RenderablePokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.cobblemon.mod.common.util.math.QuaternionUtilsKt;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.class_1799;
import net.minecraft.class_332;
import net.minecraft.class_4587;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Dibuja en un hueco vacío la "sombra" (modelo 3D gris y translúcido) de la especie que falta,
 * con la misma transformación que usa Cobblemon para los huecos del PC. Si el render falla una
 * vez, se desactiva para no romper la pantalla.
 */
final class Fantasma {
   static boolean activo = true;
   private static boolean registrado;

   private static final Map<Integer, RenderablePokemon> modelos = new HashMap<>();
   private static final Map<Integer, FloatingState> estados = new HashMap<>();

   private Fantasma() {
   }

   /** @param sx, sy esquina superior izquierda del hueco (25x25). */
   static void dibujar(class_332 ctx, int dex, int sx, int sy) {
      if (!activo) {
         return;
      }
      try {
         RenderablePokemon r = modelos.get(dex);
         if (r == null) {
            Species s = PokemonSpecies.getByPokedexNumber(dex, "cobblemon");
            if (s == null) {
               return;
            }
            // 2-dic-2026: especies cuyo modelo depende de la forma (Lycanroc...) no tienen pose sin aspectos y Cobblemon
            // escribía el error en cada fotograma: se usan los aspectos de su forma por defecto (o de la primera)
            Set<String> asp = new java.util.HashSet<>();
            try {
               asp.addAll(s.getStandardForm().getAspects());
               if (asp.isEmpty() && !s.getForms().isEmpty()) {
                  asp.addAll(s.getForms().get(0).getAspects());
               }
            } catch (Throwable ignored) {
            }
            r = new RenderablePokemon(s, asp, class_1799.field_8037);
            modelos.put(dex, r);
         }
         FloatingState estado = estados.computeIfAbsent(dex, k -> new FloatingState()); // como el modo STATIC del PC
         class_4587 m = ctx.method_51448();
         com.lobosnocturnos.nucleo.PantallaFina.recortar(ctx, sx + 2, sy + 2, sx + 25 - 2, sy + 25 - 2);
         try {
            m.method_22903();
            try {
               m.method_22904(sx + 12.5, sy + 1.0, 0.0);
               m.method_22905(2.5F, 2.5F, 1.0F);
               // drawProfilePokemon hace rotation.conjugate() EN SITIO: con un cuaternión compartido cada sombra
               // invertía la orientación de la siguiente y "bailaban". Cuaternión nuevo en cada llamada, como StorageSlot.
               Quaternionf rot = QuaternionUtilsKt.fromEulerXYZDegrees(new Quaternionf(), new Vector3f(13.0F, 35.0F, 0.0F));
               PokemonGuiUtilsKt.drawProfilePokemon(r, m, rot, PoseType.PROFILE, estado, 0.0F, 4.5F, true, true,
                  0.30F, 0.30F, 0.38F, 1.0F, 0.0F, 0.0F);
            } finally {
               m.method_22909();
            }
         } finally {
            ctx.method_44380();
         }
         ctx.method_51452(); // vuelca lo dibujado por si el render lo dejó en cola
         if (!registrado) {
            registrado = true;
            System.out.println("[Lobos] Sombra dibujada (dex " + dex + ", " + r.getSpecies().getName() + ")");
         }
      } catch (Throwable t) {
         activo = false;
         System.err.println("[Lobos] Sombras de la Dex desactivadas: " + t);
      }
   }

   private static boolean retratoRoto;

   /**
    * El modelo de la especie a todo color en un cuadro de tam×tam (tarjeta de la crianza en marcha de la barra).
    * false si no se pudo pintar (quien llama pone un icono en su lugar).
    */
   static boolean retrato(class_332 ctx, int dex, int x, int y, int tam) {
      if (retratoRoto || dex <= 0) {
         return false;
      }
      try {
         RenderablePokemon r = modelos.get(dex);
         if (r == null) {
            Species s = PokemonSpecies.getByPokedexNumber(dex, "cobblemon");
            if (s == null) {
               return false;
            }
            Set<String> asp = new java.util.HashSet<>();
            try {
               asp.addAll(s.getStandardForm().getAspects());
               if (asp.isEmpty() && !s.getForms().isEmpty()) {
                  asp.addAll(s.getForms().get(0).getAspects());
               }
            } catch (Throwable ignored) {
            }
            r = new RenderablePokemon(s, asp, class_1799.field_8037);
            modelos.put(dex, r);
         }
         FloatingState estado = estados.computeIfAbsent(-dex, k -> new FloatingState());
         class_4587 m = ctx.method_51448();
         com.lobosnocturnos.nucleo.PantallaFina.recortar(ctx, x, y, x + tam, y + tam);
         try {
            m.method_22903();
            try {
               m.method_22904(x + tam / 2.0, y + tam * 0.04, 0.0);
               float e = 2.5F * tam / 25F;
               m.method_22905(e, e, 1.0F);
               Quaternionf rot = QuaternionUtilsKt.fromEulerXYZDegrees(new Quaternionf(), new Vector3f(13.0F, 35.0F, 0.0F));
               PokemonGuiUtilsKt.drawProfilePokemon(r, m, rot, PoseType.PROFILE, estado, 0.0F, 4.5F, true, true,
                  1.0F, 1.0F, 1.0F, 1.0F, 0.0F, 0.0F);
            } finally {
               m.method_22909();
            }
         } finally {
            ctx.method_44380();
         }
         ctx.method_51452();
         return true;
      } catch (Throwable t) {
         retratoRoto = true;
         System.err.println("[Lobos] Retrato de la crianza desactivado: " + t);
         return false;
      }
   }
}
