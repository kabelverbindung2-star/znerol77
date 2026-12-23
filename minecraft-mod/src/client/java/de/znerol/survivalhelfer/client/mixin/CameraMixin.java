package de.znerol.survivalhelfer.client.mixin;

import de.znerol.survivalhelfer.client.BotSicht;
import de.znerol.survivalhelfer.client.Einstellungen;
import de.znerol.survivalhelfer.client.Freecam;
import de.znerol.survivalhelfer.client.SurvivalHelferClient;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sichtfeld (FOV) über das normale Maximum hinaus, und Zoom (Taste C halten). */
@Mixin(Camera.class)
public abstract class CameraMixin {
	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void survivalhelfer$fov(float partialTick, CallbackInfoReturnable<Float> cir) {
		Minecraft mc = Minecraft.getInstance();
		if (Freecam.aktiv() && !BotSicht.laeuft()) {
			// Die Freecam soll nicht zoomen, wenn deine Figur (oder der Hol-Bot) rennt
			cir.setReturnValue((float) mc.options.fov().get() / de.znerol.survivalhelfer.client.Extras.zoomFaktor());
			return;
		}
		if (mc.getSingleplayerServer() == null) {
			return;
		}
		float fov = cir.getReturnValueF();
		int eigenesFov = Einstellungen.fov();
		if (eigenesFov > 0) {
			int normal = mc.options.fov().get();
			fov = fov * eigenesFov / normal;
		}
		fov = fov / de.znerol.survivalhelfer.client.Extras.zoomFaktor(); // weich, mit Mausrad einstellbar
		cir.setReturnValue(fov);
	}
}
