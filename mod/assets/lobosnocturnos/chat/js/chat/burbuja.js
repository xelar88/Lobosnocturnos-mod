// Chat · la burbuja real (parte 06, apartado 4.3). Es el marcado que tocan las categorías «Burbujas» y «Mis
// mensajes» del Taller (css/personalizar.css, apartados 27 y 28) y el que usan sus miniaturas (js/taller/escenas.js).
//
//   article.burbuja[.burbuja--mia][.burbuja--mencion][.burbuja--seguida][data-autor=0-5][data-estado]
//     span.burbuja__cara (la .jug__cara)
//     div.burbuja__caja
//       header.burbuja__cab > button.burbuja__nick + [etiq] + time.burbuja__hora
//       [button.burbuja__cita]          respuesta: autor y una línea del original
//       p.burbuja__texto                texto con emojis, menciones y enlaces (todo como nodos)
//       [div.burbuja__medio]            hueco reservado con el ancho y alto del medio
//       [div.burbuja__reac]             reacciones (solo Clan)
//       [p.burbuja__estado]             «Enviando…» / «Sin confirmar · Reintentar»
//     div.burbuja__acciones             Responder · Reaccionar · Mensaje privado · Pedir TP · Más (Copiar, Ver perfil…)
//
// Todo dato del jugador entra como texto o atributo (nunca HTML). Los botones llevan data-accion y la lista los
// atiende con un solo oyente; la burbuja no escucha nada.

import { el, ico } from '../ui/dom.js';
import { cara } from '../ui/jugador.js';
import { trocear, hora, colorAutor } from './texto.js';
import { nodo as nodoEmoji, nodoReaccion } from './emojis.js';
import { urlMedio } from './conexion.js';
import { de as decoDe } from './decos.js';
import { articulo } from '../perfil/datos.js';

const icoChat = (n, t = 16) => ico(n, t, { hoja: 'chat' });
// por qué no salió un mensaje (el código del puente o el motivo del evento chatFallo)
const MOTIVO = {
  no_disponible: 'No enviado: solo funciona dentro de DiosesMon.',
  limite: 'No enviado: vas muy rápido.',
  desactivados: 'No enviado: tiene los mensajes privados desactivados.',
  sin_mundo: 'No enviado: no estás en el servidor.',
  cancelado: 'No enviado: lo cancelaste en el juego.',
};

function boton(accion, icono, etiqueta, extra = {}) {
  return el('button', { class: 'btn btn--icono burbuja__accion', type: 'button', 'data-accion': accion, 'aria-label': etiqueta, ...extra },
    icono.startsWith('!') ? ico(icono.slice(1), 16) : icoChat(icono));
}

/** Texto de un mensaje como nodos. grande = solo emojis (1-3): se pintan más grandes. */
export function textoEnNodos(texto, { yo } = {}) {
  const piezas = trocear(texto, { yo }).filter((p) => p.t !== 'medio');
  // sin el código del medio quedan espacios sueltos en los bordes
  if (piezas.length && piezas[0].t === 'texto') piezas[0] = { ...piezas[0], v: piezas[0].v.trimStart() };
  if (piezas.length && piezas[piezas.length - 1].t === 'texto') piezas[piezas.length - 1] = { ...piezas[piezas.length - 1], v: piezas[piezas.length - 1].v.trimEnd() };
  while (piezas.length && piezas[0].t === 'texto' && !piezas[0].v) piezas.shift();
  const soloEmojis = piezas.length > 0 && piezas.length <= 3 && piezas.every((p) => p.t === 'emoji' || (p.t === 'texto' && !p.v.trim()));
  const nodos = piezas.map((p) => {
    switch (p.t) {
      case 'texto': return document.createTextNode(p.v);
      case 'emoji': return nodoEmoji(p.e, soloEmojis ? 40 : 20, p.atajo);
      case 'mencion': return el('span', { class: ['mencion', p.yo && 'mencion--yo'], text: `@${p.nick}` });
      case 'enlace': if (p.interna) return el('a', { class: 'burbuja__enlace burbuja__enlace--interno', href: p.interna, title: 'Se abre en la app' }, p.url.replace(/^https:\/\/(www\.)?/, ''));
        return el('a', { class: 'burbuja__enlace', href: p.url, 'data-accion': 'enlace', 'data-url': p.url, rel: 'noopener noreferrer' }, p.url);
      case 'sticker': return el('span', { class: 'burbuja__sticker', text: `[[st:${p.nombre}]]` });
      default: return null;
    }
  });
  return { nodos, soloEmojis };
}

function medio(m) {
  const w = m.w || 320;
  const h = m.h || 180;
  const caja = el('div', { class: ['burbuja__medio', `burbuja__medio--${m.tipo}`], 'data-id': m.id });
  const img = el('img', {
    class: 'burbuja__img', alt: m.tipo === 'video' ? 'Vídeo' : 'Imagen', width: w, height: h, loading: 'lazy', decoding: 'async', draggable: 'false',
    src: urlMedio(m.id, m.tipo === 'video' ? 'poster.webp' : 'mini.webp'),
  });
  // medios de antes de la web nueva: sin mini.webp ni póster; se prueba img.png y, si tampoco, «caducado»
  let intento = 0;
  img.addEventListener('error', () => {
    intento += 1;
    if (intento === 1 && m.tipo === 'imagen') { img.src = urlMedio(m.id, 'img.png'); return; }
    caja.replaceChildren(el('span', { class: 'burbuja__caducado t-1' }, icoChat(m.tipo === 'video' ? 'video' : 'imagen', 16),
      m.tipo === 'video' ? 'Vídeo no disponible (los archivos duran 30 días).' : 'Archivo caducado (duran 30 días).'));
    caja.classList.add('burbuja__medio--roto');
  });
  caja.append(el('button', { class: 'burbuja__ver', type: 'button', 'data-accion': 'medio', 'data-medio': m.id, 'aria-label': m.tipo === 'video' ? 'Ver vídeo' : 'Ver imagen' },
    img, m.tipo === 'video' ? el('span', { class: 'burbuja__play' }, icoChat('reproducir', 24)) : null));
  return caja;
}

function reacciones(msg, yo, puedeMas) {
  const fila = el('div', { class: 'burbuja__reac' });
  for (const [emoji, nicks] of Object.entries(msg.reac || {})) {
    const mia = nicks.some((n) => n.toLowerCase() === String(yo).toLowerCase());
    fila.append(el('button', {
      class: 'burbuja__reac-op', type: 'button', 'data-accion': 'reac', 'data-emoji': emoji, 'aria-pressed': String(mia),
      'aria-label': `${emoji}: ${nicks.join(', ')}`, 'data-quien': nicks.slice(0, 8).join(', ') + (nicks.length > 8 ? ` y ${nicks.length - 8} más` : ''),
    }, nodoReaccion(emoji, 16), el('span', { class: 'burbuja__reac-n cifra', text: nicks.length })));
  }
  if (puedeMas && fila.childElementCount) fila.append(boton('reaccionar', 'reaccionar', 'Añadir reacción', { class: 'btn btn--icono burbuja__reac-mas' }));
  return fila.childElementCount ? fila : null;
}

/**
 * burbuja(msg, { yo, seguido, mencion, capacidades: { responder, reaccionar }, canal, juego: { susurrar, tp } })
 * juego: lo que se puede hacer con el autor en DiosesMon (Mensaje privado y Pedir TP); lo decide la vista.
 * msg: { id, autor, texto, ts, propio, estado?, resp?, reac, medio?, origen?, borrado?, antiguo? }
 */
export function burbuja(msg, { yo, seguido = false, mencion = false, capacidades = {}, canal = 'clan', juego = {} } = {}) {
  const pendiente = msg.estado === 'enviando' || msg.estado === 'sin-confirmar';
  const { nodos, soloEmojis } = msg.borrado ? { nodos: [], soloEmojis: false } : textoEnNodos(msg.texto, { yo });
  // lo que lleva puesto del armario (decos.js); en Alianza y Privados, igual que en Clan
  const d = decoDe(msg.autor) || {};
  const tit = d.titulo ? articulo(d.titulo) : null;
  const icn = d.icono ? articulo(d.icono) : null;
  const cab = el('header', { class: 'burbuja__cab' },
    el('button', { class: 'burbuja__nick elipsis', type: 'button', 'data-accion': 'nick', 'data-nick': msg.autor, 'data-color': d.color || null, text: msg.autor }),
    icn ? el('span', { class: 'burbuja__icono', 'data-articulo': icn.id, title: icn.nombre }, ico(icn.id, 14)) : null,
    tit ? el('span', { class: 'burbuja__titulo t-1', 'data-rareza': tit.rareza || 'comun', text: tit.nombre }) : null,
    msg.origen === 'discord' ? el('span', { class: 'etiq etiq--ejemplo burbuja__origen', text: 'Discord' }) : null,
    msg.clan && canal === 'alianza' ? el('span', { class: 'burbuja__clan t-1 elipsis', text: msg.clan }) : null,
    el('time', { class: 'burbuja__hora t-1', datetime: new Date(msg.ts).toISOString(), text: hora(msg.ts) }));
  const cita = msg.resp ? el('button', { class: 'burbuja__cita', type: 'button', 'data-accion': 'cita', 'data-cita': msg.resp.id, 'aria-label': `Respuesta a ${msg.resp.nick}: ir al mensaje` },
    el('span', { class: 'burbuja__cita-nick', text: msg.resp.nick }),
    el('span', { class: 'burbuja__cita-texto elipsis', text: String(msg.resp.texto || '').replace(/\[\[media:[0-9a-f]{12}\]\]/g, '[archivo]').trim() || '[archivo]' })) : null;
  const texto = msg.borrado
    ? el('p', { class: 'burbuja__texto burbuja__texto--borrado', text: 'Mensaje borrado por un admin' })
    : nodos.length ? el('p', { class: ['burbuja__texto', soloEmojis && 'burbuja__texto--grande'] }, nodos) : null;
  let estado = null;
  if (msg.estado === 'enviando') estado = el('p', { class: 'burbuja__estado t-1', role: 'status' }, icoChat('reloj', 12), 'Enviando…');
  else if (msg.estado === 'sin-confirmar') {
    estado = el('p', { class: 'burbuja__estado burbuja__estado--mal t-1', role: 'status' }, ico('aviso', 12),
      MOTIVO[msg.motivo] || 'Sin confirmar.',
      msg.motivo === 'desactivados' ? null : el('button', { class: 'btn btn--fantasma burbuja__reintentar', type: 'button', 'data-accion': 'reintentar', text: 'Reintentar' }));
  }
  const ajeno = !msg.propio && !pendiente;
  // Responder: en Clan cita el mensaje; en Alianza pone @autor en el compositor; en Privados enfoca el compositor
  const responde = !pendiente && !msg.borrado && (capacidades.responder || (canal !== 'clan' && ajeno));
  const acciones = el('div', { class: 'burbuja__acciones', role: 'toolbar', 'aria-label': `Acciones del mensaje de ${msg.autor}` },
    responde ? boton('responder', 'responder', canal === 'susurros' ? `Responder a ${msg.autor}` : 'Responder', { 'aria-keyshortcuts': 'R' }) : null,
    capacidades.reaccionar && !pendiente ? boton('reaccionar', 'reaccionar', 'Reaccionar') : null,
    ajeno && canal !== 'susurros' && juego.susurrar ? boton('susurrar', 'susurrar', `Mensaje privado a ${msg.autor}`, { 'aria-keyshortcuts': 'M' }) : null,
    ajeno && juego.tp ? boton('tp', 'tp', `Pedir TP a ${msg.autor}`, { 'aria-keyshortcuts': 'T' }) : null,
    boton('mas', 'mas', 'Más acciones', { 'aria-haspopup': 'menu', 'aria-keyshortcuts': 'Shift+F10' }));
  const resumen = msg.borrado ? 'mensaje borrado' : String(msg.texto || '').replace(/\[\[media:[0-9a-f]{12}\]\]/g, 'archivo').slice(0, 200);
  return el('article', {
    class: ['burbuja', msg.propio && 'burbuja--mia', mencion && 'burbuja--mencion', seguido && 'burbuja--seguida', msg.antiguo && 'burbuja--antigua'],
    id: `msg-${msg.id}`, 'data-id': msg.id, 'data-autor': colorAutor(msg.autor), 'data-estado': pendiente ? msg.estado : null, tabindex: '-1',
    'aria-label': `${msg.propio ? 'Tú' : msg.autor}, ${hora(msg.ts)}: ${resumen}`,
  },
  caraConMarco(msg.autor, d.marco),
  el('div', { class: 'burbuja__caja' }, cab, cita, texto,
    msg.medio && !msg.borrado ? medio(msg.medio) : null,
    reacciones(msg, yo, capacidades.reaccionar && !pendiente), estado),
  acciones);
}

/** La cara del autor con su marco del armario (mismas reglas .previa__cara[data-marco] que el perfil). */
function caraConMarco(nick, marco) {
  const n = cara(nick, { talla: 32, clase: 'burbuja__cara' });
  if (marco) { n.classList.add('previa__cara'); n.setAttribute('data-marco', marco); }
  return n;
}

/** Burbuja de sistema (avisos del worker, pagos en Susurros cuando existan). */
export function burbujaSistema(texto) {
  return el('p', { class: 'burbuja-sistema t-1', role: 'status' }, ico('info', 12), texto);
}
