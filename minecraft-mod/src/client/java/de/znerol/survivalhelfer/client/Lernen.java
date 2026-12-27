package de.znerol.survivalhelfer.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Der Hol-Bot lernt aus Fehlern, je Welt und über Neustarts hinweg: Woran er gestorben ist (oder fast), dort ist er danach vorsichtiger.
 * Wo er hängen bleibt oder nicht hinkommt, geht er später nicht mehr hin. Klappt es gut, wird er langsam wieder mutiger.
 * Das sind feste Regeln mit gemerkten Zahlen, keine KI.
 */
final class Lernen {
	private static final String TOD = "Tod", FEST = "fest", ZIEL = "Ziel";
	private static final int MAX = 400;
	/** So lange (Spielzeit) gilt eine Stelle: danach kann sich die Welt geändert haben. */
	private static final long TAGE = 24000L * 5;

	static final class Stelle {
		String art, welt, grund;
		int x, y, z, mal;
		long zeit;

		boolean nah(String dim, BlockPos b, int radius) {
			return welt.equals(dim) && Math.abs(b.getX() - x) <= radius && Math.abs(b.getZ() - z) <= radius && Math.abs(b.getY() - y) <= Math.max(4, radius);
		}
	}

	static final class Wissen {
		Map<String, Float> gefahr = new TreeMap<>();
		List<Stelle> stellen = new ArrayList<>();
		int tode, knapp, siege;
	}

	private static Map<String, Wissen> alle;
	private static boolean neu;
	private static String quelle;
	private static int quelleZeit;
	private static boolean totGezaehlt, knappGezaehlt;
	private static Entity gegner;

	private Lernen() {
	}

	private static Path datei() {
		return FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer-gelernt.json");
	}

	private static Wissen hier(Minecraft mc) {
		if (alle == null) {
			alle = new HashMap<>();
			try {
				if (Files.exists(datei())) {
					Map<String, Wissen> da = new Gson().fromJson(Files.readString(datei()), new TypeToken<Map<String, Wissen>>() {
					}.getType());
					if (da != null) {
						da.values().removeIf(w -> w == null || w.gefahr == null || w.stellen == null);
						alle.putAll(da);
					}
				}
			} catch (IOException | JsonParseException e) {
				alle.clear(); // kaputte Datei: neu anfangen
			}
		}
		String w = Besucht.welt(mc);
		return alle.computeIfAbsent(w == null ? "?" : w, k -> new Wissen());
	}

	private static void speichern() {
		if (!neu) {
			return;
		}
		neu = false;
		try {
			Files.writeString(datei(), new Gson().toJson(alle));
		} catch (IOException e) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Gelerntes nicht gespeichert", e);
		}
	}

	private static String dim(Minecraft mc) {
		return mc.level.dimension().identifier().toString();
	}

	private static String typ(Entity e) {
		return net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
	}

	/** Zombie, Creeper … oder fall, lava, drown, starve. null = Spieler, daraus lernt er nichts. */
	private static String grund(DamageSource s) {
		if (s == null) {
			return null;
		}
		if (s.getEntity() != null) {
			return s.getEntity() instanceof Player ? null : typ(s.getEntity());
		}
		String n = s.typeHolder().unwrapKey().map(k -> k.identifier().getPath()).orElse("");
		return switch (n) {
			case "in_fire", "on_fire", "hot_floor", "campfire" -> "fire";
			default -> n.isEmpty() || n.startsWith("generic") ? null : n;
		};
	}

	private static boolean umgebung(String g) {
		return g.equals("fall") || g.equals("lava") || g.equals("drown") || g.equals("fire");
	}

	private static String name(String g) {
		return switch (g) {
			case "fall" -> "Stürze";
			case "lava" -> "Lava";
			case "fire" -> "Feuer";
			case "drown" -> "Ertrinken";
			case "starve" -> "Hunger";
			default -> net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(net.minecraft.resources.Identifier.withDefaultNamespace(g))
					.map(t -> t.getDescription().getString()).orElse(g);
		};
	}

	/** Läuft jeden Tick mit, in dem der Bot selbst steuert. */
	static void tick(Minecraft mc, LocalPlayer p) {
		if (!Einstellungen.BOT_LERNT.an() || mc.level == null) {
			return;
		}
		if (p.hurtTime > 0 && p.hurtTime >= p.hurtDuration - 1 || !p.isAlive() && !totGezaehlt) {
			String g = grund(p.getLastDamageSource());
			if (g != null || p.getLastDamageSource() != null) {
				quelle = g;
				quelleZeit = p.tickCount;
			}
		}
		if (!p.isAlive()) {
			if (!totGezaehlt) {
				totGezaehlt = true;
				if (quelle != null && Math.abs(p.tickCount - quelleZeit) < 100) {
					Wissen w = hier(mc);
					w.tode++;
					w.gefahr.merge(quelle, 1F, (a, b) -> Math.min(3, a + b));
					stelle(mc, TOD, p.blockPosition(), quelle);
					neu = true;
				} else {
					quelle = null;
				}
				speichern();
			}
			return;
		}
		totGezaehlt = false;
		if (p.getHealth() >= 14) {
			knappGezaehlt = false;
		} else if (p.getHealth() <= 4 && !knappGezaehlt && quelle != null && Math.abs(p.tickCount - quelleZeit) < 60) {
			knappGezaehlt = true;
			Wissen w = hier(mc);
			w.knapp++;
			w.gefahr.merge(quelle, 0.5F, (a, b) -> Math.min(3, a + b));
			neu = true;
			HolBot.melden("Das war knapp (" + name(quelle) + "). Beim nächsten Mal bin ich vorsichtiger.", false);
		}
		// Kampf gut gewonnen: langsam wieder mutiger
		Entity z = BotKampf.ziel();
		if (gegner instanceof LivingEntity l && l.isDeadOrDying()) {
			if (p.getHealth() >= 12 && !(gegner instanceof Player)) {
				Wissen w = hier(mc);
				w.siege++;
				w.gefahr.computeIfPresent(typ(gegner), (k, v) -> v <= 0.1F ? null : v - 0.1F);
				neu = true;
			}
			gegner = null;
		} else if (z != null) {
			gegner = z;
		}
		if (p.tickCount % 600 == 0) {
			speichern();
		}
	}

	/** Für die Meldung nach dem Tod. */
	static String nachTod() {
		if (!Einstellungen.BOT_LERNT.an() || quelle == null || !totGezaehlt) {
			return "";
		}
		return " Gelernt: " + name(quelle) + " – " + folge(quelle) + ".";
	}

	private static String folge(String g) {
		return switch (g) {
			case "fall" -> "ich springe seltener von Klippen und meide die Stelle";
			case "lava", "fire", "drown" -> "ich mache mehr Bogen darum und meide die Stelle";
			case "starve" -> "ich nehme mehr Essen mit";
			case "creeper" -> "ich laufe früher weg";
			default -> "ich ziehe mich früher zurück";
		};
	}

	private static void stelle(Minecraft mc, String art, BlockPos b, String grund) {
		Wissen w = hier(mc);
		String d = dim(mc);
		long zeit = mc.level.getGameTime();
		w.stellen.removeIf(s -> zeit - s.zeit > TAGE || zeit < s.zeit);
		neu = true;
		for (Stelle s : w.stellen) {
			if (s.art.equals(art) && s.welt.equals(d) && (art.equals(TOD) ? s.nah(d, b, 10) && grund.equals(s.grund) : s.x == b.getX() && s.y == b.getY() && s.z == b.getZ())) {
				s.mal++;
				s.zeit = zeit;
				return;
			}
		}
		Stelle s = new Stelle();
		s.art = art;
		s.welt = d;
		s.grund = grund;
		s.x = b.getX();
		s.y = b.getY();
		s.z = b.getZ();
		s.mal = 1;
		s.zeit = zeit;
		w.stellen.add(s);
		if (w.stellen.size() > MAX) {
			w.stellen.remove(0);
		}
	}

	/** Hier blieb er auf dem Weg hängen. */
	static void hing(BlockPos b) {
		Bericht.stelle("Blieb hängen", b);
		Minecraft mc = Minecraft.getInstance();
		if (Einstellungen.BOT_LERNT.an() && mc.level != null) {
			stelle(mc, FEST, b, null);
		}
	}

	/** Diesen Block hat er nicht erreicht. */
	static void unerreicht(BlockPos b) {
		Bericht.stelle("Kam nicht an einen Block heran", b);
		Minecraft mc = Minecraft.getInstance();
		if (Einstellungen.BOT_LERNT.an() && mc.level != null) {
			stelle(mc, ZIEL, b, null);
		}
	}

	/** Ziel lieber auslassen: zweimal nicht hingekommen, oder dort ist er gestorben (Monster ziehen weiter, darum erst ab zweimal). */
	static boolean meiden(BlockPos b) {
		Minecraft mc = Minecraft.getInstance();
		if (!Einstellungen.BOT_LERNT.an() || mc.level == null) {
			return false;
		}
		String d = dim(mc);
		long zeit = mc.level.getGameTime();
		for (Stelle s : hier(mc).stellen) {
			if (Math.abs(b.getX() - s.x) > 12 || Math.abs(b.getZ() - s.z) > 12 || !s.welt.equals(d) || zeit - s.zeit > TAGE) {
				continue;
			}
			if (s.art.equals(ZIEL) ? s.mal >= 2 && s.x == b.getX() && s.y == b.getY() && s.z == b.getZ()
					: s.art.equals(TOD) && (umgebung(s.grund) ? s.nah(d, b, 4) : s.mal >= 2 && s.nah(d, b, 12))) {
				return true;
			}
		}
		return false;
	}

	/** Teure Zellen für den Wegfinder. Wird vor der Suche geholt, weil die in einem anderen Thread läuft. */
	static void wege(Map<Long, Integer> sperren) {
		Minecraft mc = Minecraft.getInstance();
		if (!Einstellungen.BOT_LERNT.an() || mc.level == null || mc.player == null) {
			return;
		}
		String d = dim(mc);
		long zeit = mc.level.getGameTime();
		for (Stelle s : hier(mc).stellen) {
			if (!s.welt.equals(d) || zeit - s.zeit > TAGE || !s.nah(d, mc.player.blockPosition(), 200)) {
				continue;
			}
			if (s.art.equals(FEST) && s.mal >= 2) {
				sperren.merge(BlockPos.asLong(s.x, s.y, s.z), Math.min(80, 20 * s.mal), Integer::sum);
			} else if (s.art.equals(TOD) && umgebung(s.grund)) {
				for (BlockPos b : BlockPos.betweenClosed(s.x - 3, s.y - 2, s.z - 3, s.x + 3, s.y + 4, s.z + 3)) {
					sperren.merge(b.asLong(), 12, Integer::sum);
				}
			}
		}
	}

	/** 0 = nichts passiert, bis 3 = schon oft daran gestorben. */
	static float gefahr(String g) {
		Minecraft mc = Minecraft.getInstance();
		return !Einstellungen.BOT_LERNT.an() || mc.level == null ? 0 : hier(mc).gefahr.getOrDefault(g, 0F);
	}

	/** So viele halbe Herzen früher zieht er sich vor diesem Monster zurück (0 bis 5). */
	static float vorsicht(Entity e) {
		return e == null ? 0 : Math.min(5, gefahr(typ(e)) * 2);
	}

	/** So viel mehr Essen will er dabeihaben. */
	static int mehrEssen() {
		return Math.round(gefahr("starve") * 6);
	}

	/** Für "!hol was hast du gelernt". */
	static String liste(Minecraft mc) {
		if (!Einstellungen.BOT_LERNT.an()) {
			return "Lernen ist aus. An machst du es im Menü beim Hol-Bot.";
		}
		Wissen w = hier(mc);
		StringBuilder s = new StringBuilder();
		w.gefahr.entrySet().stream().filter(e -> e.getValue() >= 0.3F).sorted((a, b) -> Float.compare(b.getValue(), a.getValue())).limit(6)
				.forEach(e -> s.append(s.isEmpty() ? "" : "; ").append(name(e.getKey())).append(": ").append(folge(e.getKey())));
		long hier = w.stellen.stream().filter(x -> x.art.equals(TOD) ? umgebung(x.grund) || x.mal >= 2 : x.mal >= 2).count();
		if (s.isEmpty() && hier == 0) {
			return "In dieser Welt habe ich noch nichts Schlimmes erlebt (" + w.siege + " Kämpfe gewonnen).";
		}
		return "Gelernt: " + (s.isEmpty() ? "" : s + ". ") + (hier == 0 ? "" : hier == 1 ? "1 Stelle meide ich. " : hier + " Stellen meide ich. ") + "(" + w.tode + "x gestorben, " + w.knapp
				+ "x knapp, " + w.siege + " Kämpfe gewonnen)";
	}

	static String vergessen(Minecraft mc) {
		hier(mc);
		String w = Besucht.welt(mc);
		alle.remove(w == null ? "?" : w);
		neu = true;
		speichern();
		return "Okay, ich habe alles Gelernte aus dieser Welt vergessen.";
	}
}
