// Chat · lista de mensajes (parte 06, apartado 4.3): agrupado, separadores de día, línea «Nuevos mensajes» en el
// primer no leído al entrar, botón de bajar con contador, historial antiguo al llegar arriba (sin saltos: se
// conserva la distancia al final) y un único oyente de clics para todas las burbujas (data-accion).
// Las burbujas se apilan desde abajo (CSS: .chat-lista en columna y .chat-lista__burbujas con margin-top:auto).
// Teclado: desde la lista, ↑ entra en el último mensaje; con un mensaje enfocado, ↑ ↓ Inicio Fin se mueven, R responde,
// M manda un mensaje privado, T pide TP, C copia, Intro abre sus acciones, Shift+F10 o la tecla Menú abre el menú
// (también con clic derecho) y Esc vuelve a la lista.

import { el, ico, vaciar } from '../ui/dom.js';
import { pintar as pintarEstado } from '../estado.js';
import { agrupar, rotuloDia, teNombra } from './texto.js';
import { burbuja } from './burbuja.js';
import { cargar as cargarEmojis } from './emojis.js';

const CERCA = 96; // px del final que cuentan como «abajo»

/**
 * crearLista({ fuente, yo, canal, vacio: { titulo, texto }, alAccion(accion, msg, boton, evento), juegoDe(msg) })
 * juegoDe(msg) -> { susurrar, tp }: si se ofrecen Mensaje privado y Pedir TP con el autor.
 * aLaVista() -> la app se ve (dentro del juego, la pantalla del receptor abierta): sin ella no se marca nada leído.
 * -> { nodo, desmontar(), bajar(), resaltar(id), abajo() }
 */
export function crearLista({ fuente, yo, canal, vacio, alAccion, juegoDe, aLaVista }) {
  const hilo = fuente.hilo;
  const burbujas = el('div', { class: 'burbujas chat-lista__burbujas', role: 'log', 'aria-live': 'polite', 'aria-relevant': 'additions' });
  const tope = el('p', { class: 'chat-lista__tope t-1', hidden: true });
  const caja = el('div', { class: 'chat-lista', tabindex: '0', 'aria-label': 'Mensajes' }, tope, burbujas);
  const contador = el('span', { class: 'contador', hidden: true });
  const bajarBtn = el('button', { class: 'btn btn--secundario chat-lista__bajar', type: 'button', 'aria-label': 'Ir al último mensaje', hidden: true },
    ico('bajar', 16, { hoja: 'chat' }), contador);
  const nodo = el('div', { class: 'chat-lista-caja' }, caja, bajarBtn);
  let sinVer = 0;
  let lineaNuevos = null;
  let primeraVez = true;
  let leidoAlEntrar = null; // lo leído al pintar por primera vez con datos (la línea «Nuevos mensajes» va ahí)
  // Alianza y Privados no guardan la hora de lo leído, pero sí cuántos hay sin leer: la línea va antes de esos
  let sinLeerAlEntrar = canal !== 'clan' && typeof fuente.noLeidos === 'function' ? Number(fuente.noLeidos()) || 0 : 0;
  const quitar = [];

  const abajo = () => caja.scrollHeight - caja.scrollTop - caja.clientHeight < CERCA;
  // «Pegado» (1-dic-2026): al entrar, la lista se queda abajo aunque luego crezca (llegan los mensajes, las imágenes,
  // los emojis…) hasta que el jugador sube él mismo. Así nunca se abre arriba del todo.
  let pegado = true;
  const bajar = () => { pegado = true; caja.scrollTop = caja.scrollHeight; sinVer = 0; pintarBajar(); };
  // corre fn ya si la lista tiene alto; si no (aún fuera de la página), en los próximos fotogramas, hasta 40
  function cuandoTengaAlto(fn, intentos = 40) {
    if (caja.isConnected && caja.clientHeight > 0) { fn(); return; }
    if (intentos > 0 && typeof requestAnimationFrame === 'function') requestAnimationFrame(() => cuandoTengaAlto(fn, intentos - 1));
    else fn();
  }
  const visible = () => document.visibilityState !== 'hidden' && (!aLaVista || aLaVista());

  function pintarBajar() {
    bajarBtn.hidden = abajo();
    contador.hidden = sinVer === 0;
    contador.textContent = sinVer > 99 ? '99+' : String(sinVer);
  }

  function opciones(msg, seguido) {
    return { yo, seguido, canal, capacidades: fuente.capacidades, mencion: teNombra(msg, yo), juego: juegoDe ? juegoDe(msg) : {} };
  }

  function separador(msg) {
    return el('div', { class: 'chat-dia', role: 'separator' },
      el('span', { class: 'chat-dia__texto t-1', text: rotuloDia(msg.ts) + (msg.antiguo ? ' · Historial' : '') }));
  }

  function pintarTodo({ conservar } = {}) {
    const desdeAbajo = caja.scrollHeight - caja.scrollTop;
    // si el foco estaba en un mensaje, vuelve a él tras repintar (si no, se iba al cuerpo de la página)
    const enfocado = burbujas.contains(document.activeElement) ? document.activeElement.closest('.burbuja') : null;
    const idFoco = enfocado && enfocado === document.activeElement ? enfocado.dataset.id : null;
    vaciar(burbujas);
    lineaNuevos = null;
    if (!hilo.cargado) {
      burbujas.append(el('div', { class: 'chat-esqueleto', 'aria-hidden': 'true' },
        [0, 1, 2, 3, 4, 5].map((i) => el('div', { class: ['chat-esqueleto__b', i % 3 === 2 && 'chat-esqueleto__b--corta'] },
          el('span', { class: 'esq chat-esqueleto__cara' }), el('span', { class: 'esq chat-esqueleto__texto' })))));
      tope.hidden = true;
      return;
    }
    if (!hilo.mensajes.length) {
      const hueco = el('div', { class: 'chat-lista__vacio' });
      pintarEstado(hueco, { tipo: 'vacio', icono: 'chat', titulo: vacio.titulo, texto: vacio.texto });
      burbujas.append(hueco);
      tope.hidden = true;
      return;
    }
    if (leidoAlEntrar === null) leidoAlEntrar = fuente.leido || 0;
    const frag = document.createDocumentFragment();
    const desdeNuevo = canal !== 'clan' && sinLeerAlEntrar > 0 ? Math.max(0, hilo.mensajes.length - sinLeerAlEntrar) : -1;
    let i = -1;
    for (const { msg, nuevoDia, seguido } of agrupar(hilo.mensajes)) {
      i++;
      let trasLinea = false;
      if (nuevoDia) frag.append(separador(msg));
      const nuevoAqui = canal === 'clan' ? (!msg.propio && msg.ts > leidoAlEntrar && leidoAlEntrar) : (i === desdeNuevo);
      if (primeraVez && !lineaNuevos && nuevoAqui) {
        lineaNuevos = el('div', { class: 'chat-nuevos', role: 'separator' }, el('span', { class: 'chat-nuevos__texto t-1', text: 'Nuevos mensajes' }));
        frag.append(lineaNuevos);
        trasLinea = true;
      }
      frag.append(burbuja(msg, opciones(msg, seguido && !trasLinea)));
    }
    burbujas.append(frag);
    pintarTope();
    // 1-dic-2026: al entrar (o cambiar de pestaña) se va SIEMPRE a lo último; lo no leído queda marcado con la línea.
    // La lista se pinta antes de estar en la página (alto 0): el salto se repite cuando ya tiene alto.
    if (conservar) caja.scrollTop = caja.scrollHeight - desdeAbajo;
    else cuandoTengaAlto(() => { bajar(); leerSiToca(); }); // entrar abajo cuenta como leído (Alianza y Privados también)
    primeraVez = false;
    sinLeerAlEntrar = 0;
    pintarBajar();
    if (idFoco) {
      const n = burbujas.querySelector(`#msg-${CSS.escape(idFoco)}`);
      if (n) { n.setAttribute('tabindex', '0'); n.focus({ preventScroll: true }); } else caja.focus({ preventScroll: true });
    }
  }

  function pintarTope() {
    tope.hidden = canal !== 'clan';
    if (fuente.v2 === false) tope.textContent = 'Últimas 48 horas. Los días anteriores llegan con la próxima actualización del servidor del clan.';
    else tope.textContent = hilo.hayMas ? 'Sube para ver días anteriores' : 'Principio del historial guardado (30 días)';
  }

  function ultimoNodo() {
    const n = burbujas.lastElementChild;
    return n && n.classList.contains('burbuja') ? n : null;
  }

  function anadir(msg) {
    const estaba = abajo();
    if (burbujas.querySelector('.chat-lista__vacio, .chat-esqueleto')) { pintarTodo(); return; }
    const lista = hilo.mensajes;
    const i = lista.indexOf(msg);
    const ant = lista[i - 1];
    const nuevoDia = !ant || new Date(ant.ts).toDateString() !== new Date(msg.ts).toDateString();
    const seguido = !!ant && !nuevoDia && ant.autor === msg.autor && msg.ts - ant.ts < 5 * 60000 && !msg.resp && !!ultimoNodo();
    if (nuevoDia) burbujas.append(separador(msg));
    burbujas.append(burbuja(msg, opciones(msg, seguido)));
    if (estaba || msg.propio) bajar();
    else { sinVer += 1; pintarBajar(); }
  }

  function cambiar(msg, antes) {
    const viejo = burbujas.querySelector(`#msg-${CSS.escape(antes || msg.id)}`);
    if (!viejo) return;
    const estaba = abajo();
    const nuevo = burbuja(msg, opciones(msg, viejo.classList.contains('burbuja--seguida')));
    if (viejo.classList.contains('es-abierta')) nuevo.classList.add('es-abierta');
    const teniaFoco = viejo === document.activeElement;
    nuevo.setAttribute('tabindex', viejo.getAttribute('tabindex') || '-1');
    viejo.replaceWith(nuevo);
    if (teniaFoco) nuevo.focus({ preventScroll: true });
    if (estaba) bajar();
  }

  quitar.push(hilo.on((ev) => {
    if (ev.tipo === 'todo') pintarTodo();
    else if (ev.tipo === 'nuevo') { if (ev.alFinal) anadir(ev.msg); else pintarTodo({ conservar: true }); }
    else if (ev.tipo === 'cambia') cambiar(ev.msg, ev.antes);
    else if (ev.tipo === 'antiguos') { pintarTodo({ conservar: true }); cargandoMas = false; }
    // al quitar uno se repinta: así no quedan separadores de día huérfanos ni grupos mal cosidos
    else if (ev.tipo === 'quita') { if (burbujas.querySelector(`#msg-${CSS.escape(ev.id)}`)) pintarTodo({ conservar: true }); }
    leerSiToca();
  }));

  let cargandoMas = false;
  function alDesplazar() {
    pintarBajar();
    if (abajo()) { pegado = true; sinVer = 0; pintarBajar(); leerSiToca(); }
    if (caja.scrollTop < 80 && hilo.hayMas && !cargandoMas && hilo.cargado) {
      cargandoMas = true;
      tope.textContent = 'Cargando días anteriores…';
      fuente.cargarMas().catch(() => {}).then(() => {
        cargandoMas = false;
        if (!viva) return;
        pintarTope();
        // un día sin mensajes no mueve el scroll: si sigue arriba, pide el anterior (con pausa, sin martillear)
        if (caja.scrollTop < 80 && hilo.hayMas) setTimeout(() => { if (viva) alDesplazar(); }, 800);
      });
    }
  }
  function leerSiToca() {
    if (abajo() && visible() && hilo.cargado) fuente.marcarLeido();
  }
  caja.addEventListener('scroll', alDesplazar, { passive: true });
  const despegar = () => { pegado = false; };
  caja.addEventListener('wheel', (e) => { if (e.deltaY < 0) despegar(); }, { passive: true });
  caja.addEventListener('touchmove', despegar, { passive: true });
  caja.addEventListener('keydown', (e) => { if (['ArrowUp', 'PageUp', 'Home'].includes(e.key)) despegar(); });
  caja.addEventListener('mousedown', (e) => { if (e.target === caja) despegar(); }); // arrastrar la barra de scroll
  if (typeof ResizeObserver === 'function') {
    const ro = new ResizeObserver(() => {
      if (!pegado || !caja.isConnected || caja.clientHeight === 0) return;
      caja.scrollTop = caja.scrollHeight;
      pintarBajar();
      leerSiToca();
    });
    ro.observe(caja);
    ro.observe(burbujas);
    quitar.push(() => ro.disconnect());
  }
  bajarBtn.addEventListener('click', bajar);
  const alVisible = () => leerSiToca();
  document.addEventListener('visibilitychange', alVisible);
  quitar.push(() => document.removeEventListener('visibilitychange', alVisible));

  // un solo oyente para todas las burbujas
  caja.addEventListener('click', (e) => {
    const b = e.target.closest('[data-accion]');
    const art = e.target.closest('.burbuja');
    if (!art) return;
    const msg = hilo.porId.get(art.dataset.id);
    if (!msg) return;
    if (b) {
      e.preventDefault();
      alAccion(b.dataset.accion, msg, b, e);
      return;
    }
    // clic en la burbuja (sin ratón encima en MCEF o en pantalla táctil): enseña su barra de acciones
    for (const otra of burbujas.querySelectorAll('.burbuja.es-abierta')) if (otra !== art) otra.classList.remove('es-abierta');
    art.classList.toggle('es-abierta');
  });

  // clic derecho: el menú del mensaje (Responder, Mensaje privado, Pedir TP, Ver perfil, Copiar…)
  caja.addEventListener('contextmenu', (e) => {
    const art = e.target.closest('.burbuja');
    const msg = art && hilo.porId.get(art.dataset.id);
    if (!msg || e.target.closest('a[href]')) return;
    e.preventDefault();
    alAccion('mas', msg, art, e);
  });

  // ---------- teclado ----------
  const todas = () => [...burbujas.querySelectorAll('.burbuja')];
  function enfocar(art) {
    if (!art) return;
    for (const b of burbujas.querySelectorAll('.burbuja[tabindex="0"]')) b.setAttribute('tabindex', '-1');
    art.setAttribute('tabindex', '0');
    art.focus();
    art.scrollIntoView({ block: 'nearest' });
  }
  const TECLAS = { r: 'responder', m: 'susurrar', t: 'tp', c: 'copiar' };
  caja.addEventListener('keydown', (e) => {
    if (e.ctrlKey || e.altKey || e.metaKey) return;
    const art = e.target.closest && e.target.closest('.burbuja');
    if (!art && e.target === caja) {
      if (e.key === 'ArrowUp' || e.key === 'End') { e.preventDefault(); enfocar(todas().at(-1)); }
      else if (e.key === 'Home') { e.preventDefault(); enfocar(todas()[0]); }
      return;
    }
    if (!art || e.target !== art) return; // dentro de un botón de la burbuja manda el botón
    const lista = todas();
    const i = lista.indexOf(art);
    const msg = hilo.porId.get(art.dataset.id);
    if (e.key === 'ArrowUp') { e.preventDefault(); enfocar(lista[Math.max(0, i - 1)]); }
    else if (e.key === 'ArrowDown') { e.preventDefault(); if (i === lista.length - 1) caja.focus(); else enfocar(lista[i + 1]); }
    else if (e.key === 'Home') { e.preventDefault(); enfocar(lista[0]); }
    else if (e.key === 'End') { e.preventDefault(); enfocar(lista.at(-1)); }
    else if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); caja.focus(); }
    else if (e.key === 'Enter') {
      e.preventDefault();
      art.classList.add('es-abierta');
      const b = art.querySelector('.burbuja__acciones button');
      if (b) b.focus();
    } else if (e.key === 'ContextMenu' || (e.shiftKey && e.key === 'F10')) { e.preventDefault(); if (msg) alAccion('mas', msg, art, e); }
    else if (!e.shiftKey && TECLAS[e.key.toLowerCase()] && msg) {
      const accion = TECLAS[e.key.toLowerCase()];
      const b = art.querySelector(`.burbuja__acciones [data-accion="${accion}"]`);
      if (accion !== 'copiar' && !b) return;
      e.preventDefault();
      alAccion(accion, msg, b || art, e);
    }
  });

  pintarTodo();
  // el catálogo de emojis llega aparte: al llegar, los atajos (:wolf:) pasan a imagen sin mover el scroll
  let viva = true;
  quitar.push(() => { viva = false; });
  cargarEmojis().then(() => { if (viva && hilo.cargado && hilo.mensajes.length) pintarTodo({ conservar: !abajo() }); }); // si estaba abajo, sigue abajo

  return {
    nodo,
    caja,
    bajar,
    abajo,
    /** Salta a un mensaje y lo resalta 1,6 s. Devuelve false si ya no está en la lista. */
    resaltar(id) {
      const n = burbujas.querySelector(`#msg-${CSS.escape(id)}`);
      if (!n) return false;
      n.scrollIntoView({ block: 'center' });
      n.classList.remove('es-resaltada');
      void n.offsetWidth;
      n.classList.add('es-resaltada');
      setTimeout(() => n.classList.remove('es-resaltada'), 1600);
      return true;
    },
    repintar: () => pintarTodo({ conservar: true }),
    /** La app ha vuelto a la vista: si está abajo, marca leído. */
    leer: () => leerSiToca(),
    /** Foco al último mensaje (o a la lista si no hay). */
    enfocarUltimo() { const u = todas().at(-1); if (u) enfocar(u); else caja.focus(); },
    desmontar() { for (const fn of quitar) fn(); },
  };
}
