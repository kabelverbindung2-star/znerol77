package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;

/**
 * Wie viel der Hol-Bot schummeln darf. 0 = gar nicht (er weiß nur, was er sieht), 1 = etwas (er kennt die Höhlen in der Nähe, geht zu Fuß hin und nimmt dort, was er sieht),
 * 2 = voll (er weiß es weit und gräbt sich auf dem kürzesten Weg hin). Laufen, Fallen und Kämpfen bleiben immer ganz normal.
 * Schummeln geht nur in der eigenen Welt und auf Servern aus der Liste "Mod-Server". Überall sonst zählt immer Stufe 0.
 */
final class Stufen {
	static final String[] NAMEN = {"Ohne Cheats", "Etwas Cheats", "Voll Cheats"};
	private static volatile int jetzt;

	private Stufen() {
	}

	/** Jeden Tick. */
	static void tick(Minecraft mc) {
		jetzt = Erlaubt.hier(mc) ? Einstellungen.BOT_STUFE.wert() : 0;
	}

	/** So weit weiß er, was hinter Wänden ist (Blöcke). 0 = gar nicht. */
	static int durchWaende() {
		return jetzt == 0 ? 0 : jetzt == 1 ? 32 : 80;
	}

	/** Voll: Er geht auf dem kürzesten Weg zum nächsten Erz, auch mitten durch den Stein. */
	static boolean voll() {
		return jetzt == 2;
	}

	/** "!hol modus voll", "!hol modus 2" … null = das ist kein Stufen-Befehl. Die Nummern: 1 = voll, 2 = etwas, 3 = ohne. */
	static String befehl(Minecraft mc, String s) {
		if (!s.matches("(modus|stufe|cheats?|modul)( .*)?|(ohne|mit|keine|volle?|etwas|bisschen|ein bisschen) cheats?|cheate? (nicht|voll|etwas|ein bisschen|nicht so auffällig)")) {
			return null;
		}
		int neu = s.matches(".*\\b(3|ohne|keine|nicht|aus|ehrlich|legit|normal)\\b.*") && !s.contains("nicht so") ? 0
				: s.matches(".*\\b(2|etwas|bisschen|leicht|wenig)\\b.*") || s.contains("nicht so") ? 1
				: s.matches(".*\\b(1|voll|volle|komplett|alles|an)\\b.*") ? 2 : -1;
		if (neu < 0) {
			return "Gerade: " + NAMEN[Einstellungen.BOT_STUFE.wert()] + ". Ändern: !hol modus 1 (voll), !hol modus 2 (etwas), !hol modus 3 (ohne).";
		}
		Einstellungen.BOT_STUFE.setzen(neu);
		tick(mc); // gilt sofort
		String was = switch (neu) {
			case 0 -> "Ohne Cheats: Ich weiß nur, was ich selbst sehe.";
			case 1 -> "Etwas Cheats: Ich weiß, wo in der Nähe Höhlen mit Erz sind, und laufe hin. Zu Erz hinter Wänden grabe ich mich nicht. Laufen, Bauen und Kämpfen bleiben normal.";
			default -> "Voll Cheats: Ich weiß, wo die nächsten Diamanten und das nächste Eisen liegen, und grabe mich auf dem kürzesten Weg hin. Laufen und Kämpfen bleiben normal.";
		};
		return was + (neu > 0 && !Erlaubt.hier(mc) ? " Hier gilt das nicht: " + Erlaubt.warumNicht(mc) : "");
	}
}
