package de.znerol.survivalhelfer.client.mixin;

import com.mojang.blaze3d.textures.FilterMode;
import de.znerol.survivalhelfer.client.GlatteSchrift;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.renderer.state.gui.GlyphRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Glättet nur die eigene Schrift vom Saskia Client. */
@Mixin(GlyphRenderState.class)
public abstract class GlyphRenderStateMixin {
	@Shadow
	@Final
	private TextRenderable renderable;

	@ModifyArg(method = "textureSetup", require = 0, at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/systems/SamplerCache;getClampToEdge(Lcom/mojang/blaze3d/textures/FilterMode;)Lcom/mojang/blaze3d/textures/GpuSampler;"))
	private FilterMode survivalhelfer$glatt(FilterMode normal) {
		return GlatteSchrift.glatt(renderable.textureView()) ? FilterMode.LINEAR : normal;
	}
}
