package de.znerol.survivalhelfer.client.mixin;

import de.znerol.survivalhelfer.client.Skripte;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.znerol.survivalhelfer.client.Freecam;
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
	/** Verstecktes Fenster vom Bot (Freecam): Tasten und Maus gehen an die Kamera, nicht an das Fenster. */
	@WrapOperation(method = {"keyPress"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;screen()Lnet/minecraft/client/gui/screens/Screen;"))
	private net.minecraft.client.gui.screens.Screen survivalhelfer$fensterVomBot(net.minecraft.client.gui.Gui gui, Operation<net.minecraft.client.gui.screens.Screen> original) {
		return Freecam.verborgen(net.minecraft.client.Minecraft.getInstance()) ? null : original.call(gui);
	}

	@Inject(method = "keyPress", at = @At("HEAD"))
	private void survivalhelfer$makroTaste(long fenster, int aktion, KeyEvent event, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (aktion == GLFW.GLFW_PRESS && mc.player != null && (mc.gui.screen() == null || Freecam.verborgen(mc))) {
			if (mc.options.keyInventory.matches(event)) {
				Freecam.inventarTaste();
			} else if (event.isEscape() && Freecam.verborgen(mc)) {
				mc.player.closeContainer(); // dann kommt gleich das Pause-Menü
			}
		}
		if (aktion == GLFW.GLFW_PRESS && Minecraft.getInstance().gui.screen() == null) {
			Skripte.tasteGedrueckt(event.key());
		}
	}
}
