package de.znerol.survivalhelfer.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import de.znerol.survivalhelfer.client.Bewegung;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Safe-Walk (nicht über Kanten laufen) und Reichweite. Gilt nur für die eigene Figur. */
@Mixin(Player.class)
public abstract class PlayerMixin {
	@ModifyReturnValue(method = "isStayingOnGroundSurface", at = @At("RETURN"))
	private boolean survivalhelfer$kante(boolean original) {
		return original || Bewegung.anKanteHalten((Player) (Object) this);
	}

	@ModifyReturnValue(method = "entityInteractionRange", at = @At("RETURN"))
	private double survivalhelfer$weiterHauen(double original) {
		return Bewegung.reichweite((Player) (Object) this, original, true);
	}

	@ModifyReturnValue(method = "blockInteractionRange", at = @At("RETURN"))
	private double survivalhelfer$weiterBauen(double original) {
		return Bewegung.reichweite((Player) (Object) this, original, false);
	}
}
