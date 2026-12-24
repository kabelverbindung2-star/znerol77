package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * Gespeicherte Configs: welche Hacks an sind und wie sie eingestellt sind, jede in einer eigenen Datei. Nicht dabei: die Liste der erlaubten
 * Server, das Aussehen vom Menü und die KI. Die bleiben beim Laden, wie sie sind.
 */
final class Configs {
	private static String aktiv = "";
	private static List<String> liste;

	private Configs() {
	}

	private static Path ordner() {
		return FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer-configs");
	}

	private static Path datei(String name) {
		return ordner().resolve(name + ".json");
	}

	static String aktiv() {
		return aktiv;
	}

	static List<String> alle() {
		if (liste == null) {
			liste = List.of();
			if (Files.isDirectory(ordner())) {
				try (Stream<Path> s = Files.list(ordner())) {
					liste = s.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json")).map(n -> n.substring(0, n.length() - 5)).sorted(String.CASE_INSENSITIVE_ORDER)
							.limit(20).toList();
				} catch (IOException e) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Configs nicht lesbar", e);
				}
			}
			INFO.clear();
		}
		return liste;
	}

	private static final java.util.Map<String, String> INFO = new java.util.HashMap<>();

	static String info(String name) {
		return INFO.computeIfAbsent(name, n -> {
			try {
				int an = Einstellungen.hacksIn(Files.readString(datei(n)));
				return an < 0 ? "Datei kaputt" : an + (an == 1 ? " Hack an" : " Hacks an");
			} catch (IOException e) {
				return "nicht lesbar";
			}
		});
	}

	static String neu() {
		int n = 1;
		while (Files.exists(datei("Config " + n))) {
			n++;
		}
		return speichern("Config " + n);
	}

	static String speichern(String name) {
		try {
			Files.createDirectories(ordner());
			Files.writeString(datei(name), Einstellungen.alsText());
			aktiv = name;
			liste = null;
			return "„" + name + "“ gespeichert.";
		} catch (IOException e) {
			return "Speichern ging nicht: " + e.getMessage();
		}
	}

	static String laden(Minecraft mc, String name) {
		if (HolBot.beschaeftigt()) {
			return "Der Hol-Bot arbeitet gerade. Stoppe ihn zuerst (!hol stop).";
		}
		if (mc.player != null && !Erlaubt.hier(mc)) {
			return "Auf diesem Server ist die Mod gesperrt.";
		}
		try {
			List<String> an = Einstellungen.configLaden(Files.readString(datei(name)));
			if (an == null) {
				return "„" + name + "“ ist kaputt und wurde nicht geladen.";
			}
			if (mc.player != null) {
				for (Hacks.Hack h : Hacks.ALLE) {
					if (!h.id().equals("freecam") && h.istAn() != an.contains(h.id())) {
						SurvivalHelferClient.setzen(mc, h, an.contains(h.id()), false);
					}
				}
			}
			aktiv = name;
			return "„" + name + "“ geladen.";
		} catch (IOException e) {
			return "Laden ging nicht: " + e.getMessage();
		}
	}

	static String umbenennen(String alt, String neu) {
		String n = neu.replaceAll("[^\\p{L}\\p{N} _-]", "").strip();
		if (n.isEmpty() || n.equals(alt)) {
			return "Name nicht geändert.";
		}
		if (alle().stream().anyMatch(x -> x.equalsIgnoreCase(n) && !x.equals(alt))) {
			return "„" + n + "“ gibt es schon.";
		}
		try {
			Files.move(datei(alt), datei(n));
			aktiv = aktiv.equals(alt) ? n : aktiv;
			liste = null;
			return "Heißt jetzt „" + n + "“.";
		} catch (IOException e) {
			return "Umbenennen ging nicht: " + e.getMessage();
		}
	}

	static String loeschen(String name) {
		try {
			Files.deleteIfExists(datei(name));
			aktiv = aktiv.equals(name) ? "" : aktiv;
			liste = null;
			return "„" + name + "“ gelöscht.";
		} catch (IOException e) {
			return "Löschen ging nicht: " + e.getMessage();
		}
	}

	static void ordnerOeffnen() {
		try {
			Files.createDirectories(ordner());
			net.minecraft.util.Util.getPlatform().openPath(ordner());
		} catch (IOException e) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Ordner nicht angelegt", e);
		}
		liste = null;
	}
}
