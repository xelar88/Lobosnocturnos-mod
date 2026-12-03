package com.lobosnocturnos.chat.mixin;

import com.cobblemon.mod.common.client.net.battle.BattleMessageHandler;
import com.cobblemon.mod.common.net.messages.client.battle.BattleMessagePacket;
import com.lobosnocturnos.chat.Puntos;
import net.minecraft.class_310;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Mensajes del combate: el "X won!" contra un entrenador NPC suma puntos. */
@Mixin(value = BattleMessageHandler.class, remap = false)
public class VictoriaMixin {
   @Inject(
      method = "handle(Lcom/cobblemon/mod/common/net/messages/client/battle/BattleMessagePacket;Lnet/minecraft/class_310;)V",
      at = @At("HEAD"),
      require = 0
   )
   private void lobos$alMensaje(BattleMessagePacket packet, class_310 client, CallbackInfo ci) {
      try {
         Puntos.alMensaje(packet.getMessages());
      } catch (Throwable ignorado) {
      }
   }
}
