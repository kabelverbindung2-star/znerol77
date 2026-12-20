package de.znerol.survivalhelfer.client.mixin.sodium;

import de.znerol.survivalhelfer.HelferState;
import de.znerol.survivalhelfer.client.Xray;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** X-Ray mit Sodium: Erze von allen Seiten und voll hell zeichnen (wie BlockMixin und LighterCacheMixin). */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.model.AbstractBlockRenderContext")
public abstract class SodiumBlockMixin {
	@Shadow(remap = false)
	protected BlockState state;

	@Inject(method = "shouldDrawSide", remap = false, at = @At("HEAD"), cancellable = true)
	private void survivalhelfer$alleSeiten(Direction richtung, CallbackInfoReturnable<Boolean> cir) {
		if (HelferState.xray && state != null && Xray.sichtbar(state)) {
			cir.setReturnValue(true);
		}
	}

	@ModifyVariable(method = "prepareAoInfo", remap = false, at = @At("HEAD"), argsOnly = true)
	private boolean survivalhelfer$keinSchatten(boolean ao) {
		return ao && !HelferState.xray;
	}

	@ModifyArg(method = "shadeQuad", remap = false, index = 1, at = @At(value = "INVOKE", remap = false,
			target = "Lnet/caffeinemc/mods/sodium/client/render/model/MutableQuadViewImpl;setLight(II)Lnet/caffeinemc/mods/sodium/client/render/model/MutableQuadViewImpl;"))
	private int survivalhelfer$vollesLicht(int licht) {
		return HelferState.xray ? LightCoordsUtil.FULL_BRIGHT : licht;
	}
}
