package de.znerol.survivalhelfer.client.mixin;

import de.znerol.survivalhelfer.client.Skripte;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Makro-Tasten der Skripte: merkt sich jeden Tastendruck, damit auch ganz kurze nicht verloren gehen. */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
	@Inject(method = "keyPress", at = @At("HEAD"))
	private void survivalhelfer$makroTaste(long fenster, int aktion, KeyEvent event, CallbackInfo ci) {
		if (aktion == GLFW.GLFW_PRESS && Minecraft.getInstance().gui.screen() == null) {
			Skripte.tasteGedrueckt(event.key());
		}
	}
}
