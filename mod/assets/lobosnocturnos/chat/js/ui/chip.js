import { el, ico } from './dom.js';

// ids del juego en inglés (como en los datos); nombre visible en español
export const TIPOS = {
  normal: 'Normal', fire: 'Fuego', water: 'Agua', grass: 'Planta', electric: 'Eléctrico', ice: 'Hielo',
  fighting: 'Lucha', poison: 'Veneno', ground: 'Tierra', flying: 'Volador', psychic: 'Psíquico', bug: 'Bicho',
  rock: 'Roca', ghost: 'Fantasma', dragon: 'Dragón', dark: 'Siniestro', steel: 'Acero', fairy: 'Hada',
};

/** Chip de tipo: siempre con glifo; con nombre salvo en la variante glifo (que lleva aria-label). Enlaza a la página del tipo. */
export function tipo(id, { glifo = false, alto = false } = {}) {
  const nombre = TIPOS[id];
  if (!nombre) throw new Error(`tipo desconocido: ${id}`);
  return el('a', {
    class: ['tipo', glifo && 'tipo--glifo', alto && 'tipo--alto'], 'data-tipo': id,
    href: `#/wiki/tipo/${id}`, 'aria-label': glifo ? nombre : null,
  }, ico(id, 16, { hoja: 'tipos' }), glifo ? null : nombre);
}

/** Etiqueta no interactiva: «OCULTA», «SHINY», «EN VIVO», «NUEVO». variante: ok|peligro|epico|vivo|moneda|ejemplo */
export function etiq(texto, variante, icono) {
  return el('span', { class: ['etiq', variante && `etiq--${variante}`] }, icono ? ico(icono, 12) : null, texto);
}

/** Chip de filtro: conmutador. Encendido lleva un aspa para quitarlo. */
export function chip({ rotulo, pulsado = false, alCambiar }) {
  const aspa = ico('cerrar', 12);
  const nodo = el('button', { class: 'chip', type: 'button', 'aria-pressed': String(pulsado) }, rotulo, aspa);
  aspa.toggleAttribute('hidden', !pulsado);
  nodo.addEventListener('click', () => {
    const si = nodo.getAttribute('aria-pressed') !== 'true';
    nodo.setAttribute('aria-pressed', String(si));
    aspa.toggleAttribute('hidden', !si);
    if (alCambiar) alCambiar(si);
  });
  return nodo;
}
