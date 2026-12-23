package de.znerol.survivalhelfer.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import de.znerol.survivalhelfer.client.PvpOptik;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Kleine Offhand: das Item in der zweiten Hand kleiner und tiefer zeichnen. */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE", ordinal = 0, shift = At.Shift.AFTER,
			target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V"))
	private void survivalhelfer$kleineOffhand(AbstractClientPlayer spieler, float teil, float neigung, InteractionHand hand, float schlag,
			ItemStack item, float hoehe, PoseStack pose, SubmitNodeCollector sammler, int licht, CallbackInfo ci) {
		if (hand == InteractionHand.OFF_HAND) {
			PvpOptik.offhand(pose, spieler.getMainArm().getOpposite());
		}
	}
}
