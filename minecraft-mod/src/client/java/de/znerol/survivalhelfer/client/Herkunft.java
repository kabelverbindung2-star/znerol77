package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

import net.minecraft.client.Minecraft;

/** "!hol wie hast du das gefunden" oder "!ki wie hat der Bot das gefunden": Der Hol-Bot erklärt, woher er etwas weiß. Ganz ehrlich, auch bei Cheats. */
final class Herkunft {
	private record Fund(String was, String wie, long wann) {
	}

	private static final Deque<Fund> FUNDE = new ArrayDeque<>();

	private Herkunft() {
	}

	static void merken(String was, String wie) {
		Fund alt = FUNDE.peekFirst();
		if (alt != null && alt.was.equals(was) && alt.wie.equals(wie)) {
			FUNDE.removeFirst(); // dasselbe nochmal: nur die Zeit erneuern
		}
		FUNDE.addFirst(new Fund(was, wie, System.currentTimeMillis()));
		if (FUNDE.size() > 12) {
			FUNDE.removeLast();
		}
	}

	/** Ist das so eine Frage? null = nein. {@code ki} = die Frage ging an die KI, dann muss klar sein, dass der Bot gemeint ist. */
	static String antwort(String satz, boolean ki) {
		String s = satz.toLowerCase(Locale.ROOT).replaceAll("[.,!?]", " ").replaceAll("\\s+", " ").strip();
		boolean frage = s.matches(".*\\b(wie|woher|warum|wieso|womit)\\b.*\\b(gefunden|findest|findet|gewusst|wusste|wusstest|weißt|weiß|weisst|weiss|entdeckt|gesehen)\\b.*");
		if (!frage || ki && !s.matches(".*\\b(hol-?bot|holbot|bot|der|er|du)\\b.*\\b(das|die|den|es|gerade|eben|höhle|hoehle|erz|eisen|diamant\\w*|lava)\\b.*")) {
			return null;
		}
		if (ki && !s.contains("bot") && !HolBot.beschaeftigt()) {
			return null;
		}
		if (FUNDE.isEmpty()) {
			return "Ich habe noch nichts Besonderes gefunden, seit du das Spiel gestartet hast.";
		}
		String such = s.contains("höhle") || s.contains("hoehle") ? "höhle" : s.contains("lava") ? "lava" : s.contains("eisen") ? "eisen" : s.contains("diamant") ? "diamant" : "";
		StringBuilder b = new StringBuilder();
		int n = 0;
		for (Fund f : FUNDE) {
			if (!such.isEmpty() && !f.was.toLowerCase(Locale.ROOT).contains(such)) {
				continue;
			}
			long sek = (System.currentTimeMillis() - f.wann) / 1000;
			b.append(n == 0 ? "" : "\n").append(f.was).append(" (vor ").append(sek < 90 ? sek + " Sekunden" : sek / 60 + " Minuten").append("): ").append(f.wie);
			if (++n == 3) {
				break;
			}
		}
		if (n == 0) {
			return antwort("wie hast du das gefunden", false);
		}
		Minecraft mc = Minecraft.getInstance();
		return b + "\nGerade: " + Stufen.NAMEN[Erlaubt.hier(mc) ? Einstellungen.BOT_STUFE.wert() : 0] + ".";
	}
}
