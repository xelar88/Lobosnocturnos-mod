// Lo que cada miembro lleva puesto del armario, para pintarlo en el chat (3-dic-2026): marco en la cara, color en el
// nick, icono y título junto al nombre. Llega del worker en «dentro» (decos de todos) y en «deco» (alguien se cambia).
// Ids del catálogo (m-verde, c-menta, i-lobo, t-cazador); el CSS es el mismo del perfil (componentes.css).

const ID = /^[a-z]-[a-z0-9-]{1,30}$/;
const TIPOS = ['marco', 'color', 'icono', 'titulo'];
const mapa = new Map(); // nick en minúsculas -> { marco, color, icono, titulo }

/** Valida lo que manda el worker: { ids: { marco, ... } } (o sus campos sueltos si ya son ids). */
export function limpiar(d) {
  const o = {};
  const src = d && typeof d === 'object' ? (d.ids && typeof d.ids === 'object' ? d.ids : d) : {};
  for (const t of TIPOS) if (typeof src[t] === 'string' && ID.test(src[t])) o[t] = src[t];
  return o;
}

export function todas(decos) {
  mapa.clear();
  if (decos && typeof decos === 'object') for (const [nick, d] of Object.entries(decos)) poner(nick, d);
}

export function poner(nick, d) {
  const k = String(nick || '').toLowerCase();
  if (!k) return;
  const o = limpiar(d);
  if (Object.keys(o).length) mapa.set(k, o); else mapa.delete(k);
}

export const de = (nick) => mapa.get(String(nick || '').toLowerCase()) || null;
