// Router por hash (parte 02, apartado 3).
// Gramática: #/<destino>[/<tramo>]{0,4}[?consulta]. El permiso nunca viaja en la ruta.
// `resolver` y `traducir` son funciones puras (se prueban con node --test, pruebas/mapa.test.mjs).

import { MAPA, porId } from './mapa.js';

export const VALIDA = /^#\/[a-z0-9_-]+(\/[a-z0-9_-]+){0,4}(\?[a-z0-9_=&%.,-]*)?$/;

// Traducción de lo viejo: irA('x') y s=x de la app actual, y las secciones de la wiki vieja.
const VIEJAS = { clan: '#/chat/clan', ranking: '#/clan/ranking', museo: '#/clan/museo', tienda: '#/clan/tienda', wiki: '#/wiki' };

export function traducir(hash) {
  const h = String(hash || '');
  if (h.startsWith('#/')) return h;
  const crudo = h.replace(/^#/, '');
  const s = /(?:^|&)s=([a-z]+)/.exec(crudo);
  if (s) return VIEJAS[s[1]] || '#/inicio';
  if (/(?:^|&)t=/.test(crudo)) return '#/inicio';
  let m;
  if ((m = /^pokedex\/([a-z0-9_-]+)$/.exec(crudo))) return `#/wiki/pokemon/${m[1]}`;
  if (crudo === 'pokedex') return '#/wiki/pokemon';
  if (crudo === 'tipos') return '#/wiki/combate/tipos';
  if ((m = /^competitivo\/(.+)$/.exec(crudo))) return `#/wiki/combate/equipo?e=${encodeURIComponent(m[1])}`;
  if (VIEJAS[crudo]) return VIEJAS[crudo];
  for (const d of MAPA) for (const p of d.pestanas) if (p.antes && p.antes.includes(crudo)) return p.ruta;
  return h;
}

/**
 * resolver(hash) -> {
 *   ruta        ruta canónica (la que debe quedar en la barra de direcciones)
 *   camino      la ruta sin consulta
 *   consulta    objeto con la consulta
 *   destino     entrada del mapa, o null
 *   pestana     id de la pestaña marcada, o null
 *   detalle     true si es un tercer nivel (la cabecera enseña «atrás»)
 *   encontrado  false -> estado «no encontrado» dentro de la carcasa
 *   sustituir   true si la ruta pedida no era la canónica (se arregla con replaceState, sin paso de historial)
 *   permiso     true si traía t= (se borra y se registra como error)
 * }
 */
export function resolver(hashCrudo) {
  const pedido = String(hashCrudo || '');
  // En la tabla de tipos, t= son los tipos elegidos (js/wiki/combate.js: ?t=dragon,ground), no el permiso.
  const tipos = /^#\/wiki\/combate\/tipos\?(?:t=[a-z]+(?:,[a-z]+)?)?$/.test(pedido);
  const permiso = !tipos && /(?:^#|[#&?])t=/.test(pedido);
  let h = traducir(pedido);
  if (!tipos && /[?&]t=/.test(h)) h = h.replace(/([?&])t=[^&]*&?/g, '$1').replace(/[?&]$/, '');
  if (h === '' || h === '#' || h === '#/') h = '#/inicio';

  const corte = h.indexOf('?');
  const camino = (corte < 0 ? h : h.slice(0, corte)).toLowerCase().replace(/\/+$/, '');
  const cola = corte < 0 ? '' : h.slice(corte + 1);
  const ruta = camino + (cola ? `?${cola}` : '');
  const base = { ruta, camino, consulta: Object.fromEntries(new URLSearchParams(cola)), permiso };
  const fallo = (destino = null) => ({ ...base, destino, pestana: null, detalle: false, encontrado: false, sustituir: ruta !== pedido });

  if (!VALIDA.test(ruta)) return fallo();
  const tramos = camino.slice(2).split('/');
  const destino = porId(tramos[0]);
  if (!destino) return fallo();

  const bien = (pestana, detalle, final = ruta) => ({
    ...base, ruta: final, camino: final.split('?')[0], destino, pestana, detalle, encontrado: true, sustituir: final !== pedido,
  });
  const exacta = destino.pestanas.find((p) => p.ruta === camino);
  if (exacta) return bien(exacta.id, false);
  if (camino === destino.ruta) return bien(null, false);
  const det = destino.detalles.find((d) => d.re.test(camino));
  if (det) return bien(det.pestana, true);
  // destino sin pestaña -> su pestaña por defecto, sin añadir paso al historial
  if (tramos.length === 1) {
    const defecto = destino.pestanas.find((p) => p.ruta === destino.ruta);
    return bien(defecto ? defecto.id : null, false, destino.ruta + (cola ? `?${cola}` : ''));
  }
  return fallo(destino);
}

/** A dónde lleva «atrás» si no hay historial dentro de la app: la pestaña del detalle, o la base del destino. */
export function padreDe(r) {
  if (!r || !r.destino) return '#/inicio';
  const p = r.destino.pestanas.find((x) => x.id === r.pestana);
  const ruta = p ? p.ruta : r.destino.ruta;
  return ruta === r.camino ? '#/inicio' : ruta;
}

// ---------- parte con navegador ----------

const ultimas = new Map();   // última ruta de cada destino en la sesión
const posiciones = new Map(); // { scroll } por ruta, máximo 50
let actual = null;
let oyente = null;
let paso = 0;                // pasos de historial dentro de la app (0 = la primera página que se abrió)

function estadoCon(n) {
  const s = history.state && typeof history.state === 'object' ? history.state : {};
  return { ...s, lobosPaso: n };
}

function alCambiarHash() {
  const r = resolver(location.hash);
  if (r.permiso) console.error('[router] la ruta traía un permiso (t=): borrado. El permiso nunca viaja en la ruta.');
  const st = history.state;
  if (st && typeof st.lobosPaso === 'number') paso = st.lobosPaso; // atrás/adelante o recarga
  else if (actual) paso += 1;                                     // paso nuevo
  history.replaceState(estadoCon(paso), '', r.sustituir ? r.ruta : location.href);
  if (r.encontrado) ultimas.set(r.destino.id, r.ruta);
  const anterior = actual;
  actual = r;
  if (oyente) oyente(r, anterior);
}

export function iniciar(alCambiar) {
  oyente = alCambiar;
  window.addEventListener('hashchange', alCambiarHash);
  alCambiarHash();
}

/** Navega añadiendo paso al historial. Con { sustituir: true } (cambio de filtro) no lo añade. */
export function ir(ruta, { sustituir = false } = {}) {
  const r = resolver(ruta);
  if (sustituir) {
    history.replaceState(history.state, '', r.ruta);
    alCambiarHash();
  } else if (location.hash === r.ruta) {
    alCambiarHash();
  } else {
    location.hash = r.ruta;
  }
}

/** Botón «atrás» de la cabecera: el paso anterior si se llegó navegando; si la app se abrió aquí, la página de arriba. */
export function atras() {
  if (paso > 0) { history.back(); return; }
  ir(padreDe(actual), { sustituir: true });
}

export function rutaActual() {
  return actual;
}

/** Pulsar un destino del rail: vuelve a donde lo dejaste; pulsarlo estando dentro lleva a su base. */
export function irADestino(id) {
  const d = porId(id);
  if (!d) return;
  const dentro = actual && actual.destino && actual.destino.id === id;
  ir(dentro ? d.ruta : ultimas.get(id) || d.ruta);
}

export function guardarPosicion(ruta, scroll) {
  posiciones.delete(ruta);
  posiciones.set(ruta, { scroll });
  if (posiciones.size > 50) posiciones.delete(posiciones.keys().next().value);
}

export function leerPosicion(ruta) {
  return posiciones.get(ruta) || null;
}
