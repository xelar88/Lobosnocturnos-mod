import { el } from './dom.js';

const PRESENCIA = { linea: 'en línea', afk: 'AFK', off: 'desconectado' };

// ---------------------------------------------------------------- de dónde sale la cara
// Foto de perfil = la cabeza de la skin que lleva el jugador (mod 6.0.2). En este orden:
//   1. dentro del juego, si el mod tiene la op «cara»: la cara al momento (data:image/png) del propio jugador o de
//      alguien conectado, leída de la skin que Minecraft tiene cargada;
//   2. si no, /media/api/cara/<nick>.png: la última que subió su mod; sin ella, la cabeza de su skin de Mojang que
//      busca media.py; y si no es premium, Steve o Alex (siempre una cabeza, caché con ETag);
//   3. solo si eso no carga (servidor caído), la cabeza por defecto (img/cara-defecto.svg, vector).
// Mientras llega, el hueco late suave (.jug__cara--cargando); nunca un cuadro vacío ni la imagen rota.
export const CARA_DEFECTO = new URL('../../img/cara-defecto.svg', import.meta.url).href;
const NICK = /^[A-Za-z0-9_]{2,16}$/;
const VIDA_PUENTE = 60_000;   // una skin cambiada en caliente se ve al minuto como mucho
const VIDA_FALLO = 300_000;   // sin cara en el servidor: no se vuelve a pedir en 5 min
const recordadas = new Map(); // nick en minúscula -> { url, hasta }
const pidiendo = new Map();   // nick en minúscula -> promesa
let conOp = null;             // promesa: ¿el mod instalado tiene la op «cara»?
let n = 0;

// Chat sellado (docs/rediseno/v3/23-chat-sellado.md): la página del jar no tiene red; la cara la sirve el mod en
// /cara/<nick>.png (la que tenga a mano o la de por defecto), sin esperar al puente.
const SELLADO = globalThis.LOBOS_SELLADO === true;
export const urlServidor = (nick) => (SELLADO ? `/cara/${encodeURIComponent(nick)}.png` : `/media/api/cara/${encodeURIComponent(nick.toLowerCase())}.png`);

const puente = () => (typeof window !== 'undefined' && typeof window.lobosQuery === 'function' ? window.lobosQuery : null);

/** Sobre v2 al mod; datos, o null si falla o no contesta en 3 s (puente-v2.md). */
function alMod(op, args = {}) {
  const q = puente();
  if (!q) return Promise.resolve(null);
  return new Promise((listo) => {
    const t = setTimeout(() => listo(null), 3000);
    q({
      request: JSON.stringify({ v: 2, id: `c${++n}`, op, args }),
      onSuccess: (texto) => {
        clearTimeout(t);
        try { const r = JSON.parse(texto); listo(r && r.ok ? r.datos : null); } catch { listo(null); }
      },
      onFailure: () => { clearTimeout(t); listo(null); },
    });
  });
}

function hayOp() {
  if (!puente()) return Promise.resolve(false);
  conOp ??= alMod('capacidades').then((d) => !!(d && d.ops && d.ops.cara));
  return conOp;
}

/** URL de la cara de un nick (data: del puente, la del servidor o la de por defecto). */
export async function fuenteCara(nick) {
  if (typeof nick !== 'string' || !NICK.test(nick)) return CARA_DEFECTO;
  if (await hayOp()) {
    const d = await alMod('cara', { nick });
    if (d && typeof d.cara === 'string' && d.cara.startsWith('data:image/png;base64,')) return d.cara;
  }
  return urlServidor(nick);
}

/** La cara ya sabida y vigente, o null. */
export function caraSabida(nick) {
  const r = typeof nick === 'string' ? recordadas.get(nick.toLowerCase()) : null;
  return r && r.hasta > Date.now() ? r.url : null;
}

function recordar(nick, url) {
  const vida = url === CARA_DEFECTO ? VIDA_FALLO : url.startsWith('data:') ? VIDA_PUENTE : VIDA_FALLO * 2;
  recordadas.set(nick.toLowerCase(), { url, hasta: Date.now() + vida });
  if (recordadas.size > 500) recordadas.delete(recordadas.keys().next().value);
}

function resolver(nick) {
  const clave = nick.toLowerCase();
  if (!pidiendo.has(clave)) {
    pidiendo.set(clave, fuenteCara(nick).then((url) => { recordar(nick, url); return url; })
      .finally(() => pidiendo.delete(clave)));
  }
  return pidiendo.get(clave);
}

/** Pone la cara en la imagen; si la del servidor no carga, la de por defecto. caja: el hueco que late mientras. */
function ponerCara(img, nick, caja) {
  const listo = () => { if (caja && caja.classList) caja.classList.remove('jug__cara--cargando'); };
  img.addEventListener('load', listo);
  img.addEventListener('error', () => {
    if (img.getAttribute('src') === CARA_DEFECTO) { listo(); return; }
    if (NICK.test(nick || '')) recordar(nick, CARA_DEFECTO);
    img.src = CARA_DEFECTO;
  });
  const sabida = caraSabida(nick);
  if (sabida) { img.src = sabida; return; }
  if (typeof nick !== 'string' || !NICK.test(nick)) { img.src = CARA_DEFECTO; return; }
  if (!puente() || SELLADO) { img.src = urlServidor(nick); return; } // fuera del juego o sellado: directa, sin esperar a nada
  resolver(nick).then((url) => { img.src = url; }, () => { img.src = CARA_DEFECTO; });
}

/** Cara del jugador: la cabeza de su skin (pixel art, sin suavizar), con su presencia si se pide. */
export function cara(nick, { talla = 32, presencia, clase } = {}) {
  const img = el('img', { class: 'jug__img', alt: '', width: talla, height: talla, decoding: 'async', draggable: 'false' });
  const caja = el('span', { class: ['jug__cara', `jug__cara--${talla}`, 'jug__cara--cargando', clase] },
    img,
    presencia ? el('span', { class: 'presencia', 'data-estado': presencia, role: 'img', 'aria-label': PRESENCIA[presencia] }) : null);
  ponerCara(img, nick, caja);
  return caja;
}

/** jugador(nick, { talla, presencia, soloCara }): cara + nick + presencia; enlaza al perfil. */
export function jugador(nick, { talla = 32, presencia, soloCara = false } = {}) {
  return el('a', {
    class: 'jug', href: `#/perfil/de/${encodeURIComponent(nick.toLowerCase())}`,
    'aria-label': soloCara ? `${nick}${presencia ? `, ${PRESENCIA[presencia]}` : ''}` : null,
  }, cara(nick, { talla, presencia }), soloCara ? null : el('span', { class: 'jug__nick elipsis', text: nick }));
}
