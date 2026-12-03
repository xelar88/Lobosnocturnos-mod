package com.lobosnocturnos.puente;

import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Locale;
import net.minecraft.class_310;

/**
 * pc.leer (6.0.6): los Pokémon del PC (el que el cliente tiene sincronizado: hace falta haberlo abierto una vez en la
 * sesión) y del equipo, para la calculadora de crianza de la wiki y la vista Mi PC. Solo lectura, papel app.
 * Por Pokémon: caja (0 = equipo), hueco, especie, forma, nivel, sexo (M/F/vacío), naturaleza, habilidad, shiny e IVs.
 */
public final class OpsPc {
   private static final Stats[] SEIS = {Stats.HP, Stats.ATTACK, Stats.DEFENCE, Stats.SPECIAL_ATTACK, Stats.SPECIAL_DEFENCE, Stats.SPEED};
   private static final String[] CLAVE = {"hp", "atk", "def", "spa", "spd", "spe"};
   private static final int MAX = 3000;

   private OpsPc() {
   }

   static void registrar() {
      Ops.registrar(Op.de("pc.leer", 1, Op.Efecto.L, "lectura", (a, c) -> leer()));
   }

   private static JsonObject leer() {
      if (class_310.method_1551().field_1724 == null) {
         throw new ErrorPuente("sin_mundo", "");
      }
      JsonArray lista = new JsonArray();
      int cajas = 0;
      boolean hayPc = false;
      try {
         List<Pokemon> equipo = CobblemonClient.INSTANCE.getStorage().getParty().getSlots();
         for (int h = 0; h < equipo.size(); h++) {
            if (equipo.get(h) != null) {
               lista.add(ficha(equipo.get(h), 0, h + 1));
            }
         }
         for (ClientPC pc : CobblemonClient.INSTANCE.getStorage().getPcStores().values()) {
            if (pc == null) {
               continue;
            }
            hayPc = true;
            List<ClientBox> bs = pc.getBoxes();
            cajas = Math.max(cajas, bs.size());
            for (int c = 0; c < bs.size() && lista.size() < MAX; c++) {
               List<Pokemon> slots = bs.get(c).getSlots();
               for (int h = 0; h < slots.size() && lista.size() < MAX; h++) {
                  if (slots.get(h) != null) {
                     lista.add(ficha(slots.get(h), c + 1, h + 1));
                  }
               }
            }
            break; // el PC del jugador (el cliente solo guarda el suyo)
         }
      } catch (Throwable t) {
         throw ErrorPuente.noDisponible("pc");
      }
      JsonObject r = new JsonObject();
      r.addProperty("pc", hayPc); // false: aún no se ha abierto el PC en esta sesión (solo va el equipo)
      r.addProperty("cajas", cajas);
      r.add("pokemon", lista);
      return r;
   }

   private static JsonObject ficha(Pokemon p, int caja, int hueco) {
      JsonObject o = new JsonObject();
      o.addProperty("caja", caja);
      o.addProperty("hueco", hueco);
      o.addProperty("especie", p.getSpecies().getResourceIdentifier().method_12832());
      try {
         String f = p.getForm().getName();
         if (f != null && !f.isBlank() && !f.equalsIgnoreCase("normal")) {
            o.addProperty("forma", f.toLowerCase(Locale.ROOT).replace(' ', '-').replace('_', '-'));
         }
      } catch (Throwable ignored) {
      }
      o.addProperty("nivel", p.getLevel());
      Gender g = p.getGender();
      o.addProperty("sexo", g == Gender.MALE ? "M" : g == Gender.FEMALE ? "F" : "");
      o.addProperty("shiny", p.getShiny());
      try {
         o.addProperty("naturaleza", p.getNature().getName().method_12832());
      } catch (Throwable ignored) {
      }
      try {
         o.addProperty("habilidad", p.getAbility().getName().toLowerCase(Locale.ROOT));
      } catch (Throwable ignored) {
      }
      JsonObject ivs = new JsonObject();
      for (int i = 0; i < 6; i++) {
         try {
            ivs.addProperty(CLAVE[i], p.getIvs().getOrDefault(SEIS[i]));
         } catch (Throwable ignored) {
         }
      }
      o.add("ivs", ivs);
      return o;
   }
}
