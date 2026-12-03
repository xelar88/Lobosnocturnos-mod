// Reglas remotas en la web (jar 6.0.4, docs/rediseno/v3/17-reglas-remotas.md §8): lo que el mod lee del chat del
// servidor con su documento de reglas llega como eventos GENÉRICOS (`regla`, `lista`, `reglas`) y la web los pinta sin
// saber qué son. Una categoría, una lista o una línea nueva del servidor (raids hoy, lo que venga mañana) se añade
// publicando el documento: ni jar nuevo ni web nueva.
//
// Este módulo es solo estado (sin DOM, se prueba en Node): categorías, listas vivas, avisos recientes y las acciones.
// Lo pintan js/reglas/vista.js (avisos, bandeja del chat, panel de Inicio).
//
//   reglasWeb(juego) -> rw  (una por página)
//   rw.activo            el jar tiene el motor de reglas (rasgo «reglas.remotas» o la op reglas.estado)
//   rw.categoria(id)     { id, nombre, color, icono, orden } (de reglas.estado; si aún no llegó, una por defecto)
//   rw.propia(cat)       categorías que la web pinta con su propia pantalla (Alianza y Privados: los mensajes van a
//                        sus canales). Del resto (TP, Raids y lo que venga) se encarga la parte genérica.
//   rw.pendientes()      elementos vivos de todas las listas, con su categoría, textos y botones
//   rw.actividad()       lo último que ha pasado por categoría (p. ej. «La raid comienza» hace 20 s)
//   rw.accion(inst, id)  pulsa un botón (op regla.accion {inst, boton}); los argumentos los pone el mod, nunca la web
//   rw.tecla('si'|'no')  el botón de esa tecla del elemento vivo más reciente (como «Acción rápida» del jar)
//   rw.on(fn)            fn({ tipo: 'regla' | 'lista' | 'estado', … })
//
// Todo lo que viene del mod se valida y se recorta aquí; la vista lo pinta con textContent.

const CAT = /^[a-z0-9-]{1,20}$/;
const ID_LISTA = /^[A-Za-z0-9.-]{1,24}$/;
const INST = /^r[0-9]{1,9}$/;
const BOTON = /^[a-z0-9-]{1,16}$/;
const COLOR = /^#[0-9a-fA-F]{6}$/;
const NICK = /^[A-Za-z0-9_]{2,16}$/;
const VIDA_MAX = 600000;
const ACTIVIDAD_MS = 15 * 60000; // lo de hace más de 15 min ya no es «ahora»
/** Los canales que tienen pantalla propia en la web (el efecto `guardar` del jar los lleva al chat). */
export const PROPIAS = new Set(['susurros', 'alianza']);
const POR_DEFECTO = { nombre: 'Servidor', color: '#8E9AAF', icono: null, orden: 99 };

const texto = (v, max) => (typeof v === 'string' ? v.replace(/[\u0000-\u001f\u007f§‎‏‪-‮⁦-⁩]/g, '').slice(0, max) : '');
const nombreDe = (id) => id.charAt(0).toUpperCase() + id.slice(1).replace(/[-.]/g, ' ');

/** Campos de una línea: texto plano, como mucho 12 y recortados. */
function limpiarCampos(c) {
  const r = {};
  if (!c || typeof c !== 'object') return r;
  for (const [k, v] of Object.entries(c).slice(0, 12)) if (/^[a-zA-Z0-9]{1,20}$/.test(k) && typeof v === 'string') r[k] = texto(v, 256);
  return r;
}

function limpiarBotones(b) {
  if (!Array.isArray(b)) return [];
  return b.filter((x) => x && BOTON.test(x.id || '')).slice(0, 3).map((x) => ({
    id: x.id, texto: texto(x.texto, 16) || x.id, tecla: x.tecla === 'si' || x.tecla === 'no' ? x.tecla : null, confirmar: x.confirmar === true,
  }));
}

const restante = (ms) => Math.max(0, Math.min(VIDA_MAX, Number(ms) || 0));

/** Evento `regla` del mod -> aviso limpio (null si no vale). `ahora` para pruebas. */
export function limpiarRegla(d, ahora = Date.now()) {
  if (!d || !INST.test(d.inst || '') || !CAT.test(d.cat || '')) return null;
  const tieneVida = d.restanteMs !== null && d.restanteMs !== undefined && Number(d.restanteMs) > 0;
  return {
    inst: d.inst,
    regla: texto(d.regla, 32),
    cat: d.cat,
    campos: limpiarCampos(d.campos),
    estilo: d.estilo === 'corto' ? 'corto' : 'panel',
    titulo: texto(d.titulo, 40),
    texto: texto(d.texto, 80),
    icono: texto(d.icono, 64) || null,
    cara: NICK.test(d.cara || '') ? d.cara : null,
    color: COLOR.test(d.color || '') ? d.color : null,
    botones: limpiarBotones(d.botones),
    lista: ID_LISTA.test(d.lista || '') ? d.lista : null,
    clave: typeof d.clave === 'string' ? texto(d.clave, 40) : null,
    hasta: tieneVida ? ahora + restante(d.restanteMs) : null,
    total: tieneVida ? restante(d.restanteMs) : null,
    ts: Number(d.ts) > 0 ? Number(d.ts) : ahora,
  };
}

/** Elemento de un evento `lista` -> limpio. */
function limpiarItem(x, ahora) {
  if (!x || !INST.test(x.inst || '')) return null;
  return { inst: x.inst, clave: texto(x.clave, 40), campos: limpiarCampos(x.campos), hasta: ahora + restante(x.restanteMs), total: restante(x.restanteMs), botones: limpiarBotones(x.botones) };
}

/**
 * crearReglasWeb(juego) -> rw. `juego`: el cliente del puente (js/juego.js) o uno con la misma forma
 * ({ on, pedir, tiene, capacidades, pintar? }).
 */
export function crearReglasWeb(juego) {
  const oyentes = new Set();
  const categorias = new Map(); // id -> { id, nombre, color, icono, ocultable, orden }
  const avisos = new Map();     // inst -> aviso limpio (los últimos 100)
  const listas = new Map();     // id -> [item]
  const listaCat = new Map();   // id de lista -> categoría (la de la regla que la abrió)
  const ultimo = new Map();     // cat -> [aviso] los últimos 5 (actividad)
  const consumidos = new Set(); // inst ya pulsados aquí (hasta que el mod mande la lista nueva)
  let info = { version: 0, origen: '', cargadas: 0, descartadas: [], comandosWeb: [] };
  let pidiendo = null;

  const avisar = (ev) => { for (const fn of oyentes) { try { fn(ev); } catch (e) { console.error('[reglas] oyente', e); } } };

  const rw = {
    get activo() {
      const c = juego.capacidades;
      return !!(c && ((Array.isArray(c.rasgos) && c.rasgos.includes('reglas.remotas')) || (c.ops && c.ops['reglas.estado'])));
    },
    get info() { return { ...info, categorias: rw.categorias() }; },
    on(fn) { oyentes.add(fn); return () => oyentes.delete(fn); },

    categoria(id) {
      const c = categorias.get(id);
      if (c) return c;
      return { id, ...POR_DEFECTO, nombre: nombreDe(id) };
    },
    categorias() { return [...categorias.values()].sort((a, b) => a.orden - b.orden || a.id.localeCompare(b.id)); },
    propia: (cat) => PROPIAS.has(cat),
    /** De qué categoría es una lista: la de la regla que la abrió; si no, la que se llama igual o empieza igual. */
    catDeLista(id) {
      if (listaCat.has(id)) return listaCat.get(id);
      if (categorias.has(id)) return id;
      const c = [...categorias.keys()].sort((a, b) => b.length - a.length).find((k) => id.toLowerCase().startsWith(k));
      return c || id.toLowerCase().replace(/[^a-z0-9-]/g, '').slice(0, 20) || 'servidor';
    },
    aviso: (inst) => avisos.get(inst) || null,

    /** Elementos vivos de todas las listas, del que caduca antes al que caduca después. */
    pendientes(ahora = Date.now()) {
      const r = [];
      for (const [id, items] of listas) {
        const cat = rw.catDeLista(id);
        for (const x of items) {
          if (x.hasta <= ahora) continue;
          const a = avisos.get(x.inst);
          // si el evento «lista» llegó sin botones (jar 6.0.4 sin la revisión), valen los del aviso de esa instancia
          const botones = consumidos.has(x.inst) ? [] : (x.botones.length ? x.botones : (a ? a.botones : []));
          const nick = x.campos.nick && NICK.test(x.campos.nick) ? x.campos.nick : null;
          r.push({
            ...x, lista: id, cat, categoria: rw.categoria(cat), botones,
            titulo: a ? a.titulo : `${rw.categoria(cat).nombre}${x.clave ? ` · ${x.clave}` : ''}`,
            texto: a ? a.texto : '',
            cara: a ? a.cara : nick,
            color: (a && a.color) || rw.categoria(cat).color,
            total: (a && a.total) || x.total,
          });
        }
      }
      return r.sort((a, b) => a.hasta - b.hasta);
    },

    /** Lo último de cada categoría genérica en los últimos 15 min (la «raid activa»: en qué punto va). */
    actividad(ahora = Date.now()) {
      const r = [];
      for (const [cat, l] of ultimo) {
        if (rw.propia(cat)) continue;
        const vivos = l.filter((a) => ahora - a.ts < ACTIVIDAD_MS);
        if (vivos.length) r.push({ cat, categoria: rw.categoria(cat), ultimo: vivos[vivos.length - 1], antes: vivos.slice(0, -1).reverse() });
      }
      return r.sort((a, b) => b.ultimo.ts - a.ultimo.ts);
    },

    /** Ids de categoría que la web pinta de verdad (juego.vivo {canales}): el mod puede quitar esas líneas del chat. */
    canales() {
      if (!rw.activo) return [];
      return rw.categorias().map((c) => c.id).filter((id) => !rw.propia(id) && id !== 'clan').slice(0, 13);
    },

    async refrescar() {
      if (!rw.activo || !juego.tiene('reglas.estado')) return;
      if (pidiendo) return pidiendo;
      pidiendo = juego.pedir('reglas.estado').then((e) => {
        if (!e || typeof e !== 'object') return;
        categorias.clear();
        for (const c of Array.isArray(e.categorias) ? e.categorias.slice(0, 16) : []) {
          if (!c || !CAT.test(c.id || '')) continue;
          categorias.set(c.id, {
            id: c.id, nombre: texto(c.nombre, 24) || nombreDe(c.id), color: COLOR.test(c.color || '') ? c.color : POR_DEFECTO.color,
            icono: texto(c.icono, 64) || null, ocultable: c.ocultable !== false, orden: Number(c.orden) || 0,
          });
        }
        info = {
          version: Number(e.version) || 0, origen: texto(e.origen, 12), cargadas: Number(e.cargadas) || 0,
          descartadas: Array.isArray(e.descartadas) ? e.descartadas.slice(0, 50).map((d) => ({ id: texto(d && d.id, 32), motivo: texto(d && d.motivo, 80) })) : [],
          comandosWeb: Array.isArray(e.comandosWeb) ? e.comandosWeb.filter((x) => typeof x === 'string').slice(0, 32) : [],
        };
        if (e.listas && typeof e.listas === 'object') {
          for (const [id, items] of Object.entries(e.listas).slice(0, 8)) ponerLista(id, items);
        }
        if (juego.pintar) juego.pintar(rw.canales(), 'reglas');
        avisar({ tipo: 'estado' });
      }).catch((err) => { console.warn('[reglas] reglas.estado', err); }).finally(() => { pidiendo = null; });
      return pidiendo;
    },

    /** Botón de un aviso o de un elemento de lista. Rechaza con { codigo, mensaje } (denegado, limite, sin_mundo…). */
    accion(inst, boton) {
      if (!INST.test(inst || '') || !BOTON.test(boton || '')) return Promise.reject({ codigo: 'args', mensaje: '' });
      return juego.pedir('regla.accion', { inst, boton }).then((r) => {
        const a = avisos.get(inst);
        const b = a && a.botones.find((x) => x.id === boton);
        if (r && (r.enviado || r.cerrado) && (!b || b.consume !== false)) {
          consumidos.add(inst);
          avisar({ tipo: 'lista', id: a ? a.lista : null });
        }
        return r || {};
      });
    },

    /** «Acción rápida: Sí/No» desde la web: el elemento vivo más reciente con un botón de esa tecla. */
    conTecla(cual, ahora = Date.now()) {
      const vivos = [...avisos.values()].filter((a) => !consumidos.has(a.inst) && !rw.propia(a.cat) && a.botones.some((b) => b.tecla === cual)
        && (a.lista ? (listas.get(a.lista) || []).some((x) => x.inst === a.inst && x.hasta > ahora) : a.hasta && a.hasta > ahora));
      vivos.sort((a, b) => b.ts - a.ts);
      const a = vivos[0];
      return a ? { aviso: a, boton: a.botones.find((b) => b.tecla === cual) } : null;
    },
    tecla(cual) {
      const t = rw.conTecla(cual);
      if (!t) return null;
      return { ...t, promesa: rw.accion(t.aviso.inst, t.boton.id) };
    },

    /** Para pruebas: un evento como si llegara del mod. */
    _evento(tipo, datos, meta = {}) { recibir(tipo, datos, meta); },
  };

  function ponerLista(id, items) {
    if (!ID_LISTA.test(id || '')) return;
    const ahora = Date.now();
    const l = (Array.isArray(items) ? items : []).slice(0, 20).map((x) => limpiarItem(x, ahora)).filter(Boolean);
    listas.set(id, l);
    for (const inst of [...consumidos]) if (!l.some((x) => x.inst === inst) && ![...listas.values()].some((ll) => ll.some((x) => x.inst === inst))) consumidos.delete(inst);
  }

  function recibir(tipo, d, meta) {
    const repaso = !!(meta && meta.repaso);
    if (tipo === 'regla') {
      const a = limpiarRegla(d);
      if (!a) return;
      const nueva = !avisos.has(a.inst);
      avisos.set(a.inst, a);
      if (avisos.size > 100) avisos.delete(avisos.keys().next().value);
      if (a.lista) listaCat.set(a.lista, a.cat);
      if (!ultimo.has(a.cat)) ultimo.set(a.cat, []);
      const u = ultimo.get(a.cat);
      // la actividad es lo que no queda pendiente (lo de una lista ya sale en la bandeja con sus botones)
      if (nueva && !a.lista) { u.push(a); if (u.length > 5) u.shift(); }
      // una categoría que la web aún no conoce (documento nuevo): se pide reglas.estado para su nombre y color
      if (!categorias.has(a.cat)) rw.refrescar();
      avisar({ tipo: 'regla', aviso: a, nueva, repaso });
    } else if (tipo === 'lista') {
      if (!d || !ID_LISTA.test(d.id || '')) return;
      ponerLista(d.id, d.items);
      avisar({ tipo: 'lista', id: d.id, repaso });
    } else if (tipo === 'reglas') {
      rw.refrescar();
    } else if (tipo === 'conexion') {
      rw.refrescar();
    }
  }

  for (const t of ['regla', 'lista', 'reglas', 'conexion']) juego.on(t, (d, meta) => recibir(t, d, meta));
  return rw;
}

let unica = null;
/** La de la página (una sola: la crean los avisos de la carcasa). */
export function reglasWeb(juego) {
  if (!unica) unica = crearReglasWeb(juego);
  return unica;
}
/** Solo para pruebas. */
export function _olvidar() { unica = null; }
