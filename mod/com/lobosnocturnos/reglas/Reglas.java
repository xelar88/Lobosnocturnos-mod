package com.lobosnocturnos.reglas;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.lobosnocturnos.chat.Envio;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * El motor de reglas en marcha (17-reglas-remotas.md §5): el documento cargado, las listas, las instancias vivas y los
 * botones. Sin Minecraft (lo de fuera va por Salida): lo prueba PruebaReglas en el VPS.
 *
 * Nada se manda al servidor sin un clic del jugador en la web (el puente exige el gesto) o su tecla, y solo sobre una
 * instancia viva; los argumentos salen de los campos que leyó el mod, nunca de la web (salvo regla.enviar con
 * comandos web:true y argumentos tipados). Ritmo propio de cada comando, 500 ms como mínimo entre dos envíos y
 * 10 en 10 s para todos.
 */
public final class Reglas {
   public static final long MIN_ENTRE_ENVIOS = 500L;
   public static final int TOPE_GLOBAL = 10;
   public static final long VENTANA_GLOBAL = 10_000L;
   public static final long CONFIRMAR_MS = 2000L;
   private static final int MAX_INST = 64;

   private static volatile LongSupplier reloj = System::currentTimeMillis;
   private static final Listas LISTAS = new Listas(() -> reloj.getAsLong());
   private static volatile Motor motor;
   private static volatile String origen = "ninguno";
   private static volatile Salida salida = Salida.NULA;
   private static final LinkedHashMap<String, Instancia> INST = new LinkedHashMap<>();
   private static long n;
   private static final Map<String, String> RECUERDO = new ConcurrentHashMap<>();
   private static final Map<String, ArrayDeque<Long>> USOS = new HashMap<>();
   private static final ArrayDeque<Long> GLOBAL = new ArrayDeque<>();
   private static long ultimoEnvio;
   /** Última vez que se pintó un aviso de cada categoría (ocultar «hud» de las líneas que lo acompañan). */
   private static final Map<String, Long> PINTADO = new ConcurrentHashMap<>();
   private static final long PINTADO_MS = 5000L;
   private static String teclaPendiente;
   private static long teclaDesde;

   /** Listas cambiadas mientras se lee una línea: se avisan al final, cuando la instancia (y sus botones) ya existe. */
   private static final ThreadLocal<java.util.Set<String>> DIFERIDAS = new ThreadLocal<>();

   static {
      LISTAS.oyente(l -> {
         java.util.Set<String> d = DIFERIDAS.get();
         if (d != null) {
            d.add(l);
         } else {
            salida.lista(l);
         }
      });
   }

   private Reglas() {
   }

   /** Resultado de un botón, una tecla o regla.enviar. codigo (mirar*: comando, sin_comando): enviado, cerrado, abierto, confirmar, nada, denegado, limite, args, sin_mundo, no_disponible. */
   public record Respuesta(String codigo, String motivo, long esperaMs) {
      public boolean bien() {
         return "enviado".equals(this.codigo) || "cerrado".equals(this.codigo) || "abierto".equals(this.codigo);
      }

      static Respuesta de(String c, String m) {
         return new Respuesta(c, m, 0L);
      }
   }

   public static void salida(Salida s) {
      salida = s == null ? Salida.NULA : s;
   }

   /** Solo pruebas. */
   public static void reloj(LongSupplier r) {
      reloj = r == null ? System::currentTimeMillis : r;
   }

   private static long ahora() {
      return reloj.getAsLong();
   }

   public static Listas listas() {
      return LISTAS;
   }

   public static Motor motor() {
      return motor;
   }

   public static String origen() {
      return origen;
   }

   public static long version() {
      Motor m = motor;
      return m == null ? 0L : m.version;
   }

   /** Pone un documento en marcha (en caliente, entre dos líneas). Lo vivo de las listas que siguen se conserva. */
   public static void instalar(Motor m, String de) {
      if (m == null) {
         return;
      }
      synchronized (Reglas.class) {
         motor = m;
         origen = de;
         LISTAS.definir(m.listas);
      }
      salida.documento(m, de);
   }

   /** Como instalar, pero solo si la versión es MAYOR que la cargada (nunca hacia atrás). true si se ha puesto. */
   public static boolean instalarSiMayor(Motor m, String de) {
      synchronized (Reglas.class) {
         if (m == null || m.version <= version()) {
            return false;
         }
      }
      instalar(m, de);
      return true;
   }

   /** Categorías del documento, por orden (vacío sin documento). */
   public static Map<String, Documento.Categoria> categorias() {
      Motor m = motor;
      return m == null ? Map.of() : m.categorias;
   }

   /** Valor recordado (efecto recordar), o null. */
   public static String recordado(String k) {
      return RECUERDO.get(k);
   }

   private static Motor.Contexto ctx() {
      Salida s = salida;
      return new Motor.Contexto() {
         @Override
         public String yo() {
            return s.yo();
         }

         @Override
         public String servidor() {
            return s.servidor();
         }

         @Override
         public boolean lista(String lista, String condicion) {
            return LISTAS.condicion(lista, condicion);
         }
      };
   }

   /** Solo reconoce (sin efectos), con el contexto del juego. */
   public static Motor.Lectura interpretar(String linea) {
      Motor m = motor;
      return m == null ? null : m.interpretar(linea, ctx());
   }

   /** Avisa (y vacía) las listas que han cambiado durante la línea en curso. */
   private static void avisarDiferidas() {
      java.util.Set<String> d = DIFERIDAS.get();
      if (d == null || d.isEmpty()) {
         return;
      }
      List<String> ls = new ArrayList<>(d);
      d.clear();
      Salida s = salida;
      for (String l : ls) {
         try {
            s.lista(l);
         } catch (Throwable e) {
            System.err.println("[Lobos] Aviso de lista " + l + ": " + e);
         }
      }
   }

   /** Una línea ya limpia del chat. clic = comando run_command que trae la línea, o null. true = ocultarla del chat. */
   public static synchronized boolean lee(String linea, String clic) {
      return lee(linea, clic, null);
   }

   /**
    * Igual; tipo = susurro que el juego ya sabe que lo es por su tipo de chat (msg_command_*), o null: entonces lo
    * decide el texto (Susurro.de, que falla cerrado).
    */
   public static synchronized boolean lee(String linea, String clic, Susurro.Linea tipo) {
      Motor m = motor;
      if (m == null || linea == null || linea.length() > Motor.MAX_LINEA) {
         return false;
      }
      boolean ocultar = false;
      // 3-dic-2026: el jar decide si la línea es un susurro, antes que el documento (Susurro)
      Susurro.Linea sus = tipo != null ? tipo : Susurro.de(linea);
      java.util.Set<String> cambiadas = new java.util.LinkedHashSet<>();
      DIFERIDAS.set(cambiadas);
      try {
         for (Motor.Lectura l : m.todas(linea, ctx())) {
            ocultar |= aplicar(m, l, clic, sus);
         }
         avisarDiferidas();
      } finally {
         DIFERIDAS.remove();
      }
      return ocultar;
   }

   private static String txt(JsonObject o, String k) {
      JsonElement e = o.get(k);
      return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
   }

   /**
    * Aplica una regla a la línea. sus != null (3-dic-2026): la línea es un susurro según el jar. Entonces el guardado va
    * siempre a la conversación de susurros con el nick y el texto que leyó el jar, no se tocan listas (su contenido lo
    * ve la app remota), «recordar» solo guarda ese nick y todo evento sale marcado para el chat sellado.
    */
   private static boolean aplicar(Motor m, Motor.Lectura l, String clic, Susurro.Linea sus) {
      Documento.Regla r = l.regla().r;
      Salida s = salida;
      String yo = s.yo();
      Map<String, String> campos = new LinkedHashMap<>(l.campos());
      boolean botones = r.botones != null && !r.botones.isEmpty();
      boolean web = l.regla().web();
      String inst = r.aviso != null || botones || web ? "r" + (++n) : null;
      String lista = null, clave = null;
      if (r.efectos != null) {
         for (JsonObject ef : r.efectos) {
            if (ef.has("guardar") && sus != null) {
               if (sus.nick() != null) { // sin nick que el jar reconozca no se guarda en ninguna conversación
                  s.guardar(Susurro.CATEGORIA, sus.nick(), sus.texto(), sus.propio(), null, null);
               }
            } else if (ef.has("lista") && sus != null) {
               continue; // de un susurro nada pasa a las listas
            } else if (ef.has("recordar") && sus != null) {
               if (!sus.propio() && sus.nick() != null) {
                  RECUERDO.put(txt(ef, "recordar"), sus.nick());
               }
            } else if (ef.has("guardar")) {
               JsonElement pr = ef.get("propio");
               boolean propio;
               if (pr != null && pr.getAsJsonPrimitive().isBoolean()) {
                  propio = pr.getAsBoolean();
               } else if (pr != null) {
                  String quien = Plantillas.rellenar(pr.getAsString().split("==")[0], campos, yo);
                  propio = yo != null && quien.equalsIgnoreCase(yo);
               } else {
                  propio = false;
               }
               s.guardar(txt(ef, "guardar"), Plantillas.rellenar(txt(ef, "con"), campos, yo), Plantillas.rellenar(txt(ef, "texto"), campos, yo),
                  propio, Plantillas.rellenar(txt(ef, "rango"), campos, yo), Plantillas.rellenar(txt(ef, "clan"), campos, yo));
            } else if (ef.has("lista")) {
               String id = txt(ef, "lista");
               if (ef.has("abrir")) {
                  clave = Plantillas.rellenar(txt(ef, "abrir"), campos, yo);
                  Long vida = ef.has("vida") ? ef.get("vida").getAsLong() : null;
                  if (LISTAS.abrir(id, clave, l.campos(), vida, r.id, inst) != null) {
                     lista = id;
                  }
               } else if (ef.has("cerrar")) {
                  String sel = Plantillas.rellenar(txt(ef, "cerrar"), campos, yo);
                  String cerrado = LISTAS.cerrar(id, sel);
                  campos.put("cerrado", cerrado == null ? "" : cerrado);
               } else if (ef.has("clic") && clic != null) {
                  LISTAS.pegarClic(id, Plantillas.rellenar(txt(ef, "clic"), campos, yo), clic);
               }
            } else if (ef.has("recordar")) {
               String v = Plantillas.rellenar(txt(ef, "valor"), campos, yo);
               if (v != null && !v.isEmpty()) {
                  RECUERDO.put(txt(ef, "recordar"), v);
               }
            } else if (ef.has("leido")) {
               s.leido(txt(ef, "leido"));
            }
         }
      }
      // la instancia antes que nada: el evento «lista» de 6.0.4 lleva sus botones (y va, como en 6.0.3, antes que tpRespuesta)
      Instancia i = null;
      if (inst != null) {
         i = instancia(m, l.regla(), inst, campos, lista, clave);
         if (sus != null) {
            i.deSusurro = true;
            i.susurro = sus.nick();
         }
         if (r.aviso != null || botones) {
            synchronized (INST) {
               INST.put(inst, i);
               podarInst();
            }
         }
      }
      avisarDiferidas();
      if (r.legado != null) {
         JsonObject d = new JsonObject();
         r.legado.datos.forEach((k, v) -> {
            String x = Plantillas.rellenar(v, campos, yo);
            if (x == null || x.isEmpty()) {
               d.add(k, JsonNull.INSTANCE);
            } else {
               d.addProperty(k, x);
            }
         });
         s.evento(r.legado.tipo, d, sus != null);
      }
      boolean pintado = false;
      if (r.aviso == null) {
         // una línea sin aviso propio (el [Unirse] de la raid) se oculta con «hud» si el aviso de su categoría acaba de pintarse
         Long antes = PINTADO.get(r.cat);
         pintado = antes != null && ahora() - antes < PINTADO_MS;
      }
      if (i != null) {
         if (r.aviso != null) {
            pintado = s.aviso(i);
            if (pintado) {
               PINTADO.put(r.cat, ahora());
            }
         }
         if (web) {
            s.evento("regla", json(i), sus != null);
         }
      }
      String oc = l.regla().ocultar();
      String cat = sus != null ? Susurro.CATEGORIA : r.cat; // un susurro se oculta (o no) como susurro, diga lo que diga el documento
      return switch (oc) {
         case "web" -> s.ocultarCat(cat) && s.pintaWeb(cat);
         case "hud" -> s.ocultarCat(cat) && (s.pintaWeb(cat) || pintado);
         default -> false;
      };
   }

   private static int color(String hex, int defecto) {
      if (hex == null || hex.length() != 7) {
         return defecto;
      }
      try {
         return Integer.parseInt(hex.substring(1), 16);
      } catch (NumberFormatException e) {
         return defecto;
      }
   }

   private static Instancia instancia(Motor m, Motor.Compilada c, String inst, Map<String, String> campos, String lista, String clave) {
      Documento.Regla r = c.r;
      Documento.Categoria cat = m.categorias.get(r.cat);
      Documento.Aviso a = r.aviso;
      String yo = salida.yo();
      String titulo = a == null ? cat.nombre : Plantillas.recortar(Plantillas.rellenar(a.titulo, campos, yo), 40);
      String texto = a == null || a.texto == null ? "" : Plantillas.recortar(Plantillas.rellenar(a.texto, campos, yo), 80);
      String narrar = a == null || a.narrar == null ? null : Plantillas.recortar(Plantillas.rellenar(a.narrar, campos, yo), 160);
      String cara = a == null || a.cara == null ? null : Plantillas.rellenar(a.cara, campos, yo);
      if (cara != null && !Envio.nickValido(cara)) {
         cara = null;
      }
      boolean pliega = a != null && Boolean.TRUE.equals(a.pliega);
      int seg = a != null && a.seg != null ? a.seg : pliega ? 5 : 8;
      long desde = ahora();
      List<Documento.Boton> bs = r.botones == null ? List.of() : List.copyOf(r.botones);
      return new Instancia(inst, r.id, r.cat, Map.copyOf(campos), a == null || a.estilo == null ? "panel" : a.estilo, titulo, texto,
         narrar, a != null && a.icono != null ? a.icono : cat.icono, cara, color(a != null ? a.color : null, color(cat.color, 0xFFFFFF)),
         seg, a != null && Boolean.TRUE.equals(a.cuenta), pliega, a != null && a.sonido != null ? a.sonido : cat.sonido, bs,
         lista, lista == null ? null : clave, desde, desde + Math.max(seg, 15) * 1000L);
   }

   private static void podarInst() {
      Iterator<Instancia> it = INST.values().iterator();
      while (it.hasNext()) {
         Instancia i = it.next();
         if (!viva(i) && (INST.size() > MAX_INST / 2 || ahora() - i.desde > 600_000L)) {
            it.remove();
         }
      }
      while (INST.size() > MAX_INST) {
         INST.remove(INST.keySet().iterator().next());
      }
   }

   /** true si la instancia sigue viva (no consumida y con su elemento de lista vivo, o en su tiempo). */
   public static boolean viva(Instancia i) {
      if (i == null || i.consumida) {
         return false;
      }
      return i.lista != null ? LISTAS.porInst(i.lista, i.inst) != null : ahora() < i.hasta;
   }

   /** ms que le quedan (vida del elemento de lista o tiempo propio). */
   public static long restante(Instancia i) {
      if (i == null) {
         return 0L;
      }
      if (i.lista != null) {
         Listas.Item x = LISTAS.porInst(i.lista, i.inst);
         return x == null ? 0L : x.restante(ahora());
      }
      return Math.max(0L, i.hasta - ahora());
   }

   public static Instancia instancia(String inst) {
      synchronized (INST) {
         return inst == null ? null : INST.get(inst);
      }
   }

   /** La instancia viva más reciente de una categoría (conCuenta: solo las de cuenta atrás), o null. */
   public static Instancia masRecienteViva(String cat, boolean conCuenta) {
      Instancia r = null;
      synchronized (INST) {
         for (Instancia i : INST.values()) {
            if (i.cat.equals(cat) && (!conCuenta || i.cuenta) && viva(i)) {
               r = i;
            }
         }
      }
      return r;
   }

   /** Cuántas instancias vivas con cuenta atrás tiene una categoría. */
   public static int vivas(String cat) {
      int k = 0;
      synchronized (INST) {
         for (Instancia i : INST.values()) {
            if (i.cat.equals(cat) && i.cuenta && viva(i)) {
               k++;
            }
         }
      }
      return k;
   }

   /**
    * La instancia viva más reciente con un botón de esa tecla («si»/«no»), o null. 6.1.0: primero las que te piden algo
    * (un TP entrante); tu propia petición saliente solo si no hay otra: si no, «No» cancelaba tu TP en vez de rechazar
    * el que te acababa de llegar.
    */
   public static Instancia conTecla(String tecla) {
      Instancia r = null, propia = null;
      String saliente = LISTAS.porLegado(Listas.TP_SALIENTE);
      synchronized (INST) {
         for (Instancia i : INST.values()) {
            if (i.boton(tecla) != null && viva(i) && !i.deSusurro()) { // re-revisión: una tecla nunca actúa sobre un susurro
               if (saliente != null && saliente.equals(i.lista)) {
                  propia = i;
               } else {
                  r = i;
               }
            }
         }
      }
      return r != null ? r : propia;
   }

   // ---------------------------------------------------------------- acciones

   /** Botón de una instancia (tecla del jugador o chat sellado). */
   public static synchronized Respuesta accion(String inst, String boton) {
      return accion(inst, boton, false);
   }

   public static synchronized Respuesta accion(String inst, String boton, boolean sinSusurros) {
      return accion(inst, boton, sinSusurros, false, null);
   }

   /**
    * Qué mandaría ese botón, sin mandarlo ni gastar nada (para la confirmación nativa, 3-dic-2026): código «comando» con
    * el comando exacto en motivo(), «sin_comando» si el botón no manda nada al servidor, o el error de accion().
    */
   public static synchronized Respuesta mirarAccion(String inst, String boton, boolean sinSusurros) {
      return accion(inst, boton, sinSusurros, true, null);
   }

   /** Como accion(), pero solo si el comando sigue siendo exactamente el que se enseñó al jugador. */
   public static synchronized Respuesta accion(String inst, String boton, boolean sinSusurros, String esperado) {
      return accion(inst, boton, sinSusurros, false, esperado);
   }

   /**
    * Botón de una instancia (clic en la web con gesto, o tecla). sinSusurros (3-dic-2026): lo pide la app remota con el
    * chat sellado en el jar; los botones de un susurro no le valen. Y desde cualquier sitio, un botón de un susurro solo
    * puede llevar {nick} (el que leyó el jar) en su comando o ruta, y la ruta solo al chat (#/chat/…): el texto nunca
    * sale en un comando ni en una ruta.
    */
   private static Respuesta accion(String inst, String boton, boolean sinSusurros, boolean soloMirar, String esperado) {
      Instancia i = instancia(inst);
      if (i == null || !viva(i)) {
         return Respuesta.de("denegado", "ya no está");
      }
      if (sinSusurros && i.deSusurro()) {
         return Respuesta.de("denegado", "sellado");
      }
      Documento.Boton b = boton == null ? null : i.botonId(boton);
      if (b == null) {
         return Respuesta.de("denegado", "botón");
      }
      Listas.Item item = i.lista == null ? null : LISTAS.porInst(i.lista, i.inst);
      Map<String, String> campos = item != null ? item.campos : i.campos;
      if (i.deSusurro()) {
         item = null;
         campos = i.susurro == null ? Map.of() : Map.of("nick", i.susurro);
      }
      String codigo;
      if (b.cmd != null) {
         Motor m = motor;
         Motor.Cmd c = m == null ? null : m.comandos.get(b.cmd);
         if (c == null) {
            return Respuesta.de("denegado", "comando retirado");
         }
         if (i.deSusurro()) {
            return Respuesta.de("denegado", "susurro"); // re-revisión: un susurro no manda comandos, ni con {nick}
         }
         String comando;
         try {
            comando = Plantilla.resolver(c.plantilla, campos);
         } catch (IllegalArgumentException e) {
            return Respuesta.de("args", e.getMessage());
         }
         if (item != null && item.clic != null && c.clic != null) {
            String delServidor = Plantilla.usarClic(c.clic, item.clic);
            if (delServidor != null) {
               comando = delServidor;
            }
         }
         if (Plantilla.sensible(comando)) {
            return Respuesta.de("denegado", "ese comando solo lo escribe el jugador"); // permisos, dinero o destructivo
         }
         if (soloMirar) {
            return Respuesta.de("comando", comando);
         }
         if (esperado != null && !esperado.equals(comando)) {
            return Respuesta.de("denegado", "el comando ha cambiado");
         }
         long espera = tomar(c);
         if (espera > 0L) {
            return new Respuesta("limite", "espera", espera);
         }
         if (!salida.enviar(comando)) {
            return Respuesta.de("sin_mundo", "sin conexión con el servidor");
         }
         codigo = "enviado";
      } else if (soloMirar) {
         return Respuesta.de("sin_comando", null);
      } else if (b.abrir != null) {
         if (i.deSusurro() && (i.susurro == null || !soloNick(b.abrir) || !b.abrir.startsWith("#/chat/"))) {
            return Respuesta.de("denegado", "susurro");
         }
         salida.abrir(Plantillas.rellenar(b.abrir, campos, salida.yo()));
         codigo = "abierto";
      } else {
         codigo = "cerrado";
      }
      if (Boolean.TRUE.equals(b.cerrar) || !Boolean.FALSE.equals(b.consume)) {
         i.consumida = true;
         if (i.lista != null) {
            LISTAS.cerrarInst(i.lista, i.inst);
         }
      }
      return Respuesta.de(codigo, null);
   }

   /** true si la plantilla no tiene más hueco que {nick} (lo único que se puede sacar de un susurro). */
   static boolean soloNick(String plantilla) {
      if (plantilla == null) {
         return false;
      }
      String sin = plantilla.replace("{nick}", "");
      return sin.indexOf('{') < 0 && sin.indexOf('}') < 0;
   }

   /** Tecla «Acción rápida: Sí/No»: el botón de esa tecla del aviso vivo más reciente. Responde con un aviso corto. */
   public static synchronized Respuesta tecla(String cual) {
      Instancia i = conTecla(cual);
      if (i == null) {
         salida.corto(null, "Nada pendiente", "", true);
         return Respuesta.de("nada", null);
      }
      Documento.Boton b = i.boton(cual);
      long t = ahora();
      if (Boolean.TRUE.equals(b.confirmar)) {
         String clave = i.inst + "|" + cual;
         if (!clave.equals(teclaPendiente) || t - teclaDesde > CONFIRMAR_MS) {
            teclaPendiente = clave;
            teclaDesde = t;
            salida.corto(i.cat, "Pulsa otra vez para confirmar", b.texto, false);
            return Respuesta.de("confirmar", null);
         }
      }
      teclaPendiente = null;
      Respuesta r = accion(i.inst, b.id);
      String quien = i.clave != null ? i.clave : i.campos.getOrDefault("nick", "");
      switch (r.codigo()) {
         case "enviado", "cerrado", "abierto" -> salida.corto(i.cat, b.texto + (quien.isEmpty() ? "" : " · " + quien), "", false);
         case "limite" -> salida.corto(i.cat, "Espera un momento", "", true);
         default -> salida.corto(i.cat, "No se pudo: " + b.texto, r.motivo() == null ? "" : r.motivo(), true);
      }
      return r;
   }

   /** regla.enviar: solo comandos web:true, con argumentos tipados. */
   public static synchronized Respuesta enviarWeb(String cmd, Map<String, String> args) {
      return enviarWeb(cmd, args, false, null);
   }

   /** Qué mandaría regla.enviar, sin mandarlo ni gastar ritmo: «comando» con el comando exacto en motivo(), o el error. */
   public static synchronized Respuesta mirarWeb(String cmd, Map<String, String> args) {
      return enviarWeb(cmd, args, true, null);
   }

   /** Como enviarWeb(), pero solo si el comando sigue siendo exactamente el que se enseñó al jugador. */
   public static synchronized Respuesta enviarWeb(String cmd, Map<String, String> args, String esperado) {
      return enviarWeb(cmd, args, false, esperado);
   }

   private static Respuesta enviarWeb(String cmd, Map<String, String> args, boolean soloMirar, String esperado) {
      Motor m = motor;
      if (m == null) {
         return Respuesta.de("no_disponible", "sin reglas");
      }
      Motor.Cmd c = cmd == null ? null : m.comandos.get(cmd);
      if (c == null || !c.web) {
         return Respuesta.de("denegado", "comando");
      }
      String serv = salida.servidor();
      List<String> sv = m.doc.servidores;
      if (serv == null || sv != null && !sv.isEmpty() && !sv.contains("*") && !sv.contains(serv)) {
         return Respuesta.de("no_disponible", "fuera de los servidores de las reglas");
      }
      String comando;
      try {
         comando = Plantilla.resolver(c.plantilla, args);
      } catch (IllegalArgumentException e) {
         return Respuesta.de("args", e.getMessage());
      }
      // 3-dic-2026: aunque el documento diga web:true (Validador ya lo apaga), la web no manda comandos sensibles
      if (Plantilla.sensible(c.plantilla) || Plantilla.sensible(comando)) {
         return Respuesta.de("denegado", "comando");
      }
      if (soloMirar) {
         return Respuesta.de("comando", comando);
      }
      if (esperado != null && !esperado.equals(comando)) {
         return Respuesta.de("denegado", "el comando ha cambiado");
      }
      long espera = tomar(c);
      if (espera > 0L) {
         return new Respuesta("limite", "espera", espera);
      }
      return salida.enviar(comando) ? Respuesta.de("enviado", null) : Respuesta.de("sin_mundo", "sin conexión con el servidor");
   }

   /** Ritmo: 0 si se puede (y lo apunta); si no, los ms que faltan. */
   private static long tomar(Motor.Cmd c) {
      long t = ahora();
      long espera = Math.max(0L, ultimoEnvio + MIN_ENTRE_ENVIOS - t);
      while (!GLOBAL.isEmpty() && t - GLOBAL.peekFirst() >= VENTANA_GLOBAL) {
         GLOBAL.pollFirst();
      }
      if (GLOBAL.size() >= TOPE_GLOBAL) {
         espera = Math.max(espera, GLOBAL.peekFirst() + VENTANA_GLOBAL - t);
      }
      ArrayDeque<Long> u = USOS.computeIfAbsent(c.id, k -> new ArrayDeque<>());
      long mayor = 0L;
      for (long[] lim : c.ritmo) {
         mayor = Math.max(mayor, lim[1]);
      }
      while (!u.isEmpty() && t - u.peekFirst() >= mayor) {
         u.pollFirst();
      }
      for (long[] lim : c.ritmo) {
         int dentro = 0;
         long viejo = Long.MAX_VALUE;
         for (Iterator<Long> it = u.descendingIterator(); it.hasNext(); ) {
            long x = it.next();
            if (t - x >= lim[1]) {
               break;
            }
            dentro++;
            if (dentro == lim[0]) {
               viejo = x;
            }
         }
         if (dentro >= lim[0]) {
            espera = Math.max(espera, viejo + lim[1] - t);
         }
      }
      if (espera > 0L) {
         return espera;
      }
      u.addLast(t);
      GLOBAL.addLast(t);
      ultimoEnvio = t;
      return 0L;
   }

   /** Tick (cada segundo basta): caducan los elementos de las listas. */
   public static void tick() {
      LISTAS.podar();
   }

   /** Al salir del servidor: nada pendiente sobrevive. */
   public static void olvidar() {
      LISTAS.vaciarTodo();
      synchronized (INST) {
         INST.clear();
      }
   }

   /** Solo pruebas: vuelve al estado de arranque. */
   public static synchronized void reiniciar() {
      olvidar();
      RECUERDO.clear();
      PINTADO.clear();
      USOS.clear();
      GLOBAL.clear();
      ultimoEnvio = 0L;
      teclaPendiente = null;
      n = 0;
   }

   // ---------------------------------------------------------------- JSON para la web

   private static String hex(int c) {
      return String.format("#%06X", c & 0xFFFFFF);
   }

   private static JsonObject campos(Map<String, String> c) {
      JsonObject o = new JsonObject();
      c.forEach(o::addProperty);
      return o;
   }

   private static JsonArray botones(Instancia i) {
      JsonArray a = new JsonArray();
      for (Documento.Boton b : i.botones) {
         JsonObject o = new JsonObject();
         o.addProperty("id", b.id);
         o.addProperty("texto", b.texto);
         o.addProperty("tecla", b.tecla);
         o.addProperty("confirmar", Boolean.TRUE.equals(b.confirmar));
         a.add(o);
      }
      return a;
   }

   /** Evento «regla». */
   public static JsonObject json(Instancia i) {
      JsonObject o = new JsonObject();
      o.addProperty("inst", i.inst);
      o.addProperty("regla", i.regla);
      o.addProperty("cat", i.cat);
      o.add("campos", campos(i.campos));
      o.addProperty("estilo", i.estilo);
      o.addProperty("titulo", i.titulo);
      o.addProperty("texto", i.texto);
      o.addProperty("icono", i.icono);
      o.addProperty("cara", i.cara);
      o.addProperty("color", hex(i.color));
      o.add("botones", botones(i));
      o.addProperty("lista", i.lista);
      o.addProperty("clave", i.clave);
      if (i.lista != null || !i.botones.isEmpty()) {
         o.addProperty("restanteMs", restante(i));
      } else {
         o.add("restanteMs", JsonNull.INSTANCE);
      }
      o.addProperty("ts", i.desde);
      return o;
   }

   /** Evento «lista». */
   public static JsonObject listaJson(String lista) {
      JsonObject o = new JsonObject();
      o.addProperty("id", lista);
      JsonArray items = new JsonArray();
      long t = ahora();
      for (Listas.Item x : LISTAS.activas(lista)) {
         JsonObject e = new JsonObject();
         e.addProperty("inst", x.inst);
         e.addProperty("clave", x.clave);
         e.add("campos", campos(x.campos));
         e.addProperty("restanteMs", x.restante(t));
         Instancia i = instancia(x.inst);
         e.add("botones", i == null || i.consumida ? new JsonArray() : botones(i));
         items.add(e);
      }
      o.add("items", items);
      return o;
   }

   /** Op reglas.estado. */
   public static JsonObject estado() {
      Motor m = motor;
      JsonObject r = new JsonObject();
      r.addProperty("version", m == null ? 0L : m.version);
      r.addProperty("motor", Motor.REV);
      r.addProperty("origen", origen);
      r.addProperty("cargadas", m == null ? 0 : m.reglas.size());
      JsonArray desc = new JsonArray();
      List<String[]> ds = m == null ? List.of() : new ArrayList<>(m.descartadas);
      if (m != null) {
         for (Motor.Compilada c : m.reglas) {
            if (c.apagada()) {
               ds.add(new String[]{c.id, "apagada: regex demasiado lenta"});
            }
         }
      }
      for (String[] d : ds) {
         JsonObject o = new JsonObject();
         o.addProperty("id", d[0]);
         o.addProperty("motivo", d[1]);
         desc.add(o);
      }
      r.add("descartadas", desc);
      JsonArray cats = new JsonArray();
      categorias().forEach((id, c) -> {
         JsonObject o = new JsonObject();
         o.addProperty("id", id);
         o.addProperty("nombre", c.nombre);
         o.addProperty("color", c.color);
         o.addProperty("icono", c.icono);
         o.addProperty("ocultable", !Boolean.FALSE.equals(c.ocultable));
         o.addProperty("orden", c.orden == null ? 0 : c.orden);
         cats.add(o);
      });
      r.add("categorias", cats);
      JsonArray web = new JsonArray();
      if (m != null) {
         m.comandos.values().stream().filter(c -> c.web).forEach(c -> web.add(c.id));
      }
      r.add("comandosWeb", web);
      JsonObject ls = new JsonObject();
      for (String id : LISTAS.ids()) {
         ls.add(id, listaJson(id).get("items"));
      }
      r.add("listas", ls);
      return r;
   }
}
