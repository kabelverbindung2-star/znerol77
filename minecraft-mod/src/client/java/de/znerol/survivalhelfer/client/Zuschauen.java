package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * Springst du ein und steuerst selbst, schaut der Hol-Bot zu: Wie lange, wo, wie viel Erz? Warst du klar schneller, merkt er sich, was du anders
 * gemacht hast (Höhle statt Gang, andere Höhe), und macht es nächstes Mal auch so. Hilft das zweimal nicht, vergisst er es wieder.
 * Außerdem schreibt er die Kurzfassung oben im Bericht. Das sind feste Regeln mit gemerkten Zahlen, keine KI.
 */
final class Zuschauen {
	private static final int GANG = 0, HOEHLE = 1, OBEN = 2;
	private static final String[] WO = {"in Gängen", "in Höhlen", "draußen"};
	/** So viel mehr pro Minute muss es sein. */
	private static final float KLAR = 1.3F;

	/** Unter der Erde nach einem Erz gesucht, getrennt nach Gang und Höhle. */
	static final class Zahlen {
		float[] sekunden = new float[2], stueck = new float[2];
		/** Funde an verschiedenen Stellen: Eine einzige große Ader ist Glück. */
		float adern, hoehen;

		float zeit() {
			return sekunden[GANG] + sekunden[HOEHLE];
		}

		float menge() {
			return stueck[GANG] + stueck[HOEHLE];
		}

		float proMinute() {
			return zeit() < 1 ? 0 : menge() * 60 / zeit();
		}

		boolean heil() {
			return sekunden != null && stueck != null && sekunden.length == 2 && stueck.length == 2;
		}

		void altern() {
			if (zeit() > 3600) { // das Neue soll mehr zählen als das Alte
				for (int i = 0; i < 2; i++) {
					sekunden[i] /= 2;
					stueck[i] /= 2;
				}
				adern /= 2;
				hoehen /= 2;
			}
		}
	}

	static final class Tipp {
		/** "Höhle", "Gang" oder "Höhe" (dann gilt {@code hoehe}). */
		String art;
		int hoehe, geholfen, umsonst;
		/** Funde pro Minute: der Bot vorher und du. */
		float vorher, du;
		float sekunden, stueck;
	}

	static final class Wissen {
		Map<String, Zahlen> bot = new TreeMap<>(), du = new TreeMap<>();
		Map<String, Tipp> tipps = new TreeMap<>();
	}

	/** Nur für den Bericht, gilt bis zum Verlassen der Welt: ein Schritt und wer daran wie lange gearbeitet hat. */
	private static final class Posten {
		int botTicks, botStueck, duMal, duTicks, duStueck, fest, danach;
		int[] duWo = new int[3];
		int duHoehen;
		String was = "", werkzeug = "";
	}

	/** Du steuerst gerade. */
	private static final class Einsatz {
		String schritt, sache;
		BlockPos start, letzt, ziel;
		int ticks, stand, stueck, bloecke;
	}

	private static Wissen wissen;
	private static boolean neu;
	private static Object verbindung;
	private static final Map<String, Posten> POSTEN = new LinkedHashMap<>();
	private static final Map<String, Integer> VERTAN = new LinkedHashMap<>();
	private static final List<String> GELERNT = new ArrayList<>();
	private static Einsatz einsatz;
	private static int uhr, einsatzEnde = -9999;
	private static String einsatzSchritt = "";
	private static BlockPos anker, letzterFund;
	private static int ankerSeit;
	private static String letztesWas = "";
	/** Von der letzten Messung (jede Sekunde): Wo ist er, und zählt die Zeit? */
	private static int wo;
	private static boolean zaehlt;
	private static String sache, schrittJetzt = "";
	private static int normalHoehe;
	private static String gesagt = "";
	private static long gesagtUm;

	private Zuschauen() {
	}

	// ------------------------------------------------------------------ Merken

	private static Path datei() {
		return FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer-zuschauen.json");
	}

	private static Wissen wissen() {
		if (wissen == null) {
			try {
				wissen = Files.exists(datei()) ? new Gson().fromJson(Files.readString(datei()), Wissen.class) : null;
			} catch (IOException | JsonParseException e) {
				wissen = null; // kaputte Datei: neu anfangen
			}
			if (wissen == null || wissen.bot == null || wissen.du == null || wissen.tipps == null) {
				wissen = new Wissen();
			}
			wissen.bot.values().removeIf(z -> z == null || !z.heil());
			wissen.du.values().removeIf(z -> z == null || !z.heil());
			wissen.tipps.values().removeIf(t -> t == null || t.art == null);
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
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Zugeschautes nicht gespeichert", e);
		}
	}

	/** Es gibt nur eine Handvoll Erze. Steht mehr in der Datei, hat jemand daran gebastelt. */
	private static Zahlen zahlen(Map<String, Zahlen> m, String name) {
		if (m.size() > 20 && !m.containsKey(name)) {
			m.clear();
		}
		return m.computeIfAbsent(name, k -> new Zahlen());
	}

	private static Posten posten(String schritt) {
		if (POSTEN.size() > 60 && !POSTEN.containsKey(schritt)) {
			POSTEN.remove(POSTEN.keySet().iterator().next());
		}
		return POSTEN.computeIfAbsent(schritt, k -> new Posten());
	}

	// ------------------------------------------------------------------ Zuschauen

	/**
	 * Jeden Tick, in dem ein Auftrag läuft. {@code du}: du steuerst. {@code was}: das Erz oder der Block, den er sammelt (oder null).
	 * {@code hoehe}: so tief gräbt er nach diesem Erz, oder MIN_VALUE, wenn die Zeit hier nicht zählt (noch viel zu weit oben, Cheats, kein Erz).
	 */
	static void tick(Minecraft mc, LocalPlayer p, boolean du, String schritt, String was, int hoehe, BlockPos ziel) {
		uhr++;
		if (mc.getConnection() != verbindung) {
			verbindung = mc.getConnection();
			POSTEN.clear();
			VERTAN.clear();
			GELERNT.clear();
			einsatz = null;
			anker = letzterFund = null;
			einsatzEnde = -9999;
		}
		if (einsatz != null && !(du && einsatz.schritt.equals(schritt))) {
			beenden(mc);
		}
		sache = was;
		schrittJetzt = schritt;
		Posten s = posten(schritt);
		boolean wartet = Werkbank.laeuft() || Ofen.laeuft() || Schutz.laeuft();
		if (anker == null || !anker.closerThan(p.blockPosition(), 3) || wartet && !du) {
			anker = p.blockPosition();
			ankerSeit = uhr;
		}
		if (du) {
			if (einsatz == null) {
				einsatz = new Einsatz();
				einsatz.schritt = schritt;
				einsatz.sache = was;
				einsatz.start = p.blockPosition();
				einsatz.ziel = ziel;
				einsatz.stand = uhr - ankerSeit;
				s.was = kurzText(letztesWas);
			}
			einsatz.ticks++;
			einsatz.letzt = p.blockPosition();
		} else {
			s.botTicks++;
			letztesWas = HolBot.wasMachtEr(); // sobald du steuerst, steht dort nur noch "du steuerst"
			String vertan = Schutz.laeuft() ? "Auf den Morgen gewartet oder versteckt" : HolBot.flieht() ? "Vor Monstern weggelaufen" : null;
			if (vertan != null) {
				VERTAN.merge(vertan, 1, Integer::sum);
				ankerSeit = uhr;
			} else if (uhr - ankerSeit >= 400 && VERTAN.size() < 40) {
				VERTAN.merge("Auf der Stelle gestanden: " + kurzText(HolBot.wasMachtEr()), uhr - ankerSeit == 400 ? 400 : 1, Integer::sum);
			}
		}
		if (uhr % 20 == 0) {
			messen(p, du, was, hoehe);
		}
		if (uhr % 1200 == 0) {
			speichern();
		}
	}

	private static void messen(LocalPlayer p, boolean du, String was, int hoehe) {
		boolean unten = HolBot.unterErde(p);
		wo = !unten ? OBEN : HolBot.offeneHoehle((net.minecraft.client.multiplayer.ClientLevel) p.level(), p.blockPosition()) ? HOEHLE : GANG;
		zaehlt = unten && was != null && hoehe != Integer.MIN_VALUE && p.level().dimension() == Level.OVERWORLD && Einstellungen.BOT_LERNT.an();
		if (!zaehlt) {
			return;
		}
		normalHoehe = hoehe;
		Tipp t = wissen().tipps.get(was);
		if (du) {
			Zahlen z = zahlen(wissen().du, was);
			z.sekunden[wo]++;
			z.altern();
		} else if (t == null) {
			Zahlen z = zahlen(wissen().bot, was);
			z.sekunden[wo]++;
			z.altern();
		} else {
			t.sekunden++;
			String text = pruefen(was, t);
			if (text != null) {
				HolBot.melden(text, false);
				speichern();
			}
		}
		neu = true;
	}

	/** Ein Block wurde abgebaut, von dir oder vom Bot. {@code gesucht}: Den sollte er holen. */
	static void abgebaut(LocalPlayer p, boolean gesucht) {
		ankerSeit = uhr;
		if (einsatz != null) {
			einsatz.bloecke++;
		}
		if (!gesucht || p == null || sache == null) {
			return;
		}
		BlockPos hier = p.blockPosition();
		boolean ader = letzterFund == null || !letzterFund.closerThan(hier, 9);
		letzterFund = hier;
		if (einsatz == null) {
			botStueck();
		} else {
			einsatz.stueck++;
			Posten s = posten(einsatz.schritt);
			s.duStueck++;
			s.duWo[wo]++;
			s.duHoehen += hier.getY();
			s.werkzeug = p.getMainHandItem().isEmpty() ? "der Hand" : p.getMainHandItem().getHoverName().getString();
		}
		if (!zaehlt || wo == OBEN) {
			return;
		}
		Tipp t = wissen().tipps.get(sache);
		if (einsatz == null && t != null) {
			t.stueck++;
		} else {
			Zahlen z = zahlen(einsatz != null ? wissen().du : wissen().bot, sache);
			z.stueck[wo]++;
			z.hoehen += hier.getY();
			z.adern += ader ? 1 : 0;
		}
		neu = true;
	}

	private static void botStueck() {
		Posten s = POSTEN.get(schrittJetzt);
		if (s != null) {
			s.botStueck++;
		}
	}

	/** Du hast losgelassen (oder den Auftrag beendet). */
	private static void beenden(Minecraft mc) {
		Einsatz e = einsatz;
		einsatz = null;
		anker = null;
		int ticks = Math.max(1, e.ticks - 60); // er wartet immer noch 3 Sekunden, ob du weitermachst
		double weit = Math.sqrt(e.start.distSqr(e.letzt));
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("ZUSCHAUEN {} / {}: {} s, {} Bloecke, {} gesucht, {} weit, stand vorher {} s", e.schritt, e.sache, ticks / 20, e.bloecke, e.stueck, (int) weit, e.stand / 20);
		}
		if (ticks < 60 && e.bloecke == 0 && weit < 6) {
			return; // nur kurz geschubst
		}
		Posten s = posten(e.schritt);
		s.duMal++;
		s.duTicks += ticks;
		einsatzEnde = uhr;
		einsatzSchritt = e.schritt;
		// Er stand fest, und du hast ihn weggebracht, ohne das Stück zu holen: Das Stück lässt er aus
		if (e.stand >= 300 && weit >= 6) {
			s.fest = Math.max(s.fest, e.stand);
			if (e.ziel != null) {
				HolBot.auslassen(e.ziel);
			}
		}
		if (e.sache != null && Einstellungen.BOT_LERNT.an()) {
			String text = vergleichen(e.sache, normalHoehe);
			if (text != null) {
				Bericht.fehler(e.schritt, "Du warst klar schneller als ich");
				if (mc.player != null) {
					HolBot.melden(text, false);
				}
			}
		}
		speichern();
	}

	/** Der Schritt hat geklappt. War es gleich, nachdem du geholfen hast? */
	static void geschafft(String schritt) {
		if (uhr - einsatzEnde < 20 * 30 && schritt.equals(einsatzSchritt)) {
			posten(schritt).danach++;
			einsatzEnde = -9999;
		}
	}

	// ------------------------------------------------------------------ Lernen

	/** Warst du klar schneller, und nicht nur aus Glück? Dann einen Tipp merken. Gibt zurück, was er dazu sagt (oder null). */
	static String vergleichen(String name, int normal) {
		Wissen w = wissen();
		Zahlen b = w.bot.get(name), d = w.du.get(name);
		if (b == null || d == null || w.tipps.containsKey(name) || b.zeit() < 180 || d.zeit() < 60 || d.menge() < 4 || d.adern < 2
				|| d.proMinute() < KLAR * b.proMinute() || d.adern / d.zeit() < KLAR * (b.adern + 1) / b.zeit()) { // +1: gleich hätte er vielleicht auch etwas gefunden
			return null;
		}
		Tipp t = new Tipp();
		int hoehe = Math.round(d.hoehen / d.menge());
		boolean botInHoehle = b.sekunden[HOEHLE] > b.zeit() / 2;
		if (d.stueck[HOEHLE] >= d.menge() * 0.6F && !botInHoehle) {
			t.art = "Höhle";
		} else if (d.stueck[GANG] >= d.menge() * 0.6F && !name.equals("Kohleerz") && Math.abs(begrenzt(hoehe, normal) - normal) >= 8) {
			t.art = "Höhe";
			t.hoehe = begrenzt(hoehe, normal);
		} else if (d.stueck[GANG] >= d.menge() * 0.6F && botInHoehle) {
			t.art = "Gang";
		} else {
			return null; // schneller, aber er weiß nicht, woran es lag
		}
		t.vorher = b.proMinute();
		t.du = d.proMinute();
		w.tipps.put(name, t);
		w.du.remove(name);
		neu = true;
		String text = name + ": Du warst " + (t.vorher < 0.05F ? "viel schneller" : zahl(t.du / t.vorher) + "x so schnell wie ich") + ". Nächstes Mal " + so(t) + ".";
		GELERNT.add(text);
		return text;
	}

	/** Nicht in die Lavaseen ganz unten, und nicht so hoch, dass er das Erz an der Oberfläche sucht. */
	private static int begrenzt(int hoehe, int normal) {
		return Math.max(Math.max(-58, normal - 32), Math.min(Math.min(39, normal + 32), hoehe));
	}

	private static String so(Tipp t) {
		return t.art.equals("Höhe") ? "suche ich auf Höhe " + t.hoehe : t.art.equals("Höhle") ? "gehe ich früher in Höhlen" : "grabe ich lieber gleich selbst";
	}

	/** Alle fünf Minuten Suche: Hat der Tipp geholfen? Zweimal nicht, dann weg damit. */
	static String pruefen(String name, Tipp t) {
		if (t.sekunden < 300) {
			return null;
		}
		boolean besser = t.stueck * 60 / t.sekunden > t.vorher * 1.1F;
		t.sekunden = t.stueck = 0;
		if (besser) {
			t.geholfen++;
			t.umsonst = 0;
		} else if (++t.umsonst >= 2) {
			wissen().tipps.remove(name);
			wissen().du.remove(name); // sonst käme er aus den alten Zahlen gleich wieder
			String text = name + ": Der Tipp von dir (" + so(t) + ") hat zweimal nicht geholfen. Ich vergesse ihn wieder.";
			GELERNT.add(text);
			return text;
		}
		return null;
	}

	private static Tipp tipp(String name) {
		return name == null || !Einstellungen.BOT_LERNT.an() || Stufen.durchWaende() > 0 ? null : wissen().tipps.get(name);
	}

	/** Auf dieser Höhe sucht er das Erz: die übliche, oder die von dir gelernte. */
	static int hoehe(String name, int normal) {
		Tipp t = tipp(name);
		if (t == null) {
			return normal;
		}
		if (!name.equals(gesagt) || System.currentTimeMillis() - gesagtUm > 10 * 60_000L) {
			gesagt = name;
			gesagtUm = System.currentTimeMillis();
			HolBot.melden(name + ": Das hast du neulich schneller gemacht als ich. Darum " + so(t) + ".", false);
		}
		return t.art.equals("Höhe") ? begrenzt(t.hoehe, normal) : normal;
	}

	/** Mehr als 1: in Höhlen warst du schneller, weniger: beim Graben. */
	static float hoehlenFaktor(String name) {
		Tipp t = tipp(name);
		return t == null || t.art.equals("Höhe") ? 1 : t.art.equals("Höhle") ? 2.5F : 0.4F;
	}

	static boolean lieberHoehle(String name) {
		return hoehlenFaktor(name) > 1;
	}

	// ------------------------------------------------------------------ Text

	private static String zahl(float f) {
		return String.format(Locale.GERMANY, "%.1f", f);
	}

	private static String dauer(int ticks) {
		int s = ticks / 20;
		return s < 90 ? s + " s" : Math.round(s / 60F) + " min";
	}

	/** Ohne Zahlen, damit "3/8" und "4/8" als dasselbe zählen. */
	private static String kurzText(String s) {
		s = s.replaceAll("[-(]*\\d[\\d/.:,)]*", "").replaceAll("\\s+", " ").replaceAll("[ ,(:]+$", "").strip();
		return s.length() > 45 ? s.substring(0, 45) + "…" : s;
	}

	/** Für "!hol was hast du gelernt". */
	static String liste() {
		StringBuilder s = new StringBuilder();
		if (Einstellungen.BOT_LERNT.an()) {
			wissen().tipps.forEach((n, t) -> s.append(' ').append(n).append(": ").append(so(t)).append(t.geholfen > 0 ? " (hat schon " + t.geholfen + "x geholfen)." : "."));
		}
		return s.isEmpty() ? "" : " Von dir abgeschaut:" + s;
	}

	static void vergessen() {
		wissen = new Wissen();
		GELERNT.clear();
		neu = true;
		speichern();
	}

	private static final Pattern MAL = Pattern.compile("^[\\d:]+(?:–[\\d:]+)?(?: \\((\\d+)x\\))?\\s+(.*)$");

	/** Der oberste Abschnitt im Bericht, höchstens 25 Zeilen, das Wichtigste zuerst. {@code fehler}: die Zeilen aus dem Bericht. */
	static String kurz(List<?> fehler) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.getConnection() != null && mc.getConnection() != verbindung) {
			return ""; // hier hat der Bot noch nichts gemacht, das wäre von der Welt davor
		}
		if (mc.level == null && einsatz != null) {
			beenden(mc); // mitten im Selbststeuern rausgegangen
		}
		return zusammen(fehler);
	}

	static String zusammen(List<?> fehler) {
		Map<String, Integer> mal = new LinkedHashMap<>();
		int alle = 0;
		for (Object o : List.copyOf(fehler)) {
			Matcher m = MAL.matcher(o.toString());
			boolean ja = m.matches();
			int n = ja && m.group(1) != null ? Integer.parseInt(m.group(1)) : 1;
			String t = (ja ? m.group(2) : o.toString()).replaceAll(" \\[.*]$", "").replaceAll("-?\\d+/-?\\d+/-?\\d+", "…").strip();
			mal.merge(t.length() > 110 ? t.substring(0, 110) + "…" : t, n, Integer::sum);
			alle += n;
		}
		StringBuilder s = new StringBuilder();
		if (alle > 0) {
			s.append("\nSchiefgegangen, zusammen ").append(alle).append("x:");
			mal.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(6).forEach(e -> s.append("\n- ").append(e.getKey()).append(e.getValue() > 1 ? " (" + e.getValue() + "x)" : ""));
		}
		// Zeit: vertan, und Schritte, an denen er lange saß und die (auch) schiefgingen
		Map<String, Integer> zeit = new LinkedHashMap<>(VERTAN);
		POSTEN.forEach((n, x) -> {
			if (!n.isEmpty() && mal.keySet().stream().anyMatch(k -> k.startsWith(n + ": ") && !k.endsWith("als ich"))) {
				zeit.put(n + " (ging nicht jedes Mal)", x.botTicks);
			}
		});
		zeit.values().removeIf(t -> t < 20 * 30);
		if (!zeit.isEmpty()) {
			s.append("\nHier ging Zeit verloren:");
			zeit.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(5).forEach(e -> s.append("\n- ").append(dauer(e.getValue())).append(": ").append(e.getKey()));
		}
		List<Map.Entry<String, Posten>> du = new ArrayList<>(POSTEN.entrySet());
		du.removeIf(e -> e.getValue().duMal == 0);
		du.sort((a, b) -> b.getValue().duMal * 1000 + b.getValue().duStueck - a.getValue().duMal * 1000 - a.getValue().duStueck);
		if (!du.isEmpty()) {
			s.append("\nDa bist du eingesprungen:");
			du.stream().limit(5).forEach(e -> s.append("\n- ").append(einsprung(e.getKey(), e.getValue())));
		}
		List<String> gelernt = new ArrayList<>(GELERNT);
		wissen().tipps.forEach((n, t) -> {
			if (GELERNT.stream().noneMatch(g -> g.startsWith(n + ": "))) {
				gelernt.add(n + ": " + so(t) + (t.geholfen > 0 ? " (hat " + t.geholfen + "x geholfen)" : " (noch nicht geprüft)"));
			}
		});
		if (!gelernt.isEmpty()) {
			s.append("\nVon dir gelernt:");
			gelernt.subList(Math.max(0, gelernt.size() - 4), gelernt.size()).forEach(g -> s.append("\n- ").append(g));
		}
		return s.isEmpty() ? "" : "\n\nWAS BESSER WERDEN SOLL (kurz)" + s;
	}

	private static String einsprung(String name, Posten x) {
		StringBuilder s = new StringBuilder(name.isEmpty() ? "Auftrag" : name).append(": ").append(x.duMal).append("x, zusammen ").append(dauer(x.duTicks));
		if (x.duStueck > 0) {
			int w = x.duWo[HOEHLE] >= x.duWo[GANG] && x.duWo[HOEHLE] >= x.duWo[OBEN] ? HOEHLE : x.duWo[GANG] >= x.duWo[OBEN] ? GANG : OBEN;
			s.append(", du ").append(x.duStueck).append(" Stück (").append(zahl(x.duStueck * 1200F / Math.max(1, x.duTicks))).append(" pro min, ").append(WO[w]).append(", Höhe ")
					.append(x.duHoehen / x.duStueck).append(", mit ").append(x.werkzeug).append("), ich ").append(x.botStueck).append(" in ").append(dauer(x.botTicks));
		} else {
			s.append(x.was.isEmpty() ? "" : ". Ich war gerade dabei: " + x.was);
		}
		return s.append(x.fest > 0 ? ". Ich stand " + dauer(x.fest) + " fest" : "").append(x.danach > 0 ? ". Gleich danach war es geschafft" : "").toString();
	}
}
