// Menú contextual (clic derecho, botón «…» o Shift+F10): una capa con role="menu", flechas, Inicio/Fin, Esc (capas.js)
// y el foco de vuelta a quien lo abrió. Se coloca junto al ratón o junto al nodo, sin salirse de la ventana.

import { el, ico } from './dom.js';
import * as capas from '../capas.js';

/**
 * abrirMenu({ etiqueta, ops: [{ accion, icono, hoja?, rotulo, tecla? }], junto, evento, alElegir(accion) }) -> cerrar
 */
export function abrirMenu({ etiqueta, ops, junto, evento, alElegir }) {
  let cerrar = () => {};
  const menu = el('div', { class: 'menu-ctx capa', role: 'menu', 'aria-label': etiqueta },
    ops.map((o) => el('button', { class: 'menu-ctx__op', type: 'button', role: 'menuitem', 'data-accion': o.accion, tabindex: '-1' },
      ico(o.icono, 20, o.hoja ? { hoja: o.hoja } : undefined), el('span', { class: 'menu-ctx__rotulo', text: o.rotulo }),
      o.tecla ? el('kbd', { class: 'menu-ctx__tecla t-1', text: o.tecla }) : null)));
  const fondo = el('div', { class: 'capas__fondo menu-ctx-capa' }, menu);
  fondo.addEventListener('mousedown', (e) => { if (e.target === fondo) cerrar(); });
  fondo.addEventListener('contextmenu', (e) => { e.preventDefault(); cerrar(); });
  menu.addEventListener('click', (e) => {
    const b = e.target.closest('[data-accion]');
    if (!b) return;
    cerrar();
    alElegir(b.dataset.accion);
  });
  menu.addEventListener('keydown', (e) => {
    const items = [...menu.querySelectorAll('.menu-ctx__op')];
    const i = items.indexOf(document.activeElement);
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') { e.preventDefault(); items[(i + (e.key === 'ArrowDown' ? 1 : items.length - 1)) % items.length].focus(); }
    else if (e.key === 'Home' || e.key === 'End') { e.preventDefault(); items[e.key === 'Home' ? 0 : items.length - 1].focus(); }
    else if (e.key === 'Tab') { e.preventDefault(); cerrar(); }
  });
  cerrar = capas.abrir({ nodo: fondo, foco: menu.querySelector('.menu-ctx__op') });
  const r = junto && junto.getBoundingClientRect ? junto.getBoundingClientRect() : { right: 300, top: 100 };
  const ancho = menu.offsetWidth || 260;
  const alto = menu.offsetHeight || 240;
  const x = evento && evento.clientX ? evento.clientX : r.right - ancho - 8;
  const y = evento && evento.clientY ? evento.clientY : r.top + 24;
  menu.style.left = `${Math.max(8, Math.min(x, window.innerWidth - ancho - 8))}px`;
  menu.style.top = `${Math.max(8, Math.min(y, window.innerHeight - alto - 8))}px`;
  return cerrar;
}
