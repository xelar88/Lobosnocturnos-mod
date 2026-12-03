# Política de privacidad del mod Lobos Nocturnos

**Versión 1 · 3 de diciembre de 2026**

Este documento explica qué datos recoge el mod «Lobos Nocturnos», para qué, quién puede verlos, cuánto tiempo se
guardan y cómo borrarlos. Está escrito a partir de lo que hace el código, no de lo que nos gustaría que hiciera.

- **Responsable:** el clan Lobos Nocturnos (__Rosado__).
- **Contacto:** Discord: **xelar88** (si lo buscas por nombre, Rosado)

## Lo más importante, en corto

- El mod **no envía nada** hasta que aceptas esta política en la pantalla que aparece dentro del juego, y **solo
  mientras estás conectado a Diosesmon**. En un mundo propio o en otro servidor no sale ningún dato.
- **Aceptarla es obligatorio para usar el mod.** Si no la aceptas, o retiras el consentimiento, el mod queda
  desactivado entero (app, chat, avisos y PC) hasta que la aceptes.
- Si no la aceptas, nuestro servidor **tampoco guarda nada**: aunque un mod antiguo le mande datos, los descarta.
- **Aceptar incluye aparecer en el ranking de puntos del clan**, que es público (tu nick y tus puntos). No hay casilla aparte: para dejar de aparecer, retira el consentimiento.
- La lista de **quién está conectado** no es pública: solo la ven los miembros aceptados del clan.
- Puedes **retirar el consentimiento** y **borrar todos tus datos** desde los ajustes del mod, sin pedir permiso a nadie.
- No vendemos datos ni los usamos para publicidad. No hay analítica de terceros en el mod.

## Qué datos se recogen y cuándo

Todo va asociado a tu **nick de Minecraft**. No pedimos nombre real, correo, contraseña ni edad, y el mod no envía tu
sesión de Minecraft ni tu IP dentro de los datos.

| Cuándo | Qué se envía | Qué se guarda a partir de eso |
|---|---|---|
| Al aceptar la política | Nick, identificador de la instalación, versión de la política y que apareces en el ranking | Eso mismo y la fecha. El identificador es un número aleatorio que el mod crea en tu carpeta de configuración (no sale de tu PC ni de tu hardware); sirve para que nadie pueda hacerse pasar por tu nick |
| Al entrar a Diosesmon con el mod | Nick, nombre del mod y versión | Fecha de la primera y de la última vez, versión, y cuántas veces has entrado |
| Cada minuto mientras estás en Diosesmon | Nick, versión, si estás en el clan y el identificador de la instalación | Que estás conectado ahora; hora de entrada y de salida de cada sesión; minutos y días jugados (por semana y en total); última vez visto; tu rango en el clan si el mod lo manda |
| Al debilitar un Pokémon salvaje | Nick, especie, nivel e identificador interno de ese Pokémon | Puntos y número de salvajes (total, semana y mes); la última especie; la lista de especies distintas que has debilitado; cuántos eran de nivel alto; tu ritmo por hora y por día de la última semana y tu mejor día (para detectar trampas). El identificador del Pokémon se guarda **24 horas**, solo para no contar el mismo dos veces, y no dentro de tu ficha |
| Al ganar a un entrenador del juego (NPC) | Nick, nombre del entrenador e identificador del combate | Número de victorias y la lista de entrenadores distintos |
| Al usar el chat del clan y la app (solo miembros aceptados) | Mensajes, reacciones, imágenes y vídeos que adjuntas, notas privadas a otros miembros, hasta dónde has leído, tu agenda de amigos (nicks) | Eso mismo. También tus LoboCoins, lo que compras y llevas puesto, misiones, logros, títulos y trofeos, y tus inscripciones a torneos con el equipo que registres (especie, forma, objeto, habilidad, naturaleza, nivel y movimientos; nunca IVs) |
| Al pedir entrar al chat del clan | Nick e identificador de la instalación | La solicitud, hasta que un administrador la contesta |

Además, para frenar abusos se guarda durante **24 horas** una huella (un resumen no reversible) de la IP desde la que
se registra un nick nuevo. La IP tal cual no se guarda en nuestro servidor.

### Funciones opcionales, apagadas de serie

Solo envían algo si las enciendes tú en Ajustes, y cada una te enseña antes su propia lista:

- **Avistamientos** (para la wiki: dónde aparece cada especie). De los Pokémon salvajes a 64 bloques o menos: especie,
  forma, nivel, bioma, dimensión, franja de altura de 16 bloques, si hay cielo abierto, momento del día y si llueve.
  No se envían coordenadas ni tu posición, ni si es shiny, ni sus aspectos; los jefes y los no capturables se saltan
  enteros. El envío lleva tu permiso, así que el servidor sabe de quién viene, pero **no guarda tu nick**: guarda una
  huella (un resumen no reversible de tu nick, hecho con una clave del servidor) para contar cuántos jugadores
  distintos han visto cada especie en cada bioma. Lo recibido espera entre 24 y 48 horas antes de entrar en la wiki, y
  entra como totales por especie y bioma, sin jugador y con la fecha redondeada al día. No se muestra a nadie quién
  vio qué, ni en tiempo real ni después. Si un mod antiguo manda shiny, aspectos o jefes, el servidor los descarta.
- **Recolector ampliado** (paradas y personajes del servidor, para la wiki). Tipo, nombre y posición de esas paradas y
  personajes —no la tuya, aunque implica que pasaste cerca—. De quién lo vio se guarda la misma huella, no el nick.
- **Tu cara en el chat.** El mod sube la cara de tu skin (64×64) para pintarla junto a tus mensajes.

### La app dentro del juego

La app del clan es una página de `lobosmon.es` que se abre dentro del mod. Puede leer de tu juego tu PC, tu equipo y
tu inventario para enseñártelos. Solo puede hacerlo mientras tienes la app abierta: al cerrarla deja de poder leer
nada. El mod solo deja que esa página se comunique con los servidores del clan (`lobosmon.es` y su servicio en
Cloudflare), no con otros sitios. En el servidor del clan solo se guarda el equipo que registras tú en un torneo.

## Para qué se usan

- **Presencia y chat del clan:** saber quién está conectado y hablar entre miembros.
- **Puntos, misiones, logros y ranking:** contar lo que cazas y lo que juegas para el juego interno del clan.
- **Seguridad:** que nadie use tu nick, detectar puntos falsos y moderar el chat.
- **Wiki del clan:** las funciones opcionales de arriba.

La base para todo es **tu consentimiento**. No se usan para nada más.

## Quién puede verlos

| Quién | Qué ve |
|---|---|
| **Tú** | Todo lo tuyo, desde la app |
| **Miembros aceptados del clan** | Tu nick; si estás en el juego o en la app y cuándo se te vio por última vez; tu rango y desde cuándo eres miembro; tu perfil (salvajes, entrenadores, número de especies, minutos y días jugados, misiones, lo que tienes y llevas puesto, podios); tus mensajes y reacciones del chat; el equipo que registraste en un torneo, cuando el torneo empieza. Tus **puntos y tu puesto** solo si participas en el ranking. Nunca tu saldo de LoboCoins ni tus logros |
| **Administradores del clan** | Lo anterior y, además: la lista de nicks con el mod (versión, primera y última vez, si están en el clan, bloqueos, puntos y ritmo de puntos), el registro de conexiones, el registro del chat y el registro de lo que hace cada administrador. Reciben avisos en un chat privado de **Telegram** cuando aparece un nick nuevo, alguien pide entrar al chat, un nick se usa desde otra instalación o el ritmo de puntos es raro |
| **Cualquiera (público)** | **De quien ha aceptado la política:** tu nick, puntos, salvajes, entrenadores vencidos y la última especie, en el ranking total, semanal y mensual y en los podios guardados. Se publica en `lobosmon.es` y lo enseña el bot del clan en **Discord**. Sin aceptarla, o al retirar el consentimiento, no sales en ninguno |
| **Quien tenga el enlace** | Una imagen o un vídeo que subas al chat se sirve por una dirección difícil de adivinar, sin pedir contraseña. La cara de tu skin se sirve por una dirección que lleva tu nick |

La lista de conectados no se da a nadie que no sea miembro aceptado del clan e identificado, salvo al bot del clan y a
los administradores.

El chat del clan **no se reenvía a Discord**: el «puente» que hubo en pruebas está retirado. Si algún día volviera, se
avisaría con una versión nueva de esta política, que tendrías que aceptar otra vez.

## Dónde se guardan

- **Cloudflare** (Workers y Durable Objects): presencia, registro, puntos, ranking, chat, monedas, logros y torneos.
  Cloudflare es una red mundial y no hay fijada una región: los datos pueden quedar fuera de la Unión Europea.
- **Servidor propio del clan** (`lobosmon.es`): la app, las imágenes y vídeos del chat, las caras, las sesiones de la
  app y los datos de las funciones opcionales de la wiki. El servidor está en Francia (París). Como cualquier servidor web,
  anota en su registro de accesos la IP de cada petición; no se cruza con tu nick ni se usa para nada más.
- **Telegram** y **Discord** reciben lo que se ha dicho arriba (avisos a administradores; ranking de quien ha aceptado la política).
- Para pintar la cara de jugadores que no tienen el mod, el servidor pide a **Mojang** la skin de ese nick. El
  buscador de GIF del chat envía a **Tenor (Google)** lo que escribes en el buscador, no tu nick.

## Cuánto se conservan

Una tarea automática diaria borra lo antiguo, haya o no actividad. Los plazos son fijos:

| Dato | Plazo |
|---|---|
| Que estás conectado | Unos **3 minutos** sin señal del mod; la sesión se da por cerrada a los 5 minutos y medio |
| Identificador de los Pokémon debilitados | **24 horas** |
| Huella de IP de nicks nuevos | **24 horas** |
| Registro de conexiones (entrada y salida) | **30 días** |
| Mensajes del chat, su registro y las notas privadas | **30 días** |
| Imágenes y vídeos subidos al chat | **30 días** |
| Solicitud de entrada al chat sin contestar | **30 días** |
| Detalle de caza (última especie, ritmo por día, listas de la semana) | **30 días** sin cazar; los totales se quedan |
| Registro de acciones de administradores | **90 días** |
| Sesión de la app | **12 horas** |
| Podios guardados de semanas y meses | **2 años** |
| Torneos acabados | **12 meses** desde que se crearon |
| Tu ficha (puntos, totales, especies distintas, monedas, armario, logros, amigos, pertenencia al clan) | Mientras uses el mod. **12 meses sin actividad → se borra todo** |
| Si retiras el consentimiento sin pedir el borrado | Se deja de guardar al momento; lo guardado se borra a los **30 días** |
| Datos anteriores a esta política de quien no la acepte | Se borran a los **90 días** del primer día de limpieza automática |
| Avistamientos recién enviados, con tu huella y el día | **24 a 48 horas**, hasta que pasan a los totales |
| Tu huella por especie y bioma (para contar jugadores distintos) | **30 días** desde la última vez que la viste ahí |
| Totales de avistamientos por especie y bioma | No llevan jugador: se quedan |
| Recolector ampliado: tu huella por parada o personaje visto | **12 meses** desde la última vez |
| Cara subida | **12 meses** sin entrar al juego |

Una excepción: si un administrador **bloquea** un nick por trampas o abuso, el bloqueo (nick, motivo y fecha) se
conserva aunque se borre todo lo demás; si no, bastaría con borrarse para saltárselo.

## Cómo retirar el consentimiento y borrar tus datos

Desde los **ajustes del mod**, sin intermediarios:

- **Dejar de aparecer en el ranking:** retira el consentimiento (el mod queda desactivado). Desapareces al momento, también de los podios guardados.
- **Retirar el consentimiento:** el mod deja de enviar datos y el servidor deja de guardarlos al momento. Sales de la
  lista de conectados y del chat. Lo ya guardado se borra a los 30 días, o antes si pides el borrado.
- **Borrar mis datos:** el mod llama a `POST /privacidad/borrar` y el servidor del clan borra en el acto todo lo tuyo:
  registro, identificador de instalación, puntos, tiempo de juego, especies y entrenadores, monedas, armario, logros
  y trofeos, pertenencia y solicitudes, amigos, notas, tus mensajes y reacciones del chat, tus conexiones, tu sitio en
  podios y torneos (en un torneo ya jugado tu nick se cambia por un alias y se borra tu equipo) y tu consentimiento.
  De las agendas y notas de otros jugadores se quita tu nick. Lo que **otra persona** haya escrito sobre ti en el chat
  no se edita (salvo la mención `@TuNick`); caduca a los 30 días como el resto del chat.
  El mismo botón pide también el borrado en el servidor propio del clan (`POST /media/api/privacidad/borrar`): tu
  cara, las imágenes y vídeos que subiste, tu huella en avistamientos y en el recolector, y tus sesiones de la app.
  Para eso hace falta que seas miembro aceptado del clan (si no lo eres, ese servidor no tiene nada tuyo que haya
  llegado por el mod). Si esa parte falla, pídelo por Discord: **xelar88** (si lo buscas por nombre, Rosado).

Si no puedes usar el mod, o quieres saber qué hay guardado sobre ti, corregirlo o borrarlo, escribe a **Discord: **xelar88** (si lo buscas por nombre, Rosado)**
desde donde podamos comprobar que el nick es tuyo. Si crees que no hemos respetado tus derechos puedes reclamar ante
la Agencia Española de Protección de Datos (aepd.es).

## Menores

El mod no pregunta la edad y no puede comprobarla. Si tienes menos de 14 años, quien debe aceptar esta política es tu
padre, tu madre o tu tutor. Si nos avisan de que un menor la ha aceptado sin ese permiso, borramos sus datos.

## Cambios de esta política

Cada versión lleva número y fecha. Si un cambio afecta a qué se recoge, para qué o quién lo ve, se sube la versión y
el mod **vuelve a pedirte que la aceptes** y, mientras no lo hagas, no envía nada más.
Los cambios que solo aclaran el texto no cambian el número.

| Versión | Fecha | Cambios |
|---|---|---|
| 1 | 3 de diciembre de 2026 | Primera versión |
