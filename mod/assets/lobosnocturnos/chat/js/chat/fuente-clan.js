// Chat · canal Clan sobre el WebSocket del worker (parte 06, apartados 4.3, 4.8 y 6.1). Una sola instancia por
// página: el historial, la presencia y lo leído siguen vivos aunque se cambie de destino.
// Interfaz común con fuente-juego.js: hilo, capacidades, enviar, reaccionar, marcarLeido, cargarMas, noLeidos.

import * as decos from './decos.js';
import { Hilo, nuevoTmp } from './hilo.js';
import { clan } from './conexion.js';
import { sinLeer, MAX } from './texto.js';

const SIN_CONFIRMAR_MS = 8000;
/** Sin conexión, lo que escribes espera en cola y sale al volver (3-dic-2026); pasado esto, «sin confirmar». */
export const COLA_MS = 60000;
const LEIDO_CADA_MS = 5000;
let unica = null;

export function fuenteClan(yo) {
  if (unica) return unica;
  const cx = clan(yo);
  const hilo = new Hilo();
  const oyentes = new Set();
  const avisar = (ev) => { for (const fn of oyentes) fn(ev); };
  const pendientes = new Map(); // tmp -> { idLocal, reloj }
  const cola = []; // lo que no pudo salir: { local, tmp, texto, resp, medio, hasta }
  let ultimoLeido = 0;
  let mandadoLeido = 0;
  let relojLeido = null;
  let diaMasViejo = null;
  let pidiendo = null;

  const f = {
    canal: 'clan', hilo, cx,
    capacidades: { responder: true, reaccionar: true, adjuntar: true, max: MAX.clan },
    yo,
    leido: 0,
    admin: false,
    presencia: new Map(),   // nick (minúsculas) -> { nick, estado: 'juego'|'app', visto }
    miembros: null,         // [{ nick, desde, visto, rango, estado }]
    silencio: null,
    v2: false,
    on(fn) { oyentes.add(fn); return () => oyentes.delete(fn); },
    get estado() { return cx.estado; },

    noLeidos() { return sinLeer(hilo.mensajes, f.leido); },

    enviar(texto, { resp, medio } = {}) {
      const tmp = nuevoTmp();
      const local = { id: tmp, autor: f.yo, texto, ts: Date.now(), propio: true, reac: Object.create(null), estado: 'enviando' };
      if (resp) local.resp = { id: resp.id, nick: resp.autor, texto: resp.texto.slice(0, 140) };
      if (medio) local.medio = medio;
      hilo.poner(local);
      mandar(local, tmp, texto, resp, medio);
      return local;
    },

    reintentar(id) {
      const m = hilo.porId.get(id);
      if (!m || m.estado !== 'sin-confirmar') return;
      hilo.quitar(id);
      f.enviar(m.texto, { resp: m.resp ? { id: m.resp.id, autor: m.resp.nick, texto: m.resp.texto } : null, medio: m.medio });
    },

    reaccionar(id, emoji) {
      if (!/^[0-9a-f]{8}$/.test(id)) return false;
      return cx.enviar({ t: 'reac', id, emoji });
    },

    /** Al llegar abajo con la pestaña visible: como mucho una marca cada 5 s. */
    marcarLeido() {
      const ult = hilo.mensajes.filter((m) => !m.estado || m.estado === 'ok').at(-1);
      if (!ult || ult.ts <= f.leido) return;
      f.leido = ult.ts;
      ultimoLeido = ult.ts;
      avisar({ tipo: 'noleidos' });
      const ahora = Date.now();
      const mandarYa = () => { mandadoLeido = Date.now(); cx.enviar({ t: 'leido', ts: ultimoLeido }); };
      clearTimeout(relojLeido);
      if (ahora - mandadoLeido >= LEIDO_CADA_MS) mandarYa();
      else relojLeido = setTimeout(mandarYa, LEIDO_CADA_MS - (ahora - mandadoLeido));
    },

    /** Página de un día más antiguo (W7). Devuelve una promesa que se cumple al llegar (o en 5 s). */
    cargarMas() {
      if (!hilo.hayMas || pidiendo) return pidiendo || Promise.resolve();
      const base = diaMasViejo || Date.now();
      const dia = new Date(base - 86400000).toISOString().slice(0, 10);
      pidiendo = new Promise((ok) => {
        const quitar = cx.on('hist', (m) => {
          if (m.dia !== dia) return;
          quitar();
          clearTimeout(t);
          if (m.error === 'limite') { pidiendo = null; ok(); return; }
          diaMasViejo = Date.parse(`${dia}T00:00:00Z`);
          if (m.fin) hilo.hayMas = false;
          hilo.antiguos(m.mensajes.map((x) => ({ ...x, antiguo: true })));
          pidiendo = null;
          ok();
        });
        const t = setTimeout(() => { quitar(); pidiendo = null; ok(); }, 5000);
        if (!cx.enviar({ t: 'hist', dia })) { clearTimeout(t); quitar(); pidiendo = null; ok(); }
      });
      return pidiendo;
    },

    pedirMiembros() { cx.enviar({ t: 'miembros' }); },

    // ---- notas privadas (repaso 18, fallo 23): mensaje a un miembro que no está; lo lee al abrir la app ----
    notas: [],              // [{ id, de, texto, ts }] que te han dejado, sin leer
    /** Deja una nota a un miembro del clan. Promesa: { id, a } o error { codigo }. */
    dejarNota(nick, texto) {
      const tmp = nuevoTmp();
      return new Promise((ok, mal) => {
        const t = setTimeout(() => { quitar(); mal({ codigo: 'sin-respuesta' }); }, SIN_CONFIRMAR_MS);
        const quitar = cx.on('nota-ok', (m) => {
          if (m.tmp !== tmp) return;
          clearTimeout(t); quitar();
          if (m.error) mal({ codigo: m.error }); else ok({ id: m.id, a: m.a || nick });
        });
        if (!cx.enviar({ t: 'nota', a: nick, texto, tmp })) { clearTimeout(t); quitar(); mal({ codigo: 'sin-conexion' }); }
      });
    },
    /** Las da por leídas y las quita (el worker las borra). */
    leerNotas(ids) {
      const quitar = new Set(ids);
      f.notas = f.notas.filter((x) => !quitar.has(x.id));
      cx.enviar({ t: 'nota-leida', ids: [...quitar] });
      avisar({ tipo: 'notas' });
    },
  };

  function mandar(local, tmp, texto, resp, medio) {
    const obj = { t: 'msg', texto, tmp };
    if (resp) obj.resp = resp.id;
    if (medio) obj.medio = medio;
    if (!cx.enviar(obj)) {
      // sin conexión: se queda «enviando» en la cola y sale solo al reconectar
      const hasta = Date.now() + COLA_MS;
      cola.push({ local, tmp, texto, resp, medio, hasta });
      setTimeout(() => {
        const i = cola.findIndex((x) => x.tmp === tmp);
        if (i < 0) return;
        cola.splice(i, 1);
        if (hilo.porId.has(local.id)) hilo.cambiar(local.id, { estado: 'sin-confirmar' });
      }, COLA_MS);
      return;
    }
    const reloj = setTimeout(() => {
      pendientes.delete(tmp);
      if (hilo.porId.has(local.id)) hilo.cambiar(local.id, { estado: 'sin-confirmar' });
    }, SIN_CONFIRMAR_MS);
    pendientes.set(tmp, { idLocal: local.id, reloj });
  }

  cx.on('dentro', (m) => {
    decos.todas(m.decos);
    f.yo = m.yo || f.yo;
    f.admin = m.admin;
    f.capacidades.max = m.max;
    f.leido = Math.max(m.leido || 0, ultimoLeido);
    f.silencio = m.silencio;
    f.v2 = m.v2; // worker con el chat nuevo (presencia, leído, páginas); el desplegado hoy, no
    f.presencia = new Map(m.presencia.map((p) => [p.nick.toLowerCase(), p]));
    // sin v2 (worker de hoy): no hay «leído» guardado; se toma como leído lo que ya había al entrar
    if (!m.v2) f.leido = Math.max(f.leido, ...m.hist.map((x) => x.ts), 0);
    diaMasViejo = m.hist.length ? Date.parse(`${new Date(m.hist[0].ts).toISOString().slice(0, 10)}T00:00:00Z`) : Date.parse(`${new Date().toISOString().slice(0, 10)}T00:00:00Z`);
    hilo.hayMas = m.v2;
    hilo.todo(m.hist.map((x) => ({ ...x, propio: x.autor.toLowerCase() === f.yo.toLowerCase() })));
    // las notas que llegan justo tras el «dentro» pueden haberse ido antes de abrir el chat: se piden todas
    if (m.v2) cx.enviar({ t: 'notas' });
    avisar({ tipo: 'dentro' });
    // lo que se escribió sin conexión sale ahora, en orden
    for (const x of cola.splice(0)) if (hilo.porId.has(x.local.id) && Date.now() < x.hasta) mandar(x.local, x.tmp, x.texto, x.resp, x.medio);
    avisar({ tipo: 'presencia' });
    avisar({ tipo: 'noleidos' });
  });
  cx.on('ok', (m) => {
    const p = pendientes.get(m.tmp);
    if (!p) return;
    clearTimeout(p.reloj);
    pendientes.delete(m.tmp);
    if (m.error === 'orden') { hilo.quitar(p.idLocal); return; } // la respuesta de la orden llega como sistema
    if (m.error) { hilo.cambiar(p.idLocal, { estado: 'sin-confirmar', motivo: m.error }); return; }
    hilo.cambiar(p.idLocal, { id: m.id, estado: 'ok' });
  });
  cx.on('msg', (m) => {
    const msg = { ...m.msg, propio: m.msg.autor.toLowerCase() === f.yo.toLowerCase() };
    if (msg.propio) {
      // worker de hoy (sin acuse): el eco propio con el mismo texto confirma el provisional más viejo
      const prov = hilo.mensajes.find((x) => x.estado === 'enviando' && x.texto === msg.texto);
      if (prov && !hilo.porId.has(msg.id)) {
        for (const [tmp, p] of pendientes) if (p.idLocal === prov.id) { clearTimeout(p.reloj); pendientes.delete(tmp); }
        hilo.cambiar(prov.id, { ...msg, estado: 'ok' });
        f.marcarLeido();
        return;
      }
    }
    if (hilo.poner(msg)) avisar({ tipo: 'mensaje', msg });
    if (msg.propio) f.marcarLeido();
    else avisar({ tipo: 'noleidos' });
  });
  cx.on('notas', (m) => {
    const vistas = new Set(m.todas ? [] : f.notas.map((x) => x.id));
    const nuevas = m.notas.filter((x) => !vistas.has(x.id));
    f.notas = m.todas ? m.notas : [...f.notas, ...nuevas];
    avisar({ tipo: 'notas', nuevas: m.todas ? [] : nuevas });
  });
  cx.on('deco', (m) => { decos.poner(m.nick, m.deco); avisar({ tipo: 'deco', nick: m.nick }); });
  cx.on('reac', (m) => { if (hilo.porId.has(m.id)) hilo.cambiar(m.id, { reac: m.reac }); });
  cx.on('borrado', (m) => { if (hilo.porId.has(m.id)) hilo.cambiar(m.id, { borrado: true, texto: '', medio: null }); });
  cx.on('sistema', (m) => avisar({ tipo: 'sistema', texto: m.texto }));
  cx.on('pres', (m) => {
    const k = m.nick.toLowerCase();
    if (m.estado) f.presencia.set(k, { nick: m.nick, estado: m.estado, visto: m.ts || Date.now() });
    else f.presencia.delete(k);
    if (f.miembros) {
      const x = f.miembros.find((y) => y.nick.toLowerCase() === k);
      if (x) { x.estado = m.estado; x.visto = m.ts || x.visto; }
    }
    avisar({ tipo: 'presencia' });
  });
  cx.on('miembros', (m) => {
    if (m.error) return;
    f.miembros = m.miembros;
    avisar({ tipo: 'presencia' });
  });
  cx.alEstado(() => avisar({ tipo: 'estado' }));

  unica = f;
  return f;
}
