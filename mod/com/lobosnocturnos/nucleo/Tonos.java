package com.lobosnocturnos.nucleo;

import net.minecraft.class_1109;
import net.minecraft.class_2960;
import net.minecraft.class_310;
import net.minecraft.class_3414;
import net.minecraft.class_7923;

/**
 * Tonos de aviso: cortos y suaves, sacados de los sonidos que ya trae el juego (sin
 * audio propio dentro del jar). Los de Pokemon son de Cobblemon; si no esta cargado
 * suena el de respaldo vanilla.
 */
public final class Tonos {
   private record Tono(String nombre, String ns, String ruta, float tono, float vol, String respaldo) {
   }

   private static final Tono[] TONOS = {
      new Tono("Campanita", "minecraft", "block.note_block.bell", 1.2F, 0.5F, null),
      new Tono("Carillón", "minecraft", "block.note_block.chime", 1.0F, 0.5F, null),
      new Tono("Xilófono", "minecraft", "block.note_block.xylophone", 1.4F, 0.5F, null),
      new Tono("Arpa", "minecraft", "block.note_block.harp", 1.5F, 0.5F, null),
      new Tono("Pling", "minecraft", "block.note_block.pling", 1.0F, 0.45F, null),
      new Tono("Amatista", "minecraft", "block.amethyst_block.chime", 1.0F, 0.9F, null),
      new Tono("Orbe", "minecraft", "entity.experience_orb.pickup", 1.0F, 0.5F, null),
      new Tono("PC Pokémon", "cobblemon", "pc.on", 1.0F, 0.5F, "block.note_block.pling"),
      new Tono("Pokédex", "cobblemon", "item.pokedex.open", 1.0F, 0.65F, "entity.experience_orb.pickup"),
      new Tono("Clic Pokédex", "cobblemon", "item.pokedex.click", 1.0F, 0.45F, "block.note_block.bell"),
      new Tono("Poké Ball", "cobblemon", "poke_ball.open", 1.0F, 0.6F, "block.note_block.chime"),
      new Tono("Captura", "cobblemon", "poke_ball.capture_succeeded", 1.0F, 0.7F, "entity.player.levelup"),
      new Tono("Subida de nivel", "cobblemon", "gui.levelup", 1.0F, 0.6F, "entity.player.levelup"),
      new Tono("Evolución", "cobblemon", "evolution.notification", 1.0F, 0.6F, "block.amethyst_block.chime"),
      new Tono("Pikachu", "cobblemon", "pokemon.pikachu.cry", 1.0F, 0.55F, "block.note_block.bell"),
   };

   /** Indices por defecto: los sonidos que tenia cada canal antes de poder elegir. */
   public static final int PC = 7, POKEDEX = 8, CLIC_POKEDEX = 9, CAPTURA = 11, SUBIDA = 12;

   private Tonos() {
   }

   public static int cuantos() {
      return TONOS.length;
   }

   public static String nombre(int i) {
      return TONOS[valido(i)].nombre;
   }

   public static int valido(int i) {
      return i < 0 || i >= TONOS.length ? 0 : i;
   }

   /** Suena el tono i al volumen general por el propio del aviso (0..100). */
   public static void sonar(int i, int volAviso) {
      class_310 mc = class_310.method_1551();
      if (mc == null) {
         return;
      }
      Tono t = TONOS[valido(i)];
      float vol = t.vol * Preferencias.volumen() / 100F * volAviso / 100F;
      if (vol <= 0F) {
         return;
      }
      mc.execute(() -> {
         class_3414 s = registrado(t.ns, t.ruta);
         if (s == null && t.respaldo != null) {
            s = registrado("minecraft", t.respaldo);
         }
         if (s != null) {
            try {
               mc.method_1483().method_4873(class_1109.method_4757(s, t.tono, vol));
            } catch (Throwable ignorado) {
            }
         }
      });
   }

   private static class_3414 registrado(String ns, String ruta) {
      try {
         return class_7923.field_41172.method_10223(class_2960.method_60655(ns, ruta));
      } catch (Throwable e) {
         return null;
      }
   }
}
