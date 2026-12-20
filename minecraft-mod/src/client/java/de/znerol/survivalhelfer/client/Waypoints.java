package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import de.znerol.survivalhelfer.SurvivalHelfer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Gespeicherte Orte. Jede Welt hat ihre eigenen; sie liegen im Weltordner
 * in der Datei survivalhelfer_waypoints.json.
 */
public final class Waypoints {
	public static final class Punkt {
		public String name;
		public int x;
		public int y;
		public int z;
		public String dimension;
		public boolean aktiv;
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Type LISTEN_TYP = new TypeToken<List<Punkt>>() { }.getType();

	private static final List<Punkt> PUNKTE = new ArrayList<>();
	private static Path geladeneDatei;

	private Waypoints() {
	}

	public static List<Punkt> alle() {
		return PUNKTE;
	}

	/** Lädt die Punkte der Welt, in der du gerade bist (nur wenn sich die Welt geändert hat). */
	public static void fuerAktuelleWelt(Minecraft mc) {
		IntegratedServer server = mc.getSingleplayerServer();
		Path datei = server != null ? server.getWorldPath(LevelResource.ROOT).resolve("survivalhelfer_waypoints.json")
				: Erlaubt.hier(mc) && mc.getCurrentServer() != null
						? net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer_waypoints")
								.resolve(Einstellungen.serverAdresse(mc.getCurrentServer().ip).replaceAll("[^a-z0-9._-]", "_") + ".json")
						: null;
		if (datei == null ? geladeneDatei == null : datei.equals(geladeneDatei)) {
			return;
		}
		geladeneDatei = datei;
		PUNKTE.clear();
		if (datei == null || !Files.exists(datei)) {
			return;
		}
		try {
			List<Punkt> geladen = GSON.fromJson(Files.readString(datei), LISTEN_TYP);
			if (geladen != null) {
				for (Punkt p : geladen) {
					if (p != null && p.name != null && p.dimension != null) {
						PUNKTE.add(p);
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			SurvivalHelfer.LOGGER.warn("Konnte Waypoints nicht laden", e);
		}
	}

	public static void hinzufuegen(String name, int x, int y, int z, String dimension) {
		Punkt p = new Punkt();
		p.name = name;
		p.x = x;
		p.y = y;
		p.z = z;
		p.dimension = dimension;
		p.aktiv = true;
		PUNKTE.add(p);
		speichern();
	}

	public static void entfernen(Punkt p) {
		PUNKTE.remove(p);
		speichern();
	}

	public static void umschalten(Punkt p) {
		p.aktiv = !p.aktiv;
		speichern();
	}

	private static void speichern() {
		if (geladeneDatei == null) {
			return;
		}
		try {
			Files.createDirectories(geladeneDatei.getParent());
			Files.writeString(geladeneDatei, GSON.toJson(PUNKTE, LISTEN_TYP));
		} catch (IOException e) {
			SurvivalHelfer.LOGGER.warn("Konnte Waypoints nicht speichern", e);
		}
	}
}
