// Chat · Alianza (alianza), Privados (susurros), TP y adjuntos por el puente del juego (parte 06, apartados 2, 3.2
// y 3.3; parte 07, apartado 7; puente-v2.md rev 6.0.3). El mod es el único que ve el chat del servidor: aquí solo se
// leen sus operaciones chat.*, juego.jugadores y sus eventos chat, tp, tpRespuesta, chatFallo, noleidos y adjunto.
// Sin respuestas ni reacciones: esos canales son texto del servidor.
// Un envío se confirma cuando vuelve el eco (evento chat con propio:true y el mismo texto); si en 5 s no llega,
// queda «Sin confirmar» con Reintentar. Si el servidor dice por qué no salió (chatFallo: privados desactivados),
// el mensaje lo dice.

import { Hilo, nuevoTmp } from './hilo.js';
import { puente } from './conexion.js';
import { mensajeJuego, NICK, MAX } from './texto.js';
import { remotoSinSusurros } from '../sellado/capacidad.js';

const ECO_MS = 5000;
const JUGADORES_MS = 15000; // como mucho una lista de conectados cada 15 s
const CANALES = ['susurros', 'alianza', 'tp'];
let unico = null;

const igual = (a, b) => String(a || '').toLowerCase() === String(b || '').toLowerCase();
// 2-dic-2026: el servidor junta los espacios seguidos y recorta los extremos al devolver el eco: «duros  creo» vuelve
// como «duros creo». Sin esto el mensaje se quedaba «Sin confirmar» y salía dos veces.
export const mismoTexto = (a, b) => String(a || '').replace(/\s+/g, ' ').trim() === String(b || '').replace(/\s+/g, ' ').trim();

/**
 * juegoChat(juego, yo) -> {
 *   p (puente), disponible ('si' | 'fuera' | 'mod-viejo' | 'otro-servidor'), servidor, conversaciones, tp, tpSaliente,
 *   contadores, jugadores, ultimoEntrante, on(fn), refrescar(), canal(canal, con) -> fuente,
 *   tpPedir(nick), tpAceptar(nick), tpRechazar(nick), tpCancelar(), puede(accion), enServidor(nick), cargarJugadores()
 * }
 * Eventos de on(fn): { tipo: 'estado' | 'chat' | 'tp' | 'tpRespuesta' | 'chatFallo' | 'noleidos' | 'adjunto' |
 *                      'jugadores' | 'error-envio', … }
 */
export function juegoChat(juego, yo) {
  if (unico) return unico;
  const p = puente(juego);
  const oyentes = new Set();
  const avisar = (ev) => { for (const fn of oyentes) { try { fn(ev); } catch (e) { console.error('[chat] oyente', e); } } };
  const fuentes = new Map(); // 'alianza' | 'susurros:<nick minúsculas>' -> fuente
  let pidiendoJugadores = null;
  let jugadoresTs = 0;

  const j = {
    p, yo,
    servidor: true,
    conversaciones: [],
    tp: [],             // [{ nick, hasta }]
    tpSaliente: null,   // { nick, hasta } tu petición enviada (6.0.3)
    contadores: { alianza: 0, susurros: 0, tp: 0, pagos: 0 },
    limites: { alianza: MAX.alianza, susurro: MAX.susurros },
    jugadores: [],      // conectados al servidor (juego.jugadores, 6.0.3)
    rangos: new Map(),  // nick en minúscula -> rango leído de sus líneas del chat del clan del juego
    ultimoEntrante: null,
    listo: false,
    on(fn) { oyentes.add(fn); return () => oyentes.delete(fn); },

    get disponible() {
      if (!p.dentro) return 'fuera';
      if (!p.tiene('chat.estado')) return 'mod-viejo';
      if (!j.servidor) return 'otro-servidor';
      return 'si';
    },

    /** Lo que el jar sabe hacer: 'pedir' | 'aceptar' | 'rechazar' | 'cancelar' | 'jugadores' | 'aviso'. */
    puede(accion) {
      if (j.disponible !== 'si') return false;
      const rev = juego.rev ? juego.rev('chat.tp') : (p.tiene('chat.tp') ? 1 : 0);
      if (accion === 'pedir' || accion === 'aceptar') return rev >= 1;
      if (accion === 'rechazar' || accion === 'cancelar') return rev >= 2;
      if (accion === 'jugadores') return p.tiene('juego.jugadores');
      if (accion === 'aviso') return p.tiene('aviso');
      return false;
    },

    /** Rango del clan de ese nick según las líneas del chat del clan que ha visto tu juego, o null. */
    rangoDe(nick) {
      return typeof nick === 'string' ? j.rangos.get(nick.toLowerCase()) || null : null;
    },

    /** ¿Está ese jugador en el servidor? (lista del tabulador; si el jar no la da, se desconoce: null). */
    enServidor(nick) {
      if (!j.puede('jugadores') || !jugadoresTs) return null;
      return j.jugadores.some((x) => igual(x, nick));
    },

    async refrescar() {
      if (j.disponible === 'fuera' || j.disponible === 'mod-viejo') { j.listo = true; avisar({ tipo: 'estado' }); return; }
      try {
        const e = await p.pedir('chat.estado');
        j.servidor = e.servidor !== false;
        const conv = (e.canales && e.canales.susurros && Array.isArray(e.canales.susurros.conversaciones)) ? e.canales.susurros.conversaciones : [];
        j.conversaciones = conv.filter((c) => c && NICK.test(c.nick || '')).map((c) => ({
          nick: c.nick, ultimo: typeof c.ultimo === 'string' ? c.ultimo.slice(0, 120) : '', ts: Number(c.ts) || 0, noLeidos: Number(c.noLeidos) || 0,
        }));
        ponerTp(e.tp, e.tpSaliente);
        j.contadores = {
          alianza: Number(e.canales && e.canales.alianza && e.canales.alianza.noLeidos) || 0,
          susurros: Number(e.canales && e.canales.susurros && e.canales.susurros.noLeidos) || 0,
          tp: j.tp.length, pagos: Number(e.pagos && e.pagos.noLeidos) || 0,
        };
        if (e.limites) j.limites = { alianza: Number(e.limites.alianza) || MAX.alianza, susurro: Number(e.limites.susurro) || MAX.susurros };
        if (!j.ultimoEntrante) {
          const c = j.conversaciones.find((x) => x.noLeidos > 0 && !x.ultimo.startsWith('Tú:'));
          if (c) j.ultimoEntrante = c.nick;
        }
      } catch (err) {
        console.warn('[chat] chat.estado', err);
      }
      j.listo = true;
      if (j.disponible === 'si') {
        // con el chat sellado (23-chat-sellado.md), la web remota ya no pinta los privados: los pinta la página del jar
        p.pintar(remotoSinSusurros(juego) ? CANALES.filter((c) => c !== 'susurros') : CANALES);
        for (const f of fuentes.values()) if (f.cargaFallida) f.cargar(); // las que se pidieron antes de estar el mod
      }
      avisar({ tipo: 'estado' });
      j.cargarJugadores();
    },

    /** Lista de conectados al servidor (para Mensaje privado y Pedir TP con quien no tiene la app). */
    cargarJugadores(forzar = false) {
      if (!j.puede('jugadores')) return Promise.resolve(j.jugadores);
      if (pidiendoJugadores) return pidiendoJugadores;
      if (!forzar && Date.now() - jugadoresTs < JUGADORES_MS) return Promise.resolve(j.jugadores);
      pidiendoJugadores = p.pedir('juego.jugadores').then((r) => {
        j.jugadores = (r && Array.isArray(r.jugadores) ? r.jugadores : []).filter((n) => NICK.test(n || '')).slice(0, 500);
        jugadoresTs = Date.now();
        avisar({ tipo: 'jugadores' });
        return j.jugadores;
      }).catch(() => j.jugadores).finally(() => { pidiendoJugadores = null; });
      return pidiendoJugadores;
    },

    canal(canal, con) {
      const clave = canal === 'susurros' ? `susurros:${String(con).toLowerCase()}` : canal;
      if (!fuentes.has(clave)) fuentes.set(clave, crearFuente(canal, con));
      return fuentes.get(clave);
    },

    tpPedir: (nick) => p.pedir('chat.tp', { accion: 'pedir', nick }),
    tpAceptar: (nick) => p.pedir('chat.tp', { accion: 'aceptar', nick }).then((r) => { quitarTp(nick); return r; }),
    tpRechazar: (nick) => p.pedir('chat.tp', { accion: 'rechazar', nick }).then((r) => { quitarTp(nick); return r; }),
    tpCancelar: () => p.pedir('chat.tp', { accion: 'cancelar' }).then((r) => { j.tpSaliente = null; avisar({ tipo: 'tp' }); return r; }),
    abrirConversacion: (nick) => p.pedir('chat.abrir', { con: nick }).then(() => j.refrescar()),
    borrarConversacion: (nick) => p.pedir('chat.borrar', { con: nick }).then(() => { fuentes.delete(`susurros:${nick.toLowerCase()}`); return j.refrescar(); }),
  };

  function quitarTp(nick) {
    const antes = j.tp.length;
    j.tp = j.tp.filter((x) => !igual(x.nick, nick));
    if (j.tp.length !== antes) { j.contadores.tp = j.tp.length; avisar({ tipo: 'tp' }); }
  }

  function ponerTp(lista, saliente) {
    const ahora = Date.now();
    j.tp = (Array.isArray(lista) ? lista : []).filter((x) => x && NICK.test(x.nick || '') && Number(x.restanteMs) > 0)
      .map((x) => ({ nick: x.nick, hasta: ahora + Math.min(60000, Number(x.restanteMs)), total: Math.max(30000, Math.min(60000, Number(x.restanteMs))) }));
    j.tpSaliente = saliente && NICK.test(saliente.nick || '') && Number(saliente.restanteMs) > 0
      ? { nick: saliente.nick, hasta: ahora + Math.min(60000, Number(saliente.restanteMs)) } : null;
  }

  function crearFuente(canal, con) {
    const hilo = new Hilo();
    const esperando = new Map(); // id local -> reloj
    const f = {
      canal, con, hilo,
      // max sigue a j.limites: la fuente puede nacer (por un evento chat) antes de que llegue chat.estado con los límites
      capacidades: { responder: false, reaccionar: false, adjuntar: false, get max() { return canal === 'alianza' ? j.limites.alianza : j.limites.susurro; } },
      // 1-dic-2026: si el mod aún no está o falla la lectura, NO se da el hilo por cargado vacío (parecía que se
      // habían borrado los chats): se reintenta, y al volver a la pestaña o al estar el mod listo se vuelve a pedir.
      cargaFallida: false, // el historial no cargó (antes «fallo», que chocaba con el método fallo(motivo))
      sellado: false, // los privados viven en el chat sellado del jar: la web remota no los lee (23-chat-sellado.md)
      async cargar(intento = 0) {
        if (j.disponible !== 'si') { f.cargaFallida = true; return; }
        if (canal === 'susurros' && remotoSinSusurros(juego)) { f.sellado = true; f.cargaFallida = false; if (!hilo.cargado) hilo.todo([]); return; }
        try {
          const r = await p.pedir('chat.historial', { canal, con: canal === 'susurros' ? con : undefined, n: 100 });
          hilo.hayMas = !!r.hayMas;
          const ms = (Array.isArray(r.mensajes) ? r.mensajes : []).map(mensajeJuego).filter(Boolean);
          if (canal === 'alianza') ms.forEach(anotarRango);
          f.cargaFallida = false;
          hilo.todo(ms);
        } catch (err) {
          if (err && err.codigo === 'sellado') {
            // jar con chat sellado: no hay nada que reintentar; el hilo queda vacío y el chat lo abre el mod
            f.sellado = true;
            f.cargaFallida = false;
            if (!hilo.cargado) hilo.todo(hilo.mensajes.slice());
            return;
          }
          console.warn('[chat] chat.historial', err);
          f.cargaFallida = true;
          if (intento < 3) setTimeout(() => { if (f.cargaFallida) f.cargar(intento + 1); }, 1500 * (intento + 1));
          else if (!hilo.cargado) hilo.todo(hilo.mensajes.slice()); // lo que haya llegado en vivo; se reintenta al volver
        }
      },
      cargarMas: () => Promise.resolve(),
      noLeidos: () => (canal === 'alianza' ? j.contadores.alianza : (j.conversaciones.find((c) => igual(c.nick, con)) || {}).noLeidos || 0),
      marcarLeido() {
        if (j.disponible !== 'si' || !f.noLeidos()) return;
        if (canal === 'alianza') j.contadores.alianza = 0;
        else {
          const c = j.conversaciones.find((x) => igual(x.nick, con));
          if (c) { j.contadores.susurros = Math.max(0, j.contadores.susurros - c.noLeidos); c.noLeidos = 0; }
        }
        avisar({ tipo: 'noleidos' });
        p.pedir('chat.leido', { canal, con: canal === 'susurros' ? con : undefined }).catch(() => {});
      },
      enviar(texto) {
        const tmp = nuevoTmp();
        const local = { id: tmp, autor: yo, texto, ts: Date.now(), propio: true, reac: Object.create(null), estado: 'enviando' };
        hilo.poner(local);
        p.pedir('chat.enviar', { canal, con: canal === 'susurros' ? con : undefined, texto, tmp })
          .then(() => {
            esperando.set(tmp, setTimeout(() => {
              esperando.delete(tmp);
              const m = hilo.porId.get(tmp);
              if (m && m.estado === 'enviando') hilo.cambiar(tmp, { estado: 'sin-confirmar' });
            }, ECO_MS));
          })
          .catch((err) => {
            hilo.cambiar(tmp, { estado: 'sin-confirmar', motivo: err && err.codigo });
            avisar({ tipo: 'error-envio', codigo: err && err.codigo, canal, con });
          });
        return local;
      },
      reintentar(id) {
        const m = hilo.porId.get(id);
        if (!m || m.estado !== 'sin-confirmar') return;
        hilo.quitar(id);
        f.enviar(m.texto);
      },
      /** El servidor no dejó salir el último envío (chatFallo). */
      fallo(motivo) {
        const m = [...hilo.mensajes].reverse().find((x) => x.propio && (x.estado === 'enviando' || x.estado === 'sin-confirmar') && Date.now() - x.ts < 20000);
        if (!m) return false;
        clearTimeout(esperando.get(m.id));
        esperando.delete(m.id);
        hilo.cambiar(m.id, { estado: 'sin-confirmar', motivo });
        return true;
      },
      /** Eco del servidor o mensaje nuevo. */
      llega(msg) {
        if (msg.propio) {
          const prov = hilo.mensajes.find((x) => (x.estado === 'enviando' || x.estado === 'sin-confirmar') && mismoTexto(x.texto, msg.texto));
          if (prov) {
            clearTimeout(esperando.get(prov.id));
            esperando.delete(prov.id);
            hilo.cambiar(prov.id, { ...msg, estado: 'ok' });
            return true;
          }
        }
        return hilo.poner(msg);
      },
    };
    return f;
  }

  function anotarRango(msg) {
    if (!msg || typeof msg.rango !== 'string' || !msg.rango || typeof msg.autor !== 'string') return;
    j.rangos.set(msg.autor.toLowerCase(), msg.rango);
    if (j.rangos.size > 300) j.rangos.delete(j.rangos.keys().next().value);
  }

  p.on('chat', (d, meta) => {
    if (!d || !d.msg) return;
    const msg = mensajeJuego(d.msg);
    if (!msg) return;
    const repaso = !!(meta && meta.repaso);
    if (d.canal === 'alianza') {
      anotarRango(msg);
      const nuevo = j.canal('alianza').llega(msg);
      if (!msg.propio && nuevo && !repaso) j.contadores.alianza += 1;
    } else if (d.canal === 'susurros' && NICK.test(d.con || '')) {
      const nuevo = j.canal('susurros', d.con).llega(msg);
      let c = j.conversaciones.find((x) => igual(x.nick, d.con));
      if (!c) { c = { nick: d.con, ultimo: '', ts: 0, noLeidos: 0 }; j.conversaciones.unshift(c); }
      c.ultimo = msg.propio ? `Tú: ${msg.texto}` : msg.texto;
      c.ts = msg.ts;
      if (!msg.propio) {
        j.ultimoEntrante = d.con;
        if (nuevo && !repaso) { c.noLeidos += 1; j.contadores.susurros += 1; }
      }
      j.conversaciones.sort((a, b) => b.ts - a.ts);
    } else return;
    avisar({ tipo: 'chat', canal: d.canal, con: d.con, msg, repaso });
  });
  p.on('tp', (d, meta) => {
    const antes = new Set(j.tp.map((x) => x.nick.toLowerCase()));
    ponerTp(d && d.lista, d && d.saliente);
    j.contadores.tp = j.tp.length;
    const nuevas = (meta && meta.repaso) ? [] : j.tp.filter((x) => !antes.has(x.nick.toLowerCase())).map((x) => x.nick);
    avisar({ tipo: 'tp', nuevas });
  });
  p.on('tpRespuesta', (d, meta) => {
    if (!d || typeof d.estado !== 'string') return;
    const nick = NICK.test(d.nick || '') ? d.nick : null;
    if (['aceptada', 'caducada', 'cancelada', 'rechaza'].includes(d.estado) && j.tpSaliente && (!nick || igual(nick, j.tpSaliente.nick))) j.tpSaliente = null;
    avisar({ tipo: 'tpRespuesta', nick, estado: d.estado, repaso: !!(meta && meta.repaso) });
  });
  p.on('chatFallo', (d, meta) => {
    if (!d || !NICK.test(d.con || '')) return;
    const f = fuentes.get(`susurros:${d.con.toLowerCase()}`);
    if (f) f.fallo(d.motivo || 'fallo');
    avisar({ tipo: 'chatFallo', con: d.con, motivo: d.motivo || 'fallo', repaso: !!(meta && meta.repaso) });
  });
  p.on('noleidos', (d) => {
    if (!d) return;
    j.contadores = { alianza: Number(d.alianza) || 0, susurros: Number(d.susurros) || 0, tp: Number(d.tp) || 0, pagos: Number(d.pagos) || 0 };
    avisar({ tipo: 'noleidos' });
  });
  p.on('adjunto', (d) => avisar({ tipo: 'adjunto', datos: d || {} }));
  // al volver la conexión con el mod, lo que llegó mientras tanto no estaba: se recargan los hilos ya abiertos
  p.on('conexion', () => j.refrescar().then(() => { for (const f of fuentes.values()) if (f.hilo.cargado) f.cargar(); }));

  unico = j;
  j.refrescar();
  return j;
}

/** Solo para pruebas: olvida la instancia única. */
export function _olvidar() { unico = null; }
