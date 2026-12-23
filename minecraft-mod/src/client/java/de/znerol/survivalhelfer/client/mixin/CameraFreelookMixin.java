package de.znerol.survivalhelfer.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.znerol.survivalhelfer.client.BotSicht;
import de.znerol.survivalhelfer.client.Freecam;
import de.znerol.survivalhelfer.client.Freelook;
import de.znerol.survivalhelfer.client.WeicheKamera;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Freelook: die Kamera dreht sich frei um die Figur. Freecam: Kamera-Ort und -Richtung direkt setzen. */
@Mixin(Camera.class)
public abstract class CameraFreelookMixin {
	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(Vec3 pos);

	@WrapOperation(method = "alignWithEntity", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/Camera;setRotation(FF)V"))
	private void survivalhelfer$freelook(Camera camera, float yRot, float xRot, Operation<Void> original) {
		if (Freelook.aktiv() && !BotSicht.laeuft()) {
			original.call(camera, Freelook.yaw(), Freelook.pitch());
		} else {
			original.call(camera, yRot, xRot);
		}
	}

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void survivalhelfer$freecam(float teil, CallbackInfo ci) {
		if (Freecam.aktiv() && !BotSicht.laeuft()) {
			setRotation(Freecam.yaw(), Freecam.pitch());
			setPosition(Freecam.position(teil));
		} else if (!BotSicht.laeuft() && !Freelook.aktiv() && Minecraft.getInstance().options.getCameraType().isFirstPerson() && WeicheKamera.bild(teil)) {
			setRotation(WeicheKamera.yaw(), WeicheKamera.pitch());
		}
	}
}
