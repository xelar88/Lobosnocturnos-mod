// Chat · rail de miembros y tarjeta de miembro (parte 06, apartados 4.9 y 5.4). Tres estados: «En DiosesMon»
// (punto verde), «En la app» (punto hielo) y «Visto hace X» (sin punto); primero los conectados. Cada conectado al
// servidor lleva dos botones fijos a la derecha, como en el chat de 5.17: «Mensaje privado» y «Pedir TP» (este en dos
// pasos: «¿Seguro?» 4 s). La tarjeta enseña cara, nick, rango, estado y antigüedad, y tres acciones: Mensaje privado,
// Pedir TP y Ver perfil. Nada de equipo ni PC (decisión del dueño).
// «En DiosesMon» = la presencia del worker o la lista de conectados del servidor (juego.jugadores, jar 6.0.3): así se
// puede escribir o pedir TP a quien está en el servidor aunque no tenga la app abierta.

import { el, ico, vaciar } from '../ui/dom.js';
import { boton, cargando } from '../ui/boton.js';
import { cara } from '../ui/jugador.js';
import { dialogo } from '../ui/dialogo.js';
import { toast, siCancelado } from '../ui/toast.js';
import { haceCuanto, rotuloRango } from './texto.js';
import { abrirDejarNota, puedeDejarNota } from './notas.js';
import { vistoExacto } from '../perfil/datos.js';
import * as amigos from './amigos.js';

const ESTADO = { juego: 'En DiosesMon', app: 'En la app' };
const PUNTO = { juego: 'linea', app: 'app' };

/** Lista unificada: miembros (W9) si los hay; si no, solo los conectados de la presencia (W8). */
export function listaMiembros(clan, jc) {
  let lista;
  if (clan.miembros) {
    lista = clan.miembros.map((m) => {
      const p = clan.presencia.get(m.nick.toLowerCase());
      return { ...m, estado: p ? p.estado : m.estado };
    });
  } else {
    lista = [...clan.presencia.values()].map((p) => ({ nick: p.nick, estado: p.estado, visto: p.visto, rango: null, desde: null }));
  }
  // la lista del servidor manda sobre «En la app» o «desconectado»: si está en el tabulador, está en DiosesMon
  if (jc && jc.jugadores && jc.jugadores.length) {
    const enServidor = new Set(jc.jugadores.map((n) => n.toLowerCase()));
    lista = lista.map((m) => (enServidor.has(m.nick.toLowerCase()) && m.estado !== 'juego' ? { ...m, estado: 'juego' } : m));
  }
  return lista.sort(orden);
}

/**
 * Aliados que han escrito en la Alianza (repaso 18, fallo 21): autores de las líneas del /clan chat que no son del clan,
 * los conectados y el más reciente primero, con su clan si la línea lo trae. Sin lista de miembros solo cuentan los
 * que traen clan.
 */
export function aliadosDe(clan, jc) {
  if (!jc || !jc.canal) return [];
  const delClan = new Set([...(clan.miembros || []).map((m) => m.nick.toLowerCase()), ...clan.presencia.keys(), String(clan.yo || '').toLowerCase()]);
  const vistos = new Map();
  for (const msg of jc.canal('alianza').hilo.mensajes) {
    if (msg.propio || !msg.autor) continue;
    const k = msg.autor.toLowerCase();
    if (delClan.has(k) || (!clan.miembros && !msg.clan)) continue;
    const ant = vistos.get(k);
    if (!ant || msg.ts > ant.ts) vistos.set(k, { nick: msg.autor, clan: msg.clan || (ant && ant.clan) || null, ts: msg.ts });
  }
  const enServidor = new Set((jc.jugadores || []).map((n) => n.toLowerCase()));
  return [...vistos.values()].map((a) => ({ ...a, estado: enServidor.has(a.nick.toLowerCase()) ? 'juego' : null }))
    .sort((a, b) => (a.estado ? 0 : 1) - (b.estado ? 0 : 1) || b.ts - a.ts).slice(0, 40);
}

function orden(a, b) {
  const pa = a.estado === 'juego' ? 0 : a.estado === 'app' ? 1 : 2;
  const pb = b.estado === 'juego' ? 0 : b.estado === 'app' ? 1 : 2;
  return pa - pb || (b.visto || 0) - (a.visto || 0) || a.nick.localeCompare(b.nick);
}

function punto(estado) {
  return estado ? el('span', { class: 'presencia', 'data-estado': PUNTO[estado], role: 'img', 'aria-label': ESTADO[estado] }) : null;
}

function subtexto(m) {
  if (m.estado) return ESTADO[m.estado];
  return m.visto ? vistoExacto(Number(m.visto)) : 'Desconectado';
}

/**
 * Pedir TP en dos pasos (un clic arma «¿Seguro?» 4 s; el segundo lo manda). Sirve para cualquier botón.
 * rotulo: si el botón tiene texto (.btn__texto), se cambia; si es de icono, cambia su aria-label.
 */
export function tpEnDosPasos(b, nick, jc, { alHecho } = {}) {
  let armado = null;
  const texto = b.querySelector('.btn__texto');
  const etiqueta = b.getAttribute('aria-label');
  const desarmar = () => {
    armado = null;
    b.classList.remove('es-armado');
    if (texto) texto.textContent = 'Pedir TP';
    if (etiqueta) b.setAttribute('aria-label', etiqueta);
  };
  b.addEventListener('click', (e) => {
    e.stopPropagation();
    if (!armado) {
      b.classList.add('es-armado');
      if (texto) texto.textContent = '¿Seguro? Pedir TP';
      b.setAttribute('aria-label', `Confirmar: pedir TP a ${nick}`);
      armado = setTimeout(desarmar, 4000);
      return;
    }
    clearTimeout(armado);
    desarmar();
    cargando(b, true);
    jc.tpPedir(nick)
      .then(() => { toast({ tipo: 'ok', texto: `Petición de TP enviada a ${nick}.`, clave: 'tp-respuesta' }); if (alHecho) alHecho(); })
      .catch((err) => siCancelado(err) || toast({ tipo: 'error', texto: err && err.codigo === 'limite' ? 'Espera unos segundos antes de pedir otro TP.' : err && err.codigo === 'sin_mundo' ? 'No estás en el servidor.' : 'No se ha podido pedir el TP.' }))
      .finally(() => cargando(b, false));
  });
  return b;
}

/**
 * crearRail({ clan, jc, alElegir(nick), alSusurrar(nick), conAliados }) -> { nodo, pintar(), desmontar() }
 * conAliados (pestaña Alianza): debajo del clan, «Aliados en la Alianza» con quien ha escrito ahí.
 */
export function crearRail({ clan, jc, alElegir, alSusurrar, conAliados = false }) {
  const filtro = el('input', { class: 'campo__entrada', type: 'search', placeholder: 'Buscar miembro…', autocomplete: 'off', 'aria-label': 'Buscar miembro' });
  const cuenta = el('span', { class: 'chat-rail__cuenta t-1 cifra' });
  const idLista = `chat-rail-${Math.random().toString(36).slice(2, 8)}`;
  const lista = el('div', { class: 'chat-rail__lista', role: 'list', 'aria-label': 'Miembros', id: idLista });
  // 29-nov-2026: dos pestañas, «Clan» y «Amigos» (gente de fuera del clan), cada una con su lista y su contador
  let vista = 'clan';
  try { if (localStorage.getItem('lobos.chat.rail.vista') === 'amigos') vista = 'amigos'; } catch { /* sin almacenamiento */ }
  const pestClan = el('button', { class: 'chat-rail__pest', type: 'button', role: 'tab', 'aria-controls': idLista });
  const pestAmigos = el('button', { class: 'chat-rail__pest', type: 'button', role: 'tab', 'aria-controls': idLista });
  const anadir = boton({ variante: 'icono', icono: 'miembros', etiqueta: 'Añadir amigo (fuera del clan)', clase: 'chat-rail__amigo',
    alPulsar: () => amigos.abrirAnadir({ jc, yo: clan.yo, esDelClan: (n) => listaMiembros(clan, jc).some((m) => m.nick.toLowerCase() === n.toLowerCase()) }) });
  const ponerVista = (v) => {
    vista = v;
    try { localStorage.setItem('lobos.chat.rail.vista', v); } catch { /* sin almacenamiento */ }
    filtro.placeholder = v === 'amigos' ? 'Buscar amigo…' : 'Buscar miembro…';
    filtro.setAttribute('aria-label', filtro.placeholder);
    pintar();
  };
  pestClan.addEventListener('click', () => ponerVista('clan'));
  pestAmigos.addEventListener('click', () => ponerVista('amigos'));
  // pestañas con flechas (izquierda/derecha), como cualquier tablist
  for (const [b, otra, v] of [[pestClan, pestAmigos, 'amigos'], [pestAmigos, pestClan, 'clan']]) {
    b.addEventListener('keydown', (e) => {
      if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return;
      e.preventDefault();
      ponerVista(v);
      otra.focus();
    });
  }
  const nodo = el('aside', { class: 'chat-rail', 'aria-label': 'Miembros y amigos' },
    el('header', { class: 'chat-rail__cab' }, el('div', { class: 'chat-rail__pests', role: 'tablist', 'aria-label': 'Lista' }, pestClan, pestAmigos), anadir),
    el('label', { class: 'campo campo--buscar chat-rail__buscar' }, ico('buscar', 16), filtro),
    lista);

  function fila(m) {
    const yo = String(clan.yo || '').toLowerCase() === m.nick.toLowerCase();
    const puede = !yo && m.estado === 'juego' && jc && jc.disponible === 'si';
    const principal = el('button', { class: 'chat-miembro__abrir', type: 'button', 'data-nick': m.nick, 'aria-label': `${m.nick}, ${subtexto(m)}. Abrir tarjeta` },
      cara(m.nick, { talla: 32 }), punto(m.estado),
      el('span', { class: 'chat-miembro__texto' },
        el('span', { class: 'chat-miembro__nick elipsis', text: yo ? `${m.nick} (tú)` : m.nick }),
        el('span', { class: 'chat-miembro__sub t-1 elipsis', text: subtexto(m) })));
    let acciones = null;
    if (puede) {
      const msg = boton({ variante: 'icono', icono: 'chat', etiqueta: `Mensaje privado a ${m.nick}`, clase: 'chat-miembro__accion' });
      msg.addEventListener('click', (e) => { e.stopPropagation(); alSusurrar(m.nick); });
      const tp = boton({ variante: 'icono', icono: 'adelante', etiqueta: `Pedir TP a ${m.nick}`, clase: 'chat-miembro__accion chat-miembro__tp' });
      tp.replaceChildren(ico('tp', 20, { hoja: 'chat' }));
      acciones = el('span', { class: 'chat-miembro__acciones' }, msg, jc.puede('pedir') ? tpEnDosPasos(tp, m.nick, jc) : null);
    }
    return el('div', { class: ['chat-miembro', !m.estado && 'chat-miembro--fuera'], role: 'listitem', 'data-nick': m.nick }, principal, acciones);
  }

  function filaAliado(a) {
    const sub = [a.clan ? `Clan ${a.clan}` : 'Aliado', a.estado ? 'En DiosesMon' : `escribió ${haceCuanto(a.ts)}`].join(' · ');
    const principal = el('button', { class: 'chat-miembro__abrir', type: 'button', 'data-nick': a.nick, 'aria-label': `${a.nick}, ${sub}. Abrir tarjeta` },
      cara(a.nick, { talla: 32 }), punto(a.estado),
      el('span', { class: 'chat-miembro__texto' },
        el('span', { class: 'chat-miembro__nick elipsis', text: a.nick }),
        el('span', { class: 'chat-miembro__sub t-1 elipsis', text: sub })));
    let acciones = null;
    if (a.estado && jc && jc.disponible === 'si') {
      const msg = boton({ variante: 'icono', icono: 'chat', etiqueta: `Mensaje privado a ${a.nick}`, clase: 'chat-miembro__accion' });
      msg.addEventListener('click', (e) => { e.stopPropagation(); alSusurrar(a.nick); });
      acciones = el('span', { class: 'chat-miembro__acciones' }, msg);
    }
    return el('div', { class: ['chat-miembro', 'chat-miembro--aliado', !a.estado && 'chat-miembro--fuera'], role: 'listitem', 'data-nick': a.nick }, principal, acciones);
  }

  // Amigos (29-nov-2026): gente de fuera del clan, arriba del todo; con los dos en DiosesMon, privado y TP
  function filaAmigo(a) {
    const en = jc ? jc.enServidor(a.nick) : null;
    const sub = en ? 'En DiosesMon' : en === false ? 'No está en DiosesMon' : 'Amigo';
    const principal = el('button', { class: 'chat-miembro__abrir', type: 'button', 'data-nick': a.nick, 'aria-label': `${a.nick}, ${sub}. Abrir tarjeta` },
      cara(a.nick, { talla: 32 }), punto(en ? 'juego' : null),
      el('span', { class: 'chat-miembro__texto' },
        el('span', { class: 'chat-miembro__nick elipsis', text: a.nick }),
        el('span', { class: 'chat-miembro__sub t-1 elipsis', text: sub })));
    let acciones = null;
    if (en && jc && jc.disponible === 'si') {
      const msg = boton({ variante: 'icono', icono: 'chat', etiqueta: `Mensaje privado a ${a.nick}`, clase: 'chat-miembro__accion' });
      msg.addEventListener('click', (e) => { e.stopPropagation(); alSusurrar(a.nick); });
      const tp = boton({ variante: 'icono', icono: 'adelante', etiqueta: `Pedir TP a ${a.nick}`, clase: 'chat-miembro__accion chat-miembro__tp' });
      tp.replaceChildren(ico('tp', 20, { hoja: 'chat' }));
      acciones = el('span', { class: 'chat-miembro__acciones' }, msg, jc.puede('pedir') ? tpEnDosPasos(tp, a.nick, jc) : null);
    }
    return el('div', { class: ['chat-miembro', 'chat-miembro--amigo', !en && 'chat-miembro--fuera'], role: 'listitem', 'data-nick': a.nick }, principal, acciones);
  }

  function pintarAmigos(q) {
    const ls = amigos.lista().filter((a) => !q || a.nick.toLowerCase().includes(q))
      .map((a) => ({ ...a, en: jc ? jc.enServidor(a.nick) : null }))
      .sort((x, y) => (y.en ? 1 : 0) - (x.en ? 1 : 0) || x.nick.localeCompare(y.nick));
    if (!ls.length) return;
    const dentro = ls.filter((a) => a.en).length;
    // fuera del juego no se sabe quién está: nada de «En DiosesMon: 0 de 3»
    const sabe = ls.some((a) => a.en !== null);
    lista.append(el('p', { class: 'chat-rail__grupo t-1', role: 'presentation', text: sabe ? `En DiosesMon: ${dentro} de ${ls.length}` : `Tus amigos (${ls.length})` }));
    for (const a of ls) lista.append(filaAmigo(a));
  }

  function pintar() {
    const q = filtro.value.trim().toLowerCase();
    const todos = listaMiembros(clan, jc);
    const conectados = todos.filter((m) => m.estado).length;
    cuenta.textContent = clan.miembros ? `${conectados}/${todos.length}` : clan.v2 ? String(conectados) : "";
    const ver = todos.filter((m) => !q || m.nick.toLowerCase().includes(q));
    const aliados = conAliados ? aliadosDe(clan, jc).filter((a) => !q || a.nick.toLowerCase().includes(q)) : [];
    const foco = document.activeElement && lista.contains(document.activeElement) ? document.activeElement.getAttribute('aria-label') : null;
    const volverFoco = () => { if (foco) { const b = [...lista.querySelectorAll('button')].find((x) => x.getAttribute('aria-label') === foco); if (b) b.focus(); } };
    vaciar(lista);
    lista.setAttribute('aria-label', vista === 'amigos' ? 'Amigos' : 'Miembros');
    const nAmigos = amigos.lista().length;
    const dentroAmigos = amigos.lista().filter((a) => jc && jc.enServidor(a.nick)).length;
    pestClan.replaceChildren(el('span', { text: 'Clan' }), cuenta);
    const sabeAmigos = !!jc && jc.enServidor('') !== null;
    pestAmigos.replaceChildren(el('span', { text: 'Amigos' }), el('span', { class: 'chat-rail__cuenta t-1 cifra', text: nAmigos ? (sabeAmigos ? `${dentroAmigos}/${nAmigos}` : String(nAmigos)) : '' }));
    pestClan.setAttribute('aria-selected', String(vista === 'clan'));
    pestAmigos.setAttribute('aria-selected', String(vista === 'amigos'));
    pestClan.tabIndex = vista === 'clan' ? 0 : -1;
    pestAmigos.tabIndex = vista === 'amigos' ? 0 : -1;
    if (vista === 'amigos') {
      pintarAmigos(q);
      if (!lista.children.length) {
        lista.append(el('div', { class: 'chat-rail__vacio t-1' },
          el('p', { text: q ? 'Ningún amigo con ese nombre.' : 'Gente de fuera del clan para tenerla a mano: ves si está en DiosesMon y le escribes o pides TP.' }),
          q ? null : boton({ variante: 'secundario', icono: 'miembros', rotulo: 'Añadir amigo', alPulsar: () => anadir.click() })));
      }
      volverFoco();
      return;
    }
    if (!ver.length && !aliados.length) {
      let texto = 'La lista llega al conectar con el clan.';
      if (q) texto = 'Nadie con ese nombre.';
      else if (clan.estado === 'dentro') texto = clan.v2 ? 'Nadie conectado ahora.' : 'Pronto: la lista de miembros llega con la próxima actualización del servidor del clan.';
      lista.append(el('p', { class: 'chat-rail__vacio t-1', text: texto }));
      return;
    }
    // en la Alianza, los aliados van entre los conectados del clan y los desconectados (a la vista sin bajar)
    let puestos = !aliados.length;
    const ponerAliados = () => {
      puestos = true;
      lista.append(el('p', { class: 'chat-rail__grupo t-1', role: 'presentation', text: 'Aliados en la Alianza' }));
      for (const a of aliados) lista.append(filaAliado(a));
    };
    let grupo = null;
    for (const m of ver) {
      const g = m.estado ? 'conectados' : 'fuera';
      if (g !== grupo) {
        if (g === 'fuera' && !puestos) ponerAliados();
        grupo = g;
        lista.append(el('p', { class: 'chat-rail__grupo t-1', role: 'presentation', text: g === 'conectados' ? 'Conectados' : 'Desconectados' }));
      }
      lista.append(fila(m));
    }
    if (!puestos) ponerAliados();
    volverFoco();
  }

  lista.addEventListener('click', (e) => {
    const b = e.target.closest('.chat-miembro__abrir');
    if (b) alElegir(b.dataset.nick, b);
  });
  // flechas arriba/abajo entre miembros (además de Tab)
  lista.addEventListener('keydown', (e) => {
    if (e.key !== 'ArrowDown' && e.key !== 'ArrowUp') return;
    const todos = [...lista.querySelectorAll('.chat-miembro__abrir')];
    const i = todos.indexOf(document.activeElement.closest('.chat-miembro') && document.activeElement.closest('.chat-miembro').querySelector('.chat-miembro__abrir'));
    const sig = todos[Math.max(0, Math.min(todos.length - 1, i + (e.key === 'ArrowDown' ? 1 : -1)))];
    if (sig) { e.preventDefault(); sig.focus(); }
  });
  filtro.addEventListener('input', pintar);
  const quitar = clan.on((ev) => {
    if (ev.tipo === 'dentro') amigos.cargar();
    if (ev.tipo === 'presencia' || ev.tipo === 'dentro' || ev.tipo === 'estado') pintar();
  });
  const quitarAmigos = amigos.on(() => pintar());
  const quitarVigia = amigos.vigilar(jc);
  if (clan.estado === 'dentro') amigos.cargar();
  const quitarJc = jc ? jc.on((ev) => { if (ev.tipo === 'jugadores' || ev.tipo === 'estado' || (conAliados && ev.tipo === 'chat')) pintar(); }) : () => {};
  pintar();
  return { nodo, pintar, desmontar() { quitar(); quitarJc(); quitarAmigos(); quitarVigia(); } };
}

/**
 * Tarjeta de miembro (o de cualquier jugador del servidor). jc: juegoChat. irA(ruta): navega. Sin equipo ni PC.
 */
export function abrirTarjeta(nick, { clan, jc, irA }) {
  const m = listaMiembros(clan, jc).find((x) => x.nick.toLowerCase() === nick.toLowerCase())
    || { nick, estado: jc && jc.enServidor(nick) ? 'juego' : null, visto: null, rango: null, desde: null, ajeno: true };
  const aliado = m.ajeno ? aliadosDe(clan, jc).find((a) => a.nick.toLowerCase() === nick.toLowerCase()) : null;
  const propio = nick.toLowerCase() === String(clan.yo).toLowerCase();
  // rango: el del worker si lo sabe; si no, el que tu juego ha leído en sus líneas del chat del clan
  const rango = rotuloRango(m.rango) || rotuloRango(jc && jc.rangoDe ? jc.rangoDe(m.nick) : null);
  const desde = m.desde && !Number.isNaN(Date.parse(m.desde))
    ? `Lobo desde ${new Date(m.desde).toLocaleDateString('es-ES', { month: 'short', year: 'numeric' })}` : '';
  const yoEnJuego = !!jc && jc.disponible === 'si';
  // sin lista del servidor (jar viejo) y sin presencia del worker no se sabe: se deja intentar (el servidor contesta)
  const enServidor = m.estado === 'juego' || (jc && jc.enServidor(nick) === null && m.ajeno);
  const juntos = yoEnJuego && enServidor && !propio;
  const puedeTp = juntos && jc.puede('pedir');
  // fuera del juego (él o tú), a un miembro se le deja una nota que lee al abrir la app (fallo 23)
  const nota = !propio && !juntos && !m.ajeno && puedeDejarNota(clan);
  let cerrar = () => {};
  const susurrar = nota
    ? boton({ variante: 'primario', icono: 'chat', rotulo: 'Dejar mensaje', alPulsar: () => { cerrar(); abrirDejarNota(m.nick, clan); } })
    : boton({ variante: 'primario', icono: 'chat', rotulo: 'Mensaje privado', deshabilitado: !juntos,
      alPulsar: () => { cerrar(); irA(`#/chat/susurros/${m.nick.toLowerCase()}`); } });
  const tp = boton({ variante: 'secundario', rotulo: 'Pedir TP', deshabilitado: !puedeTp });
  tp.prepend(ico('tp', 16, { hoja: 'chat' }));
  if (puedeTp) tpEnDosPasos(tp, m.nick, jc, { alHecho: () => cerrar() });
  const contenido = el('div', { class: 'chat-tarjeta' },
    el('div', { class: 'chat-tarjeta__cab' },
      cara(m.nick, { talla: 64, presencia: m.estado === 'juego' ? 'linea' : undefined }),
      el('div', { class: 'chat-tarjeta__texto' },
        el('p', { class: 'chat-tarjeta__nick t-4 elipsis', text: m.nick }),
        el('p', { class: 'chat-tarjeta__dato t-2' }, punto(m.estado), subtexto(m)),
        m.ajeno ? el('p', { class: 'chat-tarjeta__dato t-1', text: aliado ? (aliado.clan ? `Aliado · clan ${aliado.clan}` : 'Aliado: escribe en la Alianza.') : amigos.esAmigo(m.nick) ? 'Tu amigo · no es del clan.' : 'No es del clan.' })
          : (rango || desde) ? el('p', { class: 'chat-tarjeta__dato t-1', text: [rango, desde].filter(Boolean).join(' · ') }) : null)),
    propio ? null : el('div', { class: 'chat-tarjeta__acciones' }, susurrar, tp,
      m.ajeno ? amigos.botonTarjeta(m.nick, { alHecho: () => cerrar() })
        : boton({ variante: 'fantasma', icono: 'perfil', rotulo: 'Ver perfil', alPulsar: () => { cerrar(); irA(`#/perfil/de/${m.nick.toLowerCase()}`); } })),
    !propio && !juntos ? el('p', { class: 'chat-tarjeta__nota t-2', text: nota
      ? (yoEnJuego ? `${m.nick} no está en DiosesMon: déjale un mensaje y lo leerá al abrir la app. El TP, solo entre conectados.`
        : 'Déjale un mensaje y lo leerá al abrir la app. Mensaje privado al momento y TP, solo con los dos dentro de DiosesMon.')
      : yoEnJuego ? `${m.nick} no está en DiosesMon ahora: mensajes privados y TP solo entre conectados.` : 'Mensaje privado y Pedir TP solo funcionan con los dos dentro de DiosesMon.' }) : null,
    propio ? boton({ variante: 'secundario', icono: 'perfil', rotulo: 'Ver mi perfil', alPulsar: () => { cerrar(); irA('#/perfil'); } }) : null);
  cerrar = dialogo({ titulo: propio ? 'Tú' : aliado ? 'Aliado' : m.ajeno ? 'Jugador' : 'Miembro del clan', contenido, variante: 'ficha', cancelar: 'Cerrar' });
  return cerrar;
}
