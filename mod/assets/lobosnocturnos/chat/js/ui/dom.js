// Ayudante de DOM: crea nodos sin innerHTML. Todo dato entra como texto (textContent) o atributo.

import { ICONOS_E } from './iconos-e.js';

const SVG = 'http://www.w3.org/2000/svg';
const HOJAS = new URL('../../iconos/', import.meta.url);

function poner(nodo, attrs) {
  if (!attrs) return;
  for (const [clave, valor] of Object.entries(attrs)) {
    if (valor === null || valor === undefined || valor === false) continue;
    if (clave === 'class') nodo.setAttribute('class', [].concat(valor).filter(Boolean).join(' '));
    else if (clave === 'text') nodo.textContent = String(valor);
    else if (clave === 'on') for (const [ev, fn] of Object.entries(valor)) nodo.addEventListener(ev, fn);
    // style por CSSOM y no como atributo: una CSP sin 'unsafe-inline' en style-src bloquea el atributo (3-dic-2026)
    else if (clave === 'style' && nodo.style && typeof nodo.style === 'object') nodo.style.cssText = String(valor);
    else nodo.setAttribute(clave, valor === true ? '' : String(valor));
  }
}

export function anadir(nodo, ...hijos) {
  for (const h of hijos.flat(Infinity)) {
    if (h === null || h === undefined || h === false) continue;
    nodo.append(h instanceof Node ? h : document.createTextNode(String(h)));
  }
  return nodo;
}

/** el('a', { class: 'btn', href: '#/inicio' }, 'Inicio') */
export function el(etiqueta, attrs, ...hijos) {
  const nodo = document.createElement(etiqueta);
  poner(nodo, attrs);
  return anadir(nodo, hijos);
}

export function vaciar(nodo) {
  nodo.replaceChildren();
  return nodo;
}

// Hojas que no son de iconos/: objetos y bordes a color de arte/ (registrados en lobos-nocturnos/arte/arte.json).
// Solo quedan de reserva: hoy salen de los iconos E.
const ARTE = { objetos: new URL('../../arte/objetos.svg', import.meta.url).href, logros: new URL('../../arte/logros.svg', import.meta.url).href };
// Iconos E «objeto pintado en placa» (lobos-nocturnos/arte/ilustrados, publicar.py): WebP con alfa en iconos/E/.
// El sprite en píxel (iconos/pixel) se queda en disco pero ya no se usa (el dueño lo rechazó el 26-nov-2026).
const EN_E = new Set(['lobos', 'chat', 'objetos', 'logros']);
const HAY_E = new Set(ICONOS_E.ids);
const SIN_PLACA = new Set(ICONOS_E.sinPlaca);
const DIR_E = new URL('../../iconos/E/', import.meta.url).href;

/** ¿Pide «Sin placa» la variante de Taller › Iconos que manda sobre este icono? (la tarjeta del probador o <html>) */
function sinPlaca(img) {
  if (typeof document === 'undefined') return false;
  const marco = img && img.closest('[data-p-iconos]');
  return (marco || document.documentElement).getAttribute('data-p-iconos') === 'sin-placa';
}

/** src y srcset de un icono E: 48 y 96 px (s48/s96 sin placa). */
export function fuenteE(nombre, sin = false) {
  const p = sin && SIN_PLACA.has(nombre) ? 's' : '';
  const a = `${DIR_E}${nombre}-${p}48.webp`;
  const b = `${DIR_E}${nombre}-${p}96.webp`;
  return { src: a, srcset: `${a} 48w, ${b} 96w` };
}

// A 16 px o menos la placa se come un tercio del dibujo: ahí siempre va el objeto sin placa (se lee mejor).
const CHICO = 16;

function poner_fuente(img) {
  const f = fuenteE(img.dataset.ico, sinPlaca(img) || Number(img.dataset.talla) <= CHICO);
  if (img.getAttribute('src') === f.src) return;
  img.srcset = f.srcset;
  img.src = f.src;
}

/** Vuelve a elegir archivo (con o sin placa) en los iconos E de raiz: tras poner data-p-iconos en un marco. */
export function refrescarIconos(raiz = document) {
  for (const img of raiz.querySelectorAll('img.ico__e')) poner_fuente(img);
}

// Al cambiar Taller › Iconos en <html>, los iconos ya pintados cambian de archivo.
if (typeof document !== 'undefined' && typeof MutationObserver !== 'undefined') {
  new MutationObserver(() => refrescarIconos()).observe(document.documentElement, { attributes: true, attributeFilter: ['data-p-iconos'] });
}

function marcar(nodo, etiqueta) {
  if (etiqueta) {
    nodo.setAttribute('role', 'img');
    nodo.setAttribute('aria-label', etiqueta);
  } else {
    nodo.setAttribute('aria-hidden', 'true');
  }
}

function glifo(nombre, talla, hoja, etiqueta, clase) {
  const svg = document.createElementNS(SVG, 'svg');
  const prefijo = hoja === 'tipos' ? 'tipo-' : ARTE[hoja] ? '' : 'ico-';
  svg.setAttribute('class', ['ico', `ico--${talla}`, ARTE[hoja] && 'ico--arte', clase].filter(Boolean).join(' '));
  svg.setAttribute('viewBox', '0 0 24 24');
  marcar(svg, etiqueta);
  const uso = document.createElementNS(SVG, 'use');
  uso.setAttribute('href', `${ARTE[hoja] || new URL(`${hoja}.svg`, HOJAS).href}#${prefijo}${nombre}`);
  if (hoja === 'lobos') uso.setAttribute('class', 'ico__trazo');
  svg.append(uso);
  return svg;
}

/**
 * Icono por id. Sin etiqueta es decorativo (aria-hidden).
 * Hojas 'lobos' | 'chat' | 'objetos' | 'logros': si el id tiene icono E, <span class="ico ico--e"><img class="ico__e"></span>
 *   con srcset 48w/96w y sizes = la talla (el navegador coge 48 o 96 según talla y densidad). Taller › Iconos
 *   «Sin placa» pide el recorte (-s48/-s96), que también se usa siempre a 16 px o menos. Si falta el archivo o el id no tiene icono E, su glifo SVG de siempre.
 * Hoja 'tipos': glifo SVG monocromo (tipos.svg), como antes.
 */
export function ico(nombre, talla = 20, { hoja = 'lobos', etiqueta, clase } = {}) {
  if (EN_E.has(hoja) && HAY_E.has(nombre)) {
    const nodo = document.createElement('span');
    nodo.className = ['ico', `ico--${talla}`, 'ico--e', clase].filter(Boolean).join(' ');
    marcar(nodo, etiqueta);
    const img = document.createElement('img');
    img.className = 'ico__e';
    img.alt = '';
    img.decoding = 'async';
    img.draggable = false;
    img.dataset.ico = nombre;
    img.dataset.talla = String(talla);
    img.sizes = `${talla}px`;
    img.width = talla;
    img.height = talla;
    img.addEventListener('error', () => {
      if (nodo.isConnected) nodo.replaceWith(glifo(nombre, talla, hoja, etiqueta, clase));
    }, { once: true });
    poner_fuente(img);
    nodo.append(img);
    return nodo;
  }
  return glifo(nombre, talla, hoja, etiqueta, clase);
}

/** 1240 -> «1.240» (separador de miles, también con cuatro cifras) */
export function miles(n) {
  return String(Math.round(n)).replace(/\B(?=(\d{3})+(?!\d))/g, '.');
}
