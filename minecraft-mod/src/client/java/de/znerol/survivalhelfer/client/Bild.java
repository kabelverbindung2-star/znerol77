package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.ChatFormatting;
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

	record Teile(String vorher, List<String> zeilen, String nachher) {
	}

	/** Zeigt das Bild im Chat, mit Knöpfen zum Kopieren und Senden. */
	static void zeigen(Minecraft mc, List<String> zeilen) {
		if (mc.player == null) {
			return;
		}
		int nr = BILDER.size();
		BILDER.add(List.copyOf(zeilen));
		// Eigene Schrift: wie die normale, nur ist das Leerzeichen so breit wie die anderen Zeichen
		Style schrift = Style.EMPTY.withColor(ChatFormatting.WHITE)
				.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath(SurvivalHelfer.MOD_ID, "bild")));
		for (String z : zeilen) {
			mc.player.sendSystemMessage(Component.literal(z.isEmpty() ? " " : z).withStyle(schrift));
		}
		String text = String.join("\n", zeilen);
		mc.player.sendSystemMessage(Component.literal("[Kopieren]").withStyle(s -> s.withColor(ChatFormatting.GREEN)
						.withClickEvent(new ClickEvent.CopyToClipboard(text))
						.withHoverEvent(new HoverEvent.ShowText(Component.literal("Bild in die Zwischenablage (z. B. für Discord)"))))
				.append(Component.literal("  "))
				.append(Component.literal("[In Chat senden]").withStyle(s -> s.withColor(ChatFormatting.AQUA)
						.withClickEvent(new ClickEvent.RunCommand("/kibild " + nr))
						.withHoverEvent(new HoverEvent.ShowText(Component.literal(
								"Schickt das Bild Zeile für Zeile in den Chat. Andere sehen es mit normalen Leerzeichen, "
										+ "darum kann es bei ihnen etwas schief aussehen."))))));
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
