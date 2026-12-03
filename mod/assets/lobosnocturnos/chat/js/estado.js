// Componente de estado (parte 02, apartado 8; aspecto en la parte 03, apartado 3.11).
// Ningún destino escribe a mano un «no hay nada» ni un «cargando»: llama a pintar().

import { el, ico, vaciar } from './ui/dom.js';
import { boton } from './ui/boton.js';

// Lista cerrada de tipos y el icono que llevan mientras no existan las ilustraciones (parte 04).
// `vacio` y `primera-vez` usan el icono del destino, que pasa quien llama.
export const TIPOS = {
  cargando: null,
  vacio: 'info',
  'primera-vez': 'info',
  'sin-resultados': 'buscar',
  'sin-conexion': 'reintentar',
  'sin-sesion': 'candado',
  'sin-clan': 'clan',
  'fuera-del-juego': 'pc',
  'sin-foto': 'foto',
  'no-encontrado': 'buscar',
  error: 'error',
};

/** Esqueleto con la forma del contenido: 'filas' | 'texto'. Sin animación de brillo. */
export function esqueleto(forma = 'filas', n = 4) {
  const caja = el('div', { class: 'esqueleto', 'aria-hidden': 'true' });
  if (forma === 'texto') caja.append(el('div', { class: 'esq esq--titulo' }));
  for (let i = 0; i < n; i++) {
    caja.append(el('div', { class: ['esq', forma === 'filas' ? 'esq--fila' : i === n - 1 && 'esq--corta'] }));
  }
  return caja;
}

/**
 * pintar(raiz, { tipo, titulo, texto, sobre, icono, accion: { rotulo, icono, href, alPulsar }, compacto })
 * Ocupa el sitio del contenido, nunca toda la ventana. La acción es siempre secundaria:
 * el primario de la pantalla, si lo hay, es de la vista.
 */
export function pintar(raiz, { tipo = 'vacio', titulo, texto, sobre, icono, accion, compacto = false } = {}) {
  if (!(tipo in TIPOS)) throw new Error(`estado desconocido: ${tipo}`);
  vaciar(raiz);
  if (tipo === 'cargando') {
    raiz.append(el('div', { class: 'estado estado--cargando', role: 'status', 'aria-label': 'Cargando' }, esqueleto('filas', 4)));
    return raiz;
  }
  raiz.append(el('div', { class: ['estado', `estado--${tipo}`, compacto && 'estado--compacto'], role: tipo === 'error' ? 'alert' : 'status' },
    el('div', { class: 'estado__icono' }, ico(icono || TIPOS[tipo], 32)),
    sobre ? el('p', { class: 'estado__sobre t-1', text: sobre }) : null,
    titulo ? el('h2', { class: 'estado__titulo t-4', text: titulo }) : null,
    texto ? el('p', { class: 'estado__texto', text: texto }) : null,
    accion ? el('div', { class: 'estado__accion' }, boton({ variante: 'secundario', ...accion })) : null));
  return raiz;
}
