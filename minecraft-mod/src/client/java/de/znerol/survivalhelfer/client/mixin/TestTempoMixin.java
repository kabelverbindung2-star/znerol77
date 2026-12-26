package de.znerol.survivalhelfer.client.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** NUR TEST. */
@Mixin(Minecraft.class)
public class TestTempoMixin {
	@Inject(method = "getTickTargetMillis", at = @At("HEAD"), cancellable = true)
	private void t(float f, CallbackInfoReturnable<Float> r) {
		Minecraft mc = (Minecraft) (Object) this;
		if (mc.level != null) {
			r.setReturnValue(mc.level.tickRateManager().millisecondsPerTick());
		}
	}

	private static long letztes;

	@Inject(method = "renderFrame", at = @At("HEAD"), cancellable = true)
	private void b(boolean x, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		long t = System.currentTimeMillis();
		int n = Integer.getInteger("testbild", 0);
		if (n > 0 && t - letztes < n) {
			try {
				Thread.sleep(8);
			} catch (InterruptedException e) {
				return;
			}
			ci.cancel();
			return;
		}
		letztes = t;
	}
}
