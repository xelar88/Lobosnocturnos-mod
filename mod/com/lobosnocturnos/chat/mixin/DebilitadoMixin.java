package com.lobosnocturnos.chat.mixin;

import com.cobblemon.mod.common.client.net.battle.BattleFaintHandler;
import com.cobblemon.mod.common.net.messages.client.battle.BattleFaintPacket;
import com.lobosnocturnos.chat.Puntos;
import net.minecraft.class_310;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Unico gancho del mod: avisa a Puntos de cada Pokemon debilitado en combate. */
@Mixin(value = BattleFaintHandler.class, remap = false)
public class DebilitadoMixin {
   @Inject(
      method = "handle(Lcom/cobblemon/mod/common/net/messages/client/battle/BattleFaintPacket;Lnet/minecraft/class_310;)V",
      at = @At("HEAD"),
      require = 0
   )
   private void lobos$alDebilitar(BattleFaintPacket packet, class_310 client, CallbackInfo ci) {
      try {
         Puntos.alDebilitar(packet.getPnx());
      } catch (Throwable ignorado) {
      }
   }
}
