package de.znerol.survivalhelfer.client.mixin;

import de.znerol.survivalhelfer.HelferState;
import de.znerol.survivalhelfer.client.Xray;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** X-Ray: Erze von allen Seiten zeichnen, auch wenn Stein daneben liegt. */
@Mixin(Block.class)
public abstract class BlockMixin {
	@Inject(method = "shouldRenderFace", at = @At("HEAD"), cancellable = true)
	private static void survivalhelfer$alleSeiten(BlockState state, BlockState neighbor, Direction direction,
			CallbackInfoReturnable<Boolean> cir) {
		if (HelferState.xray && Xray.sichtbar(state)) {
			cir.setReturnValue(true);
		}
	}
}
