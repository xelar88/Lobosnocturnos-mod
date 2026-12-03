// Chat · sala de espera «Has pedido entrar» (parte 06, apartado 6.5): para quien tiene el mod pero aún no es miembro
// aceptado. Tres pasos y la ilustración de espera (mientras no exista, el icono del clan). Al aceptarle, el worker
// le manda `dentro` sin reconectar y la pantalla cambia sola.

import { el, ico } from '../ui/dom.js';

export function salaDeEspera({ nick } = {}) {
  const paso = (hecho, titulo, texto) => el('li', { class: ['chat-espera__paso', hecho && 'chat-espera__paso--hecho'] },
    el('span', { class: 'chat-espera__marca' }, ico(hecho ? 'ok' : 'reintentar', 16)),
    el('span', { class: 'chat-espera__texto' }, el('strong', { class: 't-2', text: titulo }), el('span', { class: 't-1', text: texto })));
  return el('div', { class: 'chat-espera', role: 'status' },
    el('div', { class: 'estado__icono chat-espera__icono' }, ico('clan', 32)),
    el('h2', { class: 't-4', text: 'Has pedido entrar en el clan' }),
    el('p', { class: 'chat-espera__intro', text: `${nick ? `${nick}, tu` : 'Tu'} solicitud está en camino. Mientras tanto puedes usar Inicio y la Wiki.` }),
    el('ol', { class: 'chat-espera__pasos' },
      paso(true, 'Has instalado el mod', 'Lobos Nocturnos ya está en tu juego.'),
      paso(true, 'Tu solicitud está enviada', 'Los admins la han recibido.'),
      paso(false, 'Un admin te aceptará', 'Cuando lo haga, el chat se abrirá aquí solo, sin reiniciar.')));
}
