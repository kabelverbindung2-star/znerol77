package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.ChatFormatting;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import de.znerol.survivalhelfer.SurvivalHelfer;

/**
 * Zeichenbilder der KI ("mal mir ein Haus"): im Chat zeigen, mit Knöpfen zum Kopieren
 * und zum Senden in den Chat (Zeile für Zeile, so wie du sie selbst tippen würdest).
 */
final class Bild {
	private Bild() {
	}

	static final int MAX_ZEILEN = 16;
	static final int MAX_BREITE = 40;

	private static final List<List<String>> BILDER = new ArrayList<>();
	private static final Deque<String> SENDEN = new ArrayDeque<>();
	private static int warten;

	static void anmelden() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, kontext) -> dispatcher.register(
				ClientCommands.literal("kibild").then(ClientCommands.argument("nr", IntegerArgumentType.integer(0))
						.executes(c -> {
							senden(IntegerArgumentType.getInteger(c, "nr"));
							return 1;
						}))));
		// Lehnt der Server die Unterschrift einer Nachricht ab, nimmt er bis zum neuen Verbinden keine mehr an: Rest nicht hinterherschicken
		ClientReceiveMessageEvents.GAME.register((nachricht, leiste) -> {
			if (!SENDEN.isEmpty() && nachricht.getContents() instanceof TranslatableContents t
					&& (t.getKey().equals("chat.disabled.invalid_signature") || t.getKey().equals("chat.disabled.chain_broken"))) {
				SENDEN.clear();
				Minecraft.getInstance().execute(() -> {
					if (Minecraft.getInstance().player != null) {
						Minecraft.getInstance().player.sendSystemMessage(Component.literal(
								"Bild abgebrochen: Der Server nimmt gerade keine Nachrichten von dir an. Einmal neu verbinden, dann geht es wieder.")
								.withStyle(ChatFormatting.YELLOW));
					}
				});
			}
		});
	}

	/** Holt das Bild aus der Antwort (zwischen ``` und ```). null = kein Bild drin. */
	static Teile zerlegen(String antwort) {
		int a = antwort.indexOf("```");
		if (a < 0) {
			return null;
		}
		int zeilenStart = antwort.indexOf('\n', a);
		if (zeilenStart < 0) {
			return null;
		}
		int e = antwort.indexOf("```", zeilenStart);
		String bild = e < 0 ? antwort.substring(zeilenStart + 1) : antwort.substring(zeilenStart + 1, e);
		String nachher = e < 0 ? "" : antwort.substring(e + 3);
		List<String> zeilen = new ArrayList<>();
		for (String z : bild.split("\n", -1)) {
			z = z.replace("\t", "    ").stripTrailing();
			zeilen.add(z.length() > MAX_BREITE ? z.substring(0, MAX_BREITE) : z);
		}
		while (!zeilen.isEmpty() && zeilen.getFirst().isBlank()) {
			zeilen.removeFirst();
		}
		while (!zeilen.isEmpty() && zeilen.getLast().isBlank()) {
			zeilen.removeLast();
		}
		if (zeilen.isEmpty()) {
			return null;
		}
		// Gemeinsame Einrückung links weg
		int links = zeilen.stream().filter(z -> !z.isBlank()).mapToInt(z -> z.length() - z.stripLeading().length()).min().orElse(0);
		zeilen.replaceAll(z -> z.length() >= links ? z.substring(links) : z.strip());
		if (zeilen.size() > MAX_ZEILEN) {
			zeilen = new ArrayList<>(zeilen.subList(0, MAX_ZEILEN));
		}
		return new Teile(antwort.substring(0, a).strip(), zeilen, nachher.strip());
	}

	/** Feste Bilder für einfache Formen: die kleinen KI-Modelle malen die oft falsch. */
	record Vorlage(String name, List<String> zeilen) {
	}

	private static final java.util.Map<String, Vorlage> VORLAGEN = new java.util.LinkedHashMap<>();

	private static void vorlage(String woerter, String name, String... zeilen) {
		Vorlage v = new Vorlage(name, List.of(zeilen));
		for (String w : woerter.split(",")) {
			VORLAGEN.put(w, v);
		}
	}

	static {
		vorlage("viereck,quadrat,square", "ein Viereck",
				"##################",
				"#                #",
				"#                #",
				"#                #",
				"#                #",
				"#                #",
				"#                #",
				"#                #",
				"#                #",
				"#                #",
				"#                #",
				"##################");
		vorlage("rechteck,rectangle", "ein Rechteck",
				"############################",
				"#                          #",
				"#                          #",
				"#                          #",
				"#                          #",
				"#                          #",
				"#                          #",
				"#                          #",
				"#                          #",
				"############################");
		vorlage("dreieck,triangle", "ein Dreieck",
				"          /\\",
				"         /  \\",
				"        /    \\",
				"       /      \\",
				"      /        \\",
				"     /          \\",
				"    /            \\",
				"   /              \\",
				"  /                \\",
				" /                  \\",
				"/____________________\\");
		vorlage("kreis,circle,ball,kugel", "ein Kreis",
				"       ########",
				"    ###        ###",
				"  ##              ##",
				" #                  #",
				"#                    #",
				"#                    #",
				"#                    #",
				"#                    #",
				" #                  #",
				"  ##              ##",
				"    ###        ###",
				"       ########");
		vorlage("herz,heart", "ein Herz",
				"     ###       ###",
				"  ######### #########",
				" #####################",
				"#######################",
				"#######################",
				" #####################",
				" #####################",
				"  ###################",
				"    ###############",
				"     #############",
				"        #######",
				"           #");
		vorlage("stern,star", "ein Stern",
				"           #",
				"          ###",
				"         #####",
				"        #######",
				"#######################",
				"  ###################",
				"    ###############",
				"     #############",
				"    ######   ######",
				"   ####         ####",
				"  ##               ##");
		vorlage("haus,house,hütte,huette", "ein Haus",
				"        /\\",
				"       /  \\",
				"      /    \\",
				"     /      \\",
				"    /        \\",
				"   /          \\",
				"  /            \\",
				" /              \\",
				"/                \\",
				"##################",
				"#                #",
				"#  ###     ####  #",
				"#  # #     #  #  #",
				"#  # #     ####  #",
				"#  # #           #",
				"##################");
		vorlage("smiley,gesicht,lächeln,laecheln,lachen", "ein Smiley",
				"       ##########",
				"    #####      #####",
				"   ###            ###",
				" ###   ##      ##   ###",
				" ##    ##      ##    ##",
				"##                    ##",
				"##                    ##",
				"##                    ##",
				" ##  ##          ##  ##",
				" ###   ##########   ###",
				"   ###            ###",
				"    #####      #####",
				"       ##########");
		vorlage("creeper", "ein Creeper",
				"########################",
				"########################",
				"########################",
				"########################",
				"###      ######      ###",
				"###      ######      ###",
				"###      ######      ###",
				"###      ######      ###",
				"#########      #########",
				"#########      #########",
				"######            ######",
				"######            ######",
				"######            ######",
				"######            ######",
				"######   ######   ######",
				"######   ######   ######");
	}

	/** Passt die Frage zu einer festen Form ("mal ein Viereck")? Sonst null. */
	static Vorlage vorlageFuer(String frage) {
		String f = frage.toLowerCase(java.util.Locale.ROOT);
		if (!f.matches(".*\\b(mal|male|malen|zeichne|zeichnen|bild|draw)\\b.*")) {
			return null;
		}
		for (String w : f.split("[^\\p{L}]+")) {
			// auch "vierecks", "herzen", "kreise"
			for (var e : VORLAGEN.entrySet()) {
				if (w.equals(e.getKey()) || (w.startsWith(e.getKey()) && w.length() <= e.getKey().length() + 2)) {
					return e.getValue();
				}
			}
		}
		return null;
	}

	record Teile(String vorher, List<String> zeilen, String nachher) {
	}

	/** Zeigt das Bild im Chat, mit Knöpfen zum Kopieren und Senden. */
	static void zeigen(Minecraft mc, List<String> zeilen) {
		if (mc.player == null) {
			return;
		}
		// Eigene Schrift: wie die normale, nur ist das Leerzeichen so breit wie die anderen Zeichen
		Style schrift = Style.EMPTY.withColor(ChatFormatting.WHITE)
				.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath(SurvivalHelfer.MOD_ID, "bild")));
		for (String z : zeilen) {
			mc.player.sendSystemMessage(Component.literal(z.isEmpty() ? " " : z).withStyle(schrift));
		}
		anbieten(mc, zeilen);
	}

	/** Beim Verlassen der Welt: Der Chat ist leer, also braucht auch niemand mehr die Bilder dazu. */
	static void vergessen() {
		SENDEN.clear();
		BILDER.clear();
	}

	/** Fragt unter dem Bild, ob es in den öffentlichen Chat soll. Verschickt wird erst beim Klick. */
	static void anbieten(Minecraft mc, List<String> zeilen) {
		int nr = BILDER.size();
		BILDER.add(List.copyOf(zeilen));
		String text = String.join("\n", zeilen);
		mc.player.sendSystemMessage(Component.literal("In den öffentlichen Chat schicken? ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal("[Ja]").withStyle(s -> s.withColor(ChatFormatting.AQUA)
						.withClickEvent(new ClickEvent.RunCommand("/kibild " + nr))
						.withHoverEvent(new HoverEvent.ShowText(Component.literal(
								"Schickt " + zeilen.size() + " Zeilen nacheinander in den Chat. Die anderen sehen das Bild ohne Farben."))))
				.append(Component.literal("  "))
				.append(Component.literal("[Kopieren]").withStyle(s -> s.withColor(ChatFormatting.GREEN)
						.withClickEvent(new ClickEvent.CopyToClipboard(text))
						.withHoverEvent(new HoverEvent.ShowText(Component.literal("Bild in die Zwischenablage (z. B. für Discord)")))))));
	}

	private static void senden(int nr) {
		if (nr < 0 || nr >= BILDER.size()) {
			return;
		}
		SENDEN.clear();
		for (String z : BILDER.get(nr)) {
			// Leere Zeilen schickt Minecraft nicht; "/" oder "!" am Anfang wäre ein Befehl
			String s = z.isBlank() ? "." : z;
			if (s.startsWith("/") || s.startsWith("!")) {
				s = " " + s;
			}
			SENDEN.add(s);
		}
		warten = 0;
	}

	/** Jeden Tick: eine Zeile alle ungefähr 1 bis 1,5 Sekunden, wie beim Tippen. */
	static void tick(Minecraft mc) {
		if (SENDEN.isEmpty() || mc.player == null || mc.getConnection() == null) {
			if (mc.player == null) {
				SENDEN.clear();
			}
			return;
		}
		if (warten-- > 0) {
			return;
		}
		mc.getConnection().sendChat(SENDEN.poll());
		warten = Mensch.ticks(14, 32); // so schnell, wie man tippt
	}
}
