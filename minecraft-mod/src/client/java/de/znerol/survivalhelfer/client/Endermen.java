package de.znerol.survivalhelfer.client;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.level.Level;

/**
 * Auf wen ist ein wütender Enderman wütend? Im Ende trifft der Drache oft Endermen, und dann sind sie auf ihn böse, nicht auf
 * den Spieler. Die lässt der Bot in Ruhe, sonst holt er sich den Ärger erst selbst.
 */
final class Endermen {
	private static final Map<Integer, Boolean> WAR = new HashMap<>();
	private static final Set<Integer> FREMD = new HashSet<>();
	private static int schlag = -100;

	private Endermen() {
	}

	/** Der Bot hat gerade zugeschlagen (der Schwung trifft auch die daneben). */
	static void geschlagen(LocalPlayer p) {
		schlag = p.tickCount;
	}

	/** Nach jedem Tick. */
	static void tick(LocalPlayer p) {
		if (p == null || p.level().dimension() != Level.END) {
			WAR.clear();
			FREMD.clear();
			return;
		}
		boolean ich = p.tickCount - schlag >= 0 && p.tickCount - schlag < 12;
		for (EnderMan e : p.level().getEntitiesOfClass(EnderMan.class, p.getBoundingBox().inflate(48, 24, 48))) {
			boolean war = Boolean.TRUE.equals(WAR.put(e.getId(), e.isCreepy()));
			if (!e.isCreepy()) {
				FREMD.remove(e.getId());
			} else if (!war && e.hurtTime > 0 && !(ich && e.distanceTo(p) < 6)) {
				FREMD.add(e.getId());
			}
			// Hat er ihn selbst getroffen, oder schlägt er auf ihn ein, gilt das nicht mehr
			if (ich && e.hurtTime > 0 && e.distanceTo(p) < 6 || p.hurtTime > 8 && e.distanceTo(p) < 3.4) {
				FREMD.remove(e.getId());
			}
		}
	}

	/** Wütend, und zwar auf den Spieler? */
	static boolean boese(EnderMan e) {
		return e.isCreepy() && !FREMD.contains(e.getId());
	}
}
