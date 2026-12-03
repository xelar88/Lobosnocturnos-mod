// Chat · avisos en toda la app (una sola vez por página, desde la carcasa). Lo que pasa en los canales mientras el
// jugador está en otra sección u otra conversación:
//   - Con la app A LA VISTA: avisos de la web (toasts) con los mismos canales, colores y textos que los avisos en
//     pantalla del mod (chat/AvisosHud 6.0.3): «Susurro · nick», «Teletransporte · nick», «Clan (app) · nick»…, con
//     sus acciones (Responder, Aceptar / Rechazar, Ir al mensaje). Y la campana (avisos.poner).
//   - Con la app CERRADA (el navegador sigue vivo hasta 10 min): la web no suena ni pinta nada; lo del chat privado
//     del clan (WebSocket del worker, que el mod no oye) se le pasa al mod con la op «aviso» para que lo enseñe en
//     pantalla. Susurros, Alianza y TP los avisa el propio mod (los lee él).
//   - Al leer el chat del clan en la web: chat.leido {canal:"clan"} apaga el aviso en pantalla del mod.

import { toast } from '../ui/toast.js';
import * as avisos from '../avisos.js';
import * as router from '../router.js';
import { teNombra } from './texto.js';
import { fuenteClan } from './fuente-clan.js';
import { juegoChat } from './fuente-juego.js';
import { reglasWeb } from '../reglas/estado.js';
import { instalarAvisos as instalarAvisosReglas } from '../reglas/vista.js';

let instalado = false;
const RESPUESTA = {
  enviada: (n) => `Petición de TP enviada a ${n}.`,
  aceptada: (n) => `${n} ha aceptado tu TP.`,
  llegada: (n) => `Teletransportado a ${n}.`,
  caducada: (n) => (n ? `Tu petición de TP a ${n} ha caducado.` : 'Tu petición de TP ha caducado.'),
  cancelada: (n) => `Has cancelado el TP a ${n}.`,
  rechaza: (n) => `${n} no acepta peticiones de TP.`,
  'sin-solicitudes': () => 'No hay peticiones de TP que aceptar.',
};

/** ¿Lo está viendo ya? (app a la vista, pestaña del navegador visible y esa ruta abierta) */
function viendo(juego, ruta) {
  if (juego.visible === false || document.visibilityState === 'hidden') return false;
  return location.hash.toLowerCase() === ruta.toLowerCase();
}
const aLaVista = (juego) => juego.visible !== false && document.visibilityState !== 'hidden';

/**
 * instalar({ juego, sesion }) -> { jc, clanF, rw }
 * Crea las dos fuentes del chat y el estado de las reglas remotas (una sola vez por página) y engancha los avisos.
 * Con el jar 6.0.4 (rw.activo) el TP y todo lo que no es Alianza ni Privados lo avisa la parte genérica
 * (js/reglas/vista.js): aquí se callan los avisos de TP de 6.0.3 para no salir dos veces.
 */
export function instalar({ juego, sesion }) {
  const yo = sesion.nick;
  const clanF = fuenteClan(yo);
  const jc = juegoChat(juego, yo);
  const rw = reglasWeb(juego);
  if (instalado) return { jc, clanF, rw };
  instalado = true;
  instalarAvisosReglas({ juego, rw });
  if (juego.listo && juego.listo.then) juego.listo.then(() => rw.refrescar());

  // ---------- canales del servidor (los lee el mod) ----------
  jc.on((ev) => {
    if (ev.repaso) return;
    if (ev.tipo === 'chat' && ev.canal === 'susurros' && !ev.msg.propio) {
      const ruta = `#/chat/susurros/${ev.con.toLowerCase()}`;
      if (viendo(juego, ruta)) return;
      avisos.poner({ tipo: 'susurro', nick: ev.con, titulo: `Privado de ${ev.con}`, texto: ev.msg.texto.slice(0, 80), ruta });
      if (!aLaVista(juego)) return; // con la app cerrada lo avisa el mod en pantalla
      toast({
        canal: 'susurro', nick: ev.con, texto: ev.msg.texto.slice(0, 120), clave: `susurro:${ev.con.toLowerCase()}`,
        acciones: [{ rotulo: 'Responder', alPulsar: () => router.ir(ruta) }],
      });
    } else if (ev.tipo === 'chat' && ev.canal === 'alianza' && !ev.msg.propio && teNombra(ev.msg, yo)) {
      if (viendo(juego, '#/chat/alianza') || !aLaVista(juego)) return;
      avisos.poner({ tipo: 'mencion', nick: ev.msg.autor, titulo: `${ev.msg.autor} te ha nombrado en la Alianza`, texto: ev.msg.texto.slice(0, 80), ruta: '#/chat/alianza' });
      toast({ canal: 'alianza', nick: ev.msg.autor, texto: ev.msg.texto.slice(0, 120), clave: 'alianza', acciones: [{ rotulo: 'Ir al mensaje', alPulsar: () => router.ir('#/chat/alianza') }] });
    } else if (ev.tipo === 'tp' && ev.nuevas && ev.nuevas.length && !rw.activo) {
      for (const nick of ev.nuevas) {
        avisos.poner({ tipo: 'tp', nick, titulo: `${nick} quiere ir hacia ti`, texto: 'Petición de TP', ruta: '#/chat/clan' });
        // en el chat ya está la bandeja de TP con Aceptar y Rechazar: el aviso sobraría
        if (!aLaVista(juego) || location.hash.startsWith('#/chat')) continue;
        const t = jc.tp.find((x) => x.nick === nick);
        const acciones = [{ rotulo: 'Aceptar', tecla: 'si', alPulsar: () => jc.tpAceptar(nick).then(() => toast({ tipo: 'ok', texto: `TP aceptado: ${nick} viene hacia ti.` }), (e) => toast({ tipo: 'error', texto: e && e.codigo === 'denegado' ? 'Esa petición ya no está viva.' : 'No se ha podido aceptar el TP.' })) }];
        if (jc.puede('rechazar')) acciones.push({ rotulo: 'Rechazar', tecla: 'no', alPulsar: () => jc.tpRechazar(nick).catch(() => toast({ tipo: 'error', texto: 'No se ha podido rechazar el TP.' })) });
        toast({ canal: 'tp', nick, texto: 'quiere ir hacia ti', hasta: t ? t.hasta : undefined, clave: `tp:${nick.toLowerCase()}`, duracion: t ? Math.max(3000, t.hasta - Date.now() + 500) : 8000, acciones });
      }
    } else if (ev.tipo === 'tpRespuesta' && RESPUESTA[ev.estado] && !rw.activo) {
      if (!aLaVista(juego)) return;
      const malo = ev.estado === 'rechaza' || ev.estado === 'caducada' || ev.estado === 'sin-solicitudes';
      toast({ tipo: malo ? 'info' : 'ok', texto: RESPUESTA[ev.estado](ev.nick || 'ese jugador'), clave: 'tp-respuesta' });
    } else if (ev.tipo === 'chatFallo') {
      if (!aLaVista(juego)) return;
      const texto = ev.motivo === 'desactivados' ? `${ev.con} tiene los mensajes privados desactivados: no le ha llegado.` : `Tu mensaje a ${ev.con} no ha salido.`;
      toast({ tipo: 'error', texto, clave: `fallo:${ev.con.toLowerCase()}` });
    }
  });

  // ---------- chat privado del clan (worker): el mod no lo oye ----------
  let avisadosAlMod = 0;
  clanF.on((ev) => {
    if (ev.tipo === 'mensaje' && !ev.msg.propio) {
      if (!aLaVista(juego)) {
        // app cerrada: que lo enseñe el mod (op «aviso», 6.0.3). La web no suena por su cuenta.
        if (jc.puede('aviso')) {
          avisadosAlMod += 1;
          juego.pedir('aviso', { canal: 'clan', autor: ev.msg.autor, texto: String(ev.msg.texto || '').replace(/\[\[media:[0-9a-f]{12}\]\]/g, '[archivo]').slice(0, 80) }).catch(() => {});
        }
        return;
      }
      if (viendo(juego, '#/chat/clan')) return;
      if (teNombra(ev.msg, clanF.yo)) {
        avisos.poner({ tipo: 'mencion', nick: ev.msg.autor, titulo: `${ev.msg.autor} te ha nombrado`, texto: ev.msg.texto.slice(0, 80), ruta: '#/chat/clan' });
        toast({ canal: 'clan', nick: ev.msg.autor, texto: ev.msg.texto.slice(0, 120), clave: 'clan', acciones: [{ rotulo: 'Ir al mensaje', alPulsar: () => router.ir('#/chat/clan') }] });
      }
    } else if (ev.tipo === 'noleidos' && clanF.noLeidos() === 0 && jc.puede('aviso')) {
      // leído en la web: fuera el aviso en pantalla del chat del clan
      if (avisadosAlMod > 0) { avisadosAlMod = 0; juego.pedir('chat.leido', { canal: 'clan' }).catch(() => {}); }
    }
  });

  return { jc, clanF, rw };
}
