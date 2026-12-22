package de.znerol.survivalhelfer.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.znerol.survivalhelfer.client.Freelook;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Freelook: die Kamera dreht sich frei um die Figur. */
@Mixin(Camera.class)
public abstract class CameraFreelookMixin {
	@WrapOperation(method = "alignWithEntity", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/Camera;setRotation(FF)V"))
	private void survivalhelfer$freelook(Camera camera, float yRot, float xRot, Operation<Void> original) {
		if (Freelook.aktiv()) {
			original.call(camera, Freelook.yaw(), Freelook.pitch());
		} else {
			original.call(camera, yRot, xRot);
		}
	}
}
