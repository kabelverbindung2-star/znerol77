package de.znerol.survivalhelfer.client;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import com.mojang.blaze3d.platform.NativeImage;
import de.znerol.survivalhelfer.SurvivalHelfer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.Identifier;

/**
 * Echte Bilder-KI (seit 1.55.0): Der Launcher lädt einmal stable-diffusion.cpp und das Modell Z-Image-Turbo, hier wird das Programm
 * für jedes Bild gestartet und danach wieder beendet (so bleibt der Grafikspeicher fürs Spiel frei). Die Mod macht aus dem
 * fertigen Bild farbige Pixel für den Chat. Alles läuft auf dem eigenen PC.
 * Privat (seit 1.56.0): Dateien werden sofort nach dem Lesen gelöscht, beim Verlassen der Welt verschwindet auch der Rest, und nichts davon
 * steht im Protokoll (ChatComponentMixin). Auf der Platte bleibt ein Bild nur mit „[Behalten]“.
 */
final class BildKi {
	private BildKi() {
	}

	private static final Identifier GROSS = Identifier.fromNamespaceAndPath(SurvivalHelfer.MOD_ID, "ki_bild");
	private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
	private static final String[] ZUFALL = {"ein Löwe auf einem Felsen bei Sonnenuntergang", "ein Drache über einer Burg", "ein rotes Rennauto",
			"ein süßer Hund mit Sonnenbrille", "eine Insel mit Palmen und Meer", "ein Astronaut auf dem Mond", "ein Hai unter Wasser",
			"ein Schloss in den Bergen", "ein Papagei im Dschungel", "ein Roboter in einer Stadt bei Nacht"};
	/** Nichts Sexuelles. Das Modell selbst kennt keine Grenze, darum hier. */
	private static final Pattern NEIN = Pattern.compile(
			"nackt|nackig|unbekleidet|ohne (?:kleid|klamott|hose|hemd|oberteil|unterwäsche|bh)|sex|porn|erotik|erotisch|nude|naked|nsfw|hentai|unterwäsche|dessous|bikini|lingerie|brüste|busen|penis|vagina|titten|arsch|intim");
	/** „mach mir bitte mal ein Bild von …“ weg, übrig bleibt, was drauf sein soll. */
	private static final Pattern ANFANG = Pattern.compile(
			"^(?:(?:bitte|kannst|du|sollst|mir|uns|mal|male|malen|zeichne|draw|mach|mache|zeig|zeige|gib|jetzt|noch|ein|eins|anderes|neues|schönes|cooles|bild|von|vom|mit)\\b[ ,:]*)+", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);

	private static final Pattern MENSCH = Pattern.compile(
			"\\b(?:mann|männer|frau|frauen|mensch|menschen|person|junge|mädchen|könig|königin|prinzessin|ritter|oma|opa)\\b", Pattern.UNICODE_CHARACTER_CLASS);
	/** „gib ihm eine Krone“, „mach ihr lange Haare“, „mach den Hintergrund blau“ */
	private static final Pattern AENDERN = Pattern.compile(
			"^(?:bitte |jetzt |kannst du )*(?:(?:gib|zieh|ziehe|setz|setze|mal|male|mach|mache) (?:ihm|ihr|ihnen)|(?:mach|mache|mal|male) (?:das bild|den hintergrund))\\b",
			Pattern.CASE_INSENSITIVE);
	/** Dann soll es kein Foto werden. */
	private static final Pattern STIL = Pattern.compile("comic|zeichnung|gezeichnet|gemalt|anime|cartoon|minecraft|lego|puppe|spielzeug|statue");

	private static volatile Process prozess;
	private static volatile boolean malt;
	/** Zählt beim Verlassen hoch, damit ein altes Bild nicht in der nächsten Welt auftaucht. */
	private static volatile int runde;
	private static boolean behalten;
	private static String letztes;
	private static long letzteSaat, gemaltUm;
	private static DynamicTexture textur;
	private static int breite, hoehe;
	private static boolean hinweisGezeigt;

	static void anmelden() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, kontext) -> dispatcher.register(ClientCommands.literal("kibildgross").executes(c -> {
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> {
				if (textur != null) {
					mc.setScreenAndShow(new Gross());
				}
			});
			return 1;
		})));
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, kontext) -> dispatcher.register(ClientCommands.literal("kibildbehalten").executes(c -> {
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> behalten(mc));
			return 1;
		})));
		aufraeumen(); // falls das Spiel beim Malen abgestürzt ist
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(() -> vergessen(mc)));
		// Auch bei Absturz oder Abschuss des Spiels (nur ein hartes Beenden im Task-Manager umgeht das, dann räumt der nächste Start auf)
		Runtime.getRuntime().addShutdownHook(new Thread(() -> {
			runde++;
			beenden();
			aufraeumen();
		}, "Bilder-KI aufräumen"));
	}

	/** Beim Verlassen: Bild, Beschreibung und Verlauf weg, ein halb gemaltes wird abgebrochen. */
	private static void vergessen(Minecraft mc) {
		runde++;
		if (prozess != null) {
			prozess.destroyForcibly(); // aufgeräumt wird dann in arbeiten()
		}
		if (textur != null) {
			mc.getTextureManager().release(GROSS);
			textur = null;
		}
		letztes = null;
		behalten = false;
		Bild.vergessen();
		Ki.verlaufLoeschen();
	}

	private static void beenden() {
		Process p = prozess;
		if (p != null && p.isAlive()) {
			try {
				p.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
	}

	private static void aufraeumen() {
		for (String name : new String[] {"bild.png", "text.txt"}) {
			try {
				Files.deleteIfExists(ordner().resolve(name));
			} catch (IOException e) {
				SurvivalHelfer.LOGGER.warn("Bilder-KI: {} ließ sich nicht löschen", name);
			}
		}
	}

	/** Nur auf Wunsch: das große Bild zu den Screenshots legen. */
	private static void behalten(Minecraft mc) {
		if (textur == null || textur.getPixels() == null) {
			return;
		}
		if (behalten) {
			sagen(mc, "Das Bild liegt schon bei deinen Screenshots.", ChatFormatting.GRAY);
			return;
		}
		try {
			Path fotos = mc.gameDirectory.toPath().resolve("screenshots");
			Files.createDirectories(fotos);
			textur.getPixels().writeToFile(fotos.resolve("ki-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")) + ".png"));
			behalten = true;
			sagen(mc, "Gespeichert, das Bild liegt bei deinen Screenshots.", ChatFormatting.GREEN);
		} catch (IOException e) {
			sagen(mc, "Das Speichern hat nicht geklappt: " + e.getMessage(), ChatFormatting.RED);
		}
	}

	/** Derselbe Ordner wie im Launcher, bleibt bei Updates liegen. */
	private static Path ordner() {
		String heim = System.getProperty("user.home", ".");
		String basis = WINDOWS ? System.getenv("APPDATA") : System.getProperty("os.name", "").startsWith("Mac") ? heim + "/Library/Application Support"
				: System.getenv("XDG_CONFIG_HOME") != null ? System.getenv("XDG_CONFIG_HOME") : heim + "/.config";
		return Path.of(basis == null ? heim : basis, ".survival-helfer", "bild-ki");
	}

	private static Path programm() {
		return ordner().resolve("programm").resolve(WINDOWS ? "sd-cli.exe" : "sd-cli");
	}

	private static Path modell(String name) {
		return ordner().resolve("modelle").resolve(name);
	}

	/** Alles geladen? Der Launcher gibt den Dateien erst nach der Prüfung ihren richtigen Namen. */
	static boolean bereit() {
		return Files.isRegularFile(programm()) && Files.isRegularFile(modell("z-image-turbo.gguf")) && Files.isRegularFile(modell("text.gguf"))
				&& Files.isRegularFile(modell("vae.safetensors"));
	}

	/** Einmal je Spielstart sagen, dass es schönere Bilder gibt. */
	static void hinweis(Minecraft mc) {
		if (!hinweisGezeigt && !bereit() && mc.player != null) {
			hinweisGezeigt = true;
			mc.player.sendSystemMessage(Component.literal("Tipp: Mit der Bilder-KI kann ich alles malen. Lade sie im SO₄²⁻-Launcher auf der Seite „KI“.")
					.withStyle(ChatFormatting.GRAY));
		}
	}

	/** Ist „mach die Haare rot“ eine Änderung am letzten Bild der Bilder-KI? */
	static boolean aenderbar(String frage) {
		return letztes != null && System.currentTimeMillis() - gemaltUm < 600_000 && (Person.aenderungGemeint(frage) || AENDERN.matcher(frage.strip()).find());
	}

	/** Malt im Hintergrund. aendern: das letzte Bild noch einmal mit dieser Änderung (gleiche Saat, damit es ähnlich bleibt). */
	static void malen(Minecraft mc, String frage, boolean aendern) {
		if (malt) {
			sagen(mc, "Moment, ich male noch am letzten Bild …", ChatFormatting.GRAY);
			return;
		}
		String was = ANFANG.matcher(frage.strip()).replaceFirst("").replaceAll("\\p{Cntrl}", " ")
				.replaceFirst("(?i)\\s*(?:malen|zeichnen)?\\s*[?!.]*\\s*$", "").strip();
		if (was.isEmpty() || was.toLowerCase(Locale.ROOT).matches("(?:was|irgendwas|etwas).{0,12}")) {
			was = ZUFALL[ThreadLocalRandom.current().nextInt(ZUFALL.length)];
		}
		if (aendern) {
			was = letztes + ", " + was;
		}
		if (NEIN.matcher(was.toLowerCase(Locale.ROOT)).find()) {
			sagen(mc, "Das male ich nicht. Sag mir etwas anderes.", ChatFormatting.YELLOW);
			return;
		}
		String thema = was.length() > 600 ? was.substring(0, 600) : was;
		long saat = aendern ? letzteSaat : ThreadLocalRandom.current().nextLong(1, Integer.MAX_VALUE);
		// Menschen und „von oben bis unten“ im Hochformat, damit alles draufpasst
		String klein = thema.toLowerCase(Locale.ROOT);
		boolean mensch = MENSCH.matcher(klein).find();
		boolean hoch = mensch || klein.matches("(?sU).*\\b(?:ganz|ganze|ganzen|ganzer|lang|langes|unten|hoch|hohes|turm)\\b.*");
		// Ausprobiert: Nur mit diesem Anfang (auf Englisch) sind auch die Schuhe drauf. „Ganze Figur“ ergibt eine Puppe.
		boolean foto = mensch && !STIL.matcher(klein).find();
		String text = (mensch ? (foto ? "full body photo, " : "") + "wide shot, entire person from head to shoes visible, feet on the ground: " : "")
				+ thema + (foto ? ", real person" : mensch ? "" : hoch ? ", ganz zu sehen von oben bis unten" : ", ein klares Hauptmotiv in der Mitte")
				+ ", kräftige Farben, ruhiger Hintergrund, jugendfrei, normal angezogen";
		malt = true;
		int meine = runde;
		Thread t = new Thread(() -> arbeiten(mc, meine, thema, text, saat, hoch), "Bilder-KI");
		t.setDaemon(true);
		t.start();
	}

	private static void arbeiten(Minecraft mc, int meine, String thema, String text, long saat, boolean hoch) {
		Path ziel = ordner().resolve("bild.png");
		long start = System.currentTimeMillis();
		List<String> ende = new ArrayList<>();
		try {
			Files.deleteIfExists(ziel);
			int b = hoch ? 512 : 768, h = hoch ? 1024 : 768;
			// Text als Datei und Pfade nur relativ, damit Umlaute (auch im Benutzernamen) heil ankommen
			Files.writeString(ordner().resolve("text.txt"), text);
			ProcessBuilder pb = new ProcessBuilder(programm().toString(), "--diffusion-model", "../modelle/z-image-turbo.gguf", "--llm",
					"../modelle/text.gguf", "--vae", "../modelle/vae.safetensors", "--offload-to-cpu", "--cfg-scale", "1.0", "--steps", "8",
					"-W", "" + b, "-H", "" + h, "-s", "" + saat, "-o", "../bild.png", "--prompt-file", "../text.txt");
			pb.directory(programm().getParent().toFile());
			pb.redirectErrorStream(true);
			prozess = pb.start();
			if (meine != runde) {
				prozess.destroyForcibly();
			}
			Thread uhr = new Thread(() -> {
				while (prozess.isAlive()) {
					long s = (System.currentTimeMillis() - start) / 1000;
					mc.execute(() -> {
						if (mc.player != null) {
							mc.player.sendOverlayMessage(Component.literal("Die Bilder-KI malt … " + s + " s").withStyle(ChatFormatting.LIGHT_PURPLE));
						}
					});
					if (s > 600) {
						prozess.destroyForcibly();
					}
					try {
						TimeUnit.SECONDS.sleep(1);
					} catch (InterruptedException e) {
						return;
					}
				}
			}, "Bilder-KI Uhr");
			uhr.setDaemon(true);
			uhr.start();
			try (BufferedReader r = new BufferedReader(new InputStreamReader(prozess.getInputStream(), StandardCharsets.UTF_8))) {
				for (String z; (z = r.readLine()) != null;) {
					ende.add(z);
					if (ende.size() > 25) {
						ende.remove(0);
					}
				}
			}
			int code = prozess.waitFor();
			if (code != 0 || !Files.isRegularFile(ziel)) {
				throw new IOException("Programm endet mit " + code);
			}
			NativeImage bild;
			try (InputStream in = Files.newInputStream(ziel)) {
				bild = NativeImage.read(in);
			}
			int[][] farben = verkleinern(bild, hoch ? 36 : 72, 72);
			mc.execute(() -> {
				if (meine == runde && mc.player != null) {
					fertig(mc, thema, saat, bild, farben);
				} else {
					bild.close();
				}
			});
		} catch (IOException | InterruptedException | RuntimeException e) {
			if (meine != runde) {
				return; // Welt verlassen, das war Absicht
			}
			SurvivalHelfer.LOGGER.warn("Bilder-KI: {}\n{}", e.getMessage(), String.join("\n", ende));
			String grund = ende.stream().filter(z -> z.startsWith("[E]") || z.toLowerCase(Locale.ROOT).contains("error")).reduce((a, b) -> b)
					.orElse(String.valueOf(e.getMessage())).replaceAll(" --- .*", "");
			String kurz = grund.length() > 140 ? grund.substring(0, 140) : grund;
			mc.execute(() -> sagen(mc, grund.toLowerCase(Locale.ROOT).contains("memory") ? "Das Bild hat nicht geklappt: Der Speicher ist zu voll. Mach andere Programme zu."
					: "Das Bild hat nicht geklappt: " + kurz, ChatFormatting.RED));
		} finally {
			beenden();
			aufraeumen();
			malt = false;
		}
	}

	private static void fertig(Minecraft mc, String thema, long saat, NativeImage bild, int[][] farben) {
		letztes = thema;
		letzteSaat = saat;
		gemaltUm = System.currentTimeMillis();
		breite = bild.getWidth();
		hoehe = bild.getHeight();
		if (textur != null) {
			mc.getTextureManager().release(GROSS);
		}
		textur = new DynamicTexture(() -> "ki_bild", bild);
		mc.getTextureManager().register(GROSS, textur);
		textur.upload();
		behalten = false;
		sagen(mc, "Hier ist dein Bild: „" + thema + "“", ChatFormatting.WHITE);
		Pixel.zeigen(mc, new Pixel.Motiv(thema, farben));
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.empty().append(Component.literal("[Groß ansehen]").withStyle(s -> s.withColor(ChatFormatting.LIGHT_PURPLE)
					.withClickEvent(new ClickEvent.RunCommand("/kibildgross"))
					.withHoverEvent(new HoverEvent.ShowText(Component.literal("Das echte Bild"))))).append(Component.literal("  "))
					.append(Component.literal("[Behalten]").withStyle(s -> s.withColor(ChatFormatting.GOLD)
							.withClickEvent(new ClickEvent.RunCommand("/kibildbehalten"))
							.withHoverEvent(new HoverEvent.ShowText(Component.literal("Speichert es bei deinen Screenshots. Sonst ist es weg, wenn du die Welt verlässt."))))));
		}
	}

	/** Jeder Pixel ist der Durchschnitt seiner Fläche im großen Bild. */
	private static int[][] verkleinern(NativeImage b, int breite, int hoehe) {
		int[][] f = new int[hoehe][breite];
		for (int y = 0; y < hoehe; y++) {
			for (int x = 0; x < breite; x++) {
				int x0 = x * b.getWidth() / breite, x1 = (x + 1) * b.getWidth() / breite, y0 = y * b.getHeight() / hoehe, y1 = (y + 1) * b.getHeight() / hoehe;
				long rot = 0, gruen = 0, blau = 0;
				int n = Math.max(1, (x1 - x0) * (y1 - y0));
				for (int py = y0; py < y1; py++) {
					for (int px = x0; px < x1; px++) {
						int c = b.getPixel(px, py);
						rot += c >> 16 & 255;
						gruen += c >> 8 & 255;
						blau += c & 255;
					}
				}
				f[y][x] = (int) (rot / n) << 16 | (int) (gruen / n) << 8 | (int) (blau / n);
			}
		}
		return f;
	}

	private static void sagen(Minecraft mc, String text, ChatFormatting farbe) {
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[KI] ").withStyle(ChatFormatting.LIGHT_PURPLE).append(Component.literal(text).withStyle(farbe)));
		}
	}

	/** Das echte Bild, so groß wie es geht. Ein Klick macht es zu. */
	private static final class Gross extends Screen {
		Gross() {
			super(Component.literal("Bild der KI"));
		}

		@Override
		public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			super.extractRenderState(g, mouseX, mouseY, delta);
			float m = Math.min((width - 20F) / breite, (height - 20F) / hoehe);
			int b = Math.round(breite * m), h = Math.round(hoehe * m);
			g.blit(RenderPipelines.GUI_TEXTURED, GROSS, (width - b) / 2, (height - h) / 2, 0, 0, b, h, b, h);
		}

		@Override
		public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doppelt) {
			onClose();
			return true;
		}

		@Override
		public boolean isPauseScreen() {
			return false;
		}
	}
}
