// Autocompletado de nicks (29-nov-2026): lista propia bajo un campo de texto con los jugadores conectados al
// servidor (op juego.jugadores del mod) y, delante, los que se pasen en `primero` (amigos, miembros…). No usa
// <datalist>: en el navegador del juego sus menús nativos no siempre se pintan. Flechas, Enter, Tab y Esc.
//   autocompletarNicks(input, { juego, primero: () => [nicks], excluir: (nick) => bool })

import { el } from './dom.js';

const NICK = /^[A-Za-z0-9_]{2,16}$/;
let cache = { t: 0, lista: [], pidiendo: null };

/** Conectados al servidor (15 s de caché). [] fuera del juego o sin la op. */
export function conectados(juego) {
  if (!juego || !juego.tiene || !juego.tiene('juego.jugadores')) return Promise.resolve([]);
  if (Date.now() - cache.t < 15000) return Promise.resolve(cache.lista);
  if (cache.pidiendo) return cache.pidiendo;
  cache.pidiendo = juego.pedir('juego.jugadores', {})
    .then((r) => { cache = { t: Date.now(), lista: (r && Array.isArray(r.jugadores) ? r.jugadores : []).filter((n) => NICK.test(n)).slice(0, 500), pidiendo: null }; return cache.lista; })
    .catch(() => { cache.pidiendo = null; return cache.lista; });
  return cache.pidiendo;
}

/** Sugerencias (puro): primero los preferidos que encajan, luego los conectados; sin repetir ni excluidos. */
export function sugerir(q, { primero = [], lista = [], excluir = () => false, n = 8 } = {}) {
  const t = String(q || '').trim().toLowerCase();
  const vistos = new Set();
  const out = [];
  for (const nick of [...primero, ...lista]) {
    const k = String(nick).toLowerCase();
    if (!NICK.test(nick) || vistos.has(k) || excluir(nick) || (t && !k.includes(t)) || k === t) continue;
    vistos.add(k);
    out.push(nick);
  }
  // los que empiezan por lo escrito, antes
  return out.sort((a, b) => Number(b.toLowerCase().startsWith(t)) - Number(a.toLowerCase().startsWith(t))).slice(0, n);
}

export function autocompletarNicks(input, { juego, primero = () => [], excluir = () => false } = {}) {
  const caja = el('span', { class: 'nicks' });
  const lista = el('div', { class: 'nicks__lista', role: 'listbox', hidden: true });
  if (input.parentNode) input.replaceWith(caja);
  caja.append(input, lista);
  input.setAttribute('autocomplete', 'off');
  input.setAttribute('role', 'combobox');
  input.setAttribute('aria-autocomplete', 'list');
  input.setAttribute('aria-expanded', 'false');
  let ops = [];
  let i = -1;
  let enLinea = [];
  conectados(juego).then((l) => { enLinea = l; });

  const cerrar = () => { lista.hidden = true; input.setAttribute('aria-expanded', 'false'); i = -1; };
  const marcar = () => [...lista.children].forEach((b, k) => b.setAttribute('aria-selected', String(k === i)));
  const elegir = (nick) => {
    input.value = nick;
    input.dispatchEvent(new Event('input', { bubbles: true }));
    cerrar();
  };
  const pintar = () => {
    const pref = primero() || [];
    ops = sugerir(input.value, { primero: pref, lista: enLinea, excluir });
    if (!ops.length || document.activeElement !== input) { cerrar(); return; }
    const enSet = new Set(enLinea.map((n) => n.toLowerCase()));
    lista.replaceChildren(...ops.map((n) => el('button', { class: 'nicks__op', type: 'button', role: 'option', tabindex: '-1' },
      el('span', { class: 'presencia', 'data-estado': enSet.has(n.toLowerCase()) ? 'linea' : 'fuera', 'aria-hidden': 'true' }),
      el('span', { class: 'elipsis', text: n }))));
    i = -1;
    lista.hidden = false;
    input.setAttribute('aria-expanded', 'true');
  };
  input.addEventListener('input', (e) => { if (e.isTrusted !== false) pintar(); });
  input.addEventListener('focus', () => conectados(juego).then((l) => { enLinea = l; pintar(); }));
  input.addEventListener('blur', () => setTimeout(cerrar, 120));
  input.addEventListener('keydown', (e) => {
    if (lista.hidden) return;
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      i = (i + (e.key === 'ArrowDown' ? 1 : -1) + ops.length) % ops.length;
      marcar();
    } else if ((e.key === 'Enter' || e.key === 'Tab') && i >= 0) {
      e.preventDefault();
      e.stopPropagation();
      elegir(ops[i]);
    } else if (e.key === 'Escape') {
      e.preventDefault();
      e.stopPropagation();
      cerrar();
    }
  });
  lista.addEventListener('mousedown', (e) => {
    const b = e.target.closest('.nicks__op');
    if (!b) return;
    e.preventDefault();
    elegir(ops[[...lista.children].indexOf(b)]);
  });
  return caja;
}
