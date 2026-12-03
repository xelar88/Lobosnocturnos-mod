package com.lobosnocturnos.nucleo;

import net.minecraft.class_2960;

/** Identificadores de recursos del mod, en un solo sitio. */
public final class Rutas {
   public static final String ID = "lobosnocturnos";

   private Rutas() {
   }

   public static class_2960 gui(String archivo) {
      return class_2960.method_60655(ID, "textures/gui/" + archivo);
   }

   public static final class_2960 WATERMARK = gui("watermark.png");
}
