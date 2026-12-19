package de.znerol.survivalhelfer.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.znerol.survivalhelfer.client.Freecam;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Freecam: Mausbewegungen drehen die Kamera statt deiner Figur. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void survivalhelfer$kameraDrehen(LocalPlayer player, double dx, double dy, Operation<Void> original) {
		if (Freecam.aktiv()) {
			Freecam.kamera().turn(dx, dy);
		} else {
			original.call(player, dx, dy);
		}
	}
}
