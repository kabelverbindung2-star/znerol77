package de.znerol.survivalhelfer.client.mixin;

import de.znerol.survivalhelfer.client.BotSicht;
import de.znerol.survivalhelfer.client.Freecam;
import net.minecraft.client.DeltaTracker;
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
		if (Freecam.aktiv() && !BotSicht.laeuft()) {
			ci.cancel();
		}
	}

	/** Kein Wackeln: das Bild kippt nicht, wenn du getroffen wirst. */
	@Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
	private void survivalhelfer$keinWackeln(CameraRenderState camera, com.mojang.blaze3d.vertex.PoseStack pose, CallbackInfo ci) {
		if (de.znerol.survivalhelfer.client.PvpOptik.an(de.znerol.survivalhelfer.client.PvpOptik.KEIN_WACKELN)) {
			ci.cancel();
		}
	}

	/** Bot-Sicht: das kleine Bild kommt vor dem großen dran. */
	@Inject(method = "extract", at = @At("HEAD"))
	private void survivalhelfer$botSicht(DeltaTracker zeit, boolean welt, CallbackInfo ci) {
		if (welt) {
			BotSicht.vorDemBild((GameRenderer) (Object) this, zeit);
		}
	}
}
