package de.znerol.survivalhelfer.client.mixin.sodium;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import de.znerol.survivalhelfer.HelferState;
import de.znerol.survivalhelfer.client.Xray;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * X-Ray mit Sodium: Sodium baut Chunks selbst und nicht über Minecrafts SectionCompiler.
 * Darum hier dasselbe wie in SectionCompilerMixin: alles außer Erzen gilt beim Bauen als Luft.
 * Wird nur geladen, wenn Sodium da ist. Passt eine neue Sodium-Version nicht mehr, fällt nur X-Ray aus.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask")
public abstract class SodiumMeshingMixin {
	@ModifyExpressionValue(method = "execute", remap = false, at = @At(value = "INVOKE", remap = false,
			target = "Lnet/caffeinemc/mods/sodium/client/world/LevelSlice;getBlockState(III)Lnet/minecraft/world/level/block/state/BlockState;"))
	private BlockState survivalhelfer$nurErze(BlockState state) {
		if (HelferState.xray && !Xray.bleibtImChunk(state)) {
			return Blocks.AIR.defaultBlockState();
		}
		return state;
	}
}
