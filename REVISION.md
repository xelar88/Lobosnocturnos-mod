# Lobos Nocturnos: guía para revisar el sistema

Este documento explica qué hace cada pieza del sistema, qué datos salen a internet y qué se guarda en cada sitio. También explica lo que **no se ve leyendo solo el mod**: el worker, el servidor de medios y la web remota.

- La política de privacidad que acepta el jugador está en [`PRIVACIDAD.md`](PRIVACIDAD.md). Es la misma que se publica en `https://lobosmon.es/privacidad`.
- Lo que cambió tras la primera revisión externa está resumido en la sección 10.

## Piezas del sistema

| Pieza | Dónde | ¿En este repo? |
|---|---|---|
| **Mod** (jar, cliente Fabric 1.21.1) | En el PC del jugador | Sí: `mod/` |
| **Página del chat sellado** | Dentro del jar | Sí: `mod/assets/lobosnocturnos/chat/` |
| **Worker `lobos-clan`** | Cloudflare Workers + Durable Object (SQLite) | Sí: `worker/worker.js` |
| **Web remota** (app) | `https://lobosmon.es/app/v2/`, se abre dentro del navegador del mod | No (se describe abajo) |
| **Servidor de medios** (`media.py`, aiohttp detrás de nginx) | Un VPS | No (se describe abajo) |

**El jar del mod:**

- Va ofuscado solo con renombrado de ProGuard (`-dontshrink`, `-dontoptimize`).
- Para comparar el jar con este código está `verificacion/lobosnocturnos-6.1.0.jar.map`.
- El SHA-256 del jar está en `README.md`.
- `mod/assets/lobosnocturnos/chat/manifiesto.json` lleva el sha256 de cada archivo de la página sellada.

## Índice

1. Resumen: red y disco del mod
2. Mod, paquete por paquete
3. Puente JS ↔ juego (API 2)
4. Chat sellado (6.1.0) y sus garantías
5. Reglas remotas firmadas
6. Worker (`worker/worker.js`)
7. Servidor de medios (no está en el repo)
8. Web remota (no está en el repo)
9. Flujo de datos y qué puede ver el dueño
10. Cambios tras la revisión del 3 de diciembre de 2026

---

## 1. Resumen: red y disco del mod

### Hosts a los que se conecta el mod

| Host | Para qué | Archivos |
|---|---|---|
| `lobos-clan.lobosnocturnos.workers.dev` (HTTPS) | Privacidad (aceptar, retirar, borrar), presencia, alta, salida, puntos, barra lateral, billetes y permisos, reglas | `chat/Presencia.java`, `chat/Puntos.java`, `chat/Pestanas.java`, `chat/Medios.java`, `reglas/Cargador.java` |
| `lobos-clan.lobosnocturnos.workers.dev` (WSS `/chat`) | Chat del clan | `chat/ConexionClan.java` |
| `lobosmon.es` | Subidas, caras, avistamientos, lugares, paquete de aspecto, medios del chat y la app web | `chat/Medios.java`, `chat/MiCara.java`, `chat/Avistamientos.java`, `chat/Lugares.java`, `chat/Aspecto.java`, `app/Servidor.java`, `app/PantallaApp.java` |
| Mojang | Skin de un jugador por su nick, con la misma consulta de perfiles que usa Minecraft | `chat/Caras.java` |
| `minotar.net`, `mc-heads.net` (terceros) | Cara de un jugador por su nick, solo si Mojang no da nada | `chat/Caras.java` |
| Servidor de descargas de MCEF | La primera vez, MCEF (no el mod) descarga Chromium | `assets/lobosnocturnos/MCEF-LICENCIA.txt` |

Notas:

- **`chat.lobosnocturnos.invalid` no es un host real.** `.invalid` nunca resuelve: el propio mod contesta a ese host dentro de su navegador.
- **Una sola condición para enviar.** `nucleo/Privacidad.puedeEnviar()` es verdadero solo si el jugador ha aceptado la política de privacidad vigente (`Privacidad.VERSION`) **y** está conectado a Diosesmon (`Presencia.enDiosesmon`). Sin las dos cosas:
  - no hay ping, alta, puntos, barra lateral ni WebSocket del clan (`Presencia.miNombre()` devuelve null);
  - no se piden billetes ni permisos (`Medios.pedirWebToken`, `billeteNuevo`, `permisoMedia`), no se sube nada y no se bajan reglas, medios ni caras de otros jugadores (`reglas/Cargador`, `app/Servidor.traer`, `chat/Caras.pedir` y `Caras.http`, `chat/MiCara`);
  - la app no se abre (`app/PantallaApp.abrir`).
- **Al salir de Diosesmon o retirar el consentimiento** se tiran los billetes y permisos que hubiera en memoria y se cierra el navegador (`arranque/Entradas.privacidad`, que llama a `Medios.olvidarTodo` y a `PantallaApp.cerrarNavegador`).
- **Lo primero que se manda es la propia aceptación:** `POST /privacidad` con el nick, la firma de la instalación, la versión de la política y `ranking:true` (aceptar incluye aparecer en el ranking del clan; la pantalla lo dice antes de aceptar).
- **`minotar.net` y `mc-heads.net` son terceros.** Reciben el nick del jugador cuya cara se va a pintar y, como cualquier servidor web, la IP de quien pide. Solo se consultan con la política aceptada y en Diosesmon. La consulta a Mojang, que hace la API de perfiles del propio Minecraft, lleva la misma condición (`Caras.pedir`).
- **El navegador del mod solo llega a una lista cerrada de destinos** (`app/Sellado.permitida`). El detalle está en la sección 3.

### Lo que guarda en disco

Todo se escribe de forma atómica (`nucleo/Almacen.java`).

| Archivo | Contenido |
|---|---|
| `config/lobosnocturnos.json` | Preferencias (`nucleo/Preferencias.java`). Incluye el consentimiento: `privacidadAceptada`, `rankingParticipa` y `avistamientosConsentidos`. |
| `config/lobosnocturnos-firma.txt` | Secreto de la instalación: 16 bytes aleatorios en hex. Identifica este PC ante el worker. |
| `config/lobosnocturnos-historial.json` | Susurros y alianza **en local**, en texto plano. Se borra lo de más de 3 días (`chat/Bandeja.java`). |
| `config/lobosnocturnos-menu.json` | Caché de la barra lateral |
| `config/lobosnocturnos-reglas.json` | Caché del sobre firmado de reglas |
| `config/lobosnocturnos-aspecto/` | Paquete de aspecto validado (dos últimas versiones) |
| `.minecraft/lobosnocturnos-cache/media/` | Caché de medios del chat (256 MB como máximo) |
| `config/lobosnocturnos_criadores*.json` y `config/lobosnocturnos_criadores/` | PC y crianza: ajustes, volcado del PC, capturas conocidas y registro de 14 días. **Solo local.** |

Además, el autodiagnóstico lee `logs/latest.log` (`nucleo/Diagnostico.java`). El resultado solo se muestra en Ajustes: no sale a la red.

---

## 2. Mod, paquete por paquete

Rutas relativas a `mod/com/lobosnocturnos/`.

### `arranque`

**`LobosNocturnos.java`**

- Arranca, en orden: preferencias, reglas, bandeja, presencia, teclas, comandos y puente. Cada parte va dentro de su propio try.
- Lee el chat con dos ganchos:
  - `ALLOW_GAME`, que puede ocultar líneas;
  - `ALLOW_CHAT`, donde los mensajes de tipo `msg_command_*` se tratan como susurro **por el tipo, no por el texto**.
- Al entrar en Diosesmon con la política aceptada: ping, cara, WebSocket del clan, pestañas y reglas. En otro servidor o en un mundo propio no se envía nada.
- Al salir: guarda, hace `/leave` (solo si en esa sesión llegó a hacer ping), cierra el WebSocket y olvida los permisos.
- Registra la pantalla nativa de confirmación de comandos (`PantallaConfirmar.registrar`).

**`Entradas.java`**

- Abre la app y sus secciones (tecla o comando). Todas pasan por `PantallaApp.abrir`.
- En cada tick comprueba `Privacidad.puedeEnviar()`. Si deja de cumplirse, tira billetes y permisos y cierra el navegador.
- La primera vez que el mod iría a enviar algo en Diosesmon sin política aceptada (unos segundos después de entrar y sin otra pantalla abierta) abre la pantalla nativa de privacidad. Si el jugador ya dijo que no, solo sale una línea en el chat.

**`Teclas.java`**

| Tecla | Por defecto | Qué hace |
|---|---|---|
| `key.lobosnocturnos.abrir` | Z | Abre la app (solo en Diosesmon y con la política aceptada) |
| `key.lobosnocturnos.wiki` | Inicio | Abre la wiki (con las mismas condiciones) |
| `key.lobosnocturnos.responder` | sin asignar | Responde al último susurro |
| `key.lobosnocturnos.aceptartp` | sin asignar | Pulsa el botón «Sí» del aviso vivo (TP o raid) |
| `key.lobosnocturnos.rechazartp` | sin asignar | Pulsa el botón «No» del aviso vivo |

**`Comandos.java`** (solo de cliente)

- `/lobos`
- `/lobos ajustes`
- `/lobos perfil [nick]`
- `/lobos rendimiento [log]`
- `/lobos <sección>`

### `chat`

**Lectura y respuesta en el chat del juego**

- `LectorChat`: limpia cada línea (colores, controles, caracteres invisibles) y la pasa al motor de reglas.
- `SalidaJuego`: aplica lo que deciden las reglas (bandeja, avisos, eventos, comandos).
- `Bandeja`: guarda las conversaciones.
- `Envio`: es **el punto que manda comandos como si los escribiera el jugador** (`Envio.comando`). La única excepción es el comando de AFK, que sale desde `nucleo/Afk.java`.
  - Plantillas fijas: `msg`, `clan chat`, `tpa`, `tpaccept`, `tpcancel`.
  - Como mucho 256 caracteres, y el texto de un mensaje nunca empieza por `/`.
  - Quién puede pedir un comando y cuándo se confirma en pantalla está en la sección 3.
- `SolicitudesTp`: gestiona las peticiones de TP.

**Avisos y premios**

- `Avisador` y `AvisosHud`: avisos en pantalla, con cuenta atrás, teclas y sonido.
- `Premios`: muestra los premios que vienen de `/ping` y `/kill`.

**Clan y presencia**

- `Clan`: lee el marcador lateral para saber si eres del clan. Es solo informativo.
- `Presencia`. Todo exige política aceptada y estar en Diosesmon:
  - POST `/privacidad` con `{version, ranking}` antes del primer ping y cada vez que cambia (`asegurarPrivacidad`);
  - POST `/ping` cada 60 s con `{name, ver, enClan, firma}`;
  - POST `/alta` una vez por sesión;
  - POST `/leave` al salir;
  - POST `/privacidad` con versión 0 al retirar el consentimiento (`retirarPrivacidad`) y, al pedir el borrado (`pedirBorrado`), primero el borrado en el servidor de medios (`Medios.borrarEnMedios`) y después POST `/privacidad/borrar` al worker.
- `Puntos`: POST `/kill` cuando debilitas un salvaje en tu combate o ganas a un NPC (mixins de Cobblemon). Manda `{name, pokemon, id, nivel, firma}`. Sin política aceptada o fuera de Diosesmon no manda nada.
- `Pestanas`: GET `/menu` con nick y firma en cabeceras, nunca en la URL.

**Medios y caras**

- `Medios`. Cada petición pasa antes por `Privacidad.puedeEnviar()`, y `olvidarTodo()` tira lo que haya en memoria:
  - POST `/web-token` (billete de un solo uso de 60 s y permiso `avist`);
  - POST `/media-token` (permiso `media` de 10 min);
  - POST `/media/subir`, con el archivo que **el jugador elige** en el selector del sistema;
  - POST `/media/api/privacidad/borrar` con el permiso `media`, cuando el jugador pulsa «Borrar mis datos» (`borrarEnMedios`).
- `MiCara`: sube la cabeza de **tu propia** skin (PNG de 64×64) a `/media/api/cara`.
- `Caras`: cabezas de los demás. Las busca primero en local (tu skin y la lista del tabulador), luego en Mojang y, si Mojang no da nada, en `minotar.net` o `mc-heads.net`. Estos dos son terceros: reciben el nick de ese jugador. Ni Mojang ni ellos se consultan sin la política aceptada o fuera de Diosesmon.

**Avistamientos y lugares**

- `Avistamientos`: **apagados de serie**, también para quien traía una configuración antigua con el interruptor encendido.
  - Solo envían si se cumplen las cuatro condiciones de `Avistamientos.permitido`: interruptor encendido, aviso de esta versión aceptado (`avistamientosConsentidos`), política de privacidad aceptada y conexión a Diosesmon.
  - Al encenderlos en Ajustes › Recolector sale una pantalla nativa (`ajustes/PantallaAvistamientos.java`) que enumera lo que se envía. Es la misma lista del código (`Avistamientos.CAMPOS`).
  - De cada salvaje sin dueño a 64 bloques o menos se envía **exactamente esto** (`Avistamientos.ficha`):

    | Clave | Campo |
    |---|---|
    | `e` | Especie |
    | `f` | Forma, solo si no es la normal |
    | `n` | Nivel |
    | `b` | Bioma |
    | `d` | Dimensión |
    | `y` | Franja de altura de 16 bloques, no la altura exacta |
    | `c` | Si tiene cielo abierto encima |
    | `h` | Momento del día: amanecer, día, atardecer o noche |
    | `t` | Lluvia o tormenta, si la hay |

  - **No se envían** coordenadas, la posición del jugador, la altura exacta, si es shiny ni sus aspectos. Un shiny se anota como uno más de su especie.
  - **Los jefes y los no capturables se saltan enteros** (`isUncatchable`): no se anota nada de ellos.
  - Van por lotes (25 fichas o cada 5 minutos) a `lobosmon.es/media/api/avistamientos`, no al worker. El envío lleva el permiso del jugador, así que el servidor sabe de qué nick viene.
  - Si se apagan, se retira el consentimiento o se sale de Diosesmon, lo anotado y no enviado se descarta.
- `Lugares` (recolector ampliado): **apagado de serie** (Ajustes › Recolector).
  - Qué se busca y en qué dimensiones lo dice el servidor (`/media/api/lugares/reglas`). Sin reglas, o con `activo: false`, no se mira nada.
  - Si está activo, manda el tipo, el nombre y **las coordenadas de paradas y NPC** del servidor, por lotes y con el permiso del jugador. No manda la posición del jugador, aunque una parada vista implica que pasó cerca.
  - Exige política aceptada y Diosesmon, como todo lo demás.

**Chat sellado** (detalle en la sección 4)

- `ConexionClan`: WebSocket del clan, abierto por Java.
  - Saluda con `{t:'hola', cliente:'mod', v:2, name, firma}`.
  - Latido cada 20 s.
  - Solo deja pasar a la página estos tipos: `msg, reac, leido, hist, miembros, nota, nota-leida, notas, amigos, perfil, ping`.
- `Aspecto` y `HojaAspecto`: paquete de aspecto.

### `app` (navegador MCEF)

- `PantallaApp`: el «receptor».
  - `PantallaApp.abrir` es **la única puerta** de la app (tecla Z, Inicio, `/lobos` y enlaces internos). Fuera de Diosesmon no abre nada ni pide ningún billete: solo avisa de que la app solo está disponible en Diosesmon. Sin política aceptada abre antes la pantalla de privacidad.
  - Barra nativa y navegador a pantalla completa.
  - `#/chat…` va a la página sellada; lo demás, a `lobosmon.es/entrar?b=…`.
- `PantallaPrivacidad`: pantalla nativa de privacidad. Aceptar la política es obligatorio: sin aceptarla (o tras retirarla) el mod queda apagado entero —ni tick de clan, reglas, avistamientos o PC, ni HUD, ni lectura del chat, ni teclas salvo la de abrir, que lleva a esta pantalla— (`arranque/LobosNocturnos.java`, `arranque/Entradas.abrir`, `arranque/Teclas.tick`, `criadores/CriaClient`).
  - Enumera lo que se envía, enlaza la política completa y ofrece aceptar o no aceptar.
  - La pantalla avisa de que aceptar incluye aparecer en el ranking de puntos del clan, que es público. No hay casilla aparte: es condición de uso del mod, igual que la política.
  - Después, desde Ajustes › General › Privacidad, se puede retirar el permiso (con eso se sale también del ranking) y borrar los datos. «Borrar mis datos» pide el borrado en el servidor de medios y en el worker.
- `PantallaConfirmar`: pantalla nativa que enseña el comando exacto que pide una página (sección 3).
- `Navegador` y `LienzoCef`: un único navegador MCEF. Se oculta al cerrar la pantalla y se destruye tras 10 min sin usar. Mientras está oculto, la página no puede pedir nada al puente ni recibe eventos (sección 3). Al salir de Diosesmon o retirar el consentimiento se cierra del todo.
- `Puente`: instala `window.lobosQuery` y filtra navegaciones y recursos.
  - Rechaza peticiones que no vengan del navegador del mod.
  - Con la pantalla de la app cerrada contesta `denegado` antes de pasar nada al despacho (`OpsSesion.siCerrada`).
  - Solo navega a `lobosmon.es` o al host sellado.
  - Cancela cualquier petición de recursos a un destino que no esté en `Sellado.permitida` (sección 3).
  - Cualquier otro enlace se ofrece fuera, en el navegador del sistema, con confirmación.
  - Corta las ventanas emergentes.
- `Sellado`, `Servidor` y `RespuestaCef`: contestan al host sellado (sección 4). `Sellado` lleva además la lista blanca de destinos del navegador.
- MCEF 2.1.6 (CinemaMod, LGPL-2.1) va sin modificar dentro del jar.

### `puente`

API entre JS y el juego. Ver la sección 3.

### `reglas`

Reglas remotas firmadas. Ver la sección 5.

### `criadores` (requiere Cobblemon 1.7 o superior)

Es una capa sobre el PC de Cobblemon:

- buscador con consultas (`5x31`, `tipo:`, `nat:`…);
- filtros, búsquedas guardadas, organizar y ordenar;
- deshacer;
- cajas bloqueadas;
- insignias de IVs;
- sombras de las especies que faltan;
- mapa de cajas del clan;
- Centro de crianza con planificador y visitas guiadas.

**Lo único que manda al servidor** son los mismos paquetes que al arrastrar en el PC: mover, intercambiar y renombrar caja.

- Solo lo hace con el PC abierto.
- Antes enseña una vista previa y pide confirmación.
- Nunca toca el equipo ni las cajas bloqueadas.
- **Nunca libera Pokémon.**

**Ritmo fijo** (`criadores/Cadencia.java`, con la cifra acordada con el revisor):

- Los tres paquetes (`MovePCPokemonPacket`, `SwapPCPokemonPacket` y `RequestRenamePCBoxPacket`) salen solo por `Cadencia.enviar`, desde `Motor.java`.
- Entre un movimiento y el siguiente paquete pasan **600 ms como mínimo** (`MOVIMIENTO_MS`).
- Los nombres de caja van **de uno en uno, con 1000 ms** antes y después (`NOMBRE_MS`).
- Sale un paquete por turno (`POR_TURNO = 1`). Se mide con el reloj real, no con ticks, así que nunca salen dos en el mismo tick.
- Son constantes del código. Los campos antiguos de la configuración (`movimientosPorLote`, `pausaTicks` y `autoColocar`) se pisan al cargar con `Config.ritmoFijo`, y ningún ajuste, plantilla ni petición de la web acelera el ritmo.

**Nada automático al abrir el PC.** `Nuevos.alAbrir` solo cuenta las capturas nuevas para el botón. Toda colocación empieza con un clic del jugador y se cancela con Esc.

**Solo el PC normal** (`criadores/PcNormal.java`):

- El organizador se engancha solo a la pantalla `PCGUI` de Cobblemon creada con la `PCGUIConfiguration` por defecto: sin `selectOverride`, con equipo, con las funciones de salida y de selección de Cobblemon, y con un PC que el cliente tenga registrado como del jugador.
- En un PC en modo selección (Guardería, Fusiones, pasto o el de otro mod) no pone botones, no lee y no mueve nada.
- Ante cualquier duda o error, la pantalla no se toma por PC normal.

No usa la red.

### `nucleo` y `ajustes`

- Preferencias.
- `Privacidad`: el consentimiento (`VERSION`, `aceptada()`, `ranking()` y `puedeEnviar()`).
- AFK: manda el comando que el jugador tiene configurado en Ajustes (`afk` de serie). No evita el kick.
- Medidor de rendimiento.
- Diagnóstico.
- `PulsoWeb`: sin latido de la web, no se oculta nada del chat de Minecraft.
- Ajustes es nativo y funciona aunque la web no cargue. Tiene cuatro apartados: Avisos, PC, Recolector y General (con Privacidad dentro).
- Las otras pantallas nativas son la de privacidad, el aviso de avistamientos y la confirmación de comandos.

---

## 3. Puente JS ↔ juego (API 2)

- **Formato** (`puente/Sobre.java`): `{v:2, id, op, args}`, 8 KB como máximo. Los errores son códigos cerrados.
- **Papeles** (`puente/Permisos.java`). Se exige https, host exacto, puerto por defecto, sin user-info, y que la ruta no lleve `%`, `\`, `;` ni segmentos `.` o `..`.
  - **APP**: marco principal de `https://lobosmon.es/app/v2/…` (o `/app2/…`).
  - **LECTURA**: la app dentro de un iframe. Solo puede usar `capacidades`, `sesion.yo` y `cara`.
  - **CHAT**: marco principal de `https://chat.lobosnocturnos.invalid/chat/…`.
  - **NINGUNO**: cualquier otra cosa.
- **Efectos de cada operación:**
  - **L** lee.
  - **R** cambia el estado del mod. Exige marco principal.
  - **S** manda algo al servidor. Exige además **un clic o una tecla del jugador sobre la app en los últimos 2 s, que no se haya usado ya**.
- Todo tiene límites de ritmo (`puente/Ritmo.java`).

### Con la app cerrada no se lee nada

- Con la pantalla de la app cerrada, el puente rechaza **todas** las operaciones, también las de lectura, con el error `denegado`. Lo comprueban dos sitios: `app/Puente.onQuery` (con `OpsSesion.siCerrada`) y `Despacho.negado`.
- Solo quedan dos operaciones, que no devuelven datos del jugador ni del juego: `capacidades` y `juego.lista` (`OpsSesion.SIN_PANTALLA`).
- `puente/Eventos` no emite nada hacia la página con la app cerrada. Lo que llega mientras tanto espera en una cola con topes y sale al volver a abrirla.
- El navegador sigue vivo hasta 10 minutos para abrir rápido. En ese tiempo la página no puede leer PC, equipo, inventario, historial, lista de jugadores ni eventos.

### El gesto se consume

- El gesto es un clic o una tecla del jugador sobre la app (`OpsSesion.marcarGesto`) y vale 2 s (`Despacho.GESTO_MS`).
- **Un gesto vale para una sola operación S.** Al dejar pasar la operación, `Despacho.gastarGesto` apunta ese gesto como usado y el mismo clic ya no sirve para otra. Si la operación la paró el límite de ritmo, el gesto no se gasta.
- El gesto solo dice que el jugador ha hecho algo, no qué. Por eso los comandos que pide la página remota llevan además la confirmación que sigue.

### Comandos pedidos por una página: confirmación nativa

Código: `puente/Confirmacion.java` y `app/PantallaConfirmar.java`. `capacidades` lo anuncia con el rasgo `confirmacion.nativa`.

- **Página remota (APP).** Todo comando que pida (`regla.enviar`, `regla.accion` con comando, `chat.enviar` y `chat.tp`) abre una pantalla de Minecraft con el **comando exacto y entero**, tal como se va a mandar. La página no la pinta, no la ve y no puede pulsarla.
  - Solo el clic del jugador en «Enviar» lo manda. Ninguna tecla acepta.
  - «Enviar» tarda 0,8 s en activarse, para que un clic que iba a la web no acepte sin querer.
  - Esc, «Cancelar», quitar la pantalla o 30 s sin decidir lo cancelan. La operación contesta entonces con el error `cancelado`.
  - Solo hay una confirmación pendiente a la vez. Mientras hay una, las demás se rechazan.
  - Se rechaza el comando que no se pueda enseñar literal: con `§`, con caracteres de control o de formato (marcas de dirección, ancho cero), con espacios que no sean el normal, o con barra o espacios en los extremos (`Confirmacion.ilegible`).
  - Al aceptar se manda ese mismo texto. En las reglas se comprueba otra vez que el comando resuelto sigue siendo el que se enseñó (`Reglas.enviarWeb` con el comando esperado).
- **Página sellada (CHAT), que va dentro del jar.** Manda sin confirmación solo lo de una lista fija (`Confirmacion.DIRECTO`): `msg <nick> …`, `r …`, `clan chat …`, `tpa <nick>`, `tpaccept <nick>`, `tpcancel [nick]` y `raids accept [nombre]`, y los diez comandos fijos, sin argumentos, de la vista Funciones: `heal`, `feed`, `pokeheal`, `repair`, `repair all`, `back`, `hat`, `enderchest`, `nv` y `hatch` (coincidencia exacta de la cadena completa). Cualquier otro comando se confirma igual que el de la remota.
- **Funciones va sellada.** La vista Funciones (`#/funciones`) viaja dentro del jar, en la misma página sellada que el chat (`mod/assets/lobosnocturnos/chat/js/vistas/funciones.js`): sus botones no los puede cambiar la web. Cuando la página remota va a `#/funciones`, el mod cambia a la sellada (`Sellado.rutaSellada`, rasgo `funciones.selladas`). Cada comando sigue gastando un gesto del jugador. `p member add/promote` y los pagos siguen sin mandarse: solo se enseña el texto. El botón de AFK manda el comando de AFK que el propio jugador tiene configurado en Ajustes.
- **Comandos sensibles: nunca por la web ni por un botón.** `reglas/Plantilla.sensible` marca los que conceden permisos (protecciones, terrenos, rangos), mueven dinero u objetos o destruyen algo. Entran, por ejemplo, `p …`, `claim`, `trust`, `lp`, `op`, `pay`, `trade`, `gts`, `sell`, `give`, `release`, `sethome`, `delhome` y todo `clan …` salvo `clan chat`. Con ellos:
  - `reglas/Validador` apaga su `web:true`, diga lo que diga el documento firmado;
  - `reglas/Reglas` (`enviarWeb` y `mirarAccion`) los rechaza otra vez con el comando ya resuelto;
  - solo los puede teclear el jugador.
- **Una excepción sin pantalla:** la operación `afk` manda el comando de AFK que el jugador tiene escrito en sus Ajustes. La página no elige ese texto, y la operación sigue exigiendo gesto.

### Operaciones principales

**`OpsSesion`**

- `capacidades`
- `sesion.yo`: nick, uuid, versión y tipo de servidor, sin IP.
- `eventos {desde}`
- `sesion.renovar`
- `app.cerrar`
- `abrir`: los enlaces externos se abren con confirmación.
- `juego.lista`, `juego.vivo`, `juego.viendo`

**`OpsChat`**

- `chat.estado`, `chat.historial`
- `chat.leido`, `chat.abrir`, `chat.borrar`
- `chat.preparar` (rev 2): deja escrito **texto normal** en el chat del juego. Lo envía el jugador con Enter. **Nunca un comando:** rechaza todo lo que empiece por `/` o por un carácter que lo parezca, también tras espacios (`Confirmacion.textoChat`). No se puede dejar preparado `/pay` ni ningún otro comando, lo pida la web remota o la página sellada.
- `chat.enviar`: susurros y alianza. Desde la página remota, con confirmación nativa.
- `chat.tp`: pedir, aceptar, rechazar o cancelar un TP. Desde la página remota, con confirmación nativa.
- `chat.adjuntar`
- `juego.jugadores`: la lista del tabulador.
- `aviso`

**`OpsApp`**

- `barra`, `juego.capas`
- `cara`
- `afk`, `afk.estado`
- `bienvenida.*`

**`OpsReglas`**

- `reglas.estado`
- `regla.accion`: pulsa un botón que el mod puso al leer una línea. Lleva solo `{inst, boton}`: el comando lo fijó el mod, no la página.
- `regla.enviar`: solo comandos `web:true` del documento firmado, con argumentos tipados, y nunca uno sensible.
- Desde la página remota, las dos pasan por la confirmación nativa cuando acaban en un comando.

**`OpsEquipo`, `OpsInventario` y `OpsPc`**

- `equipo.leer`: los seis del equipo, con especie, forma, nivel, shiny, habilidad, objeto, naturaleza, movimientos, IVs y EVs.
- `inventario.leer`: los objetos del inventario del jugador (hueco, id, cantidad y los datos visibles del objeto).
- `pc.leer`: el equipo y las cajas del PC que el cliente conoce, con especie, forma, nivel, sexo, shiny, naturaleza, habilidad e IVs. Si el PC no se ha abierto en esa sesión, solo va el equipo.
- Son de solo lectura y solo para APP, es decir, para el marco principal de `https://lobosmon.es/app/v2/…`.
- **Estos datos sí llegan a la página remota**, igual que el historial de alianza (`chat.historial`) y la lista de jugadores (`juego.jugadores`):
  - **Cuándo puede leerlos:** solo con la app abierta y a la vista, en Diosesmon y con la política aceptada. Al cerrar la app dejan de estar disponibles en el acto.
  - **A dónde puede enviarlos:** solo a los destinos de la lista blanca que sigue, es decir, a nuestros hosts.
  - **Lo que el jar no controla:** la página es código nuestro servido desde `lobosmon.es`, y el jar no decide qué hace ese servidor con lo que recibe. Lo que hace hoy está en las secciones 7 y 8.

### A qué destinos llega el navegador del mod

Código: `app/Sellado.permitida`, `app/Sellado.quien` y `app/Puente.recursos`.

- La lista blanca es cerrada:
  - `https://lobosmon.es/…`, con el puerto por defecto, sin subdominios y sin usuario en la URL;
  - `wss://lobosmon.es/…`, el mismo host por WebSocket (lo usa el museo de la app);
  - `wss://lobos-clan.lobosnocturnos.workers.dev/chat`, el WebSocket del clan de la app remota (solo `wss` y solo `/chat`);
  - `data:`, `blob:`, `about:blank` y `about:srcdoc`, que no salen a la red;
  - el host sellado, que contesta el propio mod.
- Todo lo demás se cancela antes de salir, lo pida quien lo pida: `fetch`, XHR, imagen, hoja de estilo, marco, formulario o navegación.
- La página sellada sigue sin poder pedir nada a ningún otro host (sección 4).

**Lo que hay que saber de `--disable-web-security`:**

- MCEF arranca Chromium con `--disable-web-security`. Lo pone MCEF al iniciarse, no este mod, y el mod no tiene una opción para quitarlo. MCEF va sin modificar dentro del jar.
- Con esa opción el navegador no aplica la política del mismo origen. Por eso el límite de destinos lo pone el filtro del jar y no el navegador.
- **Lo que no está garantizado desde el jar:** el filtro actúa sobre las peticiones de recursos que CEF pasa a `getResourceRequestHandler`. No hemos confirmado que la apertura de un WebSocket pase por ese filtro en esta versión de CEF. Si no pasa, el jar no impide por sí solo que la página remota abra un WebSocket a otro host.
- Ese caso se cubre además desde el servidor: las páginas de la app salen con una cabecera `Content-Security-Policy` cuyo `connect-src` solo admite el propio `lobosmon.es` y el WebSocket del worker. Es una defensa del servidor, que no se puede comprobar leyendo el jar (sección 7).

**`OpsClan`**

- `clan.estado` y `clan.enviar`: solo CHAT.
- `aspecto.leer`
- `aspecto.poner`: solo APP.
- `app.ir`: solo CHAT.

### Eventos

- `conexion, visible, combate, chat, tp, noleidos, adjunto, menu, ir, tpRespuesta, chatFallo, regla, lista, reglas, clan, clanEstado, aspecto`.
- Cada página tiene su propia cola.
- `clan`, `clanEstado`, `aspecto` y todo lo que viene de susurros van **solo a CHAT**.
- `noleidos` llega a APP con `susurros: 0`.

---

## 4. Chat sellado (6.1.0) y sus garantías

**Objetivo:** que nadie, tampoco el dueño del clan, pueda leer los susurros (`/msg`) de otros cambiando la web, el worker, el servidor de medios o las reglas firmadas. Para hacerlo haría falta repartir un jar nuevo, con otro SHA-256.

**Cómo funciona:**

1. El chat (clan, alianza, privados y TP) se sirve **desde el jar** en `https://chat.lobosnocturnos.invalid/chat/`. Ese host lo contesta el mod (`app/Sellado.java`).
2. **La página no tiene red.**
   - Su CSP es `default-src 'self'; connect-src 'self'; form-action 'none'; frame-src 'none'…`.
   - El mod cancela cualquier petición a otro host (`Sellado.quien`).
   - El script que genera la página falla si encuentra `fetch` absoluto, WebSocket, XHR, `sendBeacon` o URLs http(s).
3. **Solo hay cuatro rutas:**
   - `/chat/**`: el jar.
   - `/aspecto/**`: el paquete ya validado en disco.
   - `/cara/<nick>.png`: solo local.
   - `/media/<id>/…`: **solo lo que ya está en caché**. La página nunca provoca una descarga. El mod precarga los medios que citan los mensajes del clan.
4. **El WebSocket del clan lo abre el mod**, no la página.
5. **Qué es un susurro lo decide el jar.**
   - Se reconoce por el tipo de chat `msg_command_*` o por los patrones de `reglas/Susurro.java`.
   - Ante la duda **se toma como susurro**: toda línea que empiece por «Recibido de» o «Enviado a» lo es.
   - Si no se reconoce el nick, la línea no se guarda en ninguna parte ni va a la app.
6. **La web remota (APP) no recibe susurros:**
   - ni el texto;
   - ni con quién hablas;
   - ni cuántos no has leído;
   - ni su repetición en `eventos {desde}`.
   - `chat.historial` de susurros contesta con el error `sellado`.
7. **Los botones de un susurro:**
   - nunca mandan comandos;
   - las teclas Sí/No no los pulsan;
   - solo pueden abrir `#/chat/…` con el nick que leyó el jar.
8. **El tema no puede engañar sobre el destinatario.**
   - `css/sellado-final.css` va en `@layer sellado` con `!important` y siempre es la última hoja.
   - El compositor muestra «Para: Clan», «Para: Alianza» o «Para: <nick> (privado)» con colores y letra fijos.
   - El mod rechaza las hojas que traigan `@layer` o `@import`.
9. **Navegación:**
   - El host sellado no se puede cargar dentro de un iframe.
   - De la página sellada solo se sale cuando lo pide el mod, con un billete nuevo.

**Paquete de aspecto** (`chat/Aspecto.java` y `chat/HojaAspecto.java`):

- La app remota indica qué tema usar (`aspecto.poner`).
- El mod baja las hojas de `lobosmon.es/media/api/aspecto/…` con su permiso y rechaza la hoja entera si encuentra:
  - `@import`, `@layer`, `expression(` o `javascript:`;
  - `image-set(` o `src(`;
  - escapes CSS que oculten alguno de los anteriores;
  - cadenas o comentarios sin cerrar.
- Cada `url()` tiene que ser `data:image` o una ruta relativa dentro del paquete.
- Límites: 8 MB y 400 archivos.

**Límites conocidos:**

- El **servidor de Minecraft** ve los susurros, como siempre.
- Si el servidor cambia el formato del susurro, la línea se trata igualmente como privada, pero para mostrarla bien hace falta un jar nuevo.

---

## 5. Reglas remotas firmadas

**Qué son.** Un documento JSON que dice al mod cómo interpretar las líneas del chat del servidor (TP, raids, avisos…) sin tener que sacar un jar nuevo. El de serie está en `assets/lobosnocturnos/reglas-serie.json`.

**Firma.**

- Lo que baja de `/reglas` solo se acepta si lleva una firma **Ed25519** válida con la clave pública del jar (`reglas/Firma.java`).
- **La clave privada no está ni en el jar ni en el worker**: solo en el PC del mantenedor.
- Nunca se acepta una versión igual o más baja que la cargada.
- Tamaño máximo: 64 KB.

**Validación** (`reglas/Validador.java` y `reglas/Subconjunto.java`):

- Regex de un subconjunto seguro: ancladas, sin lookaround, sin referencias atrás, con tope de tamaño y de coste.
- Tipos cerrados.
- Cada regla tiene que pasar sus propias pruebas.
- Si se descarta más del 20 % de las reglas, se rechaza el documento entero.

**Lo que puede hacer un documento:**

- ocultar líneas;
- guardar en las conversaciones;
- llevar listas (de TP, de raids);
- mostrar avisos con los sonidos de una lista fija;
- emitir eventos;
- poner botones con comandos de su lista blanca.

**Lo que no puede hacer:**

- **Mandar comandos sin un clic o una tecla del jugador.** Si el comando lo pide la página remota, tampoco sin que el jugador lo confirme en la pantalla nativa (sección 3).
- **Dar a la web un comando sensible** (`Plantilla.sensible`: permisos de protecciones y rangos, dinero y comercio, destructivos). El documento puede citarlos, pero su `web:true` se ignora y sus botones no los mandan: solo los teclea el jugador.
  - En el documento de serie, `p member add {nick}` y `p member promote {nick}` llevan `web:false`.
  - El worker tampoco acepta publicar un documento con `web:true` en un comando de permisos (`validarReglas`, sección 6).
- **Usar comandos de la lista negra del jar** (`Plantilla.negra`). Si lo intenta, se rechaza el documento entero. La lista: `pay, eco, money, trade, gts, ah, sell, give, op, ban, kick, kill, release, pokegive, delhome…`, `clan disband/leave/kick/promote/demote`, y cualquier comando con `@` o `:`.
- Abrir conexiones de red o leer archivos.
- **Tocar los susurros** (sección 4).

---

## 6. Worker (`worker/worker.js`)

Es un Cloudflare Worker con un Durable Object por clan (`ClanState`, SQLite).

### Privacidad y consentimiento

- El worker guarda por jugador `pv:<nick>` con `{version, ranking, t}`: lo que aceptó con `POST /privacidad`.
- **Sin política aceptada no se guarda nada de ese jugador,** aunque un jar antiguo siga mandando datos:
  - `/alta`, `/ping` y `/kill` contestan 200 y descartan lo recibido;
  - `/web-token` y `/media-token` contestan 403 con el error `privacidad`;
  - no se entra al chat del clan.
- `POST /privacidad` con versión 0 retira el consentimiento. El jugador sale de la lista de conectados y del chat en el acto, y lo guardado se borra a los 30 días.
- `POST /privacidad/borrar` borra en el acto todo lo del jugador (`borrarJugadores`): alta, firmas, puntos, tiempo de juego, monedas, logros, amigos, notas, sus mensajes y reacciones del chat, sus conexiones y su consentimiento.
- **Ranking solo de quien aceptó.** En `/ranking` y en los podios guardados solo sale quien mandó `ranking:true` (`enRanking`), y el mod lo manda al aceptar la política, que lo advierte en pantalla. Quien no la acepta o la retira no sale.
- **Lista de conectados cerrada siempre.** `GET /online` y la lista que devuelve `/ping` solo las recibe un miembro aceptado del clan que se identifica, el bot del clan o un admin. La variable `ONLINE_CERRADO` ya no existe.
- **Purga diaria.** Un cron diario llama a `/purga`, que borra lo antiguo por plazos fijos (constantes `DIAS_*`). Los plazos están en la tabla de «Qué guarda» y en [`PRIVACIDAD.md`](PRIVACIDAD.md).

### Autenticación

- **Firma de instalación.** El primer PC que presenta una firma para un nick se queda con él (*trust-on-first-use*, `ligarFirma`).
  - Otra firma distinta se rechaza y se avisa al admin por Telegram.
  - El admin puede autorizar hasta 3 PCs por nick.
- **Alta** (`/alta`): pública. Topes: 400 usuarios y 5 altas por IP al día.
- **Miembro del chat** (`m:<nick>`): lo concede un admin. Si un miembro aparece con una instalación nueva, queda pendiente hasta que se confirme.
- **Admin HTTP:** `Authorization: Bearer` (`ADMIN_TOKEN`), comparado en tiempo constante.
- **Admin del chat:** por nick (`CHAT_ADMINS`), comprobado en cada orden.
- **Tokens para la web y los medios:** HMAC-SHA256 con un secreto compartido con el servidor de medios.
  - Formato v2: `v2|clan|Nick|ámbito|exp|azar|hmac`.
  - Ámbitos: `entrar` (60 s), `chat` (5 min), `media` (10 min) y `avist` (12 h).

### Rutas HTTP

| Ruta | Quién puede usarla | Qué hace |
|---|---|---|
| `/`, `/health` | Cualquiera | Comprueba que el worker responde |
| `/gimnasios` | Cualquiera | Guía de gimnasios |
| `POST /privacidad`, `GET /privacidad`, `POST /privacidad/borrar` | El jugador, con su nick y la firma de su instalación | Aceptar o retirar la política, ver lo guardado y borrar todos sus datos |
| `POST /ping`, `/leave`, `/alta` | El mod | Presencia y registro. Sin política aceptada no guardan nada. |
| `GET /online` | Miembro aceptado e identificado, bot del clan o admin | Quién está conectado |
| `POST /purga` | El cron diario y el admin | Borra datos antiguos por plazos fijos (`?simular=1` solo cuenta) |
| `GET /chat` (WS) | Miembros | Chat del clan |
| `POST /kill`, `GET /ranking`, `POST /reiniciar` | El mod con firma / cualquiera / admin | Puntos y ranking. El ranking es público, pero solo lista a quien aceptó la política (que incluye el ranking). |
| `POST /web-token`, `/media-token` | Miembro con firma y política aceptada | Billetes para la web y los medios |
| `GET/POST /reglas` | GET cualquiera, POST admin | Reglas firmadas. El POST rechaza `web:true` en comandos de permisos. |
| `GET/POST /menu` | GET el mod con firma, POST admin | Barra lateral (`MENU_VERSION`) |
| `GET /estado-miembro` | El servidor de medios, con firma HMAC | Si alguien sigue siendo miembro |
| `/usuarios`, `/conexiones`, `/chatlog`, `/miembro(s)`, `/bloquear`, `/desbloquear`, `/borrar`, `/premiar`, `/wiki-volcar`, `/tg-activar` | Admin | Administración |
| `/tg`, `/telegram` | Bot de control (secreto propio) | Órdenes de Telegram |
| `/puente`, `/puente-ws` | Bot de Discord (`PUENTE_TOKEN`) | Puente con Discord, retirado (ver «Integraciones», más abajo) |

### Mensajes WebSocket

**Del cliente al worker:**

- `hola`, `msg` (256 caracteres como máximo)
- `reac`, `leido`, `hist {dia}`, `miembros`
- `nota`, `notas`, `nota-leida`
- `monedas`, `perfil`, `inicio`, `album`, `logros`, `visto`
- `amigos`, `torneos`, `wiki`, `admin`

**Del worker al cliente:**

- `dentro`, `pendiente`, `fuera`
- `msg`, `ok`, `sistema`, `reac`, `pres`, `deco`
- `notas`, `hist`, `miembros`
- y las respuestas a las peticiones anteriores.

### Qué guarda

| Clave | Contenido | Cuánto tiempo |
|---|---|---|
| `pv:<nick>` | Consentimiento: versión de la política, si participa en el ranking y fecha | Con la ficha del jugador |
| `online` | Quién está conectado | Se cae a los 150 s sin ping |
| `ses:<día>` | Sesiones de juego (nick, entrada, salida) | **30 días** |
| `u:<nick>:<mod>` | Alta, versión, primera y última conexión, rango | Con la ficha del jugador |
| `s:<nick>` | Firmas de instalación (en claro) | Con la ficha del jugador |
| `m:`, `r:` | Miembro, rechazado | Con la ficha del jugador |
| `q:<nick>` | Solicitud de entrada al chat sin contestar | 30 días |
| `b:<nick>` | Bloqueo (nick, motivo y fecha) | Se conserva aunque se borre lo demás |
| `chat:hist` | Últimos 100 mensajes del clan | Ventana móvil, 30 días como mucho |
| `log:<día>` | Copia de cada mensaje del clan | **30 días** |
| `n:<nick>` | **Notas privadas, en claro** | 30 días |
| `l:<nick>` | Hasta dónde has leído | Con la ficha del jugador |
| `p:`, `w:`, `h:`, `c:` | Puntos, semana, logros, LoboCoins y cosméticos | Con la ficha del jugador. El detalle de caza (última especie, ritmo por día) se borra a los 30 días sin cazar. |
| `idsclan` | UUID de los salvajes ya contados, para no contar uno dos veces | **24 h**, y fuera de la ficha del jugador |
| `am:<nick>` | Agenda personal de amigos | Con la ficha del jugador |
| `adm:<día>` | Registro de acciones de admin | 90 días |
| `hist:` | Podios guardados de semanas y meses | 2 años |
| `tor:` | Torneos | Los acabados, 12 meses |
| `wk:`, `menu`, `reglas` | Wiki, barra lateral y reglas | Hasta cambiarlos |
| `altasip` | Huella de la IP (SHA-256 truncado), solo para el tope de altas | 24 h |

**«Con la ficha del jugador»** quiere decir que se borra todo junto en cualquiera de estos casos:

- el jugador pide el borrado (`POST /privacidad/borrar`): en el acto;
- retira el consentimiento sin pedir el borrado: a los **30 días**;
- lleva **12 meses** sin actividad;
- tenía datos de antes de la política y no la acepta: a los **90 días** de la primera purga.

**La IP no se guarda en claro.**

**El worker NO recibe:**

- los susurros `/msg`, el chat público ni el de alianza del juego;
- los archivos de imagen y vídeo (van al servidor de medios);
- el PC ni el inventario, salvo el equipo con el que alguien se apunta a un torneo.

### Integraciones

- **Telegram** (bot de control del admin). Recibe avisos de altas, solicitudes, firmas distintas y ritmos raros: nick, mod, versión y recuentos. **No recibe el contenido del chat.**
- **Discord (retirado).** El código del puente sigue en el worker (`/puente`, `/puente-ws`), pero está apagado: sin el secreto `PUENTE_TOKEN` configurado, `esPuente` da siempre false y las dos rutas contestan 403. El chat del clan no se reenvía a Discord.

---

## 7. Servidor de medios (`media.py`, no está en el repo)

Es un servicio aiohttp detrás de nginx en `lobosmon.es`. Todo lo de esta sección ocurre **en el servidor, fuera del jar**: se describe para que se sepa qué hay al otro lado, pero no se puede comprobar con este repositorio.

### Sesión web

1. El mod abre `/entrar?b=<billete>`. El billete es de un solo uso y dura 60 s.
2. El servidor lo cambia por la cookie `__Host-lobos_s` (`HttpOnly`, `Secure`, `SameSite=Strict`), que dura 12 h.
3. En cada uso se pregunta al worker si esa persona sigue siendo miembro.

nginx exige sesión válida para la app, la wiki y `/media/api/*`, salvo en estos casos:

- las subidas del mod, que van con `Bearer`;
- `/media/pk/`, que es público;
- `/media/<id>/…`, con un id aleatorio de 12 hex.

### Endpoints

| Ruta | Autenticación | Qué hace |
|---|---|---|
| `GET /entrar`, `POST /entrar/renovar` | Billete | Abre o renueva la sesión |
| `GET /media/api/billete` | Sesión | Billete corto para el WebSocket o para subir |
| `POST /media/subir` | Bearer o sesión | Imagen o vídeo de hasta 60 MB. Se recodifica a webp/webm. 30 por hora. |
| `GET /media/<id>/<archivo>` | Con el id | Sirve el medio |
| `POST /media/api/cara` | Bearer `media` | Tu cara: PNG de 64×64, solo la tuya |
| `GET /media/api/cara/<nick>.png` | Sesión | Cara subida, la de Mojang o una por defecto |
| `POST /media/api/avistamientos` | Bearer `avist` | Lotes de avistamientos, sin coordenadas. Ignora shiny y aspectos, y descarta jefes y no capturables aunque un jar antiguo los mande. |
| `GET /media/api/spawns` | Sesión | Datos agregados para la wiki. Sin nicks, sin shiny ni jefes, y sin nada de las últimas 24 h. |
| `/media/api/lugares*` | Varias | Recolector de lugares. Solo actúa si sus reglas en el servidor lo tienen activo. |
| `POST /media/api/privacidad/borrar` | Bearer del jugador | Borra lo que este servidor guarda de ese jugador: cara, medios subidos, su huella en avistamientos y lugares, y sus sesiones. Lo llama el mod desde «Borrar mis datos». |
| `GET /privacidad` | Pública | La política de privacidad |
| `GET /media/api/ranking` | Sesión | Ranking del worker |
| `GET /media/api/gifs` | Sesión | Buscador de Tenor; la clave se queda en el servidor |
| `GET /media/api/aspecto/<ruta>` | Bearer `media` | Hojas de estilo e imágenes del tema. Solo `css/`, `temas/` y carpetas de imágenes, nada de JS ni HTML. |
| `/app/v2/…`, `/wiki/…` | Sesión | La web remota, servida como estáticos |

### Cabecera CSP de la app

Las páginas de `/app/v2/`, `/entrar`, `/solo-juego` y `/privacidad` salen con `Content-Security-Policy`:

- `default-src 'self'`;
- `connect-src` solo con el propio host y el WebSocket del worker;
- `img-src` y `media-src` del mismo origen, más `data:` y `blob:`;
- `script-src 'self'`, sin `eval`;
- `object-src 'none'`, `frame-ancestors 'self'` y `form-action 'self'`.

Es la segunda barrera tras la lista blanca del jar (sección 3).

### Qué guarda

- **Medios del chat:** se borran a los **30 días**. Guarda el autor, la fecha y el nombre original del archivo.
- **Caras subidas** y una caché de las de Mojang: se borran a los 12 meses sin actividad.
- **Avistamientos:**
  - lo recibido espera 24 h antes de entrar en ninguna lectura, así que nada sale en tiempo real;
  - después queda el agregado por especie, forma, bioma y franja, sin jugador y con la fecha redondeada al día;
  - para contar cuántos jugadores distintos han visto una especie en un bioma se guarda durante 30 días una huella del jugador (un HMAC, no el nick);
  - ninguna lectura dice quién vio qué.
- **Lugares** del recolector ampliado: la posición de la parada o del NPC y la huella de quien lo vio, no su nick. 12 meses.
- **Sesiones:** nick, cuándo se creó y cuándo se vio por última vez. Caducan a las 12 h.

Esto es lo que hace el `media.py` revisado el 3 de diciembre de 2026, y lo que recoge [`PRIVACIDAD.md`](PRIVACIDAD.md). Hasta que esa versión esté desplegada (sección 10), el servidor sigue como antes de la revisión.

---

## 8. Web remota (`lobosmon.es/app/v2/`, no está en el repo)

Hecha con módulos ES, sin framework. Las rutas van en el hash (`#/…`) y los permisos nunca van en la URL. Como la sección 7, esto es código **del servidor, fuera del jar**. Lo que la web puede hacer en el juego lo fija el puente (sección 3), no la web.

**Secciones:**

- **Inicio:** novedades, misiones, tienda y quién está conectado.
- **Chat** (con el jar 6.1.0, lo pinta la página sellada).
- **Wiki:** Pokédex, movimientos, crianza, calculadoras, gimnasios y comunidad.
- **Clan:** ranking (solo de quien aceptó la política), museo, tienda, miembros, clanhomes y torneos.
- **Funciones:** curar, reparar, atajos y AFK. Dentro del juego la pinta la página sellada del jar, no la web remota: sus comandos fijos salen sin confirmación; desde la web remota todo comando sigue pasando por la confirmación nativa. Para pagar, la web solo dice qué escribir en el chat: el puente ya no deja preparar comandos.
- **Mi PC:** solo lectura (`pc.leer`). La inscripción a un torneo usa `equipo.leer` y «Añadir al museo» usa `inventario.leer`.
- **Perfil:** de los demás solo se ve lo que llevan puesto y sus estadísticas.
- **Apariencia.**

**`localStorage`:** borradores, emojis recientes, ajustes de efectos y sonido, temas, y herramientas y reportes de la wiki. Todo se queda en el navegador.

**Con el jar 6.1.0:**

- la web no pinta el chat, sino que pide al mod que abra la página sellada;
- le manda su tema con `aspecto.poner`.

---

## 9. Flujo de datos y qué puede ver el dueño

```
Servidor MC ──chat──▶ MOD ──puente (APP)──▶ web remota (lobosmon.es)
                       │  └─puente (CHAT)──▶ página sellada (sin red)
                       ├─ WSS /chat ─────────▶ WORKER (chat del clan, ranking, monedas, perfiles, torneos)
                       └─ Bearer ────────────▶ SERVIDOR DE MEDIOS (subidas, caras, avistamientos, aspecto)
```

| Dato | Dónde vive | ¿Lo ve el dueño? |
|---|---|---|
| Susurros `/msg` | Solo en el PC del jugador (3 días) | **No.** Para cambiarlo haría falta un jar nuevo. |
| Chat de alianza del juego | Solo en el PC del jugador | No |
| Chat del clan (app) | Worker: 100 mensajes y registro de 30 días | Sí, como admin |
| Notas privadas | Worker, en claro, 30 días | Técnicamente sí, con acceso al almacenamiento; no hay ruta para leerlas |
| Imágenes y vídeos del chat | Servidor de medios, 30 días | Sí |
| PC, equipo e inventario | La página remota de `lobosmon.es` puede leerlos con `pc.leer`, `equipo.leer` e `inventario.leer` mientras la app está abierta | El jar solo deja que salgan hacia nuestros hosts (sección 3). En el worker se guarda únicamente el equipo que el jugador registra en un torneo, sin IVs. Lo demás que la web haga con ellos depende del código del servidor, que no está en este repositorio. |
| Sesiones de juego | Worker, 30 días | Sí |
| Puntos y ranking | Worker | Sí. En público, solo los de quien aceptó la política, que incluye el ranking. |
| Avistamientos (si el jugador los activa) | Servidor de medios | El agregado, sin jugador. De quién lo vio se guarda una huella, no el nick, y no hay lectura que diga quién vio qué. |
| Coordenadas del jugador | No se recogen | No |
| Coordenadas de paradas y NPC | Servidor de medios, solo si el jugador activa el recolector ampliado y el servidor lo tiene activo | Sí |
| Consentimiento | Worker (`pv:<nick>`) y `config/lobosnocturnos.json` | Sí |

---

## 10. Cambios tras la revisión del 3 de diciembre de 2026

Un revisor externo de Diosesmon leyó el mod el 3 de diciembre de 2026 y pidió seis cambios. Las rutas del mod son relativas a `mod/com/lobosnocturnos/`.

| Punto del revisor | Qué se ha cambiado | Dónde comprobarlo |
|---|---|---|
| **1. Comandos desde la web.** Bastaba un clic reciente, el gesto no se gastaba y `p member add/promote` tenían `web:true`. | `web:false` en `p member add` y `p member promote`. Los comandos sensibles no salen nunca por la web ni por un botón. Todo comando que pide la página remota se confirma en una pantalla nativa con el comando exacto. Un gesto vale para una sola operación. `chat.preparar` ya no admite comandos. | `assets/lobosnocturnos/reglas-serie.json` (`f.p.add`, `f.p.promote`); `reglas/Plantilla.java` (`SENSIBLE`, `normal`, `sensible`); `reglas/Validador.java`; `reglas/Reglas.java` (`mirarWeb`, `enviarWeb`, `mirarAccion`); `puente/Confirmacion.java` (`exige`, `pedir`, `DIRECTO`, `ilegible`, `textoChat`); `app/PantallaConfirmar.java`; `puente/OpsReglas.java`; `puente/OpsChat.java` (`enviar`, `tp`, `chat.preparar`); `puente/Despacho.java` (`negado`, `gastarGesto`) |
| **2. Token fuera de Diosesmon.** Se pedía al abrir la app en cualquier servidor o mundo. | La app solo se abre en Diosesmon y con la política aceptada. Ningún billete ni permiso se pide ni se usa sin las dos cosas. Al salir de Diosesmon se tiran y se cierra el navegador. | `app/PantallaApp.java` (`abrir`); `nucleo/Privacidad.java` (`puedeEnviar`); `chat/Medios.java` (`pedirWebToken`, `billeteNuevo`, `olvidarTodo`); `chat/Presencia.java` (`miNombre`, `enDiosesmon`); `arranque/Entradas.java` (`privacidad`) |
| **3. Avistamientos.** Activados de serie y con más datos de los que decían los ajustes. | Apagados de serie, también con una configuración antigua. Se encienden desde una pantalla que enumera cada campo. Ya no se envían shiny, aspectos ni altura exacta, y los jefes y no capturables se saltan enteros. | `chat/Avistamientos.java` (`permitido`, `CAMPOS`, `ficha`, `mirar`); `ajustes/PantallaAvistamientos.java`; `nucleo/Preferencias.java` (`avistamientosConsentidos`); `chat/Lugares.java` |
| **4. Ritmo de paquetes del PC.** Lotes de 4 sin pausa, colocación automática y renombrados en el mismo tick. | Ritmo fijo en el código: 600 ms entre movimientos (cifra acordada con el revisor), un nombre de caja por segundo y un paquete por turno. Nada se coloca solo al abrir el PC. El organizador solo se engancha al PC normal. | `criadores/Cadencia.java` (`MOVIMIENTO_MS`, `NOMBRE_MS`, `enviar`); `criadores/Motor.java` (los tres `sendToServer`); `criadores/Config.java` (`ritmoFijo`); `criadores/Nuevos.java` (`alAbrir`); `criadores/PcNormal.java` (`es`, `motivoConfig`) |
| **5. Datos que puede consultar la web.** Leía PC, equipo e inventario hasta 10 minutos después de cerrar la app, sin límite de destinos. Esta guía remitía a una sección que no existía y decía que esos datos no se subían. | Lista blanca de destinos en el jar. Con la app cerrada el puente rechaza toda lectura y no emite eventos. La guía dice ahora qué puede leer la página, cuándo y a dónde puede enviarlo. | `app/Sellado.java` (`permitida`, `quien`); `app/Puente.java` (`recursos`, `onQuery`); `puente/OpsSesion.java` (`siCerrada`, `SIN_PANTALLA`); `puente/Despacho.java` (`negado`); `puente/Eventos.java` (`abierta`); secciones 3 y 9 de esta guía |
| **6. Privacidad y datos del worker.** Sin política ni consentimiento, lista de conectados y ranking públicos, sin borrado de datos antiguos. | Política pública. El mod no envía nada ni funciona hasta que el jugador la acepta en una pantalla nativa (sin aceptarla queda desactivado), y el worker no guarda nada de quien no la ha aceptado. Lista de conectados cerrada siempre. En el ranking, solo quien ha aceptado la política, que avisa en pantalla de que aceptar incluye aparecer en él; se sale retirando el consentimiento. Borrado a petición, en el worker y en el servidor de medios, y purga diaria con plazos fijos. Las caras de otros jugadores (Mojang, `minotar.net`, `mc-heads.net`) solo se piden con la política aceptada y en Diosesmon. | [`PRIVACIDAD.md`](PRIVACIDAD.md); `app/PantallaPrivacidad.java`; `nucleo/Privacidad.java`; `chat/Presencia.java` (`asegurarPrivacidad`, `retirarPrivacidad`, `pedirBorrado`); `chat/Medios.java` (`borrarEnMedios`); `chat/Caras.java` (`pedir`, `http`); `worker/worker.js` (rutas `privacidad`, `privacidad/borrar`, `purga`, `online` y `ranking`; `enRanking`, `borrarJugadores`, `purgar`, `scheduled`, constantes `DIAS_*`, `reglasSinWeb`) |

### Lo que no queda garantizado desde el jar

- **WebSockets hacia otros hosts.** El filtro de destinos actúa sobre las peticiones de recursos de CEF, y no está confirmado que la apertura de un WebSocket pase por él. La segunda barrera es la CSP, que la pone el servidor.
- **`--disable-web-security`.** Lo pone MCEF y el mod no lo quita. El límite de destinos depende del filtro del jar, no de la política del mismo origen del navegador.
- **Qué hace `lobosmon.es` con lo que lee la app.** La página remota puede leer PC, equipo e inventario con la app abierta y mandarlos a nuestros hosts. El jar limita cuándo y a dónde, no el uso que haga el servidor.
- **Todo lo del servidor de medios y de la web:** retención de avistamientos, CSP y qué borra ese servidor cuando el mod se lo pide. No está en este repositorio. El jar manda la petición de borrado (`Medios.borrarEnMedios`), pero lo que se borra lo decide el servidor, y la petición necesita un permiso que solo recibe un miembro aceptado del clan.
- **Terceros de las caras.** `minotar.net`, `mc-heads.net` y Mojang reciben el nick del jugador cuya cara se pinta. El jar decide cuándo se les pregunta (política aceptada y Diosesmon), no lo que hacen con esa petición.
- **El comando de AFK** sale sin pantalla de confirmación. Es el que el jugador tiene escrito en sus Ajustes.

### Pendiente de desplegar en servidor

Hasta que esto esté desplegado, las partes del servidor siguen como antes de la revisión. El jar ya aplica lo suyo sin depender de ello.

- **Worker nuevo:** rutas de privacidad, descarte de datos sin consentimiento, lista de conectados cerrada, ranking solo de quien aceptó, purga diaria y rechazo de `web:true` en comandos de permisos.
- **Reglas v5 firmadas:** el documento remoto sin `web:true` en `p member add` ni en `p member promote`. Mientras tanto, el jar ignora ese `web:true` venga como venga.
- **CSP** de la app en el servidor de medios, junto con el resto de cambios de ese servidor (avistamientos sin tiempo real, purga y borrado).
