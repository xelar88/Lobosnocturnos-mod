package com.lobosnocturnos.arranque;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.minecraft.class_2561;

/**
 * Comandos del cliente: /lobos (abre la app), /lobos ajustes, /lobos perfil [nick], /lobos rendimiento [log] y
 * /lobos &lt;sección&gt;.
 * La lista de secciones no va en el jar: cualquier nombre válido se pasa a la app tal cual.
 * 6.0.3: el argumento &lt;sección&gt; no admite las palabras que ya son literales (ajustes, perfil, rendimiento), así
 * Brigadier no avisa de ambigüedad en el log al entrar a cada mundo.
 */
final class Comandos {
   private static final java.util.Set<String> LITERALES = java.util.Set.of("ajustes", "perfil", "rendimiento");
   private static final com.mojang.brigadier.exceptions.SimpleCommandExceptionType RESERVADA =
      new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(new com.mojang.brigadier.LiteralMessage("sección"));

   /** Una palabra que no sea uno de los literales de /lobos. */
   static final class Seccion implements com.mojang.brigadier.arguments.ArgumentType<String> {
      @Override
      public String parse(com.mojang.brigadier.StringReader r) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
         int inicio = r.getCursor();
         String s = r.readUnquotedString();
         if (s.isEmpty() || LITERALES.contains(s.toLowerCase(java.util.Locale.ROOT))) {
            r.setCursor(inicio);
            throw RESERVADA.createWithContext(r);
         }
         return s;
      }

      @Override
      public java.util.Collection<String> getExamples() {
         return java.util.List.of("wiki", "chat");
      }
   }

   private Comandos() {
   }

   static void registrar() {
      ClientCommandRegistrationCallback.EVENT.register((disp, acceso) -> disp.register(
         ClientCommandManager.literal("lobos")
            .executes(c -> {
               Entradas.pedir(Entradas.Destino.APP, null);
               return 1;
            })
            .then(ClientCommandManager.literal("ajustes").executes(c -> {
               Entradas.pedir(Entradas.Destino.AJUSTES, null);
               return 1;
            }))
            .then(ClientCommandManager.literal("perfil")
               .executes(c -> {
                  Entradas.pedir(Entradas.Destino.PERFIL, null);
                  return 1;
               })
               .then(ClientCommandManager.argument("nick", StringArgumentType.word()).executes(c -> {
                  String n = StringArgumentType.getString(c, "nick");
                  if (!n.matches("[A-Za-z0-9_]{2,16}")) {
                     c.getSource().sendError(class_2561.method_43470("Nick no válido."));
                     return 0;
                  }
                  Entradas.pedir(Entradas.Destino.PERFIL, n);
                  return 1;
               })))
            .then(ClientCommandManager.literal("rendimiento")
               .executes(c -> {
                  Entradas.pedir(Entradas.Destino.RENDIMIENTO, null);
                  return 1;
               })
               .then(ClientCommandManager.literal("log").executes(c -> {
                  com.lobosnocturnos.nucleo.Medidor.volcar();
                  c.getSource().sendFeedback(class_2561.method_43470("Medidor volcado al log (latest.log)."));
                  return 1;
               })))
            .then(ClientCommandManager.argument("seccion", new Seccion()).executes(c -> {
               String s = c.getArgument("seccion", String.class).toLowerCase(java.util.Locale.ROOT);
               if (!Entradas.SECCION.matcher(s).matches()) {
                  c.getSource().sendError(class_2561.method_43470("Sección no válida."));
                  return 0;
               }
               Entradas.pedir("wiki".equals(s) ? Entradas.Destino.WIKI : Entradas.Destino.APP, s);
               return 1;
            }))));
   }
}
