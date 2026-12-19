package de.znerol.survivalhelfer.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import de.znerol.survivalhelfer.HelferState;
import de.znerol.survivalhelfer.client.Xray;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * X-Ray: Beim Aufbau eines Chunks gelten alle Blöcke außer Erzen und Lava als Luft.
 * So werden sie nicht gezeichnet und verdecken nichts. An der echten Welt ändert sich nichts.
 */
@Mixin(SectionCompiler.class)
public abstract class SectionCompilerMixin {
	@ModifyExpressionValue(method = "compile", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
	private BlockState survivalhelfer$nurErze(BlockState state) {
		if (HelferState.xray && !Xray.bleibtImChunk(state)) {
			return Blocks.AIR.defaultBlockState();
		}
		return state;
	}
}
