import { el, ico } from './dom.js';
import { boton } from './boton.js';
import { cara } from './jugador.js';

const ICONOS = { ok: 'ok', error: 'error', info: 'info', aviso: 'aviso', moneda: 'moneda' };
// Avisos del chat: los mismos canales y colores que los avisos en pantalla del mod (chat/AvisosHud, 6.0.3)
const CANALES = { tp: 'Teletransporte', susurro: 'Privado', clan: 'Clan (app)', alianza: 'Alianza' };
const MAXIMO = 3;
const visibles = new Set();
const cola = [];
// Atajos de «Aceptar / Rechazar aviso» en la web (los mismos que la bandeja del chat). En el juego, con la app cerrada,
// son las teclas del mod «Aceptar aviso» / «Rechazar aviso» (Controles).
export const ATAJO = { si: 'Alt+A', no: 'Alt+X' };

/**
 * De una lista de avisos (del más viejo al más nuevo), el más reciente con una acción de esa tecla ('si'|'no'):
 * { t, a } o null. Pura, para las pruebas.
 */
export function elegirRapida(lista, cual) {
  const ts = [...lista];
  for (let i = ts.length - 1; i >= 0; i -= 1) {
    const t = ts[i];
    const a = (t.acciones || (t.accion ? [t.accion] : [])).slice(0, 3).find((x) => x && x.tecla === cual);
    if (a) return { t, a };
  }
  return null;
}

/** «Alt+A Aceptar · Alt+X Rechazar» con las acciones que llevan tecla, o ''. Pura. */
export function pistaTeclas(acciones) {
  return (acciones || []).filter((a) => a && ATAJO[a.tecla]).map((a) => `${ATAJO[a.tecla]} ${a.rotulo}`).join(' · ');
}

/**
 * Alt+A / Alt+X fuera del chat (lo llama teclas.js): pulsa la acción con esa tecla del aviso visible más reciente.
 * true si había alguno.
 */
export function accionRapida(cual) {
  const r = elegirRapida(visibles, cual);
  if (!r || !r.t.quitar) return false;
  r.t.quitar();
  r.a.alPulsar();
  return true;
}

function raiz() {
  let r = document.getElementById('toasts');
  if (!r) {
    r = el('div', { class: 'toasts', id: 'toasts' });
    document.body.append(r);
  }
  return r;
}

function mostrar(t) {
  let reloj = null;
  let cuenta = null;
  const quitar = () => {
    clearTimeout(reloj);
    clearInterval(cuenta);
    if (!visibles.delete(t)) return;
    capa.remove();
    if (cola.length) mostrar(cola.shift());
  };
  t.quitar = quitar;
  const lista = (t.acciones || (t.accion ? [t.accion] : [])).slice(0, 3);
  const acciones = lista.map((a, i) => {
    const b = boton({
      variante: i === 0 && t.canal ? 'primario' : 'fantasma', rotulo: a.rotulo, clase: 'toast__accion',
      alPulsar: () => { quitar(); a.alPulsar(); },
    });
    if (ATAJO[a.tecla]) b.setAttribute('aria-keyshortcuts', ATAJO[a.tecla]);
    return b;
  });
  // la tecla se ve en el propio aviso, como en el del juego («[Y] Aceptar · [N] Rechazar»)
  const pista = pistaTeclas(lista);
  const nodoPista = pista ? el('span', { class: 't-1 texto-3 elipsis', 'aria-hidden': 'true', style: 'align-self:center;min-width:0', text: pista }) : null;
  let texto;
  let icono;
  if (t.canal) {
    // aviso de chat: cara, «Canal · nick» y la primera línea (como el panel del HUD)
    icono = t.nick ? cara(t.nick, { talla: 32, clase: 'toast__cara' }) : t.icono || ico('chat', 20);
    texto = el('span', { class: 'toast__texto toast__texto--chat' },
      el('span', { class: 'toast__canal' }, el('strong', { text: t.rotulo || CANALES[t.canal] || t.canal }), t.nick ? ` · ${t.nick}` : ''),
      t.texto ? el('span', { class: 'toast__linea elipsis', text: t.hasta ? `${t.texto} · ${seg(t.hasta)} s` : t.texto }) : null,
      null);
  } else {
    icono = ico(ICONOS[t.tipo] || 'info', 20);
    texto = el('span', { class: 'toast__texto' },
      t.cifra ? el('span', { class: 'toast__cifra cifra', text: `${t.cifra} ` }) : null, t.texto);
  }
  const capa = el('div', { class: 'capa' },
    el('div', {
      class: ['toast', `toast--${t.tipo}`, t.canal && `toast--chat toast--${t.canal}`],
      role: t.tipo === 'error' ? 'alert' : 'status', 'aria-live': t.tipo === 'error' ? 'assertive' : 'polite',
    },
    icono, texto, ...(t.canal ? [] : acciones),
    boton({ variante: 'icono', icono: 'cerrar', etiqueta: 'Cerrar aviso', alPulsar: quitar }),
    t.canal && acciones.length ? el('div', { class: 'toast__acciones' }, acciones, nodoPista) : null));
  if (nodoPista && !t.canal) texto.append(el('br'), nodoPista);
  // 4 s (6 s con acción; los de chat, 8 s); el de error no se va solo; se pausa con el ratón encima o con foco dentro
  const duracion = t.tipo === 'error' ? 0 : t.duracion || (t.canal ? 8000 : acciones.length ? 6000 : 4000);
  const armar = () => { if (duracion) reloj = setTimeout(quitar, duracion); };
  const parar = () => clearTimeout(reloj);
  capa.addEventListener('mouseenter', parar);
  capa.addEventListener('mouseleave', armar);
  capa.addEventListener('focusin', parar);
  capa.addEventListener('focusout', armar);
  // aviso genérico de las reglas (jar 6.0.4): el color de su categoría, venga la que venga
  if (t.tono && /^#[0-9a-fA-F]{6}$/.test(t.tono)) capa.firstChild.style.setProperty('--_tono', t.tono);
  visibles.add(t);
  raiz().append(capa);
  armar();
  if (t.hasta) {
    // cuenta atrás real (petición de TP): la línea dice cuánto queda y el aviso se va al acabar
    const linea = capa.querySelector('.toast__linea');
    cuenta = setInterval(() => {
      if (linea) linea.textContent = `${t.texto} · ${seg(t.hasta)} s`;
      if (t.hasta <= Date.now()) quitar();
    }, 1000);
  }
}

const seg = (hasta) => Math.max(0, Math.ceil((hasta - Date.now()) / 1000));

/**
 * toast({ tipo: 'ok'|'error'|'info'|'moneda', texto, cifra, accion: { rotulo, alPulsar, tecla? }, acciones: [a, b], duracion,
 *         canal: 'tp'|'susurro'|'clan'|'alianza'|<categoría de las reglas>, rotulo, tono, icono, nick, hasta, clave })
 * rotulo/tono/icono: nombre, color #RRGGBB y nodo de icono de una categoría que la web no conoce (reglas remotas).
 * Pila de 3; el cuarto espera. Con canal es un aviso de chat (cara, «Canal · nick» y una línea; con `hasta`, la línea
 * lleva la cuenta atrás y el aviso se va al llegar a cero). Un toast con la misma
 * `clave` que uno visible lo sustituye (p. ej. varios susurros seguidos del mismo jugador). Una acción con
 * tecla: 'si'|'no' se pulsa también con Alt+A / Alt+X (el aviso visible más reciente) y la pista sale en el aviso.
 * Devuelve { quitar }.
 */
export function toast({ tipo = 'info', texto, cifra, accion, acciones, duracion, canal, rotulo, tono, icono, nick, hasta, clave }) {
  const t = { tipo, texto, cifra, accion, acciones, duracion, canal, rotulo, tono, icono, nick, hasta, clave };
  if (clave) {
    for (const v of visibles) if (v.clave === clave && v.quitar) v.quitar();
    const i = cola.findIndex((c) => c.clave === clave);
    if (i >= 0) cola.splice(i, 1);
  }
  if (visibles.size >= MAXIMO) cola.push(t);
  else mostrar(t);
  return { quitar: () => { if (t.quitar) t.quitar(); else { const i = cola.indexOf(t); if (i >= 0) cola.splice(i, 1); } } };
}

/**
 * El jugador dijo que no en la pantalla de confirmación del juego (rasgo «confirmacion.nativa», error «cancelado»):
 * aviso neutro, no un error. Devuelve true si era eso (para encadenar: siCancelado(e) || toast({ … })).
 */
export function siCancelado(e) {
  if (!e || e.codigo !== 'cancelado') return false;
  toast({ tipo: 'info', texto: 'Cancelado: no se ha enviado.', clave: 'cancelado' });
  return true;
}
