// Chat · bandeja de TP (parte 06, apartado 4.2; mod 6.0.3): franja fija sobre la lista, en cualquier canal, solo si
// hay algo vivo. Cada petición que te hacen: cara, nick, cuenta atrás real (la da el mod) con su barra, y los botones
// «Aceptar» (chat.tp aceptar) y «Rechazar» (chat.tp rechazar, jar 6.0.3). Tu propia petición enviada sale debajo con
// «Cancelar» (chat.tp cancelar). Teclas en el chat: Alt+A acepta y Alt+X rechaza la más antigua.

import { el, ico } from '../ui/dom.js';
import { boton, cargando } from '../ui/boton.js';
import { cara } from '../ui/jugador.js';
import { toast, siCancelado } from '../ui/toast.js';

const segundos = (hasta, ahora) => Math.max(0, Math.ceil((hasta - ahora) / 1000));

/**
 * crearBandejaTp(juego: juegoChat, { apagada }) -> { nodo, pintar(), aceptarPrimera(), rechazarPrimera(), desmontar() }
 * apagada(): true con el jar 6.0.4, donde el TP sale en la bandeja genérica de las reglas (js/reglas/vista.js).
 */
export function crearBandejaTp(juego, { apagada = () => false } = {}) {
  const lista = el('ul', { class: 'chat-tp__lista' });
  const anuncio = el('p', { class: 'solo-lector', 'aria-live': 'assertive' });
  const nodo = el('section', { class: 'chat-tp', role: 'region', 'aria-label': 'Teletransporte', hidden: true },
    el('span', { class: 'chat-tp__titulo t-1' }, ico('tp', 20, { hoja: 'chat' }), 'TP'), lista, anuncio);
  const filas = new Map(); // clave -> { li, seg, barra }
  const anunciados = new Set();

  function aceptar(nick, b) {
    if (b) cargando(b, true);
    return juego.tpAceptar(nick).then(() => toast({ tipo: 'ok', texto: `TP aceptado: ${nick} viene hacia ti.` }))
      .catch((e) => siCancelado(e) || toast({ tipo: 'error', texto: e && e.codigo === 'denegado' ? 'Esa petición ya no está viva.' : e && e.codigo === 'limite' ? 'Espera un segundo.' : 'No se ha podido aceptar el TP.' }))
      .finally(() => { if (b) cargando(b, false); });
  }
  function rechazar(nick, b) {
    if (b) cargando(b, true);
    return juego.tpRechazar(nick).then(() => toast({ tipo: 'info', texto: `Has rechazado el TP de ${nick}.` }))
      .catch((e) => siCancelado(e) || toast({ tipo: 'error', texto: e && e.codigo === 'denegado' ? 'Esa petición ya no está viva.' : 'No se ha podido rechazar el TP.' }))
      .finally(() => { if (b) cargando(b, false); });
  }
  function cancelar(b) {
    if (b) cargando(b, true);
    return juego.tpCancelar().then(() => toast({ tipo: 'info', texto: 'Petición de TP cancelada.' }))
      .catch((e) => siCancelado(e) || toast({ tipo: 'error', texto: e && e.codigo === 'denegado' ? 'Ya no tienes ninguna petición enviada.' : 'No se ha podido cancelar el TP.' }))
      .finally(() => { if (b) cargando(b, false); });
  }

  function filaEntrante(t) {
    const seg = el('span', { class: 'chat-tp__seg cifra t-2', 'aria-hidden': 'true' });
    const barra = el('progress', { class: 'chat-tp__barra', max: '100', value: '100', 'aria-hidden': 'true' });
    const bAceptar = boton({ variante: 'primario', icono: 'ok', rotulo: 'Aceptar', clase: 'chat-tp__aceptar' });
    bAceptar.setAttribute('aria-label', `Aceptar el TP de ${t.nick}`);
    bAceptar.setAttribute('aria-keyshortcuts', 'Alt+A');
    bAceptar.addEventListener('click', () => aceptar(t.nick, bAceptar));
    let bRechazar = null;
    if (juego.puede('rechazar')) {
      bRechazar = boton({ variante: 'secundario', icono: 'cerrar', rotulo: 'Rechazar', clase: 'chat-tp__rechazar' });
      bRechazar.setAttribute('aria-label', `Rechazar el TP de ${t.nick}`);
      bRechazar.setAttribute('aria-keyshortcuts', 'Alt+X');
      bRechazar.addEventListener('click', () => rechazar(t.nick, bRechazar));
    }
    const li = el('li', { class: 'chat-tp__op' }, cara(t.nick, { talla: 32 }),
      el('span', { class: 'chat-tp__texto' }, el('strong', { class: 'elipsis', text: t.nick }), el('span', { class: 't-2', text: 'quiere ir hacia ti' })),
      el('span', { class: 'chat-tp__tiempo' }, seg, barra), bAceptar, bRechazar);
    return { li, seg, barra };
  }

  function filaSaliente(s) {
    const seg = el('span', { class: 'chat-tp__seg cifra t-2', 'aria-hidden': 'true' });
    const barra = el('progress', { class: 'chat-tp__barra', max: '100', value: '100', 'aria-hidden': 'true' });
    const bCancelar = juego.puede('cancelar') ? boton({ variante: 'secundario', icono: 'cerrar', rotulo: 'Cancelar', clase: 'chat-tp__cancelar' }) : null;
    if (bCancelar) {
      bCancelar.setAttribute('aria-label', `Cancelar tu petición de TP a ${s.nick}`);
      bCancelar.addEventListener('click', () => cancelar(bCancelar));
    }
    const li = el('li', { class: 'chat-tp__op chat-tp__op--mia' }, cara(s.nick, { talla: 32 }),
      el('span', { class: 'chat-tp__texto' }, el('strong', { class: 'elipsis', text: `Tú → ${s.nick}` }), el('span', { class: 't-2', text: 'esperando a que acepte' })),
      el('span', { class: 'chat-tp__tiempo' }, seg, barra), bCancelar);
    return { li, seg, barra };
  }

  function pintar() {
    if (apagada()) { nodo.hidden = true; return; }
    const ahora = Date.now();
    const vivas = juego.tp.filter((x) => x.hasta > ahora);
    const sal = juego.tpSaliente && juego.tpSaliente.hasta > ahora ? juego.tpSaliente : null;
    nodo.hidden = vivas.length === 0 && !sal;
    const quedan = new Set(vivas.map((x) => `e:${x.nick.toLowerCase()}`));
    if (sal) quedan.add(`s:${sal.nick.toLowerCase()}`);
    for (const [k, f] of filas) if (!quedan.has(k)) { f.li.remove(); filas.delete(k); }
    const pasar = (k, t, total, hacer) => {
      let f = filas.get(k);
      if (!f) { f = hacer(t); filas.set(k, f); lista.append(f.li); }
      const s = segundos(t.hasta, ahora);
      f.seg.textContent = `${s} s`;
      f.barra.value = Math.max(0, Math.min(100, ((t.hasta - ahora) / total) * 100));
      f.li.toggleAttribute('data-poco', s <= 10);
    };
    for (const t of vivas) {
      pasar(`e:${t.nick.toLowerCase()}`, t, t.total || 30000, filaEntrante);
      if (!anunciados.has(t.nick.toLowerCase())) {
        anunciados.add(t.nick.toLowerCase());
        anuncio.textContent = `${t.nick} quiere teletransportarse a ti. Alt+A para aceptar.`;
      }
    }
    for (const n of [...anunciados]) if (!vivas.some((x) => x.nick.toLowerCase() === n)) anunciados.delete(n);
    if (sal) pasar(`s:${sal.nick.toLowerCase()}`, sal, 30000, filaSaliente);
  }

  const reloj = setInterval(() => { if (!nodo.hidden) pintar(); }, 500);
  const quitar = juego.on((ev) => { if (ev.tipo === 'tp' || ev.tipo === 'estado' || ev.tipo === 'tpRespuesta') pintar(); });
  pintar();
  const primera = () => juego.tp.filter((x) => x.hasta > Date.now()).sort((a, b) => a.hasta - b.hasta)[0] || null;
  return {
    nodo,
    pintar,
    aceptarPrimera() { const t = primera(); if (t) aceptar(t.nick); return !!t; },
    rechazarPrimera() { const t = primera(); if (t && juego.puede('rechazar')) rechazar(t.nick); return !!t; },
    desmontar() { clearInterval(reloj); quitar(); },
  };
}
