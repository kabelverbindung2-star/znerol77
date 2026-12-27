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

	/** Freecam, während der Bot arbeitet: Wegwerfen und Hotbar-Tasten sind nicht für die Figur. */
	@WrapOperation(method = "keyPress", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;click(Lcom/mojang/blaze3d/platform/InputConstants$Key;)V"))
	private void survivalhelfer$nichtFuerDieFigur(com.mojang.blaze3d.platform.InputConstants.Key taste, Operation<Void> original) {
		if (!Freecam.schlucken(taste)) {
			original.call(taste);
		}
	}

	@Inject(method = "keyPress", at = @At("HEAD"))
	private void survivalhelfer$makroTaste(long fenster, int aktion, KeyEvent event, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (aktion == GLFW.GLFW_PRESS && mc.player != null && (mc.gui.screen() == null || Freecam.verborgen(mc))) {
			if (mc.options.keyInventory.matches(event)) {
				Freecam.inventarTaste();
			} else if (Freecam.verborgen(mc) && (event.isEscape() || mc.options.keyChat.matches(event) || mc.options.keyCommand.matches(event))) {
				mc.player.closeContainer(); // dann kommt gleich das Pause-Menü oder der Chat
			}
		}
		if (aktion == GLFW.GLFW_PRESS && Minecraft.getInstance().gui.screen() == null) {
			Skripte.tasteGedrueckt(event.key());
		}
	}
}
