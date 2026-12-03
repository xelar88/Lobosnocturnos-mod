// Chat sellado (docs/rediseno/v3/23-chat-sellado.md): ¿el jar instalado sirve el chat desde dentro?
// El mod lo anuncia en capacidades como rasgo «chat.sellado» (o, por si acaso, como op). Puro: sin DOM ni red.

/** true si estamos en la página sellada del jar (js/sellado/marca.js pone la bandera antes que ningún módulo). */
export const enSellado = () => globalThis.LOBOS_SELLADO === true;

/** ¿Anuncia el mod el chat sellado? juego = cliente de js/juego.js (o cualquier cosa con .capacidades). */
export function chatSellado(juego) {
  const c = juego && juego.capacidades;
  if (!c || typeof c !== 'object') return false;
  if (Array.isArray(c.rasgos) && c.rasgos.includes('chat.sellado')) return true;
  return !!(c.ops && c.ops['chat.sellado']);
}

/** Web remota (lobosmon.es) dentro de un juego con chat sellado: ya no le llegan textos de susurros, solo contadores. */
export const remotoSinSusurros = (juego) => !enSellado() && chatSellado(juego);

/**
 * ¿Anuncia el mod que Funciones (#/funciones) también va en la página sellada? Rasgo «funciones.selladas»: allí los
 * comandos fijos de Funciones salen sin la pantalla de confirmación. Sin el rasgo (jar de antes), Funciones es de la web.
 */
export function funcionesSelladas(juego) {
  const c = juego && juego.capacidades;
  return !!(c && typeof c === 'object' && Array.isArray(c.rasgos) && c.rasgos.includes('funciones.selladas'));
}
