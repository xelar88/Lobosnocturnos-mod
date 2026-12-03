# Lobos Nocturnos

Código de la app Lobos Nocturnos (antes PokeChat) y del servidor del clan, para que cualquier miembro pueda revisar qué hace.

- `mod/`: el mod de Minecraft (Fabric 1.21.1).
- `mod/assets/lobosnocturnos/chat/`: la página del chat que va dentro del jar (ver «Chat sellado»).
- `worker/worker.js`: el servidor del clan (Cloudflare Workers). Las claves no están aquí.

Guía completa para revisar (mod, worker, servidor y web): [`REVISION.md`](REVISION.md).

## Chat sellado (desde la 6.1.0)

El chat corre dentro del mod, no en la web:

- La página del chat viene en el jar y se abre en un origen propio
  (`https://chat.lobosnocturnos.invalid/chat/`) que no puede pedir nada a internet.
- Los privados (/msg) solo llegan a esa página. La web remota (lobosmon.es) no los recibe ni sabe con quién hablas.
- Las reglas firmadas que baja el mod no pueden sacar el texto de un privado a otra parte. Tampoco pueden mandarlo a nadie con un botón.
- El aspecto (fondos, marcos, temas) sí se baja de la web, pero el mod lo revisa antes:
  - solo hojas de estilo e imágenes;
  - ninguna regla que pueda hacer peticiones;
  - lo que pinta a quién escribes no lo puede tapar ni cambiar un tema.

Cambiar eso exige sacar un jar nuevo, con otro SHA-256.

## Por dónde mirar

- Lo que el mod manda por internet:
  - `mod/com/lobosnocturnos/chat/` (`ConexionClan.java`, `Presencia.java`, `Aspecto.java`);
  - `mod/com/lobosnocturnos/app/Servidor.java`.
- Qué ve cada página: `mod/com/lobosnocturnos/puente/` (`Permisos.java`, `Eventos.java`, `OpsChat.java`).
- Los privados frente a las reglas: `mod/com/lobosnocturnos/reglas/Susurro.java` y `Reglas.java`.
- Lo que el servidor guarda está en `worker/worker.js`. Busca `guardarSesiones` y `registrarChat`.

## Qué falta

- El atlas de emojis del chat (`chat/arte/emojis/`), porque es material de terceros.
- Las librerías de Minecraft, Cobblemon y MCEF.

Este repositorio sirve para leer el código, no para compilarlo tal cual.

El jar que se reparte va ofuscado con ProGuard (solo renombra: `-dontshrink`, `-dontoptimize`).
`verificacion/` trae:

- el mapa de nombres (`.jar.map`);
- la configuración de ProGuard (`lobosnocturnos.pro`).

## Comprobar el jar

SHA-256 de `lobosnocturnos-6.1.0.jar`:

    b718df7a633141c9cb9641e52ffa097c5f74f9e492dfbe071f14a1180dfffaff

En Windows:

    certutil -hashfile lobosnocturnos-6.1.0.jar SHA256
