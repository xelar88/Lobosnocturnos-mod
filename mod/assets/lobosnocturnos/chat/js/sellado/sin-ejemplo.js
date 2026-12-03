// Chat sellado (sin-ejemplo.js) · sustituto de js/juego-falso.js y js/chat/falso.js en el paquete del jar (servidor-medios/sellar-chat.py
// cambia esos imports por este archivo). La página sellada nunca es el banco de pruebas: si algo llegara a pedir el mod
// simulado, falla en claro en vez de inventarse datos.

const NO = () => { throw new Error('chat sellado: sin mod simulado ni datos de ejemplo'); };

export const crearModFalso = NO;
export const capacidadesDe = NO;
export const MEDIOS_FALSOS = Object.freeze({});
export class SocketFalso { constructor() { NO(); } }
export const atajosConsola = Object.freeze({});
