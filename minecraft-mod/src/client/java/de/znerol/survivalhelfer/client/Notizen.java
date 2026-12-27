package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Das Gedächtnis des Hol-Bots: Unterwegs merkt er sich je Welt, wo er Tiere, Felder, Heu, Melonen, Beeren und Bambus gesehen hat, und geht
 * später dorthin, statt planlos zu suchen. Ist dort nichts mehr, streicht er den Ort wieder.
 */
final class Notizen {
	static final String TIERE = "Tiere", FELD = "Feld", HEU = "Heu", MELONE = "Melonen", BEEREN = "Beeren", BAMBUS = "Bambus", DORF = "Dorf";
	private static final int MAX = 80;

	static final class Ort {
		String was, welt;
		int x, y, z;
		long zeit;

		BlockPos pos() {
			return new BlockPos(x, y, z);
		}
	}

	private static Map<String, List<Ort>> alle;
	private static boolean neu;

	private Notizen() {
	}

	private static Path datei() {
		return FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer-notizen.json");
	}

	static List<Ort> orte(Minecraft mc) {
		if (alle == null) {
			alle = new HashMap<>();
			try {
				if (Files.exists(datei())) {
					Map<String, List<Ort>> da = new Gson().fromJson(Files.readString(datei()), new TypeToken<Map<String, List<Ort>>>() {
					}.getType());
					if (da != null) {
						alle.putAll(da);
					}
				}
			} catch (IOException | JsonParseException e) {
				alle.clear(); // kaputte Datei: neu anfangen
			}
		}
		String w = Besucht.welt(mc);
		return alle.computeIfAbsent(w == null ? "?" : w, k -> new ArrayList<>());
	}

	private static String art(BlockState s) {
		return s.is(Blocks.HAY_BLOCK) ? HEU : s.is(Blocks.MELON) ? MELONE : s.is(Blocks.SWEET_BERRY_BUSH) ? BEEREN : s.is(Blocks.BAMBOO) ? BAMBUS : s.is(Blocks.BELL) ? DORF
				: s.getBlock() instanceof net.minecraft.world.level.block.CropBlock ? FELD : null;
	}

	static void merken(Minecraft mc, String was, BlockPos b) {
		String welt = mc.level.dimension().identifier().toString();
		List<Ort> l = orte(mc);
		for (Ort o : l) {
			if (o.was.equals(was) && o.welt.equals(welt) && o.pos().closerThan(b, 40)) {
				o.zeit = mc.level.getGameTime();
				if (was.equals(TIERE)) {
					o.x = b.getX(); // Tiere wandern
					o.y = b.getY();
					o.z = b.getZ();
				}
				return;
			}
		}
		Ort o = new Ort();
		o.was = was;
		o.welt = welt;
		o.x = b.getX();
		o.y = b.getY();
		o.z = b.getZ();
		o.zeit = mc.level.getGameTime();
		l.add(o);
		while (l.size() > MAX) {
			l.remove(0);
		}
		neu = true;
	}

	/** Ein Dorf merken, wenn in der Nähe noch keins gemerkt ist (die Glocke ist genauer als ein Bewohner). */
	static void dorf(Minecraft mc, BlockPos b) {
		String welt = mc.level.dimension().identifier().toString();
		if (orte(mc).stream().noneMatch(o -> o.was.equals(DORF) && o.welt.equals(welt) && o.pos().closerThan(b, 110))) {
			merken(mc, DORF, b);
		}
	}

	/** Läuft mit, solange der Bot arbeitet. */
	static void tick(Minecraft mc, LocalPlayer p) {
		if (p.tickCount % (p.isFallFlying() ? 40 : 100) != 37 || mc.level == null) {
			return;
		}
		ClientLevel level = mc.level;
		for (BlockPos b : Griff.sofort(p, 4, 60, s -> art(s) != null, Essen::oberirdisch)) {
			merken(mc, art(level.getBlockState(b)), b);
		}
		List<Entity> tiere = level.getEntities(p, p.getBoundingBox().inflate(56, 24, 56), e -> HolBot.schlachtbar(e) && Gesehen.wesen(p, e));
		if (tiere.size() >= 2) {
			merken(mc, TIERE, tiere.get(0).blockPosition());
		}
		// Dorfbewohner gesehen: da ist ein Dorf, auch wenn er die Glocke nicht sieht
		List<Entity> leute = level.getEntities(p, p.getBoundingBox().inflate(64, 24, 64), e -> e instanceof net.minecraft.world.entity.npc.villager.Villager && e.isAlive() && Gesehen.wesen(p, e));
		if (leute.size() >= 2) {
			dorf(mc, leute.get(0).blockPosition());
		}
		// Stimmt nicht mehr: streichen
		String welt = level.dimension().identifier().toString();
		neu |= orte(mc).removeIf(o -> {
			if (!o.welt.equals(welt) || o.was.equals(DORF)) {
				return false; // ein Dorf läuft nicht weg
			}
			long alt = level.getGameTime() - o.zeit;
			if (o.was.equals(TIERE)) {
				return alt > 20 * 60 * 60 || alt < 0 || alt > 0 && p.blockPosition().closerThan(o.pos(), 24);
			}
			return alt > 0 && p.blockPosition().closerThan(o.pos(), 32);
		});
		if (neu) {
			neu = false;
			try {
				Files.writeString(datei(), new Gson().toJson(alle));
			} catch (IOException e) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Notizen: konnte nicht speichern", e);
			}
		}
	}

	/** Der nächste gemerkte Ort dieser Arten, höchstens so weit weg (oder null). */
	static Ort naechster(Minecraft mc, LocalPlayer p, double weit, java.util.function.Predicate<String> was) {
		return naechster(mc, p, weit, was, false);
	}

	/** {@code nah}: auch, wenn er schon fast davor steht. */
	static Ort naechster(Minecraft mc, LocalPlayer p, double weit, java.util.function.Predicate<String> was, boolean nah) {
		Ort beste = null;
		double d = weit * weit;
		String welt = mc.level.dimension().identifier().toString();
		for (Ort o : orte(mc)) {
			double e = o.pos().distSqr(p.blockPosition());
			if (o.welt.equals(welt) && was.test(o.was) && e < d && (e > 40 * 40 || nah)) {
				d = e;
				beste = o;
			}
		}
		return beste;
	}

	/** Was er sich beim Holzholen angeschaut hat und was er damit vorhat. */
	static String plan(Minecraft mc, LocalPlayer p) {
		Ort e = naechster(mc, p, 250, w -> !w.equals(BAMBUS));
		BlockPos h = Durchspielen.naechsteHoehle(mc, p, 16, false);
		return "Ich habe mich umgeschaut. Essen: " + (e == null ? "noch nichts gesehen, ich nehme mit, was am Weg liegt" : e.was + ", " + (int) Math.sqrt(e.pos().distSqr(p.blockPosition())) + " Blöcke weg")
				+ ". Höhle: " + (h == null ? "noch keine gesehen, ich grabe mich hin" : (int) Math.sqrt(h.distSqr(p.blockPosition())) + " Blöcke weg") + ".";
	}

	static void streichen(Minecraft mc, Ort o) {
		orte(mc).remove(o);
		neu = true;
	}

	/** Für "!hol notizen". */
	static String liste(Minecraft mc, LocalPlayer p) {
		StringBuilder s = new StringBuilder();
		String welt = mc.level.dimension().identifier().toString();
		orte(mc).stream().filter(o -> o.welt.equals(welt)).sorted(java.util.Comparator.comparingDouble(o -> o.pos().distSqr(p.blockPosition()))).limit(12)
				.forEach(o -> s.append(s.isEmpty() ? "" : ", ").append(o.was).append(' ').append(o.x).append('/').append(o.z).append(" (")
						.append((int) Math.sqrt(o.pos().distSqr(p.blockPosition()))).append(" m)"));
		return s.isEmpty() ? "Ich habe mir hier noch nichts gemerkt." : "Gemerkt: " + s + ".";
	}
}
