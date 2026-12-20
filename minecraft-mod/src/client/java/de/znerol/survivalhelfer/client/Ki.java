package de.znerol.survivalhelfer.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.net.http.HttpTimeoutException;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
	private static final int MAX_RUNDEN = 3;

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
			zeigen(Component.literal(antwort).withStyle(ChatFormatting.WHITE));
		}));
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
				String ergebnis = mc.submit(() -> ausfuehren(mc, name, argumente)).join();
				JsonObject werkzeug = nachricht("tool", ergebnis);
				werkzeug.addProperty("tool_name", name);
				weiter.add(werkzeug);
			}
			return runde(mc, modell, weiter, nummer + 1);
		});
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
		return t.length() > 700 ? t.substring(0, 700) + " …" : t;
	}

	// ---------------------------------------------------------------- Was die KI weiß und kann

	private static String systemText(Minecraft mc) {
		StringBuilder s = new StringBuilder();
		s.append("Du bist ein Helfer in Minecraft Java 26.2 (Survival, eigene Welt). Antworte auf Deutsch, kurz und einfach ")
				.append("(höchstens 4 Sätze, kein Markdown, keine Listen mit Sternchen), weil die Antwort im Spiel-Chat steht. ")
				.append("Wenn du etwas nicht sicher weißt, sag das. Erfinde keine Rezepte oder Zahlen.\n");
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
		return liste;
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
		switch (name) {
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
			default -> {
				return "Dieses Werkzeug gibt es nicht.";
			}
		}
	}
}
