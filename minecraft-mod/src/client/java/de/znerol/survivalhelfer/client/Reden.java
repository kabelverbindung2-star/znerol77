package de.znerol.survivalhelfer.client;

import java.util.Locale;

import net.minecraft.client.Minecraft;

/** Mit dem Hol-Bot reden: Regeln ("benutz keine Elytra"), Fragen ("was machst du") und die Anzeige. Braucht keine KI. */
final class Reden {
	private Reden() {
	}

	/** Tippfehler und fehlende Umlaute (viele diktieren oder tippen schnell): so versteht der Rest den Satz. */
	private static final String[][] GLATT = {{"\\b(?:nich|nciht|nihct|nicth|net|ned)\\b", "nicht"}, {"r(?:ue|[uü])s+t?[uo]ng", "rüstung"},
			{"\\bd(?:ia?|ai|ie)[mn][aeo]{0,2}n?d?t(?:en|n|e)?\\b", "diamanten"}, {"\\beis(?:s?en|n)\\b", "eisen"}, {"\\b(?:essn|esen|eßen)\\b", "essen"},
			{"spi(?:tz|z|ts)[ -]?ha(?:ck|k|kc)e", "spitzhacke"}, {"\\bunter ?ir?d\\w{0,4}sch", "unterirdisch"}, {"\\b(?:ueber|uber)(?=irdisch|\\b)", "über"},
			{"oberfl(?:ae|a)che", "oberfläche"}, {"drau(?:ss|s)en", "draußen"}, {"\\bh(?:oe|o)hle", "höhle"}, {"\\bh(?:oe|o)r(e?)\\b", "hör$1"}, {"aufh(?:oe|o)ren", "aufhören"},
			{"\\bfuenf|\\bfunf", "fünf"}, {"\\bzwoelf", "zwölf"}, {"schoen", "schön"}, {"\\bgross", "groß"}, {"\\bt(?:oe|o)te(?=n?\\b)", "töte"}, {"h(?:ue|u)gel\\b", "hügel"},
			{"\\bmoechte", "möchte"}, {"\\bzurueck", "zurück"}, {"\\bh(?:ue|u)tte\\b", "hütte"}, {"\\bkuehe", "kühe"},
			{"(?<=\\b(?:ne|eine|meine|deine|die|große|schöne|sichere|kleine) )(?:bas|baes|bays|beys|beis|bass|bäse|bsae|baase)\\b", "base"}};

	/** Derselbe Satz, nur ohne die häufigsten Schreibfehler. Spielernamen bleiben, wie sie sind. */
	static String glatt(String satz) {
		String s = satz.strip().replaceAll("\\s+", " ");
		if (s.matches("(?i)(?:!hol )?(?:pvp|spieler|players?)\\b.*")) {
			return s;
		}
		for (String[] g : GLATT) {
			s = java.util.regex.Pattern.compile(g[0], java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE).matcher(s).replaceAll(g[1]);
		}
		return s;
	}

	private static final String DAZU = "(?:nein|bitte|jetzt|sofort|ok|okay|hey|bot|hol ?-?bot|mal|halt|du sollst|er soll|soll|damit|alles|endlich|das|sein|doch)";

	/** Soll er aufhören? "Stopp!", "hör auf", "bau nicht weiter". Das muss immer klappen, egal wie man es sagt. */
	static boolean stopp(String satz) {
		String s = glatt(satz).toLowerCase(Locale.ROOT).replaceAll("[.,!?]", " ").replaceAll("\\s+", " ").strip();
		if (s.matches("(?:halt|stehen bleiben|warte)")) {
			return HolBot.beschaeftigt(); // sonst ist das eine Einstellung für Monster
		}
		if (s.matches("(?:" + DAZU + " )*hör(?:e|t)? auf (?:zu|mit) .*")) {
			return !s.matches(".*\\b(?:und|sondern|dann|tiere?n?|kühe|schweine|schafe|hühner|elytra|fliegen|höhlen?|boot|boote)\\b.*"); // das sind Regeln oder neue Aufträge
		}
		return s.matches("(?:(?:" + DAZU + " )*(?:stop\\w*|stoop|sotp|stpo|hör(?:e|t)?(?: " + DAZU + ")* auf|aufhören|abbrechen|abbruch|brich(?: " + DAZU + ")* ab|pause|pausieren?|bleib(?:e)?(?: " + DAZU
				+ ")* stehen|halte?(?: " + DAZU + ")* an|lass (?:das|es)|schluss|genug|es reicht|nicht (?:mehr )?weiter(?:machen|bauen|graben|laufen|gehen)?"
				+ "|(?:bau|mach|grab|geh|lauf)e?(?: (?:an|der|die|base|das|haus|" + DAZU + "))* nicht (?:mehr )?weiter(?: ?bauen| ?machen)?)(?: " + DAZU + ")*(?: |$))+");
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
		if (s.matches("(zeig )?(mir )?(den |deinen )?(fehler ?)?bericht( an)?|(zeig )?(mir )?(deine |die )?fehler( an)?|was hast du falsch gemacht.*")) {
			mc.execute(() -> Bericht.oeffnen(mc));
			return "Hier ist mein Bericht.";
		}
		if (s.matches("(zeig )?gelernt(es)?|was hast du( alles| schon)* gelernt.*")) {
			return Lernen.liste(mc) + Tempo.liste() + Zuschauen.liste();
		}
		if (s.matches("vergiss (alles )?(was du )?(alles )?gelernt.*|vergiss (das )?gelernte.*")) {
			Tempo.vergessen();
			Zuschauen.vergessen();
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
		// "spiel ohne cheats", "mach den Modus auf voll": die Stufe steckt irgendwo im Satz
		if (s.matches(".*\\b(cheat\\w*|schumm\\w*|modus)\\b.*") && !s.matches("(wie|was|warum|wieso|kann|darf|welche\\w*)\\b.*") && s.split(" ").length <= 8) {
			String wie = s.matches(".*\\b(nicht|ohne|keine?n?|aus|ehrlich|legit)\\b.*") ? "ohne" : s.matches(".*\\b(etwas|bisschen|wenig)\\b.*") ? "etwas" : s.matches(".*\\b(voll\\w*|alle|an|komplett)\\b.*") ? "voll" : null;
			if (wie != null) {
				stufe = Stufen.befehl(mc, "modus " + wie);
				if (Auftraege.erkennen(s) == null) {
					return stufe;
				}
				HolBot.melden(stufe, true); // "hol Diamanten ohne Cheats": beides
				return null;
			}
		}
		if (s.matches("(bitte |bot )*(komm\\w*( bitte| mal| sofort| jetzt)*( her| hier ?her| zu mir| mit| zurück)?( bitte| jetzt)*|folge? mir|folgen)")) {
			return "Ich bin deine Figur, ich bin also schon da, wo du bist. Nach Hause gehen: !hol nach hause. Aufhören: !hol stop";
		}
		String regel = Regeln.ausSatz(satz);
		if (regel == null) {
			return null;
		}
		if (s.matches(".*\\b(essen|nahrung|brot)\\b.*")) {
			HolBot.melden(regel, true); // "hol Essen, aber ohne Tiere": Regel merken und den Auftrag trotzdem machen
			return null;
		}
		// "hol Diamanten, aber geh nicht in Höhlen": auch hier beides
		String vorn = s.split("\\b(?:aber|ohne|nicht|nie|keine?n?|und)\\b", 2)[0];
		if (vorn.length() < s.length() && !vorn.matches(".*(jag|tier|fleisch|töt|höhle|boot|elytra|flieg).*") && Auftraege.erkennen(vorn) != null) {
			HolBot.melden(regel, true);
			return null;
		}
		return regel + (HolBot.beschaeftigt() ? " Ich mache weiter." : "");
	}
}
