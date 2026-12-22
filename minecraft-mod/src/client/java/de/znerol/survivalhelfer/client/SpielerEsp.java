package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Spieler-ESP, Anzeige (seit 1.44.0): dünner Rahmen um jeden Spieler und eine kleine Karte darüber mit Name, Leben,
 * Rüstung, Entfernung und dem Item in der Hand. Grün = dein Team, sonst nach Leben (rot = fast tot). Das Leuchten
 * durch Wände bleibt wie vorher.
 */
final class SpielerEsp {
	private SpielerEsp() {
	}

	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font, LocalPlayer ich) {
		if (!HelferState.spielerEsp || mc.level == null || !Erlaubt.hier(mc)) {
			return;
		}
		float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		for (Player s : mc.level.players()) {
			if (s == ich || !s.isAlive() || s.isSpectator()) {
				continue;
			}
			double d = s.distanceTo(ich);
			if (d > 160) {
				continue;
			}
			float leben = s.getHealth() / Math.max(1F, s.getMaxHealth());
			boolean team = Ziele.verbuendet(ich, s);
			int farbe = team ? 0xFF55FF55 : leben > 0.6F ? 0xFF55AAFF : leben > 0.3F ? 0xFFFFAA00 : 0xFFFF5555;
			Vec3 pos = s.getPosition(pt);
			AABB box = s.getBoundingBox().move(pos.subtract(s.position()));
			HelferHud.kastenRahmen(g, mc, box, farbe);
			double[] b = HelferHud.projizieren(g, mc, new Vec3(pos.x, box.maxY + 0.35, pos.z));
			if (b == null) {
				continue;
			}
			String zeile = (int) Math.round(d) + " m · " + Math.round(s.getHealth()) + " ❤" + (s.getArmorValue() > 0 ? " · Rüstung " + s.getArmorValue() : "")
					+ (s.isShiftKeyDown() ? " · schleicht" : "");
			HelferHud.karte(g, font, (int) b[0], (int) b[1], farbe, s.getName().getString(), zeile, s.getMainHandItem(), leben,
					leben > 0.6F ? 0xFF55FF55 : leben > 0.3F ? 0xFFFFAA00 : 0xFFFF5555);
		}
	}
}
