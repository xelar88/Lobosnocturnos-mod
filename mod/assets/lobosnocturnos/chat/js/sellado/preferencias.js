// Chat sellado · efectos y sonido de la web viajan con el paquete de aspecto (docs/rediseno/v3/23-chat-sellado.md).
// La página sellada es otro origen (su localStorage es aparte): la web remota manda en aspecto.poner los atributos
//   data-efectos = 'completos' | 'ligeros' | 'bajos'   (el nivel que manda ahora en la web, ya resuelto el automático)
//   data-sonido  = '<si|no> <volumen 0-100> <si|no>'  (activo, volumen y «al pasar el ratón»)
// y la página sellada los guarda en su almacén con las mismas claves (lobos.efectos, lobos.sonido) que js/ui/ajustes-web.js.
// «Tus atajos» de Funciones (js/vistas/funciones.js, clave lobos.funciones.fav) viajan igual:
//   data-atajos  = 'heal feed nv'  (ids en orden, hasta 6)  |  '-'  (el jugador los quitó todos)
// La web solo lo manda si el jugador los ha elegido alguna vez; la página sellada lo toma como punto de partida
// mientras no se elijan allí (desde entonces manda lo guardado en la página sellada).
// Valores dentro de lo que el mod acepta: ^[A-Za-z0-9 _.,#%-]{0,60}$. Puro: sin DOM.

const NIVEL_A_ATRIBUTO = { completos: 'completos', ligeros: 'ligeros', desactivados: 'bajos' };
const ATRIBUTO_A_NIVEL = { completos: 'completos', ligeros: 'ligeros', bajos: 'desactivados' };

/** Nivel de ajustes-web ('completos' | 'ligeros' | 'desactivados') -> valor de data-efectos. */
export function efectosAAtributo(nivel) {
  return NIVEL_A_ATRIBUTO[nivel] || 'completos';
}

/** Valor de data-efectos -> nivel de ajustes-web, o null si no se entiende. */
export function atributoANivel(valor) {
  return ATRIBUTO_A_NIVEL[String(valor || '').trim()] || null;
}

/** { activo, volumen (0-1), hover } -> 'si 40 no'. */
export function sonidoAAtributo(s) {
  const o = s && typeof s === 'object' ? s : {};
  const vol = Math.round(Math.min(1, Math.max(0, Number.isFinite(Number(o.volumen)) ? Number(o.volumen) : 0.4)) * 100);
  return `${o.activo === true ? 'si' : 'no'} ${vol} ${o.hover === true ? 'si' : 'no'}`;
}

/** 'si 40 no' -> { activo, volumen, hover }, o null si no tiene esa forma. */
export function atributoASonido(valor) {
  const m = /^(si|no) (\d{1,3}) (si|no)$/.exec(String(valor || '').trim());
  if (!m) return null;
  return { activo: m[1] === 'si', volumen: Math.min(100, Number(m[2])) / 100, hover: m[3] === 'si' };
}

/** La clave de «Tus atajos» en localStorage (la misma que js/vistas/funciones.js). */
export const CLAVE_ATAJOS = 'lobos.funciones.fav';
const ID_ATAJO = /^[a-z0-9-]{1,24}$/;
const MAX_ATAJOS = 6;

/** ['heal', 'feed'] -> 'heal feed'; [] -> '-'. null si no es una lista. */
export function atajosAAtributo(ids) {
  if (!Array.isArray(ids)) return null;
  const out = [];
  for (const id of ids) {
    if (typeof id === 'string' && ID_ATAJO.test(id) && id !== '-' && !out.includes(id)) out.push(id);
    if (out.length >= MAX_ATAJOS) break;
  }
  return out.length ? out.join(' ') : '-';
}

/** 'heal feed' -> ['heal', 'feed']; '-' -> []; null si no tiene esa forma. */
export function atributoAAtajos(valor) {
  const v = String(valor ?? '').trim();
  if (v === '-') return [];
  const partes = v.split(' ');
  if (!v || partes.length > MAX_ATAJOS || partes.some((p) => !ID_ATAJO.test(p))) return null;
  return [...new Set(partes)];
}

/** Lo que el jugador tiene guardado en este navegador (lista de ids), o null si nunca los ha elegido. */
export function atajosGuardados(almacen) {
  try {
    const t = almacen && almacen.getItem(CLAVE_ATAJOS);
    if (t === null || t === undefined) return null;
    const v = JSON.parse(t);
    return Array.isArray(v) ? v : null;
  } catch (e) { return null; }
}
