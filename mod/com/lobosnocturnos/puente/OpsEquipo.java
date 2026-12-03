package com.lobosnocturnos.puente;

import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.class_1799;
import net.minecraft.class_310;
import net.minecraft.class_7923;

/**
 * equipo.leer (6.0.6): los seis del equipo del jugador, tal como los tiene el cliente, para el analizador de equipos
 * de la wiki (docs/rediseno/v3/22-torneos-y-analizador.md). Solo lectura, papel app. Ids en minúscula, como la wiki:
 * especie (garchomp), forma (mega, alola… o null), habilidad, objeto (cobblemon:leftovers), naturaleza, movimientos,
 * IVs y EVs. Lo que el cliente no sepa sale null y la web lo deja como está.
 */
public final class OpsEquipo {
   private static final Stats[] SEIS = {Stats.HP, Stats.ATTACK, Stats.DEFENCE, Stats.SPECIAL_ATTACK, Stats.SPECIAL_DEFENCE, Stats.SPEED};
   private static final String[] CLAVE = {"hp", "atk", "def", "spa", "spd", "spe"};

   private OpsEquipo() {
   }

   static void registrar() {
      Ops.registrar(Op.de("equipo.leer", 1, Op.Efecto.L, "lectura", (a, c) -> leer()));
   }

   private static JsonObject leer() {
      class_310 mc = class_310.method_1551();
      if (mc.field_1724 == null) {
         throw new ErrorPuente("sin_mundo", "");
      }
      JsonArray lista = new JsonArray();
      try {
         for (Pokemon p : CobblemonClient.INSTANCE.getStorage().getParty().getSlots()) {
            if (p != null) {
               lista.add(ficha(p));
            }
         }
      } catch (ErrorPuente e) {
         throw e;
      } catch (Throwable t) {
         throw ErrorPuente.noDisponible("equipo");
      }
      JsonObject r = new JsonObject();
      r.add("equipo", lista);
      return r;
   }

   private static JsonObject ficha(Pokemon p) {
      JsonObject o = new JsonObject();
      o.addProperty("especie", p.getSpecies().getResourceIdentifier().method_12832());
      try {
         String forma = p.getForm().getName();
         o.addProperty("forma", forma == null || forma.isBlank() || forma.equalsIgnoreCase("normal") ? null
            : forma.toLowerCase(java.util.Locale.ROOT).replace(' ', '-').replace('_', '-'));
      } catch (Throwable t) {
         o.add("forma", null);
      }
      o.addProperty("nivel", p.getLevel());
      o.addProperty("shiny", p.getShiny());
      texto(o, "mote", () -> p.getNickname() == null ? null : p.getNickname().getString());
      texto(o, "genero", () -> String.valueOf(p.getGender()).toLowerCase(java.util.Locale.ROOT));
      texto(o, "naturaleza", () -> p.getNature().getName().method_12832());
      texto(o, "habilidad", () -> p.getAbility().getName().toLowerCase(java.util.Locale.ROOT));
      texto(o, "objeto", () -> {
         class_1799 st = p.heldItem();
         return st == null || st.method_7960() ? null : class_7923.field_41178.method_10221(st.method_7909()).toString();
      });
      JsonArray movs = new JsonArray();
      try {
         for (Move m : p.getMoveSet().getMoves()) {
            if (m != null) {
               movs.add(m.getName().toLowerCase(java.util.Locale.ROOT));
            }
         }
      } catch (Throwable ignored) {
      }
      o.add("movimientos", movs);
      JsonObject ivs = new JsonObject();
      JsonObject evs = new JsonObject();
      for (int i = 0; i < 6; i++) {
         final int k = i;
         try {
            ivs.addProperty(CLAVE[k], p.getIvs().getOrDefault(SEIS[k]));
         } catch (Throwable ignored) {
         }
         try {
            evs.addProperty(CLAVE[k], p.getEvs().getOrDefault(SEIS[k]));
         } catch (Throwable ignored) {
         }
      }
      o.add("ivs", ivs);
      o.add("evs", evs.size() == 6 ? evs : null);
      return o;
   }

   private interface Lector {
      String leer() throws Throwable;
   }

   private static void texto(JsonObject o, String k, Lector f) {
      try {
         String v = f.leer();
         if (v == null || v.isBlank()) {
            o.add(k, null);
         } else {
            o.addProperty(k, v.length() > 64 ? v.substring(0, 64) : v);
         }
      } catch (Throwable t) {
         o.add(k, null);
      }
   }
}
