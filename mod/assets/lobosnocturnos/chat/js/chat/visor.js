// Chat · visor de imagen y vídeo a pantalla completa (parte 06, apartado 4.6). Imagen a tamaño real con zoom por
// rueda (pasos fijos por clase, sin estilos en línea), vídeo con controles; Esc cierra (capa); las flechas pasan al
// medio anterior o siguiente del canal. Sin botón de descargar: los archivos caducan a los 30 días.

import { el } from '../ui/dom.js';
import { boton } from '../ui/boton.js';
import * as capas from '../capas.js';
import { urlMedio } from './conexion.js';

const ZOOM = [1, 1.5, 2, 3];

/** abrirVisor(medios: [{ id, tipo, autor }], indice) */
export function abrirVisor(medios, indice) {
  if (!Array.isArray(medios) || !medios.length) return () => {};
  let i = Math.max(0, Math.min(medios.length - 1, indice));
  let zoom = 0;
  const marco = el('div', { class: 'visor__marco', 'data-zoom': '0' });
  const pieTexto = el('span', { class: 'visor__pie-texto t-1' });
  const contador = el('span', { class: 'visor__contador t-1 cifra' });
  const anterior = boton({ variante: 'icono', icono: 'atras', etiqueta: 'Anterior', clase: 'visor__ant', alPulsar: () => ir(-1) });
  const siguiente = boton({ variante: 'icono', icono: 'adelante', etiqueta: 'Siguiente', clase: 'visor__sig', alPulsar: () => ir(1) });
  let cerrar = () => {};
  const caja = el('div', { class: 'visor', role: 'dialog', 'aria-modal': 'true', 'aria-label': 'Visor de archivos' },
    el('header', { class: 'visor__cab' }, contador, el('span', { class: 'visor__hueco' }),
      boton({ variante: 'icono', icono: 'cerrar', etiqueta: 'Cerrar el visor', alPulsar: () => cerrar() })),
    el('div', { class: 'visor__centro' }, anterior, marco, siguiente),
    el('footer', { class: 'visor__pie' }, pieTexto));

  function pintar() {
    const m = medios[i];
    zoom = 0;
    marco.setAttribute('data-zoom', '0');
    let nodo;
    if (m.tipo === 'video') {
      nodo = el('video', { class: 'visor__medio', src: urlMedio(m.id, 'video.webm'), poster: urlMedio(m.id, 'poster.webp'), controls: true, autoplay: true, preload: 'metadata', playsinline: true });
    } else {
      nodo = el('img', { class: 'visor__medio', src: urlMedio(m.id, 'img.webp'), alt: m.autor ? `Imagen de ${m.autor}` : 'Imagen', draggable: 'false' });
      let intento = 0;
      nodo.addEventListener('error', () => {
        intento += 1;
        if (intento === 1) nodo.src = urlMedio(m.id, 'img.png');
        else marco.replaceChildren(el('p', { class: 'visor__roto', text: 'Este archivo ya no está (duran 30 días).' }));
      });
    }
    marco.replaceChildren(nodo);
    contador.textContent = medios.length > 1 ? `${i + 1} de ${medios.length}` : '';
    pieTexto.textContent = `${m.autor ? `${m.autor} · ` : ''}Los archivos del chat se borran a los 30 días.`;
    anterior.disabled = i === 0;
    siguiente.disabled = i === medios.length - 1;
  }
  function ir(d) {
    const j = i + d;
    if (j < 0 || j >= medios.length) return;
    i = j;
    pintar();
  }
  marco.addEventListener('wheel', (e) => {
    if (medios[i].tipo === 'video') return;
    e.preventDefault();
    zoom = Math.max(0, Math.min(ZOOM.length - 1, zoom + (e.deltaY < 0 ? 1 : -1)));
    marco.setAttribute('data-zoom', String(zoom));
  }, { passive: false });
  caja.addEventListener('keydown', (e) => {
    if (e.key === 'ArrowLeft') { e.preventDefault(); ir(-1); }
    else if (e.key === 'ArrowRight') { e.preventDefault(); ir(1); }
  });
  const velo = el('div', { class: 'velo visor-velo' }, caja);
  velo.addEventListener('mousedown', (e) => { if (e.target === velo || e.target.classList.contains('visor__centro')) cerrar(); });
  pintar();
  cerrar = capas.abrir({ nodo: velo, foco: caja.querySelector('.visor__cab .btn') });
  return cerrar;
}
