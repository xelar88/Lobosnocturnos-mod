import { el } from './dom.js';

/**
 * pestanas({ opciones: [{ id, rotulo, deshabilitada }], activa, forma: 'linea'|'segmento'|'vertical', etiqueta, alCambiar })
 * Teclado: flechas mueven, Inicio/Fin saltan, Enter o Espacio activan. Solo la activa entra en el orden de Tab.
 */
export function pestanas({ opciones, activa, forma = 'linea', etiqueta, alCambiar }) {
  const lista = el('div', {
    class: ['pest', forma !== 'linea' && `pest--${forma}`], role: 'tablist', 'aria-label': etiqueta,
    'aria-orientation': forma === 'vertical' ? 'vertical' : 'horizontal',
  });
  const botones = opciones.map((op) => el('button', {
    class: 'pest__op', type: 'button', role: 'tab', 'data-id': op.id, text: op.rotulo,
    'aria-disabled': op.deshabilitada ? 'true' : null,
  }));
  function elegir(id, avisar) {
    for (const b of botones) {
      const si = b.dataset.id === id;
      b.setAttribute('aria-selected', String(si));
      b.tabIndex = si ? 0 : -1;
    }
    if (avisar && alCambiar) alCambiar(id);
  }
  lista.addEventListener('click', (e) => {
    const b = e.target.closest('.pest__op');
    if (b && b.getAttribute('aria-disabled') !== 'true') elegir(b.dataset.id, true);
  });
  lista.addEventListener('keydown', (e) => {
    const i = botones.indexOf(document.activeElement);
    if (i < 0) return;
    const atras = forma === 'vertical' ? 'ArrowUp' : 'ArrowLeft';
    const adelante = forma === 'vertical' ? 'ArrowDown' : 'ArrowRight';
    let j = -1;
    if (e.key === adelante) j = (i + 1) % botones.length;
    else if (e.key === atras) j = (i - 1 + botones.length) % botones.length;
    else if (e.key === 'Home') j = 0;
    else if (e.key === 'End') j = botones.length - 1;
    if (j < 0) return;
    e.preventDefault();
    botones[j].focus();
  });
  lista.append(...botones);
  elegir(activa ?? opciones[0].id, false);
  return lista;
}
