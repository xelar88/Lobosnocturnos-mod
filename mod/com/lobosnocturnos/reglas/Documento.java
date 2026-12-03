package com.lobosnocturnos.reglas;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Map;

/**
 * Documento de reglas remotas (docs/rediseno/v3/17-reglas-remotas.md §4), tal como lo lee Gson. Los nombres de campo
 * son las claves del JSON: el .pro los conserva. Todo en tipos envoltorio para saber qué falta; lo que no se conoce
 * se ignora (un documento más nuevo del mismo motor no rompe el jar).
 */
public final class Documento {
   public Integer formato;
   public Integer motor;
   public Long version;
   public String fecha;
   public String clan;
   public List<String> servidores;
   public Map<String, Categoria> categorias;
   public Map<String, Lista> listas;
   public Map<String, Comando> comandos;
   public List<Regla> reglas;

   public static final class Categoria {
      public String nombre;
      public String color;
      public String icono;
      public Boolean panel;
      public String sonido;
      public Boolean ocultable;
      public Integer orden;
   }

   public static final class Lista {
      public Long vida;
      public Integer max;
      public String legado;
   }

   public static final class Comando {
      public String plantilla;
      public JsonElement ritmo;
      public Boolean web;
      public String clic;
   }

   public static final class Regla {
      public String id;
      public String cat;
      public String contiene;
      public String patron;
      public Boolean i;
      public Map<String, String> si;
      public List<JsonObject> efectos;
      public Aviso aviso;
      public List<Boton> botones;
      public String ocultar;
      public Boolean web;
      public Legado legado;
      public Boolean seguir;
      public List<String> servidores;
      public Boolean activa;
      public Pruebas pruebas;
   }

   public static final class Aviso {
      public String estilo;
      public String titulo;
      public String texto;
      public String icono;
      public String cara;
      public String color;
      public Integer seg;
      public Boolean cuenta;
      public Boolean pliega;
      public String sonido;
      public String narrar;
   }

   public static final class Boton {
      public String id;
      public String texto;
      public String cmd;
      public Boolean cerrar;
      public String abrir;
      public String tecla;
      public Boolean consume;
      public Boolean confirmar;
   }

   public static final class Legado {
      public String tipo;
      public Map<String, String> datos;
   }

   public static final class Pruebas {
      public List<Caso> si;
      public List<String> no;
   }

   public static final class Caso {
      public String linea;
      public Map<String, String> campos;
   }
}
