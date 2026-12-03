// Efectos y sonidos de la web (29-nov-2026, idea de DiosesChatPlus; código propio). Se guardan en este navegador.
//   Efectos: auto (mide los FPS al arrancar y baja si va mal) · completos · ligeros · desactivados.
//     ligeros     -> html[data-efectos="ligeros"]: sin los tres momentos ni adornos que se mueven; transiciones cortas sí.
//     desactivados-> html[data-efectos="bajos"]: nada se mueve ni se dibuja de adorno (css/base.css).
//   Sonidos de interfaz: tonos cortos sintetizados con Web Audio (sin archivos), volumen propio, apagados de serie.
//     clic en botones, abrir y cerrar capas; al pasar el ratón solo si se pide.

const CLAVE_EFECTOS = 'lobos.efectos';
const CLAVE_SONIDO = 'lobos.sonido';
export const NIVELES = [
  { id: 'auto', nombre: 'Automático', desc: 'Completos si tu equipo va sobrado; si no, ligeros o ninguno.' },
  { id: 'completos', nombre: 'Completos', desc: 'Todas las animaciones.' },
  { id: 'ligeros', nombre: 'Ligeras', desc: 'Solo transiciones cortas; sin contadores ni entradas animadas.' },
  { id: 'desactivados', nombre: 'Desactivadas', desc: 'Nada se mueve.' },
];
export const SONIDO_DEFECTO = { activo: false, volumen: 0.4, hover: false };

let medido = null; // 'completos' | 'ligeros' | 'desactivados' tras medir en automático
let fpsMedidos = null;

function leer(clave) {
  try { return localStorage.getItem(clave); } catch (e) { return null; }
}
function escribir(clave, v) {
  try { localStorage.setItem(clave, v); } catch (e) { /* sin almacenamiento: dura hasta cerrar */ }
}

export function nivelElegido() {
  const v = leer(CLAVE_EFECTOS);
  return NIVELES.some((n) => n.id === v) ? v : 'auto';
}

/** FPS medidos -> nivel. MCEF suele ir capado a 30: por debajo de 18 nada; por debajo de 26, ligeras. */
export function nivelPorFps(fps) {
  if (!Number.isFinite(fps)) return 'completos';
  if (fps < 18) return 'desactivados';
  if (fps < 26) return 'ligeros';
  return 'completos';
}

/** El nivel que manda ahora (el elegido o, en automático, el medido). */
export function nivelEfectivo() {
  const e = nivelElegido();
  return e === 'auto' ? (medido || 'completos') : e;
}

export const fps = () => fpsMedidos;

function aplicar() {
  if (typeof document === 'undefined') return;
  const h = document.documentElement;
  const n = nivelEfectivo();
  if (n === 'desactivados') h.setAttribute('data-efectos', 'bajos');
  else if (n === 'ligeros') h.setAttribute('data-efectos', 'ligeros');
  else h.removeAttribute('data-efectos');
}

/** Aviso de que han cambiado los efectos o el sonido (js/sellado/remoto.js se lo pasa al chat sellado). */
function avisarCambio() {
  if (typeof document === 'undefined' || typeof CustomEvent !== 'function') return;
  try { document.dispatchEvent(new CustomEvent('lobos:ajustes-web')); } catch (e) { /* sin eventos: no pasa nada */ }
}

export function elegirNivel(id) {
  if (!NIVELES.some((n) => n.id === id)) return;
  escribir(CLAVE_EFECTOS, id);
  aplicar();
  avisarCambio();
  if (id === 'auto' && !medido) medir();
}

/** Mide FPS con requestAnimationFrame: espera 1,5 s a que acabe de cargar y cuenta 2 s con la pantalla visible. */
export function medir() {
  if (typeof requestAnimationFrame !== 'function') return Promise.resolve(null);
  return new Promise((listo) => {
    setTimeout(() => {
      if (document.hidden) { listo(null); return; }
      let n = 0;
      let t0 = 0;
      const paso = (t) => {
        if (!t0) t0 = t;
        n += 1;
        if (t - t0 < 2000 && !document.hidden) { requestAnimationFrame(paso); return; }
        const s = (t - t0) / 1000;
        if (document.hidden || s < 1) { listo(null); return; }
        fpsMedidos = Math.round(n / s);
        medido = nivelPorFps(fpsMedidos);
        if (nivelElegido() === 'auto') aplicar();
        listo(fpsMedidos);
      };
      requestAnimationFrame(paso);
    }, 1500);
  });
}

// ---------------------------------------------------------------- sonidos

export function leerSonido() {
  try {
    const o = JSON.parse(leer(CLAVE_SONIDO) || 'null');
    if (o && typeof o === 'object') {
      const vol = Number(o.volumen);
      return { activo: o.activo === true, volumen: Number.isFinite(vol) ? Math.min(1, Math.max(0, vol)) : SONIDO_DEFECTO.volumen, hover: o.hover === true };
    }
  } catch (e) { /* roto: los de serie */ }
  return { ...SONIDO_DEFECTO };
}
export function guardarSonido(cambios) {
  const s = { ...leerSonido(), ...cambios };
  escribir(CLAVE_SONIDO, JSON.stringify(s));
  avisarCambio();
  return s;
}

// Notas cortas, suaves (seno/triángulo con caída rápida). [frecuencia inicial, final, ms, forma, ganancia]
const TONOS = {
  clic: [660, 520, 45, 'triangle', 0.5],
  hover: [880, 880, 25, 'sine', 0.18],
  abrir: [440, 660, 90, 'sine', 0.45],
  cerrar: [600, 400, 80, 'sine', 0.4],
  aviso: [740, 990, 140, 'sine', 0.5],
};
let ctx = null;
let ultimo = 0;

/** Toca un tono si los sonidos están activos. forzar: aunque estén apagados (botón Probar). */
export function tocar(nombre, { forzar = false } = {}) {
  const s = leerSonido();
  if ((!s.activo && !forzar) || s.volumen <= 0) return false;
  if (nombre === 'hover' && !s.hover && !forzar) return false;
  const t = TONOS[nombre];
  if (!t) return false;
  const ahora = Date.now();
  if (nombre === 'hover' && ahora - ultimo < 60) return false; // sin metralleta al barrer el ratón
  ultimo = ahora;
  try {
    const AC = window.AudioContext || window.webkitAudioContext;
    if (!AC) return false;
    ctx = ctx || new AC();
    if (ctx.state === 'suspended') ctx.resume();
    const [f0, f1, ms, forma, g] = t;
    const o = ctx.createOscillator();
    const v = ctx.createGain();
    const c = ctx.currentTime;
    const fin = c + ms / 1000;
    o.type = forma;
    o.frequency.setValueAtTime(f0, c);
    o.frequency.exponentialRampToValueAtTime(f1, fin);
    v.gain.setValueAtTime(0.0001, c);
    v.gain.exponentialRampToValueAtTime(Math.max(0.0002, g * s.volumen * 0.3), c + 0.008);
    v.gain.exponentialRampToValueAtTime(0.0001, fin);
    o.connect(v).connect(ctx.destination);
    o.start(c);
    o.stop(fin + 0.02);
    return true;
  } catch (e) { return false; }
}

let instalado = false;
/** Lo llama la carcasa al arrancar: aplica el nivel, mide si toca y escucha clics y paso del ratón. */
export function instalar() {
  if (instalado || typeof document === 'undefined') return;
  instalado = true;
  aplicar();
  if (nivelElegido() === 'auto') medir();
  document.addEventListener('click', (e) => {
    const b = e.target && e.target.closest && e.target.closest('.btn, .pest__op, a.menu__op, [role="tab"], [role="option"]');
    if (b && !b.disabled) tocar('clic');
  }, true);
  document.addEventListener('pointerover', (e) => {
    const b = e.target && e.target.closest && e.target.closest('.btn');
    if (b && !b.contains(e.relatedTarget)) tocar('hover');
  }, true);
}
