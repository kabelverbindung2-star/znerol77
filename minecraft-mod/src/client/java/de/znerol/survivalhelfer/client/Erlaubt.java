package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

/**
 * Wo die Mod laufen darf: in deiner Einzelspieler-Welt immer, auf einem Server nur, wenn seine Adresse in der
 * Liste "Mod-Server" steht (Mehrspieler-Menü → Knopf "Mod-Server").
 */
final class Erlaubt {
	private Erlaubt() {
	}

	/** Darf die Mod hier laufen? */
	static boolean hier(Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			return false;
		}
		if (mc.getSingleplayerServer() != null) {
			return true;
		}
		ServerData d = mc.getCurrentServer();
		return d != null && Einstellungen.serverErlaubt(d.ip);
	}

	/** Deine eigene Einzelspieler-Welt (eingebauter Server, z. B. für Fliegen, 3x3-Abbau, Bibliothekar). */
	static boolean eigeneWelt(Minecraft mc) {
		return mc.player != null && mc.getSingleplayerServer() != null;
	}

	/** Kurzer Text, warum etwas nicht geht. */
	static String warumNicht(Minecraft mc) {
		ServerData d = mc.getCurrentServer();
		return d == null ? "Geht nur in deiner Welt." : "Dieser Server ist nicht freigegeben. Trag " + Einstellungen.serverAdresse(d.ip)
				+ " im Mehrspieler-Menü unter \"Mod-Server\" ein.";
	}
}
