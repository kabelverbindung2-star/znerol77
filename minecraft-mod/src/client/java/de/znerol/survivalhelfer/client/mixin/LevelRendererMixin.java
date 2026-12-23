package de.znerol.survivalhelfer.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.znerol.survivalhelfer.client.BotSicht;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.ChunkLoadingRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bot-Sicht: Das kleine Bild darf die Chunk-Verwaltung vom großen Bild nicht verschieben (sonst lädt alles ständig neu). */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
	@Inject(method = {"repositionCamera", "compileSections"}, at = @At("HEAD"), cancellable = true)
	private void survivalhelfer$nichtVerschieben(CameraRenderState kamera, CallbackInfo ci) {
		if (BotSicht.laeuft()) {
			ci.cancel();
		}
	}

	@WrapOperation(method = "render", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/SectionOcclusionGraph;update(Lnet/minecraft/client/renderer/state/level/CameraRenderState;ILnet/minecraft/client/renderer/state/level/ChunkLoadingRenderState;)V"))
	private void survivalhelfer$nichtNeuSuchen(SectionOcclusionGraph graph, CameraRenderState kamera, int fov, ChunkLoadingRenderState laden,
			Operation<Void> original) {
		if (!BotSicht.laeuft()) {
			original.call(graph, kamera, fov, laden);
		}
	}
}
