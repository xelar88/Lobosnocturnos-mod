// Chat · compositor (parte 06, apartado 4.7): caja que crece hasta 5 líneas, Intro envía y Mayús+Intro salta de
// línea, contador solo cuando faltan menos de 30, borrador por canal y conversación (Esc nunca pierde texto), barra
// «Respondiendo a …», bandeja de adjunto con progreso, autocompletado de :emojis: y @nicks, y los estados que
// bloquean el envío con su motivo en la propia caja. Enviar es el único botón primario de la pantalla.

import { el, ico } from '../ui/dom.js';
import { boton } from '../ui/boton.js';
import * as capas from '../capas.js';
import { limpiar, peso } from './texto.js';
import * as emojis from './emojis.js';

const CLAVE = 'lobos.chat.borrador.';
const borradores = new Map();

function leerBorrador(clave) {
  if (borradores.has(clave)) return borradores.get(clave);
  try { return localStorage.getItem(CLAVE + clave) || ''; } catch { return ''; }
}
function guardarBorrador(clave, texto) {
  borradores.set(clave, texto);
  try {
    if (texto) localStorage.setItem(CLAVE + clave, texto.slice(0, 600));
    else localStorage.removeItem(CLAVE + clave);
  } catch { /* sin almacenamiento: queda en memoria */ }
}

/**
 * crearCompositor({ clave, max, puedeResponder, adjuntos (o null), nicks(), alEnviar(texto, { resp, medio }) -> bool,
 *                   placeholder })
 * -> { nodo, responder(msg), bloquear({ texto, accion } | null), aviso(texto, ms), foco(), max(n), desmontar() }
 */
// 29-nov-2026: tras un comando que lleva un jugador (/msg, /tpa, /pay…) sugiere los conectados al servidor (conectados()).
export const COMANDOS_NICK = /^\/(msg|tell|w|whisper|m|r|tpa|tpahere|tpask|tpaccept|tpdeny|pay|trade|duel|battle|invite|seen|p (?:member )?(?:add|promote|remove|demote|trust|kick)|clan invite)\s+([A-Za-z0-9_]{0,16})$/i;

export function crearCompositor({ clave, max, puedeResponder, adjuntos, nicks, conectados = () => [], alEnviar, placeholder, para = null }) {
  let limite = max;
  let respuesta = null;
  let bloqueo = null;
  let relojAviso = null;
  const area = el('textarea', {
    class: 'campo__entrada chat-comp__area', rows: '1', placeholder, 'aria-label': placeholder, maxlength: String(limite + 40),
    autocomplete: 'off', spellcheck: 'true', enterkeyhint: 'send',
  });
  area.value = leerBorrador(clave);
  const contador = el('span', { class: 'chat-comp__contador t-1 cifra', hidden: true, 'aria-live': 'polite' });
  const avisoNodo = el('div', { class: 'chat-comp__aviso t-2', role: 'status', hidden: true });
  const respNodo = el('div', { class: 'chat-comp__resp', hidden: true });
  const adjNodo = el('div', { class: 'chat-comp__adj', hidden: true });
  const idSug = `chat-sug-${Math.random().toString(36).slice(2, 8)}`;
  const sugerencias = el('div', { class: 'chat-comp__sug', role: 'listbox', hidden: true, 'aria-label': 'Sugerencias', id: idSug });
  // el foco se queda en la caja: el lector de pantalla sigue la sugerencia marcada por aria-activedescendant
  area.setAttribute('aria-autocomplete', 'list');
  area.setAttribute('aria-controls', idSug);
  area.setAttribute('aria-expanded', 'false');
  const btnEmojis = boton({ variante: 'icono', icono: 'cara', etiqueta: 'Emojis', clase: 'chat-comp__emojis' });
  btnEmojis.replaceChildren(ico('emoji', 20, { hoja: 'chat' }));
  const btnAdjuntar = adjuntos ? boton({ variante: 'icono', icono: 'foto', etiqueta: 'Adjuntar imagen o vídeo', clase: 'chat-comp__adjuntar' }) : null;
  if (btnAdjuntar) btnAdjuntar.replaceChildren(ico('adjuntar', 20, { hoja: 'chat' }));
  const btnEnviar = boton({ variante: 'primario', rotulo: 'Enviar', clase: 'chat-comp__enviar' });
  btnEnviar.prepend(ico('enviar', 16, { hoja: 'chat' }));
  const campo = el('label', { class: 'campo chat-comp__campo' }, area, contador);
  const fila = el('div', { class: 'chat-comp__fila' }, btnAdjuntar, campo, btnEmojis, btnEnviar);
  // Chat sellado (23-chat-sellado.md, riesgo 7): a quién va el mensaje, escrito por el código del jar (no por el CSS del
  // tema), justo encima de la caja. para = { canal, texto } (p. ej. { canal: 'susurros', texto: 'Pepe (privado)' }).
  const paraNodo = para ? el('p', { class: 'chat-comp__para t-1', 'data-canal': para.canal, 'aria-live': 'polite' }, 'Para: ', el('strong', { class: 'chat-comp__para-quien', text: para.texto })) : null;
  if (paraNodo) area.setAttribute('aria-label', `${placeholder} Para: ${para.texto}`);
  const nodo = el('form', { class: 'chat-comp', 'aria-label': para ? `Escribir mensaje. Para: ${para.texto}` : 'Escribir mensaje' }, avisoNodo, respNodo, adjNodo, sugerencias, paraNodo, fila, adjuntos ? adjuntos.entrada : null);

  function crecer() {
    // 3-dic-2026: en una línea que cabe no se toca el alto (cada cambio de rows obligaba a recalcular la página al teclear)
    if (area.rows === 1 && area.scrollHeight <= area.clientHeight + 1) return;
    area.rows = 1;
    const lineas = Math.min(5, Math.max(1, Math.round(area.scrollHeight / Math.max(1, parseFloat(getComputedStyle(area).lineHeight) || 20))));
    area.rows = lineas;
  }
  function pintarContador() {
    const resta = limite - limpiar(area.value, 9999).length;
    contador.hidden = resta >= 30;
    contador.textContent = String(resta);
    contador.classList.toggle('chat-comp__contador--pasado', resta < 0);
  }
  function puedeEnviar() {
    const adj = adjuntos && adjuntos.estado;
    if (bloqueo) return false;
    if (adj && (!adj.listo || adj.error)) return false;
    const n = limpiar(area.value, 9999).length;
    return (n > 0 || (adj && adj.listo)) && n <= limite - (adj && adj.listo ? 24 : 0);
  }
  function pintarEnviar() { btnEnviar.disabled = !puedeEnviar(); }

  function pintarResp() {
    respNodo.hidden = !respuesta;
    if (!respuesta) { respNodo.replaceChildren(); return; }
    respNodo.replaceChildren(ico('responder', 16, { hoja: 'chat' }),
      el('span', { class: 'chat-comp__resp-texto elipsis' }, 'Respondiendo a ', el('strong', { text: respuesta.autor }), ` · ${String(respuesta.texto || '').replace(/\[\[media:[0-9a-f]{12}\]\]/g, '[archivo]').trim() || '[archivo]'}`),
      boton({ variante: 'icono', icono: 'cerrar', etiqueta: 'No responder', alPulsar: () => { respuesta = null; pintarResp(); area.focus(); } }));
  }

  function pintarAdjunto(e) {
    adjNodo.hidden = !e;
    if (!e) { adjNodo.replaceChildren(); area.placeholder = placeholder; pintarEnviar(); return; }
    area.placeholder = 'Añade un pie (opcional)…';
    const barra = el('div', { class: 'barra barra--fluida barra--fina barra--moneda chat-comp__progreso', role: 'progressbar', 'aria-valuemin': '0', 'aria-valuemax': '100', 'aria-valuenow': String(e.progreso) },
      Array.from({ length: 10 }, (_, i) => {
        const lleno = Math.max(0, Math.min(10, Math.round((e.progreso - i * 10))));
        return el('span', { class: 'barra__seg', 'data-lleno': lleno > 0 ? String(lleno) : null });
      }));
    adjNodo.replaceChildren(
      el('span', { class: 'chat-comp__mini' }, e.vista ? el('img', { src: e.vista, alt: '', width: 48, height: 48 }) : ico(e.tipo === 'video' ? 'video' : 'imagen', 20, { hoja: 'chat' })),
      el('span', { class: 'chat-comp__adj-texto' },
        el('span', { class: 'chat-comp__adj-nombre elipsis', text: e.nombre }),
        el('span', { class: ['chat-comp__adj-dato t-1', e.error && 'chat-comp__adj-dato--mal'],
          text: e.error || (e.listo ? `Listo${e.peso ? ` · ${peso(e.peso)}` : ''}` : `Subiendo… ${e.progreso} %${e.peso ? ` · ${peso(e.peso)}` : ''}`) }),
        e.error || e.listo ? null : barra),
      boton({ variante: 'icono', icono: 'cerrar', etiqueta: e.listo ? 'Quitar el adjunto' : 'Cancelar la subida', alPulsar: () => { adjuntos.cancelar(); area.focus(); } }));
    pintarEnviar();
  }

  function enviar() {
    if (!puedeEnviar()) return;
    const adj = adjuntos && adjuntos.estado;
    let texto = limpiar(area.value, limite);
    let medio = null;
    if (adj && adj.listo) {
      medio = { id: adj.listo.id, tipo: adj.listo.tipo, w: adj.listo.w || undefined, h: adj.listo.h || undefined, dur: adj.listo.dur };
      texto = `[[media:${adj.listo.id}]]${texto ? ` ${texto}` : ''}`;
    }
    if (!texto) return;
    const ok = alEnviar(texto, { resp: respuesta, medio });
    if (ok === false) return;
    area.value = '';
    guardarBorrador(clave, '');
    respuesta = null;
    pintarResp();
    if (adjuntos) adjuntos.vaciar();
    crecer();
    pintarContador();
    pintarEnviar();
    cerrarSug();
  }

  // ---------- autocompletado ----------
  let sugs = [];
  let elegida = 0;
  function cerrarSug() {
    sugerencias.hidden = true;
    sugs = [];
    area.setAttribute('aria-expanded', 'false');
    area.removeAttribute('aria-activedescendant');
  }
  function marcarSug() {
    [...sugerencias.children].forEach((b, i) => b.setAttribute('aria-selected', String(i === elegida)));
    area.setAttribute('aria-activedescendant', `${idSug}-${elegida}`);
  }
  function palabraActual() {
    const hasta = area.value.slice(0, area.selectionStart);
    const c = COMANDOS_NICK.exec(hasta);
    if (c) return { texto: `/${c[2]}`, ini: hasta.length - c[2].length, comando: true };
    const m = /(^|\s)([:@][A-Za-z0-9_+-]{2,24})$/.exec(hasta);
    return m ? { texto: m[2], ini: hasta.length - m[2].length } : null;
  }
  function pintarSug() {
    const p = palabraActual();
    if (!p) { cerrarSug(); return; }
    const q = p.texto.slice(1).toLowerCase();
    if (p.comando) {
      const todos = [...new Set([...conectados(), ...nicks()])];
      sugs = todos.filter((n) => n.toLowerCase().startsWith(q) && n.toLowerCase() !== q).slice(0, 8).map((n) => ({ insertar: `${n} `, rotulo: n }));
    } else if (p.texto[0] === '@') {
      sugs = nicks().filter((n) => n.toLowerCase().startsWith(q)).slice(0, 6).map((n) => ({ insertar: `@${n} `, rotulo: `@${n}` }));
    } else {
      sugs = emojis.lista().filter((e) => e.atajos.some((a) => a.toLowerCase().startsWith(`:${q}`))).slice(0, 8)
        .map((e) => ({ insertar: `${e.id} `, rotulo: e.id, e }));
    }
    if (!sugs.length) { cerrarSug(); return; }
    elegida = 0;
    sugerencias.replaceChildren(...sugs.map((s, i) => el('button', {
      class: 'chat-comp__sug-op', type: 'button', role: 'option', 'aria-selected': String(i === elegida), 'data-i': i, id: `${idSug}-${i}`, tabindex: '-1',
    }, s.e ? emojis.nodo(s.e, 20) : null, el('span', { class: 'elipsis', text: s.rotulo }))));
    sugerencias.hidden = false;
    area.setAttribute('aria-expanded', 'true');
    marcarSug();
  }
  function aplicarSug(i) {
    const s = sugs[i];
    const p = palabraActual();
    if (!s || !p) return;
    const fin = area.selectionStart;
    area.value = area.value.slice(0, p.ini) + s.insertar + area.value.slice(fin);
    const pos = p.ini + s.insertar.length;
    area.setSelectionRange(pos, pos);
    cerrarSug();
    alEscribir();
  }
  sugerencias.addEventListener('mousedown', (e) => {
    const b = e.target.closest('.chat-comp__sug-op');
    if (!b) return;
    e.preventDefault();
    aplicarSug(Number(b.dataset.i));
  });

  function insertar(t) {
    const ini = area.selectionStart ?? area.value.length;
    const fin = area.selectionEnd ?? ini;
    const antes = area.value.slice(0, ini);
    const pieza = `${antes && !/\s$/.test(antes) ? ' ' : ''}${t} `;
    area.value = antes + pieza + area.value.slice(fin);
    const pos = ini + pieza.length;
    area.setSelectionRange(pos, pos);
    alEscribir();
  }

  let relojBorrador = 0;
  function alEscribir() {
    // el borrador se guarda al parar de escribir (300 ms), no en cada tecla; vacío, al momento
    clearTimeout(relojBorrador);
    borradores.set(clave, area.value); // en memoria al momento (al volver a este chat sale tal cual)
    if (!area.value) guardarBorrador(clave, '');
    else relojBorrador = setTimeout(() => guardarBorrador(clave, area.value), 300);
    crecer();
    pintarContador();
    pintarEnviar();
  }

  area.addEventListener('input', () => { alEscribir(); pintarSug(); });
  area.addEventListener('keydown', (e) => {
    if (!sugerencias.hidden && sugs.length) {
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
        e.preventDefault();
        elegida = (elegida + (e.key === 'ArrowDown' ? 1 : sugs.length - 1)) % sugs.length;
        marcarSug();
        return;
      }
      if ((e.key === 'Enter' && !e.isComposing) || (e.key === 'Tab' && !e.shiftKey)) { e.preventDefault(); aplicarSug(elegida); return; }
      if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); cerrarSug(); return; }
    }
    if (e.key === 'Escape' && respuesta) { e.preventDefault(); e.stopPropagation(); respuesta = null; pintarResp(); return; }
    if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); enviar(); }
  });
  area.addEventListener('blur', () => setTimeout(cerrarSug, 120));
  // vía 1: pegar una imagen
  area.addEventListener('paste', (e) => {
    if (!adjuntos || !e.clipboardData) return;
    const f = [...e.clipboardData.files].find((x) => /^(image|video)\//.test(x.type));
    if (f) { e.preventDefault(); adjuntos.desdeArchivo(f, 'pegar'); }
  });
  nodo.addEventListener('submit', (e) => { e.preventDefault(); enviar(); });
  btnEnviar.addEventListener('click', enviar);
  if (btnAdjuntar) btnAdjuntar.addEventListener('click', () => adjuntos.elegir());

  // selector de emojis en una capa, sobre el compositor
  let cerrarSel = null;
  btnEmojis.addEventListener('click', () => {
    if (cerrarSel) { cerrarSel(); return; }
    const sel = emojis.selector({ alElegir: (id) => insertar(id) });
    const fondo = el('div', { class: 'capas__fondo chat-capa-emo' }, el('div', { class: 'capa chat-capa-emo__caja' }, sel));
    fondo.addEventListener('mousedown', (e) => { if (e.target === fondo) cerrarSel(); });
    btnEmojis.setAttribute('aria-pressed', 'true');
    cerrarSel = capas.abrir({ nodo: fondo, alCerrar: () => { cerrarSel = null; btnEmojis.setAttribute('aria-pressed', 'false'); area.focus(); } });
  });

  crecer();
  pintarContador();
  pintarEnviar();

  return {
    nodo,
    area,
    responder(msg) { if (!puedeResponder || !msg) return; respuesta = msg; pintarResp(); if (!area.disabled) area.focus(); },
    bloqueado: () => !!bloqueo,
    bloquear(b) {
      const estaba = !!bloqueo;
      bloqueo = b;
      area.disabled = !!b;
      if (b) cerrarSug();
      if (btnAdjuntar) btnAdjuntar.disabled = !!b;
      btnEmojis.disabled = !!b;
      avisoNodo.hidden = !b;
      if (b) {
        avisoNodo.replaceChildren(...[ico(b.icono || 'info', 16), el('span', { text: b.texto }),
          b.accion ? boton({ variante: 'secundario', rotulo: b.accion.rotulo, alPulsar: b.accion.alPulsar }) : null].filter(Boolean));
      }
      nodo.classList.toggle('chat-comp--bloqueado', !!b);
      pintarEnviar();
      // al desbloquear (reconectado), si el foco se perdió al deshabilitar la caja, vuelve a ella
      if (estaba && !b && (!document.activeElement || document.activeElement === document.body)) area.focus();
    },
    /** Aviso pasajero (p. ej. «Espera un momento.» 3 s) sin bloquear lo escrito. */
    aviso(texto, ms = 3000) {
      if (bloqueo) return;
      clearTimeout(relojAviso);
      avisoNodo.hidden = false;
      avisoNodo.replaceChildren(ico('aviso', 16), el('span', { text: texto }));
      relojAviso = setTimeout(() => { if (!bloqueo) avisoNodo.hidden = true; }, ms);
    },
    adjunto: pintarAdjunto,
    insertar,
    foco() { if (!area.disabled) area.focus(); },
    max(n) { limite = n; area.maxLength = n + 40; pintarContador(); pintarEnviar(); },
    desmontar() { clearTimeout(relojAviso); if (cerrarSel) cerrarSel(); },
  };
}
