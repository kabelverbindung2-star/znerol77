package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import de.znerol.survivalhelfer.HelferState;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

/** Merkt sich je Welt oder Server, in welchen Basen und Bauwerken du schon warst: Dorthin zeigt kein Weg und kein Pfeil mehr. */
final class Besucht {
	/** Hoechstens so viele Orte je Welt, die ältesten fallen raus. */
	private static final int MAX = 2000;

	private record Ort(String art, String dimension, int x, int y, int z) {
	}

	private static Map<String, List<Ort>> alle;
	private static int pause;

	private Besucht() {
	}

	private static Path datei() {
		return FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer-besucht.json");
	}

	/** Bei Basen ändern sich die Punkte im Namen, bei Bauwerken steht manchmal etwas dahinter: nur die Art zählt. */
	private static String art(String name) {
		return name.startsWith("Base") || name.startsWith("BASE") ? "Base" : name.startsWith("Verlies") ? "Verlies" : name;
	}

	/** So nah musst du gewesen sein (in alle Richtungen, also nicht nur oben drüber gelaufen). */
	private static double nah(String art) {
		return art.equals("Verlies") ? 7 : 14;
	}

	/** So weit darf die Mitte wandern (wenn mehr Chunks laden), damit es noch derselbe Ort ist. */
	private static double gleich(String art) {
		return art.equals("Verlies") ? 10 : art.equals("Base") ? 32 : 64;
	}

	private static String welt(Minecraft mc) {
		if (mc.getSingleplayerServer() != null) {
			Path ordner = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
			return "welt:" + ordner.getFileName();
		}
		return mc.getCurrentServer() == null ? null : "server:" + Einstellungen.serverAdresse(mc.getCurrentServer().ip);
	}

	private static List<Ort> hier(Minecraft mc) {
		if (alle == null) {
			alle = new HashMap<>();
			try {
				if (Files.exists(datei())) {
					Map<String, List<Ort>> da = new Gson().fromJson(Files.readString(datei()), new TypeToken<Map<String, List<Ort>>>() {
					}.getType());
					if (da != null) {
						da.forEach((k, v) -> alle.put(k, new ArrayList<>(v)));
					}
				}
			} catch (IOException | JsonParseException | NullPointerException e) {
				alle.clear(); // kaputte Datei: neu anfangen
			}
		}
		String w = welt(mc);
		return w == null ? new ArrayList<>() : alle.computeIfAbsent(w, k -> new ArrayList<>());
	}

	private static void speichern() {
		try {
			Path neu = datei().resolveSibling("survivalhelfer-besucht.json.neu");
			Files.writeString(neu, new Gson().toJson(alle));
			Files.move(neu, datei(), StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			// dann gilt es eben nur bis zum Beenden
		}
	}

	static void tick(Minecraft mc) {
		if (!HelferState.baseEsp || mc.player == null || mc.level == null || --pause > 0 || !Erlaubt.hier(mc)) {
			return;
		}
		pause = 10;
		for (BaseEsp.Base b : BaseEsp.basen()) {
			pruefen(mc, "Base", b.mitte());
		}
		for (BaseEsp.Struktur s : BaseEsp.sichtbareStrukturen()) {
			pruefen(mc, art(s.name()), s.mitte());
		}
	}

	private static void pruefen(Minecraft mc, String art, Vec3 ort) {
		double n = nah(art);
		if (mc.player.position().distanceToSqr(ort) > n * n || war(mc, art, ort)) {
			return;
		}
		List<Ort> da = hier(mc);
		da.add(new Ort(art, mc.level.dimension().identifier().toString(), (int) Math.floor(ort.x), (int) Math.floor(ort.y), (int) Math.floor(ort.z)));
		if (da.size() > MAX) {
			da.remove(0);
		}
		speichern();
	}

	/** Warst du dort schon? (Egal, ob das Weglassen eingeschaltet ist.) */
	private static boolean war(Minecraft mc, String name, Vec3 ort) {
		String art = art(name), dimension = mc.level.dimension().identifier().toString();
		double r = gleich(art);
		for (Ort o : hier(mc)) {
			if (art.equals(o.art()) && dimension.equals(o.dimension()) && ort.distanceToSqr(o.x() + 0.5, o.y() + 0.5, o.z() + 0.5) < r * r) {
				return true;
			}
		}
		return false;
	}

	/** Soll dieser Ort beim Weg und beim Pfeil weggelassen werden? */
	static boolean weglassen(String name, Vec3 ort) {
		Minecraft mc = Minecraft.getInstance();
		return Einstellungen.WEG_BESUCHT.an() && mc.level != null && war(mc, name, ort);
	}

	static int anzahl() {
		Minecraft mc = Minecraft.getInstance();
		return mc.level == null ? 0 : hier(mc).size();
	}

	/** Alles von dieser Welt vergessen: Wege dorthin kommen wieder. */
	static void vergessen() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null) {
			hier(mc).clear();
			speichern();
		}
	}
}
