# ProGuard - Lobos Nocturnos (solo ofuscacion, sin optimizar ni encoger)
# Renombra las clases/campos/metodos de com.lobosnocturnos.** y quita info de depuracion
# (nombres de variables locales). Minecraft, Fabric y el resto de libs van como -libraryjars
# (nunca se renombran). Las -libraryjars las genera compilar.sh en app-libs.pro.

-dontshrink
-dontoptimize
-dontusemixedcaseclassnames           # evita choques a/A en discos sin distincion de mayusculas
-keeppackagenames com.lobosnocturnos.chat.mixin   # el paquete del mixin debe seguir igual
-dontnote
-verbose

# Atributos: se conservan los que hacen falta en runtime y se tiran los de depuracion.
#  Signature            -> Gson reconstruye tipos genericos (List<Seccion>, Map<..>, List<Fila>...)
#  *Annotation*         -> Mixin lee @Mixin/@Inject/@At; Fabric lee sus anotaciones
#  InnerClasses/Enclosing -> clases anidadas de config (Preferencias$Datos, Config$Seccion...) y TypeToken
#  (6.0.0: fuera el ranking nativo, Presencia$Tabla/$Ranking/$Fila; los campos de config que ya no se usan siguen)
#  LineNumberTable      -> para que el mapping sirva de verdad al leer crash logs
# Se TIRAN LocalVariableTable y LocalVariableTypeTable (nombres de variables) = info de depuracion.
-keepattributes Signature,Exceptions,InnerClasses,EnclosingMethod,*Annotation*,LineNumberTable
-renamesourcefileattribute SourceFile

# -------- Lo que se resuelve por NOMBRE y NO se puede renombrar --------

# 1) Entrypoint: fabric.mod.json lo nombra por String y Fabric lo instancia con el ctor vacio.
-keep public class com.lobosnocturnos.arranque.LobosNocturnos {
    public <init>();
    public void onInitializeClient();
}

# 2) Mixin entero: mixins.json referencia la clase por nombre dentro de su paquete; Mixin lee
#    la clase, sus anotaciones y el metodo inyectado desde el bytecode. Se conserva todo.
-keep class com.lobosnocturnos.chat.mixin.** { *; }

# 3) Campos que Gson serializa/deserializa (sin @SerializedName -> el nombre del campo ES la
#    clave JSON). Se conservan los NOMBRES de campo y los constructores; la clase puede renombrarse.
#    Configs que los jugadores ya tienen en disco:
-keepclassmembers class com.lobosnocturnos.nucleo.Preferencias$Datos { <fields>; <init>(...); }   # lobosnocturnos.json
-keepclassmembers class com.lobosnocturnos.chat.Bandeja$Foto     { <fields>; <init>(...); }   # lobosnocturnos-historial.json
-keepclassmembers class com.lobosnocturnos.chat.Bandeja$Guardado { <fields>; <init>(...); }
-keepclassmembers class com.lobosnocturnos.criadores.Config         { <fields>; <init>(...); }   # lobosnocturnos_criadores.json
-keepclassmembers class com.lobosnocturnos.criadores.Config$Seccion { <fields>; <init>(...); }
-keepclassmembers class com.lobosnocturnos.criadores.Config$Categoria { <fields>; <init>(...); }
-keepclassmembers class com.lobosnocturnos.criadores.Config$PlanGuardado { <fields>; <init>(...); }   # 6.0.6: planes de crianza guardados
#    Protocolo con el worker (los nombres de campo tienen que cuadrar con el JSON del servidor):
-keepclassmembers class com.lobosnocturnos.chat.Presencia$Respuesta{ <fields>; <init>(...); }
-keepclassmembers class com.lobosnocturnos.chat.Puntos$Respuesta   { <fields>; <init>(...); }
-keepclassmembers class com.lobosnocturnos.chat.Premios$Premio     { <fields>; <init>(...); }   # premios de /ping y /kill (5.17.0)
# Nota: criadores/Nuevos (List<String>) y criadores/Exportar (Map con claves String literales) NO mapean
# nombres de campo Java a JSON, asi que no necesitan reglas.

# 4) Enums: conserva values()/valueOf() por si algo los usa por nombre.
-keepclassmembers,allowoptimization enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# -------- Ruido de libs de terceros (tenemos todas como -libraryjars; con -dontshrink/-dontoptimize
#          las referencias que les falten entre ellas son inocuas) --------
-dontwarn com.cobblemon.**
-dontwarn kotlin.**
-dontwarn kotlinx.**
-dontwarn com.google.**
-dontwarn io.netty.**
-dontwarn org.apache.**
-dontwarn org.slf4j.**
-dontwarn org.spongepowered.**
-dontwarn org.jetbrains.**
-dontwarn com.mojang.**
# MethodHandle.invoke()/invokeExact() son signature-polymorphic: ProGuard no resuelve su
# descriptor sintetico (Clan usa hayDatos.invoke()). Aviso inocuo.
-dontwarn java.lang.invoke.MethodHandle

# MCEF / JCEF (navegador del receptor): libreria externa, nunca se renombra
-dontwarn com.cinemamod.**
-dontwarn org.cef.**

# 6.0.4: reglas remotas. El documento lo lee Gson por nombre de campo (las claves del JSON del worker y de la caché):
-keepclassmembers class com.lobosnocturnos.reglas.Documento           { <fields>; <init>(...); }
-keepclassmembers class com.lobosnocturnos.reglas.Documento$Categoria { <fields>; <init>(...); }
-keepclassmembers class com.lobosnocturnos.reglas.Documento$Lista     { <fields>; <init>(...); }
-keepclassmembers class com.lobosnocturnos.reglas.Documento$Comando   { <fields>; <init>(...); }
-keepclassmembers class com.lobosnocturnos.reglas.Documento$Regla     { <fields>; <init>(...); }
-keepclassmembers class com.lobosnocturnos.reglas.Documento$Aviso     { <fields>; <init>(...); }
-keepclassmembers class com.lobosnocturnos.reglas.Documento$Boton     { <fields>; <init>(...); }
-keepclassmembers class com.lobosnocturnos.reglas.Documento$Legado    { <fields>; <init>(...); }
-keepclassmembers class com.lobosnocturnos.reglas.Documento$Pruebas   { <fields>; <init>(...); }
-keepclassmembers class com.lobosnocturnos.reglas.Documento$Caso      { <fields>; <init>(...); }
#    lobosnocturnos.json: lo que elige el jugador para cada categoría nueva
-keepclassmembers class com.lobosnocturnos.nucleo.Preferencias$PrefCat { <fields>; <init>(...); }
