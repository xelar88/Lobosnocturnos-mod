// Chat sellado · guion clásico (no módulo) que va el primero en chat/index.html, antes de cualquier módulo:
//   - LOBOS_SELLADO = true: los módulos compartidos con la web saben que están en la página del jar (sin red, sin banco
//     de pruebas, caras de /cara/, adjuntos solo por el mod);
//   - <html data-tema-cargando>: el <body> espera (css/base.css) a saber si hay paquete de aspecto, para no ver el
//     tema de serie un instante y luego el del jugador. Red de seguridad: a los 2,5 s se enseña pase lo que pase.
// La CSP de la página (script-src 'self') no deja guiones en línea: por eso este archivo aparte.
(function () {
  globalThis.LOBOS_SELLADO = true;
  var raiz = document.documentElement;
  raiz.setAttribute('data-tema-cargando', '');
  setTimeout(function () { raiz.removeAttribute('data-tema-cargando'); }, 2500);
})();
