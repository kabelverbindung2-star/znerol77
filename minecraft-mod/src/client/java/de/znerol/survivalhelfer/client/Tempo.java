package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Der Hol-Bot lernt aus verlorener Zeit, über alle Welten hinweg: Wie lange braucht er für einen Schritt sonst? Dauert etwas Unwichtiges viel
 * länger, lässt er es bleiben und versucht es nächstes Mal kürzer. Und er merkt sich, ob er Erz in Höhlen oder in Gängen schneller findet.
 * Das sind Mittelwerte und feste Regeln, keine KI.
 */
final class Tempo {
	static final class Schritt {
		/** Wie oft geschafft, wie viele Sekunden im Schnitt, wie oft zuletzt hintereinander aufgegeben. */
		int geschafft, aufgegeben;
		float sekunden;
	}

	static final class Weg {
		float sekunden, stueck;

		float proMinute() {
			return sekunden < 1 ? 0 : stueck * 60 / sekunden;
		}
	}

	static final class Wissen {
		Map<String, Schritt> schritte = new TreeMap<>();
		Map<String, Weg> wege = new TreeMap<>();
	}

	/** Schön zu haben, aber zur Not geht es ohne: So viele Sekunden darf es höchstens dauern, solange er es noch nicht besser weiß. */
	private static final Map<String, Integer> UNWICHTIG = Map.of(
			"Feuerstein für Pfeile", 240,
			"Federn für Pfeile (Hühner)", 240,
			"Faden und Pfeile (Spinnen, Skelette)", 420,
			"Schneebälle für die Lohen", 180,
			"Gold für Goldstiefel (gegen Piglins)", 480,
			"Eisen für Ersatz-Schilde", 300,
			"Essen für die Reise", 600);
	private static final int KURZ = 90;

	private static Wissen wissen;
	private static boolean neu;
	/** Dieser Durchgang: Schritt → verbrauchte Ticks und wann er zuletzt dran war. */
	private static final Map<String, int[]> VERBRAUCHT = new HashMap<>();
	private static final Map<String, Integer> LASSEN = new HashMap<>();
	private static int uhr;
	private static String schritt = "";
	private static int seit;

	private Tempo() {
	}

	private static Path datei() {
		return FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer-tempo.json");
	}

	private static Wissen wissen() {
		if (wissen == null) {
			try {
				wissen = Files.exists(datei()) ? new Gson().fromJson(Files.readString(datei()), Wissen.class) : null;
			} catch (IOException | JsonParseException e) {
				wissen = null; // kaputte Datei: neu anfangen
			}
			if (wissen == null || wissen.schritte == null || wissen.wege == null) {
				wissen = new Wissen();
			}
		}
		return wissen;
	}

	private static void speichern() {
		if (!neu) {
			return;
		}
		neu = false;
		try {
			Files.writeString(datei(), new Gson().toJson(wissen()));
		} catch (IOException e) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Zeiten nicht gespeichert", e);
		}
	}

	/** Jeden Tick, in dem der Bot arbeitet. {@code name}: der Schritt aus dem Plan ("" = einzelner Auftrag). */
	static void tick(String name) {
		uhr++;
		if (!name.equals(schritt)) {
			schritt = name;
			seit = uhr;
		}
		if (!name.isEmpty()) {
			int[] v = VERBRAUCHT.computeIfAbsent(name, k -> new int[2]);
			if (uhr - v[1] > 20 * 60 * 10) {
				v[0] = 0; // lange her: neuer Anlauf
			}
			v[0]++;
			v[1] = uhr;
		}
		if (uhr % 1200 == 0) {
			speichern();
		}
	}

	/** Der Schritt hat geklappt. */
	static void geschafft(String name) {
		if (name.isEmpty() || !name.equals(schritt) || !Einstellungen.BOT_LERNT.an()) {
			return;
		}
		float s = (uhr - seit) / 20F;
		Schritt x = wissen().schritte.computeIfAbsent(name, k -> new Schritt());
		x.sekunden = x.geschafft == 0 ? s : x.sekunden * 0.7F + s * 0.3F;
		x.geschafft++;
		x.aufgegeben = 0;
		schritt = "";
		neu = true;
	}

	/** So viele Sekunden gibt er diesem unwichtigen Schritt. */
	static int frist(String name) {
		Integer hoechstens = UNWICHTIG.get(name);
		if (hoechstens == null) {
			return Integer.MAX_VALUE;
		}
		Schritt x = Einstellungen.BOT_LERNT.an() ? wissen().schritte.get(name) : null;
		if (x == null) {
			return hoechstens;
		}
		double f = x.geschafft >= 2 ? Math.min(hoechstens, x.sekunden * 3 + 30) : hoechstens;
		return (int) Math.max(KURZ, f * Math.pow(0.6, Math.min(4, x.aufgegeben)));
	}

	/** Zu viel Zeit damit verloren? Dann merkt er es sich und lässt diesen Schritt für diesen Durchgang aus. */
	static boolean aufgeben(String name) {
		int[] v = VERBRAUCHT.get(name);
		if (v == null || v[0] / 20 < frist(name)) {
			return false;
		}
		v[0] = 0;
		LASSEN.put(name, uhr + 20 * 60 * 20);
		if (Einstellungen.BOT_LERNT.an()) {
			wissen().schritte.computeIfAbsent(name, k -> new Schritt()).aufgegeben++;
			neu = true;
			speichern();
		}
		return true;
	}

	/** Diesen Schritt hat er vorhin aufgegeben. */
	static boolean lassen(String name) {
		return uhr < LASSEN.getOrDefault(name, 0);
	}

	/** So viel Zeit hat er für Erz in einer Höhle ("Höhle") oder in seinem Gang ("Gang") gebraucht und so viel gefunden. */
	static void erz(String name, String wo, int ticks, int stueck) {
		if (!Einstellungen.BOT_LERNT.an()) {
			return;
		}
		Weg w = wissen().wege.computeIfAbsent(name + "/" + wo, k -> new Weg());
		w.sekunden += ticks / 20F;
		w.stueck += stueck;
		if (w.sekunden > 3600) { // das Neue soll mehr zählen als das Alte
			w.sekunden /= 2;
			w.stueck /= 2;
		}
		neu |= stueck > 0;
	}

	/** Wie viel mal besser waren Höhlen als Gänge für dieses Erz? 1 = weiß er noch nicht (unter fünf Minuten probiert). */
	static float hoehleBesser(String name) {
		Weg h = wissen().wege.get(name + "/Höhle"), g = wissen().wege.get(name + "/Gang");
		float du = Zuschauen.hoehlenFaktor(name); // von dir abgeschaut
		if (!Einstellungen.BOT_LERNT.an() || h == null || g == null || h.sekunden < 300 || g.sekunden < 300) {
			return du;
		}
		return Math.max(0.2F, Math.min(5, du * (h.proMinute() + 0.2F) / (g.proMinute() + 0.2F)));
	}

	/** So viele Ticks gräbt er vergeblich, bis er lieber in eine Höhle geht: Hat er gelernt, dass Höhlen besser sind, geht er früher. */
	static int geduld(String name, int normal) {
		return Math.round(normal * Math.max(0.33F, Math.min(1.6F, 1 / hoehleBesser(name))));
	}

	/** Für "!hol was hast du gelernt". */
	static String liste() {
		StringBuilder s = new StringBuilder();
		wissen().wege.keySet().stream().filter(k -> k.endsWith("/Höhle")).map(k -> k.substring(0, k.indexOf('/'))).forEach(n -> {
			Weg h = wissen().wege.get(n + "/Höhle"), g = wissen().wege.get(n + "/Gang");
			if (g != null && h.sekunden >= 300 && g.sekunden >= 300) {
				s.append(String.format(java.util.Locale.GERMANY, " %s: in Höhlen %.1f pro Minute, in Gängen %.1f.", n, h.proMinute(), g.proMinute()));
			}
		});
		wissen().schritte.forEach((n, x) -> {
			if (x.aufgegeben > 0) {
				s.append(" ").append(n).append(": dauert zu lange, nächstes Mal höchstens ").append(Math.max(1, Math.round(frist(n) / 60F))).append(" min.");
			}
		});
		return s.isEmpty() ? "" : " Zeiten:" + s;
	}

	static void vergessen() {
		wissen = new Wissen();
		LASSEN.clear();
		VERBRAUCHT.clear();
		neu = true;
		speichern();
	}
}
