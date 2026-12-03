// Chat sellado · js/clan.js por el puente (docs/rediseno/v3/23-chat-sellado.md). En la página del jar
// (https://chat.lobosnocturnos.invalid/chat/) no hay red: el WebSocket con el worker lo abre el mod y aquí llega por
// los eventos «clan» (el sobre tal cual del worker) y «clanEstado» ({estado}); para escribir, la op clan.enviar {obj}.
// Al arrancar, clan.estado da el último `dentro` y lo que llegó tras él (como recuperarChat() en la web).
//
// Misma API exportada que js/clan.js: servidor-medios/sellar-chat.py hace que todo import de «clan.js» del paquete
// sellado apunte aquí. Ni billete, ni latido (los lleva el mod), ni clan de ejemplo.
//
// Estados (los de js/clan.js): 'apagado' · 'conectando' · 'dentro' · 'pendiente' · 'fuera' · 'sin-conexion' ·
// 'otra-ventana' ('sin-sesion' no se da: la sesión es la del juego).

import { juego as juegoPagina } from '../juego.js';

// Lo mismo que js/clan.js reparte; lo demás se descarta.
const TIPOS = new Set(['dentro', 'pendiente', 'fuera', 'sistema', 'msg', 'reac', 'deco', 'monedas', 'perfil', 'inicio',
  'album', 'logros', 'visto', 'novedad',
  'ok', 'hist', 'pres', 'miembros', 'borrado',
  'torneos', 'torneo', 'amigos', 'wiki',
  'notas', 'nota-ok', 'admin']);
// Lo que el mod deja mandar por clan.enviar (lista blanca del contrato). Lo demás ni se intenta.
export const ENVIABLES = new Set(['msg', 'reac', 'leido', 'hist', 'miembros', 'nota', 'nota-leida', 'notas', 'amigos', 'perfil', 'ping']);
const ESTADOS_MOD = { conectando: 'conectando', dentro: 'dentro', pendiente: 'pendiente', fuera: 'fuera', 'sin-conexion': 'sin-conexion' };
const CHAT_TRAS = new Set(['msg', 'reac', 'borrado', 'pres']);

export const NICK_OK = /^[A-Za-z0-9_]{1,16}$/;
// Los de js/clan.js, por si alguien los lee; aquí el latido lo hace el mod.
export const LATIDO_MS = 20000;
export const SIN_RESPUESTA_MS = 5000;

/**
 * crearClanPuente(juego) -> { on, leerEstado, recuperarChat, esFalso, modoFalso, enviar, pedir, listo, iniciar,
 *                             reintentar, get admin }
 * juego: cliente de js/juego.js (pedir, enviar, on, tiene, listo). Para las pruebas, uno simulado.
 */
export function crearClanPuente(juego) {
  const oyentes = new Map(); // tipo -> Set(fn); '*' = todos
  let estado = 'apagado';
  let admin = false;
  let arrancado = false;
  let alDia = false;     // ya llegó la foto de clan.estado
  let cola = [];         // sobres en vivo que llegaron antes de la foto
  const chat = { dentro: null, despues: [] };

  function avisar(tipo, m) {
    for (const clave of [tipo, '*']) {
      const fns = oyentes.get(clave);
      if (fns) for (const fn of [...fns]) { try { fn(m); } catch (e) { console.error('[clan] oyente', e); } }
    }
  }

  function ponerEstado(nuevo) {
    if (estado === nuevo) return;
    estado = nuevo;
    avisar('estado', { t: 'estado', estado });
  }

  function on(tipo, fn) {
    if (!oyentes.has(tipo)) oyentes.set(tipo, new Set());
    oyentes.get(tipo).add(fn);
    return () => oyentes.get(tipo).delete(fn);
  }

  /** Un sobre del worker (ya objeto). Misma lógica que recibir() de js/clan.js. */
  function recibir(m) {
    if (!m || typeof m !== 'object' || typeof m.t !== 'string' || !TIPOS.has(m.t)) return;
    if (m.t === 'dentro') { admin = !!m.admin; chat.dentro = m; chat.despues = []; ponerEstado('dentro'); }
    else if (CHAT_TRAS.has(m.t) && chat.dentro) { chat.despues.push(m); if (chat.despues.length > 300) chat.despues.shift(); }
    else if (m.t === 'pendiente') ponerEstado('pendiente');
    else if (m.t === 'fuera') ponerEstado(m.motivo === 'otra conexion' ? 'otra-ventana' : 'fuera'); // W13
    avisar(m.t, m);
  }

  function alSobre(m) {
    if (!alDia) { cola.push(m); if (cola.length > 400) cola.shift(); return; }
    recibir(m);
  }

  function alEstadoMod(d) {
    const e = d && ESTADOS_MOD[d.estado];
    if (!e) return;
    // «fuera» con motivo lo dice el sobre {t:'fuera'}; aquí no se pisa «otra-ventana»
    if (e === 'fuera' && estado === 'otra-ventana') return;
    ponerEstado(e);
  }

  /** La foto de clan.estado: el último dentro, lo de después y el estado. Lo que llegó en vivo mientras, detrás. */
  async function ponerseAlDia() {
    let r = null;
    try { r = juego.tiene('clan.estado') ? await juego.pedir('clan.estado', {}) : null; } catch { r = null; }
    alDia = true;
    const vistos = new Set();
    if (r && r.dentro && typeof r.dentro === 'object') recibir(r.dentro);
    for (const m of (r && Array.isArray(r.despues) ? r.despues : []).slice(-300)) {
      try { vistos.add(JSON.stringify(m)); } catch { /* no serializable: no pasa nada */ }
      recibir(m);
    }
    const enVivo = cola;
    cola = [];
    for (const m of enVivo) {
      let firma = null;
      try { firma = JSON.stringify(m); } catch { firma = null; }
      if (firma && vistos.has(firma)) continue; // ya venía en la foto
      recibir(m);
    }
    if (r && ESTADOS_MOD[r.estado]) alEstadoMod(r);
    else if (!r) ponerEstado('sin-conexion');
  }

  function iniciar() {
    if (arrancado) return;
    arrancado = true;
    ponerEstado('conectando');
    juego.on('clan', (d) => alSobre(d));
    juego.on('clanEstado', (d) => { if (alDia) alEstadoMod(d); });
    Promise.resolve(juego.listo).then(ponerseAlDia, ponerseAlDia);
  }

  function enviar(obj) {
    if (estado !== 'dentro' || !obj || typeof obj !== 'object' || !ENVIABLES.has(obj.t)) return false;
    juego.enviar('clan.enviar', { obj }).then((r) => {
      if (!(r && r.ok && r.datos && r.datos.enviado)) console.warn('[clan] el mod no ha enviado', obj.t, r && r.error);
    });
    return true;
  }

  /** Espera a que la conexión salga de 'apagado'/'conectando' (o a que pase ms). */
  function listo(ms = 6000) {
    iniciar();
    if (estado !== 'apagado' && estado !== 'conectando') return Promise.resolve(estado);
    return new Promise((fin) => {
      const quitar = on('estado', (m) => {
        if (m.estado === 'conectando') return;
        clearTimeout(t); quitar(); fin(m.estado);
      });
      const t = setTimeout(() => { quitar(); fin(estado); }, ms);
    });
  }

  /** pedir(obj, { tipo, espera, filtro }) -> la siguiente respuesta de ese tipo, o null (como js/clan.js). */
  async function pedir(obj, { tipo = obj.t, espera: ms = 6000, filtro } = {}) {
    if (estado === 'apagado' || estado === 'conectando') await listo(ms);
    if (estado !== 'dentro') return null;
    return new Promise((fin) => {
      const quitar = on(tipo, (m) => {
        if (filtro && !filtro(m)) return;
        clearTimeout(t);
        quitar();
        fin(m);
      });
      const t = setTimeout(() => { quitar(); fin(null); }, ms);
      if (!enviar(obj)) { clearTimeout(t); quitar(); fin(null); }
    });
  }

  /** «Reintentar» / «Usar aquí»: la conexión es del mod; se le da un toque (ping) y se vuelve a pedir la foto. */
  function reintentar() {
    if (!arrancado) { iniciar(); return; }
    juego.enviar('clan.enviar', { obj: { t: 'ping' } });
    alDia = false;
    ponerseAlDia();
  }

  return {
    on,
    leerEstado: () => estado,
    recuperarChat: () => (chat.dentro ? { dentro: chat.dentro, despues: [...chat.despues] } : null),
    esFalso: () => false,
    modoFalso: () => null,
    enviar,
    pedir,
    listo,
    iniciar,
    reintentar,
    get admin() { return admin; },
  };
}

// ---------------------------------------------------------------- la instancia de la página

const unico = crearClanPuente(juegoPagina);
export const on = unico.on;
export const leerEstado = unico.leerEstado;
export const recuperarChat = unico.recuperarChat;
export const esFalso = unico.esFalso;
export const modoFalso = unico.modoFalso;
export const enviar = unico.enviar;
export const pedir = unico.pedir;
export const listo = unico.listo;
export const iniciar = unico.iniciar;
export const reintentar = unico.reintentar;
