// Amigos (29-nov-2026): agenda personal de gente de FUERA del clan, a mano en el panel lateral del chat.
// Se guarda en el worker ({t:'amigos'}: lista, poner, quitar; 'am:<nick>'), así que sale igual en cualquier PC.
// Estado «En DiosesMon» = está en la lista de conectados del servidor (juego.jugadores). Con los dos dentro:
// Mensaje privado y Pedir TP, igual que a un miembro. Al conectarse un amigo mientras tienes la app abierta, aviso.
// No avisa al otro ni le pide permiso: es una lista tuya. Los del clan no entran (ya salen en Miembros).

import { el } from '../ui/dom.js';
import { boton } from '../ui/boton.js';
import { dialogo } from '../ui/dialogo.js';
import { toast } from '../ui/toast.js';
import * as clan from '../sellado/clan-puente.js';
import { autocompletarNicks } from '../ui/nicks.js';
import { juego as juegoApp } from '../juego.js';

const NICK = /^[A-Za-z0-9_]{2,16}$/;
const ERRORES = {
  'del-clan': 'Es del clan: ya lo tienes en Miembros.', tu: 'No puedes añadirte a ti.', nick: 'Ese nick no es válido (2-16 letras, números o _).',
  lleno: 'Has llegado al máximo de 60 amigos.', limite: 'Demasiados cambios seguidos: espera un momento.',
};

const estado = { lista: null, pidiendo: null, oyentes: new Set() };
const avisar = () => { for (const fn of estado.oyentes) { try { fn(estado.lista); } catch (e) { console.error('[amigos]', e); } } };

/** Oyente de cambios en la lista. Devuelve la función para quitarlo. */
export function on(fn) { estado.oyentes.add(fn); return () => estado.oyentes.delete(fn); }
export const lista = () => estado.lista || [];
export const esAmigo = (nick) => lista().some((a) => a.nick.toLowerCase() === String(nick || '').toLowerCase());

/** Pide la lista al worker (una vez; forzar para volver a pedirla). */
export function cargar(forzar = false) {
  if (estado.lista && !forzar) return Promise.resolve(estado.lista);
  if (estado.pidiendo) return estado.pidiendo;
  estado.pidiendo = clan.pedir({ t: 'amigos', accion: 'lista' }, { espera: 5000, filtro: (m) => m.accion === 'lista' })
    .then((r) => { if (r && r.ok && Array.isArray(r.amigos)) { estado.lista = limpiar(r.amigos); avisar(); } return lista(); })
    .catch(() => lista())
    .finally(() => { estado.pidiendo = null; });
  return estado.pidiendo;
}

const limpiar = (l) => l.filter((a) => a && NICK.test(a.nick || '')).slice(0, 60);

async function cambiar(accion, nick) {
  const r = await clan.pedir({ t: 'amigos', accion, nick }, { espera: 5000, filtro: (m) => m.accion === accion });
  if (!r) { toast({ tipo: 'error', texto: 'El servidor del clan no contesta ahora mismo.' }); return false; }
  if (!r.ok) { toast({ tipo: 'aviso', texto: ERRORES[r.error] || 'No se ha podido guardar.' }); return false; }
  estado.lista = limpiar(r.amigos || []);
  avisar();
  return r;
}

export async function poner(nick) {
  const r = await cambiar('poner', nick);
  if (r) toast({ tipo: 'ok', texto: r.ya ? `${nick} ya estaba en tus amigos.` : `${nick} añadido a tus amigos.` });
  return !!r;
}
export async function quitar(nick) {
  const r = await cambiar('quitar', nick);
  if (r) toast({ tipo: 'info', texto: `${nick} ya no está en tus amigos.` });
  return !!r;
}

/** Diálogo «Añadir amigo»: nick a mano o uno de los conectados al servidor que no son del clan. */
export function abrirAnadir({ jc, esDelClan = () => false, yo = '' } = {}) {
  const campo = el('input', { class: 'campo__entrada', type: 'text', maxlength: 16, placeholder: 'Nick del jugador', autocomplete: 'off', spellcheck: 'false', 'aria-label': 'Nick del jugador' });
  const sugeridos = (jc && Array.isArray(jc.jugadores) ? jc.jugadores : [])
    .filter((n) => NICK.test(n) && !esDelClan(n) && !esAmigo(n) && n.toLowerCase() !== String(yo).toLowerCase()).slice(0, 40);
  const lista = el('div', { class: 'amigos-sugeridos' });
  const pintarSugeridos = () => {
    const q = campo.value.trim().toLowerCase();
    const ver = sugeridos.filter((n) => !q || n.toLowerCase().includes(q)).slice(0, 12);
    lista.replaceChildren(...ver.map((n) => el('button', { class: 'amigos-sugeridos__op', type: 'button', on: { click: () => { campo.value = n; pintarSugeridos(); campo.focus(); } } },
      el('span', { class: 'presencia', 'data-estado': 'linea', 'aria-hidden': 'true' }), el('span', { class: 'elipsis', text: n }))));
  };
  campo.addEventListener('input', pintarSugeridos);
  pintarSugeridos();
  const cerrar = dialogo({
    titulo: 'Añadir amigo', variante: 'ficha',
    contenido: [
      el('p', { class: 't-2 texto-2', text: 'Gente de fuera del clan para tenerla a mano: verás si está en DiosesMon y podrás escribirle o pedirle TP.' }),
      el('label', { class: 'campo' }, autocompletarNicks(campo, { juego: juegoApp, excluir: (n) => esDelClan(n) || esAmigo(n) || n.toLowerCase() === String(yo).toLowerCase() })),
      sugeridos.length ? el('p', { class: 't-1 texto-3', text: 'En DiosesMon ahora' }) : null,
      sugeridos.length ? lista : null,
    ],
    primario: {
      rotulo: 'Añadir',
      validar: () => { if (NICK.test(campo.value.trim())) return true; toast({ tipo: 'aviso', texto: ERRORES.nick }); campo.focus(); return false; },
      alPulsar: () => poner(campo.value.trim()),
    },
  });
  setTimeout(() => campo.focus(), 50);
  campo.addEventListener('keydown', (e) => {
    // con una sugerencia marcada, Intro la elige (lo hace autocompletarNicks): no añade todavía
    if (e.key !== 'Enter' || e.defaultPrevented || e.isComposing) return;
    e.preventDefault();
    const n = campo.value.trim();
    if (!NICK.test(n)) { toast({ tipo: 'aviso', texto: ERRORES.nick }); return; }
    cerrar();
    poner(n);
  });
  return cerrar;
}

/** Botón para la tarjeta de un jugador de fuera del clan: «Añadir a amigos» / «Quitar de amigos». */
export function botonTarjeta(nick, { alHecho } = {}) {
  const ya = esAmigo(nick);
  return boton({
    variante: 'fantasma', icono: ya ? 'cerrar' : 'miembros', rotulo: ya ? 'Quitar de amigos' : 'Añadir a amigos',
    alPulsar: async () => { const ok = ya ? await quitar(nick) : await poner(nick); if (ok && alHecho) alHecho(); },
  });
}

/**
 * Vigila la lista de conectados: cuando entra en DiosesMon un amigo (que antes no estaba), aviso. La primera vez
 * solo apunta quién está (no avisa de todos al abrir).
 */
export function vigilar(jc) {
  if (!jc || !jc.on) return () => {};
  let antes = null;
  return jc.on((ev) => {
    if (ev.tipo !== 'jugadores') return;
    const ahora = new Set((jc.jugadores || []).map((n) => n.toLowerCase()));
    if (antes && estado.lista) {
      for (const a of estado.lista) {
        const k = a.nick.toLowerCase();
        if (ahora.has(k) && !antes.has(k)) toast({ tipo: 'info', texto: `Tu amigo ${a.nick} ha entrado en DiosesMon.` });
      }
    }
    antes = ahora;
  });
}

