/**
 * Backend de presencia del clan Lobos Nocturnos.
 * Cloudflare Worker + un Durable Object por clan (estado consistente y compartido).
 *
 * Presencia, registro de usuarios y puntos del clan (salvajes debilitados).
 *
 *   POST /ping?clan=<key>    {name, firma}  -> {online:[...]}   (la lista solo a un miembro del clan con su firma; si no, [])
 *   POST /leave?clan=<key>   {name}  -> {ok:true}
 *   GET  /online?clan=<key>          -> {online:[...], count:n}  (cerrado: bot con PUENTE_TOKEN, admin o miembro identificado)
 *   POST /privacidad?clan=<key> {version, ranking} -> {ok, version, ranking}   acepta la politica (0 = la retira)
 *   GET  /privacidad?clan=<key>      -> {ok, version, ranking, t, vigente}
 *   POST /privacidad/borrar?clan=<key> -> {ok, borrado:true}   borra todo lo del jugador
 *        (las tres: Authorization: Bearer <permiso de /web-token o /media-token> | Bearer <Nick>:<firma> |
 *         X-Lobos-Nick + X-Lobos-Firma | cuerpo {name, firma}. Sin 'pv:<nick>' aceptado, /alta, /ping y /kill
 *         contestan 200 y no guardan nada.)
 *   POST /purga?clan=<key>[&simular=1]  (admin, y el cron diario) borra datos antiguos por plazos fijos
 *   POST /alta?clan=<key>    {name,mod,ver} -> {ok:true}   (registro de usuarios)
 *   GET  /usuarios?clan=<key>        -> {usuarios:[...]}   (admin: ADMIN_TOKEN o RESET_TOKEN)
 *   POST /bloquear|/desbloquear|/borrar?clan=<key> {name,motivo} (admin; borrar quita altas y puntos)
 *   POST /media-token?clan=<key> {name,firma} -> {ok,token}  (permiso 10 min para subir medios, solo miembros)
 *   POST /web-token?clan=<key> {name,firma}      -> {ok,token}  (v1: app web 12 h, jars <= 5.16)
 *   POST /web-token?clan=<key> {name,firma,v:2}  -> {ok,billete,avist}  (sesion v2, parte 09 4.1: billete
 *        "v2|clan|Nick|entrar|exp|azar|hmac" de 60 s y un solo uso, que canjea media.py en /entrar; avist de 12 h)
 *   GET  /estado-miembro?clan=<key>&name=  (cabeceras X-Lobos-Ts y X-Lobos-Firma = HMAC de MEDIA_SECRET) -> {ok,alta,miembro,bloqueado}
 *        (media.py lo consulta para borrar las sesiones de un expulsado o bloqueado)
 *   GET  /menu?clan=<key>  (cabeceras X-Lobos-Nick y X-Lobos-Firma: la firma de la instalacion, nunca en la URL)
 *        -> {ok, version, pestanas:[{id, nombre, icono, ruta?|accion?, orden, grupo:'arriba'|'abajo', respaldo?, contador?}]}
 *        Pestañas de la barra del receptor (mod 6.0.0): no van en el jar. Sin nada guardado, MENU_SERIE.
 *   POST /menu?clan=<key> {pestanas:[...]} (admin) pone la lista sin desplegar; {pestanas:null} vuelve a MENU_SERIE.
 *   GET  /reglas?clan=<key>  (público, ETag/304) -> {ok, firma, cuerpo} documento de reglas del chat (mod 6.0.4)
 *   POST /reglas?clan=<key> {firma, cuerpo} (admin) documento firmado con Ed25519 (REGLAS_PUBLICA), versión mayor
 *   WS   /chat {t:'hola', token:'v2|clan|Nick|chat|exp|azar|hmac'} el billete "chat" (5 min) que media.py da a la web
 *   POST /kill?clan=<key>    {name,pokemon,id,nivel,firma} -> {ok,puntos,total}  (salvaje debilitado)
 *   GET  /ranking?clan=<key>         -> {ranking:[...], jugadores, total}  (lo lee el bot Lobosmon; solo salen los
 *        jugadores con ranking:true en /privacidad: por defecto, nadie)
 *   POST /reiniciar?clan=<key>       -> {ok,borrados}  (Authorization: Bearer RESET_TOKEN)
 *   GET  /conexiones?clan=<key>&en=|desde=&hasta= -> {sesiones:[...]}  (admin; registro interno)
 *   GET  /chatlog?clan=<key>&desde=&hasta=   -> {mensajes:[...]}  (admin; chat del clan, 30 dias)
 *   GET  /chat?clan=<key>  (WebSocket) chat privado del clan, solo miembros aprobados
 *   POST /puente?clan=<key> {name, texto}  (bot de Discord, PUENTE_TOKEN) escribe en el chat del clan con el nick de un miembro
 *   GET  /puente-ws?clan=<key> (WebSocket, PUENTE_TOKEN) el bot de Discord recibe lo que se dice en el chat del clan
 *   POST /miembro?clan=<key> {name, ok} / GET /miembros  (admin; tambien !aceptar desde el chat)
 *   WS   /chat {t:'monedas', accion:'ver'|'reclamar'|'comprar'|'equipar'} LoboCoins (misiones semanales y tienda rotativa, monedas.js)
 *        Bloque 2 (24-nov-2026): las misiones se cobran solas ('reclamar' ya no hace nada), comprar no equipa,
 *        logros que se ganan (logros.js) y lecturas nuevas por el mismo WebSocket:
 *        {t:'perfil', nick?} {t:'inicio'} {t:'album'} {t:'logros'} {t:'visto', ids:[]}; el worker avisa con {t:'novedad'}.
 *        Ordenes de admin nuevas: !trofeo Nick id, !monedas Nick cantidad motivo.
 *   GET  /ranking?clan=<key>&semana=<lunes AAAA-MM-DD> | &mes=<AAAA-MM> | &periodos=1  -> podio guardado de un periodo cerrado
 *
 * Historico (bloque 0, 24-nov-2026): 'h:<nick>' registro de por vida (se pliega el 'w:' de la semana al cambiar
 * de lunes), 'hist:sem:<lunes>' y 'hist:mes:<AAAA-MM>' foto del ranking del periodo cerrado, 'hist:actual' el periodo abierto.
 *   GET  /health                     -> {ok:true}
 */

const TTL_MS = 150000;        // se considera desconectado tras 2,5 ciclos de ping (el mod pinguea cada 60 s)
const GRACIA_MS = 330000;     // salir y volver antes de esto (cambio de mundo, reconexion) es la misma sesion. Cuenta desde
                              // el ultimo ping: tiene que ser mayor que TTL_MS (2-dic-2026: con 120000 se partia cada corte)
const DIAS_REGISTRO_CHAT = 30; // dias que se guarda el registro del chat del clan (las conexiones: DIAS_SESIONES)

// Chat privado del clan (WebSocket). La alianza no lo ve: va por aqui y no por /clan chat.
const CHAT_MAX_TEXTO = 256;
const CHAT_HISTORIAL = 100;   // mensajes guardados; al entrar se mandan los de las ultimas 48 h
const CHAT_RAFAGA_MS = 5000;
const CHAT_RAFAGA_MAX = 5;    // mensajes por ventana y conexion
const CHAT_MAX_SOCKETS = 200;
const CLAN_TELEGRAM = 'lobosnocturnos'; // el clan al que van las ordenes del bot de Telegram
const NOMBRE_OK = /^[A-Za-z0-9_]{2,16}$/;

// Topes contra abusos: la URL es publica (va dentro del jar), asi que nada crece sin limite.
const MODS = new Set(['pokechat', 'pokegear']);
const MAX_ONLINE = 64;        // entradas en la lista de conectados
const MAX_USUARIOS = 400;     // altas distintas en el registro
const MAX_AVISOS_HORA = 6;    // mensajes a Telegram por hora

// Puntos: cada salvaje debilitado vale PUNTOS_KILL. La URL es publica, asi que hay topes.
const PUNTOS_KILL = 2;
const RAFAGA_MS = 20000;      // ventana anti-spam por nick
const RAFAGA_MAX = 6;         // kills por ventana (un doble puede debilitar dos a la vez)
const FIRMA_OK = /^[0-9a-f]{32}$/; // secreto que genera cada PokeChat; el primero que suma con un nick se lo queda
const FIRMAS_MAX = 3; // PCs por nick (el mismo jugador en casa y en otro sitio), los permite el admin por Telegram
const UUID_OK = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i; // el mod manda el UUID del Pokemon
const AVISO_KILLS_HORA = 120; // a partir de aqui se avisa a Telegram (una vez al dia por nick), sin cortar
const AVISO_KILLS_SIN_PING = 5; // salvajes en un dia sin estar conectado (sin ping): huele a script
const IDS_CLAN = 2000;        // salvajes recordados en todo el clan para no contar uno dos veces: 'idsclan' = [[uuid, ms]]
const DEDUP_MS = 24 * 3600000; // ...y solo durante 24 h: el UUID de un Pokemon no se guarda mas tiempo ni dentro de 'p:<nick>'
const MAX_ALTAS_IP_DIA = 5;   // nicks nuevos por IP (o /64 de IPv6) cada 24 h
const MAX_CUERPO = 4096;      // bytes de un POST normal (un cuerpo de 50 MB tumbaba el objeto)
const MAX_CUERPO_MENU = 16384; // POST /menu del admin: hasta 22 pestañas
const MAX_CUERPO_REGLAS = 160000; // POST /reglas del admin: {firma, cuerpo} con un documento de 64 KB escapado

// Barra del receptor (mod 6.0.0, docs/rediseno/v3/13-mod-receptor.md). El mod la pide con GET /menu y la guarda en
// cache; la web pone encima el lado y las cifras (no leidos, avisos, saldo). Una pestaña nueva: se añade aqui (y se
// despliega) o se manda con POST /menu (admin), sin jar nuevo. Iconos: ids de objetos de Minecraft ('lobos:cara' = la
// cara del jugador). Acciones que hace el mod solo: ajustes, cerrar, afk; cualquier otra ruta o accion va a la web.
// Sube MENU_VERSION al cambiar esta lista.
const MENU_VERSION = 12; // 3-dic-2026: Torneos puesto y quitado (la version sube para que el mod refresque)
const MENU_SERIE = [
  { id: 'inicio', nombre: 'Inicio', icono: 'minecraft:campfire', ruta: '#/inicio', orden: 1, grupo: 'arriba' },
  { id: 'chat', nombre: 'Chat', icono: 'minecraft:writable_book', ruta: '#/chat/clan', orden: 2, grupo: 'arriba' },
  { id: 'wiki', nombre: 'Wiki', icono: 'minecraft:book', ruta: '#/wiki', orden: 3, grupo: 'arriba' },
  { id: 'clan', nombre: 'Clan', icono: 'minecraft:white_banner', ruta: '#/clan/ranking', orden: 4, grupo: 'arriba' },
  { id: 'funciones', nombre: 'Funciones', icono: 'minecraft:command_block', ruta: '#/funciones', orden: 5, grupo: 'arriba' },
  { id: 'afk', nombre: 'AFK', icono: 'minecraft:red_bed', accion: 'afk', orden: 0, grupo: 'abajo' },
  { id: 'buscar', nombre: 'Buscar', icono: 'minecraft:spyglass', accion: 'buscar', orden: 1, grupo: 'abajo' },
  { id: 'monedas', nombre: 'LoboCoins', icono: 'minecraft:gold_nugget', ruta: '#/clan/tienda', orden: 2, grupo: 'abajo' },
  { id: 'avisos', nombre: 'Avisos', icono: 'minecraft:bell', accion: 'avisos', orden: 3, grupo: 'abajo' },
  { id: 'ajustes', nombre: 'Ajustes', icono: 'minecraft:comparator', accion: 'ajustes', orden: 4, grupo: 'abajo' },
  { id: 'perfil', nombre: 'Perfil', icono: 'lobos:cara', ruta: '#/perfil', orden: 5, grupo: 'abajo' },
  { id: 'cerrar', nombre: 'Cerrar', icono: 'minecraft:barrier', accion: 'cerrar', orden: 6, grupo: 'abajo' },
];
const MENU_ID = /^[a-z0-9-]{1,20}$/;
const MENU_ICONO = /^[a-z0-9_.-]{1,32}:[a-z0-9_./-]{1,64}$/;
const MENU_RUTA = /^#\/[a-z0-9_-]{1,30}(\/[a-z0-9_-]{1,30}){0,4}$/;
const MENU_ACCION = /^[a-z]{1,16}$/;
const MAX_CUERPO_TG = 65536;  // los updates de Telegram son mas grandes
const CHAT_MIN_MAX = 20;      // mensajes por minuto y conexion
const CHAT_SOCKETS_NICK = 2;  // conexiones a la vez por nick (la mas vieja se cierra)
const CHAT_SOCKETS_IP = 6;    // conexiones a la vez por IP
const MAX_SES_DIA = 20000;    // sesiones guardadas por dia (tope de tamano de 'ses:<dia>')
const MAX_LOG_DIA = 4000;     // mensajes del chat guardados por dia (tope de 'log:<dia>')
const DIAS_SESIONES = 30;     // dias que se guarda el registro de conexiones ('ses:<dia>'); 180 hasta el 3-dic-2026
const REAC_RAFAGA_MS = 10000;
const REAC_RAFAGA_MAX = 10;   // reacciones por ventana y conexion (cada una reescribe 'chat:hist' entero)
const MONEDAS_RAFAGA_MS = 10000;
const MONEDAS_RAFAGA_MAX = 10; // mensajes 'monedas' por ventana y conexion (la app vieja podia pedir 'ver' en bucle)
// Reaccion: un emoji (hasta 8 puntos de codigo: banderas, tonos de piel, secuencias con ZWJ) o un atajo :nombre:.
// Texto libre no: con "__proto__" el mapa de reacciones devolvia Object.prototype y el objeto reventaba.
const EMOJI_OK = /^(?:[\p{Extended_Pictographic}\u{1F1E6}-\u{1F1FF}][\p{Extended_Pictographic}\u{1F1E6}-\u{1F1FF}\u200D\uFE0F\u{1F3FB}-\u{1F3FF}]{0,7}|:[A-Za-z0-9_]{2,24}:)$/u;
const PICOS_DIAS = 7;         // dias de ritmo de puntos guardados por nick (para fijar los topes con datos); 21 hasta el 3-dic-2026
const LEAVE_FIRMA_DESDE = [5, 17]; // desde esta version el mod firma /leave; las anteriores siguen saliendo sin firma
const TOP_HISTORICO = 10;     // filas guardadas en la foto de cada semana y mes
const PERFIL_MIN_MAX = 20;    // mensajes 'perfil' por minuto y conexion
const AMIGOS_MAX = 60;          // amigos por jugador ('am:<nick>'), gente de fuera del clan a mano
const AMIGOS_MIN_MAX = 30;      // ordenes {t:'amigos'} por minuto y conexion
const TORNEOS_MIN_MAX = 40;   // ordenes {t:'torneos'} por minuto y conexion (torneos.js)
const ADMIN_MIN_MAX = 30;     // ordenes {t:'admin'} por minuto y conexion (bloque 12, Manada)
// Wiki: secciones del servidor que rellenan los admins a mano desde la web (1-dic-2026). 'wk:<seccion>' = [entradas]
const WIKI_SECCIONES = ['torre', 'safari', 'spawn', 'misiones', 'recompensas', 'trabajos', 'fusiones', 'skins'];
const WIKI_MAX = 300;           // entradas por seccion (raids: 253 jefes)
const WIKI_MIN_MAX = 40;        // ordenes {t:'wiki'} por minuto y conexion

/** Una ficha de la wiki limpia (la usan la web por el WebSocket y el volcado de admin por HTTP). null si no vale. */
function fichaWiki(e, id, por, now) {
  e = e && typeof e === 'object' ? e : {};
  const txt = (v, n) => (typeof v === 'string' ? v.replace(/[\u0000-\u0009\u000b-\u001f\u007f]/g, '').trim().slice(0, n) : '');
  const titulo = txt(e.titulo, 80);
  if (!titulo) return null;
  const pokemon = (Array.isArray(e.pokemon) ? e.pokemon : []).filter((p) => typeof p === 'string' && /^[a-z0-9-]{1,40}$/.test(p)).slice(0, 12);
  const datos = (Array.isArray(e.datos) ? e.datos : [])
    .filter((d) => Array.isArray(d) && d.length === 2)
    .map(([k, v]) => [txt(k, 30), txt(v, 120)]).filter(([k, v]) => k && v).slice(0, 12);
  return {
    id: id || (now.toString(36) + Math.floor(Math.random() * 1296).toString(36)).slice(-12),
    titulo, texto: txt(e.texto, 1500), pokemon, datos, por: txt(por, 40) || 'admin', fecha: new Date(now).toISOString(),
  };
}
const MAX_ADM_DIA = 500;      // entradas del registro de admins por dia ('adm:<dia>')
const DIAS_ADM = 90;          // dias que se guarda el registro de admins
const TOPE_REGALO = 1000;     // LoboCoins por orden !monedas
const TOPE_TROFEOS = 50;      // trofeos por jugador
const RIVALES_SEMANA = 100;   // entrenadores distintos apuntados por semana
const PERIODO_OK = /^\d{4}-\d{2}(-\d{2})?$/;
// Chat de la web nueva (bloque 7, parte 06 W1-W9). Todo es aditivo: los clientes sin v:2 reciben lo de siempre.
/** 08-14: novedades para el aviso del mod (texto y monedas; nada más). Como mucho 10 por respuesta. */
function premiosParaMod(nuevas) {
  return nuevas.slice(0, 10).map((n) => ({ texto: String(n.texto || '').slice(0, 120), monedas: n.monedas || 0 }));
}
const TMP_OK = /^[A-Za-z0-9_-]{1,24}$/;   // acuse del envio: lo inventa el cliente y se le devuelve solo a el
const MEDIO_OK = /^[0-9a-f]{12}$/;
const DIA_OK = /^\d{4}-\d{2}-\d{2}$/;
const LEIDO_CADA_MS = 30000;   // 'l:<nick>' se escribe como mucho una vez cada 30 s; el resto en memoria
const HIST_CADA_MS = 1000;     // paginas de historial por dia: una por segundo y conexion
const MIEMBROS_CADA_MS = 5000; // lista de miembros: una cada 5 s y conexion
const MENCIONES_MAX = 10;      // @nicks mirados por mensaje para calcular 'para'
// notas privadas del clan (repaso 18, fallo 23): mensaje a un miembro desconectado; lo lee al abrir la app
const NOTAS_MAX = 30;          // notas guardadas por destinatario (se tiran las mas viejas)
const NOTAS_DIAS = 30;         // una nota sin leer caduca a los 30 dias
const NOTA_MIN_MAX = 6;        // notas por minuto y conexion
const ID_NOTA_OK = /^[0-9a-f]{10}$/;

// ---------- Privacidad (3-dic-2026, revision de Diosesmon; docs/PRIVACIDAD.md de lobos-nocturnos) ----------
// 'pv:<nick>' = {version, ranking, t}: lo que el jugador acepto con POST /privacidad. Sin version >= 1 no se guarda
// NADA suyo: /alta, /ping y /kill contestan 200 y lo tiran (los jars viejos no fallan), y no entra al chat ni recibe
// permisos (web-token, media-token). En el ranking solo sale quien tiene ranking:true.
const POLITICA_VERSION = 1;     // version vigente de la politica (la misma que nucleo/Privacidad.VERSION del mod)
const DIAS_FIRMA_NUEVA = 7; // tras ligar la primera firma a un nick que ya tenía datos, días sin poder pedir su borrado
const PRIVACIDAD_EN_CHAT = true; // sin politica aceptada tampoco hay chat del clan ni permisos de la app (false: solo se corta la ingesta)
// Plazos de la purga diaria (scheduled -> /purga). Si cambian, cambia docs/PRIVACIDAD.md.
const DIAS_INACTIVO = 365;      // jugador sin actividad en 12 meses: se borra todo lo suyo
const DIAS_SIN_POLITICA = 90;   // datos de antes de la politica de quien nunca la acepto: 90 dias desde la primera purga
const DIAS_RETIRADA = 30;       // consentimiento retirado (version 0) sin pedir el borrado: 30 dias
const DIAS_DETALLE = 30;        // detalle de caza (ultima especie, ritmo por dia, contadores de la semana): 30 dias sin cazar
const DIAS_PENDIENTE = 30;      // solicitud de entrada al chat sin contestar
const DIAS_HISTORICO = 730;     // podios guardados de semanas y meses cerrados ('hist:'), y la temporada anterior
const DIAS_TORNEO = 365;        // torneos acabados
// Claves propias de un jugador (ademas de 'u:<nick>:<mod>'). 'b:<nick>' (bloqueo) NO se borra: si no, borrarse quitaria un veto.
const PREFIJOS_JUGADOR = ['p:', 's:', 'sl:', 'm:', 'q:', 'r:', 'c:', 'w:', 'h:', 'am:', 'n:', 'l:', 'pv:'];

// Si quieres cerrar el backend solo a tu gente, pon aqui los nicks (en minusculas).
// Lista vacia = cualquiera que sepa la URL puede escribir.
const ALLOWLIST = [];

import {
  misionesDe, tiendaDe, semanaVacia, progreso, articulo, TIPOS, PREMIO_TODAS, registroVacio, plegar,
  liquidar, anotarNovedad, cifrasVida, vuelveEn, CATALOGO, EN_VENTA, siempreEnVenta, POOL_V2_DESDE, NIVEL_FUERTE, caminar, estadoCamino,
} from './monedas.js';
import {
  valores, evaluar, haySubida, titulosDe, estadoLogros, logroCerca, catalogoLogros, nombreSubida, trofeo, TROFEOS, TOTAL_ESCALONES, logro,
} from './logros.js';
import * as Torneos from './torneos.js';

/** Camino del cachorro para la web: los cinco pasos y el premio final (el del logro man-camino); null si ya esta hecho. */
function caminoWeb(c) {
  const e = estadoCamino(c);
  return e && { ...e, final: ((logro('man-camino') || {}).premios || [0])[0] };
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const clan = (url.searchParams.get('clan') || '').trim().toLowerCase();

    if (url.pathname === '/' || url.pathname === '/health') {
      return json({ ok: true, service: 'lobos-clan' });
    }
    // Guia de gimnasios del clan (solo lectura). Datos curados a mano: el contenido
    // custom del servidor (equipos de los lideres) no llega al cliente, asi que se
    // edita aqui o en el KV opcional GIM_KV (clave 'data') sin tocar el mod.
    // Ordenes al bot de Telegram (webhook). Telegram firma cada llamada con TG_WEBHOOK_SECRET;
    // se pasa al clan del mod, que vuelve a comprobarla y mira que venga del chat del admin.
    if (url.pathname === '/tg') {
      const secreto = request.headers.get('x-telegram-bot-api-secret-token') || '';
      if (request.method !== 'POST' || !env.TG_WEBHOOK_SECRET || !igual(secreto, env.TG_WEBHOOK_SECRET)) {
        return new Response('no', { status: 403 });
      }
      const interno = new Request(url.origin + '/telegram?clan=' + CLAN_TELEGRAM, {
        method: 'POST', headers: { 'x-telegram-bot-api-secret-token': secreto }, body: await request.text(),
      });
      return env.CLAN.get(env.CLAN.idFromName(CLAN_TELEGRAM)).fetch(interno);
    }
    if (url.pathname === '/gimnasios') {
      return json(await datosGimnasios(env), 200, 21600); // cache 6 h en el edge
    }
    if (!clan || clan.length > 32) {
      return json({ error: 'falta el parametro clan' }, 400);
    }
    // CLANES (var opcional, separados por comas): si esta puesta, solo esos clanes. Sin ella,
    // cualquier ?clan= crea un Durable Object nuevo con su almacenamiento.
    const clanes = String(env.CLANES || '').toLowerCase().split(',').map((s) => s.trim()).filter(Boolean);
    if (clanes.length && !clanes.includes(clan)) return json({ error: 'clan desconocido' }, 404);
    // LIMITE (binding opcional de rate limiting de Workers, en wrangler.toml): corta a una IP que machaca antes
    // de llegar al Durable Object. Sin binding no hace nada.
    if (env.LIMITE && url.pathname !== '/tg') {
      try {
        const { success } = await env.LIMITE.limit({ key: ipDe(request) || 'sin-ip' });
        if (!success) return json({ error: 'demasiadas peticiones' }, 429);
      } catch { /* si el limitador falla, se deja pasar */ }
    }

    // la purga solo la lanza el cron (scheduled, que no pasa por aqui) o el admin a mano
    if (url.pathname === '/purga' && !esAdmin(request, url, env)) return json({ error: 'no autorizado' }, 403);

    const id = env.CLAN.idFromName(clan);
    return env.CLAN.get(id).fetch(request);
  },

  // Cron Trigger (1 vez/dia, ver wrangler.toml): baja el repo de gimnasios y lo cachea en KV, y pasa la purga de
  // datos antiguos por cada clan (CLANES si esta puesta; si no, el del mod). Antes solo se borraba al haber actividad.
  async scheduled(event, env, ctx) {
    ctx.waitUntil(refrescarGimnasios(env));
    ctx.waitUntil(purgarClanes(env));
  },
};

/** Purga diaria: llama a POST /purga del Durable Object de cada clan. Devuelve [{clan, ...informe}]. */
async function purgarClanes(env) {
  const clanes = String(env.CLANES || '').toLowerCase().split(',').map((s) => s.trim()).filter(Boolean);
  const out = [];
  for (const clan of clanes.length ? clanes : [CLAN_TELEGRAM]) {
    try {
      const r = await env.CLAN.get(env.CLAN.idFromName(clan)).fetch(new Request('https://interno/purga?clan=' + clan, { method: 'POST', body: '{}' }));
      out.push({ clan, ...(await r.json()) });
    } catch (e) { out.push({ clan, ok: false, error: String(e && e.message) }); }
  }
  return out;
}

export class ClanState {
  constructor(ctx, env) {
    this.ctx = ctx;
    this.env = env;
    // el latido del mod lo contesta Cloudflare sin despertar al objeto
    if (typeof WebSocketRequestResponsePair !== 'undefined') {
      ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair('{"t":"ping"}', '{"t":"pong"}'));
    }
  }

  async fetch(request) {
    const url = new URL(request.url);
    const op = url.pathname.replace(/^\/+/, '');
    const now = Date.now();

    let body = {};
    if (request.method === 'POST') {
      const texto = await leerCuerpo(request, op === 'telegram' ? MAX_CUERPO_TG : op === 'menu' ? MAX_CUERPO_MENU : op === 'reglas' || op === 'wiki-volcar' ? MAX_CUERPO_REGLAS : MAX_CUERPO);
      if (texto === null) return json({ error: 'cuerpo demasiado grande' }, 413);
      try { body = JSON.parse(texto); } catch { body = {}; }
      if (!body || typeof body !== 'object') body = {}; // "null" o un numero tiraban un 500
    }

    // El Durable Object se duerme entre pings (llegan cada 60 s), asi que la
    // presencia vive en storage y no en memoria: si no, la lista se perderia.
    // Se lee despues del cuerpo: leer el cuerpo no cierra la puerta de entrada y otra
    // peticion podria colarse en medio y perderse al escribir el mapa viejo.
    const online = (await this.ctx.storage.get('online')) || {};
    let sucio = await this.repasar(online, now);
    // se guarda ya: si una ruta que no escribe 'online' (ranking...) dejaba al caducado dentro,
    // la siguiente peticion volvia a cerrar su sesion y salia repetida en 'ses:'
    if (sucio) { await this.ctx.storage.put('online', online); sucio = false; }
    const name = typeof body.name === 'string' && NOMBRE_OK.test(body.name.trim())
      ? body.name.trim() : null;

    if (name && ALLOWLIST.length && !ALLOWLIST.includes(name.toLowerCase())) {
      return json({ error: 'nick no autorizado' }, 403);
    }

    const bloqueo = name ? await this.ctx.storage.get('b:' + name.toLowerCase()) : null;

    switch (op) {
      case 'ping': {
        // tope de entradas: que nadie pueda llenar la lista de nicks inventados
        const clave = name ? name.toLowerCase() : null;
        // solo sale en la lista quien tiene alta (de cualquiera de los dos mods): sin esto, 64
        // nicks inventados con un curl llenaban la lista y los de verdad ya no aparecian
        const altas = clave ? await this.ctx.storage.get(['u:' + clave + ':pokechat', 'u:' + clave + ':pokegear', 'pv:' + clave, 'm:' + clave]) : new Map();
        // sin politica de privacidad aceptada no se guarda nada: ni presencia, ni version, ni minutos (200 y lista vacia)
        if (!aceptada(altas.get('pv:' + clave))) {
          if (sucio) await this.ctx.storage.put('online', online);
          return json({ online: [], bloqueado: !!bloqueo });
        }
        const uChat = clave ? altas.get('u:' + clave + ':pokechat') : null;
        const uAlta = uChat || (clave ? altas.get('u:' + clave + ':pokegear') : null);
        // el PokeChat 4.12 manda su firma en cada ping: se liga ya, sin esperar al primer salvaje,
        // para que nadie se quede antes la firma de su nick
        const ligPing = uChat ? await this.ligarFirma(clave, name, body.firma, 'ping', now) : null;
        // con firma ligada, solo su dueño cuenta como conectado: si no, cualquiera con la URL
        // podia falsear el registro de conexiones con el nick de otro
        // (optimizacion: las firmas que ligarFirma ya ha leido se reusan; entrada y anotarUso tampoco releen 'u:' ni 's:')
        const suyasPing = clave ? (ligPing && ligPing.suyas ? ligPing.suyas : await this.firmasDe(clave)) : [];
        const yaPing = { u: uChat || null, suyas: suyasPing };
        const ajeno = suyasPing.length > 0 && !suyasPing.includes(String(body.firma || '').toLowerCase());
        const visible = (uAlta && NOMBRE_OK.test(uAlta.nick || '') && uAlta.nick.toLowerCase() === clave) ? uAlta.nick : name;
        let presCambia = false; // W8: entra o sale del juego -> un {t:'pres'} a la web
        if (clave && bloqueo && online[clave]) { // un nick bloqueado no sale en la lista
          await this.cerrarSesion(online[clave], clave, now); // pero su sesion queda en el registro
          delete online[clave];
          sucio = true;
          presCambia = true;
        } else if (clave && uAlta && !bloqueo && !ajeno && (online[clave] || Object.keys(online).length < MAX_ONLINE)) {
          const previo = online[clave];
          if (!previo) presCambia = true;
          const desde = previo && previo.desde ? previo.desde : await this.entrada(clave, name, body, now, yaPing);
          // un ping repetido seguido no reescribe el mapa: cada escritura cuenta en el tope diario
          if (!previo || now - previo.seen >= 20000 || previo.desde !== desde || previo.name !== visible) {
            online[clave] = { name: visible, seen: now, desde };
            sucio = true;
          }
        }
        if (sucio) await this.ctx.storage.put('online', online);
        if (presCambia) await this.avisarPres(visible, online);
        if (clave) await this.anotarUso(clave, body, now, yaPing);
        // misiones: minutos jugados (un ping por minuto) y dias distintos; solo su dueño
        let premiosPing = null;
        if (clave && uChat && !bloqueo && !ajeno) {
          premiosPing = await this.contar(clave, now, (w) => {
            let c = false;
            const dia = diaMadrid(now);
            if (!w.dias.includes(dia)) { w.dias.push(dia); c = true; }
            if (!w.ultPing || now - w.ultPing >= 50000) {
              if (w.ultPing && now - w.ultPing < 180000) w.minutos += Math.max(1, Math.min(3, Math.round((now - w.ultPing) / 60000)));
              w.ultPing = now;
              c = true;
            }
            return c;
          }, { nick: visible }, { paraMod: true });
        }
        await this.programar(online);
        // Lista cerrada siempre (3-dic-2026; antes hacia falta la var ONLINE_CERRADO): solo la recibe un miembro
        // aceptado del clan que manda la firma ligada a su nick. Sin eso, ningun nick.
        const verLista = !!uAlta && !bloqueo && suyasPing.includes(String(body.firma || '').toLowerCase()) && !!altas.get('m:' + clave);
        const rPing = { online: verLista ? listaOnline(online) : [], bloqueado: !!bloqueo };
        if (premiosPing && premiosPing.length) rPing.premios = premiosParaMod(premiosPing); // 08-14: aviso en el juego (5.17.0)
        return json(rPing);
      }

      case 'leave': {
        const k = name ? name.toLowerCase() : null;
        // el mod aun no manda firma al salir (todas las versiones mandan solo el nick): si algun
        // dia la manda y no es la del nick, no se le saca
        const firmaLeave = typeof body.firma === 'string' ? body.firma.toLowerCase() : '';
        const suyasLeave = k && online[k] ? await this.firmasDe(k) : [];
        let ajenoLeave = suyasLeave.length > 0 && !!firmaLeave && !suyasLeave.includes(firmaLeave);
        // sin firma: se acepta solo de versiones que aun no la mandan (antes cualquiera con la URL
        // sacaba a otro de la lista). La version es la del ultimo ping firmado del nick.
        if (suyasLeave.length && !firmaLeave) {
          const uLeave = await this.ctx.storage.get('u:' + k + ':pokechat');
          if (uLeave && versionDesde(uLeave.ver, LEAVE_FIRMA_DESDE)) ajenoLeave = true;
        }
        let salePres = null;
        if (k && online[k] && !ajenoLeave) {
          await this.cerrarSesion(online[k], k, now);
          salePres = online[k].name;
          delete online[k];
          sucio = true;
        }
        if (sucio) await this.ctx.storage.put('online', online);
        if (salePres) await this.avisarPres(salePres, online);
        await this.programar(online);
        return json({ ok: true });
      }

      case 'online': {
        if (sucio) await this.ctx.storage.put('online', online);
        // Cerrado siempre (3-dic-2026; antes solo con la var ONLINE_CERRADO): el bot (PUENTE_TOKEN), el admin, o un
        // miembro aceptado del clan que se identifica (firma de su instalacion o permiso firmado; ver quienEs).
        if (!esPuente(request, this.env) && !esAdmin(request, url, this.env)) {
          const yo = await this.quienEs(request, body, now, false);
          if (!yo || !yo.k) return json({ error: 'no autorizado' }, 403);
          const [bOn, mOn, pvOn] = await Promise.all([this.ctx.storage.get('b:' + yo.k), this.ctx.storage.get('m:' + yo.k), this.ctx.storage.get('pv:' + yo.k)]);
          if (bOn || !mOn || !aceptada(pvOn)) return json({ error: 'no autorizado' }, 403);
        }
        const l = listaOnline(online);
        return json({ online: l, count: l.length });
      }

      // Registro de usuarios unicos de los mods. Solo responde {ok}: la lista no sale
      // por aqui (se consulta con /usuarios y el token de admin).
      case 'alta': {
        if (sucio) await this.ctx.storage.put('online', online);
        if (!name) return json({ ok: false }, 400);
        // solo los dos mods del clan: asi cada nick ocupa 2 claves como maximo
        const mod = typeof body.mod === 'string' ? body.mod.toLowerCase().slice(0, 16) : '';
        if (!MODS.has(mod)) return json({ ok: false }, 400);
        const ver = typeof body.ver === 'string' ? body.ver.slice(0, 16).replace(/[^0-9.]/g, '') : '';
        const clave = 'u:' + name.toLowerCase() + ':' + mod;
        // sin politica aceptada el alta no se guarda ni se avisa a nadie: 200 para que el jar viejo no reintente
        if (!aceptada(await this.ctx.storage.get('pv:' + name.toLowerCase()))) return json({ ok: true });
        // la huella (crypto) antes de leer nada: esperar a crypto abre la puerta de entrada y otra alta podia colarse
        // entre leer 'nusuarios' y escribirlo (el contador se quedaba corto, o el mismo nick contaba dos veces)
        const huella = await huellaIp(request);
        const antes = await this.ctx.storage.get(clave);
        const ahora = new Date(now).toISOString();
        if (!antes) {
          // tope de altas: sin esto, cualquiera con la URL puede engordar el registro
          const cuantos = (await this.ctx.storage.get('nusuarios')) || 0;
          if (cuantos >= MAX_USUARIOS) return json({ ok: false, error: 'registro lleno' }, 403);
          // y por IP: un script no puede dar de alta cientos de nicks (y llenar el registro,
          // la lista de conectados o el ranking) desde una sola conexion
          const otroMod = await this.ctx.storage.get('u:' + name.toLowerCase() + ':' + (mod === 'pokechat' ? 'pokegear' : 'pokechat'));
          if (!otroMod && !(await this.altaPorIpPermitida(huella, now))) {
            return json({ ok: false, error: 'demasiadas altas' }, 429);
          }
          await this.ctx.storage.put('nusuarios', cuantos + 1);
        }
        // un alta sin la firma del nick no le cambia la version guardada (de ella depende si /leave exige firma)
        const firmaAlta = typeof body.firma === 'string' ? body.firma.trim().toLowerCase() : '';
        const suyasAlta = antes ? await this.firmasDe(name.toLowerCase()) : [];
        const verAlta = antes && suyasAlta.length && !suyasAlta.includes(firmaAlta) ? (antes.ver || '') : ver;
        await this.ctx.storage.put(clave, {
          // el nick se queda con las mayusculas de la primera alta: un alta falsa no lo cambia
          nick: antes && antes.nick ? antes.nick : name, mod, ver: verAlta, primera: antes ? antes.primera : ahora, ultima: ahora,
          veces: antes ? (antes.veces || 1) + 1 : 1,
        });
        if (!antes && await this.avisoPermitido(now)) {
          this.ctx.waitUntil(avisarTelegram(this.env, name, mod, ver));
        }
        return json({ ok: true });
      }

      // Lista de usuarios registrados, con su estado de clan, bloqueo y puntos. Solo admin.
      case 'usuarios': {
        if (!esAdmin(request, url, this.env)) return json({ error: 'no autorizado' }, 403);
        const mapa = await this.ctx.storage.list({ prefix: 'u:' });
        const bloq = await this.ctx.storage.list({ prefix: 'b:' });
        const pts = await this.ctx.storage.list({ prefix: 'p:' });
        const usuarios = [...mapa.values()].map((u) => {
          const k = (u.nick || '').toLowerCase();
          const b = bloq.get('b:' + k);
          const p = pts.get('p:' + k);
          return { ...u, bloqueado: !!b, motivo: b ? b.motivo : undefined, puntos: p ? p.puntos : 0, picos: p ? p.picos : undefined };
        }).sort((a, b) => (a.primera || '').localeCompare(b.primera || ''));
        return json({ usuarios, total: usuarios.length, bloqueados: bloq.size });
      }

      // Registro de conexiones. Solo admin. ?en=<fecha> quien estaba en ese momento;
      // ?desde=&hasta= quien estuvo en ese tramo; sin nada, las ultimas 24 h.
      case 'conexiones': {
        if (!esAdmin(request, url, this.env)) return json({ error: 'no autorizado' }, 403);
        if (sucio) await this.ctx.storage.put('online', online);
        const fecha = (p) => { const v = url.searchParams.get(p); const n = v ? Date.parse(v) : NaN; return Number.isNaN(n) ? null : n; };
        const en = fecha('en');
        const a = en ?? fecha('desde') ?? now - 86400000;
        const b = en ?? fecha('hasta') ?? now;
        if (b < a || b - a > 31 * 86400000) return json({ error: 'tramo de 0 a 31 dias' }, 400);
        return json({ desde: horaMadrid(a), hasta: horaMadrid(b), sesiones: await this.sesionesEntre(a, b, online, now) });
      }

      // Chat privado: el mod abre el WebSocket y se presenta con {t:'hola', name, firma}.
      case 'chat': {
        if (sucio) await this.ctx.storage.put('online', online);
        if ((request.headers.get('upgrade') || '').toLowerCase() !== 'websocket') {
          return json({ error: 'solo websocket' }, 426);
        }
        // quien abre y no se presenta en 30 s se cierra: si no, 200 sockets mudos llenaban el chat
        for (const s of this.ctx.getWebSockets()) {
          const a = s.deserializeAttachment() || {};
          if (a.estado === 'nuevo' && !(now - a.ts < 30000)) { try { s.close(4008, 'sin hola'); } catch { /* ya cerrado */ } }
        }
        if (this.ctx.getWebSockets().length >= CHAT_MAX_SOCKETS) return json({ error: 'lleno' }, 503);
        // y por IP: una sola maquina no puede ocupar los 200 huecos con sockets en espera
        const ip = await huellaIp(request);
        if (ip && this.ctx.getWebSockets().filter((s) => { const a = s.deserializeAttachment() || {}; return a.ip === ip && a.estado !== 'fuera'; }).length >= CHAT_SOCKETS_IP) {
          return json({ error: 'demasiadas conexiones' }, 429);
        }
        const par = new WebSocketPair();
        this.ctx.acceptWebSocket(par[1]);
        // el clan de la URL: el billete v2 de la web tiene que ser de este mismo clan
        par[1].serializeAttachment({ estado: 'nuevo', ts: now, ip, clan: (url.searchParams.get('clan') || '').trim().toLowerCase() });
        return new Response(null, { status: 101, webSocket: par[0] });
      }

      // Puente con Discord: el bot ya ha comprobado quien es cada usuario (/vincular); aqui solo
      // se mira que tenga el token y que el nick sea un miembro aceptado y sin bloqueo.
      case 'puente': {
        if (!esPuente(request, this.env)) return json({ error: 'no autorizado' }, 403);
        if (request.method !== 'POST') return json({ error: 'solo POST' }, 405);
        if (!name) return json({ error: 'nick' }, 400);
        const k = name.toLowerCase();
        if (bloqueo || !(await this.ctx.storage.get('m:' + k))) return json({ error: 'no es miembro' }, 403);
        const texto = limpiarTextoChat(body.texto);
        if (!texto) return json({ error: 'sin texto' }, 400);
        this.rafagasPuente = this.rafagasPuente || new Map();
        const rafaga = (this.rafagasPuente.get(k) || []).filter((t) => now - t < 60000);
        if (rafaga.filter((t) => now - t < CHAT_RAFAGA_MS).length >= CHAT_RAFAGA_MAX || rafaga.length >= CHAT_MIN_MAX) {
          return json({ error: 'muy rapido' }, 429);
        }
        this.rafagasPuente.set(k, [...rafaga, now]);
        await this.difundir({ id: crypto.randomUUID().slice(0, 8), nick: name, texto, ts: now, origen: 'discord' });
        return json({ ok: true, ts: now });
      }

      case 'puente-ws': {
        if (!esPuente(request, this.env)) return json({ error: 'no autorizado' }, 403);
        if ((request.headers.get('upgrade') || '').toLowerCase() !== 'websocket') return json({ error: 'solo websocket' }, 426);
        for (const s of this.ctx.getWebSockets()) { // solo hay un bot: la conexion vieja sobra
          if ((s.deserializeAttachment() || {}).estado === 'puente') { try { s.close(4009, 'otra conexion'); } catch { /* ya cerrado */ } }
        }
        const par = new WebSocketPair();
        this.ctx.acceptWebSocket(par[1]);
        par[1].serializeAttachment({ estado: 'puente', ts: now });
        enviar(par[1], { t: 'dentro', hist: (await this.ctx.storage.get('chat:hist')) || [] });
        return new Response(null, { status: 101, webSocket: par[0] });
      }

      // Registro del chat del clan (30 dias). Solo admin. ?desde=&hasta=; sin nada, las ultimas 24 h.
      case 'chatlog': {
        if (!esAdmin(request, url, this.env)) return json({ error: 'no autorizado' }, 403);
        if (sucio) await this.ctx.storage.put('online', online);
        const fecha = (p) => { const v = url.searchParams.get(p); const n = v ? Date.parse(v) : NaN; return Number.isNaN(n) ? null : n; };
        const a = fecha('desde') ?? now - 86400000;
        const b = fecha('hasta') ?? now;
        if (b < a || b - a > 31 * 86400000) return json({ error: 'tramo de 0 a 31 dias' }, 400);
        return json({ desde: horaMadrid(a), hasta: horaMadrid(b), mensajes: await this.chatEntre(a, b) });
      }

      case 'telegram': {
        const secreto = request.headers.get('x-telegram-bot-api-secret-token') || '';
        if (!this.env.TG_WEBHOOK_SECRET || !igual(secreto, this.env.TG_WEBHOOK_SECRET)) return json({ error: 'no autorizado' }, 403);
        if (sucio) await this.ctx.storage.put('online', online);
        try { await this.telegram(body); } catch { /* un fallo no debe hacer que Telegram reintente */ }
        return json({ ok: true }); // siempre 200: si no, Telegram reintenta lo mismo
      }

      // Admin: ?ver=1 solo consulta el bot; sin el, engancha el webhook a /tg y pone el menu de ordenes.
      case 'tg-activar': {
        if (request.method !== 'POST' || !esAdmin(request, url, this.env)) return json({ error: 'no autorizado' }, 403);
        const info = await llamarTelegram(this.env, 'getWebhookInfo', {});
        const bot = await llamarTelegram(this.env, 'getMe', {});
        if (url.searchParams.get('ver')) return json({ bot, info });
        if (!this.env.TG_WEBHOOK_SECRET) return json({ error: 'falta TG_WEBHOOK_SECRET' }, 500);
        const webhook = await llamarTelegram(this.env, 'setWebhook', {
          url: url.origin + '/tg', secret_token: this.env.TG_WEBHOOK_SECRET,
          allowed_updates: ['message', 'callback_query'], drop_pending_updates: true,
        });
        const comandos = await llamarTelegram(this.env, 'setMyCommands', { commands: [
          { command: 'pendientes', description: 'Quién espera para entrar al chat del clan' },
          { command: 'aceptar', description: 'aceptar Nick: le deja entrar al chat del clan' },
          { command: 'quitar', description: 'quitar Nick: le saca del chat del clan' },
          { command: 'miembros', description: 'Quién está en el chat del clan' },
          { command: 'conectados', description: 'Quién está ahora en el servidor con el mod' },
        ] });
        return json({ bot, antes: info, webhook, comandos });
      }

      case 'miembro': {
        if (request.method !== 'POST' || !esAdmin(request, url, this.env)) return json({ error: 'no autorizado' }, 403);
        if (!name) return json({ ok: false }, 400);
        await this.cambiarMiembro(name, body.ok !== false);
        return json({ ok: true });
      }

      // Premio del admin por detras (como la orden !monedas del chat, con el mismo tope): {name, monedas, motivo}.
      // Volcado de admin de una seccion de la wiki (1-dic-2026): {seccion, entradas:[...], por} SUSTITUYE la seccion.
      case 'wiki-volcar': {
        if (request.method !== 'POST' || !esAdmin(request, url, this.env)) return json({ error: 'no autorizado' }, 403);
        const seccion = typeof body.seccion === 'string' ? body.seccion : '';
        if (!WIKI_SECCIONES.includes(seccion) || !Array.isArray(body.entradas)) return json({ ok: false, error: 'datos' }, 400);
        const l = [];
        for (let i = 0; i < body.entradas.length && l.length < WIKI_MAX; i++) {
          const f = fichaWiki(body.entradas[i], 'v' + (now + i).toString(36).slice(-10), body.por, now);
          if (f) l.push(f);
        }
        if (l.length) await this.ctx.storage.put('wk:' + seccion, l); else await this.ctx.storage.delete('wk:' + seccion);
        return json({ ok: true, seccion, n: l.length });
      }

      case 'premiar': {
        if (request.method !== 'POST' || !esAdmin(request, url, this.env)) return json({ error: 'no autorizado' }, 403);
        const n = Number(body.monedas);
        const motivo = typeof body.motivo === 'string' ? body.motivo.trim().slice(0, 80) : '';
        if (!name || !Number.isInteger(n) || n < 1 || n > TOPE_REGALO || !motivo) return json({ ok: false }, 400);
        return json({ ok: true, texto: await this.premiar(name, { monedas: n, motivo }, 'admin') });
      }

      case 'miembros': {
        if (!esAdmin(request, url, this.env)) return json({ error: 'no autorizado' }, 403);
        return json(await this.listaMiembros());
      }

      // Control del admin (por detras, con token): bloquear deja el mod sin funcionar para ese nick.
      // Desbloquear tambien suelta la firma, por si el jugador reinstalo y perdio la suya.
      case 'bloquear':
      case 'desbloquear':
      case 'borrar': {
        if (request.method !== 'POST' || !esAdmin(request, url, this.env)) return json({ error: 'no autorizado' }, 403);
        if (!name) return json({ ok: false }, 400);
        const k = name.toLowerCase();
        this.memoRanking = null; // el bloqueado sale (o vuelve) al ranking al momento
        if (op === 'bloquear') {
          const motivo = typeof body.motivo === 'string' ? body.motivo.slice(0, 120) : '';
          await this.ctx.storage.put('b:' + k, { nick: name, motivo, fecha: new Date(now).toISOString() });
          await this.echarDelChat(k, 'bloqueado');
        } else if (op === 'desbloquear') {
          await this.ctx.storage.delete(['b:' + k, 's:' + k]);
        } else {
          // lo mismo que pide el propio jugador con POST /privacidad/borrar: todo lo suyo, en todas las claves
          await this.borrarJugadores(new Set([k]), now);
        }
        return json({ ok: true });
      }

      // Salvaje debilitado (lo manda PokeChat). Solo cuenta para nicks dados de alta con el mod.
      case 'web-token':
      case 'media-token': {
        // permiso de 10 min para subir imagenes/videos al servidor de medios del clan (VPS 31,
        // museolobos.ariawave.es/media): mismas reglas que el chat privado: alta del PokeChat, sin
        // bloqueo, una firma ya ligada a su nick y miembro aceptado. El VPS solo comprueba el HMAC.
        if (request.method !== 'POST' || !name) return json({ ok: false, error: 'datos' }, 400);
        if (!this.env.MEDIA_SECRET) return json({ ok: false, error: 'sin medios' }, 503);
        const km = name.toLowerCase();
        const firmaM = typeof body.firma === 'string' ? body.firma.toLowerCase() : '';
        if (!FIRMA_OK.test(firmaM)) return json({ ok: false, error: 'firma' }, 403);
        if (bloqueo) return json({ ok: false, error: 'bloqueado' }, 403);
        if (!(await this.ctx.storage.get('u:' + km + ':pokechat'))) return json({ ok: false, error: 'sin alta' }, 403);
        if (!(await this.firmasDe(km)).includes(firmaM)) return json({ ok: false, error: 'firma' }, 403);
        if (!(await this.ctx.storage.get('m:' + km))) return json({ ok: false, error: 'no miembro' }, 403);
        if (PRIVACIDAD_EN_CHAT && !aceptada(await this.ctx.storage.get('pv:' + km))) return json({ ok: false, error: 'privacidad' }, 403);
        // sesion v2 (jar 5.17+ con «App nueva»): billete de un uso para /entrar y permiso de avistamientos
        if (op === 'web-token' && body.v === 2) {
          const clanV2 = (url.searchParams.get('clan') || '').trim().toLowerCase();
          return json({
            ok: true,
            billete: await permisoV2(this.env.MEDIA_SECRET, clanV2, name, 'entrar', now, AMBITOS_V2.entrar),
            avist: await permisoV2(this.env.MEDIA_SECRET, clanV2, name, 'avist', now, AMBITOS_V2.avist),
          });
        }
        // web-token: sesion de la app web dentro del juego (12 h); media-token: subir un archivo (10 min)
        const datosM = name + '|' + (Math.floor(now / 1000) + (op === 'web-token' ? 43200 : 600));
        return json({ ok: true, token: datosM + '|' + await hmacHex(this.env.MEDIA_SECRET, datosM) });
      }
      // Reglas remotas del chat (mod 6.0.4): públicas para el mod; el admin publica un documento firmado.
      case 'reglas':
        return rutaReglas(this, request, url, body, now);
      // Barra del receptor (mod 6.0.0): el mod pide las pestañas con su nick y su firma; el admin las cambia sin desplegar.
      case 'menu': {
        if (request.method === 'POST') {
          if (!esAdmin(request, url, this.env)) return json({ ok: false, error: 'no autorizado' }, 403);
          const previo = await this.ctx.storage.get('menu');
          const version = Math.max(MENU_VERSION, (previo && previo.version) || 0) + 1; // el mod ve que cambio
          if (body.pestanas === null) {
            await this.ctx.storage.delete('menu');
            return json({ ok: true, version: MENU_VERSION, serie: true });
          }
          const v = validarMenu(body.pestanas);
          if (v.error) return json({ ok: false, error: v.error }, 400);
          await this.ctx.storage.put('menu', { version, pestanas: v.lista, fecha: new Date(now).toISOString() });
          return json({ ok: true, version });
        }
        if (request.method !== 'GET') return json({ ok: false }, 400);
        const quienM = (request.headers.get('x-lobos-nick') || '').trim();
        const firmaMn = (request.headers.get('x-lobos-firma') || '').trim().toLowerCase();
        if (!NOMBRE_OK.test(quienM) || !FIRMA_OK.test(firmaMn)) return json({ ok: false, error: 'firma' }, 403);
        const kmn = quienM.toLowerCase();
        if (ALLOWLIST.length && !ALLOWLIST.includes(kmn)) return json({ ok: false, error: 'nick no autorizado' }, 403);
        const [altaMn, bloqMn] = await Promise.all([this.ctx.storage.get('u:' + kmn + ':pokechat'), this.ctx.storage.get('b:' + kmn)]);
        if (bloqMn) return json({ ok: false, error: 'bloqueado' }, 403);
        if (!altaMn) return json({ ok: false, error: 'sin alta' }, 403);
        if (!(await this.firmasDe(kmn)).includes(firmaMn)) return json({ ok: false, error: 'firma' }, 403);
        const guardado = await this.ctx.storage.get('menu');
        const lista = guardado && Array.isArray(guardado.pestanas) ? guardado : { version: MENU_VERSION, pestanas: MENU_SERIE };
        return json({ ok: true, version: lista.version, pestanas: lista.pestanas });
      }
      // media.py pregunta si un nick sigue siendo miembro (revocacion de sesiones v2). Firmado con MEDIA_SECRET.
      case 'estado-miembro': {
        if (request.method !== 'GET' || !this.env.MEDIA_SECRET) return json({ ok: false }, 400);
        const quien = (url.searchParams.get('name') || '').trim();
        const ts = Number(request.headers.get('x-lobos-ts') || 0);
        const firmaE = request.headers.get('x-lobos-firma') || '';
        if (!NOMBRE_OK.test(quien) || !Number.isInteger(ts) || Math.abs(now / 1000 - ts) > 120) return json({ ok: false }, 403);
        const kq = quien.toLowerCase();
        if (!igual(firmaE, await hmacHex(this.env.MEDIA_SECRET, 'estado-miembro|' + kq + '|' + ts))) return json({ ok: false }, 403);
        const [alta, miembro, bloq] = await Promise.all([this.ctx.storage.get('u:' + kq + ':pokechat'), this.ctx.storage.get('m:' + kq), this.ctx.storage.get('b:' + kq)]);
        return json({ ok: true, alta: !!alta, miembro: !!miembro, bloqueado: !!bloq });
      }
      case 'kill': {
        if (sucio) await this.ctx.storage.put('online', online);
        if (!name) return json({ ok: false }, 400);
        const nick = name.toLowerCase();
        // sin politica aceptada no se guarda ni se mira nada: 200 y cero puntos (el jar viejo no reintenta ni falla)
        if (!aceptada(await this.ctx.storage.get('pv:' + nick))) return json({ ok: true, puntos: 0, total: 0 });
        if (bloqueo) return json({ ok: false, error: 'bloqueado' }, 403);
        if (!(await this.ctx.storage.get('u:' + nick + ':pokechat'))) {
          return json({ ok: false, error: 'sin alta' }, 403);
        }
        // victoria contra un entrenador NPC (PokeChat 4.13+): suma igual que un salvaje, con el id
        // del combate y el nombre del entrenador en 'pokemon'; no cuenta como salvaje en el ranking
        const entrenador = body.tipo === 'entrenador';
        const salvaje = entrenador ? 0 : 1;
        // la especie solo se apunta: se limpia en vez de rechazar (Farfetch’d, especies custom...)
        const especie = typeof body.pokemon === 'string'
          ? body.pokemon.replace(/[\u0000-\u001f<>]/g, '').trim().slice(0, 32) : '';
        // el mod manda el UUID del Pokemon tal cual: ids inventados tipo "1", "2"... no pasan
        const pid = typeof body.id === 'string' ? body.id.trim().toLowerCase() : '';
        if (!especie || !UUID_OK.test(pid)) {
          return json({ ok: false }, 400);
        }
        // nivel del salvaje (el mod ya lo manda): entero de 1 a 100; cualquier otra cosa cuenta como 0
        const nv = typeof body.nivel === 'number' || typeof body.nivel === 'string' ? Number(body.nivel) : 0;
        const nivel = Number.isInteger(nv) && nv >= 1 && nv <= 100 ? nv : 0;
        // firma: sin ella cualquiera con la URL podria sumar o gastar el tope de otro nick
        const firma = typeof body.firma === 'string' ? body.firma.toLowerCase() : '';
        if (!FIRMA_OK.test(firma)) return json({ ok: false, error: 'firma' }, 403);
        if (!(await this.ligarFirma(nick, name, firma, 'kill', now)).ok) return json({ ok: false, error: 'firma' }, 403);
        // antes de tocar ningun 'p:': si ha cambiado la semana o el mes, se guarda la foto del que se cierra
        // (en este momento ningun p.sem / p.mes del periodo viejo se ha pisado todavia)
        await this.cerrarPeriodos(now);
        const clave = 'p:' + nick;
        // dia de Madrid, como 'w.dias' y el logro «Noche de caza» (en UTC una noche de juego se partia a la 1 o las 2)
        const dia = diaMadrid(now);
        const p = (await this.ctx.storage.get(clave)) || { nick: name, puntos: 0, kills: 0 };
        p.nick = name;
        // un salvaje vale una vez para todo el clan (el mismo jugador otra vez, dos cuentas en el mismo combate o el
        // id de otro reenviado). Minimizacion (3-dic-2026): el UUID solo vive en 'idsclan' con su hora y DEDUP_MS de
        // vida; ya no se guarda en 'p:<nick>' (los 'ids' que quedaran de antes cuentan una ultima vez y se tiran).
        const idsClan = idsVivos(await this.ctx.storage.get('idsclan'), now);
        if ((Array.isArray(p.ids) && p.ids.includes(pid)) || idsClan.some((x) => x[0] === pid)) return json({ ok: true, puntos: 0, total: p.puntos });
        const rafaga = (p.rafaga || []).filter((t) => now - t < RAFAGA_MS);
        if (rafaga.length >= RAFAGA_MAX) return json({ ok: false, error: 'demasiado seguido' }, 429);
        if (p.dia !== dia) { p.dia = dia; p.hoy = 0; p.sinPing = 0; }
        const hora = Math.floor(now / 3600000);
        if (!p.hora || p.hora.id !== hora) p.hora = { id: hora, n: 0 };
        // tope duro (vars opcionales TOPE_KILLS_HORA / TOPE_KILLS_DIA; sin ellas no hay tope, como hasta ahora):
        // por encima no suma. El mod no reintenta un 4xx. Un aviso al dia por nick.
        const topeHora = Number(this.env.TOPE_KILLS_HORA) || 0, topeDia = Number(this.env.TOPE_KILLS_DIA) || 0;
        if ((topeHora > 0 && p.hora.n >= topeHora) || (topeDia > 0 && p.hoy >= topeDia)) {
          if (p.avisadoTope !== dia) {
            p.avisadoTope = dia;
            await this.ctx.storage.put(clave, p);
            if (await this.avisoPermitido(now, 'avisos-raros')) {
              this.ctx.waitUntil(llamarTelegram(this.env, 'sendMessage', {
                chat_id: this.env.TG_CHAT,
                text: 'Tope de puntos: ' + p.nick + ' ha llegado al tope (' + p.hora.n + ' esta hora, ' + p.hoy + ' hoy). Ya no suma hasta que pase.',
              }));
            }
          }
          return json({ ok: false, error: 'tope' }, 429);
        }
        p.hora.n += 1;
        // ritmo raro: muchos por hora, o salvajes sin estar conectado (un script que solo llama
        // a /kill). No se corta: se avisa una vez al dia por nick para que el admin lo mire.
        if (!(online[nick] && now - online[nick].seen <= TTL_MS)) p.sinPing = (p.sinPing || 0) + 1;
        const raro = p.hora.n >= AVISO_KILLS_HORA ? p.hora.n + ' salvajes en una hora'
          : (p.sinPing >= AVISO_KILLS_SIN_PING ? p.sinPing + ' salvajes hoy sin estar conectado' : null);
        if (raro && p.avisado !== dia && await this.avisoPermitido(now, 'avisos-raros')) {
          p.avisado = dia;
          this.ctx.waitUntil(llamarTelegram(this.env, 'sendMessage', {
            chat_id: this.env.TG_CHAT,
            text: 'Ritmo raro de puntos: ' + p.nick + ', ' + raro + ' (' + (p.hoy + 1) + ' hoy). Si es trampa: bloquear o borrar.',
          }));
        }
        await this.ctx.storage.put('idsclan', [...idsClan, ...(Array.isArray(p.ids) ? p.ids.filter((x) => x !== pid).map((x) => [x, now]) : []), [pid, now]].slice(-IDS_CLAN));
        delete p.ids;
        p.puntos += PUNTOS_KILL;
        p.kills += salvaje;
        if (entrenador) p.victorias = (p.victorias || 0) + 1;
        p.hoy += 1;
        // ritmo real por dia (maximo en una hora y total del dia), para fijar los topes con datos; y el mejor dia
        const picoHoy = (p.picos || []).find((x) => x.dia === dia) || { dia, h: 0, n: 0 };
        picoHoy.h = Math.max(picoHoy.h, p.hora.n);
        picoHoy.n = p.hoy;
        p.picos = [...(p.picos || []).filter((x) => x.dia !== dia), picoHoy].slice(-PICOS_DIAS);
        if (!p.mejorDia || p.hoy > p.mejorDia.n) p.mejorDia = { n: p.hoy, dia };
        // semana (de lunes a domingo) y mes, en hora de Madrid, para el ranking semanal y mensual
        for (const [campo, id, delMs] of [['sem', semanaMadrid(now), semanaMadrid], ['mes', mesMadrid(now), mesMadrid]]) {
          // sin campo aun: arranca con lo de antes si el /ranking ya se lo contaba (si no, al
          // primer salvaje tras desplegar su semana/mes bajaba de golpe a 2 puntos)
          if (!p[campo] && p.ultima && delMs(Date.parse(p.ultima)) === id) {
            p[campo] = { id, puntos: p.puntos - PUNTOS_KILL, kills: p.kills - salvaje };
          }
          if (!p[campo] || p[campo].id !== id) p[campo] = { id, puntos: 0, kills: 0, entrenadores: 0 };
          p[campo].puntos += PUNTOS_KILL;
          p[campo].kills += salvaje;
          // entrenadores del periodo (repaso 26-nov): los periodos de antes no lo llevan y la web no pinta la columna
          if (entrenador) p[campo].entrenadores = (p[campo].entrenadores || 0) + 1;
        }
        p.rafaga = [...rafaga, now];
        p.ultima = new Date(now).toISOString();
        // del ultimo debilitado solo queda la especie del ultimo salvaje (columna «Última especie» del ranking, que solo
        // sale si participa); el nombre del ultimo entrenador ya no se guarda
        delete p.ultimoEntrenador;
        if (!entrenador) p.ultimoPokemon = especie;
        await this.ctx.storage.put(clave, p);
        this.rankingCambia(nick, p); // antes: memoRanking = null y el siguiente /ranking releia todos los 'p:' y 'b:'
        const premiosKill = await this.contar(nick, now, (w) => {
          const esp = especie.toLowerCase();
          if (entrenador) {
            w.entrenadores += 1;
            // entrenadores distintos: el nombre visible del NPC (los 'w:' de antes no traen la lista)
            if (!Array.isArray(w.rivales)) w.rivales = [];
            if (!w.rivales.includes(esp) && w.rivales.length < RIVALES_SEMANA) w.rivales.push(esp);
            return;
          }
          w.salvajes += 1;
          if (nivel >= NIVEL_FUERTE) w.fuertes = (w.fuertes || 0) + 1;
          if (!w.especies.includes(esp) && w.especies.length < 400) w.especies.push(esp);
        }, { nick: name, p, salvajes: salvaje, entrenadores: entrenador ? 1 : 0 }, { logros: true, paraMod: true });
        const rKill = { ok: true, puntos: PUNTOS_KILL, total: p.puntos };
        if (premiosKill && premiosKill.length) rKill.premios = premiosParaMod(premiosKill); // 08-14: aviso en el juego (5.17.0)
        return json(rKill);
      }

      // Ranking publico (nick, puntos, kills); sin ids ni nada interno. Arriba el total (el
      // del bot y los mods viejos) y dentro el de esta semana y este mes. Los bloqueados no salen.
      case 'ranking': {
        await this.cerrarPeriodos(now);
        const sem = semanaMadrid(now), mes = mesMadrid(now);
        // historico: podio guardado de una semana o un mes ya cerrados, o la lista de periodos que hay
        const qSem = url.searchParams.get('semana'), qMes = url.searchParams.get('mes');
        if (qSem !== null || qMes !== null) {
          const id = qSem !== null ? qSem : qMes;
          if (!PERIODO_OK.test(id) || (qSem !== null) !== (id.length === 10)) return json({ error: 'periodo' }, 400);
          const foto = await this.ctx.storage.get((qSem !== null ? 'hist:sem:' : 'hist:mes:') + id);
          if (!foto) return json({ error: 'sin historico' }, 404);
          // de una foto guardada solo salen los que HOY participan en el ranking (las de antes del 3-dic-2026 traen a todos)
          const siguen = await this.enRanking();
          return json({ ...foto, top: (foto.top || []).filter((f) => f && typeof f.nick === 'string' && siguen.has(f.nick.toLowerCase())) });
        }
        if (url.searchParams.get('periodos')) {
          const mp = this.memoPeriodos;
          if (mp && now - mp.ts < 60000 && mp.sem === sem) return json(mp.datos);
          const claves = async (pre) => [...(await this.ctx.storage.list({ prefix: pre })).keys()].map((k) => k.slice(pre.length)).sort().reverse();
          const datos = { actual: { semana: sem, mes }, semanas: await claves('hist:sem:'), meses: await claves('hist:mes:') };
          this.memoPeriodos = { ts: now, sem, datos };
          return json(datos);
        }
        return json(await this.datosRanking(now));
      }

      // Vacia el ranking (nueva temporada). Guarda una copia en 'temporada-anterior'.
      case 'reiniciar': {
        const cab = request.headers.get('authorization') || '';
        const token = cab.toLowerCase().startsWith('bearer ') ? cab.slice(7).trim() : '';
        if (request.method !== 'POST' || !this.env.RESET_TOKEN || !igual(token, this.env.RESET_TOKEN)) {
          return json({ error: 'no autorizado' }, 403);
        }
        const mapa = await this.ctx.storage.list({ prefix: 'p:' });
        await this.ctx.storage.put('temporada-anterior', {
          fecha: new Date(now).toISOString(),
          ranking: [...mapa.values()].map((p) => ({ nick: p.nick, puntos: p.puntos, kills: p.kills })),
        });
        const claves = [...mapa.keys()];
        this.memoRanking = null;
        for (let i = 0; i < claves.length; i += 128) { // delete() admite 128 claves por llamada
          await this.ctx.storage.delete(claves.slice(i, i + 128));
        }
        return json({ ok: true, borrados: mapa.size });
      }

      // Privacidad (3-dic-2026). Quien llama se identifica como en el resto de rutas del mod (ver quienEs).
      //   POST /privacidad {version, ranking} -> {ok, version, ranking}   acepta la politica (version >= 1) y dice si
      //        quiere salir en el ranking; version 0 retira el consentimiento (se deja de guardar al momento).
      //   GET  /privacidad                    -> {ok, version, ranking, t, vigente}   lo guardado (0/false/0 si nada)
      //   POST /privacidad/borrar             -> {ok, borrado:true}   borra TODO lo del jugador (borrarJugadores)
      case 'privacidad':
      case 'privacidad/borrar': {
        if (sucio) await this.ctx.storage.put('online', online);
        const leer = op === 'privacidad' && request.method === 'GET';
        if (!leer && request.method !== 'POST') return json({ ok: false, error: 'metodo' }, 405);
        const aceptar = op === 'privacidad' && !leer;
        const yo = await this.quienEs(request, body, now, aceptar);
        if (!yo || !yo.k) return json({ ok: false, error: yo && yo.error ? yo.error : 'no autorizado' }, yo && yo.error ? 429 : 403);
        const clavePv = 'pv:' + yo.k;
        const previa = await this.ctx.storage.get(clavePv);
        if (leer) {
          return json({ ok: true, version: (previa && previa.version) || 0, ranking: !!(previa && previa.ranking), t: (previa && previa.t) || 0, vigente: POLITICA_VERSION });
        }
        if (!aceptar) {
          const ligada = await this.ctx.storage.get('sl:' + yo.k);
          if (ligada && now - ligada < DIAS_FIRMA_NUEVA * 86400000) return json({ ok: false, error: 'firma reciente' }, 403);
          await this.ctx.storage.delete('sl:' + yo.k);
          await this.borrarJugadores(new Set([yo.k]), now);
          return json({ ok: true, borrado: true });
        }
        const version = body.version;
        if (!Number.isInteger(version) || version < 0 || version > 99) return json({ ok: false, error: 'version' }, 400);
        const nueva = { version, ranking: version >= 1 && body.ranking === true, t: now };
        await this.ctx.storage.put(clavePv, nueva);
        this.memoRanking = null; // entra o sale del ranking al momento
        if (version < 1) { // retirada: fuera de la lista de conectados y del chat ya; lo guardado se borra a los DIAS_RETIRADA dias
          const fuera = (await this.ctx.storage.get('fuera')) || {};
          if (fuera[yo.k]) { delete fuera[yo.k]; await this.ctx.storage.put('fuera', fuera); }
          if (online[yo.k]) {
            const nombre = online[yo.k].name;
            delete online[yo.k];
            await this.ctx.storage.put('online', online);
            await this.avisarPres(nombre, online);
          }
          if (PRIVACIDAD_EN_CHAT) await this.echarDelChat(yo.k, 'privacidad');
        }
        return json({ ok: true, version: nueva.version, ranking: nueva.ranking });
      }

      // Purga de datos antiguos. La llama el cron diario (scheduled) y el admin a mano; ?simular=1 solo cuenta.
      case 'purga': {
        if (request.method !== 'POST' || (url.hostname !== 'interno' && !esAdmin(request, url, this.env))) return json({ error: 'no autorizado' }, 403);
        if (sucio) await this.ctx.storage.put('online', online);
        return json(await this.purgar(now, !!url.searchParams.get('simular')));
      }

      default:
        return json({ error: 'ruta desconocida' }, 404);
    }
  }

  /**
   * Quien llama a una ruta del jugador (/privacidad, /privacidad/borrar, /online). Vale cualquiera de estas formas:
   *   Authorization: Bearer <permiso>      permiso firmado por este worker: el de /web-token o /media-token
   *                                        ("Nick|exp|hmac") o uno v2 de ambito avist, media o chat de este clan
   *   Authorization: Bearer <Nick>:<firma> la firma de la instalacion (32 hex), la misma de /ping y /kill
   *   X-Lobos-Nick + X-Lobos-Firma         como GET /menu
   *   cuerpo {name, firma}                 como /ping y /kill
   * Devuelve {k, nick}, null si no vale, o {error} si se pasa del tope de nicks nuevos por IP. Con firma tiene que ser
   * la ligada al nick; si el nick aun no tiene ninguna y ligar es true (POST /privacidad: es lo primero que manda el
   * mod, antes del alta), se liga ahi, con el mismo tope por IP que las altas.
   */
  async quienEs(request, body, now, ligar) {
    const url = new URL(request.url);
    const cab = request.headers.get('authorization') || '';
    const portador = cab.toLowerCase().startsWith('bearer ') ? cab.slice(7).trim() : '';
    let nick = null, firma = '';
    // Solo la firma de la instalación: los permisos firmados (v1 o v2, pensados para lobosmon.es) no valen aquí, ni
    // para leer ni para borrar.
    if (portador && portador.includes('|')) return null;
    if (portador && portador.includes(':')) [nick, firma] = portador.split(':');
    else if (request.headers.get('x-lobos-nick')) { nick = request.headers.get('x-lobos-nick'); firma = request.headers.get('x-lobos-firma') || ''; }
    else if (body && typeof body.name === 'string') { nick = body.name; firma = typeof body.firma === 'string' ? body.firma : ''; }
    nick = typeof nick === 'string' ? nick.trim() : '';
    firma = String(firma).trim().toLowerCase();
    if (!NOMBRE_OK.test(nick) || !FIRMA_OK.test(firma)) return null;
    const k = nick.toLowerCase();
    if (ALLOWLIST.length && !ALLOWLIST.includes(k)) return null;
    const suyas = await this.firmasDe(k);
    if (suyas.includes(firma)) return { k, nick };
    if (!ligar) return null;
    if (!suyas.length) {
      // nick que el worker no conoce de nada: tope por IP y tope total, como en /alta (la URL es publica)
      const conocido = (await this.ctx.storage.get(['u:' + k + ':pokechat', 'u:' + k + ':pokegear', 'pv:' + k])).size > 0;
      if (!conocido) {
        const huella = await huellaIp(request);
        if ((await this.ctx.storage.list({ prefix: 'pv:' })).size >= MAX_USUARIOS * 2) return { error: 'registro lleno' };
        if (!(await this.altaPorIpPermitida(huella, now, 'pvip'))) return { error: 'demasiadas altas' };
      } else {
        // Nick que ya tiene datos pero ninguna firma ligada (anterior a las firmas): quien llegue primero se lo queda, así
        // que no hereda nada delicado: pierde la pertenencia al clan (el admin tiene que volver a aceptarlo), se avisa al
        // admin y durante DIAS_FIRMA_NUEVA días no puede pedir el borrado de los datos de ese nick.
        await this.ctx.storage.delete('m:' + k);
        await this.ctx.storage.put('sl:' + k, now);
        if (await this.avisoPermitido(now, 'avisos-firma')) {
          this.ctx.waitUntil(llamarTelegram(this.env, 'sendMessage', {
            chat_id: this.env.TG_CHAT,
            text: 'Primera firma para ' + nick + ' (privacidad): el nick ya tenía datos y no tenía firma. Se le ha quitado la pertenencia hasta que lo aceptes de nuevo.',
          }));
        }
      }
    }
    // la primera firma se queda el nick; otra distinta avisa al admin por Telegram y no pasa (igual que en /ping)
    return (await this.ligarFirma(k, nick, firma, 'privacidad', now)).ok ? { k, nick } : null;
  }

  /** Nicks (en minuscula) que han aceptado la politica y han pedido salir en el ranking. */
  async enRanking() {
    const m = this.memoRanking;
    if (m && m.dentro && Date.now() - m.ts < 60000) return m.dentro;
    const dentro = new Set();
    for (const [clave, pv] of await this.ctx.storage.list({ prefix: 'pv:' })) if (aceptada(pv) && pv.ranking === true) dentro.add(clave.slice(3));
    return dentro;
  }

  /**
   * Borra TODO lo de unos jugadores (POST /privacidad/borrar, /borrar del admin y la purga). ks = Set de nicks en minuscula.
   * Claves propias: 'u:<nick>:pokechat|pokegear' (alta, version, ultima vez), y PREFIJOS_JUGADOR: p (puntos), s (firmas),
   * m (miembro), q (solicitud), r (rechazo), c (monedas, armario, buzon), w (contadores de la semana), h (registro de por
   * vida, logros, trofeos), am (amigos), n (notas recibidas), l (leido), pv (privacidad).
   * Dentro de claves compartidas: online y fuera (presencia), choques (firmas), chat:hist y log:<dia> (sus mensajes, sus
   * reacciones, las citas de sus mensajes y las menciones @Nick; el texto libre de OTROS que le nombre sin @ no se toca
   * y caduca a los 30 dias como todo el chat), ses:<dia> (conexiones), n:<otro> (notas que dejo), am:<otro>
   * (agendas donde sale), adm:<dia> (registro de admins: lo que hizo o se le hizo), tor:<id> (torneos: fuera si no han
   * empezado; si ya hay cuadro, su nick pasa a un alias y se borra su equipo), hist:sem|mes (podios guardados),
   * temporada-anterior, wk:<seccion> (autor de fichas de la wiki), y c:/h: de otros (quien dio un premio o un trofeo).
   * No se borra 'b:<nick>' (bloqueo del admin: nick, motivo y fecha). Devuelve cuantas claves propias habia.
   */
  async borrarJugadores(ks, now) {
    const st = this.ctx.storage;
    if (!ks || !ks.size) return 0;
    const es = (n) => typeof n === 'string' && ks.has(n.toLowerCase());
    const propias = [];
    let altas = 0;
    for (const k of ks) {
      const us = ['u:' + k + ':pokechat', 'u:' + k + ':pokegear'];
      altas += (await st.get(us)).size;
      propias.push(...us, ...PREFIJOS_JUGADOR.map((p) => p + k));
    }
    const mias = new Set(propias);
    const borrar = [...propias], escribir = {};
    const poner = (clave, v, vacio) => { if (vacio) borrar.push(clave); else escribir[clave] = v; };

    for (const clave of ['online', 'fuera', 'choques']) {
      const mapa = await st.get(clave);
      if (!mapa || typeof mapa !== 'object') continue;
      let c = false;
      for (const k of ks) if (mapa[k]) { delete mapa[k]; c = true; }
      if (c) escribir[clave] = mapa;
    }
    // chat: sus mensajes fuera; de los de otros, sus reacciones, la cita de un mensaje suyo y su mencion
    const limpiarChat = (lista) => {
      if (!Array.isArray(lista)) return null;
      let cambio = false;
      const out = [];
      for (const m of lista) {
        if (!m || es(m.nick)) { cambio = true; continue; }
        let x = m;
        if (m.reac && typeof m.reac === 'object') {
          const reac = {};
          let c = false;
          for (const [e, ns] of Object.entries(m.reac)) {
            const q = (Array.isArray(ns) ? ns : []).filter((n) => !es(n));
            if (q.length !== (Array.isArray(ns) ? ns.length : 0)) c = true;
            if (q.length) reac[e] = q;
          }
          if (c) { x = { ...x, reac }; if (!Object.keys(reac).length) delete x.reac; cambio = true; }
        }
        if (m.resp && es(m.resp.nick)) { x = { ...x }; delete x.resp; cambio = true; }
        if (Array.isArray(m.para) && m.para.some(es)) { x = { ...x, para: m.para.filter((n) => !es(n)) }; if (!x.para.length) delete x.para; cambio = true; }
        // la mencion @Nick dentro del texto de otro: se cambia por @borrado (el resto del texto ajeno no se toca; caduca a los 30 dias)
        if (typeof m.texto === 'string' && m.texto.includes('@')) {
          const texto = m.texto.replace(/@([A-Za-z0-9_]{2,16})/g, (todo, n) => (es(n) ? '@borrado' : todo));
          if (texto !== m.texto) { x = { ...x, texto }; cambio = true; }
        }
        if (x.resp && typeof x.resp.texto === 'string' && x.resp.texto.includes('@')) {
          const texto = x.resp.texto.replace(/@([A-Za-z0-9_]{2,16})/g, (todo, n) => (es(n) ? '@borrado' : todo));
          if (texto !== x.resp.texto) { x = { ...x, resp: { ...x.resp, texto } }; cambio = true; }
        }
        out.push(x);
      }
      return cambio ? out : null;
    };
    const hist = limpiarChat(await st.get('chat:hist'));
    if (hist) escribir['chat:hist'] = hist;
    for (const [clave, l] of await st.list({ prefix: 'log:' })) { const q = limpiarChat(l); if (q) poner(clave, q, !q.length); }
    // listas por clave: se quita la fila donde sale
    const filtrar = async (prefijo, suya) => {
      for (const [clave, l] of await st.list({ prefix: prefijo })) {
        if (mias.has(clave) || !Array.isArray(l)) continue;
        const q = l.filter((x) => !(x && suya(x)));
        if (q.length !== l.length) poner(clave, q, !q.length);
      }
    };
    await filtrar('ses:', (x) => es(x.nick));
    await filtrar('n:', (x) => es(x.de));
    await filtrar('am:', (x) => es(x.nick));
    await filtrar('adm:', (x) => es(x.quien) || es(x.objeto));
    for (const pre of ['hist:sem:', 'hist:mes:']) {
      for (const [clave, foto] of await st.list({ prefix: pre })) {
        if (foto && Array.isArray(foto.top) && foto.top.some((f) => f && es(f.nick))) escribir[clave] = { ...foto, top: foto.top.filter((f) => !(f && es(f.nick))) };
      }
    }
    const temp = await st.get('temporada-anterior');
    if (temp && Array.isArray(temp.ranking) && temp.ranking.some((f) => f && es(f.nick))) escribir['temporada-anterior'] = { ...temp, ranking: temp.ranking.filter((f) => !(f && es(f.nick))) };
    for (const [clave, l] of await st.list({ prefix: 'wk:' })) {
      if (Array.isArray(l) && l.some((x) => x && es(x.por))) escribir[clave] = l.map((x) => (x && es(x.por) ? { ...x, por: 'admin' } : x));
    }
    // premios y trofeos que dio (si era admin): en el registro de otros queda 'admin', sin su nick
    const dePor = (por) => typeof por === 'string' && por.startsWith('chat:') && es(por.slice(5));
    for (const [clave, c] of await st.list({ prefix: 'c:' })) {
      if (!mias.has(clave) && c && Array.isArray(c.regalos) && c.regalos.some((x) => x && dePor(x.por))) escribir[clave] = { ...c, regalos: c.regalos.map((x) => (x && dePor(x.por) ? { ...x, por: 'admin' } : x)) };
    }
    for (const [clave, h] of await st.list({ prefix: 'h:' })) {
      if (!mias.has(clave) && h && Array.isArray(h.trofeos) && h.trofeos.some((x) => x && dePor(x.por))) escribir[clave] = { ...h, trofeos: h.trofeos.map((x) => (x && dePor(x.por) ? { ...x, por: 'admin' } : x)) };
    }
    // torneos: sin empezar, se le quita de la lista; con cuadro, alias en vez del nick y sin su equipo
    const tocados = [];
    for (const [clave, t] of await st.list({ prefix: 'tor:' })) {
      if (!t || !JSON.stringify(t).toLowerCase().match(new RegExp('"(' + [...ks].join('|') + ')"'))) continue;
      let nuevo;
      if (t.estado === 'borrador' || t.estado === 'inscripcion') {
        nuevo = { ...t, inscritos: (t.inscritos || []).filter((i) => !(i && es(i.nick))) };
      } else {
        const alias = new Map();
        const de = (n) => { const k = n.toLowerCase(); if (!alias.has(k)) alias.set(k, 'Borrado_' + (alias.size + 1 + (t.borrados || 0))); return alias.get(k); };
        const cambiar = (v) => {
          if (typeof v === 'string') return es(v) ? de(v) : v;
          if (Array.isArray(v)) return v.map(cambiar);
          if (v && typeof v === 'object') return Object.fromEntries(Object.entries(v).map(([a, b]) => [es(a) ? de(a) : a, cambiar(b)]));
          return v;
        };
        nuevo = cambiar({ ...t, inscritos: (t.inscritos || []).map((i) => (i && es(i.nick) ? { ...i, equipo: [] } : i)) });
        nuevo.borrados = (t.borrados || 0) + alias.size;
      }
      if (es(nuevo.creadoPor)) nuevo.creadoPor = 'admin';
      nuevo.v = (t.v || 0) + 1;
      escribir[clave] = nuevo;
      tocados.push(clave.slice(4));
    }

    for (let i = 0; i < borrar.length; i += 128) await st.delete(borrar.slice(i, i + 128));
    const pares = Object.entries(escribir);
    for (let i = 0; i < pares.length; i += 100) await st.put(Object.fromEntries(pares.slice(i, i + 100)));
    if (altas) await st.put('nusuarios', Math.max(0, ((await st.get('nusuarios')) || 0) - altas));
    this.memoRanking = null;
    this.memoPeriodos = null;
    this.decosCache = null; // que deje de salir con su marco en el chat
    for (const k of ks) {
      if (this.leidos) this.leidos.delete(k);
      if (this.rafagasPuente) this.rafagasPuente.delete(k);
      await this.echarDelChat(k, 'borrado');
    }
    for (const id of tocados) this.avisarTorneo(id);
    return propias.length;
  }

  /**
   * Purga diaria de datos antiguos (cron -> POST /purga). Plazos fijos, los de docs/PRIVACIDAD.md:
   *   presencia ('online'/'fuera')            minutos (TTL_MS y GRACIA_MS; aqui solo se repasa)
   *   UUID de salvajes para no contar dos veces ('idsclan')   24 h (DEDUP_MS)
   *   huellas de IP de altas ('altasip', 'pvip')   24 h;  choques de firma ('choques')   el dia
   *   registro de conexiones ('ses:<dia>')    DIAS_SESIONES (30)
   *   chat ('log:<dia>', 'chat:hist') y notas ('n:')   DIAS_REGISTRO_CHAT / NOTAS_DIAS (30)
   *   solicitudes de entrada sin contestar ('q:')   DIAS_PENDIENTE (30)
   *   registro de admins ('adm:<dia>')        DIAS_ADM (90)
   *   detalle de caza: ultima especie, ritmo por dia y contadores de la semana ('p:', 'w:')   DIAS_DETALLE (30) sin cazar
   *   podios guardados ('hist:') y temporada anterior   DIAS_HISTORICO (730);  torneos acabados   DIAS_TORNEO (365)
   *   consentimiento retirado sin pedir borrado   DIAS_RETIRADA (30) -> todo fuera
   *   datos de antes de la politica de quien no la acepta   DIAS_SIN_POLITICA (90) desde la primera purga -> todo fuera
   *   jugador sin actividad   DIAS_INACTIVO (365) -> todo fuera
   * simular = true: no escribe nada, solo dice lo que borraria.
   */
  async purgar(now, simular) {
    const st = this.ctx.storage;
    const DIA = 86400000;
    const inf = { ok: true, simulado: !!simular, sesiones: 0, chat: 0, admin: 0, notas: 0, pendientes: 0, dedup: 0, detalle: 0, semanas: 0, historico: 0, torneos: 0, jugadores: [] };
    const borrar = [], escribir = {};
    if (!simular) { // presencia: quien dejo de mandar pings sale ya (la alarma lo hace sola; esto es el cinturon)
      const online = (await st.get('online')) || {};
      if (await this.repasar(online, now)) await st.put('online', online);
    }
    let inicio = await st.get('purga:inicio');
    if (!Number.isFinite(inicio)) { inicio = now; escribir['purga:inicio'] = now; }
    escribir['purga:ultima'] = now;
    const diaUtc = (ms) => new Date(ms).toISOString().slice(0, 10);

    // --- registros por dia
    for (const [pre, corte, campo] of [['ses:', diaUtc(now - DIAS_SESIONES * DIA), 'sesiones'], ['log:', diaUtc(now - DIAS_REGISTRO_CHAT * DIA), 'chat'], ['adm:', diaMadrid(now - DIAS_ADM * DIA), 'admin']]) {
      for (const clave of (await st.list({ prefix: pre })).keys()) if (clave.slice(pre.length) < corte) { borrar.push(clave); inf[campo]++; }
    }
    const sesdias = await st.get('sesdias');
    if (Array.isArray(sesdias)) escribir.sesdias = sesdias.filter((d) => d >= diaUtc(now - DIAS_SESIONES * DIA));
    const hist = await st.get('chat:hist');
    if (Array.isArray(hist)) {
      const q = hist.filter((m) => m && now - m.ts < DIAS_REGISTRO_CHAT * DIA);
      if (q.length !== hist.length) { escribir['chat:hist'] = q; inf.chat += hist.length - q.length; }
    }
    for (const [clave, l] of await st.list({ prefix: 'n:' })) {
      if (!Array.isArray(l)) continue;
      const q = l.filter((x) => x && now - x.ts < NOTAS_DIAS * DIA);
      if (q.length !== l.length) { inf.notas += l.length - q.length; if (q.length) escribir[clave] = q; else borrar.push(clave); }
    }
    for (const [clave, q] of await st.list({ prefix: 'q:' })) {
      if (now - (Date.parse((q && q.fecha) || '') || inicio) > DIAS_PENDIENTE * DIA) { borrar.push(clave); inf.pendientes++; }
    }
    // --- anti-abuso de vida corta
    const ids = await st.get('idsclan');
    if (Array.isArray(ids)) {
      const vivos = idsVivos(ids, now);
      // los de formato viejo (sin hora) se sellan con la hora de esta purga: caducan en la siguiente
      if (vivos.length !== ids.length || ids.some((x) => typeof x === 'string')) { escribir.idsclan = vivos; inf.dedup = ids.length - vivos.length; }
    }
    for (const clave of ['altasip', 'pvip']) {
      const mapa = await st.get(clave);
      if (!mapa || typeof mapa !== 'object') continue;
      const q = {};
      for (const [h, ts] of Object.entries(mapa)) { const v = (Array.isArray(ts) ? ts : []).filter((t) => now - t < DIA); if (v.length) q[h] = v; }
      if (Object.keys(q).length) escribir[clave] = q; else borrar.push(clave);
    }
    const choques = await st.get('choques');
    if (choques && typeof choques === 'object') {
      const hoy = diaUtc(now), q = {};
      for (const [k, c] of Object.entries(choques)) if (c && c.d === hoy) q[k] = c;
      if (Object.keys(q).length) escribir.choques = q; else borrar.push('choques');
    }
    // --- historico y torneos
    const corteSem = diaUtc(now - DIAS_HISTORICO * DIA);
    for (const clave of (await st.list({ prefix: 'hist:sem:' })).keys()) if (clave.slice(9) < corteSem) { borrar.push(clave); inf.historico++; }
    for (const clave of (await st.list({ prefix: 'hist:mes:' })).keys()) if (clave.slice(9) < corteSem.slice(0, 7)) { borrar.push(clave); inf.historico++; }
    const temp = await st.get('temporada-anterior');
    if (temp && now - (Date.parse(temp.fecha || '') || inicio) > DIAS_HISTORICO * DIA) { borrar.push('temporada-anterior'); inf.historico++; }
    const torneos = await st.get('torneos');
    if (Array.isArray(torneos) && torneos.length) {
      const fuera = [];
      for (const [clave, t] of await st.list({ prefix: 'tor:' })) {
        if (t && t.estado === 'acabado' && now - (Date.parse(t.creado || '') || inicio) > DIAS_TORNEO * DIA) { borrar.push(clave); fuera.push(clave.slice(4)); inf.torneos++; }
      }
      if (fuera.length) escribir.torneos = torneos.filter((id) => !fuera.includes(id));
    }

    // --- jugadores: ultima actividad conocida de cada nick que salga en cualquier clave propia
    const ult = new Map();
    const visto = (k, ms) => { if (!ult.has(k)) ult.set(k, 0); if (Number.isFinite(ms) && ms > ult.get(k) && ms <= now + DIA) ult.set(k, ms); };
    const us = await st.list({ prefix: 'u:' });
    for (const [clave, u] of us) { const k = clave.split(':')[1]; visto(k, Date.parse((u && u.ultima) || '')); visto(k, Date.parse((u && u.primera) || '')); }
    const leidas = {};
    for (const pre of PREFIJOS_JUGADOR) {
      leidas[pre] = await st.list({ prefix: pre });
      for (const [clave, v] of leidas[pre]) {
        const k = clave.slice(pre.length);
        visto(k, 0);
        if (!v || typeof v !== 'object') continue;
        if (pre === 'p:') visto(k, Date.parse(v.ultima || ''));
        else if (pre === 'w:') visto(k, v.ultPing);
        else if (pre === 'pv:' ) visto(k, v.t);
        else if (pre === 'l:') visto(k, v.ts);
        else if (pre === 'm:' || pre === 'q:' || pre === 'r:') visto(k, Date.parse(v.fecha || ''));
        else if (pre === 'h:') visto(k, Date.parse(v.desde || ''));
        else if (pre === 'am:' && Array.isArray(v)) for (const a of v) visto(k, Date.parse((a && a.desde) || ''));
      }
    }
    const online = (await st.get('online')) || {};
    for (const [k, v] of Object.entries(online)) if (ult.has(k)) visto(k, v.seen);
    const fuera = new Set();
    for (const [k, ms] of ult) {
      const pv = leidas['pv:'].get('pv:' + k);
      let motivo = null;
      if (now - (ms || inicio) > DIAS_INACTIVO * DIA) motivo = 'inactivo';
      else if (!aceptada(pv)) {
        if (pv && Number.isFinite(pv.t)) { if (now - pv.t > DIAS_RETIRADA * DIA) motivo = 'retirada'; }
        else if (now - inicio > DIAS_SIN_POLITICA * DIA) motivo = 'sin-politica';
      }
      if (motivo) { fuera.add(k); inf.jugadores.push({ nick: k, motivo }); }
    }
    // --- detalle de caza de los que se quedan
    const corteDetalle = now - DIAS_DETALLE * DIA;
    for (const [clave, p] of leidas['p:']) {
      const k = clave.slice(2);
      if (fuera.has(k) || !p || (Date.parse(p.ultima || '') || 0) > corteDetalle) continue;
      const campos = ['ultimoPokemon', 'ultimoEntrenador', 'especie', 'picos', 'rafaga', 'hora', 'ids', 'sinPing', 'avisado', 'avisadoTope'].filter((c) => p[c] !== undefined);
      if (!campos.length) continue;
      const q = { ...p };
      for (const c of campos) delete q[c];
      escribir[clave] = q;
      inf.detalle++;
    }
    const semCorte = semanaMadrid(corteDetalle);
    for (const [clave, w] of leidas['w:']) {
      const k = clave.slice(2);
      if (fuera.has(k) || !w || typeof w.sem !== 'string' || w.sem >= semCorte) continue;
      // la semana vieja se pliega en los totales de por vida ('h:') y sus listas de la semana se tiran
      if (!simular) await this.plegarSemana(k, w, now);
      borrar.push(clave);
      inf.semanas++;
    }
    if (simular) return inf;
    for (let i = 0; i < borrar.length; i += 128) await st.delete(borrar.slice(i, i + 128));
    const pares = Object.entries(escribir);
    for (let i = 0; i < pares.length; i += 100) await st.put(Object.fromEntries(pares.slice(i, i + 100)));
    if (fuera.size) await this.borrarJugadores(fuera, now);
    this.memoRanking = null;
    this.memoPeriodos = null;
    return inf;
  }

  /**
   * Tablas del ranking (total, semana y mes), sin bloqueados. Se guardan en memoria hasta el siguiente salvaje
   * (o 60 s): machacar /ranking o pedir perfiles no recorre el storage.
   */
  async datosRanking(now) {
    const sem = semanaMadrid(now), mes = mesMadrid(now);
    const m = this.memoRanking;
    if (m && m.sem === sem && m.mes === mes && now - m.ts < 60000) {
      if (!m.datos) m.datos = tablasRanking([...m.filas.values()], sem, mes); // un /kill la cambio: se rehace en memoria
      return m.datos;
    }
    const bloq = await this.ctx.storage.list({ prefix: 'b:' });
    // opt-in: solo quien dijo ranking:true en POST /privacidad. Por defecto no sale nadie.
    const dentro = await this.enRanking();
    const filas = new Map();
    for (const [k, v] of await this.ctx.storage.list({ prefix: 'p:' })) if (dentro.has(k.slice(2)) && !bloq.has('b:' + k.slice(2))) filas.set(k.slice(2), filaRanking(v));
    const datos = tablasRanking([...filas.values()], sem, mes);
    this.memoRanking = { sem, mes, ts: now, filas, datos, dentro };
    return datos;
  }

  /**
   * Optimizacion (14-optimizacion.md): un /kill ya tiene la fila nueva de 'p:' (y un bloqueado no llega aqui), asi que la
   * pone en la copia en memoria en vez de tirarla; el siguiente /ranking no vuelve a listar todo el storage.
   * Bloquear, borrar y reiniciar siguen tirando la copia entera, y a los 60 s se relee igual que antes.
   */
  rankingCambia(k, p) {
    const m = this.memoRanking;
    if (!m || !m.filas) { this.memoRanking = null; return; }
    if (!m.dentro || !m.dentro.has(k)) return; // no participa en el ranking: su fila no entra
    m.filas.set(k, filaRanking(p));
    m.datos = null;
  }

  /**
   * Version y si es del clan, que llegan con cada ping. Solo se escribe si cambia algo
   * o cada 10 min (para "ultima vez visto"): el ping llega cada minuto por jugador.
   */
  async anotarUso(clave, body, now, ya) {
    const k = 'u:' + clave + ':pokechat';
    const u = ya ? ya.u : await this.ctx.storage.get(k);
    if (!u) return;
    // con firma guardada, solo su dueño cambia version y clan (si no, un ping falso
    // podria mandar "FUERA DEL CLAN" a Telegram en nombre de otro)
    const suyas = ya ? ya.suyas : await this.firmasDe(clave);
    if (suyas.length && !suyas.includes(String(body.firma || '').toLowerCase())) return;
    const ver = typeof body.ver === 'string' ? body.ver.slice(0, 16).replace(/[^0-9.]/g, '') : u.ver;
    // "en el clan" solo cuenta con firma: el 4.12 ya la ha ligado en este ping; un ping sin
    // firma (4.4.8 o un curl) no puede marcar a nadie FUERA DEL CLAN
    const enClan = suyas.length && typeof body.enClan === 'boolean' ? body.enClan : u.enClan;
    // rango del clan (lider/colider/miembro) que el mod lee en sus propias líneas del chat del clan: solo con firma
    const rango = suyas.length && typeof body.rango === 'string' ? (reglasRango(body.rango.slice(0, 30)) || u.rango || null) : (u.rango || null);
    const ultimaMs = Date.parse(u.ultima || 0) || 0;
    if (ver === u.ver && enClan === u.enClan && rango === (u.rango || null) && now - ultimaMs < 600000) return;
    // quien ya esta aceptado en el chat del clan es del clan: el marcador a veces no lo muestra
    const miembro = await this.ctx.storage.get('m:' + clave);
    if (enClan === false && u.enClan !== false && !miembro && await this.avisoPermitido(now)) {
      this.ctx.waitUntil(avisarTelegram(this.env, u.nick, 'pokechat', ver, 'FUERA DEL CLAN'));
    }
    await this.ctx.storage.put(k, { ...u, ver, enClan, ...(rango ? { rango } : {}), ultima: new Date(now).toISOString() });
  }

  /**
   * Primer ping de una sesion. Solo cuenta si el nick tiene alta del PokeChat y, si ya tiene
   * firma, es la suya: un ping falso con el nick de otro no ensucia el registro de conexiones.
   * Si habia salido hace menos de GRACIA_MS, sigue la misma sesion.
   */
  async entrada(clave, name, body, now, ya) {
    if (!(ya ? ya.u : await this.ctx.storage.get('u:' + clave + ':pokechat'))) return undefined;
    const suyas = ya ? ya.suyas : await this.firmasDe(clave);
    if (suyas.length && !suyas.includes(String(body.firma || '').toLowerCase())) return undefined; // como en /kill
    const fuera = (await this.ctx.storage.get('fuera')) || {};
    if (fuera[clave]) {
      const desde = fuera[clave].desde;
      delete fuera[clave];
      await this.ctx.storage.put('fuera', fuera);
      return desde;
    }
    return now;
  }

  /** Saca a alguien de 'online' dejando su sesion en 'fuera' (tras GRACIA_MS pasa a 'ses:'). */
  async cerrarSesion(v, k, now) {
    if (!v.desde) return;
    const fuera = (await this.ctx.storage.get('fuera')) || {};
    fuera[k] = { name: v.name, desde: v.desde, hasta: now };
    await this.ctx.storage.put('fuera', fuera);
    await this.anotarUltima(k, now);
  }

  /**
   * Los que llevan mas de TTL_MS sin ping pasan a 'fuera'; los que llevan fuera mas de
   * GRACIA_MS cierran su sesion en el registro de conexiones. Devuelve si cambio 'online'.
   */
  async repasar(online, now) {
    const fuera = (await this.ctx.storage.get('fuera')) || {};
    let cambio = false, cambioFuera = false;
    const caidos = [];
    for (const k of Object.keys(online)) {
      if (now - online[k].seen > TTL_MS) {
        if (online[k].desde) {
          fuera[k] = { name: online[k].name, desde: online[k].desde, hasta: online[k].seen };
          cambioFuera = true;
        }
        caidos.push(online[k].name);
        delete online[k];
        cambio = true;
      }
    }
    for (const n of caidos) await this.avisarPres(n, online); // W8: caduca sin /leave
    const salen = [];
    for (const k of Object.keys(fuera)) {
      if (now - fuera[k].hasta >= GRACIA_MS) {
        salen.push(fuera[k]);
        delete fuera[k];
        cambioFuera = true;
      }
    }
    if (cambioFuera) await this.ctx.storage.put('fuera', fuera);
    if (salen.length) await this.guardarSesiones(salen);
    for (const k of Object.keys(fuera)) if (fuera[k].hasta && caidos.includes(fuera[k].name)) await this.anotarUltima(k, fuera[k].hasta);
    return cambio;
  }

  /** «Visto por última vez» exacto: la hora del último ping al caerse o salir (antes, cada 10 min). 2-dic-2026. */
  async anotarUltima(k, ms) {
    const clave = 'u:' + k + ':pokechat';
    const u = await this.ctx.storage.get(clave);
    if (!u) return;
    if ((Date.parse(u.ultima || 0) || 0) >= ms) return;
    await this.ctx.storage.put(clave, { ...u, ultima: new Date(ms).toISOString() });
  }

  /**
   * Registro interno de conexiones (para mirar quien estaba cuando pasa algo): una lista de
   * sesiones por dia UTC de salida en 'ses:<dia>'. Se guardan DIAS_SESIONES dias ('sesdias' lleva la lista de
   * dias con registro, para borrar los viejos sin recorrer todo el almacen).
   */
  async guardarSesiones(salen) {
    const porDia = {};
    for (const s of salen) {
      const dia = new Date(s.hasta).toISOString().slice(0, 10);
      (porDia[dia] = porDia[dia] || []).push({ nick: s.name, desde: s.desde, hasta: s.hasta });
    }
    for (const [dia, lista] of Object.entries(porDia)) {
      const antes = (await this.ctx.storage.get('ses:' + dia)) || [];
      if (antes.length >= MAX_SES_DIA) continue; // tope de tamano: el valor no crece sin fin
      try {
        await this.ctx.storage.put('ses:' + dia, [...antes, ...lista].slice(0, MAX_SES_DIA));
      } catch { continue; /* si el registro no cabe, la presencia sigue funcionando */ }
      if (!antes.length) { try { await this.caducarSesiones(dia); } catch { /* la limpieza no debe romper la presencia */ } }
    }
  }

  /** Dia nuevo en el registro de conexiones: se apunta en 'sesdias' y se borran los de mas de DIAS_SESIONES dias. */
  async caducarSesiones(dia) {
    let dias = await this.ctx.storage.get('sesdias');
    if (!Array.isArray(dias)) { // primera vez: se monta con lo que ya hay guardado
      dias = [...(await this.ctx.storage.list({ prefix: 'ses:' })).keys()].map((k) => k.slice(4));
    }
    if (!dias.includes(dia)) dias.push(dia);
    dias.sort();
    const corte = new Date(Date.parse(dia + 'T00:00:00Z') - DIAS_SESIONES * 86400000).toISOString().slice(0, 10);
    const viejos = dias.filter((d) => d <= corte);
    for (let i = 0; i < viejos.length; i += 128) await this.ctx.storage.delete(viejos.slice(i, i + 128).map((d) => 'ses:' + d));
    await this.ctx.storage.put('sesdias', dias.filter((d) => d > corte));
  }

  /** Registro del chat del clan: 'log:<dia UTC>', DIAS_REGISTRO_CHAT dias. */
  async registrarChat(msg) {
    const dia = new Date(msg.ts).toISOString().slice(0, 10);
    const antes = await this.ctx.storage.get('log:' + dia);
    if (antes && antes.length >= MAX_LOG_DIA) return;
    try {
      await this.ctx.storage.put('log:' + dia, [...(antes || []), msg], { allowUnconfirmed: true });
    } catch { return; }
    if (!antes) { // limpieza de lo viejo, una vez al dia como mucho
      const corte = 'log:' + new Date(msg.ts - DIAS_REGISTRO_CHAT * 86400000).toISOString().slice(0, 10);
      const viejas = [...(await this.ctx.storage.list({ prefix: 'log:' })).keys()].filter((k) => k < corte);
      for (let i = 0; i < viejas.length; i += 128) await this.ctx.storage.delete(viejas.slice(i, i + 128));
    }
  }

  async chatEntre(a, b) {
    const out = [];
    for (let d = Date.parse(new Date(a).toISOString().slice(0, 10)); d <= b; d += 86400000) {
      const lista = await this.ctx.storage.get('log:' + new Date(d).toISOString().slice(0, 10));
      for (const m of lista || []) if (m.ts >= a && m.ts <= b) out.push({ hora: horaMadrid(m.ts), nick: m.nick, texto: m.texto });
    }
    return out;
  }

  /** Sesiones que se solapan con [a, b], las abiertas incluidas, ordenadas por entrada. */
  async sesionesEntre(a, b, online, now) {
    const out = [];
    // una sesion se guarda en el dia en que acaba: se miran los dias de a a b y dos mas
    for (let d = Date.parse(new Date(a).toISOString().slice(0, 10)); d <= b + 2 * 86400000; d += 86400000) {
      const lista = await this.ctx.storage.get('ses:' + new Date(d).toISOString().slice(0, 10));
      for (const s of lista || []) if (s.desde <= b && s.hasta >= a) out.push(s);
    }
    const fuera = (await this.ctx.storage.get('fuera')) || {};
    for (const v of Object.values(fuera)) if (v.desde <= b && v.hasta >= a) out.push({ nick: v.name, desde: v.desde, hasta: v.hasta });
    for (const v of Object.values(online)) if (v.desde && v.desde <= b) out.push({ nick: v.name, desde: v.desde, hasta: null });
    return out.sort((x, y) => x.desde - y.desde).map((s) => ({
      nick: s.nick,
      entra: horaMadrid(s.desde),
      sale: s.hasta ? horaMadrid(s.hasta) : 'sigue conectado',
      duracion: duracion((s.hasta || now) - s.desde),
    }));
  }

  /** Alarma para la proxima caducidad: sin pings el objeto duerme y nadie avisaria de la salida. */
  async programar(online) {
    const fuera = (await this.ctx.storage.get('fuera')) || {};
    const tiempos = [
      ...Object.values(online).filter((v) => v.desde).map((v) => v.seen + TTL_MS + 1000),
      ...Object.values(fuera).map((v) => v.hasta + GRACIA_MS + 1000),
    ];
    if (!tiempos.length) return;
    const proxima = Math.min(...tiempos);
    const actual = await this.ctx.storage.getAlarm();
    if (actual === null || proxima < actual) await this.ctx.storage.setAlarm(proxima);
  }

  async alarm() {
    const now = Date.now();
    const online = (await this.ctx.storage.get('online')) || {};
    if (await this.repasar(online, now)) await this.ctx.storage.put('online', online);
    await this.programar(online);
  }

  // ---------- chat privado del clan ----------

  async webSocketMessage(ws, datos) {
    // 2 KB por mensaje; 4 KB solo para torneos: un equipo de 6 con objeto, habilidad y 4 movimientos pasa de 2 KB
    // y se tiraba sin respuesta (la inscripcion se quedaba colgada)
    if (typeof datos !== 'string' || datos.length > 4096) return;
    let m;
    try { m = JSON.parse(datos); } catch { return; }
    if (!m || typeof m !== 'object') return;
    if (datos.length > 2048 && m.t !== 'torneos' && m.t !== 'wiki') return;
    const yo = ws.deserializeAttachment() || {};
    if (m.t === 'hola' && yo.estado === 'nuevo') return this.presentarse(ws, m);
    if (m.t === 'msg' && yo.estado === 'dentro') return this.mensaje(ws, yo, m);
    if (m.t === 'reac' && yo.estado === 'dentro') return this.reaccion(ws, yo, m);
    if (m.t === 'monedas' && yo.estado === 'dentro') return this.monedas(ws, yo, m);
    if (m.t === 'perfil' && yo.estado === 'dentro') return this.perfil(ws, yo, m);
    if ((m.t === 'inicio' || m.t === 'album' || m.t === 'logros' || m.t === 'visto') && yo.estado === 'dentro') return this.lectura(ws, yo, m);
    if (m.t === 'leido' && yo.estado === 'dentro') return this.marcarLeido(yo, m);
    if (m.t === 'hist' && yo.estado === 'dentro') return this.historialDia(ws, yo, m);
    if (m.t === 'miembros' && yo.estado === 'dentro') return this.miembros(ws, yo);
    if ((m.t === 'nota' || m.t === 'notas' || m.t === 'nota-leida') && yo.estado === 'dentro') return this.notas(ws, yo, m);
    if (m.t === 'admin' && yo.estado === 'dentro') return this.adminWeb(ws, yo, m);
    if (m.t === 'torneos' && yo.estado === 'dentro') return this.torneos(ws, yo, m);
    if (m.t === 'amigos' && yo.estado === 'dentro') return this.amigos(ws, yo, m);
    if (m.t === 'wiki' && yo.estado === 'dentro') return this.wiki(ws, yo, m);
  }

  async webSocketClose(ws, codigo) {
    const yo = ws.deserializeAttachment() || {};
    try { ws.close(codigo === 1005 ? 1000 : codigo, 'adios'); } catch { /* ya cerrado */ }
    if (yo.estado === 'dentro' && yo.nick) {
      const k = yo.nick.toLowerCase();
      const quedan = this.ctx.getWebSockets().some((s) => {
        if (s === ws) return false;
        const a = s.deserializeAttachment() || {};
        return a.estado === 'dentro' && a.nick && a.nick.toLowerCase() === k;
      });
      if (!quedan) await this.volcarLeido(k);
      if (yo.cliente === 'web' || yo.v === 2) await this.avisarPres(yo.nick, null, ws);
    }
  }

  async webSocketError(ws) {
    try { ws.close(1011, 'error'); } catch { /* ya cerrado */ }
  }

  /** Mismas reglas que /kill: alta del PokeChat, sin bloqueo y la firma del nick. Luego, miembro aprobado. */
  async presentarse(ws, m) {
    // W1: tipo de cliente ('web' | 'mod') y version del protocolo; sin 'cliente', el permiso web es 'web' y la firma 'mod'
    const cliente = m.cliente === 'web' || m.cliente === 'mod' ? m.cliente : (typeof m.token === 'string' ? 'web' : 'mod');
    ws.serializeAttachment({ ...(ws.deserializeAttachment() || {}), cliente, v: m.v === 2 ? 2 : undefined });
    if (typeof m.token === 'string') return this.presentarseConToken(ws, m.token);
    const name = typeof m.name === 'string' && NOMBRE_OK.test(m.name.trim()) ? m.name.trim() : null;
    const firma = typeof m.firma === 'string' ? m.firma.toLowerCase() : '';
    if (!name || !FIRMA_OK.test(firma)) return this.echar(ws, 'datos');
    const k = name.toLowerCase();
    if (!(await this.ctx.storage.get('u:' + k + ':pokechat'))) return this.echar(ws, 'sin alta');
    if (await this.ctx.storage.get('b:' + k)) return this.echar(ws, 'bloqueado');
    if (PRIVACIDAD_EN_CHAT && !aceptada(await this.ctx.storage.get('pv:' + k))) return this.echar(ws, 'privacidad');
    const lig = await this.ligarFirma(k, name, firma, 'chat', Date.now());
    if (!lig.ok) return this.echar(ws, 'firma');
    this.limitarSocketsNick(ws, k);
    const yo = ws.deserializeAttachment() || {};
    let aviso = name + ' pide entrar al chat privado del clan.';
    if (await this.ctx.storage.get('m:' + k)) {
      if (!lig.nueva) return this.entrar(ws, name);
      // tenia acceso pero ninguna instalacion ligada (aceptado antes de usar el 4.12, o firma
      // soltada): puede ser el o alguien que se le adelanta con su nick. Lo confirma el admin.
      await this.ctx.storage.delete(['m:' + k, 'q:' + k]);
      aviso = name + ' tenía acceso al chat del clan y entra desde una instalación nueva. Acepta solo si sabes que es él.';
    } else if (lig.nueva && esAdminChat(this.env, name)) {
      aviso = 'OJO: ' + name + ' es admin del chat y pide entrar desde una instalación nueva. Acepta solo si sabes que es él.';
    }
    ws.serializeAttachment({ ts: yo.ts, ip: yo.ip, cliente: yo.cliente, v: yo.v, estado: 'pendiente', nick: name });
    enviar(ws, { t: 'pendiente' });
    // una sola solicitud por nick; a quien se quito con !quitar no se le vuelve a avisar
    if (!(await this.ctx.storage.get('q:' + k)) && !(await this.ctx.storage.get('r:' + k))) {
      await this.ctx.storage.put('q:' + k, { nick: name, fecha: new Date().toISOString() });
      if (await this.avisoPermitido(Date.now(), 'avisos-chat')) {
        this.ctx.waitUntil(llamarTelegram(this.env, 'sendMessage', {
          chat_id: this.env.TG_CHAT,
          text: aviso,
          reply_markup: { inline_keyboard: [[
            { text: 'Aceptar', callback_data: 'aceptar:' + name },
            { text: 'Rechazar', callback_data: 'quitar:' + name },
          ]] },
        }));
      }
    }
  }

  /** Como mucho CHAT_SOCKETS_NICK conexiones por nick y tipo de cliente (W1): se cierran las mas viejas. */
  limitarSocketsNick(ws, k) {
    const tipo = (ws.deserializeAttachment() || {}).cliente || 'mod';
    const suyos = this.ctx.getWebSockets().filter((s) => {
      if (s === ws) return false;
      const a = s.deserializeAttachment() || {};
      return a.nick && a.nick.toLowerCase() === k && (a.estado === 'dentro' || a.estado === 'pendiente') && (a.cliente || 'mod') === tipo;
    }).sort((x, y) => ((x.deserializeAttachment() || {}).ts || 0) - ((y.deserializeAttachment() || {}).ts || 0));
    for (const s of suyos.slice(0, Math.max(0, suyos.length - (CHAT_SOCKETS_NICK - 1)))) {
      // W13: el cliente nuevo sabe por que se le cierra (no reconecta solo; ofrece «Usar aqui»)
      if ((s.deserializeAttachment() || {}).v === 2) enviar(s, { t: 'fuera', motivo: 'otra conexion' });
      s.serializeAttachment({ estado: 'fuera' });
      try { s.close(4009, 'otra conexion'); } catch { /* ya cerrado */ }
    }
  }

  /** App web: el permiso firmado (web-token) ya dice quien es; aun asi se mira alta, bloqueo y miembro. */
  async presentarseConToken(ws, token) {
    // v2: solo vale el billete de ambito "chat" (5 min, lo da media.py a la web con su cookie); el "entrar" no
    let name;
    if (token.startsWith('v2|')) {
      // y de este clan: el mismo MEDIA_SECRET firma los de todos los ?clan= (media.py ya lo mira por su lado)
      const v2 = await verificarPermisoV2(this.env.MEDIA_SECRET, token, 'chat');
      const miClan = (ws.deserializeAttachment() || {}).clan;
      name = v2 && (!miClan || v2.clan === miClan) ? v2.nick : null;
    } else name = await verificarToken(this.env.MEDIA_SECRET, token);
    if (!name) return this.echar(ws, 'permiso');
    const k = name.toLowerCase();
    if (!(await this.ctx.storage.get('u:' + k + ':pokechat'))) return this.echar(ws, 'sin alta');
    if (await this.ctx.storage.get('b:' + k)) return this.echar(ws, 'bloqueado');
    if (!(await this.ctx.storage.get('m:' + k))) return this.echar(ws, 'no miembro');
    if (PRIVACIDAD_EN_CHAT && !aceptada(await this.ctx.storage.get('pv:' + k))) return this.echar(ws, 'privacidad');
    this.limitarSocketsNick(ws, k);
    return this.entrar(ws, name);
  }

  async entrar(ws, name) {
    const yo = ws.deserializeAttachment() || {};
    ws.serializeAttachment({ ts: yo.ts, ip: yo.ip, cliente: yo.cliente, v: yo.v, estado: 'dentro', nick: name, rafaga: [] });
    const desde = Date.now() - 48 * 3600000;
    const hist = ((await this.ctx.storage.get('chat:hist')) || []).filter((x) => x.ts >= desde);
    // lo que lleva puesto cada uno: se calcula una vez y se guarda en memoria hasta que alguien se cambia (3-dic-2026)
    if (!this.decosCache) {
      const dd = {};
      for (const c of (await this.ctx.storage.list({ prefix: 'c:' })).values()) {
        const d = decoDe(c.equip);
        if (Object.keys(d).length) dd[c.nick] = d;
      }
      this.decosCache = dd;
    }
    const decos = this.decosCache;
    const dentro = { t: 'dentro', hist, admin: esAdminChat(this.env, name), decos };
    if (yo.v === 2) { // W2: solo a quien saluda con v:2
      const k = name.toLowerCase();
      Object.assign(dentro, { max: CHAT_MAX_TEXTO, leido: await this.leidoDe(k), presencia: await this.presencia(), silencio: null, yo: name });
    }
    enviar(ws, dentro);
    if (yo.v === 2) { // notas privadas pendientes, justo despues de entrar
      const notas = await this.notasDe(name.toLowerCase(), Date.now());
      if (notas.length) enviar(ws, { t: 'notas', notas });
    }
    if (yo.cliente === 'web' || yo.v === 2) await this.avisarPres(name);
  }

  /** Notas sin leer de un nick, sin las caducadas. */
  async notasDe(k, now) {
    const l = (await this.ctx.storage.get('n:' + k)) || [];
    return l.filter((x) => x && now - x.ts < NOTAS_DIAS * 86400000);
  }

  /**
   * Notas privadas (repaso 18, fallo 23). {t:'nota', a, texto, tmp} deja una nota a un miembro del clan (este o no
   * conectado); {t:'notas'} devuelve las tuyas; {t:'nota-leida', ids} las borra. El autor es siempre el nick que se
   * presento con su firma. A quien la recibe se le entrega en vivo si tiene la app abierta.
   */
  async notas(ws, yo, m) {
    const now = Date.now();
    const k = yo.nick.toLowerCase();
    if (m.t === 'notas') return enviar(ws, { t: 'notas', notas: await this.notasDe(k, now), todas: true });
    if (m.t === 'nota-leida') {
      const ids = Array.isArray(m.ids) ? m.ids.filter((x) => typeof x === 'string' && ID_NOTA_OK.test(x)).slice(0, NOTAS_MAX) : [];
      if (!ids.length) return;
      const l = (await this.ctx.storage.get('n:' + k)) || [];
      const quedan = l.filter((x) => x && !ids.includes(x.id) && now - x.ts < NOTAS_DIAS * 86400000);
      if (quedan.length) await this.ctx.storage.put('n:' + k, quedan);
      else await this.ctx.storage.delete('n:' + k);
      return;
    }
    const tmp = typeof m.tmp === 'string' && TMP_OK.test(m.tmp) ? m.tmp : null;
    const fallo = (error) => enviar(ws, { t: 'nota-ok', tmp, error });
    if (!this.frenar(ws, yo, 'rnota', 60000, NOTA_MIN_MAX, now)) return fallo('limite');
    const texto = limpiarTextoChat(m.texto);
    const a = typeof m.a === 'string' && NOMBRE_OK.test(m.a) ? m.a.toLowerCase() : null;
    if (!texto || !a) return fallo('datos');
    if (a === k) return fallo('datos');
    const miembro = await this.ctx.storage.get('m:' + a);
    if (!miembro) return fallo('no miembro');
    const nota = { id: crypto.randomUUID().replace(/-/g, '').slice(0, 10), de: yo.nick, texto, ts: now };
    const l = (await this.notasDe(a, now));
    await this.ctx.storage.put('n:' + a, [...l, nota].slice(-NOTAS_MAX));
    enviar(ws, { t: 'nota-ok', tmp, id: nota.id, a: miembro.nick || m.a });
    const txt = JSON.stringify({ t: 'notas', notas: [nota] });
    for (const s of this.ctx.getWebSockets()) {
      const x = s.deserializeAttachment() || {};
      if (x.estado === 'dentro' && x.v === 2 && x.nick && x.nick.toLowerCase() === a) enviarTexto(s, txt);
    }
  }

  // ---------- chat de la web nueva: leido, historial por dias, presencia y miembros (W6-W9) ----------

  /** Hasta donde ha leido el clan un nick (ms): memoria primero, luego 'l:<nick>'. */
  async leidoDe(k) {
    const mem = this.leidos && this.leidos.get(k);
    if (mem) return mem.ts;
    const l = await this.ctx.storage.get('l:' + k);
    return l && typeof l.ts === 'number' ? l.ts : 0;
  }

  /** W6: {t:'leido', ts}. Solo sube; se escribe como mucho una vez cada LEIDO_CADA_MS por nick. */
  async marcarLeido(yo, m) {
    const now = Date.now();
    const ts = Number(m.ts);
    if (!Number.isFinite(ts) || ts <= 0 || ts > now + 60000) return;
    const k = yo.nick.toLowerCase();
    this.leidos = this.leidos || new Map();
    const antes = this.leidos.get(k) || { ts: await this.leidoDe(k), escrito: 0 };
    if (ts <= antes.ts) return;
    const nuevo = { ts: Math.round(ts), escrito: antes.escrito, pendiente: true };
    if (now - antes.escrito >= LEIDO_CADA_MS) {
      await this.ctx.storage.put('l:' + k, { ts: nuevo.ts });
      nuevo.escrito = now;
      nuevo.pendiente = false;
    }
    this.leidos.set(k, nuevo);
  }

  /** Al cerrar la ultima conexion de un nick, lo leido que quedo en memoria se guarda. */
  async volcarLeido(k) {
    const mem = this.leidos && this.leidos.get(k);
    if (!mem || !mem.pendiente) return;
    await this.ctx.storage.put('l:' + k, { ts: mem.ts });
    mem.pendiente = false;
    mem.escrito = Date.now();
  }

  /** W7: {t:'hist', dia} -> los mensajes de 'log:<dia>' (UTC, 30 dias como mucho, uno por segundo). */
  async historialDia(ws, yo, m) {
    const now = Date.now();
    if (typeof m.dia !== 'string' || !DIA_OK.test(m.dia)) return;
    const pedido = Date.parse(m.dia + 'T00:00:00Z');
    const hoy = Date.parse(new Date(now).toISOString().slice(0, 10) + 'T00:00:00Z');
    if (!Number.isFinite(pedido) || pedido > hoy || hoy - pedido > DIAS_REGISTRO_CHAT * 86400000) {
      return enviar(ws, { t: 'hist', dia: m.dia, mensajes: [], fin: true });
    }
    if (yo.uhist && now - yo.uhist < HIST_CADA_MS) return enviar(ws, { t: 'hist', dia: m.dia, error: 'limite' });
    ws.serializeAttachment({ ...yo, uhist: now });
    const lista = (await this.ctx.storage.get('log:' + m.dia)) || [];
    enviar(ws, { t: 'hist', dia: m.dia, mensajes: lista, fin: hoy - pedido >= DIAS_REGISTRO_CHAT * 86400000 });
  }

  /** W8: quien esta en el juego ('juego', de 'online') y quien solo en la web ('app', socket web dentro). En memoria. */
  async presencia(online) {
    const on = online || (await this.ctx.storage.get('online')) || {};
    const mapa = new Map();
    for (const [k, v] of Object.entries(on)) mapa.set(k, { nick: v.name, estado: 'juego', visto: v.seen });
    const now = Date.now();
    for (const s of this.ctx.getWebSockets()) {
      const a = s.deserializeAttachment() || {};
      if (a.estado !== 'dentro' || a.cliente !== 'web' || !a.nick) continue;
      const k = a.nick.toLowerCase();
      if (!mapa.has(k)) mapa.set(k, { nick: a.nick, estado: 'app', visto: now });
    }
    return [...mapa.values()].sort((x, y) => x.nick.localeCompare(y.nick));
  }

  /** Estado actual de un nick: 'juego', 'app' o null. `sin` = socket que se esta cerrando (no cuenta). */
  async estadoDe(k, online, sin) {
    const on = online || (await this.ctx.storage.get('online')) || {};
    if (on[k]) return 'juego';
    const web = this.ctx.getWebSockets().some((s) => {
      if (s === sin) return false;
      const a = s.deserializeAttachment() || {};
      return a.estado === 'dentro' && a.cliente === 'web' && a.nick && a.nick.toLowerCase() === k;
    });
    return web ? 'app' : null;
  }

  /** Difunde {t:'pres', nick, estado} a los clientes v:2 solo si el estado del nick ha cambiado. */
  async avisarPres(nick, online, sin) {
    const k = nick.toLowerCase();
    const estado = await this.estadoDe(k, online, sin);
    this.pres = this.pres || new Map();
    if (this.pres.has(k) ? this.pres.get(k) === estado : estado === null) return;
    this.pres.set(k, estado);
    const txt = JSON.stringify({ t: 'pres', nick, estado, ts: Date.now() });
    for (const s of this.ctx.getWebSockets()) {
      if (s === sin) continue;
      const a = s.deserializeAttachment() || {};
      if (a.estado === 'dentro' && a.v === 2) enviarTexto(s, txt);
    }
  }

  /** W9: {t:'miembros'} -> [{nick, desde, visto, rango, estado}] con 'm:' y 'u:'. Una vez cada 5 s por conexion. */
  async miembros(ws, yo) {
    const now = Date.now();
    if (yo.umiem && now - yo.umiem < MIEMBROS_CADA_MS) return enviar(ws, { t: 'miembros', error: 'limite' });
    ws.serializeAttachment({ ...yo, umiem: now });
    const online = (await this.ctx.storage.get('online')) || {};
    const altas = await this.ctx.storage.list({ prefix: 'u:' });
    const lista = [];
    for (const [clave, m] of await this.ctx.storage.list({ prefix: 'm:' })) {
      const k = clave.slice(2);
      const u = altas.get('u:' + k + ':pokechat') || {};
      const nick = m && NOMBRE_OK.test(m.nick || '') ? m.nick : (u.nick || k);
      const visto = online[k] ? online[k].seen : (Date.parse(u.ultima || '') || null);
      lista.push({ nick, desde: m && m.fecha ? m.fecha : null, visto, rango: typeof u.rango === 'string' ? u.rango : null, estado: await this.estadoDe(k, online) });
    }
    lista.sort((a, b) => (a.estado ? 0 : 1) - (b.estado ? 0 : 1) || (b.visto || 0) - (a.visto || 0) || a.nick.localeCompare(b.nick));
    enviar(ws, { t: 'miembros', miembros: lista });
  }

  /**
   * Manada (bloque 12, 06-W10): ordenes de admin desde la web. El permiso se mira en CADA orden (esAdminChat);
   * la de quien no es admin se rechaza y se apunta en 'adm:<dia>' con rechazado: true. Se apuntan tambien las
   * que cambian algo (aceptar, quitar) y las que aun no existen (borrar-msg, borrar-medio, silenciar: llegan con
   * W11, W12 y M4). Leer (pendientes, registro) no se apunta. Bloquear y soltar firmas siguen en Telegram.
   */
  /**
   * Torneos del clan (torneos.js; docs/rediseno/v3/22-torneos-y-analizador.md). {t:'torneos', accion, ...}.
   * Jugador: lista, ver, apuntar (con equipo registrado), borrarme, marcar. Admin (esAdminChat, mirado en cada
   * orden y apuntado en 'adm:'): crear, editar, abrir, publicar, sortear, fijar, descalificar, borrar.
   * Oculto: quien no es admin solo ve los publicados. Cada cambio avisa a todos con {t:'torneo', id}.
   */
  async torneos(ws, yo, m) {
    const now = Date.now();
    if (!this.frenar(ws, yo, 'rtor', 60000, TORNEOS_MIN_MAX, now)) return enviar(ws, { t: 'torneos', accion: m.accion, ok: false, error: 'limite' });
    const accion = typeof m.accion === 'string' ? m.accion.slice(0, 20) : '';
    const admin = esAdminChat(this.env, yo.nick);
    const res = (o) => enviar(ws, { t: 'torneos', accion, ...o });
    const ids = (await this.ctx.storage.get('torneos')) || [];
    if (accion === 'lista') {
      const todos = ids.length ? await this.ctx.storage.get(ids.map((id) => 'tor:' + id)) : new Map();
      const lista = [...todos.values()].filter((t) => t && (admin || t.publico)).map(Torneos.resumen);
      return res({ ok: true, admin, torneos: lista });
    }
    const id = Torneos.esId(m.id) ? m.id : null;
    const ADMIN = ['crear', 'editar', 'abrir', 'publicar', 'sortear', 'fijar', 'descalificar', 'borrar'];
    if (ADMIN.includes(accion)) {
      if (!admin) {
        const l = (await this.ctx.storage.get('adm:' + diaMadrid(now))) || [];
        if (l.length < MAX_ADM_DIA) { l.push({ ts: now, quien: yo.nick, accion: 'torneo-' + accion, objeto: id, rechazado: true }); await this.ctx.storage.put('adm:' + diaMadrid(now), l); }
        return res({ ok: false, error: 'no autorizado' });
      }
    }
    if (accion === 'crear') {
      const v = Torneos.validarDatos(m);
      if (!v.ok) return res(v);
      if (ids.length >= Torneos.MAX_TORNEOS) return res({ ok: false, error: 'muchos' });
      const base = v.datos.nombre.toLowerCase().normalize('NFD').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '').slice(0, 30) || 'torneo';
      let nid = base;
      for (let k = 2; ids.includes(nid); k++) nid = `${base}-${k}`;
      const t = Torneos.nuevoTorneo(nid, v.datos, { quien: yo.nick, ahora: now });
      await this.ctx.storage.put('tor:' + nid, t);
      await this.ctx.storage.put('torneos', [...ids, nid]);
      await this.apuntarAdm(yo.nick, 'torneo-crear', nid, now);
      return res({ ok: true, id: nid, torneo: Torneos.vista(t, { nick: yo.nick, admin }) });
    }
    if (!id) return res({ ok: false, error: 'datos' });
    const t = await this.ctx.storage.get('tor:' + id);
    if (!t || (!admin && !t.publico)) return res({ ok: false, error: 'no-existe' });
    if (accion === 'ver') return res({ ok: true, admin, torneo: Torneos.vista(t, { nick: yo.nick, admin }) });
    let r;
    if (accion === 'apuntar') r = Torneos.apuntar(t, yo.nick, m.equipo, now);
    else if (accion === 'borrarme') r = Torneos.desapuntar(t, yo.nick);
    else if (accion === 'marcar') r = Torneos.marcar(t, yo.nick, Number(m.gane), Number(m.pierde));
    else if (accion === 'editar') {
      if (t.estado !== 'borrador' && t.estado !== 'inscripcion') r = { ok: false, error: 'estado' };
      else {
        const v = Torneos.validarDatos(m);
        if (v.ok && v.datos.plazas < t.inscritos.length) r = { ok: false, error: 'plazas' };
        else if (v.ok) { Object.assign(t, v.datos); r = { ok: true }; } else r = v;
      }
    } else if (accion === 'abrir') {
      if (t.estado !== 'borrador' && t.estado !== 'inscripcion') r = { ok: false, error: 'estado' };
      else { t.estado = m.cerrar ? 'borrador' : 'inscripcion'; r = { ok: true }; }
    } else if (accion === 'publicar') { t.publico = m.publico !== false; r = { ok: true }; }
    else if (accion === 'sortear') r = Torneos.sortear(t, { orden: m.orden === 'lista' ? 'lista' : 'azar' });
    else if (accion === 'fijar') r = Torneos.fijar(t, Number(m.r), Number(m.i), Number(m.ga), Number(m.gb));
    else if (accion === 'descalificar') r = NOMBRE_OK.test(m.nick || '') ? Torneos.descalificar(t, m.nick) : { ok: false, error: 'datos' };
    else if (accion === 'borrar') {
      await this.ctx.storage.delete('tor:' + id);
      await this.ctx.storage.put('torneos', ids.filter((x) => x !== id));
      await this.apuntarAdm(yo.nick, 'torneo-borrar', id, now);
      this.avisarTorneo(id);
      return res({ ok: true, id, borrado: true });
    } else return res({ ok: false, error: 'accion' });
    if (!r.ok) return res(r);
    t.v = (t.v || 0) + 1;
    await this.ctx.storage.put('tor:' + id, t);
    if (ADMIN.includes(accion)) await this.apuntarAdm(yo.nick, 'torneo-' + accion, id, now);
    // al despublicar se avisa a todos: si no, quien lo tenia abierto lo seguia viendo hasta recargar
    this.avisarTorneo(id, t.publico || accion === 'publicar' ? null : 'admin');
    return res({ ...r, ok: true, torneo: Torneos.vista(t, { nick: yo.nick, admin }) });
  }

  /**
   * Amigos (29-nov-2026): lista propia de gente de FUERA del clan para tenerla a mano en la app (privado y TP).
   * {t:'amigos', accion: 'lista' | 'poner' | 'quitar', nick}. Guardado en 'am:<nick en minúscula>' = [{ nick, desde }].
   * No se avisa al otro ni hace falta que acepte: es una agenda personal. Los del clan ya salen en Miembros.
   */
  async amigos(ws, yo, m) {
    const now = Date.now();
    const accion = typeof m.accion === 'string' ? m.accion.slice(0, 10) : '';
    const res = (o) => enviar(ws, { t: 'amigos', accion, ...o });
    if (!this.frenar(ws, yo, 'rami', 60000, AMIGOS_MIN_MAX, now)) return res({ ok: false, error: 'limite' });
    const clave = 'am:' + yo.nick.toLowerCase();
    const lista = (await this.ctx.storage.get(clave)) || [];
    if (accion === 'lista') return res({ ok: true, amigos: lista });
    const nick = typeof m.nick === 'string' && NOMBRE_OK.test(m.nick) ? m.nick : null;
    if (!nick) return res({ ok: false, error: 'nick' });
    const k = nick.toLowerCase();
    if (accion === 'quitar') {
      const quedan = lista.filter((a) => a.nick.toLowerCase() !== k);
      if (quedan.length) await this.ctx.storage.put(clave, quedan); else await this.ctx.storage.delete(clave);
      return res({ ok: true, amigos: quedan });
    }
    if (accion !== 'poner') return res({ ok: false, error: 'accion' });
    if (k === yo.nick.toLowerCase()) return res({ ok: false, error: 'tu' });
    if (await this.ctx.storage.get('m:' + k)) return res({ ok: false, error: 'del-clan' });
    if (lista.some((a) => a.nick.toLowerCase() === k)) return res({ ok: true, amigos: lista, ya: true });
    if (lista.length >= AMIGOS_MAX) return res({ ok: false, error: 'lleno' });
    const nueva = [...lista, { nick, desde: new Date(now).toISOString() }];
    await this.ctx.storage.put(clave, nueva);
    return res({ ok: true, amigos: nueva });
  }

  /**
   * {t:'wiki', accion:'leer'|'poner'|'quitar'|'mover', seccion, ...}: secciones de la wiki que no salen de ningun
   * dato del juego (Torre, Raids, Safari...) y que los admins rellenan a mano. Leer, cualquier miembro; cambiar, admin.
   * Entrada: {id, titulo, texto, pokemon:[ids], datos:[[clave, valor]], por, fecha}.
   */
  async wiki(ws, yo, m) {
    const now = Date.now();
    const accion = typeof m.accion === 'string' ? m.accion.slice(0, 10) : '';
    const seccion = typeof m.seccion === 'string' ? m.seccion : '';
    const admin = esAdminChat(this.env, yo.nick);
    const res = (o) => enviar(ws, { t: 'wiki', accion, seccion, ...o });
    if (!this.frenar(ws, yo, 'rwik', 60000, WIKI_MIN_MAX, now)) return res({ ok: false, error: 'limite' });
    if (!WIKI_SECCIONES.includes(seccion)) return res({ ok: false, error: 'seccion' });
    const clave = 'wk:' + seccion;
    const lista = (await this.ctx.storage.get(clave)) || [];
    if (accion === 'leer') return res({ ok: true, entradas: lista, admin });
    if (!admin) {
      await this.apuntarAdm(yo.nick, 'wiki-' + accion, seccion, now);
      return res({ ok: false, error: 'no autorizado' });
    }
    const guardar = async (l) => {
      if (l.length) await this.ctx.storage.put(clave, l); else await this.ctx.storage.delete(clave);
      return res({ ok: true, entradas: l, admin });
    };
    const id = typeof m.id === 'string' && /^[a-z0-9]{4,16}$/.test(m.id) ? m.id : null;
    if (accion === 'quitar') {
      if (!id || !lista.some((x) => x.id === id)) return res({ ok: false, error: 'id' });
      await this.apuntarAdm(yo.nick, 'wiki-quitar', seccion + '/' + id, now);
      return guardar(lista.filter((x) => x.id !== id));
    }
    if (accion === 'mover') {
      const i = lista.findIndex((x) => x.id === id);
      const j = i + (m.dir === -1 ? -1 : 1);
      if (i < 0 || j < 0 || j >= lista.length) return res({ ok: false, error: 'id' });
      const l = [...lista];
      [l[i], l[j]] = [l[j], l[i]];
      return guardar(l);
    }
    if (accion !== 'poner') return res({ ok: false, error: 'accion' });
    const nueva = fichaWiki(m.entrada, id, yo.nick, now);
    if (!nueva) return res({ ok: false, error: 'titulo' });
    const i = id ? lista.findIndex((x) => x.id === id) : -1;
    if (id && i < 0) return res({ ok: false, error: 'id' });
    if (i < 0 && lista.length >= WIKI_MAX) return res({ ok: false, error: 'lleno' });
    const l = [...lista];
    if (i < 0) l.push(nueva); else l[i] = nueva;
    await this.apuntarAdm(yo.nick, 'wiki-poner', seccion + '/' + nueva.id, now);
    return guardar(l);
  }

  /** {t:'torneo', id}: «ha cambiado, vuelve a pedirlo». Si es oculto, solo a los admins conectados. */
  avisarTorneo(id, solo) {
    const txt = JSON.stringify({ t: 'torneo', id });
    for (const s of this.ctx.getWebSockets()) {
      const a = s.deserializeAttachment() || {};
      if (a.estado !== 'dentro') continue;
      if (solo === 'admin' && !esAdminChat(this.env, a.nick)) continue;
      enviarTexto(s, txt);
    }
  }

  async apuntarAdm(quien, accion, objeto, now) {
    const clave = 'adm:' + diaMadrid(now);
    const l = (await this.ctx.storage.get(clave)) || [];
    if (l.length >= MAX_ADM_DIA) return;
    l.push({ ts: now, quien, accion, objeto });
    await this.ctx.storage.put(clave, l);
  }

  async adminWeb(ws, yo, m) {
    const now = Date.now();
    if (!this.frenar(ws, yo, 'radm', 60000, ADMIN_MIN_MAX, now)) return;
    const accion = typeof m.accion === 'string' ? m.accion.slice(0, 20) : '';
    const nick = typeof m.nick === 'string' && NOMBRE_OK.test(m.nick) ? m.nick : null;
    const dia = diaMadrid(now);
    const apuntar = async (extra) => {
      const clave = 'adm:' + dia;
      const l = (await this.ctx.storage.get(clave)) || [];
      if (!l.length) { // primera del dia: se borra lo de hace mas de DIAS_ADM dias
        const corte = diaMadrid(now - DIAS_ADM * 86400000);
        const viejas = [...(await this.ctx.storage.list({ prefix: 'adm:' })).keys()].filter((k) => k.slice(4) < corte).slice(0, 100);
        if (viejas.length) await this.ctx.storage.delete(viejas);
      }
      if (l.length >= MAX_ADM_DIA) return;
      l.push({ ts: now, quien: yo.nick, accion, objeto: nick || (typeof m.id === 'string' ? m.id.slice(0, 40) : null), ...(extra || {}) });
      await this.ctx.storage.put(clave, l);
    };
    if (!esAdminChat(this.env, yo.nick)) {
      await apuntar({ rechazado: true });
      return enviar(ws, { t: 'admin', accion, ok: false, error: 'no autorizado' });
    }
    if (accion === 'pendientes') {
      const pendientes = [...(await this.ctx.storage.list({ prefix: 'q:' })).values()]
        .filter((q) => q && NOMBRE_OK.test(q.nick || '')).map((q) => ({ nick: q.nick, fecha: q.fecha || null }))
        .sort((a, b) => String(a.fecha).localeCompare(String(b.fecha)));
      return enviar(ws, { t: 'admin', accion, ok: true, pendientes });
    }
    if (accion === 'registro') {
      const d = typeof m.dia === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(m.dia) ? m.dia : dia;
      const l = (await this.ctx.storage.get('adm:' + d)) || [];
      return enviar(ws, { t: 'admin', accion, ok: true, dia: d, registro: l.slice(-200).reverse() });
    }
    if (accion === 'aceptar' || accion === 'quitar') {
      if (!nick) return enviar(ws, { t: 'admin', accion, ok: false, error: 'datos' });
      // como !aceptar: sin alta del PokeChat no hay a quien aceptar (quedaba un 'm:' que nunca podia entrar)
      if (accion === 'aceptar' && !(await this.ctx.storage.get('u:' + nick.toLowerCase() + ':pokechat'))) return enviar(ws, { t: 'admin', accion, ok: false, error: 'sin alta' });
      await this.cambiarMiembro(nick, accion === 'aceptar');
      await apuntar();
      return enviar(ws, { t: 'admin', accion, ok: true, nick });
    }
    // Títulos (30-nov-2026): un admin pone o quita cualquier título a un miembro desde Manada.
    // 'titulos' {nick} → los que tiene (y cuáles vienen de un logro, que no se pueden quitar);
    // 'titulo' {nick, id, poner} → lo pone o lo quita (si lo llevaba puesto, se le quita de encima).
    if (accion === 'titulos' || accion === 'titulo') {
      if (!nick) return enviar(ws, { t: 'admin', accion, ok: false, error: 'datos' });
      const k = nick.toLowerCase();
      const mi = await this.ctx.storage.get('m:' + k);
      if (!mi) return enviar(ws, { t: 'admin', accion, ok: false, error: 'no miembro' });
      const w = (await this.ctx.storage.get('w:' + k)) || null;
      const h = await this.registroDe(k, w, now);
      const deLogro = titulosDe(h);
      const c = (await this.ctx.storage.get('c:' + k)) || { nick: mi.nick || nick, saldo: 0, ganado: 0, items: [], equip: {} };
      if (!Array.isArray(c.items)) c.items = [];
      const lista = () => c.items.filter((x) => { const a = articulo(x); return a && a.tipo === 'titulo'; });
      if (accion === 'titulos') return enviar(ws, { t: 'admin', accion, ok: true, nick: mi.nick || nick, titulos: lista(), deLogro });
      const id = typeof m.id === 'string' ? m.id.slice(0, 40) : '';
      const a = articulo(id);
      if (!a || a.tipo !== 'titulo') return enviar(ws, { t: 'admin', accion, ok: false, error: 'titulo' });
      const poner = m.poner === true;
      if (!poner && deLogro.includes(id)) return enviar(ws, { t: 'admin', accion, ok: false, error: 'de-logro' });
      const tiene = c.items.includes(id);
      if (poner === tiene) return enviar(ws, { t: 'admin', accion, ok: true, nick: mi.nick || nick, titulos: lista(), deLogro, ya: true });
      let nueva = null;
      if (poner) {
        c.items.push(id);
        nueva = anotarNovedad(c, crypto.randomUUID().slice(0, 8), now, { tipo: 'titulo', ref: id, monedas: 0, texto: 'Nuevo título: ' + a.nombre });
      } else {
        c.items = c.items.filter((x) => x !== id);
        if (c.equip && c.equip.titulo === id) delete c.equip.titulo;
      }
      await this.ctx.storage.put('c:' + k, c);
      await apuntar({ titulo: id, poner });
      if (nueva) this.avisarNovedad(k, c, [nueva]);
      return enviar(ws, { t: 'admin', accion, ok: true, nick: mi.nick || nick, titulos: lista(), deLogro });
    }
    if (accion === 'borrar-msg' || accion === 'borrar-medio' || accion === 'silenciar') {
      await apuntar({ pendiente: true });
      return enviar(ws, { t: 'admin', accion, ok: false, error: 'pronto' });
    }
    return enviar(ws, { t: 'admin', accion, ok: false, error: 'accion' });
  }

  async mensaje(ws, yo, m) {
    const texto = limpiarTextoChat(m.texto);
    if (!texto) return;
    const now = Date.now();
    const rafaga = (yo.rafaga || []).filter((t) => now - t < 60000); // ultimo minuto
    if (rafaga.filter((t) => now - t < CHAT_RAFAGA_MS).length >= CHAT_RAFAGA_MAX || rafaga.length >= CHAT_MIN_MAX) {
      // la web deja de esperar al momento (antes esperaba 8 s a un ok que no llegaba)
      if (typeof m.tmp === 'string' && TMP_OK.test(m.tmp)) enviar(ws, { t: 'ok', tmp: m.tmp, error: 'limite' });
      return enviar(ws, { t: 'sistema', texto: 'Vas muy rápido, espera un momento.' });
    }
    ws.serializeAttachment({ ...yo, rafaga: [...rafaga, now] });
    if (texto.startsWith('!') && esAdminChat(this.env, yo.nick)) {
      // la orden no es un mensaje: la web quita su burbuja en vez de dejarla «sin confirmar» (3-dic-2026)
      if (typeof m.tmp === 'string' && TMP_OK.test(m.tmp)) enviar(ws, { t: 'ok', tmp: m.tmp, error: 'orden' });
      return this.ordenAdmin(ws, texto, yo.nick);
    }
    // el nick siempre es el del que se presento con su firma: nadie escribe en nombre de otro
    const msg = { id: crypto.randomUUID().slice(0, 8), nick: yo.nick, texto, ts: now };
    // W4: medio subido a media.py, validado por forma; solo si el texto lo cita
    const md = m.medio;
    if (md && typeof md === 'object' && typeof md.id === 'string' && MEDIO_OK.test(md.id) && texto.includes('[[media:' + md.id + ']]')
      && (md.tipo === 'imagen' || md.tipo === 'video')) {
      const lado = (x) => (Number.isInteger(x) && x >= 1 && x <= 8192 ? x : null);
      msg.medio = { id: md.id, tipo: md.tipo, w: lado(md.w), h: lado(md.h) };
      if (md.tipo === 'video' && typeof md.dur === 'number' && md.dur >= 0 && md.dur <= 60) msg.medio.dur = Math.round(md.dur * 100) / 100;
    }
    // escribir ya no da monedas: solo cuenta mientras dure el fondo viejo de misiones (semanas anteriores a POOL_V2_DESDE)
    if (semanaMadrid(now) < POOL_V2_DESDE) {
      await this.contar(yo.nick.toLowerCase(), now, (w) => {
        let c = false;
        if (!w.ultMsg || now - w.ultMsg >= 15000) { w.mensajes = (w.mensajes || 0) + 1; w.ultMsg = now; c = true; }
        if (/\[\[media:[0-9a-f]{12}\]\]/.test(texto)) { w.medios = (w.medios || 0) + 1; c = true; }
        return c;
      });
    }
    // respuesta a otro mensaje (app web): se copia un trozo del original para que se vea aunque caduque
    if (m.resp && typeof m.resp === 'string') {
      const orig = ((await this.ctx.storage.get('chat:hist')) || []).find((x) => x.id === m.resp);
      if (orig) msg.resp = { id: orig.id, nick: orig.nick, texto: String(orig.texto).slice(0, 140) };
    }
    // W4: a quien va dirigido (miembros citados con @ y el autor del mensaje respondido); lo usa la web para avisar
    const citados = [...new Set([...texto.matchAll(/@([A-Za-z0-9_]{2,16})/g)].map((x) => x[1].toLowerCase()))].slice(0, MENCIONES_MAX);
    const para = new Set();
    if (citados.length) {
      const miembros = await this.ctx.storage.get(citados.map((k) => 'm:' + k));
      for (const k of citados) { const mm = miembros.get('m:' + k); if (mm) para.add(mm.nick || k); }
    }
    if (msg.resp && msg.resp.nick) para.add(msg.resp.nick);
    para.delete(yo.nick);
    if (para.size) msg.para = [...para];
    const tmp = typeof m.tmp === 'string' && TMP_OK.test(m.tmp) ? m.tmp : null;
    if (tmp) enviar(ws, { t: 'ok', tmp, id: msg.id }); // solo a quien envia, antes que el eco
    await this.difundir(msg);
  }

  /** Reaccion con un emoji a un mensaje (app web): pone o quita la tuya. */
  async reaccion(ws, yo, m) {
    const emoji = typeof m.emoji === 'string' && m.emoji.length <= 26 && EMOJI_OK.test(m.emoji) ? m.emoji : '';
    if (!emoji || typeof m.id !== 'string') return;
    // rafaga propia: cada reaccion reescribe 'chat:hist' entero y la reparte a todo el clan
    const ahoraR = Date.now();
    const rreac = (yo.rreac || []).filter((t) => ahoraR - t < REAC_RAFAGA_MS);
    if (rreac.length >= REAC_RAFAGA_MAX) return enviar(ws, { t: 'sistema', texto: 'Vas muy rápido, espera un momento.' });
    ws.serializeAttachment({ ...yo, rreac: [...rreac, ahoraR] });
    const hist = (await this.ctx.storage.get('chat:hist')) || [];
    const msg = hist.find((x) => x.id === m.id);
    if (!msg) return;
    // sin prototipo: ninguna clave que venga de fuera puede tocar Object.prototype
    const reac = Object.assign(Object.create(null), msg.reac || {});
    const lista = reac[emoji] || [];
    reac[emoji] = lista.includes(yo.nick) ? lista.filter((n) => n !== yo.nick) : [...lista, yo.nick].slice(-50);
    if (!reac[emoji].length) delete reac[emoji];
    if (Object.keys(reac).length > 12) return;
    msg.reac = reac;
    await this.ctx.storage.put('chat:hist', hist);
    // reaccionar ya no da monedas: solo cuenta mientras dure el fondo viejo de misiones
    if (semanaMadrid(ahoraR) < POOL_V2_DESDE && msg.nick !== yo.nick && reac[emoji] && reac[emoji].includes(yo.nick)) {
      await this.contar(yo.nick.toLowerCase(), ahoraR, (w) => {
        if (!Array.isArray(w.reacciones)) w.reacciones = [];
        if (w.reacciones.includes(msg.id) || w.reacciones.length >= 100) return false;
        w.reacciones.push(msg.id);
      });
    }
    const txt = JSON.stringify({ t: 'reac', id: msg.id, reac });
    for (const s of this.ctx.getWebSockets()) {
      const a = s.deserializeAttachment() || {};
      if (a.estado === 'dentro') enviarTexto(s, txt);
    }
  }

  /**
   * Suma a los contadores de la semana del jugador (misiones). cambio(w) devuelve false si no tocó nada.
   * Devuelve las novedades recién apuntadas (op.paraMod: salen ya marcadas mod:true, el mod las enseña una vez).
   */
  async contar(k, now, cambio, ya, op) {
    const sem = semanaMadrid(now);
    let w = await this.ctx.storage.get('w:' + k);
    // semana nueva: antes de tirar los contadores viejos se pliegan en el registro de por vida 'h:'
    if (w && typeof w.sem === 'string' && w.sem < sem) await this.plegarSemana(k, w, now, ya);
    if (!w || w.sem !== sem) w = semanaVacia(sem);
    const lista = misionesDe(sem);
    const antes = lista.map((x) => progreso(w, x.campo));
    if (cambio(w) === false) return [];
    // cobro automatico: solo se lee 'c:' si este cambio hace que alguna mision llegue a su objetivo
    // (o, en /kill, si sube algun logro). La mayoria de pings y de salvajes no leen 'c:'.
    const cruza = lista.some((x, i) => antes[i] < x.objetivo && progreso(w, x.campo) >= x.objetivo);
    if (cruza || (op && op.logros)) {
      try {
        const r = await this.alDia(k, now, { w, p: ya && ya.p, nick: ya && ya.nick, escribir: { ['w:' + k]: w }, rapido: !cruza, paraMod: !!(op && op.paraMod) });
        if (r && r.escrito) return r.nuevas || []; // 'w:' ha ido en la misma escritura que el abono
      } catch { /* las monedas no deben cortar ni el ping ni los puntos */ }
    }
    await this.ctx.storage.put('w:' + k, w);
    return [];
  }

  /**
   * Pone al dia las monedas y los logros de un miembro: abona las misiones de la semana ya cumplidas (liquidar) y
   * los escalones de logro recien alcanzados (evaluar), da los titulos, apunta las novedades en su buzon y avisa a
   * sus conexiones con {t:'novedad'}. Todo lo que cambia se guarda en una sola escritura, junto con d.escribir.
   * d: { w (contadores guardados, de la semana que sean), p, c, h, m (si ya estan leidos), nick, escribir,
   *      rapido (salir sin leer 'c:' si ningun logro de caza o combate sube), forzar (guardar 'c:' aunque no haya abonos) }
   * Devuelve null si no es miembro (no cobra), o { c, h, p, m, nuevas, escrito }.
   */
  async alDia(k, now, d) {
    const sem = semanaMadrid(now);
    const w = d.w || null;
    const p = d.p || (await this.ctx.storage.get('p:' + k)) || null;
    const teniaH = d.h || (await this.ctx.storage.get('h:' + k));
    const h = teniaH || (await this.registroDe(k, w, now, { p: p || undefined, nick: d.nick }));
    if (d.rapido && h.logrosIni && !haySubida(h, valores(h, w, p, null, null, now))) return { escrito: false };
    const m = d.m !== undefined ? d.m : await this.ctx.storage.get('m:' + k);
    if (!m) return null;
    const c = d.c || (await this.ctx.storage.get('c:' + k)) || { saldo: 0, ganado: 0, items: [], equip: {} };
    if (!Array.isArray(c.items)) c.items = [];
    if (!c.equip || typeof c.equip !== 'object') c.equip = {};
    c.nick = c.nick || m.nick || d.nick || h.nick || k; // el nick de 'c:' es la clave de las decoraciones del chat: no se cambia
    const pendientes = liquidar(c, w && w.sem === sem ? w : null, sem);
    // Camino del cachorro (bloque 6): antes de evaluar, para que el logro 'man-camino' vea c.inicio.fin
    const pasos = caminar(c, cifrasVida(h, w), now, !!d.abierta);
    const primera = !h.logrosIni;
    const todasSubidas = evaluar(h, valores(h, w, p, c, m, now), now);
    // el final del camino va en la misma novedad que sus pasos (un miembro antiguo cobra todo de una vez)
    const finCamino = pasos.length ? todasSubidas.find((s) => s.id === 'man-camino') : null;
    const subidas = finCamino ? todasSubidas.filter((s) => s !== finCamino) : todasSubidas;
    if (pasos.length) {
      const monedas = pasos.reduce((t, x) => t + x.premio, 0) + (finCamino ? finCamino.monedas : 0);
      pendientes.push({
        tipo: 'inicio', ref: finCamino ? 'fin' : pasos.map((x) => x.id).join(','), monedas,
        texto: finCamino ? 'Camino del cachorro completado' : pasos.length === 1 ? 'Camino del cachorro: ' + pasos[0].texto : 'Camino del cachorro: ' + pasos.length + ' pasos',
      });
    }
    if (finCamino) { c.saldo = (c.saldo || 0) + finCamino.monedas; c.ganado = (c.ganado || 0) + finCamino.monedas; }
    let cambioC = pendientes.length > 0, cambioH = primera || todasSubidas.length > 0;
    h.logrosIni = true;
    let monedasLogros = 0;
    for (const s of subidas) monedasLogros += s.monedas;
    if (monedasLogros) { c.saldo = (c.saldo || 0) + monedasLogros; c.ganado = (c.ganado || 0) + monedasLogros; cambioC = true; }
    // titulos de los escalones alcanzados: a la coleccion, sin equipar (tambien repone uno que faltara)
    for (const t of titulosDe(h)) if (articulo(t) && !c.items.includes(t)) { c.items.push(t); cambioC = true; }
    if (subidas.length && primera && subidas.length > 1) {
      // primera evaluacion: lo que ya tenia ganado se concede de una vez, en una sola novedad
      const n = subidas.reduce((t, s) => t + (s.a - s.de), 0);
      pendientes.push({ tipo: 'logro', ref: 'inicial', monedas: monedasLogros, texto: 'Has desbloqueado ' + n + ' escalones de logro' });
    } else {
      for (const s of subidas) pendientes.push({ tipo: 'logro', ref: s.id + ':' + s.a, monedas: s.monedas, texto: 'Logro: ' + nombreSubida(s) });
    }
    const nuevas = pendientes.map((x) => anotarNovedad(c, crypto.randomUUID().slice(0, 8), now, x));
    // 08-14: lo que nace de un /ping o un /kill va en su respuesta al mod (premios) y queda entregado: mod:true
    if (d.paraMod) for (const n of nuevas) n.mod = true;
    if (d.forzar) cambioC = true;
    const escribir = { ...(d.escribir || {}) };
    if (cambioC) escribir['c:' + k] = c;
    if (cambioH) escribir['h:' + k] = h;
    const escrito = cambioC || cambioH;
    if (escrito) await this.ctx.storage.put(escribir);
    if (nuevas.length) this.avisarNovedad(k, c, nuevas);
    return { c, h, p, m, nuevas, escrito };
  }

  /** Avisa de lo recien ganado a las conexiones de ese nick, esten en la seccion que esten. */
  avisarNovedad(k, c, nuevas) {
    for (const s of this.ctx.getWebSockets()) {
      const a = s.deserializeAttachment() || {};
      if (a.estado === 'dentro' && a.nick && a.nick.toLowerCase() === k) enviar(s, { t: 'novedad', novedades: nuevas, saldo: c.saldo });
    }
  }

  /**
   * Registro de por vida de un nick, creado y sembrado si no existia. La siembra hace que h + w cuadre con el
   * ranking: lo que 'p:' ya tiene contado menos lo que sigue en un 'w:' sin plegar. 'ya' = lo que 'p:' ya lleva
   * sumado en esta misma peticion y aun no esta en ningun 'w:' ({p, salvajes, entrenadores, nick}).
   */
  async registroDe(k, w, now, ya) {
    const h = await this.ctx.storage.get('h:' + k);
    if (h) return h;
    const p = (ya && ya.p) || (await this.ctx.storage.get('p:' + k)) || {};
    const nuevo = registroVacio((ya && ya.nick) || p.nick || k, new Date(now).toISOString());
    const num = (v) => (Number.isFinite(v) && v > 0 ? v : 0);
    nuevo.salvajes = Math.max(0, num(p.kills) - num(ya && ya.salvajes) - num(w && w.salvajes));
    nuevo.entrenadores = Math.max(0, num(p.victorias) - num(ya && ya.entrenadores) - num(w && w.entrenadores));
    return nuevo;
  }

  /** Pliega en 'h:' los contadores de una semana ya pasada (una sola vez: plegar() mira h.ultSem). */
  async plegarSemana(k, w, now, ya) {
    try {
      const h = await this.registroDe(k, w, now, ya);
      if (plegar(h, w)) await this.ctx.storage.put('h:' + k, h);
    } catch { /* el historico no debe cortar ni el ping ni los puntos */ }
  }

  /**
   * Foto del ranking al cambiar de semana o de mes (lunes y dia 1, hora de Madrid). No hay reloj global:
   * 'p.sem' y 'p.mes' se pisan jugador a jugador en su siguiente /kill, asi que la foto se hace en la primera
   * peticion del periodo nuevo que pasa por aqui (/kill antes de tocar 'p:', y /ranking). 'hist:actual' dice que
   * periodo esta abierto. La primera vez solo se apunta el periodo: de lo anterior no hay foto exacta.
   */
  async cerrarPeriodos(now) {
    const sem = semanaMadrid(now), mes = mesMadrid(now);
    const marca = sem + '|' + mes;
    if (this.periodoVisto === marca) return;
    try {
      const act = await this.ctx.storage.get('hist:actual');
      if (act && act.sem === sem && act.mes === mes) { this.periodoVisto = marca; return; }
      const cierres = [];
      if (act && typeof act.sem === 'string' && act.sem < sem) cierres.push(['sem', act.sem, semanaMadrid, 'hist:sem:']);
      if (act && typeof act.mes === 'string' && act.mes < mes) cierres.push(['mes', act.mes, mesMadrid, 'hist:mes:']);
      const escribir = { 'hist:actual': { sem, mes } };
      if (cierres.length) {
        const bloq = await this.ctx.storage.list({ prefix: 'b:' });
        const dentro = await this.enRanking(); // la foto del periodo solo lleva a quien participa en el ranking
        const ps = [...(await this.ctx.storage.list({ prefix: 'p:' })).entries()].filter(([k]) => dentro.has(k.slice(2)) && !bloq.has('b:' + k.slice(2)));
        const hs = new Map(); // registros de por vida tocados en este cierre (uno por nick aunque cierren semana y mes)
        for (const [campo, id, delMs, pre] of cierres) {
          if (await this.ctx.storage.get(pre + id)) continue; // ya estaba hecha: no se cuenta dos veces
          const filas = ps.map(([k, p]) => ({ k: k.slice(2), p, f: filaPeriodo(p, campo, id, delMs) })).filter((x) => x.f && x.f.puntos > 0)
            .sort((a, b) => b.f.puntos - a.f.puntos || a.f.nick.localeCompare(b.f.nick));
          escribir[pre + id] = {
            [campo]: id, cerrado: new Date(now).toISOString(), top: filas.slice(0, TOP_HISTORICO).map((x) => x.f),
            jugadores: filas.length, total: filas.reduce((t, x) => t + x.f.puntos, 0),
          };
          for (let i = 0; i < filas.length; i++) {
            const { k, p } = filas[i];
            let h = hs.get(k);
            if (!h) { h = await this.registroDe(k, await this.ctx.storage.get('w:' + k), now, { p }); hs.set(k, h); }
            const puesto = i + 1;
            if (campo === 'sem') {
              if (h.ultFoto && h.ultFoto >= id) continue;
              h.ultFoto = id;
              h.semanasActivas = (h.semanasActivas || 0) + 1;
              if (puesto <= 3) h.podios = (h.podios || 0) + 1;
              if (puesto === 1) h.primeros = (h.primeros || 0) + 1;
              if (!h.mejorPuesto || !h.mejorPuesto.n || puesto < h.mejorPuesto.n) h.mejorPuesto = { n: puesto, sem: id };
              if (p.mejorDia && p.mejorDia.n > ((h.mejorDia && h.mejorDia.n) || 0)) h.mejorDia = { n: p.mejorDia.n, dia: p.mejorDia.dia };
            } else {
              if (h.ultFotoMes && h.ultFotoMes >= id) continue;
              h.ultFotoMes = id;
              if (puesto <= 3) h.podiosMes = (h.podiosMes || 0) + 1;
            }
          }
        }
        for (const [k, h] of hs) escribir['h:' + k] = h;
      }
      // todo junto y sin esperas en medio: o queda la foto entera con sus registros, o no queda nada
      const pares = Object.entries(escribir), tandas = [];
      for (let i = 0; i < pares.length; i += 100) tandas.push(this.ctx.storage.put(Object.fromEntries(pares.slice(i, i + 100))));
      await Promise.all(tandas);
      this.periodoVisto = marca;
      this.memoPeriodos = null;
    } catch { /* el historico no debe cortar los puntos ni el ranking */ }
  }

  /** Freno por conexion: como mucho 'max' mensajes de ese tipo por ventana. Devuelve false si hay que cortar. */
  frenar(ws, yo, campo, ventana, max, now) {
    // se guarda [primera, ms desde la primera...]: con las horas enteras (13 cifras cada una) los frenos llenos a la
    // vez pasaban de los 2 KB que admite el adjunto y serializeAttachment reventaba. Lee tambien la lista vieja.
    const g = Array.isArray(yo[campo]) ? yo[campo] : [];
    const lista = g.map((t, i) => (i > 0 && t < 1e12 ? g[0] + t : t)).filter((t) => now - t < ventana);
    if (lista.length >= max) return false;
    lista.push(now);
    yo[campo] = [lista[0], ...lista.slice(1).map((t) => t - lista[0])];
    ws.serializeAttachment({ ...yo });
    return true;
  }

  /**
   * LoboCoins por el chat de la app web: ver, comprar o equipar. Las misiones se cobran solas: 'reclamar' se
   * conserva para la app de antes y solo devuelve el estado (la mision ya sale como reclamada al cumplirse).
   */
  async monedas(ws, yo, m) {
    const now = Date.now();
    // rafaga propia: la app vieja podia pedir 'ver' en bucle a velocidad de red (reloj del PC adelantado)
    if (!this.frenar(ws, yo, 'rmon', MONEDAS_RAFAGA_MS, MONEDAS_RAFAGA_MAX, now)) return;
    const k = yo.nick.toLowerCase();
    const sem = semanaMadrid(now), dia = diaMadrid(now);
    const wCrudo = await this.ctx.storage.get('w:' + k);
    // antes de nada: lo cumplido sin abonar (la semana del despliegue, o un fallo entre dos escrituras) y los logros
    let est = await this.alDia(k, now, { w: wCrudo, nick: yo.nick });
    const c = (est && est.c) || (await this.ctx.storage.get('c:' + k)) || { saldo: 0, ganado: 0, items: [], equip: {} };
    c.nick = yo.nick;
    if (!c.recl || c.recl.sem !== sem) c.recl = { sem, ids: [] };
    const w = wCrudo && wCrudo.sem === sem ? wCrudo : semanaVacia(sem);
    const lista = misionesDe(sem);
    const tienda = tiendaDe(dia, sem);
    let aviso = null, cambio = false, deco = false;
    const id = typeof m.id === 'string' ? m.id.slice(0, 40) : null;
    if (m.accion === 'comprar') {
      const a = [...tienda.diaria, ...tienda.semanal].find((y) => y.id === id) || siempreEnVenta(id);
      if (!a) aviso = 'Eso ya no está a la venta.';
      else if (c.items.includes(a.id)) aviso = 'Ya lo tienes.';
      else if (!((c.saldo || 0) >= a.precio)) aviso = 'Te faltan ' + (a.precio - (c.saldo || 0)) + ' LoboCoins.'; // sin saldo guardado: 0, no NaN
      else {
        // comprar ya no cambia lo que llevas puesto: se queda en la coleccion y se pone desde ahi
        c.saldo -= a.precio; c.items.push(a.id); cambio = true;
        aviso = 'Comprado: ' + a.nombre;
      }
    } else if (m.accion === 'equipar' && TIPOS.includes(m.tipo)) {
      const puesto = c.equip[m.tipo] || null;
      if (!id) delete c.equip[m.tipo];
      else if (c.items.includes(id) && (articulo(id) || {}).tipo === m.tipo) c.equip[m.tipo] = id;
      // solo se escribe y se reparte si de verdad cambia (antes escribia en cada llamada)
      if ((c.equip[m.tipo] || null) !== puesto) { cambio = true; deco = m.tipo !== 'fondo'; }
    }
    if (cambio) {
      // se guarda junto con los logros de armario que esto haga subir (coleccion, conjunto, capricho)
      const r = est ? await this.alDia(k, now, { w: wCrudo, c, h: est.h, p: est.p, m: est.m, nick: yo.nick, forzar: true }) : null;
      if (r) est = r; else await this.ctx.storage.put('c:' + k, c);
    }
    if (deco) {
      const d = decoDe(c.equip);
      if (this.decosCache) { if (Object.keys(d).length) this.decosCache[yo.nick] = d; else delete this.decosCache[yo.nick]; }
      for (const s of this.ctx.getWebSockets()) {
        const a = s.deserializeAttachment() || {};
        if (a.estado === 'dentro') enviar(s, { t: 'deco', nick: yo.nick, deco: d });
      }
    }
    enviar(ws, {
      t: 'monedas', saldo: c.saldo, ganado: c.ganado, ahora: now, finDia: finDiaMadrid(now), finSem: finSemanaMadrid(now),
      misiones: estadoMisiones(lista, w, c),
      todas: { premio: PREMIO_TODAS, reclamada: c.recl.ids.includes('todas'), cobrada: c.recl.ids.includes('todas') },
      tienda, items: c.items.map(articulo).filter(Boolean), equip: c.equip, aviso,
      novedades: (c.buzon || []).filter((x) => !x.visto),
    });
  }

  /**
   * Perfil de un miembro (propio o de otro). Decision del dueño: de otro solo se ven estadisticas y lo que tiene
   * y lleva puesto; nunca su saldo, lo ganado, sus logros ni nada interno. Todas las cifras salen del worker.
   */
  async perfil(ws, yo, msg) {
    const now = Date.now();
    if (!this.frenar(ws, yo, 'rper', 60000, PERFIL_MIN_MAX, now)) return;
    const pedido = typeof msg.nick === 'string' && msg.nick.trim() ? msg.nick.trim() : yo.nick;
    if (!NOMBRE_OK.test(pedido)) return enviar(ws, { t: 'perfil', nick: String(pedido).slice(0, 16), existe: false, mio: false });
    const k = pedido.toLowerCase();
    const mio = k === yo.nick.toLowerCase();
    const leidos = await this.ctx.storage.get(['m:' + k, 'b:' + k, 'w:' + k, 'u:' + k + ':pokechat', 'online']);
    const m = leidos.get('m:' + k);
    if (!m || leidos.get('b:' + k)) return enviar(ws, { t: 'perfil', nick: pedido, existe: false, mio });
    const w = leidos.get('w:' + k) || null;
    await this.cerrarPeriodos(now);
    let c, h, p;
    if (mio) { // el propio: de paso se cobra lo pendiente y se miran los logros de tiempo
      const est = await this.alDia(k, now, { w, m, nick: yo.nick });
      ({ c, h, p } = est);
    } else {
      p = (await this.ctx.storage.get('p:' + k)) || null;
      c = (await this.ctx.storage.get('c:' + k)) || { items: [], equip: {} };
      h = await this.registroDe(k, w, now, { p: p || undefined }); // si aun no tiene, se calcula sin guardarlo
    }
    const sem = semanaMadrid(now);
    const v = cifrasVida(h, w);
    const wSem = w && w.sem === sem ? w : semanaVacia(sem);
    const rk = await this.datosRanking(now);
    const puesto = (tabla) => {
      const i = tabla.ranking.findIndex((f) => f.nick.toLowerCase() === k);
      return { n: i + 1, de: tabla.jugadores, puntos: i < 0 ? 0 : tabla.ranking[i].puntos };
    };
    const online = leidos.get('online') || {};
    const u = leidos.get('u:' + k + ':pokechat');
    const equip = {};
    for (const t of TIPOS) equip[t] = c.equip && c.equip[t] && articulo(c.equip[t]) ? c.equip[t] : null;
    const items = (Array.isArray(c.items) ? c.items : []).filter((id) => articulo(id));
    const resp = {
      t: 'perfil', nick: m.nick || pedido, existe: true, mio,
      ident: {
        nick: m.nick || pedido, desde: m.fecha || null, enLinea: !!(online[k] && now - online[k].seen <= TTL_MS),
        visto: u && typeof u.ultima === 'string' ? u.ultima.slice(0, 10) : null, rango: u && typeof u.rango === 'string' ? u.rango : null,
        vistoTs: online[k] ? online[k].seen : (u && Date.parse(u.ultima || '')) || null,
      },
      equip,
      cifras: {
        salvajes: v.salvajes, entrenadores: v.entrenadores, especies: v.especies, fuertes: v.fuertes, rivales: v.rivales,
        // los puntos de otro solo se ven si participa en el ranking (los propios, siempre)
        minutos: v.minutos, dias: v.dias, puntos: mio || (await this.enRanking()).has(k) ? (p && p.puntos) || 0 : 0, misiones: v.misiones, semanasTodas: v.semanasTodas,
        registroDesde: h.desde || null,
      },
      semana: { salvajes: wSem.salvajes || 0, entrenadores: wSem.entrenadores || 0, especies: (wSem.especies || []).length, minutos: wSem.minutos || 0, dias: (wSem.dias || []).length },
      puestos: {
        semana: puesto(rk.semana), mes: puesto(rk.mes), total: puesto(rk),
        mejor: h.mejorPuesto && h.mejorPuesto.n ? { n: h.mejorPuesto.n, sem: h.mejorPuesto.sem } : null,
        podios: h.podios || 0, primeros: h.primeros || 0,
      },
      // lo comprado (y los titulos ganados): ids; total = articulos que se venden
      armario: { items, total: EN_VENTA.length },
    };
    if (mio) {
      resp.privado = { saldo: c.saldo || 0, ganado: c.ganado || 0 };
      resp.logros = estadoLogros(h, valores(h, w, p, c, m, now));
      resp.trofeos = (h.trofeos || []).map((x) => ({ id: x.id, fecha: x.fecha }));
      resp.camino = caminoWeb(c);
    }
    enviar(ws, resp);
  }

  /** Lecturas de la app nueva por el mismo WebSocket: inicio, album (catalogo entero + lo mio), logros y marcar novedades vistas. */
  async lectura(ws, yo, msg) {
    const now = Date.now();
    if (!this.frenar(ws, yo, 'rmon', MONEDAS_RAFAGA_MS, MONEDAS_RAFAGA_MAX, now)) return;
    const k = yo.nick.toLowerCase();
    const sem = semanaMadrid(now), dia = diaMadrid(now);
    if (msg.t === 'visto') {
      const ids = Array.isArray(msg.ids) ? msg.ids.filter((x) => typeof x === 'string').slice(0, 40) : [];
      const c = await this.ctx.storage.get('c:' + k);
      let n = 0;
      for (const x of (c && c.buzon) || []) if (!x.visto && ids.includes(x.id)) { x.visto = true; n++; }
      if (n) await this.ctx.storage.put('c:' + k, c);
      return enviar(ws, { t: 'visto', ids: ids.filter((id) => ((c && c.buzon) || []).some((x) => x.id === id)) });
    }
    if (msg.t === 'inicio') await this.cerrarPeriodos(now);
    const wCrudo = (await this.ctx.storage.get('w:' + k)) || null;
    const est = await this.alDia(k, now, { w: wCrudo, nick: yo.nick, abierta: msg.t === 'inicio' });
    if (!est) return; // ya no es miembro
    const { c, h, p, m } = est;
    const vals = valores(h, wCrudo, p, c, m, now);
    const tienda = tiendaDe(dia, sem);
    if (msg.t === 'logros') {
      return enviar(ws, {
        t: 'logros', catalogo: catalogoLogros(), estado: estadoLogros(h, vals), escalones: TOTAL_ESCALONES,
        trofeos: (h.trofeos || []).map((x) => ({ id: x.id, fecha: x.fecha })), catalogoTrofeos: TROFEOS,
      });
    }
    if (msg.t === 'album') {
      const hoy = new Set([...tienda.diaria, ...tienda.semanal].map((a) => a.id));
      return enviar(ws, {
        t: 'album',
        // sin 'valor' (CSS o emoji): la app nueva pinta cada articulo por su id
        catalogo: CATALOGO.map((a) => ({
          id: a.id, tipo: a.tipo, nombre: a.nombre, rareza: a.rareza, precio: a.precio, venta: a.venta, origen: a.origen || 'tienda',
          hoy: hoy.has(a.id) || !!a.siempre, vuelveEn: vuelveEn(a.id, dia, sem),
        })),
        items: c.items.filter((id) => articulo(id)), equip: c.equip, saldo: c.saldo || 0, total: EN_VENTA.length,
        finDia: finDiaMadrid(now), finSem: finSemanaMadrid(now),
        // los logros van aqui, en la coleccion propia: son la forma de ganar titulos
        logros: { catalogo: catalogoLogros(), estado: estadoLogros(h, vals), escalones: TOTAL_ESCALONES },
      });
    }
    // inicio: todo lo de la portada en una sola respuesta
    const w = wCrudo && wCrudo.sem === sem ? wCrudo : semanaVacia(sem);
    const rk = await this.datosRanking(now);
    const puesto = (tabla, conSiguiente) => {
      const i = tabla.ranking.findIndex((f) => f.nick.toLowerCase() === k);
      const o = { n: i + 1, de: tabla.jugadores, puntos: i < 0 ? 0 : tabla.ranking[i].puntos };
      if (conSiguiente) {
        const sig = i < 0 ? tabla.ranking[tabla.ranking.length - 1] : tabla.ranking[i - 1];
        o.siguiente = sig ? sig.nick : null;
        o.alSiguiente = sig ? Math.max(0, sig.puntos - o.puntos) : 0;
      }
      return o;
    };
    const online = (await this.ctx.storage.get('online')) || {};
    const equip = {};
    for (const t of TIPOS) equip[t] = c.equip[t] && articulo(c.equip[t]) ? c.equip[t] : null;
    enviar(ws, {
      t: 'inicio', yo: { nick: yo.nick, equip }, saldo: c.saldo || 0, ahora: now,
      misiones: estadoMisiones(misionesDe(sem), w, c),
      todas: { premio: PREMIO_TODAS, cobrada: c.recl.ids.includes('todas') },
      finSem: finSemanaMadrid(now), finDia: finDiaMadrid(now),
      novedades: (c.buzon || []).filter((x) => !x.visto),
      puesto: { semana: puesto(rk.semana, true), mes: puesto(rk.mes) },
      online: Object.values(online).filter((x) => now - x.seen <= TTL_MS).map((x) => x.name).sort((a, b) => a.localeCompare(b)),
      tienda: { diaria: tienda.diaria.map((a) => a.id), semanal: tienda.semanal.map((a) => a.id) },
      logroCerca: logroCerca(h, vals),
      camino: caminoWeb(c), // null cuando ya esta completo
    });
  }

  /** Trofeo o monedas que da un administrador a un miembro. Queda apuntado quien lo dio y genera novedad. */
  async premiar(nick, que, por) {
    const now = Date.now();
    const k = nick.toLowerCase();
    const m = await this.ctx.storage.get('m:' + k);
    if (!m) return nick + ' no es miembro del clan.';
    const w = (await this.ctx.storage.get('w:' + k)) || null;
    const c = (await this.ctx.storage.get('c:' + k)) || { nick: m.nick || nick, saldo: 0, ganado: 0, items: [], equip: {} };
    const escribir = {};
    let nueva, texto;
    if (que.trofeo) {
      const t = trofeo(que.trofeo);
      if (!t) return 'Trofeo desconocido. Hay: ' + TROFEOS.map((x) => x.id).join(', ');
      const h = await this.registroDe(k, w, now);
      if (!Array.isArray(h.trofeos)) h.trofeos = [];
      if (h.trofeos.some((x) => x.id === t.id)) return (m.nick || nick) + ' ya tiene el trofeo ' + t.nombre + '.';
      if (h.trofeos.length >= TOPE_TROFEOS) return (m.nick || nick) + ' ya tiene demasiados trofeos.';
      h.trofeos.push({ id: t.id, fecha: new Date(now).toISOString(), por });
      escribir['h:' + k] = h;
      nueva = anotarNovedad(c, crypto.randomUUID().slice(0, 8), now, { tipo: 'trofeo', ref: t.id, monedas: 0, texto: 'Trofeo: ' + t.nombre });
      texto = 'Trofeo ' + t.nombre + ' para ' + (m.nick || nick) + '.';
    } else {
      c.saldo = (c.saldo || 0) + que.monedas; c.ganado = (c.ganado || 0) + que.monedas;
      c.regalos = [...(c.regalos || []), { ts: now, monedas: que.monedas, motivo: que.motivo, por }].slice(-20);
      nueva = anotarNovedad(c, crypto.randomUUID().slice(0, 8), now, { tipo: 'premio', ref: 'admin', monedas: que.monedas, texto: 'Premio del clan: ' + que.motivo });
      texto = '+' + que.monedas + ' LoboCoins para ' + (m.nick || nick) + ' (' + que.motivo + ').';
    }
    escribir['c:' + k] = c;
    await this.ctx.storage.put(escribir);
    this.avisarNovedad(k, c, [nueva]);
    return texto;
  }

  /** Guarda el mensaje y lo reparte. Al bot de Discord no le vuelve lo que vino de Discord. */
  async difundir(msg) {
    // 3-dic-2026: primero se reparte y luego se guarda, sin que la salida espere a la escritura (allowUnconfirmed):
    // antes cada mensaje esperaba a reescribir chat:hist y el registro del dia antes de llegar a nadie
    const txt = JSON.stringify({ t: 'msg', ...msg }); // se serializa una vez, no una por conexion
    for (const s of this.ctx.getWebSockets()) {
      const a = s.deserializeAttachment() || {};
      if (a.estado === 'dentro' || (a.estado === 'puente' && !msg.origen)) enviarTexto(s, txt);
    }
    const hist = (await this.ctx.storage.get('chat:hist')) || [];
    await this.ctx.storage.put('chat:hist', [...hist, msg].slice(-CHAT_HISTORIAL), { allowUnconfirmed: true });
    await this.registrarChat(msg);
  }

  /** !aceptar Nick, !quitar Nick, !pendientes, !miembros (solo CHAT_ADMINS; la respuesta solo la ve el admin). */
  async ordenAdmin(ws, texto, quien) {
    enviar(ws, { t: 'sistema', texto: await this.orden(texto, 'chat:' + (quien || '')) });
  }

  /**
   * Ordenes del admin, desde la pestana Clan (!aceptar Nick) o desde Telegram (/aceptar Nick).
   * Devuelve la respuesta en texto.
   */
  async orden(texto, por = 'telegram') {
    const [primera, arg, arg2, ...resto] = texto.trim().replace(/^[!/]/, '').split(/\s+/);
    const orden = (primera || '').toLowerCase().replace(/@.*$/, ''); // "/aceptar@bot" en grupos
    const nick = arg && NOMBRE_OK.test(arg) ? arg : null;
    switch (orden) {
      case 'aceptar':
        if (!nick) return 'Uso: aceptar Nick';
        if (!(await this.ctx.storage.get('u:' + nick.toLowerCase() + ':pokechat'))) return nick + ' no tiene el PokeChat dado de alta.';
        await this.cambiarMiembro(nick, true);
        return nick + ' ya puede leer y escribir en el chat del clan.';
      case 'quitar':
      case 'rechazar':
        if (!nick) return 'Uso: quitar Nick';
        await this.cambiarMiembro(nick, false);
        return nick + ' no está en el chat del clan.';
      case 'pendientes':
      case 'miembros': {
        const l = await this.listaMiembros();
        const lista = orden === 'pendientes' ? l.pendientes : l.miembros;
        return (orden === 'pendientes' ? 'Pendientes: ' : 'Miembros: ') + (lista.length ? lista.join(', ') : 'ninguno');
      }
      case 'conectados': {
        const online = (await this.ctx.storage.get('online')) || {};
        const now = Date.now();
        const l = Object.values(online).filter((v) => now - v.seen <= TTL_MS).map((v) => v.name).sort((a, b) => a.localeCompare(b));
        return 'Conectados (' + l.length + '): ' + (l.length ? l.join(', ') : 'nadie');
      }
      case 'trofeo':
        if (!nick || !arg2) return 'Uso: trofeo Nick id. Hay: ' + TROFEOS.map((x) => x.id).join(', ');
        return this.premiar(nick, { trofeo: arg2.toLowerCase().slice(0, 24) }, por);
      case 'monedas': {
        const n = /^\d{1,5}$/.test(arg2 || '') ? Number(arg2) : 0;
        const motivo = limpiarTextoChat(resto.join(' ')).slice(0, 80);
        if (!nick || n < 1 || n > TOPE_REGALO || !motivo) return 'Uso: monedas Nick cantidad motivo (de 1 a ' + TOPE_REGALO + ')';
        return this.premiar(nick, { monedas: n, motivo }, por);
      }
      default:
        return AYUDA_ORDENES;
    }
  }

  /** Lo que llega del bot de Telegram: solo se hace caso al chat de TG_CHAT. */
  async telegram(upd) {
    const chat = String(this.env.TG_CHAT || '');
    const q = upd && upd.callback_query;
    if (q) { // botones: Aceptar / Rechazar del aviso y de las listas, Quitar de los miembros
      if (!q.message || String(q.message.chat.id) !== chat) return;
      const [accion, nick, firmaQ] = String(q.data || '').split(':');
      const r = accion === 'firma' && NOMBRE_OK.test(nick || '') && FIRMA_OK.test(firmaQ || '')
        ? await this.permitirFirma(nick, firmaQ)
        : (accion === 'aceptar' || accion === 'quitar') && NOMBRE_OK.test(nick || '')
          ? await this.orden(accion + ' ' + nick) : 'No entendido';
      await llamarTelegram(this.env, 'answerCallbackQuery', { callback_query_id: q.id, text: r.slice(0, 190) });
      const antes = q.message.text || '';
      const lista = antes.startsWith('Pendientes') ? 'pendientes' : antes.startsWith('Miembros') ? 'miembros' : null;
      // una lista se repinta al dia con sus botones; el aviso suelto se queda con el resultado
      const nuevo = lista ? await this.vistaLista(lista) : { text: antes + '\n\n→ ' + r };
      await llamarTelegram(this.env, 'editMessageText', { chat_id: q.message.chat.id, message_id: q.message.message_id, ...nuevo });
      return;
    }
    const m = upd && upd.message;
    if (!m || !m.chat || String(m.chat.id) !== chat || typeof m.text !== 'string') return;
    const clave = m.text.trim().replace(/^[!/]/, '').split(/\s+/)[0].toLowerCase().replace(/@.*$/, '');
    const resp = clave === 'pendientes' || clave === 'miembros'
      ? await this.vistaLista(clave)
      : { text: await this.orden(m.text), reply_markup: TECLADO_TG };
    await llamarTelegram(this.env, 'sendMessage', { chat_id: m.chat.id, ...resp });
  }

  /** Pendientes con Aceptar/Rechazar por nick, o miembros con Quitar. */
  async vistaLista(cual) {
    const l = await this.listaMiembros();
    if (cual === 'pendientes') {
      if (!l.pendientes.length) return { text: 'Pendientes: ninguno' };
      return {
        text: 'Pendientes (' + l.pendientes.length + '):',
        reply_markup: { inline_keyboard: l.pendientes.slice(0, 40).map((n) => [
          { text: 'Aceptar ' + n, callback_data: 'aceptar:' + n },
          { text: 'Rechazar', callback_data: 'quitar:' + n },
        ]) },
      };
    }
    if (!l.miembros.length) return { text: 'Miembros: ninguno' };
    return {
      text: 'Miembros (' + l.miembros.length + '): ' + l.miembros.join(', '),
      reply_markup: { inline_keyboard: l.miembros.slice(0, 60).map((n) => [{ text: 'Quitar ' + n, callback_data: 'quitar:' + n }]) },
    };
  }

  async cambiarMiembro(nombre, ok) {
    const k = nombre.toLowerCase();
    const u = await this.ctx.storage.get('u:' + k + ':pokechat');
    const nick = u ? u.nick : nombre;
    await this.ctx.storage.delete('q:' + k);
    if (!ok) {
      await this.ctx.storage.delete('m:' + k);
      await this.ctx.storage.put('r:' + k, { nick, fecha: new Date().toISOString() });
      await this.echarDelChat(k, 'fuera del chat del clan');
      return;
    }
    await this.ctx.storage.delete('r:' + k);
    await this.ctx.storage.put('m:' + k, { nick, fecha: new Date().toISOString() });
    for (const s of this.ctx.getWebSockets()) { // si estaba esperando, entra ya sin reconectar
      const a = s.deserializeAttachment() || {};
      if (a.estado === 'pendiente' && a.nick && a.nick.toLowerCase() === k) await this.entrar(s, a.nick);
    }
  }

  async listaMiembros() {
    const nicks = async (p) => [...(await this.ctx.storage.list({ prefix: p })).values()].map((v) => v.nick).sort((a, b) => a.localeCompare(b));
    return { miembros: await nicks('m:'), pendientes: await nicks('q:') };
  }

  async echarDelChat(k, motivo) {
    let web = null;
    for (const s of this.ctx.getWebSockets()) {
      const a = s.deserializeAttachment() || {};
      if (a.nick && a.nick.toLowerCase() === k) {
        if (a.estado === 'dentro' && a.cliente === 'web') web = a.nick;
        this.echar(s, motivo);
      }
    }
    // echar() deja el adjunto sin nick y webSocketClose ya no avisa: el resto de la web le seguia viendo «en la app»
    if (web) await this.avisarPres(web);
  }

  echar(ws, motivo) {
    enviar(ws, { t: 'fuera', motivo });
    ws.serializeAttachment({ estado: 'fuera' });
    try { ws.close(4003, motivo.slice(0, 60)); } catch { /* ya cerrado */ }
  }

  /**
   * Corta el spam de Telegram: como mucho MAX_AVISOS_HORA avisos por hora y tipo. Cada tipo
   * (altas, solicitudes del chat, trampas, firmas) lleva su cupo: llenar uno no tapa los otros.
   */
  async avisoPermitido(now, clave = 'avisos') {
    const previos = ((await this.ctx.storage.get(clave)) || []).filter((t) => now - t < 3600000);
    if (previos.length >= MAX_AVISOS_HORA) {
      return false;
    }
    previos.push(now);
    await this.ctx.storage.put(clave, previos);
    return true;
  }

  /**
   * Liga la firma al nick si aun no tiene (la primera que llega se lo queda) y dice si vale.
   * {ok, nueva}: ok false si el nick ya tiene otra; nueva true si se acaba de ligar.
   * Si choca con la guardada, avisa a Telegram una vez al dia por nick.
   */
  async ligarFirma(k, nick, firmaCruda, donde, now) {
    const firma = typeof firmaCruda === 'string' ? firmaCruda.toLowerCase() : '';
    if (!FIRMA_OK.test(firma)) return { ok: false, nueva: false };
    const suyas = await this.firmasDe(k);
    if (!suyas.length) {
      await this.ctx.storage.put('s:' + k, firma);
      return { ok: true, nueva: true, suyas: [firma] };
    }
    if (suyas.includes(firma)) return { ok: true, nueva: false, suyas };
    // un aviso por firma distinta y dia, como mucho 3 por nick: el segundo PC de alguien avisa
    // aunque antes hubiera otro choque, y un script con mil firmas no inunda Telegram
    const dia = new Date(now).toISOString().slice(0, 10);
    const choques = (await this.ctx.storage.get('choques')) || {};
    const c = choques[k] && choques[k].d === dia ? choques[k] : { d: dia, f: [] };
    if (!c.f.includes(firma) && c.f.length < 3) {
      for (const x of Object.keys(choques)) if (!choques[x] || choques[x].d !== dia) delete choques[x];
      c.f.push(firma);
      choques[k] = c;
      await this.ctx.storage.put('choques', choques);
      if (await this.avisoPermitido(now, 'avisos-firma')) {
        this.ctx.waitUntil(llamarTelegram(this.env, 'sendMessage', {
          chat_id: this.env.TG_CHAT,
          text: 'Firma distinta para ' + nick + ' (' + donde + '): otra instalación usa su nick. Si es él desde otro PC, '
            + 'pulsa Permitir; si reinstaló, desbloquéalo para soltar la firma; si no, alguien intenta hacerse pasar por él.',
          reply_markup: { inline_keyboard: [[{ text: 'Permitir este PC', callback_data: 'firma:' + nick + ':' + firma }]] },
        }));
      }
    }
    return { ok: false, nueva: false, suyas };
  }

  /** Firmas del nick: la primera y las de otros PC que el admin permitio. */
  async firmasDe(k) {
    const s = await this.ctx.storage.get('s:' + k);
    return !s ? [] : Array.isArray(s) ? s : [s];
  }

  /** Boton Permitir del aviso de firma: el mismo jugador desde otro PC (como mucho FIRMAS_MAX). */
  async permitirFirma(nick, firma) {
    const k = nick.toLowerCase();
    const suyas = await this.firmasDe(k);
    if (!suyas.length) return nick + ' no tiene firma: entrará solo.';
    if (suyas.includes(firma)) return 'Ese PC ya estaba permitido.';
    if (suyas.length >= FIRMAS_MAX) return nick + ' ya tiene ' + FIRMAS_MAX + ' PC: desbloquéalo para empezar de cero.';
    await this.ctx.storage.put('s:' + k, [...suyas, firma]);
    return 'Permitido otro PC para ' + nick + ' (' + (suyas.length + 1) + ').';
  }

  /** Nicks nuevos por IP (o /64 de IPv6): MAX_ALTAS_IP_DIA cada 24 h. h = huellaIp(request); sin IP (pruebas) no limita. */
  async altaPorIpPermitida(h, now, clave = 'altasip') {
    if (!h) return true;
    const mapa = (await this.ctx.storage.get(clave)) || {};
    for (const x of Object.keys(mapa)) {
      mapa[x] = mapa[x].filter((t) => now - t < 86400000);
      if (!mapa[x].length) delete mapa[x];
    }
    const mias = mapa[h] || [];
    if (mias.length >= MAX_ALTAS_IP_DIA) return false;
    mapa[h] = [...mias, now];
    await this.ctx.storage.put(clave, mapa);
    return true;
  }
}

// Aviso a Telegram cuando aparece un nick nuevo. El token y el chat son secrets del
// worker (TG_TOKEN / TG_CHAT): si faltan, no avisa y el registro sigue funcionando.
async function avisarTelegram(env, nick, mod, ver, nota) {
  if (!env || !env.TG_TOKEN || !env.TG_CHAT) return;
  const nombre = mod === 'pokegear' ? 'Pokegear' : (mod === 'pokechat' ? 'PokeChat' : mod || 'mod');
  const texto = nota
    ? nick + ' usa ' + nombre + (ver ? ' ' + ver : '') + ' y está ' + nota
    : 'Nuevo usuario de ' + nombre + (ver ? ' ' + ver : '') + ': ' + nick;
  try {
    await fetch('https://api.telegram.org/bot' + env.TG_TOKEN + '/sendMessage', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ chat_id: env.TG_CHAT, text: texto, disable_notification: false }),
    });
  } catch { /* si Telegram falla, el alta ya quedo guardada */ }
}

const AYUDA_ORDENES = 'Órdenes (con / en Telegram o ! en la pestaña Clan):\n'
  + 'aceptar Nick, quitar Nick, pendientes, miembros, conectados, trofeo Nick id, monedas Nick cantidad motivo';

// Botones fijos bajo la caja de escribir del bot: mandan la orden sin teclearla.
const TECLADO_TG = {
  keyboard: [[{ text: 'Pendientes' }, { text: 'Miembros' }, { text: 'Conectados' }]],
  resize_keyboard: true,
  is_persistent: true,
};

// Llamada a la API del bot de control (TG_TOKEN). Sin token o si falla, devuelve null.
async function llamarTelegram(env, metodo, datos) {
  if (!env || !env.TG_TOKEN) return null;
  try {
    const r = await fetch('https://api.telegram.org/bot' + env.TG_TOKEN + '/' + metodo, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify(datos),
    });
    return await r.json();
  } catch {
    return null;
  }
}

// Lee el cuerpo con tope: devuelve el texto o null si pasa de 'max' bytes.
async function leerCuerpo(request, max) {
  const largo = Number(request.headers.get('content-length') || 0);
  if (largo > max) return null;
  if (!request.body) return '';
  const lector = request.body.getReader();
  const trozos = [];
  let total = 0;
  for (;;) {
    const { done, value } = await lector.read();
    if (done) break;
    total += value.byteLength;
    if (total > max) { try { await lector.cancel(); } catch { /* */ } return null; }
    trozos.push(value);
  }
  const todo = new Uint8Array(total);
  let i = 0;
  for (const t of trozos) { todo.set(t, i); i += t.byteLength; }
  return new TextDecoder().decode(todo);
}

// IP del cliente (Cloudflare la pone en cf-connecting-ip); de IPv6 solo el /64, que es lo que
// tiene una casa entera. '' si no viene.
function ipDe(request) {
  const ip = (request.headers.get('cf-connecting-ip') || '').trim().toLowerCase();
  if (!ip.includes(':')) return ip;
  const [izq, der] = ip.split('::');
  const a = izq ? izq.split(':') : [];
  const b = der ? der.split(':') : [];
  const grupos = der === undefined ? a : [...a, ...Array(Math.max(0, 8 - a.length - b.length)).fill('0'), ...b];
  return grupos.slice(0, 4).map((g) => g.replace(/^0+(?=.)/, '')).join(':') + '::/64';
}

// Huella de la IP para los topes (no se guarda la IP tal cual). '' si no hay IP.
async function huellaIp(request) {
  const ip = ipDe(request);
  if (!ip) return '';
  const d = await crypto.subtle.digest('SHA-256', new TextEncoder().encode('lobos-clan|' + ip));
  return [...new Uint8Array(d)].slice(0, 8).map((b) => b.toString(16).padStart(2, '0')).join('');
}

/** Lo mismo que enviar() con el JSON ya hecho (difusiones: se serializa una vez para todas las conexiones). */
function enviarTexto(ws, txt) {
  try { ws.send(txt); } catch { /* conexion cerrada */ }
}

function enviar(ws, obj) {
  try { ws.send(JSON.stringify(obj)); } catch { /* conexion cerrada */ }
}

// Quien da ordenes en el chat (!aceptar...): var CHAT_ADMINS del wrangler.toml, nicks separados por comas.
function esAdminChat(env, nick) {
  const l = String((env && env.CHAT_ADMINS) || '').toLowerCase().split(',').map((s) => s.trim()).filter(Boolean);
  return !!nick && l.includes(nick.toLowerCase());
}

// Por partes y no con 'en-CA': ese formato ya cambio en alguna version de ICU (2/17/2023) y
// entonces semana y mes daban Invalid Date y /kill y /ranking un 500.
const FMT_DIA = new Intl.DateTimeFormat('en-US', { timeZone: 'Europe/Madrid', year: 'numeric', month: '2-digit', day: '2-digit' });

function diaMadrid(ms) {
  const p = {};
  for (const x of FMT_DIA.formatToParts(new Date(ms))) p[x.type] = x.value;
  return p.year + '-' + p.month + '-' + p.day; // AAAA-MM-DD
}

/** Lunes de la semana (hora de Madrid) como AAAA-MM-DD. */
function semanaMadrid(ms) {
  const d = new Date(diaMadrid(ms) + 'T12:00:00Z');
  d.setUTCDate(d.getUTCDate() - ((d.getUTCDay() + 6) % 7));
  return d.toISOString().slice(0, 10);
}

/** Diferencia de Madrid con UTC en ms (redondeada al minuto). */
function desfaseMadrid(ms) {
  const local = Date.parse(new Date(ms).toLocaleString('sv-SE', { timeZone: 'Europe/Madrid' }).replace(' ', 'T') + 'Z');
  return Math.round((local - ms) / 60000) * 60000;
}

/**
 * Las 00:00 de Madrid de un dia (local = esa medianoche escrita como si fuera UTC). El desfase se mira en ese momento
 * y no en el de ahora: la semana del cambio de hora el reloj de las misiones acababa una hora antes (o despues).
 */
function medianocheMadrid(local, ms) {
  return local - desfaseMadrid(local - desfaseMadrid(ms));
}

/** Próximas 00:00 de Madrid (cambia la tienda diaria). */
function finDiaMadrid(ms) {
  const d = new Date(diaMadrid(ms) + 'T00:00:00Z');
  d.setUTCDate(d.getUTCDate() + 1);
  return medianocheMadrid(d.getTime(), ms);
}

/** Próximo lunes 00:00 de Madrid (cambian las misiones y los destacados). */
function finSemanaMadrid(ms) {
  const d = new Date(semanaMadrid(ms) + 'T00:00:00Z');
  d.setUTCDate(d.getUTCDate() + 7);
  return medianocheMadrid(d.getTime(), ms);
}

/** Misiones de la semana con su progreso. 'reclamada' es el nombre de la app de antes; 'cobrada', el nuevo: valen lo mismo. */
function estadoMisiones(lista, w, c) {
  return lista.map((x) => {
    const cobrada = c.recl.ids.includes(x.id);
    return { id: x.id, campo: x.campo, icono: x.icono, texto: x.texto, objetivo: x.objetivo, premio: x.premio,
      progreso: Math.min(progreso(w, x.campo), x.objetivo), reclamada: cobrada, cobrada };
  });
}

/** Lo que el clan ve de otro en el chat (el fondo es solo suyo). */
function decoDe(equip) {
  const d = {};
  for (const tipo of ['marco', 'icono', 'titulo', 'color']) {
    const a = equip && equip[tipo] ? articulo(equip[tipo]) : null;
    if (a) { d[tipo] = a.valor; (d.ids || (d.ids = {}))[tipo] = a.id; } // valor: mods viejos; ids: la web (3-dic-2026)
  }
  return d;
}

function mesMadrid(ms) {
  return diaMadrid(ms).slice(0, 7);
}

/**
 * Fila de un jugador en el ranking de un periodo (campo 'sem' o 'mes'), o null si no puntuo en el.
 * Puntos de antes de llevar semana/mes: cuentan donde cayo su ultimo salvaje.
 */
function filaPeriodo(p, campo, id, delMs) {
  const v = p[campo] || (p.ultima && delMs(Date.parse(p.ultima)) === id ? { id, puntos: p.puntos, kills: p.kills } : null);
  if (!v || v.id !== id) return null;
  const f = { nick: p.nick, puntos: v.puntos, kills: v.kills };
  if (Number.isFinite(v.entrenadores)) f.entrenadores = v.entrenadores;
  const esp = especieRanking(p.especie || p.ultimoPokemon);
  if (esp) f.especie = esp;
  return f;
}

/** true si la version "5.17.0" es igual o posterior a [5, 17]. Sin version o ilegible: false. */
function versionDesde(ver, minima) {
  const a = String(ver || '').split('.').map((x) => parseInt(x, 10));
  if (!ver || a.some((x) => !Number.isFinite(x))) return false;
  for (let i = 0; i < minima.length; i++) {
    const x = a[i] || 0;
    if (x !== minima[i]) return x > minima[i];
  }
  return true;
}

function horaMadrid(ms) {
  return new Date(ms).toLocaleString('es-ES', { timeZone: 'Europe/Madrid', dateStyle: 'short', timeStyle: 'short' });
}

function duracion(ms) {
  const min = Math.round(ms / 60000);
  if (min < 1) return 'menos de 1 min';
  if (min < 60) return min + ' min';
  return Math.floor(min / 60) + ' h ' + String(min % 60).padStart(2, '0') + ' min';
}

/**
 * Lista de pestañas que manda el admin (POST /menu): las mismas reglas que valida el mod (puente/Menu.java), para
 * que nunca se guarde una lista que el mod rechazaria. Devuelve {lista} limpia (solo los campos conocidos) o {error}.
 */
function validarMenu(p) {
  if (!Array.isArray(p) || p.length > 22) return { error: 'pestanas: lista de 22 como mucho' };
  const ids = new Set();
  const lista = [];
  let arriba = 0, abajo = 0;
  for (let i = 0; i < p.length; i++) {
    const e = p[i], donde = 'pestanas[' + i + ']';
    if (!e || typeof e !== 'object' || Array.isArray(e)) return { error: donde };
    if (typeof e.id !== 'string' || !MENU_ID.test(e.id)) return { error: donde + '.id' };
    if (ids.has(e.id)) return { error: donde + '.id repetido' };
    ids.add(e.id);
    const nombre = typeof e.nombre === 'string' ? e.nombre.replace(/[\u0000-\u001f\u007f§\u200e\u200f\u202a-\u202e\u2066-\u2069]/g, '').trim() : '';
    if (!nombre || nombre.length > 24) return { error: donde + '.nombre' };
    if (typeof e.icono !== 'string' || !MENU_ICONO.test(e.icono)) return { error: donde + '.icono' };
    if (e.respaldo !== undefined && (typeof e.respaldo !== 'string' || !MENU_ICONO.test(e.respaldo))) return { error: donde + '.respaldo' };
    if (e.ruta !== undefined && (typeof e.ruta !== 'string' || !MENU_RUTA.test(e.ruta))) return { error: donde + '.ruta' };
    if (e.accion !== undefined && (typeof e.accion !== 'string' || !MENU_ACCION.test(e.accion))) return { error: donde + '.accion' };
    if (e.ruta === undefined && e.accion === undefined) return { error: donde + ': ruta o accion' };
    const grupo = e.grupo === undefined ? 'arriba' : e.grupo;
    if (grupo !== 'arriba' && grupo !== 'abajo') return { error: donde + '.grupo' };
    if (grupo === 'arriba') arriba++; else abajo++;
    const orden = e.orden === undefined ? i : e.orden;
    if (!Number.isInteger(orden) || orden < -1000 || orden > 1000) return { error: donde + '.orden' };
    const limpia = { id: e.id, nombre, icono: e.icono, orden, grupo };
    if (e.respaldo !== undefined) limpia.respaldo = e.respaldo;
    if (e.ruta !== undefined) limpia.ruta = e.ruta;
    if (e.accion !== undefined) limpia.accion = e.accion;
    lista.push(limpia);
  }
  if (arriba > 12 || abajo > 10) return { error: 'pestanas: 12 arriba y 10 abajo como mucho' };
  return { lista };
}

// Admin: ADMIN_TOKEN o RESET_TOKEN, solo por cabecera (en la URL acabaria en los logs).
function esAdmin(request, url, env) {
  const cab = request.headers.get('authorization') || '';
  const token = cab.toLowerCase().startsWith('bearer ') ? cab.slice(7).trim() : '';
  return !!token && ((env.ADMIN_TOKEN && igual(token, env.ADMIN_TOKEN)) || (env.RESET_TOKEN && igual(token, env.RESET_TOKEN)));
}

// El bot de Discord: su propio token, que solo sirve para el puente del chat.
// 3-dic-2026: el puente con Discord está RETIRADO. Sin el secreto PUENTE_TOKEN configurado (se ha quitado en
// producción) esta función da siempre false y /puente y /puente-ws contestan 403.
function esPuente(request, env) {
  const cab = request.headers.get('authorization') || '';
  const token = cab.toLowerCase().startsWith('bearer ') ? cab.slice(7).trim() : '';
  return !!token && !!env.PUENTE_TOKEN && igual(token, env.PUENTE_TOKEN);
}

function limpiarTextoChat(t) {
  return typeof t === 'string' ? t.replace(/[\u0000-\u001f\u007f§]/g, '').trim().slice(0, CHAT_MAX_TEXTO) : '';
}

// Comparacion de secretos en tiempo constante: con === se podria ir adivinando midiendo tiempos.
function igual(a, b) {
  a = String(a); b = String(b);
  let d = a.length ^ b.length;
  for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i % (b.length || 1));
  return d === 0;
}

/** true si lo guardado en 'pv:<nick>' es una politica aceptada (version >= 1). */
function aceptada(pv) {
  return !!pv && Number.isInteger(pv.version) && pv.version >= 1;
}

/** 'idsclan' sin los caducados: [[uuid, ms]] de las ultimas DEDUP_MS. Las entradas de antes (solo el uuid) se sellan con ahora. */
function idsVivos(lista, now) {
  return (Array.isArray(lista) ? lista : []).map((x) => (typeof x === 'string' ? [x, now] : x))
    .filter((x) => Array.isArray(x) && typeof x[0] === 'string' && now - x[1] < DEDUP_MS);
}

function listaOnline(online) {
  return Object.values(online).map((v) => v.name).sort((a, b) => a.localeCompare(b));
}

/** Comprueba un permiso "Nick|exp|hmac" (web-token/media-token): devuelve el nick o null. */
async function verificarToken(secreto, token) {
  if (!secreto || typeof token !== 'string') return null;
  const partes = token.split('|');
  if (partes.length !== 3 || !NOMBRE_OK.test(partes[0]) || !(Number(partes[1]) > Date.now() / 1000)) return null;
  const esperada = await hmacHex(secreto, partes[0] + '|' + partes[1]);
  return igual(esperada, partes[2]) ? partes[0] : null;
}

// Sesion v2 (parte 09, 4.1): "v2|<clan>|<Nick>|<ambito>|<exp>|<azar>|<hmac>", HMAC-SHA256 de MEDIA_SECRET sobre todo lo
// anterior al ultimo '|'. Vida en segundos por ambito. media.py firma "chat" y "media" con el mismo formato.
const AMBITOS_V2 = { entrar: 60, avist: 43200, media: 600, chat: 300 };
const CLAN_OK = /^[a-z0-9_-]{1,32}$/;

async function permisoV2(secreto, clan, nick, ambito, ahoraMs, vida) {
  // azar: 12 hex, para que dos billetes del mismo nick en el mismo segundo no sean iguales (son de un solo uso)
  const azar = [...crypto.getRandomValues(new Uint8Array(6))].map((b) => b.toString(16).padStart(2, '0')).join('');
  const datos = 'v2|' + clan + '|' + nick + '|' + ambito + '|' + (Math.floor(ahoraMs / 1000) + vida) + '|' + azar;
  return datos + '|' + await hmacHex(secreto, datos);
}

/** Comprueba un permiso v2 del ambito pedido: devuelve {clan, nick} o null. */
async function verificarPermisoV2(secreto, permiso, ambito) {
  if (!secreto || typeof permiso !== 'string' || permiso.length > 300) return null;
  const p = permiso.split('|');
  if (p.length !== 7 || p[0] !== 'v2' || !CLAN_OK.test(p[1]) || !NOMBRE_OK.test(p[2]) || p[3] !== ambito || !(ambito in AMBITOS_V2)) return null;
  const exp = Number(p[4]);
  if (!Number.isInteger(exp) || exp <= Date.now() / 1000) return null;
  if (!/^[0-9a-f]{12}$/.test(p[5])) return null;
  const esperada = await hmacHex(secreto, p.slice(0, 6).join('|'));
  return igual(esperada, p[6]) ? { clan: p[1], nick: p[2] } : null;
}

/** HMAC-SHA256 en hex (permisos de subida al servidor de medios). */
async function hmacHex(secreto, texto) {
  const clave = await crypto.subtle.importKey('raw', new TextEncoder().encode(secreto), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const firma = await crypto.subtle.sign('HMAC', clave, new TextEncoder().encode(texto));
  return [...new Uint8Array(firma)].map((b) => b.toString(16).padStart(2, '0')).join('');
}

function json(obj, status = 200, cacheSegs = 0) {
  const headers = { 'content-type': 'application/json; charset=utf-8' };
  if (cacheSegs > 0) headers['cache-control'] = 'public, max-age=' + cacheSegs;
  return new Response(JSON.stringify(obj), { status, headers });
}

// Devuelve la guia de gimnasios para el mod. Orden de preferencia:
//   1) KV 'data' (lo que dejo el ultimo refresco del cron desde el repo)
//   2) si el KV esta vacio, intenta bajar el repo al vuelo una vez
//   3) datos de defecto (borrador) para que nunca quede en blanco
async function datosGimnasios(env) {
  try {
    if (env.GIM_KV) {
      const d = await env.GIM_KV.get('data', 'json');
      if (d && Array.isArray(d.regiones)) return d;
    }
  } catch { /* sigue a los siguientes pasos */ }
  const fresco = await refrescarGimnasios(env);
  return fresco || GIMNASIOS_DEFECTO;
}

// Baja el repo (env.GIMNASIOS_ORIGEN: raw de GitHub o URL del VPS), valida que
// trae gimnasios[] y lo guarda en KV. Devuelve el objeto, o null si no se pudo.
async function refrescarGimnasios(env) {
  const origen = env.GIMNASIOS_ORIGEN;
  if (!origen) return null;
  try {
    const r = await fetch(origen, { headers: { 'user-agent': 'lobos-clan-worker' } });
    if (!r.ok) return null;
    const datos = await r.json();
    if (!datos || !Array.isArray(datos.regiones)) return null;
    datos.refrescado = new Date().toISOString();
    if (env.GIM_KV) await env.GIM_KV.put('data', JSON.stringify(datos));
    return datos;
  } catch {
    return null;
  }
}

/**
 * Guia de gimnasios (fallback). La fuente real es el KV 'data', sembrado con el
 * repo (regiones con gimnasios y Alto Mando). Este defecto solo se usa si el KV
 * esta vacio; por eso va minimo, con la estructura por regiones.
 */
const GIMNASIOS_DEFECTO = {
  estado: 'borrador',
  actualizado: '2026-09-17',
  nota: 'Sin datos en KV; siembra el repo con actualizar-gimnasios.sh.',
  regiones: [],
};

/** Lo que el ranking usa de un 'p:' (copia: la peticion puede seguir tocando el objeto). */
function filaRanking(p) {
  return {
    nick: p.nick, puntos: p.puntos, kills: p.kills, ultima: p.ultima, victorias: p.victorias || 0,
    especie: especieRanking(p.ultimoPokemon),
    sem: p.sem ? { ...p.sem } : p.sem, mes: p.mes ? { ...p.mes } : p.mes,
  };
}

/** Último salvaje para la columna «Última especie» del ranking: solo letras, cifras, espacio, punto y guion; o null. */
function especieRanking(x) {
  if (typeof x !== 'string') return null;
  const e = x.replace(/[^\p{L}\p{N} .'’_-]/gu, '').trim().slice(0, 24);
  return e.length >= 2 ? e : null;
}

/** Tablas del ranking (total, semana y mes) a partir de las filas ya sin bloqueados. */
function tablasRanking(filas, sem, mes) {
  const tabla = (de) => {
    const ranking = filas.map(de).filter((f) => f && f.puntos > 0)
      .sort((a, b) => b.puntos - a.puntos || a.nick.localeCompare(b.nick));
    return { ranking, jugadores: ranking.length, total: ranking.reduce((t, f) => t + f.puntos, 0) };
  };
  return {
    ...tabla((p) => ({ nick: p.nick, puntos: p.puntos, kills: p.kills, entrenadores: p.victorias || 0, ...(p.especie ? { especie: p.especie } : {}) })),
    semana: tabla((p) => filaPeriodo(p, 'sem', sem, semanaMadrid)),
    mes: tabla((p) => filaPeriodo(p, 'mes', mes, mesMadrid)),
  };
}

// ================= Reglas remotas del chat (mod 6.0.4, docs/rediseno/v3/17-reglas-remotas.md) =================
// GET /reglas?clan=  público y cacheable: {ok, firma, cuerpo} con ETag "r<version>-<16 hex sha256>"; 304 con If-None-Match.
//   Sin documento guardado da el de serie (REGLAS_SERIE, el mismo texto que lleva el jar) sin firma: el mod ya lo tiene.
// POST /reglas?clan= {firma, cuerpo} (admin): firma Ed25519 con REGLAS_PUBLICA (no es secreta), mismas comprobaciones
//   que el mod (forma, límites, lista negra, subconjunto de regex) y las pruebas de cada regla con RegExp; solo una
//   versión MAYOR que la guardada. La clave privada vive solo en el PC de Rosado: aunque se filtre ADMIN_TOKEN, nadie
//   puede meter un comando en la lista blanca de los jugadores.
const REGLAS_MOTOR = 1;
const REGLAS_MAX_BYTES = 65536;
const REGLAS_YO_PRUEBAS = 'Lobo_Prueba';
const REGLAS_NEGRA = new Set(['pay', 'eco', 'economy', 'money', 'trade', 'gts', 'ah', 'auction', 'sell', 'give', 'op', 'deop', 'ban',
  'kick', 'kill', 'release', 'pokerelease', 'pokegive', 'delhome', 'torresalir']);
const REGLAS_NEGRA_DOS = { clan: new Set(['disband', 'leave', 'kick', 'promote', 'demote']), party: new Set(['disband', 'kick']) };
// Comandos que la web no puede pedir (web:true) aunque el documento venga firmado: los que dan permisos sobre una
// proteccion o un clan (p member add/promote...), los de permisos del servidor y los que pisan algo guardado (sethome).
// Los de dinero y los destructivos ya no pueden estar en el documento (REGLAS_NEGRA). Revision de Diosesmon, 3-dic-2026, punto 1.
const REGLAS_SIN_WEB = new Set(['p', 'plot', 'plots', 'protection', 'protect', 'claim', 'claims', 'rg', 'region', 'trust', 'untrust',
  'lp', 'luckperms', 'perm', 'perms', 'permission', 'permissions', 'pex', 'whitelist', 'sethome', 'setwarp']);
const REGLAS_SIN_WEB_DOS = { clan: new Set(['invite', 'accept', 'join', 'ally', 'rival', 'trust', 'untrust', 'setrank', 'rank', 'sethome', 'bank', 'deposit', 'withdraw', 'create']) };
function reglasSinWeb(plantilla) {
  const t = String(plantilla || '').trim().toLowerCase().split(/ +/);
  if (REGLAS_SIN_WEB.has(t[0])) return true;
  const dos = REGLAS_SIN_WEB_DOS[t[0]];
  return !!dos && t.length > 1 && dos.has(t[1]);
}
const REGLAS_RARO = /[\u0000-\u001f\u007f-\u009f\u00a7\u200b-\u200f\u202a-\u202e\u2066-\u2069]/;
const REGLAS_SERVIDORES = new Set(['diosesmon', 'otro', 'local', '*']);
const REGLAS_SONIDOS = new Set(['susurro', 'alianza', 'tp', 'clan', 'puntos']);

async function rutaReglas(state, request, url, body, now) {
  const clan = (url.searchParams.get('clan') || '').trim().toLowerCase();
  if (request.method === 'POST') {
    if (!esAdmin(request, url, state.env)) return json({ ok: false, error: 'no autorizado' }, 403);
    const { firma, cuerpo } = body || {};
    if (typeof firma !== 'string' || typeof cuerpo !== 'string') return json({ ok: false, error: 'formato' }, 400);
    if (new TextEncoder().encode(cuerpo).length > REGLAS_MAX_BYTES) return json({ ok: false, error: 'formato: más de 64 KB' }, 400);
    if (!(await reglasFirmaValida(state.env.REGLAS_PUBLICA, cuerpo, firma))) return json({ ok: false, error: 'firma' }, 400);
    let doc;
    try { doc = JSON.parse(cuerpo); } catch { return json({ ok: false, error: 'formato' }, 400); }
    const mal = validarReglas(doc, clan);
    if (mal) return json({ ok: false, error: mal }, 400);
    const previo = await state.ctx.storage.get('reglas');
    const actual = previo && previo.version ? previo.version : reglasSerie().version;
    if (doc.version <= actual) return json({ ok: false, error: 'version', actual }, 400);
    const etag = await reglasEtag(doc.version, cuerpo);
    await state.ctx.storage.put('reglas', { version: doc.version, firma, cuerpo, etag, fecha: new Date(now).toISOString() });
    return json({ ok: true, version: doc.version, etag });
  }
  if (request.method !== 'GET') return json({ ok: false }, 400);
  const guardado = await state.ctx.storage.get('reglas');
  const cuerpo = guardado ? guardado.cuerpo : REGLAS_SERIE;
  const version = guardado ? guardado.version : reglasSerie().version;
  const etag = guardado && guardado.etag ? guardado.etag : await reglasEtag(version, cuerpo);
  const cab = { etag, 'cache-control': 'public, max-age=300', 'content-type': 'application/json; charset=utf-8' };
  const pide = (request.headers.get('if-none-match') || '').trim();
  if (pide && pide === etag) return new Response(null, { status: 304, headers: cab });
  const res = { ok: true, firma: guardado ? guardado.firma : null, cuerpo };
  if (!guardado) res.serie = true;
  return new Response(JSON.stringify(res), { status: 200, headers: cab });
}

let reglasSerieCache = null;
function reglasSerie() {
  if (!reglasSerieCache) reglasSerieCache = JSON.parse(REGLAS_SERIE);
  return reglasSerieCache;
}

async function reglasEtag(version, cuerpo) {
  const h = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(cuerpo)));
  return '"r' + version + '-' + [...h.slice(0, 8)].map((b) => b.toString(16).padStart(2, '0')).join('') + '"';
}

function reglasB64(s) {
  const bin = atob(String(s).trim());
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

async function reglasFirmaValida(publica, cuerpo, firma) {
  if (!publica) return false;
  try {
    const raw = reglasB64(publica);
    const f = reglasB64(firma);
    if (raw.length !== 32 || f.length !== 64) return false;
    const k = await crypto.subtle.importKey('raw', raw, { name: 'Ed25519' }, false, ['verify']);
    return await crypto.subtle.verify({ name: 'Ed25519' }, k, f, new TextEncoder().encode(cuerpo));
  } catch {
    return false;
  }
}

/** true si el comando (sin barra) toca la lista negra dura (la misma que reglas/Plantilla.java). */
function reglasNegra(comando) {
  let c = String(comando || '').trim().toLowerCase();
  if (c.startsWith('/')) c = c.slice(1);
  if (c.includes('@')) return true;
  const t = c.split(/ +/);
  if (t.some((x) => x.includes(':'))) return true;
  if (!t.length || REGLAS_NEGRA.has(t[0])) return true;
  const dos = REGLAS_NEGRA_DOS[t[0]];
  return !!dos && t.length > 1 && dos.has(t[1]);
}

function reglasPlantilla(p) {
  if (typeof p !== 'string' || !p || p.length > 120 || p.startsWith('/') || p !== p.trim() || p.includes('  ')) return 'plantilla mal formada';
  const t = p.split(' ');
  let huecos = false;
  for (let k = 0; k < t.length; k++) {
    if (/^[a-z0-9_-]{1,24}$/.test(t[k])) {
      if (huecos) return 'literal después de un hueco';
    } else if (/^\{(nick|numero|palabra|texto)\}$/.test(t[k])) {
      if (k === 0) return 'la plantilla tiene que empezar por un literal';
      if (t[k] === '{texto}' && k !== t.length - 1) return '{texto} solo al final';
      huecos = true;
    } else return 'token no admitido';
  }
  return reglasNegra(p.replace(/\{[a-z]+\}/g, 'x')) ? 'lista negra' : null;
}

function reglasClic(c) {
  if (typeof c !== 'string' || !/^[a-z0-9_ ()?{}-]{1,120}$/.test(c)) return 'clic mal formado';
  if (!/^(?:[a-z0-9_ -]|\{(?:nick|numero|palabra)\}|\{texto\}$|\((?:[a-z0-9_ -]|\{(?:nick|numero|palabra)\})+\)\?)+$/.test(c)) return 'clic mal formado';
  if (!/^[a-z0-9_-]{1,24}$/.test(c.split(/[ (]/)[0])) return 'clic no admitido';
  return reglasNegra(c.replace(/[(){}?]/g, ' ').trim()) ? 'lista negra' : null;
}

function reglasRitmo(r) {
  if (r === 'enviar') return true;
  if (!Array.isArray(r) || r.length !== 2) return false;
  const [n, ms] = r;
  return Number.isInteger(n) && Number.isInteger(ms) && n >= 1 && n <= 20 && ms >= 500 && ms <= 3600000 && ms / n >= 500;
}

function reglasTipo(g) {
  if (typeof g !== 'string' || !/^[a-z]+[0-9]?$/.test(g)) return null;
  const t = g.replace(/[0-9]$/, '');
  return ['nick', 'texto', 'numero', 'palabra', 'rango', 'clan'].includes(t) ? t : null;
}

/** Subconjunto de regex (reglas/Subconjunto.java): null si vale; si no, el motivo. Apunta los grupos en grupos. */
function reglasSubconjunto(p, grupos) {
  if (typeof p !== 'string' || !p) return 'patron vacío';
  if (p.length > 400) return 'patron de más de 400';
  const escapado = (pos) => { let n = 0; for (let k = pos - 1; k >= 0 && p[k] === '\\'; k--) n++; return n % 2 === 1; };
  if (p[0] !== '^' || p[p.length - 1] !== '$' || escapado(p.length - 1)) return 'patron sin anclar';
  const ESC = '.()[]{}*+?|^$\\/-dswbDSW', ESC_CLASE = '.()[]{}*+?|^$\\/-dswDSW';
  const pila = [{ sinTope: false }];
  let cuant = false, ultimo = null, i = 1;
  const fin = p.length - 1;
  while (i < fin) {
    const c = p[i];
    if (c === '\\') {
      if (i + 1 >= fin || !ESC.includes(p[i + 1])) return 'escape no admitido';
      cuant = p[i + 1] !== 'b'; ultimo = null; i += 2;
    } else if (c === '[') {
      let j = i + 1;
      if (p[j] === '^') j++;
      if (p[j] === ']') j++;
      let cerrada = false;
      while (j < fin) {
        const d = p[j];
        if (d === '\\') { if (j + 1 >= fin || !ESC_CLASE.includes(p[j + 1])) return 'escape no admitido en una clase'; j += 2; continue; }
        if (d === '[') return 'clase dentro de una clase';
        if (d === '&' && p[j + 1] === '&') return '&& en una clase';
        if (d === ']') { cerrada = true; break; }
        j++;
      }
      if (!cerrada) return 'clase sin cerrar';
      i = j + 1; cuant = true; ultimo = null;
    } else if (c === '(') {
      if (p[i + 1] === '?') {
        if (p[i + 2] === ':') i += 3;
        else if (p[i + 2] === '<' && /[A-Za-z]/.test(p[i + 3] || '')) {
          const m = /^[A-Za-z0-9]+>/.exec(p.slice(i + 3));
          if (!m) return 'nombre de grupo no válido';
          const nombre = m[0].slice(0, -1);
          if (!reglasTipo(nombre)) return 'grupo ' + nombre + ': el nombre tiene que ser un tipo';
          if (grupos.includes(nombre)) return 'grupo repetido';
          grupos.push(nombre);
          i += 3 + m[0].length;
        } else return 'grupo (?… no admitido';
      } else i++;
      pila.push({ sinTope: false }); cuant = false; ultimo = null;
    } else if (c === ')') {
      if (pila.length <= 1) return ') sin abrir';
      const m = pila.pop();
      if (m.sinTope) pila[pila.length - 1].sinTope = true;
      ultimo = m; cuant = true; i++;
    } else if ('*+?{'.includes(c)) {
      if (!cuant) return 'cuantificador suelto';
      let sinTope, repite;
      if (c === '{') {
        const j = p.indexOf('}', i);
        if (j < 0 || j >= fin) return '{ sin cerrar';
        const dentro = p.slice(i + 1, j);
        if (!/^[0-9]{1,3}(,[0-9]{1,3})?$/.test(dentro)) return 'cuantificador no admitido';
        const [a, b] = dentro.split(',').map(Number);
        const n = b === undefined ? a : b;
        if (n > 256 || a > n) return 'cuantificador fuera de límites';
        sinTope = false; repite = n > 1; i = j + 1;
      } else { sinTope = c !== '?'; repite = c !== '?'; i++; }
      if (i < fin && (p[i] === '?' || p[i] === '+')) return 'cuantificador perezoso o posesivo';
      if (ultimo && ultimo.sinTope && repite) return 'cuantificador anidado sobre un grupo sin tope';
      if (sinTope) pila[pila.length - 1].sinTope = true;
      cuant = false; ultimo = null;
    } else if (c === '^' || c === '$') return c + ' en medio del patrón';
    else if (c === '|') { cuant = false; ultimo = null; i++; }
    else { cuant = true; ultimo = null; i++; }
  }
  return pila.length === 1 ? null : 'grupo sin cerrar';
}

function reglasRango(e) {
  const t = String(e).toLowerCase().replace(/á/g, 'a').replace(/é/g, 'e').replace(/í/g, 'i').replace(/ó/g, 'o').replace(/ú/g, 'u').replace(/[ -]/g, '');
  if (/colider|sublider|subjefe/.test(t)) return 'colider';
  if (/lider|leader|jefe|fundador/.test(t)) return 'lider';
  if (/miembro|member|recluta|oficial|novato/.test(t)) return 'miembro';
  return null;
}

/** Tipos de campo (reglas/Tipos.java): valor normalizado o null si no vale. */
function reglasCampo(tipo, v) {
  if (v === undefined || v === null) return '';
  switch (tipo) {
    case 'nick': return /^[A-Za-z0-9_]{2,16}$/.test(v) ? v : null;
    case 'texto': {
      const s = v.replace(/[\u0000-\u001f\u007f-\u009f\u00a7\u2028\u2029\u200b-\u200f\u202a-\u202e\u2066-\u2069]/g, ' ').trim();
      return !s || s.length > 256 || s.startsWith('/') ? null : s;
    }
    case 'numero': return /^[0-9]{1,6}$/.test(v) ? v : null;
    case 'palabra': return /^[A-Za-z0-9 _.'-]{1,30}$/.test(v) && !v.startsWith(' ') && !v.endsWith(' ') ? v : null;
    case 'rango': return reglasRango(v) || '';
    case 'clan': {
      const s = v.trim();
      return !s || reglasRango(s) || s.replace(/ /g, '').toLowerCase() === 'lobosnocturnos' ? '' : s;
    }
    default: return null;
  }
}

function reglasEncaja(re, grupos, linea) {
  const m = re.exec(linea);
  if (!m) return null;
  const campos = {};
  for (const g of grupos) {
    const v = reglasCampo(reglasTipo(g), m.groups ? m.groups[g] : undefined);
    if (v === null) return null;
    campos[g] = v;
  }
  return campos;
}

function reglasCumple(si, campos) {
  for (const [k, v] of Object.entries(si || {})) {
    if (k.startsWith('lista:')) continue; // en las pruebas las condiciones de lista se dan por buenas
    const es = (campos[k] || '').toLowerCase() === REGLAS_YO_PRUEBAS.toLowerCase();
    if ((v === 'yo' && !es) || (v === '!yo' && es)) return false;
  }
  return true;
}

function reglasHuecoMalo(t, campos) {
  if (t === undefined || t === null) return false;
  if (typeof t !== 'string') return true;
  for (const m of t.matchAll(/\{([a-z]+[0-9]?)\}/g)) {
    if (!campos.includes(m[1]) && !['yo', 'cerrado', 'n'].includes(m[1])) return true;
  }
  return /[{}]/.test(t.replace(/\{([a-z]+[0-9]?)\}/g, ''));
}

/** null si el documento vale entero; si no, el motivo. El worker no descarta reglas sueltas: o vale todo o nada. */
function validarReglas(d, clan) {
  const esObj = (o) => o && typeof o === 'object' && !Array.isArray(o);
  if (!esObj(d) || d.formato !== 1) return 'formato';
  if (!Number.isInteger(d.motor) || d.motor < 1 || d.motor > REGLAS_MOTOR) return 'motor';
  if (!Number.isInteger(d.version) || d.version < 1) return 'version';
  if (d.clan !== 'lobosnocturnos' || (clan && clan !== d.clan)) return 'clan';
  if (d.servidores !== undefined && (!Array.isArray(d.servidores) || d.servidores.length > 8 || d.servidores.some((s) => !REGLAS_SERVIDORES.has(s)))) return 'servidores';
  const texto = (s, min, max) => typeof s === 'string' && s.length >= min && s.length <= max && !REGLAS_RARO.test(s);
  const icono = (s) => s === undefined || s === null || /^[a-z0-9_.-]{1,32}:[a-z0-9_./-]{1,64}$/.test(s);
  const sonido = (s) => s === undefined || s === null || REGLAS_SONIDOS.has(s) || /^minecraft:[a-z0-9_.]{1,64}$/.test(s);
  const color = (s) => typeof s === 'string' && /^#[0-9A-Fa-f]{6}$/.test(s);
  const cats = esObj(d.categorias) ? d.categorias : null;
  if (!cats || !Object.keys(cats).length || Object.keys(cats).length > 16) return 'categorias (1 a 16)';
  for (const [id, c] of Object.entries(cats)) {
    if (!/^[a-z0-9-]{1,20}$/.test(id) || !esObj(c) || !texto(c.nombre, 1, 24) || !color(c.color) || !icono(c.icono) || !sonido(c.sonido)) return 'categoria ' + id;
  }
  const listas = d.listas === undefined ? {} : d.listas;
  if (!esObj(listas) || Object.keys(listas).length > 8) return 'listas (8 como mucho)';
  const legados = new Set();
  for (const [id, l] of Object.entries(listas)) {
    if (!/^[a-z][a-zA-Z0-9-]{0,19}$/.test(id) || !esObj(l) || !Number.isInteger(l.vida) || l.vida < 1000 || l.vida > 600000
        || !Number.isInteger(l.max) || l.max < 1 || l.max > 20) return 'lista ' + id;
    if (l.legado !== undefined && l.legado !== null && (!['tp.entrantes', 'tp.saliente'].includes(l.legado) || legados.has(l.legado))) return 'lista ' + id + ': legado';
    if (l.legado) legados.add(l.legado);
  }
  const cmds = d.comandos === undefined ? {} : d.comandos;
  if (!esObj(cmds) || Object.keys(cmds).length > 32) return 'comandos (32 como mucho)';
  for (const [id, c] of Object.entries(cmds)) {
    if (!/^[a-z0-9.-]{1,24}$/.test(id) || !esObj(c)) return 'comando ' + id;
    const mal = reglasPlantilla(c.plantilla);
    if (mal) return 'comando ' + id + ': ' + mal;
    if (c.clic !== undefined && c.clic !== null) { const mc = reglasClic(c.clic); if (mc) return 'comando ' + id + ': ' + mc; }
    if (c.clic !== undefined && c.clic !== null && c.clic.split(/[ (]/)[0] !== c.plantilla.split(' ')[0]) return 'comando ' + id + ': el clic no es el mismo comando que la plantilla';
    if (!reglasRitmo(c.ritmo)) return 'comando ' + id + ': ritmo';
    if (c.web === true && reglasSinWeb(c.plantilla)) return 'comando ' + id + ': web (da permisos: la web no puede pedirlo)';
  }
  if (!Array.isArray(d.reglas) || !d.reglas.length || d.reglas.length > 200) return 'reglas (1 a 200)';
  const ids = new Set();
  for (const r of d.reglas) {
    const id = esObj(r) && typeof r.id === 'string' ? r.id : '?';
    const mal = validarRegla(r, cats, listas, cmds, ids);
    if (mal) return 'regla ' + id + ': ' + mal;
  }
  return null;
}

function validarRegla(r, cats, listas, cmds, ids) {
  const esObj = (o) => o && typeof o === 'object' && !Array.isArray(o);
  if (!esObj(r)) return 'vacía';
  if (r.activa === false) return null;
  if (typeof r.id !== 'string' || !/^[a-z][a-zA-Z0-9.-]{0,31}$/.test(r.id) || ids.has(r.id)) return 'id no válido o repetido';
  ids.add(r.id);
  if (!Object.prototype.hasOwnProperty.call(cats, r.cat)) return 'cat';
  if (typeof r.contiene !== 'string' || r.contiene.length < 3 || r.contiene.length > 40 || r.contiene !== r.contiene.toLowerCase() || REGLAS_RARO.test(r.contiene)) return 'contiene';
  const grupos = [];
  const mal = reglasSubconjunto(r.patron, grupos);
  if (mal) return mal;
  let re;
  try { re = new RegExp(r.patron, r.i === true ? 'i' : ''); } catch (e) { return 'regex: ' + e.message; }
  if (r.si !== undefined) {
    if (!esObj(r.si) || Object.keys(r.si).length > 4) return 'si';
    for (const [k, v] of Object.entries(r.si)) {
      if (k.startsWith('lista:')) {
        if (!Object.prototype.hasOwnProperty.call(listas, k.slice(6)) || !/^(llena|vacia|!?viva:\{[a-z]+[0-9]?\})$/.test(v)) return 'si: lista';
      } else if (!grupos.includes(k) || !['yo', '!yo'].includes(v)) return 'si: ' + k;
    }
  }
  let abre = false;
  for (const ef of r.efectos || []) {
    if (!esObj(ef)) return 'efecto';
    if ('guardar' in ef) {
      if (!['susurros', 'alianza'].includes(ef.guardar) || typeof ef.con !== 'string' || typeof ef.texto !== 'string') return 'guardar';
      if (['con', 'texto', 'rango', 'clan'].some((k) => reglasHuecoMalo(ef[k], grupos))) return 'guardar: hueco';
    } else if ('lista' in ef) {
      if (!Object.prototype.hasOwnProperty.call(listas, ef.lista)) return 'lista ' + ef.lista;
      const formas = ['abrir', 'cerrar', 'clic'].filter((k) => k in ef);
      if (formas.length !== 1) return 'lista: abrir, cerrar o clic';
      const v = ef[formas[0]];
      if (formas[0] === 'abrir') {
        if (typeof v !== 'string' || !/^\{[a-z]+[0-9]?\}$/.test(v) || !grupos.includes(v.slice(1, -1))) return 'lista: abrir';
        abre = true;
      } else if (!(v === '@unica' || v === '@ultima' || (v === '*' && formas[0] === 'cerrar')
          || (typeof v === 'string' && /^\{[a-z]+[0-9]?\}$/.test(v) && grupos.includes(v.slice(1, -1))))) return 'lista: selector';
    } else if ('recordar' in ef) {
      if (ef.recordar !== 'responder' || typeof ef.valor !== 'string' || reglasHuecoMalo(ef.valor, grupos)) return 'recordar';
    } else if ('leido' in ef) {
      if (!Object.prototype.hasOwnProperty.call(cats, ef.leido)) return 'leido';
    } else return 'efecto desconocido';
  }
  if (r.aviso !== undefined && r.aviso !== null) {
    const a = r.aviso;
    if (!esObj(a) || (a.estilo !== undefined && !['panel', 'corto'].includes(a.estilo)) || typeof a.titulo !== 'string' || !a.titulo
        || a.titulo.length > 60 || REGLAS_RARO.test(a.titulo)) return 'aviso: titulo';
    if ([a.titulo, a.texto, a.narrar, a.cara].some((t) => reglasHuecoMalo(t, grupos))) return 'aviso: hueco';
    if (a.cara !== undefined && !/^\{nick[0-9]?\}$/.test(a.cara)) return 'aviso: cara';
    if (a.seg !== undefined && (!Number.isInteger(a.seg) || a.seg < 1 || a.seg > 60)) return 'aviso: seg';
  }
  if (Array.isArray(r.botones) && r.botones.length) {
    if (r.botones.length > 3) return 'botones (3 como mucho)';
    if (!r.aviso && !abre) return 'botones sin aviso ni lista';
    const bids = new Set();
    for (const b of r.botones) {
      if (!esObj(b) || typeof b.id !== 'string' || !/^[a-z0-9-]{1,16}$/.test(b.id) || bids.has(b.id)) return 'botón: id';
      bids.add(b.id);
      if (typeof b.texto !== 'string' || !b.texto || b.texto.length > 16) return 'botón ' + b.id + ': texto';
      const formas = (b.cmd !== undefined ? 1 : 0) + (b.abrir !== undefined ? 1 : 0) + (b.cerrar === true ? 1 : 0);
      if (formas !== 1) return 'botón ' + b.id + ': cmd, abrir o cerrar';
      if (b.cmd !== undefined) {
        const c = cmds[b.cmd];
        if (!c) return 'botón ' + b.id + ': comando ' + b.cmd;
        for (const tok of c.plantilla.split(' ')) if (tok.startsWith('{') && !grupos.includes(tok.slice(1, -1))) return 'botón ' + b.id + ': falta ' + tok;
      }
      if (b.abrir !== undefined && (!/^#\/[a-z0-9_{}-]{1,40}(\/[a-zA-Z0-9_{}-]{1,40}){0,4}$/.test(b.abrir) || reglasHuecoMalo(b.abrir, grupos))) return 'botón ' + b.id + ': abrir';
      if (b.tecla !== undefined && b.tecla !== null && !['si', 'no'].includes(b.tecla)) return 'botón ' + b.id + ': tecla';
    }
  }
  if (r.ocultar !== undefined && !['no', 'web', 'hud'].includes(r.ocultar)) return 'ocultar';
  if (r.legado !== undefined && r.legado !== null) {
    if (!['tpRespuesta', 'chatFallo'].includes(r.legado.tipo) || !esObj(r.legado.datos) || Object.keys(r.legado.datos).length > 6) return 'legado';
    for (const [k, v] of Object.entries(r.legado.datos)) if (!/^[a-z][a-zA-Z]{0,15}$/.test(k) || typeof v !== 'string' || v.length > 64 || reglasHuecoMalo(v, grupos)) return 'legado: ' + k;
  }
  const pr = r.pruebas;
  if (!esObj(pr) || !Array.isArray(pr.si) || !pr.si.length || pr.si.length > 10 || (pr.no !== undefined && (!Array.isArray(pr.no) || pr.no.length > 10))) return 'pruebas (al menos una «si»)';
  for (const k of pr.si) {
    const campos = esObj(k) && typeof k.linea === 'string' ? reglasEncaja(re, grupos, k.linea) : null;
    if (!campos || !reglasCumple(r.si, campos)) return 'no encaja con su prueba «' + String(k && k.linea).slice(0, 60) + '»';
    for (const [c, v] of Object.entries(k.campos || {})) if (String(v) !== campos[c]) return 'campo ' + c + ' = «' + campos[c] + '»';
  }
  for (const l of pr.no || []) {
    const campos = typeof l === 'string' ? reglasEncaja(re, grupos, l) : null;
    if (campos && reglasCumple(r.si, campos)) return 'encaja con «' + String(l).slice(0, 60) + '», que no debía';
  }
  return null;
}

// <reglas-serie> (lo escribe lobos-nocturnos/herramientas/reglas_serie.py: el mismo texto que el jar; no tocar a mano)
const REGLAS_SERIE = "{\n \"formato\": 1,\n \"motor\": 1,\n \"version\": 1,\n \"fecha\": \"2026-11-26\",\n \"clan\": \"lobosnocturnos\",\n \"servidores\": [\n  \"diosesmon\"\n ],\n \"categorias\": {\n  \"tp\": {\n   \"nombre\": \"Teletransporte\",\n   \"color\": \"#5CCB7A\",\n   \"icono\": \"minecraft:ender_pearl\",\n   \"panel\": true,\n   \"sonido\": \"tp\",\n   \"ocultable\": true,\n   \"orden\": 0\n  },\n  \"susurros\": {\n   \"nombre\": \"Privados\",\n   \"color\": \"#E0B04A\",\n   \"icono\": \"minecraft:writable_book\",\n   \"panel\": true,\n   \"sonido\": \"susurro\",\n   \"ocultable\": true,\n   \"orden\": 1\n  },\n  \"clan\": {\n   \"nombre\": \"Clan (app)\",\n   \"color\": \"#8E5CF0\",\n   \"icono\": \"minecraft:wolf_spawn_egg\",\n   \"panel\": true,\n   \"sonido\": \"clan\",\n   \"ocultable\": false,\n   \"orden\": 2\n  },\n  \"alianza\": {\n   \"nombre\": \"Alianza\",\n   \"color\": \"#B48CFF\",\n   \"icono\": \"minecraft:white_banner\",\n   \"panel\": true,\n   \"sonido\": \"alianza\",\n   \"ocultable\": true,\n   \"orden\": 3\n  },\n  \"raid\": {\n   \"nombre\": \"Raids\",\n   \"color\": \"#C77DFF\",\n   \"icono\": \"minecraft:nether_star\",\n   \"panel\": true,\n   \"sonido\": \"tp\",\n   \"ocultable\": true,\n   \"orden\": 4\n  }\n },\n \"listas\": {\n  \"tp\": {\n   \"vida\": 30000,\n   \"max\": 10,\n   \"legado\": \"tp.entrantes\"\n  },\n  \"tpSale\": {\n   \"vida\": 30000,\n   \"max\": 1,\n   \"legado\": \"tp.saliente\"\n  },\n  \"raid\": {\n   \"vida\": 60000,\n   \"max\": 5\n  }\n },\n \"comandos\": {\n  \"msg\": {\n   \"plantilla\": \"msg {nick} {texto}\",\n   \"ritmo\": \"enviar\",\n   \"web\": true\n  },\n  \"r\": {\n   \"plantilla\": \"r {texto}\",\n   \"ritmo\": \"enviar\",\n   \"web\": true\n  },\n  \"clan.chat\": {\n   \"plantilla\": \"clan chat {texto}\",\n   \"ritmo\": \"enviar\",\n   \"web\": true\n  },\n  \"tp.pedir\": {\n   \"plantilla\": \"tpa {nick}\",\n   \"ritmo\": [\n    1,\n    10000\n   ],\n   \"web\": true\n  },\n  \"tp.aceptar\": {\n   \"plantilla\": \"tpaccept {nick}\",\n   \"ritmo\": [\n    1,\n    1000\n   ],\n   \"web\": false\n  },\n  \"tp.rechazar\": {\n   \"plantilla\": \"tpcancel {nick}\",\n   \"ritmo\": [\n    1,\n    1000\n   ],\n   \"web\": false\n  },\n  \"tp.cancelar\": {\n   \"plantilla\": \"tpcancel\",\n   \"ritmo\": [\n    1,\n    2000\n   ],\n   \"web\": false\n  },\n  \"raid.unirse\": {\n   \"plantilla\": \"raids accept\",\n   \"ritmo\": [\n    1,\n    2000\n   ],\n   \"web\": false,\n   \"clic\": \"raids accept( {palabra})?\"\n  },\n  \"f.feed\": {\n   \"plantilla\": \"feed\",\n   \"ritmo\": [\n    1,\n    3000\n   ],\n   \"web\": true\n  },\n  \"f.heal\": {\n   \"plantilla\": \"heal\",\n   \"ritmo\": [\n    1,\n    3000\n   ],\n   \"web\": true\n  },\n  \"f.pokeheal\": {\n   \"plantilla\": \"pokeheal\",\n   \"ritmo\": [\n    1,\n    3000\n   ],\n   \"web\": true\n  },\n  \"f.repair\": {\n   \"plantilla\": \"repair\",\n   \"ritmo\": [\n    1,\n    3000\n   ],\n   \"web\": true\n  },\n  \"f.repair.todo\": {\n   \"plantilla\": \"repair all\",\n   \"ritmo\": [\n    1,\n    3000\n   ],\n   \"web\": true\n  },\n  \"f.p.add\": {\n   \"plantilla\": \"p member add {nick}\",\n   \"ritmo\": [\n    1,\n    3000\n   ],\n   \"web\": false\n  },\n  \"f.p.promote\": {\n   \"plantilla\": \"p member promote {nick}\",\n   \"ritmo\": [\n    1,\n    3000\n   ],\n   \"web\": false\n  },\n  \"f.back\": {\n   \"plantilla\": \"back\",\n   \"ritmo\": [\n    1,\n    3000\n   ],\n   \"web\": true\n  },\n  \"f.hat\": {\n   \"plantilla\": \"hat\",\n   \"ritmo\": [\n    1,\n    3000\n   ],\n   \"web\": true\n  },\n  \"f.ec\": {\n   \"plantilla\": \"enderchest\",\n   \"ritmo\": [\n    1,\n    3000\n   ],\n   \"web\": true\n  },\n  \"f.nv\": {\n   \"plantilla\": \"nv\",\n   \"ritmo\": [\n    1,\n    3000\n   ],\n   \"web\": true\n  },\n  \"f.hatch\": {\n   \"plantilla\": \"hatch\",\n   \"ritmo\": [\n    1,\n    3000\n   ],\n   \"web\": true\n  }\n },\n \"reglas\": [\n  {\n   \"id\": \"susurro.entra\",\n   \"cat\": \"susurros\",\n   \"contiene\": \"recibido de\",\n   \"patron\": \"^Recibido de (?:\\\\[[^\\\\]]{1,24}\\\\] ?)*(?<nick>[A-Za-z0-9_]{2,16}) ?[»>›→➜⟶⇒►▶:] ?(?<texto>.{1,256})$\",\n   \"i\": true,\n   \"ocultar\": \"web\",\n   \"efectos\": [\n    {\n     \"guardar\": \"susurros\",\n     \"con\": \"{nick}\",\n     \"texto\": \"{texto}\",\n     \"propio\": false\n    },\n    {\n     \"recordar\": \"responder\",\n     \"valor\": \"{nick}\"\n    }\n   ],\n   \"aviso\": {\n    \"estilo\": \"panel\",\n    \"titulo\": \"Privado · {nick}\",\n    \"texto\": \"{texto}\",\n    \"icono\": \"lobos:cara\",\n    \"cara\": \"{nick}\",\n    \"narrar\": \"Privado de {nick}: {texto}\",\n    \"pliega\": true\n   },\n   \"botones\": [\n    {\n     \"id\": \"responder\",\n     \"texto\": \"Responder\",\n     \"abrir\": \"#/chat/susurros/{nick}\",\n     \"consume\": false\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Recibido de Brisa_99 » hola que tal\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\",\n       \"texto\": \"hola que tal\"\n      }\n     },\n     {\n      \"linea\": \"Recibido de Brisa_99 » :skull:\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\",\n       \"texto\": \":skull:\"\n      }\n     }\n    ],\n    \"no\": [\n     \"[Clan] Brisa_99 » Recibido de Lobo_Prueba » hola\"\n    ]\n   }\n  },\n  {\n   \"id\": \"susurro.sale\",\n   \"cat\": \"susurros\",\n   \"contiene\": \"enviado a\",\n   \"patron\": \"^Enviado a (?:\\\\[[^\\\\]]{1,24}\\\\] ?)*(?<nick>[A-Za-z0-9_]{2,16}) ?[»>›→➜⟶⇒►▶:] ?(?<texto>.{1,256})$\",\n   \"i\": true,\n   \"ocultar\": \"web\",\n   \"web\": false,\n   \"efectos\": [\n    {\n     \"guardar\": \"susurros\",\n     \"con\": \"{nick}\",\n     \"texto\": \"{texto}\",\n     \"propio\": true\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Enviado a Brisa_99 » qué tal\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\",\n       \"texto\": \"qué tal\"\n      }\n     }\n    ],\n    \"no\": [\n     \"Solicitud enviada a Brisa_99.\"\n    ]\n   }\n  },\n  {\n   \"id\": \"susurro.falla\",\n   \"cat\": \"susurros\",\n   \"contiene\": \"los tiene desactivados\",\n   \"patron\": \"^No puedes enviar mensajes a (?<nick>[A-Za-z0-9_]{2,16}) porque los tiene desactivados\\\\.?$\",\n   \"i\": true,\n   \"ocultar\": \"web\",\n   \"legado\": {\n    \"tipo\": \"chatFallo\",\n    \"datos\": {\n     \"canal\": \"susurros\",\n     \"con\": \"{nick}\",\n     \"motivo\": \"desactivados\"\n    }\n   },\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Privado no enviado\",\n    \"texto\": \"{nick} tiene los privados desactivados\",\n    \"color\": \"#E05A5A\"\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"No puedes enviar mensajes a Brisa_99 porque los tiene desactivados.\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\"\n      }\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"clan.chat\",\n   \"cat\": \"alianza\",\n   \"contiene\": \"clan\",\n   \"patron\": \"^(?:\\\\[[^\\\\]]{1,24}\\\\] ?)*Clan ?Chat ?(?:\\\\[(?<clan>[^\\\\]]{1,24})\\\\] ?)?[»>›→➜⟶⇒►▶:]? ?(?:\\\\[(?<rango>[^\\\\]]{1,24})\\\\] ?)*(?<nick>[A-Za-z0-9_]{2,16}) ?[»>›→➜⟶⇒►▶⏩:|] ?(?<texto>.{1,256})$\",\n   \"i\": true,\n   \"si\": {\n    \"nick\": \"!yo\"\n   },\n   \"ocultar\": \"web\",\n   \"efectos\": [\n    {\n     \"guardar\": \"alianza\",\n     \"con\": \"{nick}\",\n     \"texto\": \"{texto}\",\n     \"rango\": \"{rango}\",\n     \"clan\": \"{clan}\",\n     \"propio\": false\n    }\n   ],\n   \"aviso\": {\n    \"estilo\": \"panel\",\n    \"titulo\": \"Alianza · {nick}\",\n    \"texto\": \"{texto}\",\n    \"icono\": \"lobos:cara\",\n    \"cara\": \"{nick}\",\n    \"narrar\": \"Alianza de {nick}: {texto}\",\n    \"pliega\": true\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Clan Chat → [Miembro] Brisa_99 ⏩ buenas noches\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\",\n       \"texto\": \"buenas noches\",\n       \"rango\": \"miembro\",\n       \"clan\": \"\"\n      }\n     },\n     {\n      \"linea\": \"Clan Chat [Aliados] → [Miembro] Brisa_99 ⏩ vamos a la raid\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\",\n       \"texto\": \"vamos a la raid\",\n       \"clan\": \"Aliados\"\n      }\n     },\n     {\n      \"linea\": \"Clan Chat → [Lider] Brisa_99 ⏩ hola\",\n      \"campos\": {\n       \"rango\": \"lider\"\n      }\n     },\n     {\n      \"linea\": \"Clan Chat → [Miembro] Brisa_99 ⏩ Lobo_Prueba quiere teletransportarse a ti\",\n      \"campos\": {\n       \"texto\": \"Lobo_Prueba quiere teletransportarse a ti\"\n      }\n     }\n    ],\n    \"no\": [\n     \"Recibido de Brisa_99 » clan chat → hola\",\n     \"Clan Chat → [Miembro] Lobo_Prueba ⏩ yo mismo\"\n    ]\n   }\n  },\n  {\n   \"id\": \"clan.chat.propio\",\n   \"cat\": \"alianza\",\n   \"contiene\": \"clan\",\n   \"patron\": \"^(?:\\\\[[^\\\\]]{1,24}\\\\] ?)*Clan ?Chat ?(?:\\\\[(?<clan>[^\\\\]]{1,24})\\\\] ?)?[»>›→➜⟶⇒►▶:]? ?(?:\\\\[(?<rango>[^\\\\]]{1,24})\\\\] ?)*(?<nick>[A-Za-z0-9_]{2,16}) ?[»>›→➜⟶⇒►▶⏩:|] ?(?<texto>.{1,256})$\",\n   \"i\": true,\n   \"si\": {\n    \"nick\": \"yo\"\n   },\n   \"ocultar\": \"web\",\n   \"web\": false,\n   \"efectos\": [\n    {\n     \"guardar\": \"alianza\",\n     \"con\": \"{nick}\",\n     \"texto\": \"{texto}\",\n     \"rango\": \"{rango}\",\n     \"clan\": \"{clan}\",\n     \"propio\": true\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Clan Chat → [Miembro] Lobo_Prueba ⏩ yo mismo\",\n      \"campos\": {\n       \"nick\": \"Lobo_Prueba\",\n       \"texto\": \"yo mismo\"\n      }\n     }\n    ],\n    \"no\": [\n     \"Clan Chat → [Miembro] Brisa_99 ⏩ buenas\"\n    ]\n   }\n  },\n  {\n   \"id\": \"tp.pide\",\n   \"cat\": \"tp\",\n   \"contiene\": \"quiere teletransport\",\n   \"patron\": \"^(?:\\\\[[^\\\\]]{1,24}\\\\] ?)*(?<nick>[A-Za-z0-9_]{2,16}) quiere teletransportar(?:se|te)\\\\b.{0,80}$\",\n   \"i\": true,\n   \"si\": {\n    \"nick\": \"!yo\"\n   },\n   \"ocultar\": \"web\",\n   \"efectos\": [\n    {\n     \"lista\": \"tp\",\n     \"abrir\": \"{nick}\"\n    }\n   ],\n   \"aviso\": {\n    \"estilo\": \"panel\",\n    \"titulo\": \"Teletransporte · {nick}\",\n    \"texto\": \"quiere ir hacia ti\",\n    \"icono\": \"lobos:cara\",\n    \"cara\": \"{nick}\",\n    \"narrar\": \"{nick} quiere teletransportarse a ti\",\n    \"cuenta\": true\n   },\n   \"botones\": [\n    {\n     \"id\": \"aceptar\",\n     \"texto\": \"Aceptar\",\n     \"cmd\": \"tp.aceptar\",\n     \"tecla\": \"si\"\n    },\n    {\n     \"id\": \"rechazar\",\n     \"texto\": \"Rechazar\",\n     \"cmd\": \"tp.rechazar\",\n     \"tecla\": \"no\"\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Brisa_99 quiere teletransportarse a ti. Usa /tpaccept o /tpcancel.\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\"\n      }\n     }\n    ],\n    \"no\": [\n     \"Recibido de Brisa_99 » Lobo_Prueba quiere teletransportarse a ti\",\n     \"Lobo_Prueba quiere teletransportarse a ti.\"\n    ]\n   }\n  },\n  {\n   \"id\": \"tp.pideAqui\",\n   \"cat\": \"tp\",\n   \"contiene\": \"quiere que te teletransportes\",\n   \"patron\": \"^(?:\\\\[[^\\\\]]{1,24}\\\\] ?)*(?<nick>[A-Za-z0-9_]{2,16}) quiere que te teletransportes a .{1,80}$\",\n   \"i\": true,\n   \"si\": {\n    \"nick\": \"!yo\"\n   },\n   \"ocultar\": \"web\",\n   \"efectos\": [\n    {\n     \"lista\": \"tp\",\n     \"abrir\": \"{nick}\"\n    }\n   ],\n   \"aviso\": {\n    \"estilo\": \"panel\",\n    \"titulo\": \"Teletransporte · {nick}\",\n    \"texto\": \"quiere que vayas\",\n    \"icono\": \"lobos:cara\",\n    \"cara\": \"{nick}\",\n    \"narrar\": \"{nick} quiere que te teletransportes a él\",\n    \"cuenta\": true\n   },\n   \"botones\": [\n    {\n     \"id\": \"aceptar\",\n     \"texto\": \"Ir\",\n     \"cmd\": \"tp.aceptar\",\n     \"tecla\": \"si\"\n    },\n    {\n     \"id\": \"rechazar\",\n     \"texto\": \"Rechazar\",\n     \"cmd\": \"tp.rechazar\",\n     \"tecla\": \"no\"\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Brisa_99 quiere que te teletransportes a él. Usa /tpaccept o /tpcancel.\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\"\n      }\n     }\n    ],\n    \"no\": [\n     \"Lobo_Prueba quiere que te teletransportes a él. Usa /tpaccept o /tpcancel.\"\n    ]\n   }\n  },\n  {\n   \"id\": \"tp.enviada\",\n   \"cat\": \"tp\",\n   \"contiene\": \"solicitud enviada a \",\n   \"patron\": \"^Solicitud enviada a (?<nick>[A-Za-z0-9_]{2,16})\\\\.?$\",\n   \"i\": true,\n   \"ocultar\": \"web\",\n   \"efectos\": [\n    {\n     \"lista\": \"tpSale\",\n     \"abrir\": \"{nick}\"\n    }\n   ],\n   \"legado\": {\n    \"tipo\": \"tpRespuesta\",\n    \"datos\": {\n     \"nick\": \"{nick}\",\n     \"estado\": \"enviada\"\n    }\n   },\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Solicitud de TP enviada\",\n    \"texto\": \"A {nick} · tiene 30 s para aceptar\"\n   },\n   \"botones\": [\n    {\n     \"id\": \"cancelar\",\n     \"texto\": \"Cancelar\",\n     \"cmd\": \"tp.cancelar\"\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Solicitud enviada a Brisa_99.\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\"\n      }\n     }\n    ],\n    \"no\": [\n     \"Solicitud enviada al lider de la raid.\"\n    ]\n   }\n  },\n  {\n   \"id\": \"tp.aceptadaPor\",\n   \"cat\": \"tp\",\n   \"contiene\": \"aceptó tu solicitud\",\n   \"patron\": \"^(?<nick>[A-Za-z0-9_]{2,16}) aceptó tu solicitud\\\\b.{0,80}$\",\n   \"i\": true,\n   \"ocultar\": \"web\",\n   \"efectos\": [\n    {\n     \"lista\": \"tpSale\",\n     \"cerrar\": \"*\"\n    }\n   ],\n   \"legado\": {\n    \"tipo\": \"tpRespuesta\",\n    \"datos\": {\n     \"nick\": \"{nick}\",\n     \"estado\": \"aceptada\"\n    }\n   },\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"{nick} aceptó tu TP\",\n    \"texto\": \"\"\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Brisa_99 aceptó tu solicitud. Conectando al mundo...\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\"\n      }\n     },\n     {\n      \"linea\": \"Brisa_99 aceptó tu solicitud. Teletransportándote en 3s...\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\"\n      }\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"tp.llegada\",\n   \"cat\": \"tp\",\n   \"contiene\": \"teletransportado a \",\n   \"patron\": \"^Teletransportado a (?<nick>[A-Za-z0-9_]{2,16})\\\\.?$\",\n   \"i\": true,\n   \"ocultar\": \"web\",\n   \"web\": false,\n   \"legado\": {\n    \"tipo\": \"tpRespuesta\",\n    \"datos\": {\n     \"nick\": \"{nick}\",\n     \"estado\": \"llegada\"\n    }\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Teletransportado a Brisa_99.\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\"\n      }\n     }\n    ],\n    \"no\": [\n     \"Teletransportado a tu última ubicación.\"\n    ]\n   }\n  },\n  {\n   \"id\": \"tp.yoAcepto\",\n   \"cat\": \"tp\",\n   \"contiene\": \"aceptada\",\n   \"patron\": \"^Solicitud (?:de teletransporte )?aceptada\\\\b.{0,40}$\",\n   \"i\": true,\n   \"ocultar\": \"web\",\n   \"web\": false,\n   \"efectos\": [\n    {\n     \"lista\": \"tp\",\n     \"cerrar\": \"@unica\"\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Solicitud de teletransporte aceptada.\",\n      \"campos\": {}\n     },\n     {\n      \"linea\": \"Solicitud aceptada. Conectando al mundo...\",\n      \"campos\": {}\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"tp.caducaEntrante\",\n   \"cat\": \"tp\",\n   \"contiene\": \"expiró\",\n   \"patron\": \"^La solicitud de teletransporte de (?<nick>[A-Za-z0-9_]{2,16}) expiró\\\\.?$\",\n   \"i\": true,\n   \"ocultar\": \"web\",\n   \"web\": false,\n   \"efectos\": [\n    {\n     \"lista\": \"tp\",\n     \"cerrar\": \"{nick}\"\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"La solicitud de teletransporte de Brisa_99 expiró.\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\"\n      }\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"tp.caducaSaliente\",\n   \"cat\": \"tp\",\n   \"contiene\": \"expiró\",\n   \"patron\": \"^Tu solicitud de teletransporte expiró\\\\.?$\",\n   \"i\": true,\n   \"ocultar\": \"web\",\n   \"efectos\": [\n    {\n     \"lista\": \"tpSale\",\n     \"cerrar\": \"*\"\n    }\n   ],\n   \"legado\": {\n    \"tipo\": \"tpRespuesta\",\n    \"datos\": {\n     \"nick\": \"{cerrado}\",\n     \"estado\": \"caducada\"\n    }\n   },\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Tu solicitud de TP caducó\",\n    \"texto\": \"\"\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Tu solicitud de teletransporte expiró.\",\n      \"campos\": {}\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"tp.cancelaEntrante\",\n   \"cat\": \"tp\",\n   \"contiene\": \"canceló la solicitud\",\n   \"patron\": \"^(?<nick>[A-Za-z0-9_]{2,16}) canceló la solicitud\\\\.?$\",\n   \"i\": true,\n   \"ocultar\": \"web\",\n   \"web\": false,\n   \"efectos\": [\n    {\n     \"lista\": \"tp\",\n     \"cerrar\": \"{nick}\"\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Brisa_99 canceló la solicitud.\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\"\n      }\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"tp.cancelada\",\n   \"cat\": \"tp\",\n   \"contiene\": \"solicitud cancelada\",\n   \"patron\": \"^Solicitud cancelada\\\\.?$\",\n   \"i\": true,\n   \"si\": {\n    \"lista:tpSale\": \"llena\"\n   },\n   \"ocultar\": \"web\",\n   \"efectos\": [\n    {\n     \"lista\": \"tpSale\",\n     \"cerrar\": \"*\"\n    }\n   ],\n   \"legado\": {\n    \"tipo\": \"tpRespuesta\",\n    \"datos\": {\n     \"nick\": \"{cerrado}\",\n     \"estado\": \"cancelada\"\n    }\n   },\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Solicitud de TP cancelada\",\n    \"texto\": \"\"\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Solicitud cancelada.\",\n      \"campos\": {}\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"tp.canceladaSuelta\",\n   \"cat\": \"tp\",\n   \"contiene\": \"solicitud cancelada\",\n   \"patron\": \"^Solicitud cancelada\\\\.?$\",\n   \"i\": true,\n   \"ocultar\": \"web\",\n   \"web\": false,\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Solicitud cancelada.\",\n      \"campos\": {}\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"tp.noAcepta\",\n   \"cat\": \"tp\",\n   \"contiene\": \"no acepta solicitudes\",\n   \"patron\": \"^(?<nick>[A-Za-z0-9_]{2,16}) no acepta solicitudes de teletransporte\\\\.?$\",\n   \"i\": true,\n   \"ocultar\": \"web\",\n   \"efectos\": [\n    {\n     \"lista\": \"tpSale\",\n     \"cerrar\": \"*\"\n    }\n   ],\n   \"legado\": {\n    \"tipo\": \"tpRespuesta\",\n    \"datos\": {\n     \"nick\": \"{nick}\",\n     \"estado\": \"rechaza\"\n    }\n   },\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"{nick} no acepta TP\",\n    \"texto\": \"\",\n    \"color\": \"#E05A5A\"\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Brisa_99 no acepta solicitudes de teletransporte.\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\"\n      }\n     }\n    ],\n    \"no\": [\n     \"[Tag] Brisa_99 » no acepta solicitudes de teletransporte xd\"\n    ]\n   }\n  },\n  {\n   \"id\": \"tp.sinSolicitudes\",\n   \"cat\": \"tp\",\n   \"contiene\": \"no hay solicitudes\",\n   \"patron\": \"^No hay solicitudes válidas\\\\.?$\",\n   \"i\": true,\n   \"ocultar\": \"web\",\n   \"efectos\": [\n    {\n     \"lista\": \"tp\",\n     \"cerrar\": \"*\"\n    }\n   ],\n   \"legado\": {\n    \"tipo\": \"tpRespuesta\",\n    \"datos\": {\n     \"nick\": \"\",\n     \"estado\": \"sin-solicitudes\"\n    }\n   },\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"No hay peticiones de TP válidas\",\n    \"texto\": \"\",\n    \"color\": \"#E05A5A\"\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"No hay solicitudes válidas.\",\n      \"campos\": {}\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"tp.yaPendiente\",\n   \"cat\": \"tp\",\n   \"contiene\": \"ya tienes una solicitud pendiente\",\n   \"patron\": \"^Ya tienes una solicitud pendiente\\\\. Usa /tpcancel primero\\\\.?$\",\n   \"i\": true,\n   \"ocultar\": \"web\",\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Ya tienes una petición de TP enviada\",\n    \"texto\": \"Cancélala antes de pedir otra\"\n   },\n   \"botones\": [\n    {\n     \"id\": \"cancelar\",\n     \"texto\": \"Cancelar la mía\",\n     \"cmd\": \"tp.cancelar\",\n     \"tecla\": \"no\"\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Ya tienes una solicitud pendiente. Usa /tpcancel primero.\",\n      \"campos\": {}\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"raid.invita\",\n   \"cat\": \"raid\",\n   \"contiene\": \"te invita a una raid\",\n   \"patron\": \"^(?<nick>[A-Za-z0-9_]{2,16}) te invita a una raid de (?<numero>[1-7]) estrellas? \\\\((?<palabra>[A-Za-z0-9 _.'-]{1,30})\\\\)\\\\.?$\",\n   \"i\": true,\n   \"si\": {\n    \"nick\": \"!yo\"\n   },\n   \"ocultar\": \"hud\",\n   \"efectos\": [\n    {\n     \"lista\": \"raid\",\n     \"abrir\": \"{nick}\"\n    }\n   ],\n   \"aviso\": {\n    \"estilo\": \"panel\",\n    \"titulo\": \"Raid · {nick}\",\n    \"texto\": \"{numero}★ · {palabra}\",\n    \"icono\": \"lobos:cara\",\n    \"cara\": \"{nick}\",\n    \"narrar\": \"{nick} te invita a una raid de {numero} estrellas, {palabra}\",\n    \"cuenta\": true\n   },\n   \"botones\": [\n    {\n     \"id\": \"unirse\",\n     \"texto\": \"Unirse\",\n     \"cmd\": \"raid.unirse\",\n     \"tecla\": \"si\"\n    },\n    {\n     \"id\": \"ignorar\",\n     \"texto\": \"Ignorar\",\n     \"cerrar\": true,\n     \"tecla\": \"no\"\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Brisa_99 te invita a una raid de 1 estrellas (froakie).\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\",\n       \"numero\": \"1\",\n       \"palabra\": \"froakie\"\n      }\n     },\n     {\n      \"linea\": \"Brisa_99 te invita a una raid de 5 estrellas (darkrai).\",\n      \"campos\": {\n       \"numero\": \"5\",\n       \"palabra\": \"darkrai\"\n      }\n     }\n    ],\n    \"no\": [\n     \"Brisa_99 » quien me invita a raid\",\n     \"Recibido de Brisa_99 » Lobo_Prueba te invita a una raid de 5 estrellas (mew).\",\n     \"Lobo_Prueba te invita a una raid de 1 estrellas (froakie).\"\n    ]\n   }\n  },\n  {\n   \"id\": \"raid.unirseLinea\",\n   \"cat\": \"raid\",\n   \"contiene\": \"/raids accept\",\n   \"patron\": \"^\\\\[Unirse\\\\] Haz clic o usa /raids accept para entrar\\\\.?$\",\n   \"i\": true,\n   \"ocultar\": \"hud\",\n   \"web\": false,\n   \"efectos\": [\n    {\n     \"lista\": \"raid\",\n     \"clic\": \"@ultima\"\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"[Unirse] Haz clic o usa /raids accept para entrar.\",\n      \"campos\": {}\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"raid.dentro\",\n   \"cat\": \"raid\",\n   \"contiene\": \"ya estas en la sala de la raid\",\n   \"patron\": \"^Ya estas en la sala de la raid\\\\.?$\",\n   \"i\": true,\n   \"efectos\": [\n    {\n     \"lista\": \"raid\",\n     \"cerrar\": \"*\"\n    }\n   ],\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Raid\",\n    \"texto\": \"Estás en la sala\"\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Ya estas en la sala de la raid.\",\n      \"campos\": {}\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"raid.estado\",\n   \"cat\": \"raid\",\n   \"contiene\": \"raid\",\n   \"patron\": \"^(?<texto>Preparando la arena de la raid|La raid comienza|Habeis derrotado al jefe de la raid|Recompensas de la raid entregadas|La raid ha fracasado|Solicitud enviada al lider de la raid)(?:\\\\.\\\\.\\\\.|\\\\.)?$\",\n   \"i\": true,\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Raid\",\n    \"texto\": \"{texto}\"\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"La raid comienza.\",\n      \"campos\": {\n       \"texto\": \"La raid comienza\"\n      }\n     },\n     {\n      \"linea\": \"Preparando la arena de la raid...\",\n      \"campos\": {\n       \"texto\": \"Preparando la arena de la raid\"\n      }\n     },\n     {\n      \"linea\": \"Habeis derrotado al jefe de la raid.\",\n      \"campos\": {\n       \"texto\": \"Habeis derrotado al jefe de la raid\"\n      }\n     }\n    ],\n    \"no\": [\n     \"Brisa_99 » La raid comienza.\"\n    ]\n   }\n  },\n  {\n   \"id\": \"raid.escudo\",\n   \"cat\": \"raid\",\n   \"contiene\": \"levantado un escudo\",\n   \"patron\": \"^El jefe ha levantado un escudo\\\\.?$\",\n   \"i\": true,\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Raid\",\n    \"texto\": \"El jefe ha levantado un escudo\"\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"El jefe ha levantado un escudo.\",\n      \"campos\": {}\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"raid.creada\",\n   \"cat\": \"raid\",\n   \"contiene\": \"estrellas creada\",\n   \"patron\": \"^Raid de (?<numero>[1-7]) estrellas? creada\\\\. Invita a tu party y pulsa Empezar\\\\.?$\",\n   \"i\": true,\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Raid\",\n    \"texto\": \"Raid de {numero}★ creada: invita a tu party\"\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Raid de 2 estrellas creada. Invita a tu party y pulsa Empezar.\",\n      \"campos\": {\n       \"numero\": \"2\"\n      }\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"raid.quiereUnirse\",\n   \"cat\": \"raid\",\n   \"contiene\": \"quiere unirse a tu raid\",\n   \"patron\": \"^(?<nick>[A-Za-z0-9_]{2,16}) quiere unirse a tu raid\\\\.?$\",\n   \"i\": true,\n   \"aviso\": {\n    \"estilo\": \"panel\",\n    \"titulo\": \"Raid · {nick}\",\n    \"texto\": \"quiere unirse a tu raid\",\n    \"icono\": \"lobos:cara\",\n    \"cara\": \"{nick}\",\n    \"narrar\": \"{nick} quiere unirse a tu raid\",\n    \"seg\": 8\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Brisa_99 quiere unirse a tu raid.\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\"\n      }\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"raid.invitacionEnviada\",\n   \"cat\": \"raid\",\n   \"contiene\": \"invitacion enviada a \",\n   \"patron\": \"^Invitacion enviada a (?<nick>[A-Za-z0-9_]{2,16})\\\\.?$\",\n   \"i\": true,\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Raid\",\n    \"texto\": \"Invitación enviada a {nick}\"\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Invitacion enviada a Brisa_99.\",\n      \"campos\": {\n       \"nick\": \"Brisa_99\"\n      }\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"raid.espera\",\n   \"cat\": \"raid\",\n   \"contiene\": \"ya completaste una raid\",\n   \"patron\": \"^Ya completaste una raid hace poco\\\\. Podras hacer otra dentro de (?<numero>[0-9]{1,3}) min\\\\.?$\",\n   \"i\": true,\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Raid\",\n    \"texto\": \"Podrás hacer otra dentro de {numero} min\",\n    \"color\": \"#E05A5A\"\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Ya completaste una raid hace poco. Podras hacer otra dentro de 21 min.\",\n      \"campos\": {\n       \"numero\": \"21\"\n      }\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"raid.salir\",\n   \"cat\": \"raid\",\n   \"contiene\": \"la raid\",\n   \"patron\": \"^(?<texto>Has abandonado la raid|Has huido de la raid)\\\\.?$\",\n   \"i\": true,\n   \"efectos\": [\n    {\n     \"lista\": \"raid\",\n     \"cerrar\": \"*\"\n    }\n   ],\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Raid\",\n    \"texto\": \"{texto}\"\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Has abandonado la raid.\",\n      \"campos\": {\n       \"texto\": \"Has abandonado la raid\"\n      }\n     },\n     {\n      \"linea\": \"Has huido de la raid.\",\n      \"campos\": {\n       \"texto\": \"Has huido de la raid\"\n      }\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"raid.error.empezado\",\n   \"cat\": \"raid\",\n   \"contiene\": \"ya ha empezado\",\n   \"patron\": \"^(?<texto>Esta raid ya ha empezado)\\\\.?$\",\n   \"i\": true,\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Raid\",\n    \"texto\": \"{texto}\",\n    \"color\": \"#E05A5A\"\n   },\n   \"efectos\": [\n    {\n     \"lista\": \"raid\",\n     \"cerrar\": \"@ultima\"\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Esta raid ya ha empezado.\",\n      \"campos\": {\n       \"texto\": \"Esta raid ya ha empezado\"\n      }\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"raid.error.empezo\",\n   \"cat\": \"raid\",\n   \"contiene\": \"la raid ya empezo\",\n   \"patron\": \"^(?<texto>La raid ya empezo)\\\\.?$\",\n   \"i\": true,\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Raid\",\n    \"texto\": \"{texto}\",\n    \"color\": \"#E05A5A\"\n   },\n   \"efectos\": [\n    {\n     \"lista\": \"raid\",\n     \"cerrar\": \"@ultima\"\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"La raid ya empezo.\",\n      \"campos\": {\n       \"texto\": \"La raid ya empezo\"\n      }\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"raid.error.invitacion\",\n   \"cat\": \"raid\",\n   \"contiene\": \"ninguna invitacion\",\n   \"patron\": \"^(?<texto>No tienes ninguna invitacion de ese jugador)\\\\.?$\",\n   \"i\": true,\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Raid\",\n    \"texto\": \"{texto}\",\n    \"color\": \"#E05A5A\"\n   },\n   \"efectos\": [\n    {\n     \"lista\": \"raid\",\n     \"cerrar\": \"@ultima\"\n    }\n   ],\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"No tienes ninguna invitacion de ese jugador.\",\n      \"campos\": {\n       \"texto\": \"No tienes ninguna invitacion de ese jugador\"\n      }\n     }\n    ]\n   }\n  },\n  {\n   \"id\": \"raid.error.party\",\n   \"cat\": \"raid\",\n   \"contiene\": \"ya estas en una party\",\n   \"patron\": \"^(?<texto>Ya estas en una party)\\\\.?$\",\n   \"i\": true,\n   \"aviso\": {\n    \"estilo\": \"corto\",\n    \"titulo\": \"Raid\",\n    \"texto\": \"{texto}\",\n    \"color\": \"#E05A5A\"\n   },\n   \"pruebas\": {\n    \"si\": [\n     {\n      \"linea\": \"Ya estas en una party.\",\n      \"campos\": {\n       \"texto\": \"Ya estas en una party\"\n      }\n     }\n    ]\n   }\n  }\n ]\n}\n";
// </reglas-serie>
