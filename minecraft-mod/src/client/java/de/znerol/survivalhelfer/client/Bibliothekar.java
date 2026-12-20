package de.znerol.survivalhelfer.client;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import de.znerol.survivalhelfer.AutoBibliothekar;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Auto-Bibliothekar von der Client-Seite: Chat-Befehl, Menü und KI. */
public final class Bibliothekar {
	private static final int MAX_VERSUCHE = 500;
	private static final Map<String, String> NAMEN = new HashMap<>();

	private Bibliothekar() {
	}

	private static BlockPos blick(Minecraft mc) {
		return mc.hitResult instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK ? b.getBlockPos() : null;
	}

	/** Starten (wunsch = Verzauberung) oder stoppen (wunsch = "stop"). Wartet auf das Ergebnis: nicht auf dem Spiel-Thread aufrufen. */
	static String warten(Minecraft mc, String wunsch, int stufe) {
		IntegratedServer server = mc.getSingleplayerServer();
		if (server == null || mc.player == null) {
			return "Geht nur in der eigenen Welt.";
		}
		UUID id = mc.player.getUUID();
		BlockPos blick = mc.submit(() -> blick(mc)).join();
		String text = server.submit(() -> ausfuehren(server, id, blick, wunsch, stufe)).join();
		mc.execute(() -> zeigen(text));
		return text;
	}

	/** Ohne zu warten; das Ergebnis kommt im Chat. Auf dem Spiel-Thread aufrufen. */
	static void starten(Minecraft mc, String wunsch, int stufe) {
		IntegratedServer server = mc.getSingleplayerServer();
		if (server == null || mc.player == null) {
			zeigen("Geht nur in deiner eigenen Welt.");
			return;
		}
		UUID id = mc.player.getUUID();
		BlockPos blick = blick(mc);
		server.submit(() -> ausfuehren(server, id, blick, wunsch, stufe)).thenAccept(text -> mc.execute(() -> zeigen(text)));
	}

	private static String ausfuehren(IntegratedServer server, UUID id, BlockPos blick, String wunsch, int stufe) {
		String w = wunsch.strip().toLowerCase(java.util.Locale.ROOT);
		if (w.equals("stop") || w.equals("stopp") || w.equals("aus")) {
			return AutoBibliothekar.stoppen(server, null);
		}
		return AutoBibliothekar.starten(server, id, blick, wunsch, stufe, MAX_VERSUCHE);
	}

	private static void zeigen(String text) {
		Skripte.nachricht(Component.literal("[Bibliothekar] ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal(text).withStyle(ChatFormatting.YELLOW)));
	}

	/** Für die Menü-Kachel: an = starten mit der eingestellten Verzauberung, aus = stoppen. */
	static void umschalten(Minecraft mc) {
		starten(mc, AutoBibliothekar.laeuft() ? "stop" : Einstellungen.bibliothekarZiel(), 0);
	}

	/** Deutscher Name der eingestellten Verzauberung (für das Menü). */
	static String zielName() {
		String id = Einstellungen.bibliothekarZiel();
		IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
		if (server == null) {
			return id;
		}
		return NAMEN.computeIfAbsent(id, i -> AutoBibliothekar.nameVon(server, i));
	}

	/** "!bibliothekar Reparatur", "!bibliothekar Effizienz 5", "!bibliothekar stop". */
	public static boolean chat(String nachricht) {
		String n = nachricht.strip();
		String rest = null;
		for (String befehl : new String[] {"!bibliothekar", "!bib"}) {
			if (n.regionMatches(true, 0, befehl, 0, befehl.length())
					&& (n.length() == befehl.length() || n.charAt(befehl.length()) == ' ')) {
				rest = n.substring(befehl.length()).strip();
				break;
			}
		}
		if (rest == null) {
			return true;
		}
		Minecraft mc = Minecraft.getInstance();
		if (rest.isEmpty()) {
			zeigen("Schau auf das Lesepult und schreib z. B. !bibliothekar Reparatur oder !bibliothekar Effizienz 5. Stoppen: !bibliothekar stop");
			return false;
		}
		starten(mc, rest, 0);
		return false;
	}
}
