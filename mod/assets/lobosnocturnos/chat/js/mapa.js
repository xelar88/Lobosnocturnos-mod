// El mapa único (parte 02, apartado 2). De aquí salen el rail, las pestañas, los títulos y la
// validación de rutas. Ningún rótulo, título ni ruta se escribe a mano fuera de este archivo.
//
// requiere: 'juego' (necesita el puente) · 'clan' (ser miembro) · 'admin'.
// detalles: { re, pestana } — tercer nivel; `pestana` es la pestaña que queda marcada.
// bloque:   bloque del plan (parte 10) en el que llega el módulo real; lo usa el relleno «en construcción».
// Mi PC no está: salió de la web el 25-nov-2026 (decisión del dueño); el PC y la crianza se quedan en el juego.
// propias:  la vista pinta sus pestañas en la cabecera del contenido; la carcasa no las repite en la barra.
// vacio:    frase de la matriz destino x estado (parte 02, apartado 8) que anuncia qué habrá.

export const MAPA = [
  {
    id: 'inicio', rotulo: 'Inicio', icono: 'inicio', ruta: '#/inicio', requiere: [], bloque: 6,
    pestanas: [], detalles: [],
  },
  {
    id: 'chat', rotulo: 'Chat', icono: 'chat', ruta: '#/chat/clan', requiere: ['clan'], bloque: 7, propias: true,
    pestanas: [
      { id: 'clan', rotulo: 'Clan (app)', ruta: '#/chat/clan', vacio: 'El chat privado del clan, con respuestas, reacciones y adjuntos.' },
      { id: 'alianza', rotulo: 'Alianza', ruta: '#/chat/alianza', requiere: ['juego'], vacio: 'El /clan chat del servidor (clan y aliados), leído por el mod.' },
      { id: 'susurros', rotulo: 'Privados', ruta: '#/chat/susurros', requiere: ['juego'], vacio: 'Tus mensajes privados (/msg), una conversación por jugador.' },
    ],
    detalles: [{ re: /^#\/chat\/susurros\/([a-z0-9_]{1,16})$/, pestana: 'susurros' }],
  },
  {
    // propias: la wiki lleva su navegación en su contenido (índice lateral, js/wiki/indice.js; entrega E1)
    id: 'wiki', rotulo: 'Wiki', icono: 'wiki', ruta: '#/wiki', requiere: [], bloque: 9, propias: true,
    vacio: 'La portada de la Wiki: Pokédex, guías, herramientas de combate y datos del servidor.',
    pestanas: [
      { id: 'pokemon', rotulo: 'Pokémon', ruta: '#/wiki/pokemon', mini: true, vacio: 'La Pokédex con las 1025 especies, megas y formas.' },
      { id: 'criar', rotulo: 'Criar y entrenar', ruta: '#/wiki/criar', bloque: 10, vacio: 'Guías de crianza, naturalezas, EVs, bayas y bongurchatas.' },
      { id: 'combate', rotulo: 'Combate', ruta: '#/wiki/combate', bloque: 10, vacio: 'Tabla de tipos, calculadora de daño y constructor de equipo.' },
      { id: 'servidor', rotulo: 'Servidor', ruta: '#/wiki/servidor', bloque: 11, vacio: 'Aún no hay datos del servidor para esta página.' },
    ],
    detalles: [
      { re: /^#\/wiki\/pokemon\/([a-z0-9_-]+)$/, pestana: 'pokemon' },
      { re: /^#\/wiki\/(movimiento|habilidad|objeto|tipo)\/([a-z0-9_-]+)$/, pestana: 'pokemon' },
      // entrega E2 (doc 12): páginas propias de Megas y Fósiles
      { re: /^#\/wiki\/(megas|fosiles)$/, pestana: 'pokemon' },
      { re: /^#\/wiki\/criar\/([a-z0-9_-]+)$/, pestana: 'criar' },
      { re: /^#\/wiki\/combate\/([a-z0-9_-]+)$/, pestana: 'combate' },
      { re: /^#\/wiki\/servidor\/([a-z0-9_-]+)$/, pestana: 'servidor' },
      // entrega E4 (doc 12): Comunidad (novedades, reportes, seguimiento y mods)
      { re: /^#\/wiki\/comunidad(\/[a-z0-9_-]+)?$/, pestana: null },
    ],
  },
  {
    id: 'clan', rotulo: 'Clan', icono: 'clan', ruta: '#/clan/ranking', requiere: ['clan'], bloque: 12, propias: true,
    pestanas: [
      { id: 'ranking', rotulo: 'Ranking', ruta: '#/clan/ranking', vacio: 'El ranking de la semana, tu puesto y el histórico.' },
      { id: 'museo', rotulo: 'Museo', ruta: '#/clan/museo', vacio: 'Las piezas del museo del clan, por salas.' },
      { id: 'tienda', rotulo: 'Tienda', ruta: '#/clan/tienda', vacio: 'Los artículos de hoy, comprados con LoboCoins.' },
      { id: 'miembros', rotulo: 'Miembros', ruta: '#/clan/miembros', vacio: 'Quién forma la manada y quién está en línea.' },
      { id: 'homes', rotulo: 'Clanhomes', ruta: '#/clan/homes', vacio: 'Las bases del clan en el servidor y cómo llegar a cada una.' },
      // Torneos (29-nov-2026): oculto, solo admins, hasta que se abra al clan (22-torneos-y-analizador.md)
      { id: 'torneos', rotulo: 'Torneos', ruta: '#/clan/torneos', requiere: ['admin'], vacio: 'Torneos del clan: inscripción con tu equipo, cuadro y resultados.' },
      { id: 'manada', rotulo: 'Manada', ruta: '#/clan/manada', requiere: ['admin'], vacio: 'Herramientas de los admins del clan.' },
    ],
    detalles: [
      { re: /^#\/clan\/ranking\/([a-z0-9_-]+)$/, pestana: 'ranking' },
      { re: /^#\/clan\/museo\/pieza\/([a-z0-9_-]+)$/, pestana: 'museo' },
      { re: /^#\/clan\/museo\/registro$/, pestana: 'museo' },
      { re: /^#\/clan\/torneos\/([a-z0-9-]+)$/, pestana: 'torneos' },
    ],
  },
  {
    // 27-nov-2026: comandos de cada día en botones (curar, reparar, pagar, /p, AFK)
    id: 'funciones', rotulo: 'Funciones', icono: 'i-rayo', ruta: '#/funciones', requiere: ['juego'], bloque: 12,
    pestanas: [], detalles: [],
  },
  {
    // 29-nov-2026 (bloque 8): tu PC y tu equipo, solo lectura; enlazado con la crianza de la wiki
    id: 'pc', rotulo: 'Mi PC', icono: 'pc', ruta: '#/pc', requiere: ['juego'], bloque: 8,
    vacio: 'Tu equipo y tus cajas con sus IVs, para planear la crianza.',
    pestanas: [], detalles: [],
  },
  {
    id: 'perfil', rotulo: 'Perfil', icono: 'perfil', ruta: '#/perfil', requiere: [], bloque: 6, propias: true,
    pestanas: [
      { id: 'estadisticas', rotulo: 'Estadísticas', ruta: '#/perfil', vacio: 'Tus estadísticas en el clan. Ni equipo ni PC.' },
      { id: 'logros', rotulo: 'Logros', ruta: '#/perfil/logros', vacio: 'Los 20 logros y lo que te falta para cada uno.' },
      { id: 'armario', rotulo: 'Armario', ruta: '#/perfil/armario', vacio: 'Lo que has comprado y lo que llevas puesto.' },
      { id: 'apariencia', rotulo: 'Apariencia', ruta: '#/perfil/apariencia', vacio: 'El tema de la app: cada jugador elige el suyo.' },
    ],
    detalles: [
      { re: /^#\/perfil\/de\/([a-z0-9_]{1,16})$/, pestana: 'estadisticas' },
      { re: /^#\/perfil\/de\/([a-z0-9_]{1,16})\/logros$/, pestana: 'logros' },
      { re: /^#\/perfil\/de\/([a-z0-9_]{1,16})\/armario$/, pestana: 'armario' },
    ],
  },
];

/** Destinos del cuerpo del rail, en orden; Perfil va al pie con la cara del jugador. */
export const RAIL = ['inicio', 'chat', 'wiki', 'clan', 'funciones', 'pc'];

export function porId(id) {
  return MAPA.find((d) => d.id === id) || null;
}

/** Pestañas que se pintan para una sesión: las de admin solo a los admins (a los demás no se les pinta). */
export function pestanasVisibles(destino, sesion) {
  const admin = sesion && sesion.rol === 'admin';
  return destino.pestanas.filter((p) => admin || !(p.requiere || []).includes('admin'));
}
