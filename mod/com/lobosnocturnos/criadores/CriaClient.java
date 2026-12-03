package com.lobosnocturnos.criadores;

import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_4587;
import org.lwjgl.glfw.GLFW;

/**
 * Capa del PC de Cobblemon (el PC del clan): al abrirse le pone encima la barra del clan y a la izquierda el
 * panel de cajas, la capa de sombras de la
 * Dex y las capas de la rejilla (guía, filtros, insignias, progreso). Sin mixins: solo la Screen API de
 * Fabric. No es un entrypoint: lo arranca arranque.LobosNocturnos, que también llama a tick() y hud().
 */
public final class CriaClient {
   /** Zona de la rejilla del PC (StorageWidget) donde se pintan el progreso y los avisos. */
   private static final int AREA_X = 85;
   private static final int AREA_Y = 27;
   private static final int AREA_W = 263;
   private static final int AREA_H = 155;

   private static boolean avisado;
   /** Fallos capturados en la sesión; al tercero el mod se apaga hasta reiniciar el juego. */
   private static int fallos;
   static boolean apagado;
   private static boolean arrancado;
   /**
    * true mientras se sale del PC a una pantalla propia (Centro, Ajustes) que vuelve a él: el evento
    * "remove" del PC no debe tratarlo como cerrar (el PC sigue abierto y enlazado).
    */
   public static boolean saliendoTemporal;
   /** Último PC abierto: al volver del Centro se reinicia la misma pantalla y no hay que exportar otra vez. */
   private static PCGUI ultimo;

   private CriaClient() {
   }

   /** true si la capa del PC está arrancada (Cobblemon 1.7+ y sin fallos al arrancar). */
   public static boolean activo() {
      return arrancado && !apagado;
   }

   private static Runnable pedirAjustes;

   /** El arranque dice cómo se abren los Ajustes únicos (categoría PC); lo usa el engranaje de la barra. */
   public static void alPedirAjustes(Runnable r) {
      pedirAjustes = r;
   }

   static void abrirAjustes() {
      if (pedirAjustes != null) {
         pedirAjustes.run();
      }
   }

   /**
    * Sale del PC a otra pantalla propia sin desenlazarlo. Devuelve lo que hay que hacer al cerrar esa
    * pantalla: volver al mismo PC (sigue enlazado) y a la caja en la que estaba.
    */
   public static Runnable salirTemporal(net.minecraft.class_437 destino) {
      class_310 mc = class_310.method_1551();
      net.minecraft.class_437 antes = mc.field_1755;
      int caja = -1;
      if (antes instanceof PCGUI g) {
         try {
            caja = g.getStorage().getBox();
         } catch (Throwable ignorado) {
         }
      }
      saliendoTemporal = true;
      try {
         mc.method_1507(destino);
      } finally {
         saliendoTemporal = false;
      }
      final int c = caja;
      return () -> {
         mc.method_1507(antes);
         if (c >= 0 && antes instanceof PCGUI g) {
            try {
               g.getStorage().setBox(c);
            } catch (Throwable ignorado) {
            }
         }
      };
   }

   public static void arrancar() {
      Config.cargar();

      ScreenEvents.AFTER_INIT.register((mc, pantalla, ancho, alto) -> {
         if (apagado || !com.lobosnocturnos.nucleo.Privacidad.aceptada() || !(pantalla instanceof PCGUI gui)) {
            return; // sin la política aceptada el mod no hace nada
         }
         try {
            if (!PcNormal.es(gui)) {
               return; // Guardería, Fusiones, pasto o cualquier PC que no sea el normal: ni botones, ni lectura, ni movimientos
            }
            if (gui != ultimo) {
               ultimo = gui;
               Exportar.pc(gui.getPc(), "abrir");
               Seguimiento.alAbrir(); // crianza en marcha: se vuelve a leer lo que haya ahora
            }
            ScreenEvents.remove(pantalla).register(s -> {
               Buscador.cerrar(s);
               Ordenar.cerrar();
               botonPropio = -1;
               if (!saliendoTemporal) {
                  com.lobosnocturnos.nucleo.Tutorial.cancelar();
                  Organizar.cancelar(); // 1-dic-2026: la ventana "Así quedará" no reaparece al reabrir el PC con un plan viejo
               }
               Guardadas.cerrar(gui);
               MenuPc.cerrar();
               CampoFino.cerrar();
               if (saliendoTemporal) {
                  return; // se va al Centro o a Ajustes: el PC sigue abierto y enlazado
               }
               try {
                  ultimo = null;
                  Exportar.pc(gui.getPc(), "cerrar");
                  Nuevos.actualizar(gui.getPc());
               } catch (Throwable t) {
                  fallo("cerrar el PC", t);
               }
            });
            Screens.getButtons(pantalla).add(new CapaSombras(gui));
            Buscador.alAbrir(gui);
            ScreenEvents.afterRender(pantalla).register((s, ctx, mx, my, delta) -> {
               if (apagado) {
                  return;
               }
               try {
                  dibujar(gui, ctx, mx, my);
               } catch (Throwable t) {
                  if (!avisado) {
                     avisado = true;
                     System.err.println("[Lobos] Error pintando sobre el PC (se sigue sin las capas): " + t);
                     t.printStackTrace();
                  }
                  Config.actual.guiaDex = false;
                  Guia.limpiar();
               }
            });
            // mientras el Motor mueve, el PC no recibe clics, rueda ni teclas (ESC cancela)
            ScreenMouseEvents.allowMouseClick(pantalla).register((s, mx, my, boton) -> {
               boolean pasa = permitirClic(gui, mx, my, boton);
               botonPropio = pasa ? -1 : boton;
               return pasa;
            });
            // 1-dic-2026: si el mod se quedó el clic, el PC tampoco recibe su "soltar" (no ve medio clic suelto).
            ScreenMouseEvents.allowMouseRelease(pantalla).register((s, mx, my, boton) -> {
               if (boton == 0 && !apagado) {
                  try {
                     CajasPc.soltar(gui); // 2-dic-2026: soltar una caja arrastrada (o el clic en su fila)
                  } catch (Throwable t) {
                     fallo("soltar una caja", t);
                  }
               }
               if (botonPropio == boton) {
                  botonPropio = -1;
                  return false;
               }
               return true;
            });
            ScreenMouseEvents.allowMouseScroll(pantalla).register((s, mx, my, dx, dy) -> {
               if (apagado) {
                  return true;
               }
               if (com.lobosnocturnos.nucleo.Tutorial.activo()) {
                  return false; // con la guía abierta, la rueda no mueve nada debajo
               }
               // la rueda sobre el panel lo desplaza; 1-dic-2026: sobre la barra, el panel o una ventana del mod no cambia la caja de debajo
               return !Motor.activo && !Ui.rueda(Fino.m(mx), Fino.m(my), dy, gui) && !Ui.tapa(Fino.m(mx), Fino.m(my), gui);
            });
            ScreenKeyboardEvents.allowKeyPress(pantalla).register((s, tecla, scan, mods) -> {
               if (apagado) {
                  return true;
               }
               if (!Motor.activo) {
                  try {
                     boolean pasa = CampoFino.tecla(gui, tecla, scan, mods) && Buscador.tecla(tecla, scan, mods);
                     // 2-dic-2026: B (sin modificadores y sin escribir en ningún campo) muestra u oculta el panel de cajas
                     if (pasa && tecla == GLFW.GLFW_KEY_B && mods == 0 && !com.lobosnocturnos.nucleo.Tutorial.activo()
                        && !(s.method_25399() instanceof net.minecraft.class_342 campo && campo.method_25370())) {
                        CajasPc.alternar(gui);
                        return false;
                     }
                     return pasa;
                  } catch (Throwable t) {
                     fallo("una tecla en el PC", t); // 2-dic-2026 (beta): sin esto, un fallo aquí cerraba Minecraft
                     return true;
                  }
               }
               if (tecla == GLFW.GLFW_KEY_ESCAPE) {
                  Motor.cancelar("Cancelado: puedes repetirlo o usar Deshacer.");
               }
               return false;
            });
            Nuevos.alAbrir(gui); // solo cuenta lo nuevo: no coloca nada
         } catch (Throwable t) {
            fallo("abrir el PC", t);
         }
      });

      // 1-dic-2026: los IVs solo se ven dentro del PC (Rosado): fuera, ni sobre los Pokémon sacados ni junto al equipo.
      arrancado = true;
      System.out.println("[Lobos] PC del clan listo.");
   }

   /** Botón cuyo clic se quedó el mod (el PC no lo vio): su "soltar" tampoco le llega. -1 = ninguno. */
   private static int botonPropio = -1;

   /** true = el clic llega al PC; false = lo usa (o lo bloquea) el mod. */
   private static boolean permitirClic(PCGUI gui, double mx, double my, int boton) {
      if (apagado) {
         return true;
      }
      if (Motor.activo) {
         return false;
      }
      try {
         if (com.lobosnocturnos.nucleo.Tutorial.activo()) {
            Fino.preparar();
            com.lobosnocturnos.nucleo.Tutorial.clic(Fino.m(mx), Fino.m(my));
            return false;
         }
         if (boton == 0 && Buscador.clic(gui, mx, my)) {
            return false;
         }
         if (boton == 0 && CampoFino.clic(gui, Fino.m(mx), Fino.m(my))) {
            return false;
         }
         if (boton == 0 && MenuPc.clic(gui, Fino.m(mx), Fino.m(my))) {
            return false;
         }
         if (boton == 1 && MenuPc.clicDerecho(gui, Fino.m(mx), Fino.m(my))) {
            return false;
         }
         // 1-dic-2026: un clic (izquierdo en botón apagado/ayuda, derecho o central) sobre la barra, el panel o una
         // ventana del mod ya no llega al PC de debajo.
         if (Ui.tapa(Fino.m(mx), Fino.m(my), gui)) {
            return false;
         }
         return boton != 0 || !Seleccion.clic(gui, mx, my); // Ctrl+clic en un hueco = seleccionar
      } catch (Throwable t) {
         fallo("un clic en el dock del PC", t);
         return false;
      }
   }

   /** Lo llama el HUD único del arranque. */
   public static void hud(class_332 ctx) {
      if (!arrancado || apagado) {
         return;
      }
      // nada: los IVs ya no se pintan en el HUD (solo en el PC)
   }

   /** Lo llama el tick único del arranque. */
   public static void tick(class_310 mc) {
      if (!arrancado || apagado) {
         return;
      }
      long t0 = com.lobosnocturnos.nucleo.Medidor.empieza();
      try {
         try {
            Motor.tick(mc);
         } catch (Throwable t) {
            fallo("los movimientos", t);
         }
         try {
            Nuevos.tick(mc);
         } catch (Throwable t) {
            fallo("el aviso de nuevos", t);
         }
         try {
            Seguimiento.vigilarEquipo(); // crías que nacen (/hatch) y cuentan para la crianza en marcha
         } catch (Throwable t) {
            fallo("las crías de la crianza", t);
         }
      } finally {
         com.lobosnocturnos.nucleo.Medidor.fin(com.lobosnocturnos.nucleo.Medidor.Zona.CRIADORES_TICK, t0);
      }
   }

   /** Capas sobre el PC: guía/filtros/insignias, la barra de progreso del Motor y el último aviso. */
   private static void dibujar(PCGUI g, class_332 ctx, int mx, int my) {
      class_327 f = class_310.method_1551().field_1772;
      int px = (g.field_22789 - PCGUI.BASE_WIDTH) / 2 + AREA_X;
      int py = (g.field_22790 - PCGUI.BASE_HEIGHT) / 2 + AREA_Y;
      class_4587 m = ctx.method_51448();
      m.method_22903();
      try {
         m.method_46416(0.0F, 0.0F, 400.0F);
         try {
            Guia.dibujar(g, ctx);
         } catch (Throwable t) {
            Config.actual.guiaDex = false; // si algo falla al pintar, se apaga y no se rompe el PC
            Guia.limpiar();
         }
         if (!Motor.activo) {
            try {
               Seguimiento.tick(g); // su progreso va en la tarjeta de la barra (MenuPc)
            } catch (Throwable t) {
               fallo("el seguimiento de la crianza", t);
            }
            Seleccion.dibujarMarcas(g, ctx, f);
            Fino.preparar();
            com.lobosnocturnos.nucleo.PantallaFina.empezarCapa(ctx, Fino.k, Fino.ancho, Fino.alto);
            try {
               Marcas.huecos(g, ctx, f);
               Marcas.alPasar(g, ctx, f, mx, my);
               MenuPc.dibujar(g, ctx, f, Fino.rx(), Fino.ry());
               TutorialPc.empezar(false);
               com.lobosnocturnos.nucleo.Tutorial.dibujar(ctx, Fino.ancho, Fino.alto);
            } finally {
               com.lobosnocturnos.nucleo.PantallaFina.terminarCapa(ctx);
            }
         }
         if (Motor.activo) {
            progreso(ctx, f, px, py);
         } else if (Motor.mensaje != null && System.currentTimeMillis() < Motor.mensajeHasta) {
            java.util.List<String> l = Ui.lineasCon(f, Motor.mensaje, AREA_W - 16);
            int w = 0;
            for (String s : l) {
               w = Math.max(w, f.method_1727(s));
            }
            w += 8;
            int h = l.size() * 10 + 4;
            int x = px + (AREA_W - w) / 2;
            int y = py + AREA_H - 2 - h;
            ctx.method_25294(x, y, x + w, y + h, Paleta.FONDO);
            ctx.method_49601(x, y, w, h, Paleta.BORDE);
            for (int i = 0; i < l.size(); i++) {
               ctx.method_51433(f, l.get(i), x + 4, y + 3 + i * 10, Motor.mensajeColor, false);
            }
         }
      } finally {
         m.method_22909();
      }
   }

   private static void progreso(class_332 ctx, class_327 f, int px, int py) {
      String t1 = Motor.titulo + " " + Motor.hechos + "/" + Motor.total;
      String t2 = Motor.reintentos > 0 ? "Sin respuesta (" + Motor.reintentos + "/" + Config.actual.maxReintentos + "), reintentando…" : "ESC para cancelar";
      int w = Math.min(AREA_W - 8, Math.max(f.method_1727(t1), f.method_1727(t2)) + 24);
      int h = 40;
      int x = px + (AREA_W - w) / 2;
      int y = py + (AREA_H - h) / 2;
      ctx.method_25294(x, y, x + w, y + h, Paleta.FONDO);
      ctx.method_49601(x, y, w, h, Paleta.MORADO);
      ctx.method_51433(f, t1, x + (w - f.method_1727(t1)) / 2, y + 7, Paleta.TITULO, false);
      ctx.method_51433(f, t2, x + (w - f.method_1727(t2)) / 2, y + 19, Motor.reintentos > 0 ? Paleta.AMBAR : Paleta.TENUE, false);
      int bw = w - 16;
      int lleno = Motor.total == 0 ? 0 : bw * Motor.hechos / Motor.total;
      ctx.method_25294(x + 8, y + h - 8, x + 8 + bw, y + h - 5, Paleta.BORDE);
      ctx.method_25294(x + 8, y + h - 8, x + 8 + lleno, y + h - 5, Paleta.MORADO_TX);
   }

   /**
    * Un fallo del mod no tumba el juego (ni se culpa al chat): para lo que esté moviendo, vuelve al PC
    * si estaba en el Centro y avisa. Los movimientos ya hechos son los mismos que a mano: nada se pierde.
    */
   static void fallo(String donde, Throwable t) {
      fallos++;
      if (fallos >= 3) {
         apagado = true;
      }
      System.err.println("[Lobos] Fallo en " + donde + " (el PC del clan se detiene, el juego sigue): " + t);
      if (fallos <= 3) {
         t.printStackTrace();
      }
      try {
         Motor.abortar();
         Motor.aviso(apagado ? "El PC del clan se ha apagado por errores." : "Error: el PC del clan se ha parado. Repite o usa Deshacer.", Paleta.ROJO);
         class_310 mc = class_310.method_1551();
         if (mc.field_1755 instanceof Centro && ultimo != null) {
            mc.method_1507(ultimo); // de vuelta al PC, que sigue enlazado
         }
         if (mc.field_1724 != null) {
            String texto = apagado
               ? "Lobos Nocturnos: el PC del clan se ha apagado tras varios errores; el PC de Cobblemon funciona normal. Reinicia el juego para recuperarlo."
               : "Lobos Nocturnos: el PC del clan se ha parado por un error (" + donde + "). No se ha perdido nada: repite o usa Deshacer.";
            mc.field_1724.method_7353(class_2561.method_43470(texto), false);
         }
      } catch (Throwable ignored) {
      }
   }

}
