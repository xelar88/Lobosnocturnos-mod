// Chat · emojis y emotes del clan (parte 06, apartado 4.4). Un solo idioma: el atajo de texto (`:lobo:`), que es
// lo que ya pintan los mods 4.x y 5.x con su atlas. Aquí se carga el catálogo (datos/emojis.json, sacado del mod),
// se pinta cada emoji como un recorte del atlas (clases .emo[data-x][data-y], sin estilos en línea) y se ofrece el
// selector: Recientes · Emojis · Clan · Memes, con buscador; se queda abierto para poner varios.
// Stickers propios: no hay lote de arte aprobado todavía, así que la pestaña no se pinta.

import { el, ico } from '../ui/dom.js';
import { pestanas } from '../ui/pestanas.js';
import { ponerCatalogo, REACCION } from './texto.js';

const GRUPOS = [['recientes', 'Recientes'], ['emoji', 'Emojis'], ['clan', 'Clan'], ['meme', 'Memes']];
const CLAVE_RECIENTES = 'lobos.chat.recientes';
// Fila rápida de reacciones: atajos que el worker acepta (los de `:+1:` no pasan su filtro).
export const RAPIDAS = [':heart:', ':joy:', ':fire:', ':wolf:', ':clap:', ':eyes:', ':tada:'];

let catalogo = null;
let cargando = null;

/** Carga datos/emojis.json una vez. Si falla, el chat sigue con texto plano. */
export function cargar() {
  if (catalogo) return Promise.resolve(catalogo);
  if (!cargando) {
    cargando = fetch(new URL('../../datos/emojis.json', import.meta.url))
      .then((r) => (r.ok ? r.json() : Promise.reject(new Error(`emojis.json ${r.status}`))))
      .then((j) => {
        const lista = (j.emojis || []).filter((e) => typeof e.id === 'string' && Number.isInteger(e.x) && Number.isInteger(e.y));
        catalogo = { lista, porId: new Map(lista.map((e) => [e.id, e])), licencia: j.licencia || '' };
        ponerCatalogo(lista);
        return catalogo;
      })
      .catch((e) => {
        console.warn('[chat] sin catálogo de emojis', e);
        catalogo = { lista: [], porId: new Map(), licencia: '' };
        return catalogo;
      });
  }
  return cargando;
}

export function lista() {
  return catalogo ? catalogo.lista : [];
}

export function porId(id) {
  return catalogo ? catalogo.porId.get(id) || null : null;
}

/** Un emoji del atlas como nodo. talla: 16 | 20 | 28 | 40. */
export function nodo(e, talla = 20, atajo) {
  return el('span', { class: ['emo', `emo--${talla}`], 'data-x': e.x, 'data-y': e.y, role: 'img', 'aria-label': atajo || e.id });
}

/** Una reacción (atajo del catálogo o emoji Unicode) como nodo. */
export function nodoReaccion(clave, talla = 16) {
  const e = porId(clave);
  if (e) return nodo(e, talla, clave);
  const texto = el('span', { class: 'emo-txt', text: clave });
  // aún sin catálogo: se cambia por la imagen en cuanto llegue (si es un atajo suyo)
  if (!catalogo && clave.startsWith(':')) cargar().then(() => { const x = porId(clave); if (x && texto.isConnected) texto.replaceWith(nodo(x, talla, clave)); });
  return texto;
}

export function recientes() {
  try {
    const l = JSON.parse(localStorage.getItem(CLAVE_RECIENTES) || '[]');
    return Array.isArray(l) ? l.filter((x) => typeof x === 'string').slice(0, 16) : [];
  } catch { return []; }
}

export function usar(id) {
  try {
    localStorage.setItem(CLAVE_RECIENTES, JSON.stringify([id, ...recientes().filter((x) => x !== id)].slice(0, 16)));
  } catch { /* sin almacenamiento: los recientes no se guardan */ }
}

/**
 * selector({ alElegir(id), reaccion }) -> nodo del selector (lo coloca quien llama, en una capa).
 * reaccion: solo los que el worker acepta como reacción.
 */
export function selector({ alElegir, reaccion = false }) {
  const valido = (e) => !reaccion || REACCION.test(e.id);
  let grupo = recientes().length ? 'recientes' : 'emoji';
  const rejilla = el('div', { class: 'emo-sel__rejilla', role: 'listbox', 'aria-label': 'Emojis' });
  const vacio = el('p', { class: 'emo-sel__vacio t-1', hidden: true });
  const buscar = el('input', { class: 'campo__entrada', type: 'search', placeholder: 'Buscar por atajo…', autocomplete: 'off', 'aria-label': 'Buscar emoji', 'data-foco': '' });
  const pintar = () => {
    const q = buscar.value.trim().toLowerCase().replace(/:/g, '');
    let lista;
    if (q) lista = catalogo.lista.filter((e) => e.atajos.some((a) => a.toLowerCase().includes(q)));
    else if (grupo === 'recientes') lista = recientes().map(porId).filter(Boolean);
    else lista = catalogo.lista.filter((e) => e.grupo === grupo);
    lista = lista.filter(valido);
    rejilla.replaceChildren(...lista.map((e) => el('button', {
      class: 'emo-sel__op', type: 'button', role: 'option', 'aria-label': e.id, 'data-id': e.id,
    }, nodo(e, 28))));
    vacio.hidden = lista.length > 0;
    vacio.textContent = q ? 'Ningún emoji con ese atajo.' : grupo === 'recientes' ? 'Aún no has usado ninguno.'
      : catalogo.lista.length ? 'No hay emojis en este grupo.' : 'No se han podido cargar los emojis.';
  };
  rejilla.addEventListener('click', (ev) => {
    const b = ev.target.closest('.emo-sel__op');
    if (!b) return;
    usar(b.dataset.id);
    alElegir(b.dataset.id);
  });
  buscar.addEventListener('input', pintar);
  const pest = pestanas({
    opciones: GRUPOS.map(([id, rotulo]) => ({ id, rotulo })), activa: grupo, forma: 'linea', etiqueta: 'Grupos de emojis',
    alCambiar: (id) => { grupo = id; buscar.value = ''; pintar(); },
  });
  const caja = el('div', { class: 'emo-sel', role: 'dialog', 'aria-label': reaccion ? 'Reaccionar' : 'Emojis' },
    el('label', { class: 'campo campo--buscar emo-sel__buscar' }, ico('buscar', 16), buscar),
    pest, rejilla, vacio);
  cargar().then(pintar);
  return caja;
}
