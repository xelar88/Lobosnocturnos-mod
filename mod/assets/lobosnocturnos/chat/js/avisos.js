// Campana y lista de avisos (parte 02, apartado 4). BLOQUE 3: solo el hueco y la API.
// Quién genera cada aviso lo fijan Chat, Clan y el puente (bloque 13); aquí llaman a poner().

import { el, ico } from './ui/dom.js';
import { panel } from './ui/panel.js';
import { pintar as pintarEstado } from './estado.js';
import * as capas from './capas.js';
import { cara } from './ui/jugador.js';
import { tocar } from './ui/ajustes-web.js';

const NICK = /^[A-Za-z0-9_]{2,16}$/;

const ICONOS = { mencion: 'chat', susurro: 'chat', tp: 'adelante', monedas: 'moneda', logro: 'logro', pc: 'pc', sistema: 'info', servidor: 'campana' };
const lista = [];        // el más nuevo arriba, máximo 30
const oyentes = new Set();
let sinVer = 0;

/** avisos.poner({ tipo, titulo, texto, ruta, nick? }). Con nick, la fila lleva su cara (29-nov-2026). */
export function poner(aviso) {
  if (!(aviso.tipo in ICONOS)) throw new Error(`aviso desconocido: ${aviso.tipo}`);
  if (aviso.ruta && location.hash === aviso.ruta) return; // ya lo estás viendo: no se crea
  lista.unshift({ ...aviso, cuando: Date.now() });
  lista.length = Math.min(lista.length, 30);
  sinVer += 1;
  tocar('aviso');
  for (const fn of oyentes) fn(sinVer);
}

export function alCambiar(fn) {
  oyentes.add(fn);
  return () => oyentes.delete(fn);
}

/** Abre el panel en capa. Abrirlo marca todo como visto. */
export function abrir() {
  let cerrar = () => {};
  const contenido = el('div');
  if (!lista.length) {
    pintarEstado(contenido, { tipo: 'vacio', icono: 'campana', compacto: true, titulo: 'Sin avisos', texto: 'Menciones, susurros, cobros y logros aparecerán aquí.' });
  } else {
    for (const a of lista) {
      contenido.append(el('a', { class: 'fila', href: a.ruta || '#/inicio', on: { click: () => cerrar() } },
        NICK.test(a.nick || '')
          ? el('span', { class: 'avisos__cara' }, cara(a.nick, { talla: 24 }), el('span', { class: 'avisos__tipo' }, ico(ICONOS[a.tipo], 12)))
          : ico(ICONOS[a.tipo], 20),
        el('span', { class: 'fila__principal' }, el('span', { class: 'fuerte', text: a.titulo }), a.texto ? ` · ${a.texto}` : null)));
    }
  }
  const nodo = el('div', { class: 'capas__fondo' },
    el('div', { class: 'avisos capa', role: 'dialog', 'aria-label': 'Avisos' }, panel({ rotulo: 'Avisos', contenido })));
  nodo.addEventListener('mousedown', (e) => { if (e.target === nodo) cerrar(); });
  cerrar = capas.abrir({ nodo });
  sinVer = 0;
  for (const fn of oyentes) fn(0);
}
