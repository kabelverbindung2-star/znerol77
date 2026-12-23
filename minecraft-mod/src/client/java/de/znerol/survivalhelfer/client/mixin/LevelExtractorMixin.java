package de.znerol.survivalhelfer.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import de.znerol.survivalhelfer.client.BotSicht;
import de.znerol.survivalhelfer.client.Freecam;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Freecam: die eigene Figur weiter zeichnen, damit man sieht, wo man steht. */
@Mixin(LevelExtractor.class)
public abstract class LevelExtractorMixin {
	@ModifyExpressionValue(method = "extractVisibleEntities",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;isDetached()Z"))
	private boolean survivalhelfer$spielerZeigen(boolean losgeloest) {
		return losgeloest || Freecam.aktiv() && !BotSicht.laeuft();
	}
}
