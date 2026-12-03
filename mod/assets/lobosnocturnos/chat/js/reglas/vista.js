// Reglas remotas · lo que se ve (jar 6.0.4, 17-reglas-remotas.md §8 «Lo que hace la web para pintarlo sin cambios de
// mod»). Tres piezas, todas genéricas: salen de las categorías, listas y avisos que manda el mod, nunca de una lista
// fija de la web. Una categoría nueva del documento (con su nombre, color y botones) aparece sola en las tres.
//   - avisos (toasts) para cada evento `regla` con la app a la vista: «Categoría · nick», texto, cuenta atrás si la hay
//     y un botón por cada botón de la regla (regla.accion {inst, boton});
//   - la bandeja del chat: una franja por categoría con sus elementos vivos (invitaciones a raid, peticiones de TP…),
//     cada uno con su cuenta atrás y sus botones, y lo último que ha pasado en esa categoría (la raid en curso);
//   - el panel «Ahora en el servidor» de Inicio, con lo mismo.
// Los textos vienen del mod (ya recortados en js/reglas/estado.js) y se pintan con textContent.

import { el, ico, vaciar } from '../ui/dom.js';
import { boton, cargando } from '../ui/boton.js';
import { cara } from '../ui/jugador.js';
import { toast, siCancelado } from '../ui/toast.js';
import * as avisos from '../avisos.js';
import * as router from '../router.js';
import { haceCuanto } from '../chat/texto.js';

// icono de la categoría: «lobos:<icono>» de la app, o un objeto de Minecraft conocido; si no, la campana
const LOBOS = new Set(['inicio', 'chat', 'clan', 'campana', 'ranking', 'museo', 'tienda', 'miembros', 'logro', 'moneda', 'shiny',
  'legendario', 'huevo', 'ok', 'error', 'aviso', 'info', 'en-vivo', 'i-lobo', 'i-luna', 'i-hoja', 'i-gota', 'i-fuego', 'i-rayo', 'i-pokeball', 'i-copo',
  'i-huevo', 'i-estrella', 'i-dragon', 'i-corona']);
const OBJETOS = {
  'minecraft:ender_pearl': ['tp', 'chat'], 'minecraft:writable_book': ['susurrar', 'chat'], 'minecraft:wolf_spawn_egg': ['i-lobo'],
  'minecraft:white_banner': ['clan'], 'minecraft:nether_star': ['i-estrella'], 'minecraft:clock': ['reloj', 'chat'],
  'minecraft:emerald': ['moneda'], 'minecraft:egg': ['huevo'], 'minecraft:golden_helmet': ['i-corona'], 'minecraft:dragon_egg': ['i-dragon'],
};

/** Icono de app para un `icono` del documento. */
export function iconoDe(icono, talla = 20) {
  const s = String(icono || '');
  if (s.startsWith('lobos:') && LOBOS.has(s.slice(6))) return ico(s.slice(6), talla);
  const o = OBJETOS[s];
  if (o) return ico(o[0], talla, o[1] ? { hoja: o[1] } : undefined);
  return ico('campana', talla);
}

/** El título no se repite si ya lo dice la categoría («Raid» bajo «Raids»). */
const titulo = (t, cat) => (t && !String(cat.nombre).toLowerCase().startsWith(t.toLowerCase()) ? t : null);
const tono = (nodo, color) => { if (color && /^#[0-9a-fA-F]{6}$/.test(color)) nodo.style.setProperty('--_tono', color); return nodo; };
const seg = (hasta, ahora = Date.now()) => Math.max(0, Math.ceil((hasta - ahora) / 1000));
const aLaVista = (juego) => juego.visible !== false && (typeof document === 'undefined' || document.visibilityState !== 'hidden');

const MOTIVO = {
  denegado: 'Eso ya no está vivo.',
  limite: 'Espera un momento antes de repetirlo.',
  sin_mundo: 'Sin conexión con el servidor.',
  no_disponible: 'Esto no funciona en este servidor.',
  ocupado: 'El juego no contesta. Prueba otra vez.',
};

/** Pulsa un botón y avisa de cómo ha ido. b = el <button> (para el «cargando»). */
export function pulsar(rw, aviso, bot, b) {
  if (b) cargando(b, true);
  const quien = aviso.clave || aviso.campos.nick || '';
  // 3-dic-2026: la fila de la bandeja se va al pulsar, sin esperar al juego; si falla, vuelve
  const li = b && b.closest('.reglas__op');
  if (li) li.hidden = true;
  return rw.accion(aviso.inst, bot.id)
    .then((r) => { if (r && r.enviado) toast({ tipo: 'ok', texto: `${bot.texto}${quien ? ` · ${quien}` : ''}`, clave: `regla:${aviso.inst}` }); })
    .catch((e) => {
      if (li && li.isConnected) li.hidden = false;
      if (siCancelado(e)) return;
      toast({ tipo: 'error', texto: MOTIVO[e && e.codigo] || `No se ha podido: ${bot.texto}.`, clave: `regla:${aviso.inst}` });
    })
    .finally(() => { if (b) cargando(b, false); });
}

/** Botón de un elemento, con «confirmar» en dos pasos (3 s para el segundo clic). */
function botonRegla(rw, aviso, bot, i) {
  const b = boton({ variante: i === 0 ? 'primario' : 'secundario', rotulo: bot.texto, clase: 'reglas__boton' });
  if (bot.tecla) b.setAttribute('aria-keyshortcuts', bot.tecla === 'si' ? 'Alt+A' : 'Alt+X');
  let armado = 0;
  b.addEventListener('click', () => {
    if (bot.confirmar && Date.now() - armado > 3000) {
      armado = Date.now();
      b.querySelector('.btn__texto').textContent = '¿Seguro?';
      setTimeout(() => { if (b.isConnected) b.querySelector('.btn__texto').textContent = bot.texto; }, 3000);
      return;
    }
    pulsar(rw, aviso, bot, b);
  });
  return b;
}

// ---------------------------------------------------------------- avisos (toasts)

/**
 * instalarAvisos({ juego, rw }): una vez por página (desde chat/avisos-juego.js). Con la app cerrada no pinta nada:
 * lo enseña el mod en pantalla con el mismo aviso.
 */
export function instalarAvisos({ juego, rw }) {
  const conLista = new Map(); // inst -> toast de un elemento de lista: se va cuando el elemento deja de estar vivo
  return rw.on((ev) => {
    if (ev.tipo === 'lista') {
      const vivos = new Set(rw.pendientes().map((x) => x.inst));
      for (const [inst, t] of conLista) if (!vivos.has(inst)) { t.quitar(); conLista.delete(inst); }
      return;
    }
    if (ev.tipo !== 'regla' || !ev.nueva || ev.repaso) return;
    const a = ev.aviso;
    if (rw.propia(a.cat)) return; // Alianza y Privados tienen sus propios avisos
    const cat = rw.categoria(a.cat);
    if (a.estilo === 'panel' && a.lista) avisos.poner({ tipo: 'servidor', titulo: a.titulo || cat.nombre, texto: a.texto, ruta: '#/inicio' });
    if (!aLaVista(juego)) return;
    // en el chat ya está la bandeja con los mismos botones: el aviso sobraría
    if (a.lista && typeof location !== 'undefined' && location.hash.startsWith('#/chat')) return;
    // un botón con «confirmar» no se pulsa desde un aviso que se va solo: lleva a Inicio, donde pide el segundo clic
    const acciones = a.botones.map((bot) => (bot.confirmar
      ? { rotulo: 'Ver', alPulsar: () => router.ir('#/inicio') }
      : { rotulo: bot.texto, tecla: bot.tecla, alPulsar: () => pulsar(rw, a, bot) }));
    // con cara, la cabecera ya dice «Categoría · nick»: la línea es el texto; sin cara, título y texto
    const linea = a.cara && a.estilo === 'panel' ? (a.texto || a.titulo) : [titulo(a.titulo, cat), a.texto].filter(Boolean).join(' · ');
    const t = toast({
      canal: a.cat, rotulo: cat.nombre, tono: a.color || cat.color, icono: iconoDe(a.icono || cat.icono, 20),
      nick: a.cara, texto: linea || cat.nombre,
      hasta: a.hasta || undefined, clave: a.lista ? `regla:${a.lista}:${(a.clave || '').toLowerCase()}` : `regla:${a.cat}:${a.estilo}`,
      duracion: a.hasta ? Math.max(3000, a.hasta - Date.now() + 500) : a.estilo === 'corto' ? 4000 : 8000,
      acciones,
    });
    if (a.lista) conLista.set(a.inst, t);
  });
}

// ---------------------------------------------------------------- filas (bandeja y panel)

function fila(rw, x, ahora) {
  const s = el('span', { class: 'reglas__seg cifra t-2', 'aria-hidden': 'true' });
  const barra = el('progress', { class: 'reglas__barra', max: '100', value: '100', 'aria-hidden': 'true' });
  const aviso = { inst: x.inst, clave: x.clave, campos: x.campos };
  const li = tono(el('li', { class: 'reglas__op', 'data-inst': x.inst },
    x.cara ? cara(x.cara, { talla: 32 }) : el('span', { class: 'reglas__ico' }, iconoDe(x.categoria.icono, 20)),
    el('span', { class: 'reglas__texto' }, el('strong', { class: 'elipsis', text: x.titulo }), x.texto ? el('span', { class: 't-2 elipsis', text: x.texto }) : null),
    el('span', { class: 'reglas__tiempo' }, s, barra),
    x.botones.map((bot, i) => botonRegla(rw, aviso, bot, i))), x.color);
  const pasar = (t) => {
    const q = seg(x.hasta, t);
    s.textContent = `${q} s`;
    barra.value = x.total ? Math.max(0, Math.min(100, ((x.hasta - t) / x.total) * 100)) : 100;
    li.toggleAttribute('data-poco', q <= 10);
  };
  pasar(ahora);
  return { li, pasar, x };
}

/** Lo último de una categoría: «La raid comienza · ahora». */
function lineaActividad(act, ahora) {
  const u = act.ultimo;
  const t = [titulo(u.titulo, act.categoria), u.texto].filter(Boolean).join(' · ') || act.categoria.nombre;
  return el('p', { class: 'reglas__act t-2' }, el('span', { class: 'reglas__punto', 'aria-hidden': 'true' }), el('span', { class: 'elipsis', text: t }),
    el('span', { class: 'texto-3', text: ` · ${haceCuanto(u.ts, ahora)}` }));
}

/**
 * Pinta los grupos (uno por categoría) en `lista`: elementos vivos + actividad reciente.
 * actividadMs: hasta cuándo se enseña «lo último» (bandeja del chat: 5 min; Inicio: 15 min).
 */
function crearGrupos(rw, { actividadMs, excluir = () => false }) {
  const nodo = el('div', { class: 'reglas__grupos' });
  const filas = new Map(); // inst -> fila (se reutilizan: el foco y los clics no saltan con cada repaso)
  const anuncio = el('p', { class: 'solo-lector', 'aria-live': 'polite' });
  const anunciados = new Set();
  let firma = '';
  let actos = []; // [{ nodo, act }] para refrescar «hace X»

  function pintar() {
    const ahora = Date.now();
    const pend = rw.pendientes(ahora).filter((x) => !rw.propia(x.cat) && !excluir(x));
    const act = rw.actividad(ahora).filter((a) => ahora - a.ultimo.ts < actividadMs && !excluir(a));
    const cats = new Map();
    const grupo = (cat, categoria) => { if (!cats.has(cat)) cats.set(cat, { categoria, items: [], act: null }); return cats.get(cat); };
    for (const x of pend) grupo(x.cat, x.categoria).items.push(x);
    for (const a of act) grupo(a.cat, a.categoria).act = a;
    const orden = [...cats.entries()].sort((a, b) => (a[1].categoria.orden - b[1].categoria.orden) || a[0].localeCompare(b[0]));
    const nueva = JSON.stringify(orden.map(([id, g]) => [id, g.categoria.nombre, g.categoria.color, g.act && g.act.ultimo.inst,
      g.items.map((x) => [x.inst, x.titulo, x.texto, x.botones.map((b) => b.id).join()])]));
    if (nueva === firma) {
      for (const f of filas.values()) f.pasar(ahora);
      for (const a of actos) a.nodo.replaceWith(a.nodo = lineaActividad(a.act, ahora));
      return orden.length > 0;
    }
    firma = nueva;
    const vivos = new Set(pend.map((x) => x.inst));
    for (const [k] of filas) if (!vivos.has(k)) filas.delete(k);
    actos = [];
    vaciar(nodo);
    for (const [id, g] of orden) {
      const cab = el('h3', { class: 'reglas__cat t-1' }, iconoDe(g.categoria.icono, 16), el('span', { text: g.categoria.nombre }));
      const ul = el('ul', { class: 'reglas__lista' });
      for (const x of g.items) {
        let f = filas.get(x.inst);
        if (!f) { f = fila(rw, x, ahora); filas.set(x.inst, f); }
        f.pasar(ahora);
        ul.append(f.li);
        if (!anunciados.has(x.inst)) { anunciados.add(x.inst); anuncio.textContent = [x.titulo, x.texto].filter(Boolean).join(', '); }
      }
      let lin = null;
      if (g.act) { lin = lineaActividad(g.act, ahora); actos.push({ nodo: lin, act: g.act }); }
      nodo.append(tono(el('section', { class: 'reglas__grupo', 'data-cat': id, 'aria-label': g.categoria.nombre },
        cab, lin, g.items.length ? ul : null), g.categoria.color));
    }
    nodo.append(anuncio);
    return orden.length > 0;
  }
  return { nodo, pintar };
}

// ---------------------------------------------------------------- bandeja del chat

/**
 * crearBandejaReglas(rw) -> { nodo, pintar(), desmontar() }
 * Franja sobre la lista del chat, en cualquier canal, solo si hay algo vivo o reciente.
 */
export function crearBandejaReglas(rw) {
  const g = crearGrupos(rw, { actividadMs: 5 * 60000 });
  const nodo = el('section', { class: 'reglas reglas--chat', role: 'region', 'aria-label': 'Avisos del servidor', hidden: true }, g.nodo);
  const pintar = () => { nodo.hidden = !rw.activo || !g.pintar(); };
  const reloj = setInterval(() => { if (!nodo.hidden || rw.activo) pintar(); }, 500);
  const quitar = rw.on(() => pintar());
  pintar();
  return { nodo, pintar, desmontar() { clearInterval(reloj); quitar(); } };
}

// ---------------------------------------------------------------- panel de Inicio

/**
 * panelServidor(rw, { alCambiar }) -> { nodo, desmontar() }
 * «Ahora en el servidor»: invitaciones y peticiones vivas, y en qué va cada categoría (la raid en curso). Se esconde
 * si no hay nada; alCambiar(visible) para que Inicio reparta la rejilla.
 */
export function panelServidor(rw, { alCambiar = () => {} } = {}) {
  const g = crearGrupos(rw, { actividadMs: 15 * 60000 });
  const nodo = el('section', { class: 'panel inicio__srv reglas reglas--inicio', 'aria-label': 'Ahora en el servidor', hidden: true },
    el('div', { class: 'panel__cuerpo' },
      el('header', { class: 'panel__cab' }, el('h2', { class: 'panel__rotulo t-1 elipsis', text: 'Ahora en el servidor' })),
      el('div', { class: 'panel__contenido' }, g.nodo)));
  let antes = null;
  const pintar = () => {
    const ver = rw.activo && g.pintar();
    nodo.hidden = !ver;
    if (ver !== antes) { antes = ver; alCambiar(ver); }
  };
  const reloj = setInterval(pintar, 1000);
  const quitar = rw.on(() => pintar());
  pintar();
  return { nodo, pintar, desmontar() { clearInterval(reloj); quitar(); } };
}
