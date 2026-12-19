package de.znerol.survivalhelfer.client.mixin;

import de.znerol.survivalhelfer.client.Freecam;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Freecam: die eigene Hand nicht zeichnen, solange die Kamera frei herumfliegt. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
	private void survivalhelfer$keineHand(CameraRenderState camera, float partialTick, Matrix4fc projection, CallbackInfo ci) {
		if (Freecam.aktiv()) {
			ci.cancel();
		}
	}
}
