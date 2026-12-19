package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import de.znerol.survivalhelfer.SurvivalHelfer;
import net.fabricmc.loader.api.FabricLoader;

/** Einstellungen, die das Menü ändert. Werden in config/survivalhelfer.json gespeichert. */
public final class Einstellungen {
	public static final String[] ZEIT_NAMEN = {"Normal", "Immer Tag", "Immer Nacht"};
	public static final int[] FOV_WERTE = {0, 90, 100, 110, 120, 130, 140, 150};
	public static final String[] FADENKREUZ_NAMEN = {"Normal", "Kreuz", "Punkt", "Kreuz mit Lücke", "Kreis"};
	public static final String[] FARB_NAMEN = {"Weiß", "Grün", "Rot", "Blau", "Gelb", "Pink"};
	public static final int[] FARBEN = {0xFFFFFFFF, 0xFF55FF55, 0xFFFF5555, 0xFF55AAFF, 0xFFFFFF55, 0xFFFF77DD};

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Daten daten = new Daten();

	/** Was gespeichert wird. */
	private static final class Daten {
		int zeit;
		int fov;
		int fadenkreuz;
		int farbe;
	}

	private Einstellungen() {
	}

	public static int zeit() {
		return daten.zeit;
	}

	public static int fov() {
		return FOV_WERTE[daten.fov];
	}

	public static String fovName() {
		int fov = fov();
		return fov == 0 ? "Normal" : String.valueOf(fov);
	}

	public static int fadenkreuz() {
		return daten.fadenkreuz;
	}

	public static int farbe() {
		return FARBEN[daten.farbe];
	}

	public static String farbName() {
		return FARB_NAMEN[daten.farbe];
	}

	public static void naechsteZeit() {
		daten.zeit = (daten.zeit + 1) % ZEIT_NAMEN.length;
		speichern();
	}

	public static void naechsterFov() {
		daten.fov = (daten.fov + 1) % FOV_WERTE.length;
		speichern();
	}

	public static void naechstesFadenkreuz() {
		daten.fadenkreuz = (daten.fadenkreuz + 1) % FADENKREUZ_NAMEN.length;
		speichern();
	}

	public static void naechsteFarbe() {
		daten.farbe = (daten.farbe + 1) % FARBEN.length;
		speichern();
	}

	private static Path datei() {
		return FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer.json");
	}

	public static void laden() {
		Path datei = datei();
		if (!Files.exists(datei)) {
			return;
		}
		try {
			Daten geladen = GSON.fromJson(Files.readString(datei), Daten.class);
			if (geladen != null) {
				geladen.zeit = Math.floorMod(geladen.zeit, ZEIT_NAMEN.length);
				geladen.fov = Math.floorMod(geladen.fov, FOV_WERTE.length);
				geladen.fadenkreuz = Math.floorMod(geladen.fadenkreuz, FADENKREUZ_NAMEN.length);
				geladen.farbe = Math.floorMod(geladen.farbe, FARBEN.length);
				daten = geladen;
			}
		} catch (IOException | RuntimeException e) {
			SurvivalHelfer.LOGGER.warn("Konnte Einstellungen nicht laden", e);
		}
	}

	private static void speichern() {
		try {
			Files.createDirectories(datei().getParent());
			Files.writeString(datei(), GSON.toJson(daten));
		} catch (IOException e) {
			SurvivalHelfer.LOGGER.warn("Konnte Einstellungen nicht speichern", e);
		}
	}
}
