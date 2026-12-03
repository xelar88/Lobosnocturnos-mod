import { el } from './dom.js';

/**
 * panel({ rotulo, lado, contenido, pie, variante: 'luz'|'plano'|'alto', clase, ocupado })
 * lado = nodos a la derecha de la cabecera (antigüedad del dato, botón de icono).
 */
export function panel({ rotulo, lado, contenido, pie, variante, clase, ocupado } = {}) {
  return el('section', { class: ['panel', variante && `panel--${variante}`, clase], 'aria-busy': ocupado ? 'true' : null },
    el('div', { class: 'panel__cuerpo' },
      rotulo || lado ? el('header', { class: 'panel__cab' },
        el('h2', { class: 'panel__rotulo t-1 elipsis', text: rotulo || '' }),
        lado ? el('div', { class: 'panel__lado t-1' }, lado) : null) : null,
      el('div', { class: 'panel__contenido' }, contenido),
      pie ? el('footer', { class: 'panel__pie' }, pie) : null));
}
