package com.lobosnocturnos.puente;

import com.lobosnocturnos.nucleo.PulsoWeb;
import net.minecraft.class_310;

/**
 * Entrada única al puente para las capas de arriba: arranca el registro de operaciones, atiende cada
 * petición que app.Puente recibe de MCEF y lleva el tick (combate, TP que caducan). Sin MCEF no hace falta:
 * los eventos se guardan igual y la web se pone al día con "eventos {desde}" cuando abra.
 */
public final class Puerta {
   private static final Despacho DESPACHO = new Despacho(OpsSesion.ESTADO);
   private static boolean arrancada;

   private Puerta() {
   }

   public static synchronized void arrancar(String version) {
      if (arrancada) {
         return;
      }
      arrancada = true;
      Ops.version(version);
      OpsSesion.registrar();
      OpsChat.registrar();
      OpsApp.registrar();
      OpsReglas.registrar(); // 6.0.4: reglas remotas
      OpsEquipo.registrar(); // equipo.leer: analizador de equipos de la wiki
      OpsInventario.registrar(); // inventario.leer: «Añadir al museo»
      OpsPc.registrar(); // pc.leer: crianza de la wiki y Mi PC
      OpsClan.registrar(); // 6.1.0: chat sellado (clan.*, aspecto.*, app.ir); el último: da el papel CHAT a las de arriba
      DESPACHO.alAtender(PulsoWeb::senal);
   }

   /** papel null = origen que no es lobosmon.es. */
   public static void atender(String peticion, Permisos.Papel papel, boolean principal, Despacho.Respuesta r) {
      DESPACHO.atender(peticion, papel, principal, r);
   }

   public static void tick(class_310 mc) {
      OpsSesion.tick(mc);
      OpsChat.tick();
   }

   public static void conexion(boolean dentro) {
      OpsSesion.conexion(dentro);
   }
}
