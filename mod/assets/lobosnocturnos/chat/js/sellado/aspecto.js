// Chat sellado · el paquete de aspecto en la página del jar (docs/rediseno/v3/23-chat-sellado.md).
// Al arrancar se pide aspecto.leer; con version > 0 se ponen sus atributos en <html> y sus hojas (/aspecto/…, en el
// mismo orden que la web) sustituyen al CSS de serie del jar. El evento «aspecto» lo vuelve a aplicar en caliente.
// Con version 0 (sin paquete, o paquete retirado) se queda o se vuelve al CSS de serie (tema Noche).
//
// Las hojas de serie van en chat/index.html con data-hoja-serie; las del paquete se crean con data-hoja-aspecto.
// Mientras no se sabe qué aspecto toca, <html data-tema-cargando> esconde el <body> (css/base.css); js/sellado/marca.js
// lo pone y aquí se quita (con red de seguridad en marca.js por si el puente no contesta).
// Las hojas de serie de una vista llevan además data-hoja-vista="<ruta>" (css/vistas/funciones.css): ver apagarSerie.
// css/sellado-final.css (data-hoja-final) va SIEMPRE la última: blinda a quién y dónde escribes (riesgo 7).

import { atributoANivel, atributoASonido, atributoAAtajos } from './preferencias.js';

export const ATRIBUTO = /^data-[a-z0-9-]{1,40}$/;
export const VALOR = /^[A-Za-z0-9 _.,#%-]{0,60}$/;
export const HOJA = /^\/aspecto\/(?:[A-Za-z0-9_-]+\/){0,4}[A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)*\.css$/;
// Atributos que pone la propia página (marco, ruta, carga): el paquete no los toca.
export const PROPIOS = new Set(['data-marco', 'data-destino', 'data-pestana', 'data-detalle', 'data-tema-cargando']);
// Atributos que no se ponen tal cual: son preferencias (js/sellado/preferencias.js) que van al almacén de la página.
export const PREFERENCIAS = new Set(['data-efectos', 'data-sonido', 'data-atajos']);
// Lo de serie (tema Noche, disposición por defecto): lo mismo que escribe chat/index.html.
export const SERIE = Object.freeze({
  'data-tema': 'noche', 'data-esquema': 'oscuro', 'data-menu': 'lateral', 'data-barras': 'pegadas',
  'data-densidad': 'normal', 'data-rotulos': 'si', 'data-ancho': 'fluido',
});
const MAX_HOJAS = 40;
const MAX_ATRIBUTOS = 200;

/**
 * Lo que llega de aspecto.leer o del evento «aspecto», limpio:
 * { version, html: {attr: valor}, hojas: ['/aspecto/…'], preferencias: { efectos: nivel|null, sonido: {…}|null[, atajos: [ids]] } }.
 * Sin version > 0 o sin ninguna hoja válida: { version: 0 } (CSS de serie).
 */
export function limpiarAspecto(a) {
  const version = a && Number(a.version);
  if (!Number.isFinite(version) || version <= 0) return { version: 0 };
  const hojas = [];
  for (const h of Array.isArray(a.hojas) ? a.hojas : []) {
    if (typeof h === 'string' && HOJA.test(h) && !h.includes('..') && !hojas.includes(h)) hojas.push(h);
    if (hojas.length >= MAX_HOJAS) break;
  }
  if (!hojas.length) return { version: 0 };
  const html = {};
  const preferencias = { efectos: null, sonido: null };
  const crudo = a.html && typeof a.html === 'object' ? a.html : {};
  let n = 0;
  for (const [k, v] of Object.entries(crudo)) {
    if (n >= MAX_ATRIBUTOS) break;
    if (!ATRIBUTO.test(k) || typeof v !== 'string' || !VALOR.test(v) || PROPIOS.has(k)) continue;
    if (k === 'data-efectos') preferencias.efectos = atributoANivel(v);
    else if (k === 'data-sonido') preferencias.sonido = atributoASonido(v);
    else if (k === 'data-atajos') { const at = atributoAAtajos(v); if (at) preferencias.atajos = at; }
    else { html[k] = v; n += 1; }
  }
  return { version, html, hojas, preferencias };
}

/**
 * ¿La hoja cargada está libre de @layer y @import (también dentro de @media, @supports…)? Se mira su CSSOM (mismo
 * origen). Sin hoja legible: no. Puro sobre objetos con cssRules, para las pruebas.
 */
export function hojaSinCapas(hoja) {
  let reglas;
  try { reglas = hoja && hoja.cssRules; } catch (e) { return false; }
  if (!reglas) return false;
  const mirar = (lista, hondo) => {
    if (hondo > 8) return false;
    for (const r of Array.from(lista)) {
      const tipo = r && r.constructor && r.constructor.name;
      if (r.type === 3 || tipo === 'CSSImportRule' || tipo === 'CSSLayerBlockRule' || tipo === 'CSSLayerStatementRule'
        || 'nameList' in r || ('layerName' in r)) return false;
      if (r.cssRules && !mirar(r.cssRules, hondo + 1)) return false;
    }
    return true;
  };
  return mirar(reglas, 0);
}

/**
 * crearAspecto({ doc, alPreferencias, esperaMs }) -> { aplicar(a) -> Promise<version>, version, puestos }
 * doc: el document (o uno simulado en las pruebas). alPreferencias({ efectos, sonido }): lo que hacer con ellas.
 */
export function crearAspecto({ doc = globalThis.document, alPreferencias = () => {}, esperaMs = 4000 } = {}) {
  const raiz = doc.documentElement;
  let puestos = new Set(); // atributos que puso el último paquete
  let version = 0;
  let firma = '';
  let turno = 0;

  /** css/sellado-final.css (riesgo 7) siempre la última: tras cualquier hoja del paquete y al volver a serie. */
  function finalAlFinal() {
    const f = doc.querySelector('link[data-hoja-final]');
    if (f && doc.head.lastElementChild !== f) doc.head.appendChild(f);
  }

  function ponerAtributos(html) {
    for (const k of puestos) {
      if (k in html) continue;
      if (k in SERIE) raiz.setAttribute(k, SERIE[k]); // la disposición de serie no se queda sin valor
      else raiz.removeAttribute(k);
    }
    for (const [k, v] of Object.entries(html)) raiz.setAttribute(k, v);
    puestos = new Set(Object.keys(html));
  }

  function volverASerie() {
    for (const k of puestos) raiz.removeAttribute(k);
    puestos = new Set();
    for (const [k, v] of Object.entries(SERIE)) raiz.setAttribute(k, v);
    for (const l of doc.querySelectorAll('link[data-hoja-serie]')) l.disabled = false;
    for (const l of doc.querySelectorAll('link[data-hoja-aspecto]')) l.remove();
    finalAlFinal();
  }

  /**
   * Con un paquete puesto, las hojas de serie se apagan. Salvo las de una vista (data-hoja-vista, p. ej.
   * css/vistas/funciones.css) que el paquete no traiga o no haya cargado (paquete bajado por una web de antes):
   * esa se queda la de serie, para que la vista no salga sin estilo.
   */
  function apagarSerie(cargadas) {
    for (const l of doc.querySelectorAll('link[data-hoja-serie]')) {
      const vista = l.getAttribute && l.getAttribute('data-hoja-vista');
      l.disabled = !(vista && !cargadas.includes('/aspecto/' + vista));
    }
  }

  function cargarHoja(href) {
    return new Promise((fin) => {
      const l = doc.createElement('link');
      l.rel = 'stylesheet';
      l.setAttribute('data-hoja-aspecto', '');
      let hecho = false;
      const t = setTimeout(() => acabar(false), esperaMs);
      function acabar(ok) { if (!hecho) { hecho = true; clearTimeout(t); fin({ l, ok, href }); } }
      // riesgo 7: una hoja del paquete con @layer o @import podría meterse en la capa del blindaje (o antes): fuera
      l.onload = () => {
        if (hecho || l.isConnected === false) { acabar(false); return; } // ya la retiró otro aspecto más nuevo: no es un rechazo
        const ok = hojaSinCapas(l.sheet);
        if (!ok) console.warn('[aspecto] hoja rechazada (@layer/@import o ilegible): ' + href + (l.sheet ? '' : ' (sin hoja)'));
        acabar(ok);
      };
      l.onerror = () => acabar(false);
      l.href = href;
      doc.head.appendChild(l);
      finalAlFinal();
    });
  }

  async function aplicar(crudo) {
    const a = limpiarAspecto(crudo);
    const mio = ++turno;
    if (a.preferencias && (a.preferencias.efectos || a.preferencias.sonido || a.preferencias.atajos)) {
      try { alPreferencias(a.preferencias); } catch (e) { console.error('[aspecto] preferencias', e); }
    }
    const nueva = JSON.stringify([a.version, a.html, a.hojas]);
    if (nueva === firma) return version;
    if (!a.version) {
      firma = nueva;
      version = 0;
      volverASerie();
      return 0;
    }
    const viejas = [...doc.querySelectorAll('link[data-hoja-aspecto]')];
    const r = await Promise.all(a.hojas.map(cargarHoja));
    if (mio !== turno) { for (const x of r) x.l.remove(); return version; } // llegó otro aspecto mientras cargaba
    if (!r.some((x) => x.ok)) {
      // no ha cargado ni una hoja del paquete: mejor el de serie entero que una mezcla
      for (const x of r) x.l.remove();
      console.warn('[aspecto] el paquete', a.version, 'no carga: se queda el CSS de serie');
      if (version) { firma = ''; version = 0; volverASerie(); }
      return version;
    }
    for (const x of r) if (!x.ok) x.l.remove(); // la que no cargó o se rechazó (@layer/@import) no se queda
    for (const l of viejas) l.remove();
    finalAlFinal();
    apagarSerie(r.filter((x) => x.ok).map((x) => x.href));
    ponerAtributos(a.html);
    firma = nueva;
    version = a.version;
    return version;
  }

  return {
    aplicar,
    get version() { return version; },
    get puestos() { return [...puestos]; },
  };
}
