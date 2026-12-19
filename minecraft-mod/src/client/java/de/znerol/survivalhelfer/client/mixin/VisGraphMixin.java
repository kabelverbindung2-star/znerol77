package de.znerol.survivalhelfer.client.mixin;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * X-Ray: Minecraft spart sich normalerweise Chunks, die hinter festem Stein liegen.
 * Damit man durch den Stein schauen kann, gilt bei X-Ray kein Block als undurchsichtig.
 */
@Mixin(VisGraph.class)
public abstract class VisGraphMixin {
	@Inject(method = "setOpaque", at = @At("HEAD"), cancellable = true)
	private void survivalhelfer$nichtsIstUndurchsichtig(BlockPos pos, CallbackInfo ci) {
		if (HelferState.xray) {
			ci.cancel();
		}
	}
}
