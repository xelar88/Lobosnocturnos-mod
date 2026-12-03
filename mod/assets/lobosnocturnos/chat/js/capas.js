// Pila de capas (diálogos, panel de avisos, y más adelante paleta y visor).
// Única fuente de «cuántas capas hay»: teclas.js la lee para Esc y para avisar al mod (juego.capas).

import { tocar } from './ui/ajustes-web.js';

const pila = [];
const oyentes = new Set();
const ENFOCABLES = 'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), summary, [tabindex]:not([tabindex="-1"])';

function raiz() {
  return document.getElementById('capas') || document.body;
}

function avisar() {
  for (const fn of oyentes) fn(pila.length);
}

function atrapar(e, nodo) {
  if (e.key !== 'Tab') return;
  const lista = [...nodo.querySelectorAll(ENFOCABLES)].filter((n) => n.offsetParent !== null && n.tabIndex >= 0);
  if (!lista.length) { e.preventDefault(); return; }
  // con el foco en la propia capa (o en algo que no está en la lista), Tab no se escapa al fondo
  const i = lista.indexOf(document.activeElement);
  if (e.shiftKey && i <= 0) { e.preventDefault(); lista[lista.length - 1].focus(); }
  else if (!e.shiftKey && (i < 0 || i === lista.length - 1)) { e.preventDefault(); lista[0].focus(); }
}

/**
 * abrir({ nodo, alCerrar, firme, foco })
 * nodo = elemento completo de la capa (velo incluido si lo lleva). Devuelve la función que la cierra.
 * El foco queda atrapado dentro y, al cerrar, vuelve a quien la abrió.
 */
export function abrir({ nodo, alCerrar, firme = false, foco }) {
  const capa = { nodo, alCerrar, firme, anterior: document.activeElement };
  nodo.addEventListener('keydown', (e) => atrapar(e, nodo));
  raiz().append(nodo);
  pila.push(capa);
  const destino = foco || nodo.querySelector('[data-foco]') || nodo.querySelector(ENFOCABLES);
  if (destino) destino.focus();
  tocar('abrir');
  avisar();
  return () => cerrar(capa);
}

function cerrar(capa) {
  const i = pila.indexOf(capa);
  if (i < 0) return;
  pila.splice(i, 1);
  capa.nodo.remove();
  if (capa.anterior && document.contains(capa.anterior)) capa.anterior.focus();
  if (capa.alCerrar) capa.alCerrar();
  tocar('cerrar');
  avisar();
}

/** Cierra la capa de arriba (Esc). Devuelve false si no había ninguna. */
export function cerrarArriba() {
  if (!pila.length) return false;
  cerrar(pila[pila.length - 1]);
  return true;
}

export function cuantas() {
  return pila.length;
}

export function alCambiar(fn) {
  oyentes.add(fn);
  return () => oyentes.delete(fn);
}
