package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Sauberer Bildschirm ("!sauber"): Vom Client ist nichts mehr zu sehen, keine Anzeigen, Markierungen, Meldungen, kein Röntgenblick und
 * keine Helligkeit. Der Hol-Bot und die Hilfen ohne Anzeige laufen weiter. Das ändert nur das eigene Bild, der Server bekommt genau
 * dasselbe wie sonst, und wo die Mod nicht erlaubt ist, bleibt sie aus.
 */
public final class Sauber {
	/** Diese Hilfen zeigen oder melden etwas, stehen aber nicht unter "Sehen". */
	private static final Set<String> AUCH = Set.of("leben_warnung", "todespunkt", "wetter_melder", "haltbarkeit");
	private static final List<Hacks.Hack> PAUSE = new ArrayList<>();

	private Sauber() {
	}

	public static boolean an() {
		return Einstellungen.SAUBER.an();
	}

	/** Eine Meldung der Mod im Chat oder über der Leiste: Nur Antworten auf eine Frage an die KI bleiben. */
	public static boolean verschluckt(Component text) {
		return an() && !text.getString().startsWith("[KI] ");
	}

	static boolean pausiert(Hacks.Hack h) {
		return PAUSE.contains(h);
	}

	static void vergessen() {
		PAUSE.clear();
	}

	static void tick(Minecraft mc) {
		if (an()) {
			for (Hacks.Hack h : Hacks.ALLE) {
				if (h.istAn() && !h.id().equals("esp_pfeile") && (h.kategorie().equals(Hacks.SEHEN) || AUCH.contains(h.id()))) {
					SurvivalHelferClient.setzen(mc, h, false, false);
					if (!PAUSE.contains(h) && !h.id().equals("freecam")) {
						PAUSE.add(h);
					}
				}
			}
		} else if (!PAUSE.isEmpty()) {
			PAUSE.forEach(h -> SurvivalHelferClient.setzen(mc, h, true, false));
			PAUSE.clear();
		}
	}

	/** "!sauber": umschalten. */
	static void umschalten(Minecraft mc) {
		boolean neu = !an();
		Einstellungen.SAUBER.setzen(neu ? 1 : 0);
		if (!neu && mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Helfer] Sauberer Bildschirm: AUS. Alle Anzeigen sind wieder da."));
		}
	}
}
