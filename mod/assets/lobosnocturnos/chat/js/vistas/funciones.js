// Funciones (27-nov-2026): los comandos de uso diario del servidor en botones. #/funciones
// Curar y reparar van por regla.enviar (comandos f.* de las reglas firmadas v3). Con el rasgo «confirmacion.nativa»
// (3-dic-2026) el juego enseña el comando exacto en una pantalla suya y el jugador lo acepta o lo cancela allí.
// /pay está en la lista negra dura del jar. Con chat.preparar rev 1 (jar 6.0.5) la web lo dejaba escrito en el chat
// del juego; desde la rev 2 el jar ya no prepara comandos y solo se enseña para que el jugador lo escriba.
// «/p member add» y «/p member promote» dan permisos en una protección: no son comandos web (web:false y bloqueados
// en el jar). Aquí solo se enseñan para escribirlos a mano. El AFK también está en la barra lateral del juego.

import { el, ico, vaciar } from '../ui/dom.js';
import { boton, cargando } from '../ui/boton.js';
import { toast } from '../ui/toast.js';
import { dialogo } from '../ui/dialogo.js';
import { pintar as pintarEstado } from '../estado.js';
import { autocompletarNicks } from '../ui/nicks.js';

const HOJA = new URL('../../css/vistas/funciones.css', import.meta.url).href;
const NICK = /^[A-Za-z0-9_]{3,16}$/;

/**
 * Los grupos de botones. cmd = comando de las reglas (web:true). pide: 'nick' → hace falta un nick.
 * manual: true → no se manda nada: se enseña el comando para escribirlo en el chat (sin cmd).
 */
export const GRUPOS = [
  {
    id: 'curar', titulo: 'Curar', texto: 'Recupera vida y hambre, o cura a todo tu equipo Pokémon.', icono: 'stat-ps',
    botones: [
      { id: 'heal', rotulo: 'Curarme', icono: 'stat-ps', comando: '/heal', cmd: 'f.heal' },
      { id: 'feed', rotulo: 'Comer', icono: 'i-hoja', comando: '/feed', cmd: 'f.feed' },
      { id: 'pokeheal', rotulo: 'Curar Pokémon', icono: 'pk', comando: '/pokeheal', cmd: 'f.pokeheal' },
    ],
  },
  {
    id: 'reparar', titulo: 'Reparar', texto: 'Arregla lo que llevas en la mano o todo el inventario.', icono: 'stat-defensa',
    botones: [
      { id: 'repair', rotulo: 'Reparar mano', icono: 'stat-defensa', comando: '/repair', cmd: 'f.repair' },
      { id: 'repair-todo', rotulo: 'Reparar todo', icono: 'reintentar', comando: '/repair all', cmd: 'f.repair.todo' },
    ],
  },
  {
    // 29-nov-2026: ideas del changelog de DiosesChatPlus (solo la idea). Comandos de Diosesmon sin verificar en el servidor.
    id: 'atajos', titulo: 'Atajos', texto: 'Volver atrás, sombrero, enderchest, visión nocturna y eclosionar huevos.', icono: 'adelante',
    botones: [
      { id: 'back', rotulo: 'Volver atrás', icono: 'atras', comando: '/back', cmd: 'f.back' },
      { id: 'hat', rotulo: 'Sombrero', icono: 'i-corona', comando: '/hat', cmd: 'f.hat' },
      { id: 'ec', rotulo: 'Enderchest', icono: 'armario', comando: '/enderchest', cmd: 'f.ec' },
      { id: 'nv', rotulo: 'Visión nocturna', icono: 'i-luna', comando: '/nv', cmd: 'f.nv' },
      { id: 'hatch', rotulo: 'Eclosionar huevos', icono: 'huevo', comando: '/hatch', cmd: 'f.hatch' },
    ],
  },
  {
    id: 'parcela', titulo: 'Miembros de /p', texto: 'Dan permisos en tu /p: la app no los manda. Te enseña el comando para que lo escribas tú en el chat.', icono: 'miembros', pide: 'nick',
    botones: [
      { id: 'p-add', rotulo: 'Añadir miembro', icono: 'miembros', comando: '/p member add', manual: true },
      { id: 'p-promote', rotulo: 'Ascender', icono: 'arriba', comando: '/p member promote', manual: true },
    ],
  },
];

// ---------------------------------------------------------------- tus atajos (hasta 6, en este navegador)
export const MAX_FAV = 6;
export const FAV_DEFECTO = ['heal', 'feed', 'pokeheal', 'repair', 'back', 'nv'];
const CLAVE_FAV = 'lobos.funciones.fav';

/** Botones que pueden ir a favoritos: los que no piden nick ni confirmación y se mandan (no los de escribir a mano). */
export function elegibles() {
  return GRUPOS.filter((g) => !g.pide).flatMap((g) => g.botones.filter((b) => !b.confirmar && !b.manual && b.cmd));
}

/** Lista de favoritos limpia: ids que existen, sin repetir, como mucho 6. */
export function limpiarFav(ids) {
  const validos = new Set(elegibles().map((b) => b.id));
  const out = [];
  for (const id of Array.isArray(ids) ? ids : []) {
    if (typeof id === 'string' && validos.has(id) && !out.includes(id)) out.push(id);
    if (out.length >= MAX_FAV) break;
  }
  return out;
}

export function leerFav() {
  try {
    const t = localStorage.getItem(CLAVE_FAV);
    if (t !== null) return limpiarFav(JSON.parse(t));
  } catch (e) { /* sin almacenamiento o roto: los de serie */ }
  return limpiarFav(FAV_DEFECTO);
}
function guardarFav(ids) {
  try { localStorage.setItem(CLAVE_FAV, JSON.stringify(limpiarFav(ids))); } catch (e) { /* se pierden al cerrar */ }
}
/**
 * Página sellada del jar (otro origen, otro localStorage): los atajos que el jugador tenía en la web llegan con el
 * aspecto (js/sellado/preferencias.js, data-atajos) y se toman como punto de partida. Solo si aquí aún no hay nada
 * guardado: lo que se elija en esta página manda. Devuelve true si los ha puesto.
 */
export function sembrarFav(ids) {
  try {
    if (!Array.isArray(ids) || localStorage.getItem(CLAVE_FAV) !== null) return false;
    localStorage.setItem(CLAVE_FAV, JSON.stringify(limpiarFav(ids)));
  } catch (e) { return false; }
  try { document.dispatchEvent(new CustomEvent(EVENTO_FAV)); } catch (e) { /* sin DOM (pruebas) */ }
  return true;
}
const EVENTO_FAV = 'lobos:funciones-fav';

/** Texto de /pay validado, o null. */
export function textoPago(nick, cantidad) {
  const n = String(nick || '').trim();
  const c = String(cantidad || '').trim().replace(/[.\s]/g, '');
  if (!NICK.test(n) || !/^[1-9][0-9]{0,8}$/.test(c)) return null;
  return `/pay ${n} ${c}`;
}

/** Teclas del mod (capacidades.teclas) en orden y con nombre; solo las que tienen tecla. */
const TECLAS = [
  ['abrir', 'Abrir la app'], ['wiki', 'Abrir la wiki'], ['responder', 'Responder al último privado'],
  ['aceptarTp', 'Aceptar el aviso (Sí)'], ['si', 'Aceptar el aviso (Sí)'], ['rechazarTp', 'Rechazar el aviso (No)'], ['no', 'Rechazar el aviso (No)'],
];
export function listaTeclas(t) {
  if (!t || typeof t !== 'object') return [];
  const vistos = new Set();
  const out = [];
  for (const [id, rotulo] of TECLAS) {
    const v = typeof t[id] === 'string' ? t[id].trim().slice(0, 24) : '';
    if (!v || vistos.has(rotulo)) continue;
    vistos.add(rotulo);
    out.push({ id, rotulo, tecla: v });
  }
  return out;
}

/**
 * Frase para el jugador según la respuesta del mod a regla.enviar.
 * confirma: el jar confirma en pantalla nativa (juego.confirma). Entonces «denegado» es que ya hay otra confirmación
 * abierta o que el comando no se puede mandar desde la app; sin el rasgo, que las reglas de su juego aún no lo traen.
 */
export function fraseRespuesta(r, err, { confirma = false } = {}) {
  if (r && r.enviado) return { tipo: 'ok', texto: 'Hecho: enviado al servidor.' };
  const codigo = (err && err.codigo) || (r && r.codigo) || '';
  if (codigo === 'cancelado') return { tipo: 'info', texto: 'Cancelado: no se ha enviado.' };
  if (codigo === 'denegado' && confirma) return { tipo: 'aviso', texto: 'El juego no lo ha enviado: tienes otra confirmación abierta o ese comando no se puede mandar desde la app.' };
  if (codigo === 'denegado') return { tipo: 'aviso', texto: 'Este botón aún no está activo en tu juego. Llega con la próxima actualización de reglas del clan.' };
  if (codigo === 'ocupado') return { tipo: 'aviso', texto: 'El juego no contesta. Prueba otra vez.' };
  if (codigo === 'limite') return { tipo: 'aviso', texto: 'Espera unos segundos antes de repetirlo.' };
  if (codigo === 'sin_mundo') return { tipo: 'aviso', texto: 'Entra en el servidor para usarlo.' };
  if (codigo === 'no_disponible') return { tipo: 'aviso', texto: 'No disponible en este servidor.' };
  return { tipo: 'error', texto: 'No se ha podido enviar. Prueba otra vez.' };
}

let hoja = null;
function cargarHoja() {
  // En la página sellada la hoja ya está: de serie en chat/index.html o en el paquete de aspecto (js/sellado/remoto.js).
  // No se añade otra: css/sellado-final.css tiene que seguir siendo la última.
  if (globalThis.LOBOS_SELLADO === true) return;
  if (hoja || document.querySelector(`link[data-hoja="funciones"]`)) return;
  hoja = el('link', { rel: 'stylesheet', href: HOJA, 'data-hoja': 'funciones' });
  document.head.append(hoja);
}

let quitar = [];
let juegoActual = null; // para el autocompletado de nicks conectados
let amigosNicks = () => []; // los amigos van primero en las sugerencias (se carga al montar)

export function montar(vista, ruta, ctx) {
  cargarHoja();
  const { juego } = ctx;
  juegoActual = juego;
  import('../chat/amigos.js').then((m) => { amigosNicks = () => m.lista().map((a) => a.nick); m.cargar(); }).catch(() => {});
  const caja = el('div', { class: 'funciones' });
  vista.append(caja);
  const entrada = el('p', { class: 't-2 texto-2', text: 'Los comandos de cada día, a un clic. Se mandan como si los escribieras tú.' });
  caja.append(el('header', { class: 'funciones__cab' },
    el('div', { class: 'funciones__titulo' }, ico('i-rayo', 24), el('h2', { class: 't-5', text: 'Funciones' })),
    entrada));
  // con la confirmación nativa, el texto dice lo que va a pasar al pulsar
  Promise.resolve(juego && juego.listo).then(() => {
    if (juego && juego.confirma) entrada.textContent = 'Los comandos de cada día, a un clic. El juego te enseña el comando exacto y se manda cuando lo aceptas.';
  }).catch(() => {});
  if (!juego || !juego.dentro) {
    const cuerpo = el('div');
    caja.append(cuerpo);
    pintarEstado(cuerpo, {
      tipo: 'fuera-del-juego', icono: 'candado', titulo: 'Solo dentro del juego',
      texto: 'Estos botones mandan comandos al servidor: abre la app desde Minecraft para usarlos.',
    });
    return;
  }

  const enviar = (b, args, nodo) => {
    cargando(nodo, true);
    juego.pedir('regla.enviar', { cmd: b.cmd, args: args || {} })
      .then((r) => { const f = fraseRespuesta(r); toast({ tipo: f.tipo, texto: f.tipo === 'ok' ? `${b.comando}: hecho.` : f.texto }); })
      .catch((e) => { const f = fraseRespuesta(null, e, { confirma: !!juego.confirma }); toast({ tipo: f.tipo, texto: f.texto }); })
      .finally(() => cargando(nodo, false));
  };

  caja.append(tarjetaFavoritos(enviar));
  // Mosaico (29-nov-2026): cada tarjeta tiene su ancho en css (data-func) y la rejilla las encaja sin huecos
  const grupo = (id) => tarjetaGrupo(GRUPOS.find((g) => g.id === id), enviar);
  const rejilla = el('div', { class: 'funciones__rejilla' });
  rejilla.append(grupo('atajos'), grupo('curar'), grupo('reparar'), tarjetaAfk(juego), tarjetaPago(juego), grupo('parcela'), tarjetaTeclas(juego));
  caja.append(rejilla);
}

function tarjeta(id, icono, titulo, texto, ...cuerpo) {
  return el('section', { class: 'panel func', 'data-func': id }, el('div', { class: 'panel__cuerpo' },
    el('header', { class: 'func__cab' }, el('span', { class: 'func__icono' }, ico(icono, 24)),
      el('div', { class: 'func__titulo' }, el('h3', { class: 't-3 fuerte', text: titulo }), el('p', { class: 't-2 texto-2', text: texto }))),
    el('div', { class: 'func__cuerpo' }, ...cuerpo)));
}

function tarjetaAfk(juego) {
  const estado = el('span', { class: 'func__estado t-1' });
  const b = boton({ rotulo: 'Ponerme AFK', icono: 'afk', variante: 'primario', pulsado: false });
  const pintar = (activo) => {
    b.setAttribute('aria-pressed', String(!!activo));
    b.querySelector('.btn__texto').textContent = activo ? 'Quitar AFK' : 'Ponerme AFK';
    vaciar(estado).append(el('span', { class: 'presencia', 'data-estado': activo ? 'afk' : 'linea', 'aria-hidden': 'true' }), activo ? ' Estás AFK' : ' Estás activo');
  };
  pintar(false);
  // el AFK del menú lateral y este botón van a la par (js/carcasa.js)
  const alOtro = (e) => { if (!b.isConnected) { document.removeEventListener('lobos:afk', alOtro); return; } pintar(e.detail && e.detail.activo); };
  document.addEventListener('lobos:afk', alOtro);
  quitar.push(() => document.removeEventListener('lobos:afk', alOtro));
  Promise.resolve(juego.listo).then(() => (juego.tiene && juego.tiene('afk.estado') ? juego.pedir('afk.estado', {}) : null))
    .then((r) => { if (r) pintar(r.activo); }).catch(() => {});
  b.addEventListener('click', () => {
    const si = b.getAttribute('aria-pressed') !== 'true';
    cargando(b, true);
    juego.pedir('afk', { activo: si }).then((r) => {
      const v = r && typeof r.activo === 'boolean' ? r.activo : si;
      document.dispatchEvent(new CustomEvent('lobos:afk', { detail: { activo: v } }));
      pintar(v);
    })
      .catch((e) => toast({ tipo: 'aviso', texto: fraseRespuesta(null, e).texto }))
      .finally(() => cargando(b, false));
  });
  return tarjeta('afk', 'afk', 'AFK', 'También lo tienes en la barra lateral del juego.', b, estado);
}

function campoNick(etiqueta) {
  return el('input', { class: 'campo__entrada', type: 'text', placeholder: 'Nick', 'aria-label': etiqueta, maxlength: 16, autocomplete: 'off', spellcheck: 'false' });
}

/**
 * Cómo se hace un pago con este jar: 'preparar' (chat.preparar rev 1: lo deja escrito en el chat del juego),
 * 'escribir' (rev 2 o más: el jar ya no prepara comandos, nada que empiece por «/») o 'viejo' (sin la op).
 */
export function modoPago(juego) {
  if (!juego || !juego.tiene || !juego.tiene('chat.preparar')) return 'viejo';
  const rev = juego.rev ? juego.rev('chat.preparar') : 1;
  return rev >= 2 ? 'escribir' : 'preparar';
}

/** Diálogo «Escríbelo en el chat»: el comando a la vista para que el jugador lo escriba; la app no manda nada. */
function escribirlo(comando) {
  dialogo({ titulo: 'Escríbelo en el chat', variante: 'ficha', cancelar: 'Cerrar', contenido: el('code', { class: 'func__comando', text: comando }) });
}

function tarjetaPago(juego) {
  const nick = campoNick('Nick a quien pagas');
  const cant = el('input', { class: 'campo__entrada', type: 'text', inputmode: 'numeric', placeholder: 'Cantidad', 'aria-label': 'Cantidad', maxlength: 11, autocomplete: 'off' });
  const puede = () => modoPago(juego) === 'preparar';
  const b = boton({ rotulo: 'Preparar pago', icono: 'moneda', variante: 'primario' });
  const nota = el('p', { class: 't-2 texto-3 func__nota' });
  const ponerNota = () => {
    const modo = modoPago(juego);
    nota.textContent = modo === 'preparar'
      ? 'Se abre el chat del juego con el pago escrito. Revísalo y pulsa Enter para mandarlo.'
      : modo === 'escribir' ? 'La app no manda ni prepara pagos: te enseña el comando para que lo escribas tú en el chat.'
        : 'Con tu versión del mod: se te enseña el comando para que lo escribas en el chat.';
  };
  ponerNota();
  Promise.resolve(juego.listo).then(ponerNota).catch(() => {});
  b.addEventListener('click', () => {
    const t = textoPago(nick.value, cant.value);
    if (!t) { toast({ tipo: 'aviso', texto: 'Pon un nick válido y una cantidad entera.' }); return; }
    if (puede()) {
      juego.pedir('chat.preparar', { texto: t }).catch((e) => toast({ tipo: 'aviso', texto: fraseRespuesta(null, e).texto }));
    } else {
      escribirlo(t);
    }
  });
  return tarjeta('pagar', 'moneda', 'Pagar', 'Manda dinero del servidor a otro jugador (/pay).',
    el('div', { class: 'func__fila' }, el('label', { class: 'campo' }, autocompletarNicks(nick, { juego: juegoActual, primero: () => amigosNicks() })), el('label', { class: 'campo' }, cant)), b, nota);
}

/** Azulejo de un comando: icono, nombre y el comando en pequeño. grande: los de «Tus atajos». */
function azulejo(x, alPulsar, { grande = false } = {}) {
  const b = el('button', { class: ['azulejo', grande && 'azulejo--grande'], type: 'button', title: x.comando, 'data-boton': x.id },
    el('span', { class: 'azulejo__icono' }, ico(x.icono || 'i-rayo', grande ? 24 : 20)),
    el('span', { class: 'azulejo__texto' }, el('span', { class: 'azulejo__rotulo', text: x.rotulo }), el('code', { class: 'azulejo__cmd', text: x.comando })));
  b.addEventListener('click', () => alPulsar(b));
  return b;
}

function tarjetaGrupo(g, enviar) {
  const nick = g.pide === 'nick' ? campoNick('Nick del jugador') : null;
  const botones = g.botones.map((x) => azulejo(x, (b) => {
      let args = {};
      if (nick) {
        const n = nick.value.trim();
        if (!NICK.test(n)) { toast({ tipo: 'aviso', texto: 'Escribe un nick válido.' }); return; }
        args = { nick: n };
      }
      if (x.manual) { escribirlo(`${x.comando} ${args.nick || ''}`.trim()); return; }
      const ir = () => enviar(x, args, b);
      if (x.confirmar) {
        dialogo({ titulo: `${x.rotulo} a ${args.nick}`, texto: `Se mandará «${x.comando} ${args.nick}».`, primario: { rotulo: x.rotulo, alPulsar: ir } });
      } else ir();
  }));
  return tarjeta(g.id, g.icono, g.titulo, g.texto,
    nick ? el('label', { class: 'campo' }, autocompletarNicks(nick, { juego: juegoActual, primero: () => amigosNicks() })) : null,
    el('div', { class: 'func__azulejos' }, botones));
}

function tarjetaFavoritos(enviar) {
  const fila = el('div', { class: 'fav__fila' });
  const porId = new Map(elegibles().map((b) => [b.id, b]));
  const pintar = () => {
    const ids = leerFav();
    vaciar(fila);
    if (!ids.length) { fila.append(el('p', { class: 't-2 texto-3 fav__vacio', text: 'Sin atajos. Pulsa «Elegir» para poner hasta seis.' })); return; }
    for (const id of ids) {
      const x = porId.get(id);
      fila.append(azulejo(x, (b) => enviar(x, {}, b), { grande: true }));
    }
  };
  const elegir = () => {
    const marcados = new Set(leerFav());
    const nota = el('p', { class: 't-1 texto-3' });
    const casillas = elegibles().map((x) => {
      const c = el('input', { type: 'checkbox', value: x.id });
      c.checked = marcados.has(x.id);
      return { x, c };
    });
    const repasar = () => {
      const n = casillas.filter((k) => k.c.checked).length;
      for (const k of casillas) k.c.disabled = !k.c.checked && n >= MAX_FAV;
      nota.textContent = `${n} de ${MAX_FAV}`;
    };
    for (const k of casillas) k.c.addEventListener('change', repasar);
    repasar();
    dialogo({
      titulo: 'Tus atajos', variante: 'ficha',
      contenido: el('div', { class: 'fav__elegir' },
        el('p', { class: 't-2 texto-2', text: `Elige hasta ${MAX_FAV}. Salen arriba en Funciones, en este orden.` }),
        el('div', { class: 'fav__casillas' }, casillas.map((k) => el('label', { class: 'fav__casilla' }, k.c,
          el('span', { class: 't-2', text: k.x.rotulo }), el('code', { class: 't-1 texto-3', text: k.x.comando })))),
        nota),
      primario: { rotulo: 'Guardar', alPulsar: () => { guardarFav(casillas.filter((k) => k.c.checked).map((k) => k.x.id)); pintar(); } },
    });
  };
  pintar();
  // página sellada: los atajos de la web pueden llegar (con el aspecto) cuando esto ya está pintado
  document.addEventListener(EVENTO_FAV, pintar);
  quitar.push(() => document.removeEventListener(EVENTO_FAV, pintar));
  return el('section', { class: 'panel fav', 'aria-label': 'Tus atajos' }, el('div', { class: 'panel__cuerpo' },
    el('header', { class: 'fav__cab' }, el('h3', { class: 't-3 fuerte', text: 'Tus atajos' }),
      boton({ rotulo: 'Elegir', icono: 'ajustes', variante: 'fantasma', alPulsar: elegir })),
    fila));
}

function tarjetaTeclas(juego) {
  const lista = el('dl', { class: 'func__teclas' });
  const pintar = () => {
    const t = listaTeclas(juego.capacidades && juego.capacidades.teclas);
    vaciar(lista);
    if (!t.length) { lista.append(el('p', { class: 't-1 texto-3 func__nota', text: 'Tu versión del mod no las dice. Están en Opciones › Controles.' })); return; }
    for (const k of t) lista.append(el('div', { class: 'func__tecla' }, el('dt', { class: 't-2', text: k.rotulo }), el('dd', null, el('kbd', { text: k.tecla }))));
  };
  pintar();
  Promise.resolve(juego.listo).then(() => { if (lista.isConnected) pintar(); }).catch(() => {});
  const ajustes = juego.tiene && juego.tiene('abrir')
    ? boton({ rotulo: 'Cambiarlas en Ajustes', icono: 'ajustes', variante: 'secundario', alPulsar: () => juego.enviar('abrir', { destino: 'ajustes' }) }) : null;
  return tarjeta('teclas', 'ajustes', 'Tus teclas', 'Las teclas del mod tal como las tienes puestas.', lista, ajustes);
}

export function desmontar() {
  for (const f of quitar) { try { f(); } catch (e) { console.error('[funciones]', e); } }
  quitar = [];
}
