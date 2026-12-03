package com.lobosnocturnos.chat;
import com.lobosnocturnos.nucleo.Canal;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Almacen unico de todo lo leido: conversaciones de susurros, chat de clan, chat
 * de alianza y quien es del clan. Guarda a disco en segundo plano y descarta lo
 * mas viejo de 3 dias. Todo acceso a las colecciones va bajo `this`, y quien lee
 * recibe SIEMPRE una copia para no chocar con quien escribe desde el hilo del juego.
 */
public final class Bandeja {
   private static final Bandeja UNICA = new Bandeja();
   private static final long CADUCIDAD = 3L * 24 * 60 * 60 * 1000;
   private static final int TOPE = 500;
   private static final File ARCHIVO = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("lobosnocturnos-historial.json").toFile();
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

   private final Map<String, List<Mensaje>> susurros = new LinkedHashMap<>();
   private final Map<String, String> nombreReal = new LinkedHashMap<>(); // clave en minuscula -> nombre con su capitalizacion
   private final List<Mensaje> clan = new ArrayList<>(); // 6.0.0: ya no entra nada (el chat del clan es de la web); se carga y se guarda tal cual
   private final List<Mensaje> alianza = new ArrayList<>();
   private final int[] noLeidos = new int[Canal.values().length];
   private final Map<String, Integer> noLeidosCon = new LinkedHashMap<>(); // susurros sin leer por conversacion (clave en minuscula)
   private static final java.util.List<Oyente> OYENTES = new java.util.concurrent.CopyOnWriteArrayList<>();
   private volatile int version = 0;
   private volatile boolean sucio = false;

   private Bandeja() {
   }

   public static Bandeja get() {
      return UNICA;
   }

   /** Quien quiere enterarse de lo que entra (el puente con la web). Se llama desde el hilo que anota. */
   public interface Oyente {
      /** canal SUSURRO (con = el otro) o ALIANZA (con = null). */
      void mensaje(Canal canal, String con, Mensaje m);

      /** Cambian los no leidos sin mensaje nuevo (leido, borrado). */
      default void leidos() {
      }
   }

   public static void oyente(Oyente o) {
      OYENTES.add(o);
   }

   private static void avisar(Canal c, String con, Mensaje m) {
      for (Oyente o : OYENTES) {
         try {
            o.mensaje(c, con, m);
         } catch (Throwable e) {
            System.err.println("[Lobos] Oyente de la bandeja: " + e);
         }
      }
   }

   private static void avisarLeidos() {
      for (Oyente o : OYENTES) {
         try {
            o.leidos();
         } catch (Throwable e) {
            System.err.println("[Lobos] Oyente de la bandeja: " + e);
         }
      }
   }

   public int version() {
      return this.version;
   }

   private void cambio() {
      this.version++;
      this.sucio = true;
   }

   // ---------- entrada ----------

   public synchronized void anotarSusurro(String conValor, String texto, boolean propio) {
      String nombre = limpiarNombre(conValor);
      if (nombre == null || texto == null || texto.isBlank()) {
         return;
      }
      String clave = nombre.toLowerCase(java.util.Locale.ROOT);
      List<Mensaje> conv = this.susurros.remove(clave);
      if (conv == null) {
         conv = new ArrayList<>();
      }
      Mensaje nuevo = new Mensaje(propio ? "Yo" : nombre, texto.trim(), propio, null, "");
      conv.add(nuevo);
      recortar(conv);
      this.susurros.put(clave, conv); // reinsertar deja la conversacion reciente al final
      if (!propio) {
         this.nombreReal.put(clave, nombre); // conserva la capitalizacion real del otro
      } else {
         this.nombreReal.putIfAbsent(clave, nombre);
      }
      if (!propio) {
         this.noLeidos[Canal.SUSURRO.indice]++;
         this.noLeidosCon.merge(clave, 1, Integer::sum);
      }
      cambio();
      avisar(Canal.SUSURRO, this.nombreReal.getOrDefault(clave, nombre), nuevo);
   }

   public synchronized void anotarAlianza(String autor, String texto, boolean propio, String rango, String etiquetaClan) {
      if (texto == null || texto.isBlank()) {
         return;
      }
      Mensaje nuevo = new Mensaje(autor, texto.trim(), propio, rango, etiquetaClan);
      this.alianza.add(nuevo);
      recortar(this.alianza);
      if (!propio) {
         this.noLeidos[Canal.ALIANZA.indice]++;
      }
      cambio();
      avisar(Canal.ALIANZA, null, nuevo);
   }

   // ---------- lectura (siempre copia) ----------

   public synchronized List<String> conversaciones() {
      List<String> l = new ArrayList<>(this.susurros.size());
      for (String clave : this.susurros.keySet()) {
         l.add(this.nombreReal.getOrDefault(clave, clave)); // nombre con su capitalizacion
      }
      java.util.Collections.reverse(l); // la mas reciente primero
      return l;
   }

   public synchronized List<Mensaje> susurro(String nombre) {
      if (nombre == null) {
         return new ArrayList<>();
      }
      List<Mensaje> c = this.susurros.get(nombre.toLowerCase(java.util.Locale.ROOT));
      return c == null ? new ArrayList<>() : new ArrayList<>(c);
   }

   public synchronized void asegurarConversacion(String nombre) {
      if (nombre != null && !nombre.isBlank()) {
         String clave = nombre.toLowerCase(java.util.Locale.ROOT);
         boolean nueva = !this.susurros.containsKey(clave);
         if (nueva) {
            this.susurros.put(clave, new ArrayList<>());
         }
         this.nombreReal.putIfAbsent(clave, nombre);
         if (nueva) {
            cambio(); // si ya existia no cambia nada: no hace falta rehacer la ventana
         }
      }
   }

   public synchronized void borrarConversacion(String nombre) {
      if (nombre != null && this.susurros.remove(nombre.toLowerCase(java.util.Locale.ROOT)) != null) {
         this.nombreReal.remove(nombre.toLowerCase(java.util.Locale.ROOT));
         quitarNoLeidos(nombre.toLowerCase(java.util.Locale.ROOT));
         cambio();
         avisarLeidos();
      }
   }

   /** Da por leida una conversacion de susurros. */
   public synchronized void limpiarConversacion(String nombre) {
      if (nombre != null && quitarNoLeidos(nombre.toLowerCase(java.util.Locale.ROOT))) {
         avisarLeidos();
      }
   }

   public synchronized int noLeidosCon(String nombre) {
      return nombre == null ? 0 : this.noLeidosCon.getOrDefault(nombre.toLowerCase(java.util.Locale.ROOT), 0);
   }

   private boolean quitarNoLeidos(String clave) {
      Integer n = this.noLeidosCon.remove(clave);
      if (n == null || n == 0) {
         return false;
      }
      int i = Canal.SUSURRO.indice;
      this.noLeidos[i] = Math.max(0, this.noLeidos[i] - n);
      return true;
   }

   public synchronized List<Mensaje> mensajesAlianza() {
      return new ArrayList<>(this.alianza);
   }

   // ---------- no leidos ----------

   public int noLeidos(Canal c) {
      // el contador de TP son las solicitudes vivas, no un acumulador aparte
      return c == Canal.TP ? SolicitudesTp.cuenta() : this.noLeidos[c.indice];
   }

   public synchronized void limpiar(Canal c) {
      if (c != Canal.TP && this.noLeidos[c.indice] != 0) {
         this.noLeidos[c.indice] = 0;
         if (c == Canal.SUSURRO) {
            this.noLeidosCon.clear();
         }
         avisarLeidos();
      }
   }

   private static void recortar(List<Mensaje> l) {
      while (l.size() > TOPE) {
         l.remove(0);
      }
   }

   private static String limpiarNombre(String s) {
      if (s == null) {
         return null;
      }
      String n = s.trim();
      return n.isEmpty() ? null : n;
   }

   // ---------- persistencia ----------

   /** Guarda ahora mismo si hay cambios (al desconectar). Espera a una escritura en curso. */
   public void guardarYa() {
      synchronized (ESCRITURA) {
         if (!this.sucio) {
            return;
         }
         this.sucio = false;
         guardar();
      }
   }

   private final Object aviso = new Object();

   public void arrancarGuardado() {
      Thread t = new Thread(() -> {
         while (true) {
            try {
               synchronized (this.aviso) {
                  this.aviso.wait(20000L);
               }
            } catch (InterruptedException e) {
               return;
            }
            guardarYa();
         }
      }, "Lobos-Historial");
      t.setDaemon(true);
      t.start();
   }

   private synchronized Foto tomarFoto() {
      long corte = System.currentTimeMillis() - CADUCIDAD;
      Foto f = new Foto();
      for (Map.Entry<String, List<Mensaje>> e : this.susurros.entrySet()) {
         List<Guardado> l = new ArrayList<>();
         for (Mensaje m : e.getValue()) {
            if (m.momento >= corte) {
               l.add(new Guardado(m));
            }
         }
         if (!l.isEmpty()) {
            f.susurros.put(e.getKey(), l);
         }
      }
      for (Mensaje m : this.clan) {
         if (m.momento >= corte) {
            f.clan.add(new Guardado(m));
         }
      }
      for (Mensaje m : this.alianza) {
         if (m.momento >= corte) {
            f.alianza.add(new Guardado(m));
         }
      }
      return f;
   }

   private static final Object ESCRITURA = new Object();

   /** Un solo escritor a la vez; se escribe a .tmp y se renombra, asi un cierre a medias no corrompe el historial. */
   private void guardar() {
      synchronized (ESCRITURA) {
         try {
            Foto f = tomarFoto();
            com.lobosnocturnos.nucleo.Almacen.guardar(ARCHIVO.toPath(), f, GSON);
         } catch (Throwable e) {
            System.err.println("[Lobos] No se pudo guardar el historial: " + e.getMessage());
         }
      }
   }

   public synchronized void cargar() {
      try {
         if (!ARCHIVO.exists()) {
            return;
         }
         try (FileReader r = new FileReader(ARCHIVO, java.nio.charset.StandardCharsets.UTF_8)) {
            Type tipo = new TypeToken<Foto>() {}.getType();
            Foto f = GSON.fromJson(r, tipo);
            if (f == null) {
               return;
            }
            long corte = System.currentTimeMillis() - CADUCIDAD;
            if (f.susurros != null) {
               for (Map.Entry<String, List<Guardado>> e : f.susurros.entrySet()) {
                  List<Mensaje> conv = new ArrayList<>();
                  for (Guardado g : e.getValue()) {
                     if (g.momento >= corte) {
                        conv.add(g.aMensaje());
                     }
                  }
                  if (!conv.isEmpty()) {
                     String clave = e.getKey().toLowerCase(java.util.Locale.ROOT);
                     this.susurros.put(clave, conv);
                     for (Mensaje m : conv) {
                        if (!m.propio) {
                           this.nombreReal.put(clave, m.autor); // recupera la capitalizacion del historial
                           break;
                        }
                     }
                     this.nombreReal.putIfAbsent(clave, e.getKey());
                  }
               }
            }
            cargarLista(f.clan, this.clan, corte);
            cargarLista(f.alianza, this.alianza, corte);
         }
      } catch (Throwable e) {
         System.err.println("[Lobos] No se pudo cargar el historial: " + e.getMessage());
         // se aparta el archivo roto para que el siguiente guardado no lo machaque
         com.lobosnocturnos.nucleo.Almacen.apartar(ARCHIVO.toPath());
      }
   }

   private static void cargarLista(List<Guardado> origen, List<Mensaje> destino, long corte) {
      if (origen != null) {
         for (Guardado g : origen) {
            if (g.momento >= corte) {
               destino.add(g.aMensaje());
            }
         }
      }
   }

   // --- estructuras que Gson serializa ---

   private static final class Foto {
      Map<String, List<Guardado>> susurros = new LinkedHashMap<>();
      List<Guardado> clan = new ArrayList<>();
      List<Guardado> alianza = new ArrayList<>();
   }

   private static final class Guardado {
      String autor, texto, rango, etiquetaClan;
      boolean propio;
      long momento;

      Guardado() {
      }

      Guardado(Mensaje m) {
         this.autor = m.autor;
         this.texto = m.texto;
         this.propio = m.propio;
         this.rango = m.rango;
         this.etiquetaClan = m.etiquetaClan;
         this.momento = m.momento;
      }

      Mensaje aMensaje() {
         return new Mensaje(this.autor, this.texto, this.propio, this.rango, this.etiquetaClan, this.momento);
      }
   }
}
