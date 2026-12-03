// Página sellada · carcasa de la página del jar (https://chat.lobosnocturnos.invalid/chat/index.html#/chat/clan o
// #/funciones; docs/rediseno/v3/23-chat-sellado.md). Es la carcasa de la web (js/carcasa.js) reducida al chat y a Funciones:
//   - sin menú ni útiles (la barra es la nativa del mod: <html data-marco="juego"> y css/marco-juego.css de serie);
//   - el aspecto (tema, Taller, efectos, sonido y «Tus atajos») llega del mod (aspecto.leer y evento «aspecto», js/sellado/aspecto.js);
//   - #/chat/… y #/funciones se pintan aquí; las demás salen a la app remota con app.ir (js/sellado/rutas.js);
//   - capas, avisos (toasts), atajos y sonidos son los mismos módulos de la web.
// Sin red: todo llega por el puente (js/juego.js) y los archivos los sirve el mod desde el jar.

import { juego } from '../juego.js';
import * as router from '../router.js';
import * as teclas from '../teclas.js';
import * as avisos from '../avisos.js';
import * as ajustesWeb from '../ui/ajustes-web.js';
import { MAPA } from '../mapa.js';
import { el, vaciar } from '../ui/dom.js';
import { boton } from '../ui/boton.js';
import { toast } from '../ui/toast.js';
import { pintar as pintarEstado } from '../estado.js';
import { reglasWeb } from '../reglas/estado.js';
import { crearAspecto } from './aspecto.js';
import { crearRutas, hashInicial } from './rutas.js';
import * as chat from '../vistas/chat.js';
import * as funciones from '../vistas/funciones.js';

const $ = (id) => document.getElementById(id);
const raiz = document.documentElement;

// ---------- aspecto: lo antes posible (aspecto.leer no espera a capacidades) ----------

const aspecto = crearAspecto({
  alPreferencias: ({ efectos, sonido, atajos }) => {
    if (efectos && efectos !== ajustesWeb.nivelElegido()) ajustesWeb.elegirNivel(efectos);
    if (sonido) ajustesWeb.guardarSonido(sonido);
    if (atajos) funciones.sembrarFav(atajos); // «Tus atajos» de la web, solo si aquí aún no se han elegido
  },
});
juego.on('aspecto', (d) => { aspecto.aplicar(d).catch((e) => console.error('[aspecto] evento', e)); });
const aspectoListo = juego.pedir('aspecto.leer', {})
  .then((a) => aspecto.aplicar(a), () => aspecto.aplicar({ version: 0 }))
  .catch((e) => console.error('[aspecto] leer', e))
  .finally(() => raiz.removeAttribute('data-tema-cargando'));

// ---------- puente: capacidades, sesión y lo guardado ----------

reglasWeb(juego); // como en la web: los avisos `regla` guardados llegan con eventos {desde}
await juego.iniciar();
const sesion = juego.sesion;

// ---------- cabecera del contenido (atrás y título; el chat pinta sus pestañas, Funciones no tiene) ----------

function pintarCabecera() {
  $('cabecera').append(
    boton({ variante: 'icono', icono: 'atras', etiqueta: 'Atrás', clase: 'cabecera__atras', alPulsar: () => router.atras() }),
    el('h1', { class: 'cabecera__titulo t-4', id: 'titulo', text: 'Chat' }),
    el('nav', { class: 'pest cabecera__pest', id: 'pestanas', 'aria-label': 'Secciones' }));
}

// Lo mismo que actualizarBarra de js/carcasa.js para destinos sin pestañas en la barra (chat: propias; Funciones: ninguna).
function actualizarCabecera(r) {
  $('cabecera').querySelector('.cabecera__atras').hidden = !r.detalle;
  $('titulo').textContent = r.destino.rotulo;
  vaciar($('pestanas'));
  raiz.setAttribute('data-destino', r.destino.id);
  raiz.setAttribute('data-pestana', r.pestana || 'ninguna');
  raiz.setAttribute('data-detalle', r.detalle ? 'si' : 'no');
  $('carcasa').setAttribute('data-subbarra', r.detalle ? 'si' : 'no');
}

// ---------- las dos vistas de la página: el chat y Funciones ----------

const VISTAS = { chat, funciones };
let montado = null; // módulo montado ahora

function montar(r) {
  const vista = $('vista');
  const id = r.destino.id;
  actualizarCabecera(r);
  const p = r.destino.pestanas.find((x) => x.id === r.pestana);
  const titulo = p ? `${r.destino.rotulo} › ${p.rotulo}` : r.destino.rotulo;
  document.title = `${titulo} · Lobos Nocturnos`;
  juego.enviar('juego.viendo', { ruta: r.ruta, titulo });
  if (montado) {
    try { montado.desmontar(); } catch (e) { console.error('[sellado] fallo al desmontar', e); }
    montado = null;
  }
  vaciar(vista);
  try {
    VISTAS[id].montar(vista, r, { sesion, juego, mapa: MAPA });
    montado = VISTAS[id];
  } catch (e) {
    console.error(`[sellado] «${id}» ha fallado`, e);
    pintarEstado(vaciar(vista), id === 'chat' ? {
      tipo: 'error', titulo: 'Algo ha fallado en el chat', texto: 'Prueba otra vez; si sigue, cierra y vuelve a abrir la app.',
      accion: { rotulo: 'Reintentar', icono: 'reintentar', alPulsar: () => montar(r) },
    } : {
      // el mismo texto que la carcasa de la web
      tipo: 'error', titulo: 'Algo ha fallado aquí', texto: 'El resto de la app funciona. Puedes ir a otra sección o reintentarlo.',
      accion: { rotulo: 'Reintentar', icono: 'reintentar', alPulsar: () => montar(r) },
    });
  }
  vista.scrollTop = 0;
  if (!document.activeElement || document.activeElement === document.body) vista.focus({ preventScroll: true });
}

const rutas = crearRutas({
  juego,
  montar,
  volver: (ruta) => router.ir(ruta, { sustituir: true }),
  salirMal: () => toast({ tipo: 'info', texto: 'No se ha podido abrir esa sección desde aquí. Usa la barra del juego.', clave: 'sellado-salir' }),
});

// ---------- arranque ----------

pintarCabecera();
ajustesWeb.instalar(); // efectos y sonidos de interfaz (con lo que mandó la web en el aspecto)
teclas.iniciar({
  puente: juego,
  buscar: () => toast({ tipo: 'info', texto: 'Buscar está en la app: ábrela con la barra del juego.', clave: 'sellado-buscar' }),
  destino: (id) => router.irADestino(id),
});
// la barra nativa del mod también puede mandar aquí el evento «ir» (otra pestaña, avisos, buscar)
juego.on('ir', (d) => {
  if (!d) return;
  if (typeof d.ruta === 'string') router.ir(d.ruta);
  else if (d.accion === 'avisos') avisos.abrir();
  else if (d.accion === 'buscar') toast({ tipo: 'info', texto: 'Buscar está en la app: ábrela con la barra del juego.', clave: 'sellado-buscar' });
});
window.lobosIr = (ruta) => router.ir(ruta);

const inicial = hashInicial(location.hash);
if (inicial !== location.hash) history.replaceState(history.state, '', inicial);
router.iniciar(rutas.alCambiar);
juego.enviar('juego.lista');
await aspectoListo;
