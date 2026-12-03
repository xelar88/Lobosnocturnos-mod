package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.util.List;
import java.util.Locale;

/**
 * Lo que la búsqueda y los filtros necesitan saber de un Pokémon, en datos simples (2-dic-2026). En el juego lo da
 * un Pokemon de Cobblemon (de); en el banco de pruebas (pruebas/pc), Pokémon simulados sin abrir Minecraft.
 */
interface Ficha {
   /** Nombre de la especie como se ve en el juego (traducido). */
   String nombre();

   /** Nombre interno de la especie ("charmander"); puede coincidir con el traducido. */
   String especie();

   /** Mote o null. */
   String mote();

   int dex();

   int nivel();

   boolean shiny();

   Gender sexo();

   boolean oculta();

   boolean legendario();

   boolean ditto();

   float escala();

   /** Cuántos IVs a 31. */
   int perfectos();

   /** Máscara de IVs a 31 (bit i = Criterio.SEIS[i]). */
   int mascara31();

   /** Grupos huevo en minúsculas ("dragon", "field"...); Ditto = ["ditto"]. */
   List<String> grupos();

   /** Tipos en inglés y minúsculas ("fire"); el segundo puede ser null. */
   String tipo1();

   String tipo2();

   /** Naturaleza: nombre en español (o el id si no hay traducción) y el id corto ("adamant"). */
   String naturaleza();

   String naturalezaId();

   /** Clave de la naturaleza para los filtros ("cobblemon:adamant"). */
   String naturalezaClave();

   boolean conObjeto();

   static Ficha de(Pokemon p) {
      return new DePokemon(p);
   }

   /** La ficha de un Pokémon del juego: cada dato se lee al pedirlo (la búsqueda casi nunca los necesita todos). */
   record DePokemon(Pokemon p) implements Ficha {
      @Override
      public String nombre() {
         return Criterio.nombre(this.p);
      }

      @Override
      public String especie() {
         return this.p.getSpecies().getName();
      }

      @Override
      public String mote() {
         return this.p.getNickname() == null ? null : this.p.getNickname().getString();
      }

      @Override
      public int dex() {
         return Criterio.dex(this.p);
      }

      @Override
      public int nivel() {
         return this.p.getLevel();
      }

      @Override
      public boolean shiny() {
         return this.p.getShiny();
      }

      @Override
      public Gender sexo() {
         return this.p.getGender();
      }

      @Override
      public boolean oculta() {
         return Crianza.oculta(this.p);
      }

      @Override
      public boolean legendario() {
         return Mapa.esLegendario(Criterio.dex(this.p));
      }

      @Override
      public boolean ditto() {
         return Crianza.esDitto(this.p);
      }

      @Override
      public float escala() {
         return this.p.getScaleModifier();
      }

      @Override
      public int perfectos() {
         return Criterio.perfectos(this.p);
      }

      @Override
      public int mascara31() {
         return Criterio.mascara31(this.p);
      }

      @Override
      public List<String> grupos() {
         return Crianza.esDitto(this.p) ? List.of("ditto") : Crianza.grupos(this.p);
      }

      @Override
      public String tipo1() {
         return this.p.getPrimaryType().getName().toLowerCase(Locale.ROOT);
      }

      @Override
      public String tipo2() {
         return this.p.getSecondaryType() == null ? null : this.p.getSecondaryType().getName().toLowerCase(Locale.ROOT);
      }

      @Override
      public String naturaleza() {
         return this.p.getNature() == null ? "" : Crianza.naturaleza(this.p);
      }

      @Override
      public String naturalezaId() {
         return this.p.getNature() == null ? "" : this.p.getNature().getName().method_12832();
      }

      @Override
      public String naturalezaClave() {
         return this.p.getNature() == null ? null : Filtros.clave(this.p.getNature());
      }

      @Override
      public boolean conObjeto() {
         return !this.p.heldItem().method_7960();
      }
   }
}
