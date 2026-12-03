// Único sitio que escucha keydown global (parte 02, apartado 6). Los módulos de destino registran
// sus atajos con registrar(); no ponen escuchas propias en document.
// También avisa al mod de cuántas capas hay y de si se está escribiendo: juego.capas { capas, editando }.

import * as capas from './capas.js';
import { RAIL } from './mapa.js';
import { accionRapida } from './ui/toast.js';

const atajos = [];
let juego = null;
let ultimo = '';
let alBuscar = null;
let irA = null;

function editando() {
  const a = document.activeElement;
  return !!a && (a.tagName === 'INPUT' || a.tagName === 'TEXTAREA' || a.isContentEditable);
}

function informar() {
  const estado = { capas: capas.cuantas(), editando: editando() };
  const firma = `${estado.capas}|${estado.editando}`;
  if (firma === ultimo || !juego) return;
  ultimo = firma;
  juego.enviar('juego.capas', estado);
}

function combinacion(e) {
  return [e.ctrlKey && 'ctrl', e.altKey && 'alt', e.shiftKey && 'mayus', e.key.toLowerCase()].filter(Boolean).join('+');
}

function alPulsar(e) {
  if (e.key === 'Escape') {
    if (capas.cerrarArriba()) e.preventDefault();
    return; // sin capas, Esc es del mod: cierra la app
  }
  if (e.ctrlKey && e.key.toLowerCase() === 'k') { e.preventDefault(); if (alBuscar) alBuscar(); return; }
  if (e.key === '/' && !editando() && !e.ctrlKey && !e.altKey) { e.preventDefault(); if (alBuscar) alBuscar(); return; }
  if (e.altKey && /^[1-7]$/.test(e.key)) {
    e.preventDefault();
    if (irA) irA([...RAIL, 'perfil'][Number(e.key) - 1]);
    return;
  }
  const c = combinacion(e);
  // Alt+A / Alt+X: «Aceptar / Rechazar aviso» sobre el aviso visible más reciente con esa acción (petición de TP,
  // invitación…), en cualquier sección; nunca escribiendo. Sin aviso, sigue a los atajos de la sección (el chat).
  const rapida = c === 'alt+a' ? 'si' : c === 'alt+x' ? 'no' : null;
  if (rapida && !editando() && accionRapida(rapida)) { e.preventDefault(); return; }
  for (const a of atajos) {
    if (a.combinacion === c && location.hash.startsWith(a.ruta) && !(editando() && c.length === 1)) {
      e.preventDefault();
      a.fn(e);
      return;
    }
  }
}

/** registrar('#/pc/cajas', 'arrowleft', fn) -> función para quitar el atajo (llamarla en desmontar). */
export function registrar(ruta, combinacionTecla, fn) {
  const a = { ruta, combinacion: combinacionTecla.toLowerCase(), fn };
  atajos.push(a);
  return () => atajos.splice(atajos.indexOf(a), 1);
}

export function iniciar({ puente, buscar, destino }) {
  juego = puente;
  alBuscar = buscar;
  irA = destino;
  document.addEventListener('keydown', alPulsar);
  document.addEventListener('focusin', informar);
  document.addEventListener('focusout', () => setTimeout(informar, 0));
  capas.alCambiar(informar);
  informar();
}
