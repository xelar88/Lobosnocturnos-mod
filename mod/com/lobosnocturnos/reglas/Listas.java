package com.lobosnocturnos.reglas;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Cosas pendientes con vida (17-reglas-remotas.md §4.3): peticiones de TP, tu TP enviado, invitaciones a raid… Cada
 * elemento tiene clave (sin mirar mayúsculas), campos, vida y, si una regla lo pegó, el clic del servidor. Al pasarse
 * de «max» sale el más viejo. Cada cambio avisa al oyente (fuera del candado) con el id de la lista.
 */
public final class Listas {
   /** Definición de una lista. */
   public record Def(long vida, int max, String legado) {
   }

   /** Un elemento vivo. */
   public static final class Item {
      public final String clave;
      public final Map<String, String> campos;
      public final long desde;
      public final long vida;
      public final String regla;
      public volatile String inst;
      public volatile String clic;

      Item(String clave, Map<String, String> campos, long desde, long vida, String regla, String inst) {
         this.clave = clave;
         this.campos = campos;
         this.desde = desde;
         this.vida = vida;
         this.regla = regla;
         this.inst = inst;
      }

      public long restante(long ahora) {
         return Math.max(0L, this.vida - (ahora - this.desde));
      }
   }

   public static final String TP_ENTRANTES = "tp.entrantes";
   public static final String TP_SALIENTE = "tp.saliente";

   private final LongSupplier reloj;
   private final Map<String, Def> defs = new LinkedHashMap<>();
   /** lista -> (clave en minúsculas -> elemento), el más reciente al final. */
   private final Map<String, LinkedHashMap<String, Item>> items = new LinkedHashMap<>();
   private volatile Consumer<String> oyente = l -> {
   };

   public Listas(LongSupplier reloj) {
      this.reloj = reloj;
      definir(Map.of());
   }

   public void oyente(Consumer<String> o) {
      this.oyente = o == null ? l -> {
      } : o;
   }

   /**
    * Cambia las definiciones (documento nuevo). Lo vivo de una lista que sigue se conserva. Si el documento no trae
    * las listas del TP de 6.0.3, se crean con sus valores de siempre (SolicitudesTp las necesita).
    */
   public void definir(Map<String, Documento.Lista> nuevas) {
      Set<String> cambian = new LinkedHashSet<>();
      synchronized (this) {
         Map<String, Def> d = new LinkedHashMap<>();
         for (Map.Entry<String, Documento.Lista> e : nuevas.entrySet()) {
            Documento.Lista l = e.getValue();
            d.put(e.getKey(), new Def(l.vida, l.max, l.legado));
         }
         if (porLegado(d, TP_ENTRANTES) == null) {
            d.put(d.containsKey("tp") ? "_tp" : "tp", new Def(30_000L, 10, TP_ENTRANTES));
         }
         if (porLegado(d, TP_SALIENTE) == null) {
            d.put(d.containsKey("tpSale") ? "_tpSale" : "tpSale", new Def(30_000L, 1, TP_SALIENTE));
         }
         for (String viejo : new ArrayList<>(this.items.keySet())) {
            if (!d.containsKey(viejo)) {
               if (!this.items.remove(viejo).isEmpty()) {
                  cambian.add(viejo);
               }
            }
         }
         this.defs.clear();
         this.defs.putAll(d);
         for (String l : d.keySet()) {
            this.items.computeIfAbsent(l, k -> new LinkedHashMap<>());
         }
      }
      avisar(cambian);
   }

   private static String porLegado(Map<String, Def> d, String legado) {
      for (Map.Entry<String, Def> e : d.entrySet()) {
         if (legado.equals(e.getValue().legado())) {
            return e.getKey();
         }
      }
      return null;
   }

   /** Id de la lista con ese legado («tp.entrantes», «tp.saliente»). Siempre hay una. */
   public synchronized String porLegado(String legado) {
      return porLegado(this.defs, legado);
   }

   public synchronized Def def(String lista) {
      return this.defs.get(lista);
   }

   public synchronized List<String> ids() {
      return new ArrayList<>(this.defs.keySet());
   }

   private void avisar(Set<String> cambian) {
      Consumer<String> o = this.oyente;
      for (String l : cambian) {
         try {
            o.accept(l);
         } catch (Throwable e) {
            System.err.println("[Lobos] Aviso de lista " + l + ": " + e);
         }
      }
   }

   /** Quita lo caducado; devuelve las listas que han cambiado (y avisa). */
   public Set<String> podar() {
      Set<String> cambian = new LinkedHashSet<>();
      synchronized (this) {
         podarSin(cambian);
      }
      avisar(cambian);
      return cambian;
   }

   private void podarSin(Set<String> cambian) {
      long ahora = this.reloj.getAsLong();
      for (Map.Entry<String, LinkedHashMap<String, Item>> e : this.items.entrySet()) {
         Iterator<Item> it = e.getValue().values().iterator();
         while (it.hasNext()) {
            Item x = it.next();
            if (x.restante(ahora) <= 0L) {
               it.remove();
               cambian.add(e.getKey());
            }
         }
      }
   }

   /** Añade o renueva el elemento con esa clave. null si la lista no existe o la clave está vacía. */
   public Item abrir(String lista, String clave, Map<String, String> campos, Long vida, String regla, String inst) {
      if (clave == null || clave.isBlank()) {
         return null;
      }
      Set<String> cambian = new LinkedHashSet<>();
      Item it;
      synchronized (this) {
         Def d = this.defs.get(lista);
         if (d == null) {
            return null;
         }
         podarSin(cambian);
         LinkedHashMap<String, Item> m = this.items.get(lista);
         String k = clave.toLowerCase(Locale.ROOT);
         m.remove(k); // renovado: va al final y sin el clic del anterior (lo pega su propia línea)
         it = new Item(clave, campos == null ? Map.of() : Map.copyOf(campos), this.reloj.getAsLong(),
            vida != null ? vida : d.vida(), regla, inst);
         m.put(k, it);
         while (m.size() > d.max()) {
            m.remove(m.keySet().iterator().next());
         }
         cambian.add(lista);
      }
      avisar(cambian);
      return it;
   }

   /**
    * Cierra por selector: una clave, «*» (todos), «@unica» (el único si solo hay uno) o «@ultima» (el más reciente).
    * Devuelve la clave cerrada (con «*», la del más reciente) o null si no se cerró nada.
    */
   public String cerrar(String lista, String sel) {
      Set<String> cambian = new LinkedHashSet<>();
      String cerrado = null;
      synchronized (this) {
         LinkedHashMap<String, Item> m = this.items.get(lista);
         if (m == null || sel == null) {
            return null;
         }
         podarSin(cambian);
         if (!m.isEmpty()) {
            switch (sel) {
               case "*" -> {
                  cerrado = ultimo(m).clave;
                  m.clear();
               }
               case "@unica" -> {
                  if (m.size() == 1) {
                     cerrado = ultimo(m).clave;
                     m.clear();
                  }
               }
               case "@ultima" -> {
                  Item u = ultimo(m);
                  cerrado = u.clave;
                  m.remove(u.clave.toLowerCase(Locale.ROOT));
               }
               default -> {
                  Item x = m.remove(sel.toLowerCase(Locale.ROOT));
                  cerrado = x == null ? null : x.clave;
               }
            }
         }
         if (cerrado != null) {
            cambian.add(lista);
         }
      }
      avisar(cambian);
      return cerrado;
   }

   /** Cierra el elemento de esa instancia (botón que consume). */
   public boolean cerrarInst(String lista, String inst) {
      Item x = porInst(lista, inst);
      return x != null && cerrar(lista, x.clave) != null;
   }

   /** Pega el clic del servidor al elemento indicado (clave, «@ultima» o «@unica»). */
   public synchronized boolean pegarClic(String lista, String sel, String clic) {
      LinkedHashMap<String, Item> m = this.items.get(lista);
      if (m == null || m.isEmpty() || clic == null) {
         return false;
      }
      Item x = switch (sel) {
         case "@ultima" -> ultimo(m);
         case "@unica" -> m.size() == 1 ? ultimo(m) : null;
         default -> m.get(sel.toLowerCase(Locale.ROOT));
      };
      if (x == null || x.restante(this.reloj.getAsLong()) <= 0L) {
         return false;
      }
      x.clic = clic;
      return true;
   }

   private static Item ultimo(LinkedHashMap<String, Item> m) {
      Item u = null;
      for (Item x : m.values()) {
         u = x;
      }
      return u;
   }

   public synchronized boolean viva(String lista, String clave) {
      LinkedHashMap<String, Item> m = this.items.get(lista);
      if (m == null || clave == null) {
         return false;
      }
      Item x = m.get(clave.toLowerCase(Locale.ROOT));
      return x != null && x.restante(this.reloj.getAsLong()) > 0L;
   }

   /** Elementos vivos de la lista, del que menos le queda al que más. */
   public synchronized List<Item> activas(String lista) {
      LinkedHashMap<String, Item> m = this.items.get(lista);
      List<Item> l = new ArrayList<>();
      if (m == null) {
         return l;
      }
      long ahora = this.reloj.getAsLong();
      for (Item x : m.values()) {
         if (x.restante(ahora) > 0L) {
            l.add(x);
         }
      }
      l.sort((a, b) -> Long.compare(a.restante(ahora), b.restante(ahora)));
      return l;
   }

   public synchronized int cuenta(String lista) {
      return activas(lista).size();
   }

   /** El más reciente vivo, o null. */
   public synchronized Item masReciente(String lista) {
      LinkedHashMap<String, Item> m = this.items.get(lista);
      if (m == null) {
         return null;
      }
      long ahora = this.reloj.getAsLong();
      Item r = null;
      for (Item x : m.values()) {
         if (x.restante(ahora) > 0L) {
            r = x;
         }
      }
      return r;
   }

   public synchronized Item porInst(String lista, String inst) {
      LinkedHashMap<String, Item> m = lista == null ? null : this.items.get(lista);
      if (m == null || inst == null) {
         return null;
      }
      long ahora = this.reloj.getAsLong();
      for (Item x : m.values()) {
         if (inst.equals(x.inst) && x.restante(ahora) > 0L) {
            return x;
         }
      }
      return null;
   }

   /** Al salir del servidor: todo fuera. */
   public void vaciarTodo() {
      Set<String> cambian = new LinkedHashSet<>();
      synchronized (this) {
         for (Map.Entry<String, LinkedHashMap<String, Item>> e : this.items.entrySet()) {
            if (!e.getValue().isEmpty()) {
               e.getValue().clear();
               cambian.add(e.getKey());
            }
         }
      }
      avisar(cambian);
   }

   /** Condición «si» de una regla: «llena», «vacia», «viva:Nick», «!viva:Nick». */
   public boolean condicion(String lista, String c) {
      if ("llena".equals(c)) {
         return cuenta(lista) > 0;
      }
      if ("vacia".equals(c)) {
         return cuenta(lista) == 0;
      }
      if (c != null && c.startsWith("viva:")) {
         return viva(lista, c.substring(5));
      }
      if (c != null && c.startsWith("!viva:")) {
         return !viva(lista, c.substring(6));
      }
      return false;
   }
}
