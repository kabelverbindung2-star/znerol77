package de.znerol.survivalhelfer.client.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft schreibt jede Chatzeile ins Protokoll (logs/latest.log). Fragen an „!ki“ und ihre Bilder gehören da nicht hin. */
@Mixin(ChatComponent.class)
abstract class ChatComponentMixin {
	@Inject(method = "logChatMessage", at = @At("HEAD"), cancellable = true)
	private void survivalhelfer$privat(GuiMessage nachricht, CallbackInfo ci) {
		String text = nachricht.content().getString();
		if (text.startsWith("[KI] ") || text.chars().anyMatch(c -> c >= 0xE000 && c <= 0xF8FF)) {
			ci.cancel();
		}
	}
}
