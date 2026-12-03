package com.lobosnocturnos.reglas;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Un documento de reglas ya validado y compilado (lo arma Validador). interpretar() no tiene efectos: es lo que prueban
 * PruebaReglas y las «pruebas» del propio documento. Los efectos los aplica Reglas.
 */
public final class Motor {
   /** Revisión del motor de este jar: un documento con «motor» mayor se ignora. */
   public static final int REV = 1;
   /** Línea más larga que se lee. */
   public static final int MAX_LINEA = 512;
   /** Lecturas de carácter por regex antes de cortarla. */
   public static final int MAX_LECTURAS = 100_000;
   /** Excesos con los que una regla se apaga hasta reiniciar. */
   public static final int MAX_EXCESOS = 3;

   public final Documento doc;
   public final long version;
   public final List<Compilada> reglas;
   /** Categorías por orden. */
   public final Map<String, Documento.Categoria> categorias;
   public final Map<String, Documento.Lista> listas;
   public final Map<String, Cmd> comandos;
   /** Reglas descartadas al cargar: {id, motivo}. */
   public final List<String[]> descartadas;

   Motor(Documento doc, List<Compilada> reglas, Map<String, Documento.Categoria> categorias, Map<String, Cmd> comandos,
         List<String[]> descartadas) {
      this.doc = doc;
      this.version = doc.version;
      this.reglas = Collections.unmodifiableList(reglas);
      this.categorias = Collections.unmodifiableMap(categorias);
      this.listas = doc.listas == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(doc.listas));
      this.comandos = Collections.unmodifiableMap(comandos);
      this.descartadas = Collections.unmodifiableList(descartadas);
   }

   /** Un comando de la lista blanca, ya revisado. */
   public static final class Cmd {
      public final String id;
      public final String plantilla;
      public final boolean web;
      public final Pattern clic;
      /** Límites {n, ms}. */
      public final long[][] ritmo;

      Cmd(String id, String plantilla, boolean web, Pattern clic, long[][] ritmo) {
         this.id = id;
         this.plantilla = plantilla;
         this.web = web;
         this.clic = clic;
         this.ritmo = ritmo;
      }
   }

   /** Una regla compilada. */
   public static final class Compilada {
      public final Documento.Regla r;
      public final String id;
      final Pattern patron;
      /** nombre de grupo -> tipo, en orden. */
      final Map<String, String> grupos;
      final String contiene;
      final List<String> servidores;
      volatile int excesos;

      Compilada(Documento.Regla r, Pattern patron, Map<String, String> grupos, List<String> servidores) {
         this.r = r;
         this.id = r.id;
         this.patron = patron;
         this.grupos = grupos;
         this.contiene = r.contiene;
         this.servidores = servidores;
      }

      public boolean apagada() {
         return this.excesos >= MAX_EXCESOS;
      }

      public int excesos() {
         return this.excesos;
      }

      public boolean seguir() {
         return Boolean.TRUE.equals(this.r.seguir);
      }

      public String ocultar() {
         return this.r.ocultar == null ? "no" : this.r.ocultar;
      }

      public boolean web() {
         return !Boolean.FALSE.equals(this.r.web);
      }
   }

   /** Lo que una regla ha leído en una línea. */
   public record Lectura(Compilada regla, Map<String, String> campos) {
      public String id() {
         return this.regla.id;
      }
   }

   /** Lo que el motor necesita saber del momento para las condiciones «si» y los servidores. */
   public interface Contexto {
      /** Tu nick, o null. */
      String yo();

      /** "diosesmon", "otro", "local" o null (las pruebas: vale todo). */
      String servidor();

      /** Condición sobre una lista: «llena», «vacia», «viva:Nick», «!viva:Nick». */
      boolean lista(String lista, String condicion);
   }

   /** La primera regla que encaja (y cumple «si»), o null. */
   public Lectura interpretar(String linea, Contexto ctx) {
      List<Lectura> l = todas(linea, ctx);
      return l.isEmpty() ? null : l.get(0);
   }

   /** Las reglas que encajan, en orden, parando en la primera sin «seguir». */
   public List<Lectura> todas(String linea, Contexto ctx) {
      if (linea == null || linea.isEmpty() || linea.length() > MAX_LINEA) {
         return List.of();
      }
      String minus = linea.toLowerCase(Locale.ROOT);
      List<Lectura> res = new ArrayList<>(1);
      String serv = ctx == null ? null : ctx.servidor();
      if (serv != null && !vale(this.doc.servidores, serv)) {
         return res;
      }
      for (Compilada c : this.reglas) {
         if (c.apagada() || !minus.contains(c.contiene)) {
            continue;
         }
         if (serv != null && c.servidores != null && !vale(c.servidores, serv)) {
            continue;
         }
         Map<String, String> campos = encaja(c, linea);
         if (campos == null || !cumple(c, campos, ctx)) {
            continue;
         }
         res.add(new Lectura(c, campos));
         if (!c.seguir()) {
            break;
         }
      }
      return res;
   }

   private static boolean vale(List<String> servidores, String serv) {
      return servidores == null || servidores.isEmpty() || servidores.contains("*") || servidores.contains(serv);
   }

   /** Campos de la línea según la regla (sin condiciones), o null si no encaja. */
   static Map<String, String> encaja(Compilada c, String linea) {
      Matcher m = c.patron.matcher(new Contador(linea, MAX_LECTURAS));
      try {
         if (!m.matches()) {
            return null;
         }
      } catch (Contador.Excedido e) {
         c.excesos++;
         if (c.apagada()) {
            System.err.println("[Lobos] Regla " + c.id + " apagada hasta reiniciar: su regex es demasiado lenta.");
         }
         return null;
      }
      Map<String, String> campos = new LinkedHashMap<>();
      for (Map.Entry<String, String> g : c.grupos.entrySet()) {
         String v = Tipos.validar(g.getValue(), m.group(g.getKey()));
         if (v == null) {
            return null;
         }
         campos.put(g.getKey(), v);
      }
      return campos;
   }

   static boolean cumple(Compilada c, Map<String, String> campos, Contexto ctx) {
      if (c.r.si == null || c.r.si.isEmpty()) {
         return true;
      }
      for (Map.Entry<String, String> e : c.r.si.entrySet()) {
         String k = e.getKey(), v = e.getValue();
         if (k.startsWith("lista:")) {
            if (ctx != null && !ctx.lista(k.substring(6), Plantillas.rellenar(v, campos, ctx.yo()))) {
               return false;
            }
         } else {
            String campo = campos.get(k);
            String yo = ctx == null ? null : ctx.yo();
            boolean esYo = yo != null && campo != null && campo.equalsIgnoreCase(yo);
            if ("yo".equals(v) && !esYo || "!yo".equals(v) && esYo) {
               return false;
            }
         }
      }
      return true;
   }
}
