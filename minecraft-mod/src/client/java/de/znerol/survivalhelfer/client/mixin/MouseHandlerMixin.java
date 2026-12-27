package de.znerol.survivalhelfer.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.znerol.survivalhelfer.client.Extras;
import de.znerol.survivalhelfer.client.Freecam;
import de.znerol.survivalhelfer.client.SurvivalHelferClient;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Freecam: Mausbewegungen drehen die Kamera statt deiner Figur. Zoom: Mausrad zoomt, Maus dreht langsamer. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void survivalhelfer$kameraDrehen(LocalPlayer player, double dx, double dy, Operation<Void> original) {
		if (Freecam.aktiv()) {
			Freecam.drehen(dx, dy); // nur die Kamera dreht sich
			if (Freecam.steuertFigur()) {
				original.call(player, dx, dy); // Drohne: die Figur schaut mit
				Extras.mausBewegt(dx, dy); // auch hier steuerst du selbst: der Bot hört auf
			}
		} else if (de.znerol.survivalhelfer.client.Freelook.aktiv()) {
			de.znerol.survivalhelfer.client.Freelook.drehen(dx, dy); // Figur dreht sich nicht mit
		} else {
			double f = Extras.mausFaktor();
			original.call(player, dx * f, dy * f);
			Extras.mausBewegt(dx, dy); // du schaust selbst: der Bot hört auf
			de.znerol.survivalhelfer.client.Zielhilfe.bild(player);
		}
	}

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void survivalhelfer$zoomScrollen(long fenster, double x, double y, CallbackInfo ci) {
		if (SurvivalHelferClient.zoomt() && y != 0) {
			Extras.zoomScrollen(y);
			ci.cancel(); // sonst wechselt das Mausrad den Slot
		} else if (Freecam.nurKamera() && (net.minecraft.client.Minecraft.getInstance().gui.screen() == null || Freecam.verborgen(net.minecraft.client.Minecraft.getInstance()))) {
			ci.cancel(); // der Bot hält gerade sein Werkzeug in der Hand
		}
	}

	/** Verstecktes Fenster vom Bot (Freecam): Tasten und Maus gehen an die Kamera, nicht an das Fenster. */
	@WrapOperation(method = {"onButton", "onScroll", "handleAccumulatedMovement"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;screen()Lnet/minecraft/client/gui/screens/Screen;"))
	private net.minecraft.client.gui.screens.Screen survivalhelfer$fensterVomBot(net.minecraft.client.gui.Gui gui, Operation<net.minecraft.client.gui.screens.Screen> original) {
		return Freecam.verborgen(net.minecraft.client.Minecraft.getInstance()) ? null : original.call(gui);
	}

	/** Freecam, während der Bot arbeitet: Deine Klicks sind nicht für die Figur (sonst haut sie zu oder macht unsichtbar eine Kiste auf). */
	@WrapOperation(method = "onButton", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;click(Lcom/mojang/blaze3d/platform/InputConstants$Key;)V"))
	private void survivalhelfer$keinKlick(com.mojang.blaze3d.platform.InputConstants.Key taste, Operation<Void> original) {
		if (!Freecam.schlucken(taste)) {
			original.call(taste);
		}
	}

	@WrapOperation(method = "onButton", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;set(Lcom/mojang/blaze3d/platform/InputConstants$Key;Z)V"))
	private void survivalhelfer$nichtGedrueckt(com.mojang.blaze3d.platform.InputConstants.Key taste, boolean gedrueckt, Operation<Void> original) {
		if (!Freecam.schlucken(taste)) {
			original.call(taste, gedrueckt);
		}
	}

	/** Klick ins Spiel, während ein verstecktes Fenster vom Bot offen ist: nur die Maus einfangen, sein Fenster bleibt offen. */
	@WrapOperation(method = "grabMouse", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;setScreen(Lnet/minecraft/client/gui/screens/Screen;)V"))
	private void survivalhelfer$fensterBleibt(net.minecraft.client.gui.Gui gui, net.minecraft.client.gui.screens.Screen neu, Operation<Void> original) {
		if (!Freecam.verborgen(net.minecraft.client.Minecraft.getInstance())) {
			original.call(gui, neu);
		}
	}

	/** Klicks zählen (Tasten-Anzeige, CPS). */
	@Inject(method = "onButton", at = @At("HEAD"))
	private void survivalhelfer$klicks(long fenster, net.minecraft.client.input.MouseButtonInfo knopf, int aktion, CallbackInfo ci) {
		if (aktion == 1) {
			de.znerol.survivalhelfer.client.HudMehr.geklickt(knopf.button());
		}
	}
}
