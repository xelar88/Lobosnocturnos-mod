import { el } from './dom.js';
import { boton } from './boton.js';
import * as capas from '../capas.js';

/**
 * dialogo({ titulo, texto, contenido, variante: 'confirmar'|'pedir'|'ficha', primario: { rotulo, alPulsar, peligro, validar },
 *           cancelar: 'Cancelar', firme })
 * Sustituye a alert() y prompt(). Foco atrapado; Esc cierra; clic en el velo cierra salvo `firme`.
 * Devuelve la función que lo cierra.
 */
export function dialogo({ titulo, texto, contenido, variante = 'confirmar', primario, cancelar = 'Cancelar', firme = false }) {
  let cerrar = () => {};
  const idTitulo = `dlg-${Math.random().toString(36).slice(2, 8)}`;
  const caja = el('div', { class: ['dialogo', `dialogo--${variante}`], role: 'dialog', 'aria-modal': 'true', 'aria-labelledby': idTitulo },
    el('div', { class: 'dialogo__cuerpo' },
      el('header', { class: 'dialogo__cab' },
        el('h2', { class: 'dialogo__titulo t-4 elipsis', id: idTitulo, text: titulo }),
        boton({ variante: 'icono', icono: 'cerrar', etiqueta: 'Cerrar', alPulsar: () => cerrar() })),
      el('div', { class: 'dialogo__texto' }, texto ? el('p', { text: texto }) : null, contenido),
      el('footer', { class: 'dialogo__pie' },
        cancelar ? boton({ variante: 'fantasma', rotulo: cancelar, alPulsar: () => cerrar() }) : null,
        primario ? Object.assign(boton({
          variante: primario.peligro ? 'peligro' : 'primario', rotulo: primario.rotulo,
          alPulsar: () => { if (primario.validar && primario.validar() === false) return; cerrar(); if (primario.alPulsar) primario.alPulsar(); },
        }), {}) : null)));
  const velo = el('div', { class: 'velo', 'data-firme': firme ? '' : null }, el('div', { class: 'capa capa--2' }, caja));
  velo.addEventListener('mousedown', (e) => { if (e.target === velo && !firme) cerrar(); });
  cerrar = capas.abrir({ nodo: velo, firme, foco: caja.querySelector('.dialogo__pie .btn:last-child') });
  return cerrar;
}
