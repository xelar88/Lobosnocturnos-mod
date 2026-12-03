// Chat · notas privadas del clan (repaso 18, fallo 23). Los /msg del servidor solo llegan con los dos dentro de
// DiosesMon; para un miembro que no está, la nota se guarda en el worker y la lee al abrir la app (30 días, 30 notas).
//   abrirDejarNota(nick, clanF)       diálogo con el cuadro de texto y «Dejar mensaje»
//   crearBandejaNotas(clanF, opc)     franja sobre la lista, en cualquier canal, con las notas que te han dejado

import { el, ico, vaciar } from '../ui/dom.js';
import { boton, cargando } from '../ui/boton.js';
import { cara } from '../ui/jugador.js';
import { toast } from '../ui/toast.js';
import * as capas from '../capas.js';
import { haceCuanto, limpiar, MAX } from './texto.js';

const ERRORES = {
  'no miembro': 'Solo se pueden dejar mensajes a miembros del clan.',
  limite: 'Has dejado muchos mensajes seguidos: espera un minuto.',
  'sin-conexion': 'Sin conexión con el clan: prueba en un momento.',
  'sin-respuesta': 'El clan no ha contestado: prueba otra vez.',
};

/** ¿Se puede dejar una nota ahora? Hace falta el chat del clan dentro y el worker nuevo (v2). */
export function puedeDejarNota(clanF) {
  return !!clanF && clanF.estado === 'dentro' && !!clanF.v2 && typeof clanF.dejarNota === 'function';
}

/** Diálogo para dejar una nota a un miembro. Devuelve la función que lo cierra. */
export function abrirDejarNota(nick, clanF, { alHecho } = {}) {
  const area = el('textarea', { class: 'campo__entrada chat-nota__texto', rows: 4, maxlength: MAX.clan, 'data-foco': '',
    placeholder: `Escribe a ${nick}…`, 'aria-label': `Mensaje para ${nick}` });
  const cuenta = el('span', { class: 'chat-nota__cuenta t-1 cifra', 'aria-live': 'polite' });
  const enviar = boton({ variante: 'primario', icono: 'chat', rotulo: 'Dejar mensaje', deshabilitado: true });
  const pintarCuenta = () => {
    const n = limpiar(area.value, MAX.clan).length;
    cuenta.textContent = `${n} / ${MAX.clan}`;
    enviar.disabled = !n;
  };
  let cerrar = () => {};
  const mandar = () => {
    const texto = limpiar(area.value, MAX.clan);
    if (!texto || enviar.getAttribute('aria-busy')) return;
    cargando(enviar, true);
    clanF.dejarNota(nick, texto)
      .then((r) => { cerrar(); toast({ tipo: 'ok', texto: `Mensaje dejado a ${r.a}: lo leerá al abrir la app.` }); if (alHecho) alHecho(); })
      .catch((e) => toast({ tipo: 'error', texto: ERRORES[e && e.codigo] || 'No se ha podido dejar el mensaje.' }))
      .finally(() => cargando(enviar, false));
  };
  area.addEventListener('input', pintarCuenta);
  area.addEventListener('keydown', (e) => { if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); mandar(); } });
  enviar.addEventListener('click', mandar);
  pintarCuenta();
  const caja = el('div', { class: 'dialogo dialogo--pedir', role: 'dialog', 'aria-modal': 'true', 'aria-label': `Dejar mensaje a ${nick}` },
    el('div', { class: 'dialogo__cuerpo' },
      el('header', { class: 'dialogo__cab' },
        el('h2', { class: 'dialogo__titulo t-4 elipsis', text: `Dejar mensaje a ${nick}` }),
        boton({ variante: 'icono', icono: 'cerrar', etiqueta: 'Cerrar', alPulsar: () => cerrar() })),
      el('div', { class: 'dialogo__texto chat-nota' },
        el('p', { class: 't-2', text: `${nick} no está en DiosesMon. Lo leerá en la app del clan la próxima vez que entre. Solo lo lee ese jugador.` }),
        el('label', { class: 'campo' }, area), cuenta),
      el('footer', { class: 'dialogo__pie' }, boton({ variante: 'fantasma', rotulo: 'Cancelar', alPulsar: () => cerrar() }), enviar)));
  const velo = el('div', { class: 'velo' }, el('div', { class: 'capa capa--2' }, caja));
  velo.addEventListener('mousedown', (e) => { if (e.target === velo) cerrar(); });
  cerrar = capas.abrir({ nodo: velo, foco: area });
  return cerrar;
}

/**
 * crearBandejaNotas(clanF, { alVerTarjeta(nick) }) -> { nodo, pintar(), desmontar() }
 * Franja fija sobre la lista, solo si hay notas: cara, quién, cuándo y el texto; «Responder» (otra nota) y «Leído».
 */
export function crearBandejaNotas(clanF, { alVerTarjeta } = {}) {
  const lista = el('ul', { class: 'chat-notas__lista' });
  const todas = boton({ variante: 'fantasma', rotulo: 'Marcar todo leído', clase: 'chat-notas__todas',
    alPulsar: () => clanF.leerNotas(clanF.notas.map((x) => x.id)) });
  const nodo = el('section', { class: 'chat-notas', role: 'region', 'aria-label': 'Mensajes que te han dejado', hidden: true },
    el('header', { class: 'chat-notas__cab' },
      el('span', { class: 'chat-notas__titulo t-1' }, ico('chat', 20), el('span', { class: 'chat-notas__rotulo' })), todas),
    lista);

  function pintar() {
    const notas = clanF.notas || [];
    nodo.hidden = !notas.length;
    if (!notas.length) return;
    nodo.querySelector('.chat-notas__rotulo').textContent = notas.length === 1 ? 'Te han dejado un mensaje' : `Te han dejado ${notas.length} mensajes`;
    todas.hidden = notas.length < 2;
    vaciar(lista).append(...notas.slice().sort((a, b) => a.ts - b.ts).map((n) => {
      const responder = boton({ variante: 'secundario', rotulo: 'Responder', clase: 'chat-notas__accion',
        alPulsar: () => abrirDejarNota(n.de, clanF, { alHecho: () => clanF.leerNotas([n.id]) }) });
      responder.prepend(ico('responder', 16, { hoja: 'chat' }));
      const leido = boton({ variante: 'fantasma', icono: 'ok', rotulo: 'Leído', clase: 'chat-notas__accion', alPulsar: () => clanF.leerNotas([n.id]) });
      const quien = el('button', { class: 'chat-notas__quien', type: 'button', 'aria-label': `Ver tarjeta de ${n.de}`,
        on: { click: () => alVerTarjeta && alVerTarjeta(n.de) } }, cara(n.de, { talla: 40 }));
      return el('li', { class: 'chat-notas__op' }, quien,
        el('div', { class: 'chat-notas__texto' },
          el('p', { class: 'chat-notas__de t-2' }, el('strong', { text: n.de }), ` · ${haceCuanto(n.ts)}`),
          el('p', { class: 'chat-notas__msg', text: n.texto })),
        el('div', { class: 'chat-notas__acciones' }, responder, leido));
    }));
  }

  const quitar = clanF.on((ev) => {
    if (ev.tipo === 'notas') {
      pintar();
      for (const n of ev.nuevas || []) toast({ tipo: 'info', texto: `${n.de} te ha dejado un mensaje.`, clave: `nota:${n.id}` });
    }
  });
  pintar();
  return { nodo, pintar, desmontar: quitar };
}
