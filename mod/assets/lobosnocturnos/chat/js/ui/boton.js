import { el, ico } from './dom.js';

/**
 * boton({ rotulo, variante: 'primario'|'secundario'|'fantasma'|'icono'|'peligro', icono, href, alPulsar,
 *         grande, etiqueta, contador, pulsado, deshabilitado, clase })
 * Con href es un enlace real; sin él, un <button>. En --icono la etiqueta (aria-label) es obligatoria.
 */
export function boton({ rotulo, variante = 'secundario', icono, href, alPulsar, grande, etiqueta, contador,
  pulsado, deshabilitado, clase } = {}) {
  if (variante === 'icono' && !etiqueta) throw new Error('boton: un botón de icono necesita etiqueta');
  const attrs = {
    class: ['btn', `btn--${variante}`, grande && 'btn--grande', clase],
    'aria-label': etiqueta,
    'aria-pressed': pulsado === undefined ? null : String(pulsado),
    on: alPulsar ? { click: alPulsar } : null,
  };
  const conCarga = variante !== 'icono' && variante !== 'fantasma';
  const dentro = [
    icono && ico(icono, variante === 'icono' ? 20 : 16),
    rotulo && el('span', { class: 'btn__texto', text: rotulo }),
    contador ? el('span', { class: 'contador', text: contador > 99 ? '99+' : contador }) : null,
    conCarga ? el('span', { class: 'btn__carga', 'aria-hidden': 'true' }, el('i'), el('i'), el('i')) : null,
  ];
  if (href) return el('a', { ...attrs, href }, dentro);
  return el('button', { ...attrs, type: 'button', disabled: deshabilitado ? true : null }, dentro);
}

/** Marca o desmarca «cargando»: mantiene el ancho y bloquea el clic. */
export function cargando(nodo, si) {
  if (si) nodo.setAttribute('aria-busy', 'true');
  else nodo.removeAttribute('aria-busy');
}
