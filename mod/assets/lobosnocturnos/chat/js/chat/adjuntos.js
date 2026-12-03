// Chat · adjuntar dentro de MCEF (parte 06, apartado 4.6). Cuatro vías; las seguras primero:
//   4  op chat.adjuntar: el mod abre el selector del sistema y sube desde Java (eventos `adjunto`)
//   4b soltar el archivo sobre la ventana del juego (también llega como eventos `adjunto`)
//   2  botón con <input type="file"> (fuera del juego, o si el mod no tiene chat.adjuntar)
//   1  pegar con Ctrl+V y 3 arrastrar a la página (se activan siempre; si MCEF no los deja, no pasa nada)
// Uno por mensaje. Comprobación antes de subir (60 MB, imagen o vídeo), progreso real y cancelar hasta enviar.

import { el } from '../ui/dom.js';
import { archivoValido } from './texto.js';
import { subir } from './conexion.js';

/**
 * crearAdjuntos({ juego: juegoChat, alCambiar(estado) })
 * estado: null | { nombre, peso, tipo: 'imagen'|'video', vista (url local o null), progreso, listo: {id,tipo,w,h,dur} | null,
 *                  error: texto | null, via }
 */
export function crearAdjuntos({ juego, alCambiar }) {
  let estado = null;
  let tarea = null;
  let vistaUrl = null;
  const entrada = el('input', { type: 'file', accept: 'image/png,image/jpeg,image/webp,image/gif,image/bmp,video/mp4,video/quicktime,video/webm,video/x-matroska', hidden: true });

  const poner = (e) => { estado = e; alCambiar(estado); };
  const soltarVista = () => { if (vistaUrl) { URL.revokeObjectURL(vistaUrl); vistaUrl = null; } };

  function desdeArchivo(archivo, via) {
    if (!archivo) return;
    const fallo = archivoValido(archivo);
    if (tarea) tarea.cancelar();
    soltarVista();
    const tipo = /^video\//.test(archivo.type) || /\.(mp4|mov|mkv|webm)$/i.test(archivo.name) ? 'video' : 'imagen';
    if (fallo) { poner({ nombre: archivo.name, peso: archivo.size, tipo, vista: null, progreso: 0, listo: null, error: fallo, via }); return; }
    vistaUrl = tipo === 'imagen' ? URL.createObjectURL(archivo) : null;
    poner({ nombre: archivo.name, peso: archivo.size, tipo, vista: vistaUrl, progreso: 0, listo: null, error: null, via });
    tarea = subir(archivo, { alProgreso: (p) => { if (estado && !estado.listo) poner({ ...estado, progreso: p }); } });
    const mia = tarea;
    tarea.promesa.then((r) => {
      if (tarea !== mia) return;
      tarea = null;
      poner({ ...estado, progreso: 100, listo: r });
    }).catch((err) => {
      if (tarea !== mia) return;
      tarea = null;
      if (err && err.codigo === 'cancelado') return;
      poner({ ...estado, error: err && err.codigo === 'permiso' ? 'Sin permiso para subir: abre la app desde el juego.' : `No se ha podido subir${err && err.mensaje ? `: ${err.mensaje}` : '.'}` });
    });
  }

  // vía 4 y 4b: el juego sube y avisa con eventos `adjunto`
  const quitarEv = juego.on((ev) => {
    if (ev.tipo !== 'adjunto') return;
    const d = ev.datos;
    // lo que sube el juego manda: una subida del navegador a medias se cancela, y un error o un «listo» anterior
    // no se arrastran a la subida nueva (antes se quedaba el error pegado y Enviar apagado)
    if ((d.estado === 'subiendo' || d.estado === 'listo') && tarea) { tarea.cancelar(); tarea = null; }
    if (d.estado === 'subiendo') {
      if (!estado || estado.via !== 'juego' || estado.error || estado.listo) { soltarVista(); poner({ nombre: 'Archivo del juego', peso: 0, tipo: 'imagen', vista: null, progreso: 0, listo: null, error: null, via: 'juego' }); }
      poner({ ...estado, progreso: Math.max(0, Math.min(100, Number(d.progreso) || 0)) });
    } else if (d.estado === 'listo' && /^[0-9a-f]{12}$/.test(d.id || '')) {
      const tipo = d.tipo === 'video' ? 'video' : 'imagen';
      poner({ ...(estado || { nombre: 'Archivo del juego', peso: 0, vista: null, via: 'juego' }), tipo, progreso: 100, error: null,
        listo: { id: d.id, tipo, w: Number(d.w) || null, h: Number(d.h) || null, dur: Number(d.dur) || undefined } });
    } else if (d.estado === 'error') {
      poner({ ...(estado || { nombre: 'Archivo del juego', peso: 0, tipo: 'imagen', vista: null, via: 'juego', progreso: 0, listo: null }),
        error: `No se ha podido subir${typeof d.motivo === 'string' ? `: ${d.motivo.slice(0, 80)}` : '.'}` });
    }
  });

  entrada.addEventListener('change', () => { desdeArchivo(entrada.files && entrada.files[0], 'boton'); entrada.value = ''; });

  return {
    entrada,
    get estado() { return estado; },
    /** Botón Adjuntar: vía 4 dentro del juego si el mod la tiene; si no, el selector del navegador. */
    elegir() {
      if (juego.p.dentro && juego.p.tiene('chat.adjuntar')) {
        juego.p.pedir('chat.adjuntar', {}).catch((err) => poner({ nombre: 'Archivo del juego', peso: 0, tipo: 'imagen', vista: null, progreso: 0, listo: null, via: 'juego',
          error: err && err.codigo === 'limite' ? 'Espera un momento antes de adjuntar otro.' : 'El juego no ha podido abrir el selector.' }));
        return;
      }
      entrada.click();
    },
    desdeArchivo,
    cancelar() {
      if (tarea) { tarea.cancelar(); tarea = null; }
      soltarVista();
      poner(null);
    },
    /** Tras enviar: se suelta sin cancelar la subida (ya terminó). */
    vaciar() { soltarVista(); estado = null; alCambiar(null); },
    desmontar() { quitarEv(); if (tarea) tarea.cancelar(); soltarVista(); },
  };
}
