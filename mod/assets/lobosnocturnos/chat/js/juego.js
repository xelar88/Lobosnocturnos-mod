// Cliente del puente juego ↔ web, API 2 (docs/rediseno/v3/puente-v2.md, apartado 8; parte 07, B3).
// Es el único que habla con el mod: el resto de la app usa este objeto `juego`.
//
//   juego.pedir(op, args)   -> promesa con `datos`; si el mod dice que no, rechaza con { codigo, mensaje }
//   juego.enviar(op, args)  -> promesa con el sobre entero { v, id, ok, datos | error } (nunca rechaza)
//   juego.on(tipo, fn)      -> fn(datos, meta) por cada evento del mod; devuelve la función para quitarlo
//   juego.tiene(op)         -> el jar instalado anuncia esa operación (capacidades.ops)
//   juego.rasgo(nombre)     -> el jar anuncia ese rasgo (capacidades.rasgos)
//   juego.confirma          -> getter: el jar confirma en pantalla nativa los comandos que pide la web (confirmacion.nativa)
//   juego.dentro            -> getter: la página está dentro del juego (navegador del mod con puente)
//   juego.visible           -> getter: la pantalla de la app está a la vista (evento «visible»)
//   juego.sesion            -> { nick, rol, uuid, servidor, enMundo } (sesion.yo; con el mod simulado, el de ejemplo)
//   juego.pintar(canales)   -> los canales del servidor que la web pinta de verdad: latido juego.vivo cada 10 s
//   juego.listo             -> promesa: capacidades, sesión y eventos pendientes ya pedidos
//
// Con window.lobosQuery (el jar) habla con el mod de verdad. En localhost o con ?falso, sin puente, habla con el mod
// simulado de js/juego-falso.js (mismo contrato). Fuera del juego (o con ?fuera), no hay puente: dentro = false.

import { crearModFalso } from './sellado/sin-ejemplo.js';

const ESPERA_MS = 3000;   // sin respuesta en 3 s: «ocupado» (apartado 8)
// Rasgo «confirmacion.nativa» (3-dic-2026): estas cuatro, pedidas por la web remota, abren una pantalla nativa de
// Minecraft con el comando exacto y no contestan hasta que el jugador decide (hasta 30 s): se espera más que eso.
// Si dice que no, error «cancelado»; «denegado» si ya hay otra confirmación abierta o el comando es sensible.
const ESPERA_CONFIRMA_MS = 35000;
export const OPS_CONFIRMADAS = new Set(['regla.enviar', 'regla.accion', 'chat.enviar', 'chat.tp']);
const LATIDO_MS = 10000;  // juego.vivo cada 10 s, válido 30 s
const CLAVE = 'lobos.juego.eventos';

/**
 * crearCliente({ query, ventana, falso, almacen, sesionInicial }) -> juego
 * query: la función window.lobosQuery (o la del mod simulado); null = fuera del juego.
 */
export function crearCliente({ query = null, ventana = globalThis.window || {}, falso = false, almacen = null, sesionInicial = null, esperaMs = ESPERA_MS, esperaConfirmaMs = ESPERA_CONFIRMA_MS } = {}) {
  const oyentes = new Map();  // tipo -> Set(fn)
  let id = 0;
  let cap = null;
  let ultimoN = 0;
  let piso = 0;             // lo que ya vio una carga anterior de esta página (sessionStorage)
  const vistos = new Set(); // números ya repartidos en esta carga
  let arranque = null;
  let visible = true;
  let enMundo = true;
  let canales = [];
  const porClave = new Map(); // quién pinta qué (pintar(lista, clave))
  let latido = null;
  let resolverListo;
  const listo = new Promise((r) => { resolverListo = r; });

  const sesion = { nick: sesionInicial ? sesionInicial.nick : '', rol: sesionInicial ? sesionInicial.rol || 'miembro' : 'miembro', uuid: null, servidor: null, enMundo: true, ejemplo: !!(sesionInicial && sesionInicial.ejemplo) };

  function leerMarca() {
    try { const v = JSON.parse((almacen && almacen.getItem(CLAVE)) || 'null'); return v && typeof v.n === 'number' ? v : null; } catch { return null; }
  }
  function guardarMarca() {
    try { if (almacen) almacen.setItem(CLAVE, JSON.stringify({ n: ultimoN, arranque })); } catch { /* sin almacenamiento */ }
  }

  /** Sobre v2 al mod. Nunca rechaza: { v, id, ok, datos | error }. */
  function enviar(op, args = {}) {
    if (!query) return Promise.resolve({ v: 2, id: '', ok: false, error: { codigo: 'sin_mundo', mensaje: 'fuera del juego' } });
    return new Promise((listoSobre) => {
      const mio = `w${++id}`;
      let hecho = false;
      const acabar = (r) => { if (!hecho) { hecho = true; clearTimeout(t); listoSobre(r); } };
      const t = setTimeout(() => acabar({ v: 2, id: mio, ok: false, error: { codigo: 'ocupado', mensaje: '' } }), esperaDe(op));
      try {
        query({
          request: JSON.stringify({ v: 2, id: mio, op, args: args || {} }),
          onSuccess: (texto) => {
            let r;
            try { r = JSON.parse(texto); } catch { r = { v: 2, id: mio, ok: false, error: { codigo: 'interno', mensaje: 'respuesta rota' } }; }
            acabar(r && typeof r === 'object' ? r : { v: 2, id: mio, ok: false, error: { codigo: 'interno', mensaje: '' } });
          },
          onFailure: (codigo, mensaje) => acabar({ v: 2, id: mio, ok: false, error: { codigo: String(codigo), mensaje: String(mensaje || '') } }),
        });
      } catch (e) {
        acabar({ v: 2, id: mio, ok: false, error: { codigo: 'interno', mensaje: String(e && e.message) } });
      }
    });
  }

  function pedir(op, args = {}) {
    return enviar(op, args).then((r) => {
      if (r && r.ok) return r.datos ?? {};
      const e = (r && r.error) || {};
      throw { codigo: e.codigo || 'interno', mensaje: e.mensaje || '' };
    });
  }

  function repartir(tipo, datos, meta) {
    if (tipo === 'visible') visible = !!(datos && datos.visible);
    if (tipo === 'conexion') enMundo = !!(datos && datos.estado === 'dentro');
    for (const fn of [...(oyentes.get(tipo) || []), ...(oyentes.get('*') || [])]) {
      try { fn(datos, meta, tipo); } catch (e) { console.error('[juego] oyente de', tipo, e); }
    }
    if (tipo === 'visible' && visible) ponerseAlDia();
  }

  /** Lo que entra por window.lobosEvento: se descarta lo repetido por meta.n (cola del 6.0.3 y eventos {desde}). */
  function alEvento(tipo, datos, meta) {
    if (typeof tipo !== 'string') return;
    // Se descarta por número ya visto, no por «menor que el último»: al pedir eventos {desde}, el mod suelta la cola
    // (visible, menu…) antes de que llegue la respuesta, y un número mayor no puede tapar los guardados que trae.
    const n = meta && Number(meta.n);
    if (n > 0) {
      if (n <= piso || vistos.has(n)) return;
      vistos.add(n);
      if (vistos.size > 1000) vistos.delete(vistos.values().next().value);
      if (n > ultimoN) ultimoN = n;
      guardarMarca();
    }
    repartir(tipo, datos, meta || {});
  }

  let alDia = null;
  /** eventos {desde}: lo guardado que esta página no ha visto (al cargar y al volver a la vista). */
  function ponerseAlDia() {
    if (!query || !tiene('eventos') || alDia) return alDia || Promise.resolve();
    const desde = ultimoN;
    alDia = pedir('eventos', { desde }).then(async (r) => {
      if (r && arranque !== null && r.arranque !== arranque && (ultimoN > 0 || piso > 0)) {
        // el juego se reinició: la numeración vuelve a empezar, y lo guardado del juego nuevo con número menor que
        // el que se pidió no venía en la respuesta: se pide otra vez desde 0
        ultimoN = 0; piso = 0; vistos.clear();
        if (desde > 0) { try { r = await pedir('eventos', { desde: 0 }); } catch { /* se queda la primera */ } }
      }
      if (r && r.arranque !== undefined) arranque = r.arranque;
      for (const ev of (r && Array.isArray(r.eventos) ? r.eventos : [])) {
        if (ev && Number(ev.n) > 0) alEvento(ev.tipo, ev.datos, { n: ev.n, t: ev.t, repaso: true });
      }
      if (r && Number(r.ultimo) > ultimoN) ultimoN = Number(r.ultimo);
      guardarMarca();
    }).catch(() => {}).finally(() => { alDia = null; });
    return alDia;
  }

  function tiene(op) { return !!(cap && cap.ops && cap.ops[op]); }
  function rasgo(nombre) { return !!(cap && Array.isArray(cap.rasgos) && cap.rasgos.includes(nombre)); }
  /** El jar confirma en pantalla nativa lo que pide la web remota. La página sellada del jar (papel CHAT) va directa. */
  function confirma() { return rasgo('confirmacion.nativa') && globalThis.LOBOS_SELLADO !== true; }
  function esperaDe(op) { return confirma() && OPS_CONFIRMADAS.has(op) ? Math.max(esperaMs, esperaConfirmaMs) : esperaMs; }

  function mandarLatido() {
    if (!query || !canales.length || !tiene('juego.vivo')) return;
    enviar('juego.vivo', { canales });
  }

  const juego = {
    falso,
    get enJuego() { return !!query && cap !== false; },
    get dentro() { return !!query && cap !== false; },
    get visible() { return visible; },
    get enMundo() { return enMundo; },
    get capacidades() { return cap || null; },
    sesion,
    listo,
    enviar,
    pedir,
    tiene,
    rasgo,
    get confirma() { return confirma(); },
    rev: (op) => (cap && cap.ops && Number(cap.ops[op])) || 0,
    on(tipo, fn) {
      if (!oyentes.has(tipo)) oyentes.set(tipo, new Set());
      oyentes.get(tipo).add(fn);
      return () => oyentes.get(tipo).delete(fn);
    },
    /**
     * Canales del servidor que la web pinta de verdad (el mod solo oculta del chat de Minecraft lo que la web pinta).
     * clave: quién los pinta ('chat' = Alianza, Privados y TP; 'reglas' = las categorías del documento de reglas,
     * jar 6.0.4). El latido lleva la suma. Sin el motor de reglas, solo valen los tres de 6.0.3.
     */
    pintar(lista, clave = 'chat') {
      porClave.set(clave, Array.isArray(lista) ? lista : []);
      const reglas = !!(cap && Array.isArray(cap.rasgos) && cap.rasgos.includes('reglas.remotas'));
      const vale = (c) => (reglas ? typeof c === 'string' && /^[a-z0-9-]{1,20}$/.test(c) : ['susurros', 'alianza', 'tp'].includes(c));
      canales = [...new Set([...porClave.values()].flat().filter(vale))].slice(0, 16);
      clearInterval(latido);
      latido = null;
      if (!canales.length) return;
      mandarLatido();
      latido = setInterval(mandarLatido, LATIDO_MS);
      if (latido && latido.unref) latido.unref();
    },
    ponerseAlDia,
    /** Para pruebas: simula un evento del mod como si llegara por window.lobosEvento. */
    evento: (tipo, datos = {}, meta = {}) => alEvento(tipo, datos, meta),
    detener() { clearInterval(latido); latido = null; },
  };

  /** Arranque: lobosEvento puesto antes de nada; luego capacidades, sesion.yo y eventos {desde}. */
  juego.iniciar = async function iniciar() {
    if (ventana) ventana.lobosEvento = alEvento;
    if (!query) { cap = false; resolverListo(juego); return juego; }
    const marca = leerMarca();
    if (marca) { ultimoN = marca.n; piso = marca.n; arranque = marca.arranque ?? null; }
    try {
      const c = await pedir('capacidades');
      cap = c && Number(c.api) >= 2 ? c : false;
    } catch { cap = false; }
    if (cap) {
      try {
        const yo = await pedir('sesion.yo');
        if (yo && /^[A-Za-z0-9_]{2,16}$/.test(yo.nick || '')) {
          Object.assign(sesion, { nick: yo.nick, uuid: yo.uuid || null, servidor: yo.servidor || null, enMundo: yo.enMundo !== false, ejemplo: falso && sesion.ejemplo });
          enMundo = yo.enMundo !== false;
          sesion.bloqueado = !!yo.bloqueado;
        }
      } catch { /* sin sesión: se queda la inicial */ }
      await ponerseAlDia();
    }
    resolverListo(juego);
    return juego;
  };

  return juego;
}

// ---------------------------------------------------------------- la instancia de la página

function crearDeLaPagina() {
  if (typeof window === 'undefined') return crearCliente({});
  const consulta = new URLSearchParams(location.search);
  let almacen = null;
  try { almacen = window.sessionStorage; } catch { almacen = null; }
  if (typeof window.lobosQuery === 'function') {
    return crearCliente({ query: (o) => window.lobosQuery(o), ventana: window, falso: false, almacen });
  }
  // el chat sellado (host chat.lobosnocturnos.invalid, LOBOS_SELLADO) nunca es el banco de pruebas: sin puente, fuera
  const local = globalThis.LOBOS_SELLADO !== true && (['localhost', '127.0.0.1', '[::1]', ''].includes(location.hostname) || consulta.has('falso'));
  if (local && !consulta.has('fuera')) {
    const mod = crearModFalso({ ventana: window, consulta });
    window.lobosModFalso = mod;
    import('./sellado/sin-ejemplo.js').then((m) => { window.lobosChatFalso = m.atajosConsola; });
    return crearCliente({ query: mod.query, ventana: window, falso: true, sesionInicial: { nick: '', rol: 'miembro', ejemplo: true } });
  }
  return crearCliente({ ventana: window, falso: true });
}

export const juego = crearDeLaPagina();
