// Chat · las dos puertas del chat, una sola vez por página (el módulo vive aunque se cambie de destino).
//   clan(yo)          canal Clan, presencia y miembros sobre el WebSocket único de la app (js/clan.js, que saluda
//                     con cliente:'web' y v:2 y pide el billete corto de la sesión v2, parte 09 apartado 4).
//   puente(juego)     operaciones chat.* y eventos del juego (Alianza, Privados, TP, adjuntos) por js/juego.js.
// En localhost o con ?falso el WebSocket es el de falso.js y el puente habla con el mod simulado (js/juego-falso.js).
// Sin sesión v2 (hoy), el Clan dice «sin sesión» y Alianza y Susurros dicen qué les falta.

import { validarWorker } from './texto.js';
import * as clanJs from '../sellado/clan-puente.js';
import { clanFalso, subirRed, urlMedioFalso } from '../sellado/conexion-red.js';

// Chat sellado (docs/rediseno/v3/23-chat-sellado.md): la página del jar nunca es el banco de pruebas, aunque su host
// no sea de internet. Ahí js/clan.js es js/sellado/clan-puente.js y conexion-red.js no tiene red.
const SELLADO = globalThis.LOBOS_SELLADO === true;
export const FALSO = !SELLADO && (['localhost', '127.0.0.1', '[::1]', ''].includes(location.hostname) || new URLSearchParams(location.search).has('falso'));

// ---------- WebSocket del worker ----------

let conexion = null;

/**
 * clan(yo) -> { estado, motivo, dentro, on(t, fn), alEstado(fn), enviar(obj), reintentar(), usarAqui() }
 * estado: 'conectando' | 'dentro' | 'pendiente' | 'sin-conexion' | 'otra-ventana' | 'sin-sesion' | 'fuera'
 */
export function clan(yo) {
  if (conexion) return conexion;
  conexion = FALSO ? clanFalso(yo, FALSO) : clanCompartido(yo);
  return conexion;
}

/**
 * Con servidor: el WebSocket único de la app (js/clan.js, el mismo que usan Inicio y Perfil). Aquí solo se validan
 * los mensajes del chat y se recupera lo que llegó antes de abrir el chat (recuperarChat).
 */
function clanCompartido(yo) {
  const oyentes = new Map();
  const deEstado = new Set();
  const ESTADOS = { apagado: 'conectando', conectando: 'conectando', dentro: 'dentro', pendiente: 'pendiente', fuera: 'fuera', 'sin-sesion': 'sin-sesion', 'sin-conexion': 'sin-conexion', 'otra-ventana': 'otra-ventana' };
  const c = {
    estado: ESTADOS[clanJs.leerEstado()] || 'conectando', motivo: '', dentro: null, falso: false,
    on(t, fn) {
      if (!oyentes.has(t)) oyentes.set(t, new Set());
      oyentes.get(t).add(fn);
      return () => oyentes.get(t).delete(fn);
    },
    alEstado(fn) { deEstado.add(fn); return () => deEstado.delete(fn); },
    enviar: (obj) => clanJs.enviar(obj),
    reintentar: () => clanJs.reintentar(),
    usarAqui: () => clanJs.reintentar(),
  };
  const recibir = (crudo) => {
    const m = validarWorker(crudo, c.dentro ? c.dentro.yo : yo);
    if (!m) return;
    if (m.t === 'dentro') c.dentro = m;
    if (m.t === 'fuera') c.motivo = m.motivo;
    for (const fn of oyentes.get(m.t) || []) {
      try { fn(m); } catch (e) { console.error('[chat] oyente de', m.t, e); }
    }
  };
  clanJs.on('*', (m) => { if (m && m.t !== 'estado') recibir(m); });
  clanJs.on('estado', (m) => {
    c.estado = ESTADOS[m.estado] || 'conectando';
    for (const fn of deEstado) fn(c.estado, c.motivo);
  });
  clanJs.iniciar();
  // ponerse al día con lo que llegó antes de cargar el chat (en el siguiente turno, cuando ya hay oyentes)
  setTimeout(() => {
    const r = clanJs.recuperarChat();
    if (!r || c.dentro) return;
    recibir(r.dentro);
    for (const m of r.despues) recibir(m);
  }, 0);
  return c;
}

// ---------- puente con el juego ----------

let puerta = null;

/**
 * puente(juego) -> { dentro, falso, visible, tiene(op), pedir(op, args), on(tipo, fn), pintar(canales) }
 * juego = el cliente de js/juego.js (con el mod de verdad o con el simulado de js/juego-falso.js). dentro y visible
 * son getters: siguen al puente aunque cambien después de montar el chat.
 */
export function puente(juego) {
  if (puerta) return puerta;
  if (juego && typeof juego.pedir === 'function' && typeof juego.on === 'function') {
    puerta = {
      get dentro() { return !!juego.dentro; },
      get falso() { return !!juego.falso; },
      get visible() { return juego.visible !== false; },
      tiene: (op) => !!(juego.tiene && juego.tiene(op)),
      pedir: (op, a) => juego.pedir(op, a),
      on: (t, fn) => juego.on(t, fn),
      pintar: (c) => { if (juego.pintar) juego.pintar(c); },
    };
  } else {
    // sin cliente del puente (no debería pasar): nada de chat.*
    puerta = {
      dentro: false, falso: false, visible: true, tiene: () => false,
      pedir: () => Promise.reject({ codigo: 'op_desconocida', mensaje: '' }), on: () => () => {}, pintar: () => {},
    };
  }
  return puerta;
}

/** Solo para pruebas: olvida la conexión y el puente de la página (como _olvidar() de fuente-juego.js). */
export function _olvidar() { conexion = null; puerta = null; }

/** Sube un archivo a media.py con progreso real (js/chat/conexion-red.js). Devuelve { promesa, cancelar }. */
export function subir(archivo, opciones = {}) {
  return subirRed(archivo, opciones, FALSO);
}

/** Dirección de un archivo de un medio ('mini.webp', 'img.webp', 'poster.webp', 'video.webm', 'img.png'). Relativa al
 *  origen: en lobosmon.es la sirve media.py; en el chat sellado, el mod (que la baja de lobosmon.es). */
export function urlMedio(id, archivo) {
  if (FALSO) {
    const u = urlMedioFalso(id, archivo);
    if (u) return u;
  }
  return `/media/${id}/${archivo}`;
}
