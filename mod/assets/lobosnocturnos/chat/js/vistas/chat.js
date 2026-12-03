// Chat único (bloque 7, parte 06 apartado 4; arreglos 16-fallos-juego.md). Contrato de toda vista: montar(raiz, ruta, ctx)
// y desmontar().
//   #/chat/clan                 «Clan (app)»: chat privado del clan, por el WebSocket del worker (respuestas, reacciones…)
//   #/chat/alianza              «Alianza»: el /clan chat del servidor (lo leen el clan y sus aliados), por el puente
//   #/chat/susurros[/<nick>]    «Privados»: los /msg del servidor, una conversación por jugador, por el puente
// La bandeja de TP sale sobre la lista en cualquier canal; el rail de miembros, a la derecha (plegable), con los botones
// Mensaje privado y Pedir TP en cada conectado. Cada mensaje tiene Responder, Mensaje privado, Pedir TP y un menú (clic
// derecho, «…» o Shift+F10). Atajos del chat: Alt+H los enseña. Los avisos (toasts y op «aviso» al mod) viven en
// js/chat/avisos-juego.js, que la carcasa instala una vez para toda la app.
// Fuera del juego cada canal del servidor dice qué le falta. Datos de ejemplo en localhost (js/juego-falso.js).

import { el, ico, vaciar } from '../ui/dom.js';
import { boton } from '../ui/boton.js';
import { dialogo } from '../ui/dialogo.js';
import { toast, siCancelado } from '../ui/toast.js';
import { cara } from '../ui/jugador.js';
import { etiq } from '../ui/chip.js';
import { pintar as pintarEstado } from '../estado.js';
import * as capas from '../capas.js';
import * as router from '../router.js';
import * as teclas from '../teclas.js';
import { abrirMenu } from '../ui/menu.js';
import { FALSO } from '../chat/conexion.js';
import { instalar as instalarAvisos } from '../chat/avisos-juego.js';
import { crearLista } from '../chat/lista.js';
import { crearCompositor } from '../chat/compositor.js';
import { crearAdjuntos } from '../chat/adjuntos.js';
import { crearBandejaTp } from '../chat/tp.js';
import { crearBandejaReglas } from '../reglas/vista.js';
import { crearRail, abrirTarjeta, listaMiembros, tpEnDosPasos } from '../chat/miembros.js';
import { abrirVisor } from '../chat/visor.js';
import { crearBandejaNotas, abrirDejarNota, puedeDejarNota } from '../chat/notas.js';
import { salaDeEspera } from '../chat/espera.js';
import * as emojis from '../chat/emojis.js';
import { haceCuanto, hora } from '../chat/texto.js';

const QUIEN = {
  clan: 'Chat privado del clan, en la app. Los aliados no lo ven.',
  alianza: 'El /clan chat del servidor: lo leen el clan y los clanes aliados.',
  susurros: (nick) => (nick ? `Mensajes privados con ${nick} (/msg del servidor).` : 'Mensajes privados del servidor (/msg), una conversación por jugador.'),
};
const VACIO = {
  clan: { titulo: 'Aún no hay mensajes', texto: 'Saluda a la manada: lo que escribas aquí solo lo lee el clan.' },
  alianza: { titulo: 'Nada en la Alianza todavía', texto: 'Cuando alguien escriba en el /clan chat del servidor, aparecerá aquí.' },
  susurros: { titulo: 'Conversación sin mensajes', texto: 'Escribe abajo para empezar.' },
};
const ATAJOS = [
  ['Ctrl + 1 / 2 / 3', 'Clan (app) · Alianza · Privados'],
  ['Ctrl + L', 'Escribir (ir al cuadro de texto)'],
  ['Alt + R', 'Responder al último mensaje privado'],
  ['Alt + A', 'Aceptar lo pendiente (TP, raid…): «Sí»'],
  ['Alt + X', 'Rechazar o ignorar lo pendiente: «No»'],
  ['Alt + M', 'Abrir o cerrar la lista de miembros'],
  ['↑ desde la lista', 'Ir al último mensaje; ↑ ↓ Inicio Fin para moverse'],
  ['R · M · T · C', 'En un mensaje: responder, mensaje privado, pedir TP, copiar'],
  ['Intro · Shift + F10', 'En un mensaje: sus botones · su menú'],
  ['Alt + H', 'Ver estos atajos'],
  ['Esc', 'Cerrar menú o diálogo; en un mensaje, volver a la lista'],
];
const CLAVE_RAIL = 'lobos.chat.rail';
// por qué te ha echado el worker (worker.js, echar/echarDelChat): sus códigos, dichos en claro
const MOTIVO_FUERA = {
  bloqueado: 'Un admin te ha bloqueado en el chat del clan.',
  borrado: 'Tu cuenta del chat del clan se ha borrado. Habla con un admin.',
  'no miembro': 'Aún no eres miembro del clan. Cuando un admin te acepte, el chat se abrirá aquí.',
  'sin alta': 'Aún no estás dado de alta en el chat del clan. Habla con un admin.',
  'fuera del chat del clan': 'Ya no estás en el chat del clan. Habla con un admin.',
  datos: 'No se ha podido comprobar tu sesión: vuelve a abrir la app desde el juego (tecla Z).',
  firma: 'No se ha podido comprobar tu sesión: vuelve a abrir la app desde el juego (tecla Z).',
  permiso: 'No se ha podido comprobar tu sesión: vuelve a abrir la app desde el juego (tecla Z).',
};

let mont = null; // lo montado ahora: { canal, con, limpiezas }

/** Chat sellado (riesgo 7): el «Para: …» del compositor, escrito por el código. En la web remota, nada (como antes). */
export function paraDe(canal, con) {
  if (globalThis.LOBOS_SELLADO !== true) return null;
  if (canal === 'clan') return { canal, texto: 'Clan' };
  if (canal === 'alianza') return { canal, texto: 'Alianza' };
  return { canal: 'susurros', texto: `${con} (privado)` };
}

function railAbierto() {
  try {
    const v = localStorage.getItem(CLAVE_RAIL);
    if (v === 'si' || v === 'no') return v === 'si';
  } catch { /* sin almacenamiento */ }
  return matchMedia('(min-width: 1180px)').matches;
}

export function montar(vista, ruta, ctx) {
  const yo = ctx.sesion.nick;
  const { clanF, jc, rw } = instalarAvisos({ juego: ctx.juego, sesion: ctx.sesion });
  emojis.cargar();
  jc.cargarJugadores();
  const canal = ruta.pestana || 'clan';
  const tramos = ruta.camino.split('/');
  const conRuta = canal === 'susurros' && tramos[3] ? tramos[3] : null;
  const limpiezas = [];
  const alDesmontar = (fn) => limpiezas.push(fn);
  mont = { canal, con: conRuta, limpiezas };

  // ---------- esqueleto de la pantalla ----------
  const pestNodo = el('nav', { class: 'pest chat__pest', 'aria-label': 'Canales del chat' });
  const btnRail = boton({ variante: 'icono', icono: 'miembros', etiqueta: 'Miembros', pulsado: railAbierto(), clase: 'chat__btn-rail' });
  btnRail.setAttribute('aria-keyshortcuts', 'Alt+M');
  const btnAtajos = boton({ variante: 'fantasma', rotulo: 'Atajos', clase: 'chat__btn-atajos', alPulsar: () => verAtajos() });
  btnAtajos.setAttribute('aria-keyshortcuts', 'Alt+H');
  const quien = el('p', { class: 'chat__quien t-2' });
  const cab = el('header', { class: 'chat__cab' },
    el('div', { class: 'chat__fila' },
      canal === 'susurros' && conRuta ? el('a', { class: 'chat__volver-convs t-2', href: '#/chat/susurros' }, ico('atras', 16), 'Conversaciones') : null,
      FALSO ? etiq('Datos de ejemplo', 'ejemplo') : null,
      pestNodo,
      el('div', { class: 'chat__lado' }, btnAtajos, btnRail)),
    quien);
  const convs = el('aside', { class: 'chat__convs', 'aria-label': 'Conversaciones privadas' });
  const conCab = el('div', { class: 'chat__con', hidden: true });
  const principal = el('div', { class: 'chat__principal' });
  const tpBandeja = crearBandejaTp(jc, { apagada: () => rw.activo });
  alDesmontar(tpBandeja.desmontar);
  // jar 6.0.4: TP, raids y lo que traiga el documento de reglas, en una sola bandeja genérica
  const reglasBandeja = crearBandejaReglas(rw);
  alDesmontar(reglasBandeja.desmontar);
  // notas que te han dejado los del clan mientras no estabas (repaso 18, fallo 23)
  const notasBandeja = crearBandejaNotas(clanF, { alVerTarjeta: (nick) => tarjeta(nick) });
  alDesmontar(notasBandeja.desmontar);
  const compHueco = el('div', { class: 'chat__comp' });
  // las bandejas (TP, raids, notas) juntas: en el móvil no se comen la conversación (alto máximo y scroll propio)
  const bandejas = el('div', { class: 'chat__bandejas' }, tpBandeja.nodo, reglasBandeja.nodo, notasBandeja.nodo);
  const centro = el('section', { class: 'chat__centro', 'aria-label': 'Mensajes' }, bandejas, conCab, principal, compHueco);
  const rail = crearRail({ clan: clanF, jc, alElegir: (nick, b) => tarjeta(nick, b), alSusurrar: (nick) => irASusurro(nick), conAliados: canal === 'alianza' });
  alDesmontar(rail.desmontar);
  const cuerpo = el('div', { class: 'chat__cuerpo' }, canal === 'susurros' ? convs : null, centro, rail.nodo);
  const raiz = el('div', { class: 'chat', 'data-canal': canal, 'data-con': conRuta ? 'si' : 'no', 'data-rail': railAbierto() ? 'abierto' : 'cerrado' }, cab, cuerpo);
  vista.append(raiz);

  const ponerRail = (abierto) => {
    raiz.setAttribute('data-rail', abierto ? 'abierto' : 'cerrado');
    btnRail.setAttribute('aria-pressed', String(abierto));
    if (abierto && clanF.estado === 'dentro' && !clanF.miembros) clanF.pedirMiembros();
  };
  const alternarRail = () => {
    const abierto = raiz.getAttribute('data-rail') !== 'abierto';
    ponerRail(abierto);
    try { localStorage.setItem(CLAVE_RAIL, abierto ? 'si' : 'no'); } catch { /* sin almacenamiento */ }
    // 1-dic-2026: el rail ya no tapa el chat, así que abrirlo no le quita el foco al que escribe
  };
  btnRail.addEventListener('click', alternarRail);
  // Pestañitas (29-nov-2026): una pegada al borde del panel para cerrarlo y otra en el borde del chat para abrirlo;
  // con el panel encima del chat (pantallas estrechas), velo detrás que lo cierra al pulsar y Esc.
  const lenguetaCerrar = el('button', { class: 'lengueta chat__lengueta', type: 'button', 'aria-label': 'Cerrar el panel de miembros', title: 'Cerrar (Alt+M)' }, ico('adelante', 16));
  const lenguetaAbrir = el('button', { class: 'lengueta chat__lengueta-abrir', type: 'button', 'aria-label': 'Abrir el panel de miembros', title: 'Miembros y amigos (Alt+M)' },
    ico('atras', 16), el('span', { class: 'lengueta__texto', text: 'Miembros' }));
  const velo = el('div', { class: 'chat__velo', 'aria-hidden': 'true' });
  for (const b of [lenguetaCerrar, lenguetaAbrir]) b.addEventListener('click', alternarRail);
  velo.addEventListener('click', () => { if (raiz.getAttribute('data-rail') === 'abierto') alternarRail(); });
  rail.nodo.append(lenguetaCerrar);
  cuerpo.append(lenguetaAbrir, velo);
  const escRail = (e) => {
    if (e.key !== 'Escape' || e.defaultPrevented || raiz.getAttribute('data-rail') !== 'abierto') return;
    if (!matchMedia('(max-width: 1179px)').matches || document.querySelector('[role="dialog"]')) return;
    e.preventDefault();
    alternarRail();
    btnRail.focus();
  };
  document.addEventListener('keydown', escRail);
  alDesmontar(() => document.removeEventListener('keydown', escRail));
  const anchoRail = matchMedia('(min-width: 1180px)');
  const alAncho = () => ponerRail(railAbierto());
  anchoRail.addEventListener('change', alAncho);
  alDesmontar(() => anchoRail.removeEventListener('change', alAncho));
  ponerRail(railAbierto());
  if (clanF.estado === 'dentro' && !clanF.miembros) clanF.pedirMiembros();

  // ---------- pestañas con contadores ----------
  function pintarPestanas() {
    const n = { clan: clanF.noLeidos(), alianza: jc.contadores.alianza, susurros: jc.contadores.susurros };
    // se repinta con cada mensaje: si el foco estaba en una pestaña, vuelve a ella
    const enfocada = pestNodo.contains(document.activeElement) ? document.activeElement.getAttribute('href') : null;
    vaciar(pestNodo);
    ruta.destino.pestanas.forEach((p, i) => {
      const cuantos = n[p.id] || 0;
      pestNodo.append(el('a', {
        class: 'pest__op', href: p.ruta, 'aria-current': p.id === canal ? 'page' : null, 'aria-keyshortcuts': `Control+${i + 1}`,
        'aria-label': cuantos ? `${p.rotulo}, ${cuantos} sin leer` : p.rotulo,
      }, p.rotulo,
      cuantos ? el('span', { class: 'contador', text: cuantos > 99 ? '99+' : cuantos, 'aria-hidden': 'true' }) : null));
    });
    if (enfocada) { const a = [...pestNodo.children].find((x) => x.getAttribute('href') === enfocada); if (a) a.focus(); }
  }
  pintarPestanas();
  alDesmontar(clanF.on((ev) => {
    if (ev.tipo === 'noleidos' || ev.tipo === 'dentro' || ev.tipo === 'mensaje') pintarPestanas();
    if (ev.tipo === 'dentro' && !clanF.miembros) clanF.pedirMiembros(); // una vez por conexión (W9)
  }));
  alDesmontar(jc.on((ev) => { if (ev.tipo === 'noleidos' || ev.tipo === 'chat' || ev.tipo === 'estado') pintarPestanas(); }));

  // Con la app cerrada (el navegador sigue vivo) no se marca nada leído; al volver a la vista, sí.
  const aLaVista = () => ctx.juego.visible !== false;
  alDesmontar(ctx.juego.on('visible', (d) => { if (d && d.visible && lista && lista.leer) lista.leer(); }));

  // ---------- acciones con jugadores ----------
  let lista = null;
  let comp = null;
  let fuente = null;

  function irASusurro(nick) {
    if (jc.disponible === 'si') jc.abrirConversacion(nick).catch(() => {});
    router.ir(`#/chat/susurros/${nick.toLowerCase()}`);
  }

  function tarjeta(nick) {
    abrirTarjeta(nick, { clan: clanF, jc, irA: (r) => router.ir(r) });
  }

  /** ¿Está ese jugador en DiosesMon? true / false / null (no se sabe: jar sin lista de conectados). */
  function conectado(nick) {
    const p = clanF.presencia.get(String(nick).toLowerCase());
    if (p && p.estado === 'juego') return true;
    return jc.enServidor(nick);
  }

  /** Mensaje privado y Pedir TP con el autor de un mensaje. En Alianza y Privados el autor acaba de escribir. */
  function juegoDe(msg) {
    if (jc.disponible !== 'si' || msg.propio) return { susurrar: false, tp: false };
    const c = conectado(msg.autor);
    const vale = c === true || (c === null && canal !== 'clan');
    return { susurrar: vale, tp: vale && jc.puede('pedir') };
  }

  function pedirTp(nick) {
    dialogo({
      titulo: `¿Pedir TP a ${nick}?`, texto: `${nick} recibirá tu petición y tiene 30 s para aceptarla.`,
      primario: {
        rotulo: 'Pedir TP', alPulsar: () => jc.tpPedir(nick)
          .then(() => toast({ tipo: 'ok', texto: `Petición de TP enviada a ${nick}.`, clave: 'tp-respuesta' }))
          .catch((e) => siCancelado(e) || toast({ tipo: 'error', texto: e && e.codigo === 'limite' ? 'Espera unos segundos antes de pedir otro TP.' : 'No se ha podido pedir el TP.' })),
      },
    });
  }

  /** Reacciona; sin conexión con el clan no sale nada, y se dice (antes no pasaba nada al pulsar). */
  function reaccionar(id, emoji) {
    if (clanF.reaccionar(id, emoji) === false) toast({ tipo: 'error', texto: 'Sin conexión con el clan: la reacción no se ha enviado.', clave: 'chat-reac' });
  }

  function selectorReaccion(msg) {
    let cerrar = () => {};
    const rapidas = el('div', { class: 'emo-rapidas', role: 'group', 'aria-label': 'Reacciones rápidas' },
      emojis.RAPIDAS.map((id) => {
        const e = emojis.porId(id);
        return e ? el('button', { class: 'emo-sel__op', type: 'button', 'aria-label': id, 'data-id': id }, emojis.nodo(e, 28)) : null;
      }));
    const elegir = (id) => { reaccionar(msg.id, id); cerrar(); };
    rapidas.addEventListener('click', (e) => { const b = e.target.closest('[data-id]'); if (b) { emojis.usar(b.dataset.id); elegir(b.dataset.id); } });
    const sel = emojis.selector({ reaccion: true, alElegir: elegir });
    sel.prepend(rapidas);
    const fondo = el('div', { class: 'capas__fondo chat-capa-emo' }, el('div', { class: 'capa chat-capa-emo__caja' }, sel));
    fondo.addEventListener('mousedown', (e) => { if (e.target === fondo) cerrar(); });
    cerrar = capas.abrir({ nodo: fondo });
  }

  function abrirEnlace(url) {
    let dominio = url;
    try { dominio = new URL(url).hostname; } catch { /* se queda la dirección */ }
    dialogo({
      titulo: 'Vas a salir de la app', texto: `El enlace lleva a ${dominio}. Se abre en el navegador del sistema, no dentro del juego.`,
      primario: {
        rotulo: 'Abrir', alPulsar: () => {
          if (ctx.juego.enJuego) ctx.juego.enviar('abrir', { url });
          else window.open(url, '_blank', 'noopener,noreferrer');
        },
      },
    });
  }

  function copiar(texto) {
    const hecho = () => toast({ tipo: 'ok', texto: 'Texto copiado.' });
    const mal = () => toast({ tipo: 'error', texto: 'No se ha podido copiar.' });
    if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(texto).then(hecho, mal);
    else mal();
  }

  /** Menú del mensaje (clic derecho, «…» o Shift+F10): todo lo que se puede hacer con él y con su autor. */
  function menuMensaje(msg, junto, evento) {
    const j = juegoDe(msg);
    // lo mismo que enseña la burbuja: un mensaje enviándose o borrado no se responde, ni se reacciona, ni se copia
    const pendiente = msg.estado === 'enviando' || msg.estado === 'sin-confirmar';
    const vivo = !pendiente && !msg.borrado;
    const ops = [
      vivo && (!msg.propio || fuente.capacidades.responder) ? { accion: 'responder', icono: 'responder', hoja: 'chat', rotulo: canal === 'susurros' ? `Responder a ${msg.autor}` : 'Responder', tecla: 'R' } : null,
      vivo && fuente.capacidades.reaccionar ? { accion: 'reaccionar', icono: 'reaccionar', hoja: 'chat', rotulo: 'Reaccionar' } : null,
      j.susurrar && canal !== 'susurros' ? { accion: 'susurrar', icono: 'susurrar', hoja: 'chat', rotulo: `Mensaje privado a ${msg.autor}`, tecla: 'M' } : null,
      j.tp ? { accion: 'tp', icono: 'tp', hoja: 'chat', rotulo: `Pedir TP a ${msg.autor}`, tecla: 'T' } : null,
      { accion: 'nick', icono: 'perfil', rotulo: msg.propio ? 'Ver mi tarjeta' : `Ver tarjeta de ${msg.autor}` },
      msg.borrado ? null : { accion: 'copiar', icono: 'copiar', hoja: 'chat', rotulo: 'Copiar texto', tecla: 'C' },
    ].filter(Boolean);
    abrirMenu({ etiqueta: `Mensaje de ${msg.autor}`, ops, junto, evento, alElegir: (accion) => alAccion(accion, msg, junto) });
  }

  function alAccion(accion, msg, b, evento) {
    switch (accion) {
      case 'responder':
        if (!comp) break;
        if (fuente.capacidades.responder) comp.responder(msg);
        else if (canal === 'alianza') { comp.insertar(`@${msg.autor}`); comp.foco(); }
        else comp.foco();
        break;
      case 'reaccionar': selectorReaccion(msg); break;
      case 'reac': reaccionar(msg.id, b.dataset.emoji); break;
      case 'copiar': {
        if (msg.borrado) break;
        const t = String(msg.texto || '').replace(/\[\[media:[0-9a-f]{12}\]\]\s?/g, '').trim();
        if (t) copiar(t); else toast({ tipo: 'info', texto: 'Este mensaje no tiene texto que copiar.' });
        break;
      }
      case 'nick': tarjeta(msg.autor); break;
      case 'susurrar': irASusurro(msg.autor); break;
      case 'tp': pedirTp(msg.autor); break;
      case 'mas': menuMensaje(msg, b && b.closest ? (b.closest('.burbuja') || b) : b, evento && evento.type === 'contextmenu' ? evento : null); break;
      case 'cita':
        if (!lista || !lista.resaltar(b.dataset.cita)) toast({ tipo: 'info', texto: 'Ese mensaje ya no está en el historial.' });
        break;
      case 'medio': {
        const medios = fuente.hilo.mensajes.filter((m) => m.medio && !m.borrado).map((m) => ({ ...m.medio, autor: m.autor }));
        const i = medios.findIndex((m) => m.id === b.dataset.medio);
        if (i >= 0) abrirVisor(medios, i);
        else if (msg.medio) abrirVisor([{ ...msg.medio, autor: msg.autor }], 0);
        break;
      }
      case 'enlace': abrirEnlace(b.dataset.url); break;
      case 'reintentar': if (fuente.reintentar) fuente.reintentar(msg.id); break;
      default: break;
    }
  }

  // ---------- atajos del chat ----------
  function verAtajos() {
    dialogo({
      titulo: 'Atajos del chat', variante: 'ficha', cancelar: 'Cerrar',
      contenido: el('dl', { class: 'chat-atajos' }, ATAJOS.map(([k, v]) => [el('dt', {}, el('kbd', { text: k })), el('dd', { class: 't-2', text: v })]).flat()),
    });
  }
  const rutas = ruta.destino.pestanas.map((p) => p.ruta);
  const ponerAtajo = (comb, fn) => alDesmontar(teclas.registrar('#/chat', comb, fn));
  ponerAtajo('ctrl+1', () => router.ir(rutas[0]));
  ponerAtajo('ctrl+2', () => router.ir(rutas[1]));
  ponerAtajo('ctrl+3', () => router.ir(rutas[2]));
  ponerAtajo('ctrl+l', () => { if (comp) comp.foco(); });
  ponerAtajo('alt+r', () => responderUltimo());
  // con el jar 6.0.4, Alt+A / Alt+X son la «Acción rápida: Sí/No» del mod: el botón con esa tecla del elemento vivo
  // más reciente (TP, raid o lo que traiga el documento); antes, aceptar o rechazar la petición de TP más antigua
  const rapida = (cual) => {
    const t = rw.tecla(cual);
    if (!t) { toast({ tipo: 'info', texto: 'No hay nada pendiente.' }); return; }
    const quien = t.aviso.clave || t.aviso.campos.nick || '';
    t.promesa.then((r) => { if (r && r.enviado) toast({ tipo: 'ok', texto: `${t.boton.texto}${quien ? ` · ${quien}` : ''}`, clave: `regla:${t.aviso.inst}` }); },
      (e) => siCancelado(e) || toast({ tipo: 'error', texto: e && e.codigo === 'denegado' ? 'Eso ya no está vivo.' : e && e.codigo === 'limite' ? 'Espera un momento.' : `No se ha podido: ${t.boton.texto}.` }));
  };
  ponerAtajo('alt+a', () => { if (rw.activo) rapida('si'); else if (!tpBandeja.aceptarPrimera()) toast({ tipo: 'info', texto: 'No hay peticiones de TP.' }); });
  ponerAtajo('alt+x', () => { if (rw.activo) rapida('no'); else if (!tpBandeja.rechazarPrimera()) toast({ tipo: 'info', texto: 'No hay peticiones de TP.' }); });
  ponerAtajo('alt+m', alternarRail);
  ponerAtajo('alt+h', verAtajos);

  function responderUltimo() {
    const n = jc.ultimoEntrante;
    if (!n) { toast({ tipo: 'info', texto: 'Nadie te ha mandado un mensaje privado todavía.' }); return; }
    if (canal === 'susurros' && conRuta === n.toLowerCase()) { if (comp) comp.foco(); return; }
    router.ir(`#/chat/susurros/${n.toLowerCase()}`);
  }

  // ---------- canal Clan (app) ----------
  function montarClan() {
    fuente = clanF;
    let adjuntos = null;
    let montadoLista = false;
    // al cambiar a una pantalla de estado (espera, sin sesión, fuera…) la lista y el compositor se sueltan del todo:
    // si no, al volver se montaban otros encima y los viejos seguían escuchando
    const soltar = () => {
      if (!montadoLista) return;
      montadoLista = false;
      lista.desmontar(); comp.desmontar(); adjuntos.desmontar();
      lista = null; comp = null; adjuntos = null;
    };
    // vía 3: arrastrar a la página (un solo juego de oyentes, aunque la lista se monte varias veces)
    centro.addEventListener('dragover', (e) => { if (adjuntos && e.dataTransfer && [...e.dataTransfer.types].includes('Files')) { e.preventDefault(); centro.classList.add('es-soltar'); } });
    centro.addEventListener('dragleave', (e) => { if (e.target === centro || !centro.contains(e.relatedTarget)) centro.classList.remove('es-soltar'); });
    centro.addEventListener('drop', (e) => {
      centro.classList.remove('es-soltar');
      const f = e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files[0];
      if (f && adjuntos && !(comp && comp.bloqueado())) { e.preventDefault(); adjuntos.desdeArchivo(f, 'arrastrar'); }
    });
    const pintar = () => {
      const st = clanF.estado;
      quien.textContent = QUIEN.clan;
      if (st === 'pendiente') { vaciar(principal).append(salaDeEspera({ nick: yo })); vaciar(compHueco); soltar(); return; }
      if (st === 'sin-sesion' && !clanF.hilo.cargado) {
        pintarEstado(vaciar(principal), { tipo: 'sin-sesion', titulo: 'Sin sesión del clan', texto: 'Abre la app desde el juego (tecla Z) para entrar al chat del clan. La Alianza y los Privados del servidor funcionan igual.',
          accion: { rotulo: 'Ir a la Alianza', icono: 'chat', href: '#/chat/alianza' } });
        vaciar(compHueco); soltar(); return;
      }
      if (st === 'fuera') {
        const m = clanF.cx.motivo;
        pintarEstado(vaciar(principal), { tipo: 'sin-clan', titulo: 'Sin acceso al chat del clan', texto: MOTIVO_FUERA[m] || (m ? `Motivo: ${m}. Habla con un admin del clan.` : 'Habla con un admin del clan.') });
        vaciar(compHueco); soltar(); return;
      }
      if (st === 'sin-conexion' && !clanF.hilo.cargado) {
        pintarEstado(vaciar(principal), {
          tipo: 'sin-conexion', titulo: 'Sin conexión con el clan', texto: 'La Alianza y los Privados siguen funcionando. Reintentamos solos cada poco.',
          accion: { rotulo: 'Reintentar', icono: 'reintentar', alPulsar: () => clanF.cx.reintentar() },
        });
        vaciar(compHueco); soltar(); return;
      }
      if (!montadoLista) {
        lista = crearLista({ fuente: clanF, yo: clanF.yo, canal: 'clan', vacio: VACIO.clan, alAccion, juegoDe, aLaVista });
        alDesmontar(lista.desmontar);
        vaciar(principal).append(lista.nodo);
        adjuntos = crearAdjuntos({ juego: jc, alCambiar: (e) => comp && comp.adjunto(e) });
        alDesmontar(adjuntos.desmontar);
        comp = crearCompositor({
          clave: 'clan', max: clanF.capacidades.max, puedeResponder: true, adjuntos, placeholder: 'Escribe al clan…', para: paraDe('clan'),
          nicks: () => listaMiembros(clanF, jc).map((m) => m.nick),
          conectados: () => jc.jugadores || [],
          alEnviar: (texto, extras) => { clanF.enviar(texto, extras); return true; },
        });
        alDesmontar(comp.desmontar);
        vaciar(compHueco).append(comp.nodo);
        montadoLista = true;
        enfocarCompositor();
      }
      comp.max(clanF.capacidades.max);
      if (st === 'conectando' && !clanF.hilo.cargado) comp.bloquear({ texto: 'Conectando con el clan…', icono: 'reintentar' });
      else if (st === 'sin-conexion' || st === 'conectando') comp.bloquear({ texto: 'Reconectando con el clan…', icono: 'reintentar' });
      else if (st === 'otra-ventana') comp.bloquear({ texto: 'El chat está abierto en otra ventana.', icono: 'aviso', accion: { rotulo: 'Usar aquí', alPulsar: () => clanF.cx.usarAqui() } });
      else if (st === 'sin-sesion') comp.bloquear({ texto: 'Tu sesión ha caducado: vuelve a abrir la app desde el juego.', icono: 'candado' });
      else if (clanF.silencio && clanF.silencio > Date.now()) comp.bloquear({ texto: `Un admin te ha silenciado hasta las ${hora(clanF.silencio)}.`, icono: 'candado' });
      else comp.bloquear(null);
    };
    pintar();
    alDesmontar(clanF.on((ev) => {
      if (ev.tipo === 'estado' || ev.tipo === 'dentro') pintar();
      if (ev.tipo === 'sistema' && comp) {
        if (/r[aá]pido/i.test(ev.texto)) comp.aviso('Espera un momento.');
        else toast({ tipo: 'info', texto: ev.texto });
      }
    }));
  }

  // ---------- Alianza y Privados ----------
  function estadoJuego() {
    const d = jc.disponible;
    if (d === 'fuera') {
      pintarEstado(vaciar(principal), { tipo: 'fuera-del-juego', icono: 'chat', titulo: 'Este canal vive en el juego', texto: 'Abre la app dentro de DiosesMon (tecla Z) para leer la Alianza y tus mensajes privados. El chat del clan sí funciona aquí.',
        accion: { rotulo: 'Ir al chat del clan', icono: 'chat', href: '#/chat/clan' } });
    } else if (d === 'mod-viejo') {
      pintarEstado(vaciar(principal), { tipo: 'error', icono: 'reintentar', titulo: 'Actualiza el mod para leer este canal aquí', texto: 'Tu versión de Lobos Nocturnos aún no pasa la Alianza ni los mensajes privados a la app. El chat del clan sí funciona.',
        accion: { rotulo: 'Ir al chat del clan', icono: 'chat', href: '#/chat/clan' } });
    } else if (d === 'otro-servidor') {
      pintarEstado(vaciar(principal), { tipo: 'fuera-del-juego', icono: 'chat', titulo: 'Solo dentro de DiosesMon', texto: 'Este canal solo funciona dentro de DiosesMon. El chat del clan sí funciona aquí.',
        accion: { rotulo: 'Ir al chat del clan', icono: 'chat', href: '#/chat/clan' } });
    } else return false;
    vaciar(compHueco);
    return true;
  }

  // lo montado del canal del juego: se suelta si el canal deja de estar disponible (sales del servidor, se cae el
  // puente) para que, al volver, se monte de nuevo en vez de quedarse la pantalla de estado para siempre
  let canalVivo = [];
  function soltarCanal() {
    for (const fn of canalVivo) { try { fn(); } catch (e) { console.error('[chat] fallo al soltar el canal', e); } }
    canalVivo = [];
    lista = null;
    comp = null;
  }

  function montarCanalJuego(canalJ, con) {
    fuente = jc.canal(canalJ, con);
    lista = crearLista({ fuente, yo, canal: canalJ, vacio: VACIO[canalJ], alAccion, juegoDe, aLaVista });
    alDesmontar(lista.desmontar);
    canalVivo.push(lista.desmontar);
    vaciar(principal).append(lista.nodo);
    comp = crearCompositor({
      clave: canalJ === 'alianza' ? 'alianza' : `susurros:${con.toLowerCase()}`,
      max: fuente.capacidades.max, puedeResponder: false, adjuntos: null,
      placeholder: canalJ === 'alianza' ? 'Escribe en la Alianza…' : `Mensaje privado a ${con}…`,
      para: paraDe(canalJ, con),
      nicks: () => [...new Set([...listaMiembros(clanF, jc).map((m) => m.nick), ...jc.jugadores])],
      conectados: () => jc.jugadores || [],
      alEnviar: (texto) => { fuente.enviar(texto); return true; },
    });
    alDesmontar(comp.desmontar);
    canalVivo.push(comp.desmontar);
    vaciar(compHueco).append(comp.nodo);
    const esDeAqui = (ev) => ev.canal === canalJ && (canalJ !== 'susurros' || String(ev.con).toLowerCase() === String(con).toLowerCase());
    const quitarEv = jc.on((ev) => {
      if (ev.tipo === 'error-envio' && comp && esDeAqui(ev)) {
        if (ev.codigo === 'limite') comp.aviso('Espera un momento.');
        else if (ev.codigo === 'no_disponible') comp.aviso('Este canal solo funciona dentro de DiosesMon.', 5000);
        else if (ev.codigo === 'sin_mundo') comp.aviso('No estás en el servidor.', 5000);
        else if (ev.codigo === 'cancelado') comp.aviso('Cancelado: no se ha enviado.', 4000);
        // con la confirmación nativa del juego, «denegado» es que ya hay otra confirmación abierta
        else if (ev.codigo === 'denegado' && ctx.juego.confirma) comp.aviso('El juego no lo ha enviado: tienes otra confirmación abierta.', 5000);
        else if (ev.codigo === 'denegado') comp.aviso('Pulsa Enviar otra vez (el juego pide un clic o Intro).', 5000);
      }
      if (ev.tipo === 'chatFallo' && comp && canalJ === 'susurros' && ev.con.toLowerCase() === String(con).toLowerCase()) {
        comp.aviso(`${ev.con} tiene los mensajes privados desactivados: no le llegan.`, 6000);
      }
    });
    alDesmontar(quitarEv);
    canalVivo.push(quitarEv);
    if (!fuente.hilo.cargado || fuente.cargaFallida) fuente.cargar();
    if (fuente.hilo.cargado) lista.repintar();
    enfocarCompositor();
  }

  function enfocarCompositor() {
    // al abrir una pestaña o conversación, a escribir (salvo que el foco ya esté en otro control del chat)
    requestAnimationFrame(() => {
      const a = document.activeElement;
      if (comp && (!a || a === document.body || a.id === 'vista' || !raiz.contains(a) || a.closest('.chat__pest') || a.closest('.chat-conv'))) comp.foco();
    });
  }

  /** Cabecera de una conversación privada: con quién, si está conectado, Pedir TP y Ver tarjeta. */
  function pintarConCab(nick) {
    const c = conectado(nick);
    const sub = c === true ? 'En DiosesMon' : c === false ? 'No está en DiosesMon' : 'Mensajes privados';
    const acciones = [];
    if (jc.puede('pedir') && c !== false) {
      const tp = boton({ variante: 'secundario', rotulo: 'Pedir TP', clase: 'chat__con-tp' });
      tp.prepend(ico('tp', 16, { hoja: 'chat' }));
      acciones.push(tpEnDosPasos(tp, nick, jc));
    }
    // desconectado y del clan: el /msg no le llega, pero sí una nota que lee al abrir la app (fallo 23)
    if (c === false && puedeDejarNota(clanF) && listaMiembros(clanF, jc).some((m) => m.nick.toLowerCase() === nick.toLowerCase())) {
      acciones.push(boton({ variante: 'secundario', icono: 'chat', rotulo: 'Dejar mensaje', alPulsar: () => abrirDejarNota(nick, clanF) }));
    }
    acciones.push(boton({ variante: 'fantasma', icono: 'perfil', rotulo: 'Ver tarjeta', alPulsar: () => tarjeta(nick) }));
    conCab.hidden = false;
    vaciar(conCab).append(cara(nick, { talla: 40, presencia: c === true ? 'linea' : undefined }),
      el('div', { class: 'chat__con-texto' }, el('h2', { class: 'chat__con-nick t-4 elipsis', text: nick }), el('p', { class: 'chat__con-sub t-2', text: sub })),
      el('div', { class: 'chat__con-acciones' }, acciones));
  }

  function pintarConvs() {
    const activo = conRuta;
    const nuevo = boton({ variante: 'secundario', icono: 'chat', rotulo: 'Nuevo mensaje', clase: 'chat__nuevo', alPulsar: nuevoSusurro, deshabilitado: jc.disponible !== 'si' });
    const ultimo = jc.ultimoEntrante && jc.disponible === 'si'
      ? boton({ variante: 'fantasma', rotulo: `Responder a ${jc.ultimoEntrante}`, clase: 'chat__ultimo', alPulsar: responderUltimo }) : null;
    if (ultimo) { ultimo.prepend(ico('responder', 16, { hoja: 'chat' })); ultimo.setAttribute('aria-keyshortcuts', 'Alt+R'); }
    const items = jc.conversaciones.map((c) => el('a', {
      class: 'chat-conv', href: `#/chat/susurros/${c.nick.toLowerCase()}`, 'aria-current': activo && c.nick.toLowerCase() === activo ? 'page' : null,
      'aria-label': `${c.nick}${c.noLeidos ? `, ${c.noLeidos} sin leer` : ''}: ${c.ultimo || ''}`,
    }, cara(c.nick, { talla: 32, presencia: conectado(c.nick) === true ? 'linea' : undefined }),
    el('span', { class: 'chat-conv__texto', 'aria-hidden': 'true' },
      el('span', { class: 'chat-conv__fila' }, el('span', { class: 'chat-conv__nick elipsis', text: c.nick }), el('span', { class: 'chat-conv__hora t-1', text: c.ts ? haceCuanto(c.ts).replace('hace ', '') : '' })),
      el('span', { class: 'chat-conv__fila' }, el('span', { class: 'chat-conv__ultimo t-2 elipsis', text: c.ultimo || ' ' }),
        c.noLeidos ? el('span', { class: 'contador', text: c.noLeidos > 99 ? '99+' : c.noLeidos }) : null))));
    const foco = document.activeElement && convs.contains(document.activeElement) ? document.activeElement.getAttribute('href') : null;
    vaciar(convs).append(nuevo, ultimo || '', el('nav', { class: 'chat-convs__lista', 'aria-label': 'Conversaciones' },
      items.length ? items : el('p', { class: 'chat-convs__vacio t-2', text: jc.disponible === 'si' ? 'Sin conversaciones. Empieza una con «Nuevo mensaje».' : 'Las conversaciones viven en el juego.' })));
    if (foco) { const a = convs.querySelector(`a[href="${CSS.escape(foco)}"]`); if (a) a.focus(); }
  }

  function nuevoSusurro() {
    jc.cargarJugadores(true).then(() => pintar());
    const filtro = el('input', { class: 'campo__entrada', type: 'search', placeholder: 'Nick del jugador…', autocomplete: 'off', 'aria-label': 'Nick del jugador', 'data-foco': '' });
    const res = el('div', { class: 'chat-nuevo__lista', role: 'list' });
    let cerrar = () => {};
    const ir = (nick) => { cerrar(); irASusurro(nick); };
    const candidatos = () => {
      const delClan = listaMiembros(clanF, jc).filter((m) => m.estado === 'juego').map((m) => ({ nick: m.nick, sub: 'Del clan · En DiosesMon' }));
      const vistos = new Set(delClan.map((m) => m.nick.toLowerCase()));
      const otros = jc.jugadores.filter((n) => !vistos.has(n.toLowerCase())).map((n) => ({ nick: n, sub: 'En DiosesMon' }));
      return [...delClan, ...otros].filter((m) => m.nick.toLowerCase() !== yo.toLowerCase());
    };
    const pintar = () => {
      const q = filtro.value.trim();
      const ver = candidatos().filter((m) => m.nick.toLowerCase().includes(q.toLowerCase())).slice(0, 40);
      vaciar(res).append(...ver.map((m) => el('button', { class: 'chat-miembro__abrir chat-nuevo__op', type: 'button', role: 'listitem', 'data-nick': m.nick },
        cara(m.nick, { talla: 32 }), el('span', { class: 'chat-miembro__texto' }, el('span', { class: 'chat-miembro__nick', text: m.nick }), el('span', { class: 'chat-miembro__sub t-1', text: m.sub })))));
      if (/^[A-Za-z0-9_]{2,16}$/.test(q) && q.toLowerCase() !== yo.toLowerCase() && !ver.some((m) => m.nick.toLowerCase() === q.toLowerCase())) {
        res.append(el('button', { class: 'chat-miembro__abrir chat-nuevo__op', type: 'button', role: 'listitem', 'data-nick': q }, ico('chat', 20), el('span', { class: 'chat-miembro__texto' },
          el('span', { class: 'chat-miembro__nick', text: `Escribir a ${q}` }), el('span', { class: 'chat-miembro__sub t-1', text: 'Cualquier jugador conectado al servidor' }))));
      }
      if (!res.childElementCount) {
        res.append(el('p', { class: 't-2 chat-rail__vacio', text: q.toLowerCase() === yo.toLowerCase() ? 'No puedes escribirte a ti.'
          : q ? 'Nadie conectado con ese nombre. Escribe el nick exacto de cualquier jugador.' : 'Nadie más conectado ahora. Escribe el nick exacto de cualquier jugador.' }));
      }
    };
    res.addEventListener('click', (e) => { const b = e.target.closest('[data-nick]'); if (b) ir(b.dataset.nick); });
    filtro.addEventListener('input', pintar);
    filtro.addEventListener('keydown', (e) => {
      const q = filtro.value.trim();
      if (e.key === 'Enter') {
        // Intro: el nick con su mayúscula real si está en la lista, el único que queda si solo hay uno, o lo escrito
        const ver = candidatos().filter((m) => m.nick.toLowerCase().includes(q.toLowerCase()));
        const elegido = (ver.find((m) => m.nick.toLowerCase() === q.toLowerCase()) || (q && ver.length === 1 ? ver[0] : null) || {}).nick
          || (/^[A-Za-z0-9_]{2,16}$/.test(q) && q.toLowerCase() !== yo.toLowerCase() ? q : null);
        if (elegido) { e.preventDefault(); ir(elegido); }
      }
      if (e.key === 'ArrowDown') { const b = res.querySelector('button'); if (b) { e.preventDefault(); b.focus(); } }
    });
    res.addEventListener('keydown', (e) => {
      if (e.key !== 'ArrowDown' && e.key !== 'ArrowUp') return;
      const bs = [...res.querySelectorAll('button')];
      const i = bs.indexOf(document.activeElement);
      e.preventDefault();
      if (e.key === 'ArrowUp' && i <= 0) filtro.focus();
      else if (bs[i + (e.key === 'ArrowDown' ? 1 : -1)]) bs[i + (e.key === 'ArrowDown' ? 1 : -1)].focus();
    });
    pintar();
    cerrar = dialogo({ titulo: 'Nuevo mensaje privado', variante: 'pedir', contenido: el('div', { class: 'chat-nuevo' }, el('label', { class: 'campo campo--buscar' }, ico('buscar', 16), filtro), res) });
  }

  function montarJuego() {
    const pintar = () => {
      if (canal === 'susurros') pintarConvs();
      if (!jc.listo) { soltarCanal(); pintarEstado(vaciar(principal), { tipo: 'cargando' }); vaciar(compHueco); return; }
      if (estadoJuego()) { soltarCanal(); conCab.hidden = true; quien.textContent = canal === 'alianza' ? QUIEN.alianza : QUIEN.susurros(); return; }
      if (canal === 'alianza') {
        quien.textContent = QUIEN.alianza;
        if (!lista) montarCanalJuego('alianza');
        return;
      }
      // privados
      if (!conRuta) {
        quien.textContent = QUIEN.susurros();
        conCab.hidden = true;
        // se repinta si cambia de «sin conversaciones» a «con conversaciones» (llega el primer privado)
        const hay = jc.conversaciones.length ? 'si' : 'no';
        if (!principal.querySelector('.estado--vacio') || principal.dataset.convs !== hay) {
          principal.dataset.convs = hay;
          pintarEstado(vaciar(principal), { tipo: 'vacio', icono: 'chat', titulo: 'Elige una conversación',
            texto: jc.conversaciones.length ? 'O escribe a cualquier jugador conectado con «Nuevo mensaje».' : 'Aún no tienes mensajes privados. Empieza uno con «Nuevo mensaje».',
            accion: { rotulo: 'Nuevo mensaje', icono: 'chat', alPulsar: nuevoSusurro } });
        }
        vaciar(compHueco);
        return;
      }
      const real = (jc.conversaciones.find((c) => c.nick.toLowerCase() === conRuta)
        || listaMiembros(clanF, jc).find((m) => m.nick.toLowerCase() === conRuta)
        || { nick: jc.jugadores.find((n) => n.toLowerCase() === conRuta) || conRuta }).nick;
      quien.textContent = QUIEN.susurros(real);
      pintarConCab(real);
      if (!lista) montarCanalJuego('susurros', real);
    };
    pintar();
    alDesmontar(jc.on((ev) => {
      if (ev.tipo === 'estado') pintar();
      else if (ev.tipo === 'chat' || ev.tipo === 'noleidos' || ev.tipo === 'jugadores') {
        if (canal === 'susurros') {
          if (!conRuta && jc.listo && jc.disponible === 'si') pintar(); // pinta también la columna
          else pintarConvs();
          if (ev.tipo === 'jugadores' && conRuta && !conCab.hidden) pintarConCab(conCab.querySelector('.chat__con-nick').textContent);
        }
      }
    }));
  }

  if (canal === 'clan') montarClan();
  else montarJuego();
}

export function desmontar() {
  if (!mont) return;
  for (const fn of mont.limpiezas) {
    try { fn(); } catch (e) { console.error('[chat] fallo al limpiar', e); }
  }
  mont = null;
}
