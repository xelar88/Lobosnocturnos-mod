// Chat · un hilo de mensajes en memoria (Clan, Alianza o una conversación de Susurros). Ordenado por hora, sin
// duplicados por id, con los mensajes propios «enviando» hasta que llega su confirmación. La vista se suscribe con
// on(fn) y recibe { tipo: 'todo' | 'nuevo' | 'cambia' | 'antiguos' | 'quita', msg?, lista? }.

let tmpN = 0;
export const nuevoTmp = () => `t${Date.now().toString(36)}${(tmpN++).toString(36)}`;

export class Hilo {
  constructor() {
    this.mensajes = [];
    this.porId = new Map();
    this.oyentes = new Set();
    this.cargado = false;
    this.hayMas = false;
  }

  on(fn) { this.oyentes.add(fn); return () => this.oyentes.delete(fn); }

  avisar(ev) {
    for (const fn of this.oyentes) {
      try { fn(ev); } catch (e) { console.error('[chat] oyente del hilo', e); }
    }
  }

  /** Sustituye todo (al entrar o al reconectar). */
  todo(lista) {
    const vistos = new Map();
    for (const m of lista) vistos.set(m.id, m);
    // los propios aún sin confirmar no se pierden al reconectar
    for (const m of this.mensajes) if (m.estado && m.estado !== 'ok' && !vistos.has(m.id)) vistos.set(m.id, m);
    this.mensajes = [...vistos.values()].sort((a, b) => a.ts - b.ts);
    this.porId = new Map(this.mensajes.map((m) => [m.id, m]));
    this.cargado = true;
    this.avisar({ tipo: 'todo' });
  }

  /** Añade uno al final (o en su sitio si llega desordenado). Devuelve false si ya estaba. */
  poner(msg) {
    if (this.porId.has(msg.id)) return false;
    this.porId.set(msg.id, msg);
    let i = this.mensajes.length;
    while (i > 0 && this.mensajes[i - 1].ts > msg.ts) i--;
    this.mensajes.splice(i, 0, msg);
    this.avisar({ tipo: 'nuevo', msg, alFinal: i === this.mensajes.length - 1 });
    return true;
  }

  /** Mensajes más antiguos que los que hay (páginas del historial). */
  antiguos(lista) {
    const nuevos = lista.filter((m) => !this.porId.has(m.id)).sort((a, b) => a.ts - b.ts);
    if (!nuevos.length) { this.avisar({ tipo: 'antiguos', lista: [] }); return; }
    for (const m of nuevos) this.porId.set(m.id, m);
    this.mensajes = [...nuevos, ...this.mensajes].sort((a, b) => a.ts - b.ts);
    this.avisar({ tipo: 'antiguos', lista: nuevos });
  }

  /** Cambia un mensaje (reacciones, estado de envío). `nuevo` puede traer otro id (el real del servidor). */
  cambiar(id, nuevo) {
    const viejo = this.porId.get(id);
    if (!viejo) return null;
    const msg = { ...viejo, ...nuevo };
    const i = this.mensajes.indexOf(viejo);
    this.mensajes[i] = msg;
    this.porId.delete(id);
    if (this.porId.has(msg.id) && msg.id !== id) {
      // el eco llegó antes que el acuse: sobra el provisional
      this.mensajes.splice(i, 1);
      this.avisar({ tipo: 'quita', id });
      return this.porId.get(msg.id);
    }
    this.porId.set(msg.id, msg);
    this.avisar({ tipo: 'cambia', msg, antes: id });
    return msg;
  }

  quitar(id) {
    const m = this.porId.get(id);
    if (!m) return;
    this.porId.delete(id);
    this.mensajes.splice(this.mensajes.indexOf(m), 1);
    this.avisar({ tipo: 'quita', id });
  }
}
