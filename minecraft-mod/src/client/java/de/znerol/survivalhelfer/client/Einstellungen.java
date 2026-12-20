package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.List;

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
	public static final int[] WARN_ABSTAENDE = {4, 6, 8, 12, 16};
	public static final int[] FARBEN = {0xFFFFFFFF, 0xFF55FF55, 0xFFFF5555, 0xFF55AAFF, 0xFFFFFF55, 0xFFFF77DD};

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Daten daten = new Daten();

	/** Was gespeichert wird. */
	private static final class Daten {
		int zeit;
		int fov;
		int fadenkreuz;
		int farbe;
		/** Liste der aktiven Hilfen am Bildschirmrand zeigen. */
		boolean hilfenListe = true;
		/** Angepinnte Hilfen (Favoriten im Menü). */
		List<String> angepinnt = new ArrayList<>();
		/** Wo die Anzeigen stehen: 0 = links/oben, 1 = rechts/unten. */
		float infoX = 0F;
		float infoY = 0F;
		float listeX = 1F;
		float listeY = 0F;
		/** Ausgewählte Mob-Arten (null = alle Monster). */
		List<String> mobAuswahl;
		int warnAbstand = 1;
		float radarX = 0F;
		float radarY = 0.5F;
		/** Skripte, die ausgeschaltet sind. */
		List<String> skripteAus = new ArrayList<>();
		/** Lokale KI (Ollama): Adresse und Modell (leer = erstes installiertes). */
		String kiAdresse = "http://127.0.0.1:11434";
		String kiModell = "";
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

	public static boolean hilfenListe() {
		return daten.hilfenListe;
	}

	public static void hilfenListeUmschalten() {
		daten.hilfenListe = !daten.hilfenListe;
		speichern();
	}

	public static boolean angepinnt(String id) {
		return daten.angepinnt.contains(id);
	}

	public static void anpinnenUmschalten(String id) {
		if (!daten.angepinnt.remove(id)) {
			daten.angepinnt.add(id);
		}
		speichern();
	}

	private static Set<String> mobCache;

	/** Die ausgewählten Mob-Arten (ohne "minecraft:"). */
	public static Set<String> mobAuswahl() {
		if (mobCache == null) {
			mobCache = new HashSet<>(daten.mobAuswahl != null ? daten.mobAuswahl : MobArten.monsterIds());
		}
		return mobCache;
	}

	public static void mobAuswahlSetzen(Collection<String> ids) {
		List<String> liste = new ArrayList<>(ids);
		liste.sort(null);
		daten.mobAuswahl = liste;
		mobCache = null;
		speichern();
	}

	public static int warnAbstand() {
		return WARN_ABSTAENDE[Math.floorMod(daten.warnAbstand, WARN_ABSTAENDE.length)];
	}

	public static void naechsterWarnAbstand() {
		daten.warnAbstand = Math.floorMod(daten.warnAbstand + 1, WARN_ABSTAENDE.length);
		speichern();
	}

	public static float[] radarPos() {
		return new float[] {daten.radarX, daten.radarY};
	}

	public static void radarPos(float x, float y) {
		daten.radarX = klemmen(x);
		daten.radarY = klemmen(y);
	}

	public static String kiAdresse() {
		return daten.kiAdresse == null || daten.kiAdresse.isBlank() ? "http://127.0.0.1:11434" : daten.kiAdresse.strip();
	}

	public static String kiModell() {
		return daten.kiModell == null ? "" : daten.kiModell;
	}

	public static void kiModell(String modell) {
		daten.kiModell = modell;
		speichern();
	}

	public static boolean skriptAus(String name) {
		return daten.skripteAus.contains(name);
	}

	public static void skriptUmschalten(String name) {
		if (!daten.skripteAus.remove(name)) {
			daten.skripteAus.add(name);
		}
		speichern();
	}

	public static float[] infoPos() {
		return new float[] {daten.infoX, daten.infoY};
	}

	public static float[] listePos() {
		return new float[] {daten.listeX, daten.listeY};
	}

	/** Setzt die Position einer Anzeige (Werte von 0 bis 1). Speichert noch nicht. */
	public static void infoPos(float x, float y) {
		daten.infoX = klemmen(x);
		daten.infoY = klemmen(y);
	}

	public static void listePos(float x, float y) {
		daten.listeX = klemmen(x);
		daten.listeY = klemmen(y);
	}

	public static void hudZuruecksetzen() {
		infoPos(0F, 0F);
		listePos(1F, 0F);
		radarPos(0F, 0.5F);
	}

	private static float klemmen(float wert) {
		return Float.isNaN(wert) ? 0F : Math.max(0F, Math.min(1F, wert));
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
				geladen.warnAbstand = Math.floorMod(geladen.warnAbstand, WARN_ABSTAENDE.length);
				geladen.radarX = klemmen(geladen.radarX);
				geladen.radarY = klemmen(geladen.radarY);
				if (geladen.skripteAus == null) {
					geladen.skripteAus = new ArrayList<>();
				}
				if (geladen.angepinnt == null) {
					geladen.angepinnt = new ArrayList<>();
				}
				geladen.infoX = klemmen(geladen.infoX);
				geladen.infoY = klemmen(geladen.infoY);
				geladen.listeX = klemmen(geladen.listeX);
				geladen.listeY = klemmen(geladen.listeY);
				daten = geladen;
				mobCache = null;
			}
		} catch (IOException | RuntimeException e) {
			SurvivalHelfer.LOGGER.warn("Konnte Einstellungen nicht laden", e);
		}
	}

	public static void speichern() {
		try {
			Files.createDirectories(datei().getParent());
			Files.writeString(datei(), GSON.toJson(daten));
		} catch (IOException e) {
			SurvivalHelfer.LOGGER.warn("Konnte Einstellungen nicht speichern", e);
		}
	}
}
