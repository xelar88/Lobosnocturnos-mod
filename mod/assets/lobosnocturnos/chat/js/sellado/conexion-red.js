// Chat sellado · sustituto de js/chat/conexion-red.js en el paquete del jar (docs/rediseno/v3/23-chat-sellado.md).
// La página sellada no tiene red: el adjunto lo sube el mod (op chat.adjuntar, botón Adjuntar o soltar el archivo sobre
// la ventana del juego, eventos «adjunto»); pegar o arrastrar a la página no puede subir nada y lo dice.

export function clanFalso() {
  throw new Error('chat sellado: sin banco de pruebas');
}

export const MENSAJE_SUBIDA = 'en el juego, usa el botón Adjuntar o suelta el archivo sobre la ventana';

/** Misma forma que la de la web ({ promesa, cancelar }), siempre rechazada con codigo 'sellado'. */
export function subirRed() {
  const promesa = Promise.reject({ codigo: 'sellado', mensaje: MENSAJE_SUBIDA });
  promesa.catch(() => {}); // si nadie la escucha, que no salga como «sin capturar»
  return { promesa, cancelar: () => {} };
}

export const urlMedioFalso = () => null;
