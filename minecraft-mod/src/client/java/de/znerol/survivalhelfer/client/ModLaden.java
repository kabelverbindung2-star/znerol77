package de.znerol.survivalhelfer.client;

import com.google.gson.Gson;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Mod-Laden: bekannte Mods, die fast jeder hat (Sodium, JEI, Minimap …), mit einem Klick von Modrinth holen.
 * Die Liste steht fest in assets/survivalhelfer/mods.json, mit genauer Adresse und Prüfsumme (SHA-512).
 * Geladen wird nur von cdn.modrinth.com, und nur, wenn die Prüfsumme stimmt. Aktiv wird ein Mod erst
 * nach einem Neustart von Minecraft. Ausschalten geht im Launcher unter „Mods“ (bei laufendem Spiel
 * sperrt Windows die Dateien).
 */
final class ModLaden {
	/** Eine Datei, die in den Mods-Ordner kommt. {@code mod} ist die Fabric-ID darin. */
	record Datei(String mod, String version, String datei, String url, String sha512, long groesse) {
	}

	/** Ein Eintrag im Laden. Die erste Datei ist der Mod selbst, die weiteren braucht er. */
	record Eintrag(String id, String name, String text, String symbol, boolean empfohlen, String seite,
			List<Datei> dateien) {
		Datei haupt() {
			return dateien.get(0);
		}
	}

	private record Liste(String minecraft, List<Eintrag> mods) {
	}

	private static final String ERLAUBT = "https://cdn.modrinth.com/";
	private static List<Eintrag> eintraege;
	/** Was gerade passiert (Eintrag-ID → Text wie "lädt 40 %" oder "Fehler: …"). */
	private static final Map<String, String> ZUSTAND = new ConcurrentHashMap<>();
	private static final HttpClient HTTP = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(15))
			.followRedirects(HttpClient.Redirect.NORMAL)
			.proxy(ProxySelector.getDefault())
			.build();

	private ModLaden() {
	}

	static synchronized List<Eintrag> alle() {
		if (eintraege == null) {
			try (InputStream in = ModLaden.class.getResourceAsStream("/assets/survivalhelfer/mods.json")) {
				Liste liste = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), Liste.class);
				eintraege = List.copyOf(liste.mods());
			} catch (Exception fehler) {
				eintraege = List.of();
			}
		}
		return eintraege;
	}

	static Eintrag finden(String id) {
		for (Eintrag e : alle()) {
			if (e.id().equals(id)) {
				return e;
			}
		}
		return null;
	}

	static Path ordner() {
		return FabricLoader.getInstance().getGameDir().resolve("mods");
	}

	/** Läuft der Mod schon (ist also in diesem Spiel geladen)? */
	static boolean laeuft(Eintrag e) {
		return FabricLoader.getInstance().isModLoaded(e.haupt().mod());
	}

	/** Liegt alles im Ordner, läuft aber noch nicht? Dann fehlt nur der Neustart. */
	static boolean wartetAufNeustart(Eintrag e) {
		return !laeuft(e) && e.dateien().stream().allMatch(ModLaden::daOderGeladen);
	}

	private static boolean daOderGeladen(Datei d) {
		return FabricLoader.getInstance().isModLoaded(d.mod()) || Files.exists(ordner().resolve(d.datei()));
	}

	/** Im Launcher ausgeschaltet (Datei heißt dann „….jar.aus“)? */
	static boolean ausgeschaltet(Eintrag e) {
		return !laeuft(e) && Files.exists(ordner().resolve(e.haupt().datei() + ".aus"));
	}

	/** Kurzer Text für die Karte. */
	static String status(Eintrag e) {
		String jetzt = ZUSTAND.get(e.id());
		if (jetzt != null) {
			return jetzt;
		}
		if (laeuft(e)) {
			return "läuft";
		}
		if (ausgeschaltet(e)) {
			return "im Launcher aus";
		}
		if (wartetAufNeustart(e)) {
			return "Neustart nötig";
		}
		return "Laden (" + groesse(e) + ")";
	}

	private static String groesse(Eintrag e) {
		long bytes = 0;
		for (Datei d : e.dateien()) {
			if (!daOderGeladen(d)) {
				bytes += d.groesse();
			}
		}
		return Math.max(1, Math.round(bytes / 1_000_000.0)) + " MB";
	}

	static boolean laedtGerade(Eintrag e) {
		String jetzt = ZUSTAND.get(e.id());
		return jetzt != null && jetzt.startsWith("lädt");
	}

	/** Klick auf eine Karte: laden, oder sagen, was los ist. */
	static void klick(Minecraft mc, Eintrag e) {
		if (laedtGerade(e)) {
			return;
		}
		if (laeuft(e)) {
			melden(mc, e.name() + " läuft schon. Ausschalten geht im Launcher unter „Mods“ (bei geschlossenem Spiel).", false);
			return;
		}
		if (ausgeschaltet(e)) {
			melden(mc, e.name() + " ist im Launcher ausgeschaltet. Dort unter „Mods“ wieder einschalten.", false);
			return;
		}
		if (wartetAufNeustart(e)) {
			melden(mc, e.name() + " ist schon geladen. Starte Minecraft neu, dann ist er da.", false);
			return;
		}
		laden(mc, e);
	}

	/** Alle empfohlenen, die noch fehlen, nacheinander laden. */
	static void alleEmpfohlenen(Minecraft mc) {
		int anzahl = 0;
		for (Eintrag e : alle()) {
			if (e.empfohlen() && !laeuft(e) && !ausgeschaltet(e) && !wartetAufNeustart(e) && !laedtGerade(e)) {
				laden(mc, e);
				anzahl++;
			}
		}
		if (anzahl == 0) {
			melden(mc, "Alle empfohlenen Mods sind schon da.", false);
		}
	}

	static String empfohlenStatus() {
		int fehlen = 0;
		int laden = 0;
		for (Eintrag e : alle()) {
			if (!e.empfohlen()) {
				continue;
			}
			if (laedtGerade(e)) {
				laden++;
			} else if (!laeuft(e) && !wartetAufNeustart(e) && !ausgeschaltet(e)) {
				fehlen++;
			}
		}
		return laden > 0 ? "lädt …" : fehlen == 0 ? "alle da" : fehlen + " fehlen";
	}

	private static void laden(Minecraft mc, Eintrag e) {
		ZUSTAND.put(e.id(), "lädt 0 %");
		Thread.ofVirtual().name("survivalhelfer-modladen-" + e.id()).start(() -> {
			try {
				Files.createDirectories(ordner());
				long gesamt = 0;
				for (Datei d : e.dateien()) {
					if (!daOderGeladen(d)) {
						gesamt += d.groesse();
					}
				}
				long fertig = 0;
				for (Datei d : e.dateien()) {
					if (daOderGeladen(d)) {
						continue;
					}
					holen(e, d, fertig, Math.max(1, gesamt));
					fertig += d.groesse();
				}
				ZUSTAND.remove(e.id());
				mc.execute(() -> melden(mc, e.name() + " ist geladen. Starte Minecraft neu, dann ist er da.", false));
			} catch (Exception fehler) {
				String grund = fehler.getMessage() == null ? fehler.getClass().getSimpleName() : fehler.getMessage();
				ZUSTAND.put(e.id(), "Fehler");
				mc.execute(() -> melden(mc, e.name() + " konnte nicht geladen werden: " + grund, true));
			}
		});
	}

	private static void holen(Eintrag e, Datei d, long schonFertig, long gesamt) throws Exception {
		if (!d.url().startsWith(ERLAUBT) || d.datei().contains("/") || d.datei().contains("\\")
				|| !d.datei().endsWith(".jar")) {
			throw new IllegalStateException("ungültiger Eintrag");
		}
		Path ziel = ordner().resolve(d.datei());
		Path teil = ordner().resolve(d.datei() + ".laden");
		HttpRequest anfrage = HttpRequest.newBuilder(URI.create(d.url()))
				.timeout(Duration.ofMinutes(5))
				.header("User-Agent", "survivalhelfer-mod")
				.GET()
				.build();
		HttpResponse<InputStream> antwort = HTTP.send(anfrage, HttpResponse.BodyHandlers.ofInputStream());
		if (antwort.statusCode() != 200) {
			antwort.body().close();
			throw new IllegalStateException("Modrinth antwortet mit " + antwort.statusCode());
		}
		MessageDigest sha = MessageDigest.getInstance("SHA-512");
		long gelesen = 0;
		try (InputStream in = antwort.body(); var aus = Files.newOutputStream(teil)) {
			byte[] puffer = new byte[64 * 1024];
			int n;
			while ((n = in.read(puffer)) > 0) {
				gelesen += n;
				if (gelesen > d.groesse()) {
					throw new IllegalStateException("Datei ist größer als erwartet");
				}
				sha.update(puffer, 0, n);
				aus.write(puffer, 0, n);
				ZUSTAND.put(e.id(), "lädt " + (int) ((schonFertig + gelesen) * 100 / gesamt) + " %");
			}
		} catch (Exception fehler) {
			Files.deleteIfExists(teil);
			throw fehler;
		}
		if (gelesen != d.groesse() || !HexFormat.of().formatHex(sha.digest()).equalsIgnoreCase(d.sha512())) {
			Files.deleteIfExists(teil);
			throw new IllegalStateException("Prüfsumme stimmt nicht, Datei gelöscht");
		}
		Files.move(teil, ziel, StandardCopyOption.REPLACE_EXISTING);
	}

	private static void melden(Minecraft mc, String text, boolean fehler) {
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Helfer] ").withStyle(ChatFormatting.GOLD)
					.append(Component.literal(text).withStyle(fehler ? ChatFormatting.RED : ChatFormatting.GRAY)));
		}
	}
}
