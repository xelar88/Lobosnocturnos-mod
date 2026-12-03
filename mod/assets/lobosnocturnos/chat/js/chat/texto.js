// Chat · funciones puras (sin DOM): validadores de lo que llega del worker y del puente, troceo del texto de un
// mensaje en piezas (texto, emoji, mención, enlace, medio, sticker), agrupado y fechas. Se prueban con node --test
// (pruebas/chat.test.mjs). Nada de aquí pinta: burbuja.js convierte cada pieza en nodos con textContent.

export const NICK = /^[A-Za-z0-9_]{2,16}$/;
export const ID_MSG = /^[0-9a-f]{8}$/;
export const ID_MEDIO = /^[0-9a-f]{12}$/;
export const ID_NOTA = /^[0-9a-f]{10}$/;
// La misma forma que acepta el worker (worker.js, EMOJI_OK): atajo :nombre: o un emoji Unicode corto.
export const REACCION = /^(?:[\p{Extended_Pictographic}\u{1F1E6}-\u{1F1FF}][\p{Extended_Pictographic}\u{1F1E6}-\u{1F1FF}\u200D\uFE0F\u{1F3FB}-\u{1F3FF}]{0,7}|:[A-Za-z0-9_]{2,24}:)$/u;
export const MAX = { clan: 256, alianza: 246, susurros: 235 };
const MAX_TEXTO = 600; // lo que se acepta al leer (el worker corta a 256; Discord y el servidor, algo más)
const AGRUPAR_MS = 5 * 60000;

const texto = (x, max = MAX_TEXTO) => (typeof x === 'string' ? x.slice(0, max) : '');
const numero = (x) => (typeof x === 'number' && Number.isFinite(x) ? x : null);
const entero = (x, min, max) => (Number.isInteger(x) && x >= min && x <= max ? x : null);

/** Quita controles y «§», recorta. Lo mismo que hacen el worker y el mod antes de enviar. */
export function limpiar(t, max = 256) {
  // los saltos de línea no viajan (el worker y el servidor los quitan): pasan a espacio para no pegar palabras
  return String(t || '').replace(/\r?\n/g, ' ').replace(/[\u0000-\u001f\u007f§]/g, '').trim().slice(0, max);
}

/** Reacciones: objeto sin prototipo { emoji: [nicks] } con solo claves válidas. */
export function reacciones(r) {
  const out = Object.create(null);
  if (!r || typeof r !== 'object') return out;
  for (const [e, lista] of Object.entries(r).slice(0, 12)) {
    if (!REACCION.test(e) || !Array.isArray(lista)) continue;
    const nicks = lista.filter((n) => typeof n === 'string' && NICK.test(n)).slice(0, 50);
    if (nicks.length) out[e] = nicks;
  }
  return out;
}

function medio(m) {
  if (!m || typeof m !== 'object' || !ID_MEDIO.test(m.id || '') || (m.tipo !== 'imagen' && m.tipo !== 'video')) return null;
  const out = { id: m.id, tipo: m.tipo, w: entero(m.w, 1, 8192), h: entero(m.h, 1, 8192) };
  const dur = numero(m.dur);
  if (dur !== null && dur >= 0 && dur <= 60) out.dur = dur;
  return out;
}

/**
 * Mensaje del worker -> mensaje de la vista, o null si no tiene forma válida.
 * { id, autor, texto, ts, propio, resp?, reac, medio?, para?, origen? }
 */
export function mensajeClan(m, yo) {
  if (!m || typeof m !== 'object') return null;
  const ts = numero(m.ts);
  const autor = typeof m.nick === 'string' && NICK.test(m.nick) ? m.nick : null;
  if (!autor || ts === null || typeof m.texto !== 'string') return null;
  const id = typeof m.id === 'string' && ID_MSG.test(m.id) ? m.id : `x${ts.toString(36)}${autor.toLowerCase()}`;
  const out = {
    id, autor, texto: texto(m.texto), ts, propio: !!yo && autor.toLowerCase() === yo.toLowerCase(), reac: reacciones(m.reac),
  };
  if (m.resp && typeof m.resp === 'object' && ID_MSG.test(m.resp.id || '') && NICK.test(m.resp.nick || '')) {
    out.resp = { id: m.resp.id, nick: m.resp.nick, texto: texto(m.resp.texto, 140) };
  }
  const md = medio(m.medio);
  if (md) out.medio = md;
  if (Array.isArray(m.para)) out.para = m.para.filter((n) => typeof n === 'string' && NICK.test(n)).slice(0, 10);
  if (m.origen === 'discord') out.origen = 'discord';
  if (m.borrado) out.borrado = true;
  return out;
}

/** Mensaje del puente (Alianza, Susurros) -> mensaje de la vista. Sin respuestas ni reacciones: no existen ahí. */
export function mensajeJuego(m) {
  if (!m || typeof m !== 'object') return null;
  const ts = numero(m.ts);
  const autor = typeof m.autor === 'string' && NICK.test(m.autor) ? m.autor : null;
  if (!autor || ts === null || typeof m.texto !== 'string') return null;
  const id = typeof m.id === 'string' && /^[A-Za-z0-9_-]{1,40}$/.test(m.id) ? m.id : `j${ts.toString(36)}${autor.toLowerCase()}`;
  const out = { id, autor, texto: texto(m.texto), ts, propio: m.propio === true, reac: Object.create(null) };
  if (typeof m.rango === 'string') out.rango = texto(m.rango, 24);
  if (typeof m.clan === 'string') out.clan = texto(m.clan, 24);
  return out;
}

/**
 * Validador por tipo de lo que llega por el WebSocket del worker (parte 09, apartado 5: tabla {t: validador}).
 * Devuelve el mensaje saneado o null; lo que no encaja se descarta.
 */
export function validarWorker(m, yo) {
  if (!m || typeof m !== 'object' || typeof m.t !== 'string') return null;
  switch (m.t) {
    case 'dentro': {
      const nick = typeof m.yo === 'string' && NICK.test(m.yo) ? m.yo : yo;
      const hist = (Array.isArray(m.hist) ? m.hist : []).map((x) => mensajeClan(x, nick)).filter(Boolean);
      const presencia = (Array.isArray(m.presencia) ? m.presencia : [])
        .filter((p) => p && NICK.test(p.nick || '') && (p.estado === 'juego' || p.estado === 'app'))
        .map((p) => ({ nick: p.nick, estado: p.estado, visto: numero(p.visto) }));
      return {
        t: 'dentro', hist, admin: m.admin === true, yo: nick, v2: typeof m.max === 'number',
        max: entero(m.max, 1, 2000) || MAX.clan, leido: numero(m.leido) || 0, presencia,
        silencio: numero(m.silencio),
        decos: m.decos && typeof m.decos === 'object' && !Array.isArray(m.decos) ? m.decos : {},
      };
    }
    case 'msg': { const msg = mensajeClan(m, yo); return msg && { t: 'msg', msg }; }
    case 'reac': return typeof m.id === 'string' ? { t: 'reac', id: m.id, reac: reacciones(m.reac) } : null;
    case 'ok':
      if (typeof m.tmp !== 'string') return null;
      // el worker no lo dejó salir (limite) o era una orden de admin (orden): sin esperar 8 s
      if (m.error === 'limite' || m.error === 'orden') return { t: 'ok', tmp: m.tmp, error: m.error };
      return ID_MSG.test(m.id || '') ? { t: 'ok', tmp: m.tmp, id: m.id } : null;
    case 'hist': {
      if (typeof m.dia !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(m.dia)) return null;
      return { t: 'hist', dia: m.dia, error: typeof m.error === 'string' ? m.error : null, fin: m.fin === true,
        mensajes: (Array.isArray(m.mensajes) ? m.mensajes : []).map((x) => mensajeClan(x, yo)).filter(Boolean) };
    }
    case 'pres':
      if (!NICK.test(m.nick || '') || !(m.estado === 'juego' || m.estado === 'app' || m.estado === null)) return null;
      return { t: 'pres', nick: m.nick, estado: m.estado, ts: numero(m.ts) };
    case 'miembros':
      if (typeof m.error === 'string') return { t: 'miembros', error: m.error };
      return { t: 'miembros', miembros: (Array.isArray(m.miembros) ? m.miembros : []).filter((x) => x && NICK.test(x.nick || '')).map((x) => ({
        nick: x.nick, desde: typeof x.desde === 'string' ? x.desde.slice(0, 30) : null, visto: numero(x.visto),
        rango: typeof x.rango === 'string' ? x.rango.slice(0, 20) : null, estado: x.estado === 'juego' || x.estado === 'app' ? x.estado : null,
      })) };
    case 'fuera': return { t: 'fuera', motivo: typeof m.motivo === 'string' ? m.motivo.slice(0, 60) : '' };
    case 'pendiente': return { t: 'pendiente' };
    case 'sistema': return typeof m.texto === 'string' ? { t: 'sistema', texto: texto(m.texto, 300) } : null;
    case 'borrado': return typeof m.id === 'string' ? { t: 'borrado', id: m.id } : null;
    // notas privadas a miembros desconectados (repaso 18, fallo 23)
    case 'notas': return { t: 'notas', todas: m.todas === true, notas: (Array.isArray(m.notas) ? m.notas : []).filter((x) => x && ID_NOTA.test(x.id || '')
      && NICK.test(x.de || '') && typeof x.texto === 'string' && numero(x.ts) !== null).slice(0, 50).map((x) => ({ id: x.id, de: x.de, texto: texto(x.texto, 300), ts: x.ts })) };
    case 'nota-ok':
      if (typeof m.tmp !== 'string') return null;
      return typeof m.error === 'string' ? { t: 'nota-ok', tmp: m.tmp, error: m.error.slice(0, 30) }
        : ID_NOTA.test(m.id || '') ? { t: 'nota-ok', tmp: m.tmp, id: m.id, a: NICK.test(m.a || '') ? m.a : null } : null;
    case 'deco': return NICK.test(m.nick || '') ? { t: 'deco', nick: m.nick, deco: m.deco && typeof m.deco === 'object' ? m.deco : {} } : null;
    default: return null; // monedas, novedad... no son del chat: los lee quien los necesite
  }
}

// ---------- troceo del texto ----------

let ATAJOS = new Map();     // atajo -> emoji del catálogo
let CORTOS = null;          // regex de los atajos sin dos puntos (:) xD ;) ...

/** Lo llama emojis.js al cargar datos/emojis.json. */
export function ponerCatalogo(lista) {
  ATAJOS = new Map();
  const cortos = [];
  for (const e of lista) {
    for (const a of e.atajos || []) {
      ATAJOS.set(a, e);
      if (!/^:[^:\s]+:$/.test(a)) cortos.push(a);
    }
  }
  cortos.sort((a, b) => b.length - a.length);
  CORTOS = cortos.length ? new RegExp(`(^|\\s)(${cortos.map((a) => a.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('|')})(?=\\s|$)`, 'g') : null;
}

export function emojiDe(atajo) {
  return ATAJOS.get(atajo) || null;
}

const PIEZA = /\[\[media:([0-9a-f]{12})\]\]|\[\[st:([a-z0-9_]{1,24})\]\]|(https:\/\/[^\s<>"]{1,300})|@([A-Za-z0-9_]{2,16})|(:[A-Za-z0-9_+-]{1,24}:)/g;

/**
 * trocear(texto, { yo }) -> [{ t: 'texto', v } | { t: 'emoji', e, atajo } | { t: 'mencion', nick, yo }
 *                             | { t: 'enlace', url, dominio } | { t: 'medio', id } | { t: 'sticker', nombre }]
 * Los atajos cortos (xD, :)) solo cuentan entre espacios. Un `http://` se queda como texto (solo https).
 */
export function trocear(t, { yo } = {}) {
  const fuente = String(t || '');
  const piezas = [];
  const conTexto = (v) => {
    if (!v) return;
    if (!CORTOS) { piezas.push({ t: 'texto', v }); return; }
    let i = 0;
    CORTOS.lastIndex = 0;
    for (let m = CORTOS.exec(v); m; m = CORTOS.exec(v)) {
      const ini = m.index + m[1].length;
      if (ini > i) piezas.push({ t: 'texto', v: v.slice(i, ini) });
      piezas.push({ t: 'emoji', e: ATAJOS.get(m[2]), atajo: m[2] });
      i = ini + m[2].length;
    }
    if (i < v.length) piezas.push({ t: 'texto', v: v.slice(i) });
  };
  let i = 0;
  PIEZA.lastIndex = 0;
  for (let m = PIEZA.exec(fuente); m; m = PIEZA.exec(fuente)) {
    let pieza = null;
    if (m[1]) pieza = { t: 'medio', id: m[1] };
    else if (m[2]) pieza = { t: 'sticker', nombre: m[2] };
    else if (m[3]) {
      const url = m[3].replace(/[.,;:!?)]+$/, '');
      try {
        const u = new URL(url);
        pieza = { t: 'enlace', url: u.href, dominio: u.hostname, largo: url.length };
        const interna = rutaInterna(u);
        if (interna) pieza.interna = interna;
      } catch { pieza = null; }
      if (pieza) {
        conTexto(fuente.slice(i, m.index));
        piezas.push(pieza);
        i = m.index + url.length;
        PIEZA.lastIndex = i;
        continue;
      }
    } else if (m[4]) pieza = { t: 'mencion', nick: m[4], yo: !!yo && m[4].toLowerCase() === yo.toLowerCase() };
    else if (m[5] && ATAJOS.has(m[5])) pieza = { t: 'emoji', e: ATAJOS.get(m[5]), atajo: m[5] };
    if (!pieza) continue;
    conTexto(fuente.slice(i, m.index));
    piezas.push(pieza);
    i = m.index + m[0].length;
  }
  conTexto(fuente.slice(i));
  // texto pegado: se juntan los trozos de texto seguidos
  return piezas.reduce((acc, p) => {
    const ult = acc[acc.length - 1];
    if (p.t === 'texto' && ult && ult.t === 'texto') ult.v += p.v;
    else acc.push(p);
    return acc;
  }, []);
}

const PROPIOS = new Set(['lobosmon.es', 'www.lobosmon.es']);
/**
 * Enlace a la propia web (lobosmon.es) -> ruta de la app, o null. Así la wiki se abre dentro y no «fuera de la app»:
 * https://lobosmon.es/wiki/criar -> #/wiki/criar; https://lobosmon.es/app2/#/clan/ranking -> #/clan/ranking.
 */
export function rutaInterna(u) {
  if (!u || !PROPIOS.has(u.hostname)) return null;
  if (/^#\/[A-Za-z0-9/_-]{0,120}$/.test(u.hash) && /^\/(app2\/?)?$/.test(u.pathname)) return u.hash;
  const w = /^\/wiki(\/[a-z0-9/_-]{0,120})?\/?$/i.exec(u.pathname);
  if (w && !u.search) return `#/wiki${(w[1] || '').replace(/\/+$/, '').toLowerCase()}`;
  return null;
}

/** ¿Te nombra este mensaje? (Clan: el worker manda `para`; Alianza: se mira el texto, como VentanaChat.mencion). */
export function teNombra(msg, yo) {
  if (!yo || msg.propio) return false;
  const k = yo.toLowerCase();
  if (Array.isArray(msg.para) && msg.para.some((n) => n.toLowerCase() === k)) return true;
  return new RegExp(`(^|[^A-Za-z0-9_])@?${yo.replace(/[^A-Za-z0-9_]/g, '')}(?![A-Za-z0-9_])`, 'i').test(msg.texto || '');
}

// ---------- fechas y agrupado ----------

const DIAS = ['domingo', 'lunes', 'martes', 'miércoles', 'jueves', 'viernes', 'sábado'];
const MESES = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto', 'septiembre', 'octubre', 'noviembre', 'diciembre'];
const dos = (n) => String(n).padStart(2, '0');

export function claveDia(ts) {
  const d = new Date(ts);
  return `${d.getFullYear()}-${dos(d.getMonth() + 1)}-${dos(d.getDate())}`;
}

/** «Hoy», «Ayer» o «lunes 23 de noviembre». */
export function rotuloDia(ts, ahora = Date.now()) {
  const k = claveDia(ts);
  if (k === claveDia(ahora)) return 'Hoy';
  if (k === claveDia(ahora - 86400000)) return 'Ayer';
  const d = new Date(ts);
  return `${DIAS[d.getDay()]} ${d.getDate()} de ${MESES[d.getMonth()]}`;
}

export function hora(ts) {
  const d = new Date(ts);
  return `${dos(d.getHours())}:${dos(d.getMinutes())}`;
}

/** «hace 3 min», «hace 2 h», «hace 4 días». */
const RANGOS = { lider: 'Líder', colider: 'Colíder', miembro: 'Miembro' };
/** Rango del clan para enseñar: 'lider' -> 'Líder'; otro texto, con mayúscula; sin dato, null (no se pinta «—»). */
export function rotuloRango(r) {
  if (typeof r !== 'string' || !r.trim()) return null;
  const t = r.trim().toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/[ -]/g, '');
  return RANGOS[t] || `${r.trim()[0].toUpperCase()}${r.trim().slice(1, 20)}`;
}

export function haceCuanto(ts, ahora = Date.now()) {
  const s = Math.max(0, Math.round((ahora - ts) / 1000));
  // hacia abajo: con redondeo salían «hace 60 min» y «hace 24 h»
  if (s < 60) return 'ahora';
  if (s < 3600) return `hace ${Math.floor(s / 60)} min`;
  if (s < 86400) return `hace ${Math.floor(s / 3600)} h`;
  const d = Math.floor(s / 86400);
  return d === 1 ? 'hace 1 día' : `hace ${d} días`;
}

/**
 * Marca cada mensaje con lo que necesita la lista: { msg, nuevoDia, seguido }.
 * Seguido = mismo autor, mismo día y menos de 5 min (como app.js:131 y VentanaChat.java:719).
 */
export function agrupar(mensajes) {
  let ant = null;
  return mensajes.map((msg) => {
    const dia = claveDia(msg.ts);
    const nuevoDia = !ant || claveDia(ant.ts) !== dia;
    const seguido = !nuevoDia && !!ant && ant.autor === msg.autor && msg.ts - ant.ts < AGRUPAR_MS && !msg.resp && !ant.sistema && !msg.sistema;
    ant = msg;
    return { msg, nuevoDia, seguido };
  });
}

/** Mensajes de Clan sin leer: posteriores a `leido` y de otros. */
export function sinLeer(mensajes, leido) {
  return mensajes.filter((m) => !m.propio && m.ts > leido).length;
}

/** Color de autor estable (0-5) a partir del nick: el tema lo traduce a su paleta. */
export function colorAutor(nick) {
  let h = 0;
  for (const c of String(nick).toLowerCase()) h = (h * 31 + c.charCodeAt(0)) >>> 0;
  return h % 6;
}

/** Tipos y tamaño que acepta el servidor de medios (media.py: 60 MB, imagen o vídeo). */
export const MAX_ARCHIVO = 60 * 1024 * 1024;
export function archivoValido({ type = '', size = 0, name = '' } = {}) {
  if (!size) return 'El archivo está vacío.';
  if (size > MAX_ARCHIVO) return 'Pasa de 60 MB.';
  const ext = (name.split('.').pop() || '').toLowerCase();
  const imagen = /^image\/(png|jpeg|webp|bmp|gif)$/.test(type) || ['png', 'jpg', 'jpeg', 'webp', 'bmp', 'gif'].includes(ext);
  const video = /^video\//.test(type) || ['mp4', 'mov', 'mkv', 'webm'].includes(ext);
  return imagen || video ? null : 'Solo imágenes (PNG, JPG, WebP, GIF) o vídeos (MP4, MOV, MKV, WebM).';
}

/** Peso legible: «2,4 MB», «640 KB». */
export function peso(bytes) {
  if (bytes >= 1024 * 1024) return `${(bytes / 1024 / 1024).toFixed(1).replace('.', ',')} MB`;
  return `${Math.max(1, Math.round(bytes / 1024))} KB`;
}
