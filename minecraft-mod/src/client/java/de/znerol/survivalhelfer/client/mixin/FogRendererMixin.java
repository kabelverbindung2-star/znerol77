package de.znerol.survivalhelfer.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import de.znerol.survivalhelfer.client.PvpOptik;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Kein Nebel: klare Sicht im Nether, unter Wasser und in Lava. */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	@ModifyReturnValue(method = "setupFog", at = @At("RETURN"))
	private FogData survivalhelfer$klar(FogData nebel) {
		if (PvpOptik.an(PvpOptik.KEIN_NEBEL)) {
			nebel.environmentalStart = 1.0E6F;
			nebel.environmentalEnd = 1.1E6F;
			nebel.renderDistanceStart = 1.0E6F;
			nebel.renderDistanceEnd = 1.1E6F;
		}
		return nebel;
	}
}
