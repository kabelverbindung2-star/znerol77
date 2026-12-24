package de.znerol.survivalhelfer.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import de.znerol.survivalhelfer.client.MehrspielerHilfen;
import de.znerol.survivalhelfer.client.Sauber;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Kein Fallschaden und Fliegen auf freigegebenen Servern: dem Server "am Boden" melden. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
	@ModifyExpressionValue(method = "sendPosition", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;onGround()Z"))
	private boolean survivalhelfer$amBoden(boolean original) {
		return original || MehrspielerHilfen.amBodenMelden((LocalPlayer) (Object) this);
	}

	/** Sauberer Bildschirm: Meldungen der Mod nicht zeigen (was der Server schickt, kommt nicht hier vorbei). */
	@Inject(method = {"sendSystemMessage", "sendOverlayMessage"}, at = @At("HEAD"), cancellable = true)
	private void survivalhelfer$sauber(Component text, CallbackInfo ci) {
		if (Sauber.verschluckt(text)) {
			ci.cancel();
		}
	}
}
