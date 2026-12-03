package com.lobosnocturnos.nucleo;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Lectura y escritura de los archivos de config/ del jugador. Se escribe en UTF-8 a "&lt;archivo&gt;.tmp" y se
 * mueve encima: un cierre a medias nunca deja el archivo a medio escribir. Si un JSON no se puede leer,
 * se aparta como "&lt;archivo&gt;.corrupto-AAAAMMDD-HHMMSS" y se sigue con valores por defecto: nunca se
 * escribe encima de algo que no se ha podido leer.
 */
public final class Almacen {
   private static final DateTimeFormatter SELLO = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

   private Almacen() {
   }

   /**
    * Lee un JSON. Devuelve null si no existe o si estaba roto (y entonces ya está apartado: se puede
    * escribir uno nuevo). Si el disco no deja leerlo lanza UncheckedIOException: quien llama no debe
    * escribir encima.
    */
   public static <T> T leer(Path p, Type tipo, Gson gson) {
      if (!Files.exists(p)) {
         return null;
      }
      String texto;
      try {
         texto = Files.readString(p, StandardCharsets.UTF_8);
      } catch (IOException e) {
         throw new UncheckedIOException(e);
      }
      try {
         return gson.fromJson(texto, tipo);
      } catch (RuntimeException e) {
         Path a = apartar(p);
         System.err.println("[Lobos] " + p.getFileName() + " no se puede leer (" + e.getMessage() + "); se aparta como "
            + (a != null ? a.getFileName() : "(no se pudo apartar)") + " y se usan valores por defecto.");
         if (a == null) {
            throw new UncheckedIOException(new IOException("no se pudo apartar " + p.getFileName()));
         }
         return null;
      }
   }

   /** Escribe el objeto en JSON de forma atómica. */
   public static void guardar(Path p, Object o, Gson gson) throws IOException {
      guardarTexto(p, gson.toJson(o));
   }

   /** Escribe texto UTF-8 de forma atómica (a .tmp y renombrar). */
   public static void guardarTexto(Path p, String texto) throws IOException {
      Path padre = p.toAbsolutePath().getParent();
      if (padre != null) {
         Files.createDirectories(padre);
      }
      Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
      Files.writeString(tmp, texto, StandardCharsets.UTF_8);
      try {
         Files.move(tmp, p, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
         Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
      }
   }

   /** Renombra el archivo a .corrupto-&lt;fecha&gt;. Devuelve la ruta nueva o null si no se pudo. */
   public static Path apartar(Path p) {
      Path a = p.resolveSibling(p.getFileName() + ".corrupto-" + LocalDateTime.now().format(SELLO));
      try {
         return Files.move(p, a);
      } catch (IOException e) {
         return null;
      }
   }
}
