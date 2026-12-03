package com.lobosnocturnos.reglas;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lobosnocturnos.nucleo.Rutas;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Valida un documento de reglas y lo compila en un Motor (17-reglas-remotas.md §4 y §6). Lo estructural (raíz,
 * categorías, listas, comandos, lista negra) rechaza el documento entero; una regla mala solo se descarta, salvo que
 * se descarte más del 20 %. Cada regla pasa sus propias «pruebas» antes de valer.
 */
public final class Validador {
   public static final int MAX_BYTES = 65_536;
   private static final Gson GSON = new Gson();
   private static final Pattern ID_CAT = Pattern.compile("[a-z0-9-]{1,20}");
   private static final Pattern ID_LISTA = Pattern.compile("[a-z][a-zA-Z0-9-]{0,19}");
   private static final Pattern ID_CMD = Pattern.compile("[a-z0-9.-]{1,24}");
   private static final Pattern ID_REGLA = Pattern.compile("[a-z][a-zA-Z0-9.-]{0,31}");
   private static final Pattern ID_BOTON = Pattern.compile("[a-z0-9-]{1,16}");
   private static final Pattern COLOR = Pattern.compile("#[0-9A-Fa-f]{6}");
   private static final Pattern ICONO = Pattern.compile("[a-z0-9_.-]{1,32}:[a-z0-9_./-]{1,64}");
   private static final Pattern RARO = Pattern.compile("[\\p{Cntrl}\\u00a7\\u200b-\\u200f\\u202a-\\u202e\\u2066-\\u2069]");
   private static final Pattern RUTA = Pattern.compile("#/[a-z0-9_{}-]{1,40}(/[a-zA-Z0-9_{}-]{1,40}){0,4}");
   private static final Set<String> SONIDOS = Set.of("susurro", "alianza", "tp", "clan", "puntos");
   private static final Set<String> SERVIDORES = Set.of("diosesmon", "otro", "local", "*");
   /** Nick de las pruebas del documento: «yo». */
   public static final String YO_PRUEBAS = "Lobo_Prueba";

   private Validador() {
   }

   /** Resultado: motor (si vale) o error (si se rechaza entero). */
   public record Resultado(Motor motor, String error) {
      public boolean vale() {
         return this.motor != null;
      }
   }

   /** Carga un documento (el JSON del «cuerpo»). Nunca lanza. */
   public static Resultado cargar(String json) {
      try {
         if (json == null || json.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return new Resultado(null, "tamaño");
         }
         Documento d = GSON.fromJson(json, Documento.class);
         if (d == null) {
            return new Resultado(null, "formato");
         }
         return compilar(d);
      } catch (RuntimeException e) {
         return new Resultado(null, "formato: " + e.getClass().getSimpleName());
      }
   }

   private static Resultado no(String motivo) {
      return new Resultado(null, motivo);
   }

   private static boolean textoLimpio(String s, int min, int max) {
      return s != null && s.length() >= min && s.length() <= max && !RARO.matcher(s).find();
   }

   private static Resultado compilar(Documento d) {
      if (d.formato == null || d.formato != 1) {
         return no("formato");
      }
      if (d.motor == null || d.motor < 1) {
         return no("motor");
      }
      if (d.motor > Motor.REV) {
         return no("motor " + d.motor + " (este jar sabe " + Motor.REV + ")");
      }
      if (d.version == null || d.version < 1) {
         return no("version");
      }
      if (!Rutas.ID.equals(d.clan)) {
         return no("clan");
      }
      if (d.servidores != null) {
         if (d.servidores.size() > 8) {
            return no("servidores");
         }
         for (String s : d.servidores) {
            if (!SERVIDORES.contains(s)) {
               return no("servidor " + s);
            }
         }
      }
      // categorías
      if (d.categorias == null || d.categorias.isEmpty() || d.categorias.size() > 16) {
         return no("categorias (1 a 16)");
      }
      List<Map.Entry<String, Documento.Categoria>> cats = new ArrayList<>(d.categorias.entrySet());
      for (Map.Entry<String, Documento.Categoria> e : cats) {
         Documento.Categoria c = e.getValue();
         if (!ID_CAT.matcher(e.getKey()).matches() || c == null) {
            return no("categoria " + e.getKey());
         }
         if (!textoLimpio(c.nombre, 1, 24) || c.color == null || !COLOR.matcher(c.color).matches()
               || c.icono != null && !ICONO.matcher(c.icono).matches() || !sonidoValido(c.sonido)) {
            return no("categoria " + e.getKey() + ": nombre, color, icono o sonido");
         }
      }
      cats.sort((a, b) -> Integer.compare(a.getValue().orden == null ? 0 : a.getValue().orden, b.getValue().orden == null ? 0 : b.getValue().orden));
      Map<String, Documento.Categoria> catOrden = new LinkedHashMap<>();
      cats.forEach(e -> catOrden.put(e.getKey(), e.getValue()));
      // listas
      Map<String, Documento.Lista> listas = d.listas == null ? Map.of() : d.listas;
      if (listas.size() > 8) {
         return no("listas (8 como mucho)");
      }
      Set<String> legados = new HashSet<>();
      for (Map.Entry<String, Documento.Lista> e : listas.entrySet()) {
         Documento.Lista l = e.getValue();
         if (!ID_LISTA.matcher(e.getKey()).matches() || l == null || l.vida == null || l.vida < 1000 || l.vida > 600_000
               || l.max == null || l.max < 1 || l.max > 20) {
            return no("lista " + e.getKey());
         }
         if (l.legado != null && (!"tp.entrantes".equals(l.legado) && !"tp.saliente".equals(l.legado) || !legados.add(l.legado))) {
            return no("lista " + e.getKey() + ": legado");
         }
      }
      // comandos
      Map<String, Documento.Comando> cmds = d.comandos == null ? Map.of() : d.comandos;
      if (cmds.size() > 32) {
         return no("comandos (32 como mucho)");
      }
      Map<String, Motor.Cmd> comandos = new LinkedHashMap<>();
      for (Map.Entry<String, Documento.Comando> e : cmds.entrySet()) {
         Documento.Comando c = e.getValue();
         if (!ID_CMD.matcher(e.getKey()).matches() || c == null) {
            return no("comando " + e.getKey());
         }
         String mal = Plantilla.revisar(c.plantilla);
         if (mal != null) {
            return no("comando " + e.getKey() + ": " + mal);
         }
         Pattern clic = null;
         if (c.clic != null) {
            try {
               clic = Plantilla.clic(c.clic);
            } catch (IllegalArgumentException ex) {
               return no("comando " + e.getKey() + ": " + ex.getMessage());
            }
            // el clic del servidor solo puede sustituir al mismo comando (raids accept → raids accept Nick), nunca a otro
            if (!c.clic.split("[ (]")[0].equals(c.plantilla.split(" ")[0])) {
               return no("comando " + e.getKey() + ": el clic no es el mismo comando que la plantilla");
            }
         }
         long[][] ritmo = ritmo(c.ritmo);
         if (ritmo == null) {
            return no("comando " + e.getKey() + ": ritmo");
         }
         comandos.put(e.getKey(), new Motor.Cmd(e.getKey(), c.plantilla, Boolean.TRUE.equals(c.web) && !Plantilla.sensible(c.plantilla), clic, ritmo));
      }
      // reglas
      if (d.reglas == null || d.reglas.isEmpty() || d.reglas.size() > 200) {
         return no("reglas (1 a 200)");
      }
      List<Motor.Compilada> buenas = new ArrayList<>();
      List<String[]> descartadas = new ArrayList<>();
      Set<String> ids = new HashSet<>();
      int contadas = 0;
      for (Documento.Regla r : d.reglas) {
         if (r == null) {
            descartadas.add(new String[]{"?", "regla vacía"});
            contadas++;
            continue;
         }
         if (Boolean.FALSE.equals(r.activa)) {
            continue; // publicada pero apagada: ni cuenta ni se descarta
         }
         contadas++;
         String id = r.id == null ? "?" : r.id;
         Motor.Compilada c;
         try {
            if (r.id == null || !ID_REGLA.matcher(r.id).matches() || !ids.add(r.id)) {
               throw new IllegalArgumentException("id no válido o repetido");
            }
            c = regla(r, catOrden, listas, comandos);
            String fallo = probar(c);
            if (fallo != null) {
               throw new IllegalArgumentException(fallo);
            }
            c.excesos = 0; // lo que gastaron sus pruebas no cuenta en el juego
         } catch (IllegalArgumentException ex) { // incluye PatternSyntaxException
            descartadas.add(new String[]{id, ex.getMessage()});
            continue;
         }
         buenas.add(c);
      }
      if (buenas.isEmpty() || descartadas.size() * 5 > contadas) {
         return no("demasiadas reglas descartadas (" + descartadas.size() + " de " + contadas + "): "
            + (descartadas.isEmpty() ? "" : descartadas.get(0)[0] + ": " + descartadas.get(0)[1]));
      }
      return new Resultado(new Motor(d, buenas, catOrden, comandos, descartadas), null);
   }

   private static boolean sonidoValido(String s) {
      return s == null || SONIDOS.contains(s) || s.matches("minecraft:[a-z0-9_.]{1,64}");
   }

   /** "enviar" o [n, ms]; null si no vale. */
   static long[][] ritmo(JsonElement r) {
      if (r == null || r.isJsonNull()) {
         return null;
      }
      if (r.isJsonPrimitive() && "enviar".equals(r.getAsString())) {
         return new long[][]{{5, 5000}, {20, 60000}};
      }
      if (r.isJsonArray()) {
         JsonArray a = r.getAsJsonArray();
         if (a.size() == 2 && a.get(0).isJsonPrimitive() && a.get(1).isJsonPrimitive()) {
            try {
               long n = a.get(0).getAsLong(), ms = a.get(1).getAsLong();
               if (n >= 1 && n <= 20 && ms >= 500 && ms <= 3_600_000 && ms / n >= 500) {
                  return new long[][]{{n, ms}};
               }
            } catch (RuntimeException ignorado) {
               return null;
            }
         }
      }
      return null;
   }

   private static void exigir(boolean ok, String motivo) {
      if (!ok) {
         throw new IllegalArgumentException(motivo);
      }
   }

   private static Motor.Compilada regla(Documento.Regla r, Map<String, Documento.Categoria> cats, Map<String, Documento.Lista> listas,
                                        Map<String, Motor.Cmd> cmds) {
      exigir(r.cat != null && cats.containsKey(r.cat), "cat");
      exigir(r.contiene != null && r.contiene.length() >= 3 && r.contiene.length() <= 40
         && r.contiene.equals(r.contiene.toLowerCase(Locale.ROOT)) && !RARO.matcher(r.contiene).find(), "contiene (3-40, minúsculas)");
      List<String> nombres = new ArrayList<>();
      String mal = Subconjunto.revisar(r.patron, nombres);
      exigir(mal == null, mal);
      Pattern p = Pattern.compile(r.patron, Boolean.TRUE.equals(r.i) ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0);
      Map<String, String> grupos = new LinkedHashMap<>();
      for (String n : nombres) {
         grupos.put(n, Tipos.tipo(n));
      }
      Set<String> campos = grupos.keySet();
      if (r.si != null) {
         exigir(r.si.size() <= 4, "si");
         for (Map.Entry<String, String> e : r.si.entrySet()) {
            String k = e.getKey(), v = e.getValue();
            if (k != null && k.startsWith("lista:")) {
               exigir(listas.containsKey(k.substring(6)), "si: lista");
               exigir(v != null && (v.equals("llena") || v.equals("vacia") || v.matches("!?viva:\\{[a-z]+[0-9]?\\}")), "si: condición de lista");
               exigir(Plantillas.huecoDesconocido(v, campos) == null, "si: hueco");
            } else {
               exigir(campos.contains(k) && ("yo".equals(v) || "!yo".equals(v)), "si: " + k);
            }
         }
      }
      boolean abreLista = false;
      if (r.efectos != null) {
         exigir(r.efectos.size() <= 6, "efectos (6 como mucho)");
         for (JsonObject ef : r.efectos) {
            abreLista |= efecto(ef, campos, cats, listas);
         }
      }
      if (r.aviso != null) {
         Documento.Aviso a = r.aviso;
         exigir(a.estilo == null || "panel".equals(a.estilo) || "corto".equals(a.estilo), "aviso: estilo");
         exigir(a.titulo != null && textoLimpio(a.titulo, 1, 60) && a.titulo.indexOf('\n') < 0, "aviso: titulo");
         exigir(a.texto == null || textoLimpio(a.texto, 0, 120), "aviso: texto");
         exigir(a.narrar == null || textoLimpio(a.narrar, 0, 160), "aviso: narrar");
         for (String t : new String[]{a.titulo, a.texto, a.narrar, a.cara}) {
            exigir(Plantillas.huecoDesconocido(t, campos) == null, "aviso: hueco");
         }
         exigir(a.cara == null || a.cara.matches("\\{nick[0-9]?\\}"), "aviso: cara");
         exigir(a.color == null || COLOR.matcher(a.color).matches(), "aviso: color");
         exigir(a.icono == null || ICONO.matcher(a.icono).matches(), "aviso: icono");
         exigir(a.seg == null || a.seg >= 1 && a.seg <= 60, "aviso: seg");
         exigir(sonidoValido(a.sonido), "aviso: sonido");
      }
      if (r.botones != null && !r.botones.isEmpty()) {
         exigir(r.botones.size() <= 3, "botones (3 como mucho)");
         exigir(r.aviso != null || abreLista, "botones sin aviso ni lista");
         Set<String> bids = new HashSet<>();
         for (Documento.Boton b : r.botones) {
            exigir(b != null && b.id != null && ID_BOTON.matcher(b.id).matches() && bids.add(b.id), "botón: id");
            exigir(textoLimpio(b.texto, 1, 16), "botón " + b.id + ": texto");
            int formas = (b.cmd != null ? 1 : 0) + (b.abrir != null ? 1 : 0) + (Boolean.TRUE.equals(b.cerrar) ? 1 : 0);
            exigir(formas == 1, "botón " + b.id + ": cmd, abrir o cerrar (uno)");
            if (b.cmd != null) {
               Motor.Cmd c = cmds.get(b.cmd);
               exigir(c != null, "botón " + b.id + ": comando " + b.cmd);
               for (String tok : c.plantilla.split(" ")) {
                  if (tok.startsWith("{")) {
                     exigir(campos.contains(tok.substring(1, tok.length() - 1)), "botón " + b.id + ": falta el campo " + tok);
                  }
               }
            }
            if (b.abrir != null) {
               exigir(RUTA.matcher(b.abrir).matches() && Plantillas.huecoDesconocido(b.abrir, campos) == null, "botón " + b.id + ": abrir");
            }
            exigir(b.tecla == null || "si".equals(b.tecla) || "no".equals(b.tecla), "botón " + b.id + ": tecla");
         }
      }
      exigir(r.ocultar == null || "no".equals(r.ocultar) || "web".equals(r.ocultar) || "hud".equals(r.ocultar), "ocultar");
      if (r.legado != null) {
         exigir("tpRespuesta".equals(r.legado.tipo) || "chatFallo".equals(r.legado.tipo), "legado: tipo");
         exigir(r.legado.datos != null && r.legado.datos.size() <= 6, "legado: datos");
         for (Map.Entry<String, String> e : r.legado.datos.entrySet()) {
            exigir(e.getKey().matches("[a-z][a-zA-Z]{0,15}") && textoLimpio(e.getValue(), 0, 64)
               && Plantillas.huecoDesconocido(e.getValue(), campos) == null, "legado: " + e.getKey());
         }
      }
      List<String> servs = null;
      if (r.servidores != null) {
         for (String s : r.servidores) {
            exigir(SERVIDORES.contains(s), "servidores");
         }
         servs = List.copyOf(r.servidores);
      }
      exigir(r.pruebas != null && r.pruebas.si != null && !r.pruebas.si.isEmpty() && r.pruebas.si.size() <= 10
         && (r.pruebas.no == null || r.pruebas.no.size() <= 10), "pruebas (al menos una «si»)");
      return new Motor.Compilada(r, p, grupos, servs);
   }

   /** Valida un efecto; true si abre una lista. */
   private static boolean efecto(JsonObject ef, Set<String> campos, Map<String, Documento.Categoria> cats, Map<String, Documento.Lista> listas) {
      exigir(ef != null, "efecto vacío");
      if (ef.has("guardar")) {
         String g = texto(ef, "guardar");
         exigir("susurros".equals(g) || "alianza".equals(g), "guardar: susurros o alianza");
         for (String k : new String[]{"con", "texto", "rango", "clan"}) {
            String v = texto(ef, k);
            exigir(("con".equals(k) || "texto".equals(k)) ? v != null : true, "guardar: " + k);
            exigir(v == null || Plantillas.huecoDesconocido(v, campos) == null && v.length() <= 40, "guardar: " + k);
         }
         JsonElement pr = ef.get("propio");
         exigir(pr == null || pr.isJsonPrimitive() && (pr.getAsJsonPrimitive().isBoolean()
            || pr.getAsString().matches("\\{nick[0-9]?\\}==\\{yo\\}")), "guardar: propio");
         return false;
      }
      if (ef.has("lista")) {
         String l = texto(ef, "lista");
         exigir(l != null && listas.containsKey(l), "lista " + l);
         int formas = (ef.has("abrir") ? 1 : 0) + (ef.has("cerrar") ? 1 : 0) + (ef.has("clic") ? 1 : 0);
         exigir(formas == 1, "lista: abrir, cerrar o clic (uno)");
         if (ef.has("abrir")) {
            String v = texto(ef, "abrir");
            exigir(v != null && v.matches("\\{[a-z]+[0-9]?\\}") && campos.contains(v.substring(1, v.length() - 1)), "lista: abrir");
            if (ef.has("vida")) {
               JsonElement ve = ef.get("vida");
               exigir(ve.isJsonPrimitive() && ve.getAsJsonPrimitive().isNumber(), "lista: vida");
               long vida = ve.getAsLong();
               exigir(vida >= 1000 && vida <= 600_000, "lista: vida");
            }
            return true;
         }
         String sel = texto(ef, ef.has("cerrar") ? "cerrar" : "clic");
         exigir(sel != null && (sel.equals("*") && ef.has("cerrar") || sel.equals("@unica") || sel.equals("@ultima")
            || sel.matches("\\{[a-z]+[0-9]?\\}") && campos.contains(sel.substring(1, sel.length() - 1))), "lista: selector");
         return false;
      }
      if (ef.has("recordar")) {
         exigir("responder".equals(texto(ef, "recordar")), "recordar: responder");
         String v = texto(ef, "valor");
         exigir(v != null && Plantillas.huecoDesconocido(v, campos) == null, "recordar: valor");
         return false;
      }
      if (ef.has("leido")) {
         exigir(cats.containsKey(texto(ef, "leido")), "leido: categoría");
         return false;
      }
      throw new IllegalArgumentException("efecto desconocido");
   }

   private static String texto(JsonObject o, String k) {
      JsonElement e = o.get(k);
      return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : null;
   }

   /** Contexto de las pruebas: yo = Lobo_Prueba, cualquier servidor y las condiciones de lista se dan por buenas. */
   private static final Motor.Contexto PRUEBAS = new Motor.Contexto() {
      @Override
      public String yo() {
         return YO_PRUEBAS;
      }

      @Override
      public String servidor() {
         return null;
      }

      @Override
      public boolean lista(String lista, String condicion) {
         return true;
      }
   };

   /** Las «pruebas» de una regla: null si pasan; si no, cuál falla. */
   static String probar(Motor.Compilada c) {
      for (Documento.Caso k : c.r.pruebas.si) {
         if (k == null || k.linea == null) {
            return "prueba vacía";
         }
         Map<String, String> campos = Motor.encaja(c, k.linea);
         if (campos == null || !Motor.cumple(c, campos, PRUEBAS)) {
            return "no encaja con su prueba «" + Plantillas.recortar(k.linea, 60) + "»";
         }
         if (k.campos != null) {
            for (Map.Entry<String, String> e : k.campos.entrySet()) {
               if (!String.valueOf(e.getValue()).equals(campos.get(e.getKey()))) {
                  return "campo " + e.getKey() + " = «" + campos.get(e.getKey()) + "» en «" + Plantillas.recortar(k.linea, 60) + "»";
               }
            }
         }
      }
      if (c.r.pruebas.no != null) {
         for (String l : c.r.pruebas.no) {
            Map<String, String> campos = l == null ? null : Motor.encaja(c, l);
            if (campos != null && Motor.cumple(c, campos, PRUEBAS)) {
               return "encaja con «" + Plantillas.recortar(l, 60) + "», que no debía";
            }
         }
      }
      return c.apagada() ? "regex demasiado lenta" : null;
   }
}
