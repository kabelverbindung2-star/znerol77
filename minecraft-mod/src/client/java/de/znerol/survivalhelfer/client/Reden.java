package de.znerol.survivalhelfer.client;

import java.util.Locale;

import net.minecraft.client.Minecraft;

/** Mit dem Hol-Bot reden: Regeln ("benutz keine Elytra"), Fragen ("was machst du") und die Anzeige. Braucht keine KI. */
final class Reden {
	private Reden() {
	}

	/** Antwort, oder null = das ist ein Auftrag. */
	static String antwort(Minecraft mc, String satz) {
		if (mc.player == null || mc.level == null) {
			return null;
		}
		String s = satz.toLowerCase(Locale.ROOT).replaceAll("[.,!?]", " ").replaceAll("\\s+", " ").strip();
		if (s.matches("(zeig )?(deine )?(notizen|gemerkt|merkliste)|was hast du dir gemerkt.*")) {
			return Notizen.liste(mc, mc.player);
		}
		if (s.matches("(zeig )?(den |deinen )?(fehler ?)?bericht|(zeig )?(deine |die )?fehler|was hast du falsch gemacht.*")) {
			mc.execute(() -> Bericht.oeffnen(mc));
			return "Hier ist mein Bericht.";
		}
		if (s.matches("(zeig )?gelernt(es)?|was hast du( alles| schon)* gelernt.*")) {
			return Lernen.liste(mc) + Tempo.liste();
		}
		if (s.matches("vergiss (alles )?(was du )?(alles )?gelernt.*|vergiss (das )?gelernte.*")) {
			Tempo.vergessen();
			return Lernen.vergessen(mc);
		}
		if (s.matches("(was|wo) (machst|tust|bist|suchst) du.*|status")) {
			return HolBot.beschaeftigt() ? "Ich: " + HolBot.wasMachtEr() + "." : "Ich habe gerade nichts zu tun.";
		}
		if (s.matches(".*\\b(anzeige|text)\\b.*\\b(an|ein|zeigen|aus|weg|ausblenden)\\b.*")) {
			boolean an = !s.matches(".*\\b(aus|weg|ausblenden)\\b.*");
			Einstellungen.BOT_ANZEIGE.setzen(an ? 1 : 0);
			return an ? "Okay, ich zeige wieder an, was ich mache." : "Okay, ich zeige nichts mehr an.";
		}
		String woher = Herkunft.antwort(satz, false);
		if (woher != null) {
			return woher;
		}
		String stufe = Stufen.befehl(mc, s);
		if (stufe != null) {
			return stufe;
		}
		String regel = Regeln.ausSatz(satz);
		if (regel == null) {
			return null;
		}
		if (s.matches(".*\\b(essen|nahrung|brot)\\b.*")) {
			HolBot.melden(regel, true); // "hol Essen, aber ohne Tiere": Regel merken und den Auftrag trotzdem machen
			return null;
		}
		return regel + (HolBot.beschaeftigt() ? " Ich mache weiter." : "");
	}
}
