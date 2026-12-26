package de.znerol.survivalhelfer.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.net.http.HttpTimeoutException;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.znerol.survivalhelfer.HelferState;
import de.znerol.survivalhelfer.SurvivalHelfer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Lokale KI über Ollama (läuft auf deinem eigenen PC, nichts geht ins Internet).
 * Im Chat: "!ki Frage". Die KI kann Hilfen an- und ausschalten und Waypoints setzen,
 * aber nur in der eigenen Welt. Sie schreibt keinen Code und kann nichts anderes tun.
 */
public final class Ki {
	private static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(3)).build();
	private static final int MAX_VERLAUF = 12;
	private static final int MAX_RUNDEN = 5;

	/** Bisheriges Gespräch (ohne System-Text). */
	private static final List<JsonObject> VERLAUF = new ArrayList<>();
	/** Modelle, die keine Werkzeuge können: dann nur Fragen beantworten. */
	private static final Set<String> OHNE_WERKZEUGE = ConcurrentHashMap.newKeySet();
	/** Modelle, die den Schalter "think" nicht kennen. */
	private static final Set<String> OHNE_DENKSCHALTER = ConcurrentHashMap.newKeySet();
	/** Modelle, die trotz "think: false" immer nachdenken (z. B. Thinking-Versionen). */
	private static final Set<String> DENKT_IMMER = ConcurrentHashMap.newKeySet();
	private static volatile long seit;

	private static volatile List<String> modelle = List.of();
	private static volatile String status = "Noch nicht geprüft";
	private static volatile boolean verbunden;
	private static volatile boolean denkt;

	private Ki() {
	}

	public static String status() {
		return status;
	}

	public static boolean verbunden() {
		return verbunden;
	}

	public static boolean denkt() {
		return denkt;
	}

	public static List<String> modelle() {
		return modelle;
	}

	/** Das Modell, das benutzt wird: das eingestellte oder sonst das beste installierte (steht vorne). */
	public static String modell() {
		String m = Einstellungen.kiModell();
		if (!m.isEmpty() && (modelle.isEmpty() || modelle.contains(m))) {
			return m;
		}
		return modelle.isEmpty() ? "" : modelle.get(0);
	}

	public static void naechstesModell() {
		List<String> liste = modelle;
		if (liste.isEmpty()) {
			pruefen();
			return;
		}
		int i = liste.indexOf(modell());
		Einstellungen.kiModell(liste.get((i + 1) % liste.size()));
	}

	public static void verlaufLoeschen() {
		synchronized (VERLAUF) {
			VERLAUF.clear();
		}
	}

	private static URI adresse(String pfad) {
		String basis = Einstellungen.kiAdresse();
		if (!basis.startsWith("http://") && !basis.startsWith("https://")) {
			basis = "http://" + basis;
		}
		if (basis.endsWith("/")) {
			basis = basis.substring(0, basis.length() - 1);
		}
		return URI.create(basis + pfad);
	}

	/** Fragt Ollama, welche Modelle installiert sind. */
	public static CompletableFuture<Void> pruefen() {
		status = "Prüfe …";
		HttpRequest anfrage;
		try {
			anfrage = HttpRequest.newBuilder(adresse("/api/tags")).timeout(Duration.ofSeconds(5)).GET().build();
		} catch (IllegalArgumentException e) {
			status = "Adresse ungültig";
			verbunden = false;
			return CompletableFuture.completedFuture(null);
		}
		return HTTP.sendAsync(anfrage, HttpResponse.BodyHandlers.ofString()).handle((antwort, fehler) -> {
			if (fehler != null || antwort.statusCode() != 200) {
				verbunden = false;
				modelle = List.of();
				status = "Ollama läuft nicht";
				return null;
			}
			List<String> namen = new ArrayList<>();
			Map<String, Double> rang = new java.util.HashMap<>();
			try {
				for (JsonElement e : JsonParser.parseString(antwort.body()).getAsJsonObject().getAsJsonArray("models")) {
					JsonObject o = e.getAsJsonObject();
					String name = o.get("name").getAsString();
					String familie = o.has("details") && o.get("details").isJsonObject() && o.getAsJsonObject("details").has("family")
							&& !o.getAsJsonObject("details").get("family").isJsonNull() ? o.getAsJsonObject("details").get("family").getAsString() : "";
					if (name.contains("embed") || familie.contains("bert")) {
						continue; // solche Modelle können nicht reden
					}
					namen.add(name);
					rang.put(name, rang(name, o.has("size") ? o.get("size").getAsLong() : 0));
				}
			} catch (RuntimeException e) {
				SurvivalHelfer.LOGGER.warn("Ollama-Antwort unverständlich", e);
			}
			// Das beste zuerst, das wird benutzt, solange du keins aussuchst
			namen.sort(java.util.Comparator.<String>comparingDouble(n -> -rang.getOrDefault(n, 0.0)).thenComparing(n -> n));
			modelle = List.copyOf(namen);
			verbunden = true;
			status = namen.isEmpty() ? "Kein Modell installiert" : "Verbunden";
			return null;
		});
	}

	/** Wie gut ein Modell für „!ki“ passt: kann Werkzeuge benutzen, ist groß genug und passt noch auf eine Grafikkarte. */
	private static double rang(String name, long bytes) {
		double gb = bytes / 1.0E9;
		double wert = gb > 14 ? -5 : Math.min(gb, 12) / 2;
		if (name.contains("cloud")) {
			wert -= 50; // läuft im Internet und braucht ein Konto
		}
		if (name.startsWith("qwen3") && !name.contains("vl") && !name.contains("coder")) {
			wert += 8;
		} else if (name.startsWith("qwen") || name.startsWith("llama3") || name.startsWith("mistral") || name.startsWith("gpt-oss")) {
			wert += 4;
		}
		return wert;
	}

	// ---------------------------------------------------------------- Chat

	/** Für ClientSendMessageEvents.ALLOW_CHAT: false = Nachricht nicht senden. */
	public static boolean chat(String nachricht) {
		String klein = nachricht.toLowerCase(Locale.ROOT);
		if (!(klein.equals("!ki") || klein.startsWith("!ki "))) {
			return true;
		}
		String frage = nachricht.substring(3).strip();
		Minecraft mc = Minecraft.getInstance();
		switch (frage.toLowerCase(Locale.ROOT)) {
			case "" -> {
				zeigen(Component.literal("Frag mich was: ").withStyle(ChatFormatting.GRAY)
						.append(Component.literal("!ki wie baue ich eine Farm?").withStyle(ChatFormatting.WHITE))
						.append(Component.literal("   !ki neu = neues Gespräch   !ki modell = Modelle").withStyle(ChatFormatting.DARK_GRAY)));
				return false;
			}
			case "rückgängig", "rueckgaengig", "ruckgangig", "undo", "zurück", "zurueck" -> {
				zeigen(Component.literal(MenueAnpassung.zurueck(mc)).withStyle(ChatFormatting.GRAY));
				return false;
			}
			case "neu" -> {
				verlaufLoeschen();
				zeigen(Component.literal("Neues Gespräch.").withStyle(ChatFormatting.GRAY));
				return false;
			}
			case "modell", "modelle" -> {
				pruefen().thenRun(() -> mc.execute(() -> zeigen(Component.literal(verbunden
						? (modelle.isEmpty() ? "Kein Modell da. Lade eins im SO₄²⁻-Launcher auf der Seite „KI“."
								: "Modelle: " + String.join(", ", modelle) + "  (benutzt: " + modell() + ")")
						: "Ollama läuft nicht (" + Einstellungen.kiAdresse() + ").").withStyle(ChatFormatting.GRAY))));
				return false;
			}
			default -> {
			}
		}
		// Bilder: farbig aus Pixeln, das geht sofort und ohne KI
		boolean bild = Pixel.gewuenscht(frage);
		boolean aendern = !bild && BildKi.aenderbar(frage);
		if ((bild || aendern) && BildKi.bereit() && !frage.toLowerCase(Locale.ROOT).contains("pixelbild")) {
			zeigen(Component.literal(frage).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			BildKi.malen(mc, frage, aendern);
			return false;
		}
		if (bild || mc.player != null) {
			Pixel.Motiv m = bild ? Pixel.fuer(mc, frage) : null;
			if (m == null) {
				m = Person.nochmal(mc, frage); // „mach die Haare rot“ nach dem Bild eines Menschen
			}
			if (m != null) {
				zeigen(Component.literal(frage).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
				zeigen(Component.literal("Hier ist: " + m.name()).withStyle(ChatFormatting.WHITE));
				Pixel.zeigen(mc, m);
				BildKi.hinweis(mc);
				return false;
			}
		}
		// Einfache Formen kommen aus festen Vorlagen, die malen kleine KI-Modelle oft falsch
		Bild.Vorlage vorlage = Bild.vorlageFuer(frage);
		if (vorlage != null) {
			zeigen(Component.literal(frage).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			zeigen(Component.literal("Hier ist " + vorlage.name() + ":").withStyle(ChatFormatting.WHITE));
			Bild.zeigen(mc, vorlage.zeilen());
			return false;
		}
		// „Wie hat der Bot das gerade gefunden?“ weiß der Bot selbst, die KI müsste raten
		String woher = Herkunft.antwort(frage, true);
		if (woher != null) {
			zeigen(Component.literal(frage).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			zeigen(Component.literal(woher).withStyle(ChatFormatting.WHITE));
			return false;
		}
		// Ein klarer Auftrag für den Hol-Bot („der Hol-Bot soll Mending holen und danach Netherit“) braucht keine KI
		String auftrag = Auftraege.ausSatz(mc, frage);
		if (auftrag != null) {
			zeigen(Component.literal(frage).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			zeigen(Component.literal(auftrag).withStyle(ChatFormatting.GREEN));
			return false;
		}
		String geschaltet = schalten(mc, frage);
		if (geschaltet != null) {
			zeigen(Component.literal(frage).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			zeigen(Component.literal(geschaltet).withStyle(ChatFormatting.GREEN));
			return false;
		}
		if (denkt) {
			zeigen(Component.literal("Moment, ich denke noch …").withStyle(ChatFormatting.GRAY));
			return false;
		}
		fragen(mc, frage);
		return false;
	}

	/** Wie die Leute die Hilfen sonst noch nennen → ID ohne Unterstrich. */
	private static final Map<String, String> ANDERE_NAMEN = Map.ofEntries(Map.entry("fullbright", "hell"), Map.entry("gamma", "hell"),
			Map.entry("helligkeit", "hell"), Map.entry("nachtsicht", "hell"), Map.entry("mlg", "automlg"), Map.entry("sprint", "autosprint"),
			Map.entry("sprinten", "autosprint"), Map.entry("flugmodus", "fliegen"), Map.entry("fly", "fliegen"), Map.entry("chestesp", "truhenesp"),
			Map.entry("kistenesp", "truhenesp"), Map.entry("playeresp", "spieleresp"), Map.entry("totem", "autototem"), Map.entry("aura", "killaura"),
			Map.entry("aimbot", "aimassist"), Map.entry("holeesp", "lochesp"), Map.entry("drohne", "freecam"), Map.entry("kuchen", "kuchen"));

	private static final java.util.regex.Pattern AN_AUS = java.util.regex.Pattern.compile(
			"^(?:bitte |kannst du |mach(?:e|st)? |schalte? |stell(?:e)? )*(.+?) (?:bitte )?(an|ein|aus|anmachen|ausmachen|einschalten|ausschalten|anschalten|aktivieren|deaktivieren)(?: bitte)?[.!?]*$");

	/** „mach Fullbright an“ ist eindeutig: gleich schalten, statt die KI zu fragen. null = nicht so ein Satz. */
	private static String schalten(Minecraft mc, String frage) {
		java.util.regex.Matcher m = AN_AUS.matcher(frage.toLowerCase(Locale.ROOT).strip());
		if (!m.matches()) {
			return null;
		}
		String was = m.group(1).replaceFirst("^(?:das|den|die|mal|mir) ", "").replaceAll("[^\\p{L}\\p{N}]", "");
		boolean an = !m.group(2).startsWith("aus") && !m.group(2).startsWith("de");
		was = ANDERE_NAMEN.getOrDefault(was, was);
		for (Hacks.Hack h : Hacks.ALLE) {
			if (was.equals(h.name().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "")) || was.equals(h.id().replace("_", ""))) {
				if (!Erlaubt.hier(mc)) {
					return Erlaubt.warumNicht(mc);
				}
				gesichert = false;
				letzteFrage = frage;
				sichernEinmal();
				SurvivalHelferClient.setzen(mc, h, an, true);
				return h.name() + " ist jetzt " + (an ? "AN" : "AUS") + ".";
			}
		}
		return null;
	}

	private static void zeigen(Component text) {
		Minecraft mc = Minecraft.getInstance();
		if (Boolean.getBoolean("holbot.debug")) {
			SurvivalHelfer.LOGGER.info("CHAT [KI] {}", text.getString());
		}
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[KI] ").withStyle(ChatFormatting.LIGHT_PURPLE).append(text));
		}
	}

	/** Jeden Tick: zeigt über der Hotbar, dass die KI arbeitet. */
	public static void tick(Minecraft mc) {
		if (denkt && mc.player != null && mc.player.tickCount % 10 == 0) {
			long sekunden = (System.currentTimeMillis() - seit) / 1000;
			String punkte = ".".repeat((int) (sekunden % 3) + 1);
			mc.player.sendOverlayMessage(Component.literal("KI denkt" + punkte + " " + sekunden + " s").withStyle(ChatFormatting.LIGHT_PURPLE));
		}
	}

	/** Stellt eine Frage. Die Antwort kommt später im Chat. */
	public static void fragen(Minecraft mc, String frage) {
		denkt = true;
		// Vor der ersten Änderung dieser Frage wird der Stand gemerkt (für Rückgängig)
		gesichert = false;
		letzteFrage = frage;
		getan = false;
		seit = System.currentTimeMillis();
		zeigen(Component.literal(frage).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		Set<Thema> themen = themen(frage);
		String systemText;
		try {
			systemText = systemText(mc, themen, frage);
		} catch (RuntimeException e) {
			// Ohne die Zusatzinfos über das Spiel weitermachen, statt bei „denkt noch“ hängen zu bleiben
			SurvivalHelfer.LOGGER.warn("KI: Spielinfos nicht lesbar", e);
			systemText = "Du bist ein freundlicher Minecraft-Helfer. Antworte kurz und auf Deutsch.";
		}
		String anleitung = systemText;
		String stand = lage(mc).strip();
		JsonObject nutzer = nachricht("user", frage);
		pruefen().thenCompose(v -> verbunden ? CompletableFuture.<Void>completedFuture(null) : ollamaStarten(mc)).thenCompose(v -> {
			String m = modell();
			if (!verbunden) {
				throw new KiFehler((programmDa ? "Ollama startet nicht." : "Ich finde Ollama nicht auf diesem PC.") + " Öffne das Programm Ollama (oder installiere es von ollama.com) und versuch es nochmal.");
			}
			if (m.isEmpty()) {
				throw new KiFehler("Ollama läuft, aber es ist kein Modell da. Lade eins im SO₄²⁻-Launcher auf der Seite „KI“.");
			}
			List<JsonObject> nachrichten = new ArrayList<>();
			nachrichten.add(nachricht("system", anleitung));
			synchronized (VERLAUF) {
				nachrichten.addAll(VERLAUF);
			}
			nachrichten.add(nachricht("user", "(Lage gerade: " + stand + ")\n" + frage));
			return runde(mc, m, nachrichten, 0, themen);
		}).whenComplete((antwort, fehler) -> mc.execute(() -> {
			denkt = false;
			if (System.currentTimeMillis() - seit > 45_000) {
				grafikkartePruefen(mc);
			}
			if (fehler != null) {
				Throwable grund = fehler.getCause() != null ? fehler.getCause() : fehler;
				String text = grund instanceof KiFehler ? grund.getMessage()
						: grund instanceof HttpTimeoutException ? "Die KI hat zu lange gebraucht (über 5 Minuten). Nimm im SO₄²⁻-Launcher auf der Seite „KI“ ein kleineres Modell."
						: grund instanceof java.io.IOException ? "Die Verbindung zu Ollama ist abgebrochen. Versuch es nochmal."
						: "Fehler: " + (grund.getMessage() == null ? grund.getClass().getSimpleName() : grund.getMessage());
				zeigen(Component.literal(text).withStyle(ChatFormatting.RED));
				return;
			}
			synchronized (VERLAUF) {
				VERLAUF.add(nutzer);
				VERLAUF.add(nachricht("assistant", antwort));
				while (VERLAUF.size() > MAX_VERLAUF) {
					VERLAUF.remove(0);
				}
			}
			if (nurGeredet(frage)) {
				zeigen(Component.literal("Ich habe nichts gestartet: Das kann ich nicht, oder ich habe es nicht verstanden. Der Hol-Bot kann Sachen holen und craften, "
						+ "Essen besorgen, jagen, ernten, ein Haus bauen, handeln, Orte und Tiere suchen (z. B. such ein Dorf, geh zum Fluss, such Schafe), schwimmen, "
						+ "schlafen und zu Koordinaten gehen. Alle Befehle: !c").withStyle(ChatFormatting.YELLOW));
				return;
			}
			Bild.Teile bild = Bild.zerlegen(antwort);
			if (bild == null) {
				zeigen(Component.literal(antwort).withStyle(ChatFormatting.WHITE));
				return;
			}
			if (!bild.vorher().isEmpty()) {
				zeigen(Component.literal(bild.vorher()).withStyle(ChatFormatting.WHITE));
			}
			Bild.zeigen(mc, bild.zeilen());
			if (!bild.nachher().isEmpty()) {
				zeigen(Component.literal(bild.nachher()).withStyle(ChatFormatting.WHITE));
			}
		}));
	}

	private static volatile boolean gesichert;
	private static volatile String letzteFrage = "";
	/** Hat die KI bei dieser Frage wirklich etwas gestartet oder geändert? */
	private static volatile boolean getan;

	private static final java.util.regex.Pattern AUFTRAG = java.util.regex.Pattern.compile("^(?:(?:hey|bitte|jetzt|mal|also|kannst du|könntest du|kannst|du sollst|ich will,? dass du"
			+ "|(?:der |mein )?(?:hol[- ]?)?bot,?(?: soll)?)\\s+)*(?:geh|lauf|such|find|hol|besorg|schwimm|tauch|bau|jag|töte|sammel|sammle|ernt|grab|bring|flieg|kletter|komm|spring|reit|angel|fang"
			+ "|zähm|züchte|pflanz|leg|stell|folg|warte|schlaf|craft|farm|handel|kämpf|greif|fahr|öffne|wirf|iss|trink|crafte|starte|renn|mach (?!.*\\bbild))[a-zäöü]*\\b.*");

	/** Ein Auftrag, aber die KI hat nichts gestartet: ehrlich sagen, statt "Ja, mache ich" stehen zu lassen. */
	private static boolean nurGeredet(String frage) {
		return !getan && AUFTRAG.matcher(frage.toLowerCase(Locale.ROOT).strip()).matches();
	}

	/** Merkt den Stand vor der ersten Änderung einer Frage. Eine Frage = ein Schritt Rückgängig. */
	private static void sichernEinmal() {
		if (!gesichert) {
			gesichert = true;
			String was = letzteFrage.length() > 40 ? letzteFrage.substring(0, 40) + " …" : letzteFrage;
			MenueAnpassung.sichern(was);
		}
	}

	private static boolean kartenHinweis;

	/** Hat es lange gedauert: nachsehen, ob Ollama die Grafikkarte benutzt, und einmal Bescheid sagen, wenn nicht. */
	private static void grafikkartePruefen(Minecraft mc) {
		if (kartenHinweis) {
			return;
		}
		HTTP.sendAsync(HttpRequest.newBuilder(adresse("/api/ps")).timeout(Duration.ofSeconds(5)).GET().build(), HttpResponse.BodyHandlers.ofString())
				.thenAccept(a -> {
					for (JsonElement e : JsonParser.parseString(a.body()).getAsJsonObject().getAsJsonArray("models")) {
						JsonObject o = e.getAsJsonObject();
						long ganz = o.get("size").getAsLong(), karte = o.has("size_vram") ? o.get("size_vram").getAsLong() : 0;
						if (karte < ganz * 0.8) {
							kartenHinweis = true;
							mc.execute(() -> zeigen(Component.literal("Das hat lange gedauert, weil Ollama " + (karte == 0 ? "deine Grafikkarte nicht benutzt"
									: "nur zum Teil auf der Grafikkarte läuft") + ". Aktualisiere Ollama und den Grafiktreiber oder nimm ein kleineres Modell.")
									.withStyle(ChatFormatting.GRAY)));
							return;
						}
					}
				}).exceptionally(x -> null);
	}

	private static volatile boolean programmDa;

	/** Läuft Ollama auf diesem PC nicht, ist aber installiert: selbst starten und bis zu 25 Sekunden darauf warten. */
	private static CompletableFuture<Void> ollamaStarten(Minecraft mc) {
		programmDa = false;
		String rechner = adresse("").getHost();
		if (!"127.0.0.1".equals(rechner) && !"localhost".equals(rechner)) {
			return CompletableFuture.completedFuture(null); // läuft auf einem anderen PC
		}
		return CompletableFuture.runAsync(() -> {
			String programm = ollamaProgramm();
			if (programm == null) {
				return;
			}
			programmDa = true;
			mc.execute(() -> zeigen(Component.literal("Ollama läuft noch nicht. Ich starte es, das dauert kurz …").withStyle(ChatFormatting.GRAY)));
			try {
				new ProcessBuilder(programm, "serve").redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
				for (int i = 0; i < 25 && !verbunden; i++) {
					Thread.sleep(1000);
					pruefen().join();
				}
			} catch (java.io.IOException e) {
				SurvivalHelfer.LOGGER.warn("Ollama startet nicht", e);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		});
	}

	/** Wo Ollama normalerweise installiert ist (Windows, Mac, Linux), oder null. */
	private static String ollamaProgramm() {
		boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")
				&& !System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("darwin");
		String name = windows ? "ollama.exe" : "ollama";
		List<String> orte = new ArrayList<>();
		String lokal = System.getenv("LOCALAPPDATA");
		if (windows && lokal != null) {
			orte.add(lokal + "\\Programs\\Ollama");
		}
		if (!windows) {
			orte.addAll(List.of("/opt/homebrew/bin", "/usr/local/bin", "/usr/bin", "/Applications/Ollama.app/Contents/Resources"));
		}
		String pfad = System.getenv("PATH");
		if (pfad != null) {
			orte.addAll(List.of(pfad.split(java.util.regex.Pattern.quote(java.io.File.pathSeparator))));
		}
		for (String o : orte) {
			java.io.File f = new java.io.File(o, name);
			if (f.isFile() && f.canExecute()) {
				return f.getPath();
			}
		}
		return null;
	}

	private static final class KiFehler extends RuntimeException {
		KiFehler(String text) {
			super(text);
		}
	}

	private static JsonObject nachricht(String rolle, String text) {
		JsonObject o = new JsonObject();
		o.addProperty("role", rolle);
		o.addProperty("content", text);
		return o;
	}

	/** Eine Anfrage an Ollama. Will die KI Werkzeuge benutzen, werden sie ausgeführt und es geht weiter. */
	private static CompletableFuture<String> runde(Minecraft mc, String modell, List<JsonObject> nachrichten, int nummer, Set<Thema> themen) {
		boolean mitWerkzeugen = !OHNE_WERKZEUGE.contains(modell);
		JsonObject body = new JsonObject();
		body.addProperty("model", modell);
		body.addProperty("stream", false);
		boolean denkSchalter = !OHNE_DENKSCHALTER.contains(modell);
		if (denkSchalter) {
			// Denkende Modelle (z. B. qwen3) sollen direkt antworten, sonst dauert es sehr lange.
			// Modelle, die trotzdem immer denken: "think: true", damit Ollama das Nachdenken
			// sauber von der Antwort trennt.
			body.addProperty("think", DENKT_IMMER.contains(modell));
		}
		// Genug Platz für Anleitung, Werkzeuge und Gespräch (sonst schneidet Ollama vorne etwas ab)
		JsonObject optionen = new JsonObject();
		optionen.addProperty("num_ctx", 8192);
		body.add("options", optionen);
		// Modell 30 Minuten geladen lassen, dann ist die nächste Antwort schneller
		body.addProperty("keep_alive", "30m");
		JsonArray liste = new JsonArray();
		nachrichten.forEach(liste::add);
		body.add("messages", liste);
		if (mitWerkzeugen) {
			body.add("tools", werkzeuge(themen));
		}
		HttpRequest anfrage = HttpRequest.newBuilder(adresse("/api/chat"))
				.timeout(Duration.ofMinutes(5))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body.toString()))
				.build();
		return HTTP.sendAsync(anfrage, HttpResponse.BodyHandlers.ofString()).thenCompose(antwort -> {
			JsonObject daten;
			try {
				daten = JsonParser.parseString(antwort.body()).getAsJsonObject();
			} catch (RuntimeException e) {
				throw new KiFehler("Ollama hat unverständlich geantwortet (" + antwort.statusCode() + ").");
			}
			if (antwort.statusCode() != 200) {
				String fehler = daten.has("error") ? daten.get("error").getAsString() : String.valueOf(antwort.statusCode());
				if (denkSchalter && fehler.contains("does not support thinking")) {
					OHNE_DENKSCHALTER.add(modell);
					return runde(mc, modell, nachrichten, nummer, themen);
				}
				if (mitWerkzeugen && fehler.contains("does not support tools")) {
					// Dieses Modell kann nur reden: nochmal ohne Werkzeuge
					OHNE_WERKZEUGE.add(modell);
					return runde(mc, modell, nachrichten, nummer, themen);
				}
				throw new KiFehler("Ollama-Fehler: " + fehler);
			}
			JsonObject nachricht = daten.getAsJsonObject("message");
			JsonArray aufrufe = nachricht.has("tool_calls") ? nachricht.getAsJsonArray("tool_calls") : null;
			if (aufrufe == null || aufrufe.isEmpty() || nummer >= MAX_RUNDEN) {
				String text = nachricht.has("content") ? nachricht.get("content").getAsString() : "";
				if (denkSchalter && !DENKT_IMMER.contains(modell) && text.contains("</think>") && !text.contains("<think>")) {
					// Hat trotz "think: false" nachgedacht: ab jetzt anders fragen und einmal Bescheid sagen
					DENKT_IMMER.add(modell);
					mc.execute(() -> zeigen(Component.literal("Hinweis: " + modell.replace(":latest", "")
							+ " denkt immer erst lange nach. Schneller: qwen3:8b oder qwen3:4b-instruct.")
							.withStyle(ChatFormatting.GRAY)));
				}
				return CompletableFuture.completedFuture(aufraeumen(text));
			}
			List<JsonObject> weiter = new ArrayList<>(nachrichten);
			weiter.add(nachricht);
			for (JsonElement e : aufrufe) {
				JsonObject funktion = e.getAsJsonObject().getAsJsonObject("function");
				String name = funktion.get("name").getAsString();
				JsonObject argumente = argumente(funktion.get("arguments"));
				// Craften wartet auf den Server der eigenen Welt, deshalb nicht über den Spiel-Thread
				String ergebnis = switch (name) {
					case "craften" -> craften(mc, argumente);
					case "bibliothekar" -> Bibliothekar.warten(mc, text(argumente, "verzauberung"), stufe(argumente));
					case "holen" -> mc.submit(() -> {
						String r = Auftraege.ausText(mc, text(argumente, "was"));
						boolean los = HolBot.beschaeftigt() || !Auftraege.leer()
								|| text(argumente, "was").toLowerCase(Locale.ROOT).matches(".*(stop|weglauf|flieh|flücht|anhalt|weiter|verteidig|angreif|wehr).*");
						zeigen(Component.literal(r).withStyle(los ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
						getan = true; // was los ist, steht jetzt im Chat
						return los ? r : "NICHT GESTARTET, der Bot tut nichts: " + r + " Sag dem Spieler ehrlich, dass es nicht läuft.";
					}).join();
					default -> mc.submit(() -> ausfuehren(mc, name, argumente)).join();
				};
				getan |= !name.equals("skript_anleitung");
				JsonObject werkzeug = nachricht("tool", ergebnis);
				werkzeug.addProperty("tool_name", name);
				weiter.add(werkzeug);
			}
			return runde(mc, modell, weiter, nummer + 1, themen);
		});
	}

	private static int stufe(JsonObject a) {
		if (a.has("stufe") && a.get("stufe").isJsonPrimitive()) {
			try {
				return (int) Math.round(Double.parseDouble(a.get("stufe").getAsString().strip()));
			} catch (NumberFormatException e) {
				return 0;
			}
		}
		return 0;
	}

	/** „Holzaxt“ → wooden_axe. Kleine Modelle verwechseln Axt, Hacke und Spitzhacke. null = kein deutsches Werkzeug in der Frage. */
	static String werkzeugName(String frage) {
		String[][] stoffe = {{"holz", "wooden"}, {"stein", "stone"}, {"eisen", "iron"}, {"gold", "golden"}, {"kupfer", "copper"},
				{"diamant", "diamond"}, {"netherit", "netherite"}};
		String[][] arten = {{"spitzhacke", "pickaxe"}, {"axt", "axe"}, {"schwert", "sword"}, {"schaufel", "shovel"}, {"hacke", "hoe"}};
		String f = frage.toLowerCase(Locale.ROOT);
		String gefunden = null;
		for (String[] s : stoffe) {
			for (String[] w : arten) {
				if (f.matches("(?s).*\\b" + s[0] + "(?:en|ene)?[- ]?" + w[0] + "\\b.*")) {
					if (gefunden != null) {
						return null; // mehrere auf einmal: der KI glauben
					}
					gefunden = s[1] + "_" + w[1];
				}
			}
		}
		return gefunden;
	}

	private static String craften(Minecraft mc, JsonObject a) {
		String klar = werkzeugName(letzteFrage);
		if (klar != null) {
			a = a.deepCopy();
			a.addProperty("item", klar);
		}
		String item = text(a, "item");
		if (item.isEmpty()) {
			return "Welches Item?";
		}
		int anzahl = 1;
		if (a.has("anzahl") && a.get("anzahl").isJsonPrimitive()) {
			try {
				anzahl = (int) Math.round(Double.parseDouble(a.get("anzahl").getAsString().strip()));
			} catch (NumberFormatException e) {
				anzahl = 1;
			}
		}
		int n = anzahl;
		// Wie ein Mensch: Inventar oder Werkbank, mit Klicks. Fehlt Holz oder Stein, holt der Hol-Bot es selbst.
		return mc.submit(() -> {
			String r = HolBot.craftenStarten(mc, item, n);
			zeigen(Component.literal(r).withStyle(ChatFormatting.GREEN));
			return r;
		}).join();
	}

	private static JsonObject argumente(JsonElement roh) {
		if (roh == null || roh.isJsonNull()) {
			return new JsonObject();
		}
		if (roh.isJsonObject()) {
			return roh.getAsJsonObject();
		}
		try {
			return JsonParser.parseString(roh.getAsString()).getAsJsonObject();
		} catch (RuntimeException e) {
			return new JsonObject();
		}
	}

	/** Denk-Text mancher Modelle (<think>…</think>) entfernen und kürzen. */
	static String aufraeumen(String text) {
		String t = text.replaceAll("(?s)<think>.*?</think>", "");
		// Manche Modelle schreiben nur das Ende-Zeichen: alles davor ist Nachdenken
		int ende = t.lastIndexOf("</think>");
		if (ende >= 0) {
			t = t.substring(ende + "</think>".length());
		}
		// Abgebrochenes Nachdenken ohne Ende weglassen
		int anfang = t.indexOf("<think>");
		if (anfang >= 0) {
			t = t.substring(0, anfang);
		}
		t = t.strip();
		if (t.isEmpty()) {
			t = "(Die KI hat nur nachgedacht und nichts geantwortet. Nochmal fragen oder anderes Modell nehmen.)";
		}
		int max = t.contains("```") ? 1500 : 700; // Bilder brauchen mehr Platz
		return t.length() > max ? t.substring(0, max) + " …" : t;
	}

	// ---------------------------------------------------------------- Was die KI weiß und kann

	/**
	 * Worum es in einer Frage geht. Die KI bekommt nur die Anleitung und die Werkzeuge zu diesen Themen: Alles zusammen
	 * waren fast 8000 Tokens bei jeder Frage, damit brauchte ein PC ohne passende Grafikkarte über drei Minuten.
	 */
	private enum Thema {
		BILD("\\b(?:mal|male|malen|zeichn\\w*|bild\\w*)\\b"),
		XRAY("x-?ray|\\berze?\\b"),
		MOBS("\\bmob\\w*|esp\\b|radar|warnung"),
		WERTE("einstell|\\bstell|\\bsetz|\\bzeit\\b|\\bnacht\\b|\\btag\\b|sichtfeld|\\bfov\\b|fadenkreuz|abstand|höhe|größe|größer|kleiner|höher|\\bwert\\b|\\bauf \\d"),
		BOT("\\b(?:such|find|geh|lauf|schwimm|schlaf|reise)|\\bdorf|\\btöte|\\bhol|\\bbot\\b|craft|\\bbau|besorg|sammel|sammle|\\bbuch|bibliothekar|mending|\\bjag|\\bfarm|ernte|verstau|\\bkiste|netherit|durchspiel|werkzeug|hacke\\b|axt\\b|schwert|schaufel|rüstung|\\bhelm|fackel|\\b(?:mach|gib|bring|brauch)\\w* (?:mir|uns|ich)\\b"),
		SKRIPT("skript|script|\\blua\\b|programmier|automatisch|\\bimmer wenn\\b"),
		MENUE("menü|menue|\\bkarten?\\b|\\bkachel|\\bbereich|rückgängig|\\bfarbe");

		private final java.util.regex.Pattern worte;

		Thema(String worte) {
			this.worte = java.util.regex.Pattern.compile(worte);
		}
	}

	private static Set<Thema> letzteThemen = java.util.EnumSet.noneOf(Thema.class);

	private static Set<Thema> themen(String frage) {
		String f = frage.toLowerCase(Locale.ROOT);
		Set<Thema> t = java.util.EnumSet.noneOf(Thema.class);
		for (Thema x : Thema.values()) {
			if (x.worte.matcher(f).find()) {
				t.add(x);
			}
		}
		if (t.isEmpty() && !VERLAUF.isEmpty() && f.length() < 40) {
			t.addAll(letzteThemen); // kurze Nachfrage („und jetzt Gold“): es geht noch um dasselbe
		}
		letzteThemen = t;
		return t;
	}

	/** Wie es dem Spieler gerade geht. Steht hinten bei der Frage: so kann Ollama die lange Anleitung davor wiederverwenden. */
	private static String lage(Minecraft mc) {
		StringBuilder s = new StringBuilder();
		LocalPlayer p = mc.player;
		if (p != null && mc.level != null) {
			BlockPos pos = p.blockPosition();
			ItemStack hand = p.getMainHandItem();
			s.append("Spieler: ").append(p.getName().getString())
					.append(", Position ").append(pos.getX()).append(' ').append(pos.getY()).append(' ').append(pos.getZ())
					.append(", Dimension ").append(mc.level.dimension().identifier())
					.append(", Leben ").append((int) p.getHealth()).append("/20")
					.append(", Hunger ").append(p.getFoodData().getFoodLevel()).append("/20")
					.append(", draußen ist es ").append(mc.level.isDarkOutside() ? "dunkel (Nacht)" : "hell (Tag)")
					.append(", in der Hand: ").append(hand.isEmpty() ? "nichts" : hand.getHoverName().getString())
					.append(".\n");
		}
		return s.toString();
	}

	private static String systemText(Minecraft mc, Set<Thema> themen, String frage) {
		StringBuilder s = new StringBuilder();
		s.append("Du bist ein Helfer in Minecraft Java 26.2 (Survival, eigene Welt). Antworte auf Deutsch, kurz und einfach ")
				.append("(höchstens 4 Sätze, kein Markdown, keine Listen mit Sternchen), weil die Antwort im Spiel-Chat steht. ")
				.append("Wenn du etwas nicht sicher weißt, sag das. Erfinde keine Rezepte oder Zahlen.\n");
		if (themen.contains(Thema.BILD)) {
			s.append("Will der Spieler ein Bild, benutze sofort das Werkzeug bild_malen. Es kann jedes Minecraft-Item, jeden Mob und ")
					.append("baum, auto, haus, herz, sonne, mond, stern, smiley, regenbogen, rakete, schiff, blume, berg, flugzeug, mann, frau. Gibt es ")
					.append("das Gewünschte dort nicht, nimm das Ähnlichste (z. B. Löwe: ocelot, Hai: dolphin, Traktor: auto) und sag in ")
					.append("einem kurzen Satz ehrlich, dass es nur das Ähnlichste ist. Menschen beschreibst du auf Deutsch, z. B. „frau mit blonden haaren und blauem kleid“. Mal nie selbst mit Zeichen.\n");
		}
		boolean eigeneWelt = Erlaubt.hier(mc);
		if (eigeneWelt) {
			s.append("Du kannst diese Hilfen mit dem Werkzeug hilfe_schalten an- oder ausschalten (nur wenn der Spieler das will):\n");
			String f = frage.toLowerCase(Locale.ROOT);
			for (Hacks.Hack h : Hacks.ALLE) {
				s.append(h.id()).append(" = ").append(h.id().equals("hell") ? "Hell (Fullbright, Gamma)" : h.name()).append(h.an().getAsBoolean() ? " (AN)" : "");
				String name = h.name().toLowerCase(Locale.ROOT);
				if (f.contains(name) || f.replace(" ", "").replace("-", "").contains(name.replace(" ", "").replace("-", ""))) {
					s.append(": ").append(h.text()); // nur zu dem, was gefragt ist
				}
				s.append('\n');
			}
			s.append("Mit waypoint_setzen speicherst du die aktuelle Position unter einem Namen.\n");
			if (themen.contains(Thema.XRAY)) {
				s.append("Mit xray_bloecke legst du fest, welche Blöcke X-Ray zeigt (gerade: ").append(Xray.beschreibung())
						.append("). Modus nur = nur diese Blöcke, alle_ausser = alle Erze außer diesen, dazu/weg = zur ")
						.append("aktuellen Auswahl hinzufügen/entfernen, standard = wieder alle Erze. Blöcke als Minecraft-Namen, ")
						.append("z. B. diamond, iron, gold, ancient_debris, chest. X-Ray geht dabei von selbst an.\n");
			}
			if (themen.contains(Thema.MOBS)) {
				s.append("Mit mob_auswahl legst du fest, welche Mobs Mob-ESP, Mob-Radar und Mob-Warnung zeigen (gerade ")
						.append(Einstellungen.mobAuswahl().size()).append(" Arten). Modus nur, dazu, weg, monster (alle Monster) ")
						.append("oder alle. Mobs als Minecraft-Namen, z. B. creeper, zombie, cow.\n");
			}
			if (themen.contains(Thema.WERTE)) {
				s.append("Mit einstellung_setzen änderst du: zeit (normal, tag, nacht; gerade ")
						.append(Einstellungen.ZEIT_NAMEN[Einstellungen.zeit()]).append("), sichtfeld (0 = normal oder 90 bis 150; gerade ")
						.append(Einstellungen.fovName()).append("), fadenkreuz (").append(String.join(", ", Einstellungen.FADENKREUZ_NAMEN))
						.append("; gerade ").append(Einstellungen.FADENKREUZ_NAMEN[Einstellungen.fadenkreuz()])
						.append("), fadenkreuz_farbe (").append(String.join(", ", Einstellungen.FARB_NAMEN)).append("; gerade ")
						.append(Einstellungen.farbName()).append("), warn_abstand (Meter, gerade ").append(Einstellungen.warnAbstand())
						.append("), flug_hoehe (höchste Flughöhe über dem Boden in Blöcken, 0 = unbegrenzt; gerade ")
						.append(Einstellungen.flugHoeheName()).append(")");
				for (Map.Entry<String, KiZahl> e : ZAHLEN.entrySet()) {
					Einstellungen.Zahl z = e.getValue().zahl();
					s.append(", ").append(e.getKey()).append(" (").append(e.getValue().text()).append(", ")
							.append(z.min()).append(" bis ").append(z.max()).append("; gerade ").append(z.wert()).append(')');
				}
				s.append(".\n");
			}
			if (themen.contains(Thema.BOT)) {
				s.append("Mit craften craftet der Hol-Bot ein Item wie ein Mensch (Inventar öffnen oder Werkbank hinstellen), ")
						.append("z. B. item wooden_pickaxe, anzahl 1. Item als englischer Minecraft-Name. Fehlt Holz oder Stein, holt er es selbst.\n");
				s.append("Mit bibliothekar startest du den Auto-Bibliothekar: Er stellt das Lesepult vor dem Spieler immer wieder neu hin, ")
						.append("bis der Bibliothekar das gewünschte Verzauberungsbuch anbietet. verzauberung als englischer Name ")
						.append("(mending, efficiency, unbreaking, fortune, silk_touch, sharpness, protection …) oder stop zum Beenden; ")
						.append("stufe = Mindeststufe, 0 = höchste. Gerade ")
						.append(de.znerol.survivalhelfer.AutoBibliothekar.laeuft() ? "läuft er." : "läuft er nicht.").append('\n');
				s.append("Mit holen startest du den Hol-Bot (\"hol mir eine Spitzhacke\", \"hol mir einen Stack Dirt\"): ")
						.append("was = pickaxe, steinpickaxe, holz 10, dirt 64 (Blockname und Anzahl) oder stop. Er läuft selbst hin, ")
						.append("baut ab und craftet. Außerdem: was = farm (reifes Getreide ernten und neu pflanzen), jagen 3 (Tiere fürs ")
						.append("Essen jagen, Babys und Tiere mit Namen nie), verstauen (Sachen in die nächste Kiste) oder z. B. holz 64 verstauen. ")
						.append("Bei Monstern: was = weglaufen, anhalten (er bleibt stehen, der Spieler kämpft), weiter ")
						.append("oder verteidigen (er wehrt sich gegen Monster, nie gegen Spieler, vor Creepern läuft er weg). ")
						.append("Gerade bei Monstern: ").append(HolBot.MONSTER_MODI[Einstellungen.BOT_MONSTER.wert()]).append(". Gerade ").append(HolBot.aktiv() ? "läuft er." : "läuft er nicht.").append('\n');
				s.append("Weitere was-Werte für holen: starter (Holzwerkzeug und Essen), steinpickaxe, diamanten, eisen, stein 10, eisenspitzhacke, eisenrüstung, diamantschwert (jedes Teil aus Eisen oder Diamant), schild, schmelzen, such dorf (auch fluss, meer, wald, wüste, berge, schafe, kühe …), schwimmen, schlafen, geh westen 300, haus, handeln.\n")
						.append("WICHTIG beim Hol-Bot: Will der Spieler etwas holen, craften oder abbauen, rufe SOFORT holen oder craften ")
						.append("auf. Sag NIE, dass du etwas machst oder der Bot etwas macht, ohne vorher das Werkzeug zu benutzen. Frag nicht nach, ob er sicher ist, und frag nicht nach Details. Fehlt eine Zahl, nimm eine sinnvolle.\n")
						.append("Minecraft-Grundwissen (so spielt der Bot): Werkzeug braucht eine Werkbank. Holz → Bretter → Stöcke. ")
						.append("Stein braucht eine Holzspitzhacke, Eisen eine Steinspitzhacke, Diamant eine Eisenspitzhacke. ")
						.append("Nie senkrecht nach unten graben, immer als Treppe. Lava und Löcher mit Blöcken zubauen. ")
						.append("Eisen gibt es gut auf Höhe 16, Diamanten auf Höhe -58: dort Strip-Mining (gerade Gänge, 2 hoch, 1 breit). ")
						.append("Kein X-Ray: der Bot nimmt nur, was er sieht. Nicht in Höhlen gehen.\n");
			}
			if (themen.contains(Thema.SKRIPT)) {
				s.append("Du kannst Lua-Skripte schreiben (kleine Erweiterungen, die sofort laufen): erst skript_anleitung aufrufen, ")
						.append("dann skript_schreiben mit fertigem Lua-Code, der nur die Befehle aus der Anleitung benutzt. ")
						.append("Meldet skript_schreiben einen Fehler, verbessere den Code und schreib es nochmal. ")
						.append("Mit skript_loeschen löschst du ein Skript, das du geschrieben hast. Skripte gerade: ")
						.append(Skripte.uebersicht()).append(".\n");
			}
			if (themen.contains(Thema.MENUE)) {
				s.append("Das Menü (rechte Umschalttaste) kannst du umbauen. Bereiche mit Karten: ")
						.append(MenueAnpassung.uebersicht()).append('\n')
						.append("menue_karte: verstecken, zeigen, umbenennen, verschieben (wert = Bereich), symbol (wert = Item), ")
						.append("nach_vorne, nach_hinten, loeschen (nur eigene Karten), favorit. ")
						.append("menue_karte_neu: Karte, die einen Befehl ausführt: !craft <item> [anzahl], !bib <verzauberung>, ")
						.append("ein Skript-Befehl (!name) oder ein Minecraft-Befehl (/…). Endet der Befehl mit Leerzeichen, ")
						.append("öffnet der Klick den Chat zum Ergänzen (z. B. \"!craft \"). Soll eine Karte etwas Neues können, ")
						.append("schreib erst ein Skript mit Chat-Befehl und leg dann eine Karte mit diesem Befehl an. ")
						.append("\"Statt X soll Y da sein\" = X verstecken und Y als neue Karte in denselben Bereich. ")
						.append("menue_bereich, menue_farbe, menue_zuruecksetzen. rueckgaengig nimmt die letzte Änderung zurück. ")
						.append("Wie eine eingebaute Hilfe innen funktioniert, kannst du nicht ändern.\n");
			}
			s.append("Sag nur, dass etwas gemacht ist, wenn du dafür in dieser Antwort ein Werkzeug aufgerufen hast. Will der ")
					.append("Spieler, dass etwas passiert, ruf zuerst das Werkzeug auf und antworte danach.\n");
			s.append("Benutze Werkzeuge nur, wenn der Spieler es will. Kann kein Werkzeug das Gewünschte, sag ehrlich, ")
					.append("dass du das nicht kannst. Biete nicht von selbst Waypoints oder andere Aktionen an.\n");
		} else {
			s.append("Der Spieler ist nicht in seiner eigenen Welt: Hilfen können hier nicht geschaltet werden.\n");
		}
		return s.toString();
	}

	private static JsonArray werkzeuge(Set<Thema> themen) {
		JsonArray ids = new JsonArray();
		for (Hacks.Hack h : Hacks.ALLE) {
			ids.add(h.id());
		}
		JsonArray liste = new JsonArray();
		liste.add(werkzeug("hilfe_schalten", "Schaltet eine Hilfe des Saskia Clients an oder aus.",
				eigenschaft("id", "string", "Die ID der Hilfe", ids), eigenschaft("an", "boolean", "true = an, false = aus", null)));
		if (themen.contains(Thema.BILD)) {
			liste.add(werkzeug("bild_malen", "Zeigt dem Spieler ein farbiges Pixelbild im Chat.",
					eigenschaft("was", "string", "Englischer Minecraft-Name (z. B. fox, diamond_sword, cake) oder baum, auto, haus, rakete …", null)));
		}
		liste.add(werkzeug("waypoint_setzen", "Speichert die aktuelle Position des Spielers als Waypoint.",
				eigenschaft("name", "string", "Name des Waypoints, z. B. Haus oder Mine", null)));
		if (themen.contains(Thema.XRAY)) {
			liste.add(werkzeug("xray_bloecke", "Legt fest, welche Blöcke X-Ray zeigt, und schaltet X-Ray an.",
					eigenschaft("modus", "string", "nur, alle_ausser, dazu, weg oder standard",
							auswahl("nur", "alle_ausser", "dazu", "weg", "standard")),
					textListe("bloecke", "Blöcke, z. B. [\"diamond\"] oder [\"iron\", \"gold\"]. Bei standard leer.")));
		}
		if (themen.contains(Thema.MOBS)) {
			liste.add(werkzeug("mob_auswahl", "Legt fest, welche Mobs Mob-ESP, Mob-Radar und Mob-Warnung zeigen.",
					eigenschaft("modus", "string", "nur, dazu, weg, monster oder alle",
							auswahl("nur", "dazu", "weg", "monster", "alle")),
					textListe("mobs", "Mobs, z. B. [\"creeper\", \"zombie\"]. Bei monster und alle leer.")));
		}
		if (themen.contains(Thema.BOT)) {
			liste.add(werkzeug("craften", "Der Hol-Bot craftet ein Item wie ein Mensch (Inventar oder Werkbank) und holt fehlendes Holz/Stein selbst.",
					eigenschaft("item", "string", "Englischer Minecraft-Name, z. B. iron_block, white_bed, torch", null),
					eigenschaft("anzahl", "integer", "Wie viele Items, z. B. 1 oder 16", null)));
		}
		if (themen.contains(Thema.BOT)) {
			liste.add(werkzeug("bibliothekar", "Startet oder stoppt den Auto-Bibliothekar (sucht ein Verzauberungsbuch beim Dorfbewohner).",
					eigenschaft("verzauberung", "string", "Englischer Name, z. B. mending oder efficiency; stop zum Beenden", null),
					eigenschaft("stufe", "integer", "Mindeststufe, 0 = höchste Stufe", null)));
		}
		liste.add(werkzeug("holen", "Startet den Hol-Bot: Er läuft los, baut ab, sammelt auf und craftet (z. B. eine Spitzhacke). "
				+ "Kann auch ernten (farm), Tiere fürs Essen jagen (jagen 3) und Sachen in eine Kiste bringen (verstauen). "
				+ "Monster töten (monster 5: Zombies, Skelette, Spinnen; Creepern weicht er aus). Nie gegen Spieler.",
				eigenschaft("was", "string", "z. B. pickaxe, steinpickaxe, starter, diamanten, eisen, holz 10, dirt 64, farm, jagen 3, monster 5, verstauen, holz 64 verstauen, stop, weglaufen, anhalten, weiter oder verteidigen. Orte und Tiere suchen und hingehen: such dorf, such fluss, such wald, such wüste, such schafe. schwimmen, schwimmen fluss, schlafen, geh westen 300, geh 100 -200, haus, handeln. Auch: netherit 1, buch mending (Buch beim Bibliothekar im Dorf), durchspielen. Mehrere nacheinander mit Strichpunkt: buch mending; netherit 1", null)));
		if (themen.contains(Thema.SKRIPT)) {
			liste.add(werkzeug("skript_anleitung", "Gibt die Anleitung für Lua-Skripte zurück (welche Befehle und Ereignisse es gibt)."));
		}
		if (themen.contains(Thema.SKRIPT)) {
			liste.add(werkzeug("skript_schreiben", "Speichert ein Lua-Skript und startet es. Gibt zurück, ob es läuft oder welcher Fehler drin ist.",
					eigenschaft("name", "string", "Kurzer Dateiname ohne .lua, z. B. eisen_blöcke", null),
					eigenschaft("beschreibung", "string", "Ein Satz, was das Skript macht (steht im Menü)", null),
					eigenschaft("code", "string", "Der komplette Lua-Code", null)));
		}
		if (themen.contains(Thema.SKRIPT)) {
			liste.add(werkzeug("skript_loeschen", "Löscht ein Skript, das die KI geschrieben hat.",
					eigenschaft("name", "string", "Name des Skripts ohne .lua", null)));
		}
		if (themen.contains(Thema.WERTE)) {
			liste.add(werkzeug("einstellung_setzen", "Ändert eine Einstellung des Saskia Clients.",
					eigenschaft("name", "string", "Welche Einstellung",
							auswahl(einstellungsNamen())),
					eigenschaft("wert", "string", "Neuer Wert, z. B. nacht, 110, Punkt, Rot, 8 oder 2", null)));
		}
		if (themen.contains(Thema.MENUE)) {
			liste.add(werkzeug("menue_karte", "Ändert eine Karte im Menü des Saskia Clients.",
					eigenschaft("karte", "string", "Name der Karte, z. B. X-Ray oder Flächen-Abbau", null),
					eigenschaft("aktion", "string", "Was passieren soll",
							auswahl("verstecken", "zeigen", "umbenennen", "verschieben", "symbol", "nach_vorne", "nach_hinten",
									"loeschen", "favorit", "zuruecksetzen")),
					eigenschaft("wert", "string", "Neuer Name, Bereich oder Item-Name (englisch); sonst leer", null)));
		}
		if (themen.contains(Thema.MENUE)) {
			liste.add(werkzeug("menue_karte_neu", "Legt eine neue Karte im Menü an, die beim Klick einen Befehl ausführt.",
					eigenschaft("name", "string", "Name der Karte, z. B. Auto-Craften", null),
					eigenschaft("bereich", "string", "In welchem Bereich, z. B. Überleben", null),
					eigenschaft("befehl", "string", "z. B. \"!craft torch 16\", \"!craft \" (zum Ergänzen) oder \"/time set day\"", null),
					eigenschaft("symbol", "string", "Englischer Item-Name fürs Bild, z. B. crafting_table", null),
					eigenschaft("beschreibung", "string", "Ein Satz, was die Karte macht", null)));
		}
		if (themen.contains(Thema.MENUE)) {
			liste.add(werkzeug("menue_bereich", "Ändert einen Bereich (links im Menü) oder legt einen neuen an.",
					eigenschaft("bereich", "string", "Name des Bereichs (bei neu: der neue Name)", null),
					eigenschaft("aktion", "string", "Was passieren soll",
							auswahl("neu", "umbenennen", "symbol", "verstecken", "zeigen", "loeschen")),
					eigenschaft("wert", "string", "Neuer Name oder Item-Name; sonst leer", null)));
		}
		if (themen.contains(Thema.MENUE)) {
			liste.add(werkzeug("menue_farbe", "Ändert die Farbe vom Menü.",
					eigenschaft("teil", "string", "akzent (Knöpfe, Auswahl) oder hintergrund", auswahl("akzent", "hintergrund")),
					eigenschaft("farbe", "string", "z. B. lila, rot, grün, #FF8800 oder standard", null)));
		}
		if (themen.contains(Thema.MENUE)) {
			liste.add(werkzeug("menue_zuruecksetzen", "Setzt das ganze Menü auf den Anfang zurück."));
		}
		if (themen.contains(Thema.MENUE)) {
			liste.add(werkzeug("rueckgaengig", "Macht die letzte Änderung rückgängig (die von der vorigen Frage)."));
		}
		return liste;
	}

	private static JsonArray auswahl(String... werte) {
		JsonArray a = new JsonArray();
		for (String w : werte) {
			a.add(w);
		}
		return a;
	}

	private static JsonObject textListe(String name, String text) {
		JsonObject o = eigenschaft(name, "array", text, null);
		JsonObject items = new JsonObject();
		items.addProperty("type", "string");
		o.add("items", items);
		return o;
	}

	/** Liste aus den Argumenten lesen: als echte Liste oder als Text mit Kommas. */
	private static List<String> liste(JsonObject a, String name) {
		List<String> l = new ArrayList<>();
		if (!a.has(name) || a.get(name).isJsonNull()) {
			return l;
		}
		JsonElement e = a.get(name);
		if (e.isJsonArray()) {
			for (JsonElement x : e.getAsJsonArray()) {
				if (x.isJsonPrimitive()) {
					l.add(x.getAsString());
				}
			}
		} else if (e.isJsonPrimitive()) {
			for (String teil : e.getAsString().split("[,;]")) {
				if (!teil.isBlank()) {
					l.add(teil.strip());
				}
			}
		}
		return l;
	}

	private static String text(JsonObject a, String name) {
		return a.has(name) && a.get(name).isJsonPrimitive() ? a.get(name).getAsString().strip() : "";
	}

	private static JsonObject eigenschaft(String name, String typ, String text, JsonArray auswahl) {
		JsonObject o = new JsonObject();
		o.addProperty("name", name);
		o.addProperty("type", typ);
		o.addProperty("description", text);
		if (auswahl != null) {
			o.add("enum", auswahl);
		}
		return o;
	}

	private static JsonObject werkzeug(String name, String text, JsonObject... eigenschaften) {
		JsonObject props = new JsonObject();
		JsonArray pflicht = new JsonArray();
		for (JsonObject e : eigenschaften) {
			String n = e.remove("name").getAsString();
			props.add(n, e);
			pflicht.add(n);
		}
		JsonObject parameter = new JsonObject();
		parameter.addProperty("type", "object");
		parameter.add("properties", props);
		parameter.add("required", pflicht);
		JsonObject funktion = new JsonObject();
		funktion.addProperty("name", name);
		funktion.addProperty("description", text);
		funktion.add("parameters", parameter);
		JsonObject w = new JsonObject();
		w.addProperty("type", "function");
		w.add("function", funktion);
		return w;
	}

	/** Läuft im Spiel-Thread. Gibt zurück, was passiert ist (für die KI). */
	private static String ausfuehren(Minecraft mc, String name, JsonObject a) {
		if (!Erlaubt.hier(mc) && !name.equals("bild_malen")) { // ein Bild im eigenen Chat ist überall in Ordnung
			return Erlaubt.warumNicht(mc);
		}
		if (!name.equals("skript_anleitung") && !name.equals("rueckgaengig")) {
			sichernEinmal();
		}
		switch (name) {
			case "menue_karte" -> {
				return gemeldet(MenueAnpassung.karteAendern(text(a, "karte"), text(a, "aktion").toLowerCase(Locale.ROOT),
						text(a, "wert")));
			}
			case "menue_karte_neu" -> {
				return gemeldet(MenueAnpassung.karteNeu(text(a, "name"), text(a, "bereich"),
						a.has("befehl") && a.get("befehl").isJsonPrimitive() ? a.get("befehl").getAsString() : "",
						text(a, "symbol"), text(a, "beschreibung")));
			}
			case "menue_bereich" -> {
				return gemeldet(MenueAnpassung.bereichAendern(text(a, "bereich"), text(a, "aktion").toLowerCase(Locale.ROOT),
						text(a, "wert")));
			}
			case "menue_farbe" -> {
				return gemeldet(MenueAnpassung.farbe(text(a, "teil").toLowerCase(Locale.ROOT), text(a, "farbe")));
			}
			case "menue_zuruecksetzen" -> {
				return gemeldet(MenueAnpassung.zuruecksetzen());
			}
			case "rueckgaengig" -> {
				return gemeldet(MenueAnpassung.zurueck(mc));
			}
			case "hilfe_schalten" -> {
				String id = a.has("id") ? a.get("id").getAsString() : "";
				boolean an = !a.has("an") || a.get("an").getAsBoolean();
				for (Hacks.Hack h : Hacks.ALLE) {
					if (h.id().equals(id)) {
						SurvivalHelferClient.setzen(mc, h, an, true);
						return h.name() + " ist jetzt " + (an ? "AN" : "AUS") + ".";
					}
				}
				return "Unbekannte Hilfe: " + id;
			}
			case "bild_malen" -> {
				if (BildKi.bereit()) {
					BildKi.malen(mc, text(a, "was"), false);
					return "Die Bilder-KI malt es jetzt, das Bild kommt gleich von selbst.";
				}
				Pixel.Motiv m = Pixel.genau(mc, text(a, "was"));
				if (m == null) {
					return "Das Bild gibt es nicht. Nimm einen anderen, ähnlichen englischen Minecraft-Namen.";
				}
				Pixel.zeigen(mc, m);
				return "Gezeigt wurde: " + m.name() + ".";
			}
			case "waypoint_setzen" -> {
				String wpName = a.has("name") ? a.get("name").getAsString().strip() : "";
				if (wpName.isEmpty() || wpName.length() > 32) {
					wpName = "Punkt " + (Waypoints.alle().size() + 1);
				}
				BlockPos pos = mc.player.blockPosition();
				Waypoints.hinzufuegen(wpName, pos.getX(), pos.getY(), pos.getZ(), mc.level.dimension().identifier().toString());
				zeigen(Component.literal("Waypoint „" + wpName + "“ gespeichert.").withStyle(ChatFormatting.GREEN));
				return "Waypoint " + wpName + " gespeichert bei " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + ".";
			}
			case "skript_anleitung" -> {
				return Skripte.anleitung();
			}
			case "skript_schreiben" -> {
				return Skripte.vonKiSpeichern(text(a, "name"), text(a, "beschreibung"),
						a.has("code") && a.get("code").isJsonPrimitive() ? a.get("code").getAsString() : "");
			}
			case "skript_loeschen" -> {
				return Skripte.vonKiLoeschen(text(a, "name"));
			}
			case "xray_bloecke" -> {
				return xrayBloecke(mc, text(a, "modus").toLowerCase(Locale.ROOT), liste(a, "bloecke"));
			}
			case "mob_auswahl" -> {
				return mobAuswahl(text(a, "modus").toLowerCase(Locale.ROOT), liste(a, "mobs"));
			}
			case "einstellung_setzen" -> {
				String ergebnis = einstellungSetzen(text(a, "name").toLowerCase(Locale.ROOT), text(a, "wert"));
				zeigen(Component.literal(ergebnis).withStyle(ChatFormatting.GREEN));
				return ergebnis;
			}
			default -> {
				return "Dieses Werkzeug gibt es nicht.";
			}
		}
	}

	/** Ergebnis auch im Chat zeigen und an die KI zurückgeben. */
	private static String gemeldet(String ergebnis) {
		// Lange Listen (für die KI) nicht in den Chat schreiben
		String kurz = ergebnis.split(" (Karten|Bereiche|Möglich): ")[0];
		boolean fehler = kurz.contains("nicht gefunden") || kurz.contains("fehlt") || kurz.contains("kann man nicht")
				|| kurz.contains("kenne ich nicht") || kurz.startsWith("Unbekannt") || kurz.startsWith("Es gibt");
		zeigen(Component.literal(kurz).withStyle(fehler ? ChatFormatting.RED : ChatFormatting.GREEN));
		return ergebnis;
	}

	private static String xrayBloecke(Minecraft mc, String modus, List<String> woerter) {
		Set<String> neu;
		Xray.Treffer t = Xray.aufloesen(woerter);
		List<String> jetzt = Einstellungen.xrayBloecke();
		Set<String> basis = jetzt != null ? new HashSet<>(jetzt) : Xray.standardBloecke();
		switch (modus) {
			case "standard" -> neu = null;
			case "nur" -> neu = new HashSet<>(t.bloecke());
			case "alle_ausser" -> {
				neu = Xray.standardBloecke();
				neu.removeAll(t.bloecke());
			}
			case "dazu" -> {
				neu = basis;
				neu.addAll(t.bloecke());
			}
			case "weg" -> {
				neu = basis;
				neu.removeAll(t.bloecke());
			}
			default -> {
				return "Unbekannter Modus: " + modus;
			}
		}
		if (neu != null && !modus.equals("weg") && !modus.equals("alle_ausser") && t.bloecke().isEmpty()) {
			return "Keinen passenden Block gefunden für: " + String.join(", ", woerter) + ". Nichts geändert.";
		}
		Xray.auswahlSetzen(mc, neu);
		if (!HelferState.xray) {
			for (Hacks.Hack h : Hacks.ALLE) {
				if (h.id().equals("xray")) {
					SurvivalHelferClient.setzen(mc, h, true, true);
				}
			}
		}
		String ergebnis = "X-Ray zeigt jetzt: " + Xray.beschreibung() + ".";
		if (!t.unbekannt().isEmpty()) {
			ergebnis += " Nicht gefunden: " + String.join(", ", t.unbekannt()) + ".";
		}
		zeigen(Component.literal(ergebnis).withStyle(ChatFormatting.GREEN));
		return ergebnis;
	}

	private static String mobAuswahl(String modus, List<String> woerter) {
		Set<String> gefunden = new HashSet<>();
		List<String> unbekannt = new ArrayList<>();
		for (String roh : woerter) {
			String w = roh.toLowerCase(Locale.ROOT).strip().replace("minecraft:", "").replace(' ', '_');
			boolean treffer = false;
			for (MobArten.Art art : MobArten.alle()) {
				String id = art.id();
				String name = art.name().toLowerCase(Locale.ROOT).replace(' ', '_');
				if (!w.isEmpty() && (id.equals(w) || name.equals(w) || w.startsWith(id) || w.startsWith(name)
						|| (w.length() >= 4 && (id.contains(w) || name.contains(w))))) {
					gefunden.add(id);
					treffer = true;
				}
			}
			if (!treffer) {
				unbekannt.add(roh);
			}
		}
		Set<String> neu = new HashSet<>(Einstellungen.mobAuswahl());
		switch (modus) {
			case "nur" -> neu = gefunden;
			case "dazu" -> neu.addAll(gefunden);
			case "weg" -> neu.removeAll(gefunden);
			case "monster" -> neu = new HashSet<>(MobArten.monsterIds());
			case "alle" -> {
				neu = new HashSet<>();
				for (MobArten.Art art : MobArten.alle()) {
					neu.add(art.id());
				}
			}
			default -> {
				return "Unbekannter Modus: " + modus;
			}
		}
		if ((modus.equals("nur") || modus.equals("dazu")) && gefunden.isEmpty()) {
			return "Keinen passenden Mob gefunden für: " + String.join(", ", woerter) + ". Nichts geändert.";
		}
		Einstellungen.mobAuswahlSetzen(neu);
		String ergebnis = "Mob-Auswahl: " + (neu.size() <= 4 ? String.join(", ", new java.util.TreeSet<>(neu)) : neu.size() + " Arten") + ".";
		if (!unbekannt.isEmpty()) {
			ergebnis += " Nicht gefunden: " + String.join(", ", unbekannt) + ".";
		}
		zeigen(Component.literal(ergebnis).withStyle(ChatFormatting.GREEN));
		return ergebnis;
	}

	private record KiZahl(Einstellungen.Zahl zahl, String text) {
	}

	/** Zahl-Einstellungen aus den Rechtsklick-Fenstern, die die KI ändern darf: Name → {Zahl, Erklärung}. */
	private static final Map<String, KiZahl> ZAHLEN = new LinkedHashMap<>();

	static {
		ZAHLEN.put("essen_ab", new KiZahl(Einstellungen.ESSEN_AB, "Auto-Essen isst ab so vielen Hungerkeulen"));
		ZAHLEN.put("gold_essen", new KiZahl(Einstellungen.ESSEN_GOLD, "Auto-Essen darf Goldäpfel essen, 1 = ja"));
		ZAHLEN.put("leben_warnung_ab", new KiZahl(Einstellungen.LEBEN_AB, "Leben-Warnung ab so vielen Herzen"));
		ZAHLEN.put("leben_warnung_ton", new KiZahl(Einstellungen.LEBEN_TON, "1 = mit Ton"));
		ZAHLEN.put("mob_warnung_ton", new KiZahl(Einstellungen.WARN_TON, "1 = mit Ton"));
		ZAHLEN.put("flug_tempo", new KiZahl(Einstellungen.FLUG_TEMPO, "Flug-Tempo, 1 = normal"));
		ZAHLEN.put("freecam_tempo", new KiZahl(Einstellungen.FREECAM_TEMPO, "3 = normal"));
		ZAHLEN.put("radar_weite", new KiZahl(Einstellungen.RADAR_WEITE, "Mob-Radar-Reichweite in Blöcken"));
		ZAHLEN.put("radar_anzahl", new KiZahl(Einstellungen.RADAR_ZEILEN, "so viele Mobs in der Radar-Liste"));
		ZAHLEN.put("truhen_weite", new KiZahl(Einstellungen.TRUHEN_WEITE, "Truhen-ESP-Reichweite in Chunks"));
		ZAHLEN.put("abbau_groesse", new KiZahl(Einstellungen.ABBAU_GROESSE, "1 = 3x3, 2 = 5x5"));
	}

	private static String[] einstellungsNamen() {
		List<String> namen = new ArrayList<>(List.of("zeit", "sichtfeld", "fadenkreuz", "fadenkreuz_farbe", "warn_abstand", "flug_hoehe"));
		namen.addAll(ZAHLEN.keySet());
		return namen.toArray(String[]::new);
	}

	private static String einstellungSetzen(String name, String wert) {
		String w = wert.toLowerCase(Locale.ROOT).strip();
		Integer zahl = null;
		try {
			zahl = Integer.parseInt(w.replaceAll("[^0-9-]", ""));
		} catch (NumberFormatException e) {
			// kein Zahlenwert
		}
		switch (name) {
			case "zeit" -> {
				int i = w.contains("nacht") || w.contains("night") ? 2 : w.contains("tag") || w.contains("day") ? 1 : 0;
				Einstellungen.zeit(i);
				return "Zeit: " + Einstellungen.ZEIT_NAMEN[i] + ".";
			}
			case "sichtfeld" -> {
				Einstellungen.fov(zahl != null ? zahl : 0);
				return "Sichtfeld: " + Einstellungen.fovName() + ".";
			}
			case "fadenkreuz" -> {
				int i = finden(Einstellungen.FADENKREUZ_NAMEN, w);
				if (i < 0) {
					return "Dieses Fadenkreuz gibt es nicht. Möglich: " + String.join(", ", Einstellungen.FADENKREUZ_NAMEN) + ".";
				}
				Einstellungen.fadenkreuz(i);
				return "Fadenkreuz: " + Einstellungen.FADENKREUZ_NAMEN[i] + ".";
			}
			case "fadenkreuz_farbe" -> {
				int i = finden(Einstellungen.FARB_NAMEN, w);
				if (i < 0) {
					return "Diese Farbe gibt es nicht. Möglich: " + String.join(", ", Einstellungen.FARB_NAMEN) + ".";
				}
				Einstellungen.farbe(i);
				return "Fadenkreuz-Farbe: " + Einstellungen.FARB_NAMEN[i] + ".";
			}
			case "warn_abstand" -> {
				if (zahl == null) {
					return "Bitte eine Zahl in Metern angeben.";
				}
				Einstellungen.warnAbstand(zahl);
				return "Warn-Abstand: " + Einstellungen.warnAbstand() + " m.";
			}
			case "flug_hoehe" -> {
				if (zahl == null) {
					zahl = w.contains("unbegrenzt") || w.contains("aus") ? 0 : null;
				}
				if (zahl == null) {
					return "Bitte eine Zahl in Blöcken angeben (0 = unbegrenzt).";
				}
				Einstellungen.flugHoehe(zahl);
				return "Flug-Höhe: " + Einstellungen.flugHoeheName() + ".";
			}
			default -> {
				KiZahl eintrag = ZAHLEN.get(name);
				if (eintrag == null) {
					return "Diese Einstellung gibt es nicht: " + name;
				}
				Einstellungen.Zahl z = eintrag.zahl();
				if (zahl == null && z.max() == 1) {
					zahl = w.contains("aus") || w.contains("nein") || w.contains("off") ? 0 : 1;
				}
				if (zahl == null) {
					return "Bitte eine Zahl von " + z.min() + " bis " + z.max() + " angeben.";
				}
				z.setzen(zahl);
				return name + ": " + z.wert() + " (" + eintrag.text() + ").";
			}
		}
	}

	/** Index des Namens, der zum Wert passt (ohne Groß-/Kleinschreibung), sonst -1. */
	private static int finden(String[] namen, String wert) {
		for (int i = 0; i < namen.length; i++) {
			if (namen[i].toLowerCase(Locale.ROOT).equals(wert)) {
				return i;
			}
		}
		for (int i = 0; i < namen.length; i++) {
			String n = namen[i].toLowerCase(Locale.ROOT);
			if (!wert.isEmpty() && (n.contains(wert) || wert.contains(n))) {
				return i;
			}
		}
		return -1;
	}
}
