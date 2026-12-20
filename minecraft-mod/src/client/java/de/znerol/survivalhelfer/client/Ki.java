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
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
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

	/** Das Modell, das benutzt wird: das eingestellte oder sonst das erste installierte. */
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
			try {
				for (JsonElement e : JsonParser.parseString(antwort.body()).getAsJsonObject().getAsJsonArray("models")) {
					namen.add(e.getAsJsonObject().get("name").getAsString());
				}
			} catch (RuntimeException e) {
				SurvivalHelfer.LOGGER.warn("Ollama-Antwort unverständlich", e);
			}
			namen.sort(null);
			modelle = List.copyOf(namen);
			verbunden = true;
			status = namen.isEmpty() ? "Kein Modell installiert" : "Verbunden";
			return null;
		});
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
						? (modelle.isEmpty() ? "Kein Modell installiert. Tipp: ollama pull <name>"
								: "Modelle: " + String.join(", ", modelle) + "  (benutzt: " + modell() + ")")
						: "Ollama läuft nicht (" + Einstellungen.kiAdresse() + ").").withStyle(ChatFormatting.GRAY))));
				return false;
			}
			default -> {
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
		if (denkt) {
			zeigen(Component.literal("Moment, ich denke noch …").withStyle(ChatFormatting.GRAY));
			return false;
		}
		fragen(mc, frage);
		return false;
	}

	private static void zeigen(Component text) {
		Minecraft mc = Minecraft.getInstance();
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
		seit = System.currentTimeMillis();
		zeigen(Component.literal(frage).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		String systemText = systemText(mc);
		JsonObject nutzer = nachricht("user", frage);
		pruefen().thenCompose(v -> {
			String m = modell();
			if (!verbunden) {
				throw new KiFehler("Ollama läuft nicht. Starte Ollama (ollama.com) und versuch es nochmal.");
			}
			if (m.isEmpty()) {
				throw new KiFehler("Kein Modell installiert. Im Terminal z. B.: ollama pull qwen3:8b");
			}
			List<JsonObject> nachrichten = new ArrayList<>();
			nachrichten.add(nachricht("system", systemText));
			synchronized (VERLAUF) {
				nachrichten.addAll(VERLAUF);
			}
			nachrichten.add(nutzer);
			return runde(mc, m, nachrichten, 0);
		}).whenComplete((antwort, fehler) -> mc.execute(() -> {
			denkt = false;
			if (fehler != null) {
				Throwable grund = fehler.getCause() != null ? fehler.getCause() : fehler;
				String text = grund instanceof KiFehler ? grund.getMessage()
						: grund instanceof HttpTimeoutException ? "Die KI hat zu lange gebraucht (über 3 Minuten). Vielleicht ist das Modell zu groß für deinen PC."
						: "Fehler: " + grund.getMessage();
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

	/** Merkt den Stand vor der ersten Änderung einer Frage. Eine Frage = ein Schritt Rückgängig. */
	private static void sichernEinmal() {
		if (!gesichert) {
			gesichert = true;
			String was = letzteFrage.length() > 40 ? letzteFrage.substring(0, 40) + " …" : letzteFrage;
			MenueAnpassung.sichern(was);
		}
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
	private static CompletableFuture<String> runde(Minecraft mc, String modell, List<JsonObject> nachrichten, int nummer) {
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
		optionen.addProperty("num_ctx", 12288);
		body.add("options", optionen);
		// Modell 30 Minuten geladen lassen, dann ist die nächste Antwort schneller
		body.addProperty("keep_alive", "30m");
		JsonArray liste = new JsonArray();
		nachrichten.forEach(liste::add);
		body.add("messages", liste);
		if (mitWerkzeugen) {
			body.add("tools", werkzeuge());
		}
		HttpRequest anfrage = HttpRequest.newBuilder(adresse("/api/chat"))
				.timeout(Duration.ofSeconds(180))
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
					return runde(mc, modell, nachrichten, nummer);
				}
				if (mitWerkzeugen && fehler.contains("does not support tools")) {
					// Dieses Modell kann nur reden: nochmal ohne Werkzeuge
					OHNE_WERKZEUGE.add(modell);
					return runde(mc, modell, nachrichten, nummer);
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
						String r = HolBot.starten(mc, text(argumente, "was"));
						zeigen(Component.literal(r).withStyle(ChatFormatting.GREEN));
						return r;
					}).join();
					default -> mc.submit(() -> ausfuehren(mc, name, argumente)).join();
				};
				JsonObject werkzeug = nachricht("tool", ergebnis);
				werkzeug.addProperty("tool_name", name);
				weiter.add(werkzeug);
			}
			return runde(mc, modell, weiter, nummer + 1);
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

	private static String craften(Minecraft mc, JsonObject a) {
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

	private static String systemText(Minecraft mc) {
		StringBuilder s = new StringBuilder();
		s.append("Du bist ein Helfer in Minecraft Java 26.2 (Survival, eigene Welt). Antworte auf Deutsch, kurz und einfach ")
				.append("(höchstens 4 Sätze, kein Markdown, keine Listen mit Sternchen), weil die Antwort im Spiel-Chat steht. ")
				.append("Wenn du etwas nicht sicher weißt, sag das. Erfinde keine Rezepte oder Zahlen.\n")
				.append("Will der Spieler ein Bild (\"mal mir ein Haus\", \"zeichne …\"), schreib einen kurzen Satz und dann das Bild ")
				.append("als Zeichenbild zwischen ``` und ``` (nur dafür ist das erlaubt). Höchstens ").append(Bild.MAX_ZEILEN)
				.append(" Zeilen und ").append(Bild.MAX_BREITE).append(" Zeichen pro Zeile. Benutze nur diese Zeichen, weil sie ")
				.append("im Minecraft-Chat gleich breit sind: / \\ _ - = + # o O ^ ~ < > und Leerzeichen, dazu Buchstaben und Ziffern ")
				.append("(aber nicht i, l, t, I, |, ., :, ', !, weil die schmaler sind). Mal genau das, was gewünscht ist, ")
				.append("nicht etwas anderes. Mal es groß genug: etwa 20 bis 30 Zeichen breit und 8 bis 14 Zeilen hoch, nicht winzig.\n");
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
		boolean eigeneWelt = mc.getSingleplayerServer() != null;
		if (eigeneWelt) {
			s.append("Du kannst diese Hilfen mit dem Werkzeug hilfe_schalten an- oder ausschalten (nur wenn der Spieler das will):\n");
			for (Hacks.Hack h : Hacks.ALLE) {
				s.append("- ").append(h.id()).append(" (").append(h.name()).append(", gerade ")
						.append(h.an().getAsBoolean() ? "AN" : "AUS").append("): ").append(h.text()).append('\n');
			}
			s.append("Mit waypoint_setzen speicherst du die aktuelle Position unter einem Namen.\n");
			s.append("Mit xray_bloecke legst du fest, welche Blöcke X-Ray zeigt (gerade: ").append(Xray.beschreibung())
					.append("). Modus nur = nur diese Blöcke, alle_ausser = alle Erze außer diesen, dazu/weg = zur ")
					.append("aktuellen Auswahl hinzufügen/entfernen, standard = wieder alle Erze. Blöcke als Minecraft-Namen, ")
					.append("z. B. diamond, iron, gold, ancient_debris, chest. X-Ray geht dabei von selbst an.\n");
			s.append("Mit mob_auswahl legst du fest, welche Mobs Mob-ESP, Mob-Radar und Mob-Warnung zeigen (gerade ")
					.append(Einstellungen.mobAuswahl().size()).append(" Arten). Modus nur, dazu, weg, monster (alle Monster) ")
					.append("oder alle. Mobs als Minecraft-Namen, z. B. creeper, zombie, cow.\n");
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
			s.append("Weitere was-Werte für holen: starter (Holzwerkzeug und Essen), steinpickaxe, diamanten, eisen, stein 10.\n")
					.append("WICHTIG beim Hol-Bot: Will der Spieler etwas holen, craften oder abbauen, rufe SOFORT holen oder craften ")
					.append("auf. Frag nicht nach, ob er sicher ist, und frag nicht nach Details. Fehlt eine Zahl, nimm eine sinnvolle.\n")
					.append("Minecraft-Grundwissen (so spielt der Bot): Werkzeug braucht eine Werkbank. Holz → Bretter → Stöcke. ")
					.append("Stein braucht eine Holzspitzhacke, Eisen eine Steinspitzhacke, Diamant eine Eisenspitzhacke. ")
					.append("Nie senkrecht nach unten graben, immer als Treppe. Lava und Löcher mit Blöcken zubauen. ")
					.append("Eisen gibt es gut auf Höhe 16, Diamanten auf Höhe -58: dort Strip-Mining (gerade Gänge, 2 hoch, 1 breit). ")
					.append("Kein X-Ray: der Bot nimmt nur, was er sieht. Nicht in Höhlen gehen.\n");
			s.append("Du kannst Lua-Skripte schreiben (kleine Erweiterungen, die sofort laufen): erst skript_anleitung aufrufen, ")
					.append("dann skript_schreiben mit fertigem Lua-Code, der nur die Befehle aus der Anleitung benutzt. ")
					.append("Meldet skript_schreiben einen Fehler, verbessere den Code und schreib es nochmal. ")
					.append("Mit skript_loeschen löschst du ein Skript, das du geschrieben hast. Skripte gerade: ")
					.append(Skripte.uebersicht()).append(".\n");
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
			s.append("Benutze Werkzeuge nur, wenn der Spieler es will. Kann kein Werkzeug das Gewünschte, sag ehrlich, ")
					.append("dass du das nicht kannst. Biete nicht von selbst Waypoints oder andere Aktionen an.\n");
		} else {
			s.append("Der Spieler ist nicht in seiner eigenen Welt: Hilfen können hier nicht geschaltet werden.\n");
		}
		return s.toString();
	}

	private static JsonArray werkzeuge() {
		JsonArray ids = new JsonArray();
		for (Hacks.Hack h : Hacks.ALLE) {
			ids.add(h.id());
		}
		JsonArray liste = new JsonArray();
		liste.add(werkzeug("hilfe_schalten", "Schaltet eine Hilfe des Survival-Helfers an oder aus.",
				eigenschaft("id", "string", "Die ID der Hilfe", ids), eigenschaft("an", "boolean", "true = an, false = aus", null)));
		liste.add(werkzeug("waypoint_setzen", "Speichert die aktuelle Position des Spielers als Waypoint.",
				eigenschaft("name", "string", "Name des Waypoints, z. B. Haus oder Mine", null)));
		liste.add(werkzeug("xray_bloecke", "Legt fest, welche Blöcke X-Ray zeigt, und schaltet X-Ray an.",
				eigenschaft("modus", "string", "nur, alle_ausser, dazu, weg oder standard",
						auswahl("nur", "alle_ausser", "dazu", "weg", "standard")),
				textListe("bloecke", "Blöcke, z. B. [\"diamond\"] oder [\"iron\", \"gold\"]. Bei standard leer.")));
		liste.add(werkzeug("mob_auswahl", "Legt fest, welche Mobs Mob-ESP, Mob-Radar und Mob-Warnung zeigen.",
				eigenschaft("modus", "string", "nur, dazu, weg, monster oder alle",
						auswahl("nur", "dazu", "weg", "monster", "alle")),
				textListe("mobs", "Mobs, z. B. [\"creeper\", \"zombie\"]. Bei monster und alle leer.")));
		liste.add(werkzeug("craften", "Der Hol-Bot craftet ein Item wie ein Mensch (Inventar oder Werkbank) und holt fehlendes Holz/Stein selbst.",
				eigenschaft("item", "string", "Englischer Minecraft-Name, z. B. iron_block, white_bed, torch", null),
				eigenschaft("anzahl", "integer", "Wie viele Items, z. B. 1 oder 16", null)));
		liste.add(werkzeug("bibliothekar", "Startet oder stoppt den Auto-Bibliothekar (sucht ein Verzauberungsbuch beim Dorfbewohner).",
				eigenschaft("verzauberung", "string", "Englischer Name, z. B. mending oder efficiency; stop zum Beenden", null),
				eigenschaft("stufe", "integer", "Mindeststufe, 0 = höchste Stufe", null)));
		liste.add(werkzeug("holen", "Startet den Hol-Bot: Er läuft los, baut ab, sammelt auf und craftet (z. B. eine Spitzhacke). "
				+ "Kann auch ernten (farm), Tiere fürs Essen jagen (jagen 3) und Sachen in eine Kiste bringen (verstauen). "
				+ "Gegen Monster nur, wenn verteidigen eingestellt ist, nie gegen Spieler.",
				eigenschaft("was", "string", "z. B. pickaxe, steinpickaxe, starter, diamanten, eisen, holz 10, dirt 64, farm, jagen 3, verstauen, holz 64 verstauen, stop, weglaufen, anhalten, weiter oder verteidigen", null)));
		liste.add(werkzeug("skript_anleitung", "Gibt die Anleitung für Lua-Skripte zurück (welche Befehle und Ereignisse es gibt)."));
		liste.add(werkzeug("skript_schreiben", "Speichert ein Lua-Skript und startet es. Gibt zurück, ob es läuft oder welcher Fehler drin ist.",
				eigenschaft("name", "string", "Kurzer Dateiname ohne .lua, z. B. eisen_blöcke", null),
				eigenschaft("beschreibung", "string", "Ein Satz, was das Skript macht (steht im Menü)", null),
				eigenschaft("code", "string", "Der komplette Lua-Code", null)));
		liste.add(werkzeug("skript_loeschen", "Löscht ein Skript, das die KI geschrieben hat.",
				eigenschaft("name", "string", "Name des Skripts ohne .lua", null)));
		liste.add(werkzeug("einstellung_setzen", "Ändert eine Einstellung des Survival-Helfers.",
				eigenschaft("name", "string", "Welche Einstellung",
						auswahl(einstellungsNamen())),
				eigenschaft("wert", "string", "Neuer Wert, z. B. nacht, 110, Punkt, Rot, 8 oder 2", null)));
		liste.add(werkzeug("menue_karte", "Ändert eine Karte im Menü des Survival-Helfers.",
				eigenschaft("karte", "string", "Name der Karte, z. B. X-Ray oder Flächen-Abbau", null),
				eigenschaft("aktion", "string", "Was passieren soll",
						auswahl("verstecken", "zeigen", "umbenennen", "verschieben", "symbol", "nach_vorne", "nach_hinten",
								"loeschen", "favorit", "zuruecksetzen")),
				eigenschaft("wert", "string", "Neuer Name, Bereich oder Item-Name (englisch); sonst leer", null)));
		liste.add(werkzeug("menue_karte_neu", "Legt eine neue Karte im Menü an, die beim Klick einen Befehl ausführt.",
				eigenschaft("name", "string", "Name der Karte, z. B. Auto-Craften", null),
				eigenschaft("bereich", "string", "In welchem Bereich, z. B. Überleben", null),
				eigenschaft("befehl", "string", "z. B. \"!craft torch 16\", \"!craft \" (zum Ergänzen) oder \"/time set day\"", null),
				eigenschaft("symbol", "string", "Englischer Item-Name fürs Bild, z. B. crafting_table", null),
				eigenschaft("beschreibung", "string", "Ein Satz, was die Karte macht", null)));
		liste.add(werkzeug("menue_bereich", "Ändert einen Bereich (links im Menü) oder legt einen neuen an.",
				eigenschaft("bereich", "string", "Name des Bereichs (bei neu: der neue Name)", null),
				eigenschaft("aktion", "string", "Was passieren soll",
						auswahl("neu", "umbenennen", "symbol", "verstecken", "zeigen", "loeschen")),
				eigenschaft("wert", "string", "Neuer Name oder Item-Name; sonst leer", null)));
		liste.add(werkzeug("menue_farbe", "Ändert die Farbe vom Menü.",
				eigenschaft("teil", "string", "akzent (Knöpfe, Auswahl) oder hintergrund", auswahl("akzent", "hintergrund")),
				eigenschaft("farbe", "string", "z. B. lila, rot, grün, #FF8800 oder standard", null)));
		liste.add(werkzeug("menue_zuruecksetzen", "Setzt das ganze Menü auf den Anfang zurück."));
		liste.add(werkzeug("rueckgaengig", "Macht die letzte Änderung rückgängig (die von der vorigen Frage)."));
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
		if (mc.getSingleplayerServer() == null || mc.player == null || mc.level == null) {
			return "Geht nur in der eigenen Welt.";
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
