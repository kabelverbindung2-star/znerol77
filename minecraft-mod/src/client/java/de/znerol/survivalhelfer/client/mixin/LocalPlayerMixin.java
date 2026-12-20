package de.znerol.survivalhelfer.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import de.znerol.survivalhelfer.client.MehrspielerHilfen;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Kein Fallschaden und Fliegen auf freigegebenen Servern: dem Server "am Boden" melden. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
	@ModifyExpressionValue(method = "sendPosition", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;onGround()Z"))
	private boolean survivalhelfer$amBoden(boolean original) {
		return original || MehrspielerHilfen.amBodenMelden((LocalPlayer) (Object) this);
	}
}
