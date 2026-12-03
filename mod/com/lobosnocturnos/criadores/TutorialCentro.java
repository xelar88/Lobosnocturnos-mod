package com.lobosnocturnos.criadores;

import com.lobosnocturnos.nucleo.Tutorial;
import com.lobosnocturnos.nucleo.Tutorial.Paso;
import java.util.List;

/**
 * Visita guiada del Centro de crianza (3-dic-2026): cada paso abre la pestaña de la que habla. Sale sola la primera vez
 * que se abre el Centro; se repite con «Visita guiada» de la barra lateral.
 */
final class TutorialCentro {
   static final List<Paso> PASOS = List.of(
      new Paso("c-lado", "Centro de crianza", "Cuatro pestañas (teclas 1 a 4): Mapa, Criadero, Plan y Filtros. Todo trabaja "
         + "con lo que tienes en el PC y nunca libera nada.", () -> Centro.irA(Centro.Pestana.MAPA)),
      new Paso("c-mapa", "Mapa", "Las secciones de tu PC: Dex viva, legendarios, especiales, CRIANZA, REPETIDOS, COMP y PLAN. "
         + "Elige cuántas cajas tiene cada una y aplica: lo ves antes y se puede deshacer. Las cajas PLAN son para tus planes "
         + "de crianza.", () -> Centro.irA(Centro.Pestana.MAPA)),
      new Paso("c-criadero", "Criadero", "Elige un Pokémon (sale el que tenías marcado en el PC): sus grupos huevo, cuántos "
         + "salen macho o hembra y qué Pokémon de tu PC pueden criar con él. Los bebés (Togepi, Pichu…) no crían hasta "
         + "evolucionar.", () -> Centro.irA(Centro.Pestana.CRIADERO)),
      new Paso("c-plan", "Plan", "Dile qué quieres criar: especie, qué IVs a 31, naturaleza y habilidad oculta. «Calcular plan» "
         + "te da los cruces con Pokémon de tu PC y qué objeto lleva cada padre (brazalete o Piedra eterna).",
         () -> Centro.irA(Centro.Pestana.PLAN)),
      new Paso("c-seguir", "Seguir en el PC", "Marca el plan en tu PC: cada pareja sale de un color, con el objeto que hay que "
         + "darle y el sexo que tiene que salir la cría (♀ o ♂). Se va siguiendo solo.", () -> Centro.irA(Centro.Pestana.PLAN)),
      new Paso("c-preparar", "Preparar caja", "Junta a todos los padres del plan en una caja PLAN (o en una libre), ordenados "
         + "por parejas. Antes te enseña cómo queda.", () -> Centro.irA(Centro.Pestana.PLAN)),
      new Paso("c-guardados", "Planes guardados", "Puedes tener varios planes y seguir cualquiera otro día. El que está en "
         + "marcha enseña su progreso; los de prueba se borran con la × (te pide confirmarlo).",
         () -> Centro.irA(Centro.Pestana.PLAN)),
      new Paso("c-eclosion", "Al eclosionar", "Cuando nace una cría (también con /hatch) se mira si es la del cruce: te avisa "
         + "en el chat, marca el cruce como hecho y sube el progreso. Al meterla en el PC toma el color y el objeto de su "
         + "siguiente pareja.", () -> Centro.irA(Centro.Pestana.PLAN)),
      new Paso("c-filtros", "Filtros", "Filtros de criador: stats a 31 o mínimo de IVs perfectos, grupo huevo, naturaleza, sexo, habilidad oculta, "
         + "shiny o con objeto. Se suman entre sí y resaltan en la "
         + "rejilla del PC lo que te sirve.", () -> Centro.irA(Centro.Pestana.FILTROS)));

   private TutorialCentro() {
   }

   static void empezar(boolean aunqueVisto) {
      if (Tutorial.activo() || (!aunqueVisto && Config.actual.tutorialCentroVisto)) {
         return;
      }
      Tutorial.empezar(PASOS, () -> {
         Config.actual.tutorialCentroVisto = true;
         Config.guardar();
         Centro.irA(Centro.Pestana.PLAN);
      });
   }
}
