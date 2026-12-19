package de.znerol.survivalhelfer.client.mixin;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockModelLighter;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** X-Ray: Erze voll hell zeichnen, auch tief im Stein, wo sonst kein Licht hinkommt. */
@Mixin(BlockModelLighter.Cache.class)
public abstract class LighterCacheMixin {
	@Inject(method = "getLightCoords", at = @At("HEAD"), cancellable = true)
	private void survivalhelfer$vollesLicht(BlockState state, BlockAndTintGetter level, BlockPos pos,
			CallbackInfoReturnable<Integer> cir) {
		if (HelferState.xray) {
			cir.setReturnValue(LightCoordsUtil.FULL_BRIGHT);
		}
	}

	@Inject(method = "getShadeBrightness", at = @At("HEAD"), cancellable = true)
	private void survivalhelfer$keinSchatten(BlockState state, BlockAndTintGetter level, BlockPos pos,
			CallbackInfoReturnable<Float> cir) {
		if (HelferState.xray) {
			cir.setReturnValue(1.0F);
		}
	}
}
