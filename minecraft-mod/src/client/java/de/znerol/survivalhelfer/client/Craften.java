package de.znerol.survivalhelfer.client;

import java.util.UUID;

import de.znerol.survivalhelfer.AutoCraften;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;

/** Auto-Craften von der Client-Seite aus: Chat-Befehl "!craft", KI und Lua-Skripte. */
public final class Craften {
	private Craften() {
	}

	/** Für die KI: wartet auf das Ergebnis. Nicht auf dem Spiel-Thread aufrufen. */
	static String warten(Minecraft mc, String wunsch, int anzahl) {
		IntegratedServer server = mc.getSingleplayerServer();
		if (mc.player == null) {
			return "Kein Spieler.";
		}
		if (server == null) {
			return mc.submit(() -> HolBot.craftenStarten(mc, wunsch, anzahl)).join();
		}
		UUID id = mc.player.getUUID();
		AutoCraften.Ergebnis e = server.submit(() -> AutoCraften.craften(server, id, wunsch, anzahl)).join();
		mc.execute(() -> zeigen(e));
		return e.text();
	}

	/** Ohne zu warten; das Ergebnis kommt im Chat. {@code nurErfolg}: Fehlschläge nicht melden (für Skripte). */
	static void starten(Minecraft mc, String wunsch, int anzahl, boolean nurErfolg) {
		IntegratedServer server = mc.getSingleplayerServer();
		if (mc.player == null) {
			return;
		}
		if (server == null) {
			// Auf einem freigegebenen Server: der Hol-Bot craftet wie ein Mensch
			String text = HolBot.craftenStarten(mc, wunsch, anzahl);
			if (!nurErfolg || text.startsWith("Ich crafte")) {
				Skripte.nachricht(Component.literal("[Craften] ").withStyle(ChatFormatting.GOLD)
						.append(Component.literal(text).withStyle(ChatFormatting.GRAY)));
			}
			return;
		}
		UUID id = mc.player.getUUID();
		server.submit(() -> AutoCraften.craften(server, id, wunsch, anzahl)).thenAccept(e -> mc.execute(() -> {
			if (!nurErfolg || e.anzahl() > 0) {
				zeigen(e);
			}
		}));
	}

	private static void zeigen(AutoCraften.Ergebnis e) {
		Skripte.nachricht(Component.literal("[Craften] ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal(e.text()).withStyle(e.anzahl() > 0 ? ChatFormatting.GREEN : ChatFormatting.RED)));
	}

	/** "!craft eisenblock 3" oder "!craft white bed". Gibt false zurück, wenn die Nachricht übernommen wurde. */
	public static boolean chat(String nachricht) {
		String n = nachricht.strip();
		String rest;
		if (n.regionMatches(true, 0, "!craften", 0, 8) && (n.length() == 8 || n.charAt(8) == ' ')) {
			rest = n.substring(8).strip();
		} else if (n.regionMatches(true, 0, "!craft", 0, 6) && (n.length() == 6 || n.charAt(6) == ' ')) {
			rest = n.substring(6).strip();
		} else {
			return true;
		}
		Minecraft mc = Minecraft.getInstance();
		if (rest.isEmpty()) {
			Skripte.nachricht(Component.literal("[Craften] So geht's: !craft Item [Anzahl], z. B. !craft iron_block 2 oder !craft Fackel 16")
					.withStyle(ChatFormatting.GRAY));
			return false;
		}
		int anzahl = 1;
		String[] teile = rest.split("\\s+");
		String letztes = teile[teile.length - 1];
		if (teile.length > 1 && letztes.matches("\\d{1,4}")) {
			anzahl = Integer.parseInt(letztes);
			rest = rest.substring(0, rest.length() - letztes.length()).strip();
		} else if (teile.length > 1 && teile[0].matches("\\d{1,4}")) {
			anzahl = Integer.parseInt(teile[0]);
			rest = rest.substring(teile[0].length()).strip();
		}
		starten(mc, rest, anzahl, false);
		return false;
	}
}
