package com.lobosnocturnos.criadores;

import com.lobosnocturnos.nucleo.Tutorial;
import com.lobosnocturnos.nucleo.Tutorial.Paso;
import java.util.List;

/**
 * Visita guiada del PC del clan: la barra de arriba del PC, sus botones, los desplegables y el panel de cajas. Sale
 * sola la primera vez que se abre el PC con la app; se repite pulsando el lobo de la barra o desde Ajustes.
 */
final class TutorialPc {
   static final List<Paso> PASOS = List.of(
      new Paso("dock", "El PC del clan", "Encima de tu PC tienes la barra de Lobos Nocturnos: buscador, filtros y los botones "
         + "para poner orden. Si la ventana es muy baja, se recoge en un botón con el lobo."),
      new Paso("buscador", "Buscador", "Escribe lo que buscas (o pulsa Ctrl F): un nombre, shiny, macho, 5x31, ata31, oculta, "
         + "grupo:dragon, tipo:fuego, nat:firme, nv>50, grande... Un espacio suma condiciones, \" o \" da alternativas y un - "
         + "delante excluye. Debajo ves cuántos cumplen y en cuántas cajas."),
      new Paso("traer", "Traer aquí", "Con algo escrito en el buscador, «Traer aquí» (o Enter) trae a la caja que estás mirando "
         + "lo que has encontrado, si cabe. Así juntas en un momento todos los de una especie o los que vas a criar."),
      new Paso("filtros", "Filtros", "El mínimo de IVs a 31, las stats que deben estar a 31, shiny y con objeto. El número "
         + "del botón dice cuántos filtros tienes puestos."),
      new Paso("guardadas", "Guardadas", "Tus búsquedas guardadas y tus categorías. Desde aquí guardas la búsqueda escrita o "
         + "traes a esta caja lo que has encontrado (Juntar aquí)."),
      new Paso("cajas", "Cajas", "Junto al PC, todas tus cajas por sección (lado y tamaño en Ajustes y arrastrando sus bordes; » o B lo ocultan). Pulsa una para ir; con clic derecho la bloqueas "
         + "y nada entra ni sale de ella. Arrástrala (o usa sus flechas) para cambiarla de sitio dentro de su sección: "
         + "antes ves cómo quedará. El número morado dice cuántos de lo buscado hay dentro."),
      new Paso("organizar", "Organizar", "Coloca todo el PC según el mapa del clan: Dex viva, legendarios, especiales, crianza, "
         + "repetidos y competitivos. Primero ves cómo quedará. Nunca se libera nada y se puede deshacer."),
      new Paso("capturas", "Capturas", "Lleva a su sección lo que has capturado desde la última vez, solo cuando lo pulsas. El número rosa dice "
         + "cuántas capturas hay sin colocar."),
      new Paso("ordenar", "Ordenar", "Pon en orden una caja o las cajas libres por uno o dos criterios. Con Ctrl+clic en los huecos "
         + "eliges varios Pokémon y luego los traes juntos a otra caja."),
      new Paso("deshacer", "Deshacer", "Devuelve a su sitio lo último que movió el PC del clan."),
      new Paso("centro", "Crianza", "El Centro de crianza: mapa del clan, criadero con las parejas que pueden criar, plan de "
         + "cruces y filtros de criador. Con una crianza en marcha, a la derecha de la barra ves cómo va. La primera vez que lo "
         + "abras te enseña cómo se usa."),
      new Paso("afk", "AFK", "Te pone AFK con el comando del servidor."),
      new Paso("ajustes", "Ajustes", "Todos los ajustes de Lobos Nocturnos; se abren en los del PC: insignias de IVs, ficha de cría, "
         + "capturas, herencia y esta visita."));

   private TutorialPc() {
   }

   static void empezar(boolean aunqueVisto) {
      if (Tutorial.activo() || (!aunqueVisto && Config.actual.tutorialPcVisto)) {
         return;
      }
      Tutorial.empezar(PASOS, () -> {
         Config.actual.tutorialPcVisto = true;
         Config.guardar();
      });
   }
}
