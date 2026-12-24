package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Was du dem Hol-Bot gesagt hast, woran er sich halten soll: "!hol benutz keine Elytra", "!hol keine Tiere töten". Das bleibt, bis du es
 * wieder erlaubst ("!hol du darfst wieder die Elytra benutzen"), auch nach einem Neustart.
 */
final class Regeln {
	static final String KEINE_ELYTRA = "elytra", KEINE_TIERE = "tiere", KEINE_HOEHLEN = "höhlen", KEIN_BOOT = "boot";
	/** Worte im Satz → Regel. */
	private static final Map<String, String> WORTE = new LinkedHashMap<>();
	private static final Map<String, String> TEXT = Map.of(KEINE_ELYTRA, "die Elytra", KEINE_TIERE, "Tiere jagen", KEINE_HOEHLEN, "Höhlen", KEIN_BOOT, "das Boot");

	static {
		WORTE.put("elytra\\w*|elitra\\w*|flieg\\w*|flügel", KEINE_ELYTRA);
		WORTE.put("tiere?n?|kühe?|kuh|schweine?|schafe?|hühner|huhn|fleisch", KEINE_TIERE);
		WORTE.put("höhlen?|hoehlen?|caves?", KEINE_HOEHLEN);
		WORTE.put("boote?|boot", KEIN_BOOT);
	}

	private static Set<String> an;

	private Regeln() {
	}

	private static Path datei() {
		return FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer-regeln.txt");
	}

	private static Set<String> alle() {
		if (an == null) {
			an = new LinkedHashSet<>();
			try {
				if (Files.exists(datei())) {
					Files.readAllLines(datei()).stream().filter(TEXT::containsKey).forEach(an::add);
				}
			} catch (IOException e) {
				an.clear();
			}
		}
		return an;
	}

	static boolean gilt(String regel) {
		return alle().contains(regel);
	}

	/** Ist der Satz eine Regel ("benutz nicht …", "keine …", "du darfst wieder …")? Dann merken und antworten, sonst null. */
	static String ausSatz(String satz) {
		String s = " " + satz.toLowerCase(Locale.ROOT).replaceAll("[.,!?]", " ").replaceAll("\\s+", " ").strip() + " ";
		String regel = null;
		for (Map.Entry<String, String> e : WORTE.entrySet()) {
			if (s.matches(".*\\b(?:" + e.getKey() + ")\\b.*")) {
				regel = e.getValue();
				break;
			}
		}
		if (regel == null) {
			return null;
		}
		boolean nein = s.matches(".*\\b(?:nicht|nie|niemals|keine?n?|ohne|verboten|hör auf|lass)\\b.*");
		boolean ja = s.matches(".*\\b(?:wieder|darfst|erlaubt|ruhig|benutze?|nutze?|nimm|verwende?)\\b.*");
		// "hol 10 Fleisch" oder "jag Tiere" ist ein Auftrag, keine Regel
		if (!nein && (!ja || s.matches(".*\\b(?:hole?|jage?|such\\w*)\\b.*"))) {
			return null;
		}
		boolean neu = nein ? alle().add(regel) : alle().remove(regel);
		try {
			Files.write(datei(), alle());
		} catch (IOException e) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Regeln: konnte nicht speichern", e);
		}
		return nein ? (neu ? "Okay, " : "Mache ich schon: ") + TEXT.get(regel) + " lasse ich." : "Okay, " + TEXT.get(regel) + " ist wieder erlaubt.";
	}
}
