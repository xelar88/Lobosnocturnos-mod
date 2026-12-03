// Lógica pura de Inicio, Perfil, logros y álbum (bloque 6). Sin DOM: se prueba con node --test
// (pruebas/perfil.test.mjs y pruebas/inicio.test.mjs). Todo número que se enseña sale del worker; aquí solo
// se ordena, se cuenta y se da formato.

// ---------------------------------------------------------------- artículos

/**
 * Nombres de los artículos, de RESERVA. La fuente es el catálogo que manda el worker en el mensaje `album`
 * (sin CSS ni emojis: la app pinta cada artículo por su id). Esta copia de lobos-chat/worker/monedas.js
 * (CATALOGO, 25-nov-2026) solo se usa para poner nombre a un id cuando aún no ha llegado el álbum (Inicio,
 * minitarjeta, armario de otro). Si el worker cambia el catálogo, gana el worker.
 */
const A = (id, tipo, nombre, rareza, extra) => ({ id, tipo, nombre, rareza, venta: true, origen: 'tienda', ...(extra || {}) });
const FUERA = { venta: false };
const LOGRO = { venta: false, origen: 'logro' };
export const PRECIO = { comun: 60, raro: 150, epico: 350, legendario: 800 };
export const ARTICULOS = [
  A('f-bosque', 'fondo', 'Bosque nocturno', 'comun'), A('f-noche', 'fondo', 'Noche estrellada', 'comun'),
  A('f-niebla', 'fondo', 'Niebla gris', 'comun', FUERA), A('f-mar', 'fondo', 'Mar profundo', 'comun', FUERA),
  A('f-luna', 'fondo', 'Luna de sangre', 'raro'), A('f-aurora', 'fondo', 'Aurora boreal', 'raro'),
  A('f-ascuas', 'fondo', 'Ascuas', 'raro'), A('f-cueva', 'fondo', 'Cueva de cristal', 'epico'),
  A('f-vacio', 'fondo', 'Distorsión', 'legendario'),
  A('m-plata', 'marco', 'Marco plateado', 'comun'), A('m-verde', 'marco', 'Marco esmeralda', 'comun'),
  A('m-azul', 'marco', 'Marco zafiro', 'comun'), A('m-morado', 'marco', 'Marco amatista', 'raro'),
  A('m-rojo', 'marco', 'Marco rubí', 'raro'), A('m-oro', 'marco', 'Marco dorado', 'epico'),
  A('m-arcoiris', 'marco', 'Marco prisma', 'legendario'),
  A('i-lobo', 'icono', 'Lobo', 'comun'), A('i-luna', 'icono', 'Luna', 'comun'), A('i-hoja', 'icono', 'Hoja', 'comun'),
  A('i-gota', 'icono', 'Gota', 'comun', FUERA), A('i-fuego', 'icono', 'Llama', 'raro'), A('i-rayo', 'icono', 'Rayo', 'raro'),
  A('i-huevo', 'icono', 'Huevo', 'raro', FUERA), A('i-estrella', 'icono', 'Estrella', 'epico'),
  A('i-dragon', 'icono', 'Dragón', 'epico'), A('i-corona', 'icono', 'Corona', 'legendario'),
  A('t-cazador', 'titulo', 'Cazador', 'comun', LOGRO), A('t-criador', 'titulo', 'Criador', 'comun', LOGRO),
  A('t-explorador', 'titulo', 'Explorador', 'comun', LOGRO), A('t-noctambulo', 'titulo', 'Noctámbulo', 'raro', LOGRO),
  A('t-shiny', 'titulo', 'Cazashinies', 'raro', LOGRO), A('t-maestro', 'titulo', 'Maestro Pokémon', 'epico', LOGRO),
  A('t-cachorro', 'titulo', 'Cachorro', 'comun', LOGRO), A('t-veterano', 'titulo', 'Veterano', 'epico', LOGRO),
  A('t-alfa', 'titulo', 'Lobo alfa', 'legendario', LOGRO),
  A('c-menta', 'color', 'Nombre menta', 'comun'), A('c-cielo', 'color', 'Nombre cielo', 'comun'),
  A('c-rosa', 'color', 'Nombre rosa', 'raro'), A('c-ambar', 'color', 'Nombre ámbar', 'raro'),
  A('c-oro', 'color', 'Nombre dorado', 'epico'), A('c-aurora', 'color', 'Nombre aurora', 'legendario'),
  // 29-nov-2026: armario ampliado (como lobos-chat/worker/monedas.js; los títulos, solo por logro)
  A('f-pradera', 'fondo', 'Pradera al alba', 'comun'), A('f-glaciar', 'fondo', 'Glaciar', 'comun'),
  A('f-tormenta', 'fondo', 'Tormenta eléctrica', 'raro'), A('f-sakura', 'fondo', 'Cerezo en flor', 'epico'),
  A('f-galaxia', 'fondo', 'Galaxia', 'legendario'),
  A('i-pokeball', 'icono', 'Poké Ball', 'comun'), A('i-copo', 'icono', 'Copo de nieve', 'raro'),
  A('m-rosa', 'marco', 'Marco cuarzo rosa', 'comun'), A('m-hielo', 'marco', 'Marco escarcha', 'raro'),
  A('m-sombra', 'marco', 'Marco sombrío', 'raro'), A('m-fuego', 'marco', 'Marco llameante', 'epico'),
  A('t-novato', 'titulo', 'Novato con suerte', 'comun', LOGRO), A('t-trotamundos', 'titulo', 'Trotamundos', 'comun', LOGRO),
  A('t-aullido', 'titulo', 'Aullido lunar', 'raro', LOGRO), A('t-relampago', 'titulo', 'Relámpago', 'raro', LOGRO),
  A('t-guardian', 'titulo', 'Guardián', 'raro', LOGRO), A('t-domador', 'titulo', 'Domador de dragones', 'epico', LOGRO),
  A('t-sombra', 'titulo', 'Sombra de la manada', 'epico', LOGRO), A('t-leyenda', 'titulo', 'Leyenda', 'legendario', LOGRO),
  A('c-hielo', 'color', 'Nombre hielo', 'comun'), A('c-lima', 'color', 'Nombre lima', 'comun'),
  A('c-sangre', 'color', 'Nombre sangre', 'raro'), A('c-fuego', 'color', 'Nombre fuego', 'epico'),
  A('c-prisma', 'color', 'Nombre prisma', 'legendario'),
].map((a) => ({ ...a, precio: PRECIO[a.rareza] }));

export const TIPOS_ARTICULO = [
  { id: 'fondo', nombre: 'Fondo', plural: 'Fondos', icono: 'foto' },
  { id: 'marco', nombre: 'Marco', plural: 'Marcos', icono: 'cara' },
  { id: 'icono', nombre: 'Icono', plural: 'Iconos', icono: 'shiny' },
  { id: 'color', nombre: 'Color', plural: 'Colores de nombre', icono: 'tema' },
  { id: 'titulo', nombre: 'Título', plural: 'Títulos', icono: 'logro' },
];
export const RAREZA = { comun: 'Común', raro: 'Raro', epico: 'Épico', legendario: 'Legendario' };
const ID_OK = /^[a-z]-[a-z0-9-]{1,30}$/;

/** Catálogo limpio: solo los campos que la web usa (el `valor` CSS/emoji del worker se ignora a propósito). */
export function limpiarCatalogo(lista) {
  if (!Array.isArray(lista)) return null;
  const out = [];
  for (const a of lista) {
    if (!a || typeof a.id !== 'string' || !ID_OK.test(a.id) || !TIPOS_ARTICULO.some((t) => t.id === a.tipo)) continue;
    out.push({
      id: a.id, tipo: a.tipo, nombre: String(a.nombre || a.id).slice(0, 40), rareza: RAREZA[a.rareza] ? a.rareza : 'comun',
      precio: Number.isFinite(a.precio) ? a.precio : PRECIO[a.rareza] || 0, venta: a.venta !== false, origen: a.origen === 'logro' ? 'logro' : 'tienda',
      hoy: !!a.hoy, vuelveEn: Number.isFinite(a.vuelveEn) ? a.vuelveEn : null,
    });
  }
  return out;
}

let catalogoVivo = null;
/** Guarda el último catálogo del worker (lo llama el álbum al recibirlo). */
export function recordarCatalogo(lista) { const l = limpiarCatalogo(lista); if (l && l.length) catalogoVivo = l; return catalogoVivo; }
/** Artículo por id: primero el catálogo del worker, si no la reserva. Un id desconocido da null. */
export function articulo(id) {
  if (typeof id !== 'string') return null;
  return (catalogoVivo && catalogoVivo.find((a) => a.id === id)) || ARTICULOS.find((a) => a.id === id) || null;
}

/**
 * Estado de una tarjeta del álbum:
 * 'puesto' · 'tuyo' · 'venta' (a la venta hoy) · 'no-hoy' (vuelve en N días) · 'descatalogado' (tuyo y fuera de venta)
 * · 'retirado' (fuera de venta y no tuyo: no se enseña) · 'por-logro' (título no ganado: se gana en Logros).
 */
export function estadoArticulo(a, { items = [], equip = {} } = {}) {
  const tengo = items.includes(a.id);
  if (tengo && equip[a.tipo] === a.id) return 'puesto';
  if (a.origen === 'logro') return tengo ? 'tuyo' : 'por-logro';
  if (tengo) return a.venta ? 'tuyo' : 'descatalogado';
  if (!a.venta) return 'retirado';
  return a.hoy ? 'venta' : 'no-hoy';
}

/** «Vuelve mañana», «Vuelve en 3 días», «Vuelve en 2 semanas» (los caros rotan por semanas). */
export function textoVuelve(dias) {
  if (!Number.isFinite(dias) || dias <= 0) return 'A la venta hoy';
  if (dias === 1) return 'Vuelve mañana';
  if (dias >= 14 && dias % 7 === 0) return `Vuelve en ${dias / 7} semanas`;
  return `Vuelve en ${dias} días`;
}

/** Cuántos tiene de los que se venden: «7 de 44» (ni títulos, que son de logros, ni retirados; como EN_VENTA del worker). */
export function recuentoArmario(catalogo, items) {
  const venta = catalogo.filter((a) => a.venta && a.origen !== 'logro');
  return { tengo: venta.filter((a) => items.includes(a.id)).length, total: venta.length };
}

// ---------------------------------------------------------------- logros

export const ESCALONES = ['bronce', 'plata', 'oro', 'luna'];
export const FAMILIAS = [
  { id: 'Caza', icono: 'familia-caza' }, { id: 'Combate', icono: 'familia-combate' }, { id: 'Constancia', icono: 'familia-constancia' },
  { id: 'Ranking', icono: 'familia-ranking' }, { id: 'Armario', icono: 'familia-armario' }, { id: 'Manada', icono: 'familia-manada' },
];
export const iconoFamilia = (f) => (FAMILIAS.find((x) => x.id === f) || { icono: 'logro' }).icono;

/** Nombre de un escalón: «Colmillo de plata»; los de un solo escalón, solo el nombre. */
export function nombreEscalon(cat, n) {
  if (!cat || n < 1) return cat ? cat.nombre : '';
  return cat.umbrales.length > 1 ? `${cat.nombre} de ${ESCALONES[n - 1]}` : cat.nombre;
}

/**
 * Une catálogo y estado: [{ ...cat, n, valor, f, siguiente: { n, objetivo, premio } | null, completo }].
 * Un id del estado que no está en el catálogo se ignora.
 */
export function unirLogros(catalogo, estado) {
  const por = new Map((Array.isArray(estado) ? estado : []).map((e) => [e.id, e]));
  return (Array.isArray(catalogo) ? catalogo : []).map((cat) => {
    const e = por.get(cat.id) || { n: 0, valor: 0, f: [] };
    const n = Math.max(0, Math.min(cat.umbrales.length, e.n | 0));
    const completo = n >= cat.umbrales.length;
    return {
      ...cat, n, valor: Math.max(0, Number(e.valor) || 0), f: Array.isArray(e.f) ? e.f : [], completo,
      siguiente: completo ? null : { n: n + 1, objetivo: cat.umbrales[n], premio: (cat.premios || [])[n] || 0 },
    };
  });
}

/** Cabecera de la pestaña: escalones conseguidos y totales (el total sale del catálogo, no se escribe a mano). */
export function cuentaEscalones(logros) {
  return { tengo: logros.reduce((t, l) => t + l.n, 0), total: logros.reduce((t, l) => t + l.umbrales.length, 0) };
}

/** Los logros agrupados por familia, en el orden fijo de FAMILIAS. */
export function porFamilia(logros) {
  return FAMILIAS.map((f) => ({ ...f, logros: logros.filter((l) => l.familia === f.id) })).filter((g) => g.logros.length);
}

/** Los n escalones más recientes: [{ logro, n, fecha }], del más nuevo al más viejo. */
export function ultimosLogros(logros, cuantos = 3) {
  const todos = [];
  for (const l of logros) l.f.forEach((fecha, i) => { if (fecha && i < l.n) todos.push({ logro: l, n: i + 1, fecha }); });
  return todos.sort((a, b) => (a.fecha < b.fecha ? 1 : a.fecha > b.fecha ? -1 : 0)).slice(0, cuantos);
}

// ---------------------------------------------------------------- misiones e inicio

// Un símbolo propio por «campo» de misión (iconos/lobos.svg#ico-mision-*).
export const ICONO_MISION = Object.fromEntries(['salvajes', 'entrenadores', 'especies', 'minutos', 'dias', 'fuertes', 'rivales',
  'mensajes', 'reacciones', 'medios'].map((c) => [c, `mision-${c}`]));

/** Misiones limpias: cobrada vale también como `reclamada` (worker de hoy, app vieja). */
export function limpiarMisiones(lista) {
  if (!Array.isArray(lista)) return [];
  return lista.filter((m) => m && typeof m.id === 'string').map((m) => ({
    id: m.id, campo: String(m.campo || m.id.split('-')[0]), texto: String(m.texto || ''),
    objetivo: Math.max(1, Number(m.objetivo) || 1), premio: Math.max(0, Number(m.premio) || 0),
    progreso: Math.max(0, Number(m.progreso) || 0), cobrada: !!(m.cobrada || m.reclamada),
  }));
}

/** «Buenas noches» / «Buenos días» / «Buenas tardes» según la hora local. */
export function saludo(hora) {
  if (hora >= 6 && hora < 14) return 'Buenos días';
  if (hora >= 14 && hora < 21) return 'Buenas tardes';
  return 'Buenas noches';
}

/** 1 -> «1.º», 4 -> «4.º». */
export const ordinal = (n) => `${n}.º`;

/** Cuenta atrás corta: «2 d 5 h», «3 h 12 min», «8 min». */
export function falta(hasta, ahora) {
  const s = Math.max(0, Math.floor((hasta - ahora) / 1000));
  const d = Math.floor(s / 86400), h = Math.floor((s % 86400) / 3600), m = Math.floor((s % 3600) / 60);
  if (d) return `${d} d ${h} h`;
  if (h) return `${h} h ${m} min`;
  return `${Math.max(1, m)} min`;
}

const MESES = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic'];
/** «2026-03-14…» -> «14 mar 2026»; con { mes: true } -> «mar 2026». Sin Date: sin sorpresas de zona horaria. */
export function fecha(iso, { mes = false } = {}) {
  const m = /^(\d{4})-(\d{2})(?:-(\d{2}))?/.exec(String(iso || ''));
  if (!m) return '';
  const nombre = MESES[Number(m[2]) - 1] || m[2];
  return mes || !m[3] ? `${nombre} ${m[1]}` : `${Number(m[3])} ${nombre} ${m[1]}`;
}

const DIAS_SEMANA = ['domingo', 'lunes', 'martes', 'miércoles', 'jueves', 'viernes', 'sábado'];
const MESES_CORTOS = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic'];

/** Partes de una fecha en hora de Madrid: {a, m, d, h, min, dow} (dow 0 = domingo). */
function madrid(ms) {
  const f = new Intl.DateTimeFormat('en-GB', { timeZone: 'Europe/Madrid', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', weekday: 'short', hourCycle: 'h23' });
  const o = {};
  for (const x of f.formatToParts(new Date(ms))) o[x.type] = x.value;
  const dow = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'].indexOf(o.weekday);
  return { a: Number(o.year), m: Number(o.month), d: Number(o.day), h: o.hour, min: o.minute, dow };
}

/**
 * 2-dic-2026: «Visto» con la hora de verdad (hora de Madrid): «ahora mismo», «hace 12 min», «hoy a las 18:42»,
 * «ayer a las 23:10», «el lunes a las 20:05» (esta semana) o «el 28 nov». ts en milisegundos.
 */
export function vistoExacto(ts, ahora = Date.now()) {
  if (!Number.isFinite(ts) || ts <= 0) return 'Sin conexiones registradas';
  const s = Math.max(0, Math.floor((ahora - ts) / 1000));
  if (s < 60) return 'Visto ahora mismo';
  if (s < 3600) return `Visto hace ${Math.floor(s / 60)} min`;
  const v = madrid(ts), n = madrid(ahora);
  const dia = (x) => Date.UTC(x.a, x.m - 1, x.d) / 86400000;
  const dias = dia(n) - dia(v);
  const hora = `${v.h}:${v.min}`;
  if (dias <= 0) return `Visto hoy a las ${hora}`;
  if (dias === 1) return `Visto ayer a las ${hora}`;
  if (dias < 7) return `Visto el ${DIAS_SEMANA[v.dow]} a las ${hora}`;
  return `Visto el ${v.d} ${MESES_CORTOS[v.m - 1]}${v.a !== n.a ? ' ' + v.a : ''}`;
}

/** «Visto hoy», «Visto ayer», «Visto hace 3 días» (visto llega redondeado al día: AAAA-MM-DD). Con ts, la hora exacta. */
export function textoVisto(visto, ahora, ts) {
  if (Number.isFinite(ts) && ts > 0) return vistoExacto(ts, ahora);
  const t = Date.parse(`${visto}T12:00:00Z`);
  if (!Number.isFinite(t)) return 'Sin conexiones registradas';
  const dias = Math.round((Date.parse(new Date(ahora).toISOString().slice(0, 10) + 'T12:00:00Z') - t) / 86400000);
  if (dias <= 0) return 'Visto hoy';
  if (dias === 1) return 'Visto ayer';
  return `Visto hace ${dias} días`;
}

/** Horas de juego a partir de minutos, sin decimales por debajo de 10 h solo si hace falta: 95 -> «1,6». */
export function horas(minutos) {
  const h = (Number(minutos) || 0) / 60;
  if (h >= 10) return String(Math.floor(h));
  return (Math.floor(h * 10) / 10).toLocaleString('es-ES');
}

/** Nick que se puede enseñar y enlazar (el del worker). Otro valor = null. */
export function nickValido(n) {
  return typeof n === 'string' && /^[A-Za-z0-9_]{1,16}$/.test(n) ? n : null;
}

let logrosVivos = null;
/** Guarda el último catálogo de logros del worker (lo usa Inicio para nombrar el logro más cercano). */
export function recordarLogros(cat) { if (Array.isArray(cat) && cat.length) logrosVivos = cat; return logrosVivos; }
export function logrosRecordados() { return logrosVivos; }
