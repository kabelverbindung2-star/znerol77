package de.znerol.survivalhelfer.client.mixin;

import de.znerol.survivalhelfer.client.Einstellungen;
import net.minecraft.client.ClientClockManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.world.clock.WorldClock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Zeit-Wechsler: Du siehst immer Tag oder immer Nacht.
 * Nur das Bild ändert sich, die echte Zeit (und damit Monster) bleibt gleich.
 */
@Mixin(ClientClockManager.class)
public abstract class ClientClockManagerMixin {
	@Inject(method = "getTotalTicks", at = @At("RETURN"), cancellable = true)
	private void survivalhelfer$zeit(Holder<WorldClock> clock, CallbackInfoReturnable<Long> cir) {
		int modus = Einstellungen.zeit();
		if (modus == 0 || Minecraft.getInstance().getSingleplayerServer() == null) {
			return;
		}
		long tage = Math.floorDiv(cir.getReturnValueJ(), 24000L);
		cir.setReturnValue(tage * 24000L + (modus == 1 ? 6000L : 18000L));
	}
}
