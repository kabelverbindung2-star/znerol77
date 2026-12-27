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
		}
	}

	/** Verstecktes Fenster vom Bot (Freecam): Tasten und Maus gehen an die Kamera, nicht an das Fenster. */
	@WrapOperation(method = {"onButton", "onScroll", "handleAccumulatedMovement"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;screen()Lnet/minecraft/client/gui/screens/Screen;"))
	private net.minecraft.client.gui.screens.Screen survivalhelfer$fensterVomBot(net.minecraft.client.gui.Gui gui, Operation<net.minecraft.client.gui.screens.Screen> original) {
		return Freecam.verborgen(net.minecraft.client.Minecraft.getInstance()) ? null : original.call(gui);
	}

	/** Klicks zählen (Tasten-Anzeige, CPS). */
	@Inject(method = "onButton", at = @At("HEAD"))
	private void survivalhelfer$klicks(long fenster, net.minecraft.client.input.MouseButtonInfo knopf, int aktion, CallbackInfo ci) {
		if (aktion == 1) {
			de.znerol.survivalhelfer.client.HudMehr.geklickt(knopf.button());
		}
	}
}
