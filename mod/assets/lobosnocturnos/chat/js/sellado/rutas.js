// Página sellada · qué hacer con cada ruta en la página del jar (docs/rediseno/v3/23-chat-sellado.md, «Navegación»).
// El router de la web (js/router.js) sirve tal cual: cambia el hash y avisa. Aquí se decide:
//   - #/chat/…  (Clan, Alianza, Privados, una conversación) y #/funciones: se pintan aquí mismo, sin salir de la página
//     (pasar del chat a Funciones y al revés tampoco sale);
//   - cualquier otra (un perfil desde una tarjeta, Inicio, la tienda…): op app.ir {ruta} y el mod vuelve a la app
//     remota en esa ruta. Si el mod no puede, la página se queda donde estaba y lo dice.
// Sin DOM propio: montar, salirMal y volver los pone quien llama (js/sellado/carcasa.js), para poder probarlo.

export const INICIAL = '#/chat/clan';
/** Destinos (ids de js/mapa.js) que pinta la página sellada. */
export const DESTINOS = Object.freeze(['chat', 'funciones']);

/** ¿Es una ruta del chat? r = resultado de router.resolver(). */
export function esDelChat(r) {
  return !!(r && r.encontrado && r.destino && r.destino.id === 'chat');
}

/** ¿Es una ruta de Funciones? */
export function esDeFunciones(r) {
  return !!(r && r.encontrado && r.destino && r.destino.id === 'funciones');
}

/** ¿La pinta esta página (chat o Funciones)? */
export function esSellada(r) {
  return !!(r && r.encontrado && r.destino && DESTINOS.includes(r.destino.id));
}

/** Hash con el que arranca la página: el que trae; si no trae ninguno, el canal Clan. */
export function hashInicial(hash) {
  const h = String(hash || '');
  return h === '' || h === '#' || h === '#/' ? INICIAL : h;
}

/**
 * crearRutas({ juego, montar(r), volver(ruta), salirMal(ruta) }) -> { alCambiar(r, anterior), montada }
 *   montar(r):      pinta esa ruta (chat o Funciones)
 *   volver(ruta):   deja la dirección en la ruta sellada que había (sin paso de historial)
 *   salirMal(ruta): el mod no ha podido salir a la app (aviso al jugador)
 */
export function crearRutas({ juego, montar, volver, salirMal }) {
  let montada = null; // ruta sellada pintada ahora

  function alCambiar(r, anterior) {
    if (esSellada(r)) {
      if (r.ruta === montada) return; // vuelta atrás tras un app.ir fallido: ya está pintada
      montada = r.ruta;
      montar(r);
      return;
    }
    const atras = montada || (esSellada(anterior) ? anterior.ruta : INICIAL);
    const ruta = r && typeof r.ruta === 'string' ? r.ruta : '#/inicio';
    return juego.pedir('app.ir', { ruta }).then(() => true, () => {
      salirMal(ruta);
      volver(atras);
      return false;
    });
  }

  return {
    alCambiar,
    get montada() { return montada; },
  };
}
