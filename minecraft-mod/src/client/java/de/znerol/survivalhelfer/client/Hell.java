package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/**
 * Hell (Fullbright) auf jedem Server (seit 1.42.1): Nachtsicht nur in deinem Spiel, ohne Partikel und Symbol.
 * Vorher kam die Nachtsicht vom Server-Teil des Mods – das ging nur im Einzelspieler.
 */
final class Hell {
	private static boolean gesetzt;

	private Hell() {
	}

	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null) {
			gesetzt = false;
			return;
		}
		boolean an = (HelferState.fullbright || HelferState.xray) && Erlaubt.hier(mc);
		MobEffectInstance n = p.getEffect(MobEffects.NIGHT_VISION);
		if (an) {
			if (n == null || !n.isInfiniteDuration() && n.getDuration() < 300) {
				p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION, 0, false, false, false));
				gesetzt = true;
			}
		} else if (gesetzt) {
			gesetzt = false;
			if (n != null && n.isInfiniteDuration() && !n.isVisible()) {
				p.removeEffect(MobEffects.NIGHT_VISION);
			}
		}
	}
}
