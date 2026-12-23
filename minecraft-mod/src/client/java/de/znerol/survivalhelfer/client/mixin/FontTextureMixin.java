package de.znerol.survivalhelfer.client.mixin;

import java.util.function.Supplier;

import de.znerol.survivalhelfer.client.GlatteSchrift;
import net.minecraft.client.gui.font.FontTexture;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FontTexture.class)
public abstract class FontTextureMixin extends AbstractTexture {
	@Inject(method = "<init>", at = @At("RETURN"), require = 0)
	private void survivalhelfer$merken(Supplier<String> name, GlyphRenderTypes typen, boolean bunt, CallbackInfo ci) {
		if (name.get().startsWith("survivalhelfer:") && !name.get().startsWith("survivalhelfer:pixel")) {
			GlatteSchrift.merken(getTextureView());
		}
	}
}
