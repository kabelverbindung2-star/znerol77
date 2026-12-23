package de.znerol.survivalhelfer.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import de.znerol.survivalhelfer.client.PvpOptik;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Niedriges Feuer und kein großes Totem in der Bildmitte. */
@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectRendererMixin {
	@Inject(method = "submitFire", at = @At("HEAD"))
	private static void survivalhelfer$feuerTiefer(PoseStack pose, SubmitNodeCollector sammler, TextureAtlasSprite bild, CallbackInfo ci) {
		pose.pushPose();
		pose.translate(0, -PvpOptik.feuerTiefer(), 0);
	}

	@Inject(method = "submitFire", at = @At("RETURN"))
	private static void survivalhelfer$feuerFertig(PoseStack pose, SubmitNodeCollector sammler, TextureAtlasSprite bild, CallbackInfo ci) {
		pose.popPose();
	}

	@Inject(method = "displayItemActivation", at = @At("HEAD"), cancellable = true)
	private void survivalhelfer$keinTotem(ItemStack item, RandomSource zufall, CallbackInfo ci) {
		if (PvpOptik.an(PvpOptik.KEIN_TOTEM)) {
			ci.cancel();
		}
	}
}
