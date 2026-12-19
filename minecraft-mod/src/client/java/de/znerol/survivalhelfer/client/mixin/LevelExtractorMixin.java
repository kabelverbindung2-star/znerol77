package de.znerol.survivalhelfer.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import de.znerol.survivalhelfer.client.Freecam;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Freecam: den eigenen Spieler weiter zeichnen, damit man sieht, wo man steht. */
@Mixin(LevelExtractor.class)
public abstract class LevelExtractorMixin {
	@ModifyExpressionValue(method = "extractVisibleEntities",
			at = @At(value = "CONSTANT", args = "classValue=net/minecraft/client/player/LocalPlayer"))
	private boolean survivalhelfer$spielerZeigen(boolean istLocalPlayer) {
		return istLocalPlayer && !Freecam.aktiv();
	}
}
