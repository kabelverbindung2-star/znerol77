package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Welche Blöcke bei X-Ray sichtbar bleiben. Standard: alle Erze, antiker Schrott und Spawner.
 * Man kann aber auch eine eigene Auswahl setzen (z. B. nur Diamanten).
 */
public final class Xray {
	private static final Map<Block, Boolean> CACHE = new ConcurrentHashMap<>();
	private static volatile Set<String> auswahl;

	/** Deutsche Wörter, die die KI oder du benutzen könntest. */
	private static final Map<String, String> WOERTER = Map.ofEntries(
			Map.entry("diamant", "diamond"), Map.entry("diamanten", "diamond"),
			Map.entry("eisen", "iron"), Map.entry("gold", "gold"), Map.entry("kohle", "coal"),
			Map.entry("kupfer", "copper"), Map.entry("smaragd", "emerald"), Map.entry("smaragde", "emerald"),
			Map.entry("lapislazuli", "lapis"), Map.entry("quarz", "quartz"), Map.entry("netherquarz", "quartz"),
			Map.entry("netherit", "ancient_debris"), Map.entry("netherite", "ancient_debris"),
			Map.entry("antiker_schrott", "ancient_debris"), Map.entry("schrott", "ancient_debris"),
			Map.entry("debris", "ancient_debris"), Map.entry("truhe", "chest"), Map.entry("truhen", "chest"),
			Map.entry("fass", "barrel"), Map.entry("faesser", "barrel"), Map.entry("fässer", "barrel"),
			Map.entry("amethyst", "amethyst"), Map.entry("obsidian", "obsidian"));

	private Xray() {
	}

	/** Erze bleiben, Lava auch (damit du nicht hineinläufst). Alles andere wird ausgeblendet. */
	public static boolean bleibtImChunk(BlockState state) {
		return sichtbar(state) || state.getFluidState().is(FluidTags.LAVA);
	}

	public static boolean sichtbar(BlockState state) {
		return CACHE.computeIfAbsent(state.getBlock(), block -> {
			String name = BuiltInRegistries.BLOCK.getKey(block).getPath();
			Set<String> eigene = eigeneAuswahl();
			return eigene != null ? eigene.contains(name) : standard(name);
		});
	}

	private static boolean standard(String name) {
		return name.endsWith("_ore")
				|| name.equals("ancient_debris")
				|| name.equals("spawner")
				|| name.equals("trial_spawner");
	}

	private static Set<String> eigeneAuswahl() {
		Set<String> a = auswahl;
		if (a == null) {
			List<String> liste = Einstellungen.xrayBloecke();
			if (liste == null) {
				return null;
			}
			a = Set.copyOf(liste);
			auswahl = a;
		}
		return a;
	}

	/** Was gerade gezeigt wird, kurz beschrieben (für Menü und KI). */
	public static String beschreibung() {
		List<String> liste = Einstellungen.xrayBloecke();
		if (liste == null) {
			return "Alle Erze";
		}
		if (liste.isEmpty()) {
			return "Nichts";
		}
		return liste.size() <= 4 ? String.join(", ", liste) : liste.size() + " Blöcke";
	}

	/** Neue Auswahl setzen (null = Standard) und die Welt neu zeichnen. */
	public static void auswahlSetzen(Minecraft mc, Collection<String> ids) {
		Einstellungen.xrayBloecke(ids);
		neuZeichnen(mc);
	}

	public static void neuZeichnen(Minecraft mc) {
		auswahl = null;
		CACHE.clear();
		if (mc.level != null) {
			mc.levelExtractor.allChanged();
		}
	}

	/** Alle Blöcke der Standard-Auswahl. */
	public static Set<String> standardBloecke() {
		Set<String> s = new HashSet<>();
		for (Block b : BuiltInRegistries.BLOCK) {
			String name = BuiltInRegistries.BLOCK.getKey(b).getPath();
			if (standard(name)) {
				s.add(name);
			}
		}
		return s;
	}

	/** Ergebnis von {@link #aufloesen}: gefundene Block-IDs und Wörter, zu denen es nichts gab. */
	public record Treffer(Set<String> bloecke, List<String> unbekannt) {
	}

	/**
	 * Macht aus Wörtern wie "Diamanten", "diamond_ore" oder "Truhe" echte Block-IDs.
	 * Bei Erzen kommen alle Varianten dazu (z. B. auch Tiefenschiefer-Diamanterz).
	 */
	public static Treffer aufloesen(Collection<String> woerter) {
		Set<String> gefunden = new LinkedHashSet<>();
		List<String> unbekannt = new ArrayList<>();
		List<String> alle = new ArrayList<>();
		for (Block b : BuiltInRegistries.BLOCK) {
			alle.add(BuiltInRegistries.BLOCK.getKey(b).getPath());
		}
		for (String roh : woerter) {
			String w = roh.toLowerCase(Locale.ROOT).strip().replace("minecraft:", "").replace(' ', '_');
			if (w.isEmpty()) {
				continue;
			}
			String kern = w;
			for (String ende : new String[] {"_ore", "_erz", "erze", "erz"}) {
				if (kern.endsWith(ende) && kern.length() > ende.length()) {
					kern = kern.substring(0, kern.length() - ende.length());
					break;
				}
			}
			kern = WOERTER.getOrDefault(kern, kern);
			if (w.equals("erz") || w.equals("erze") || w.equals("ore") || w.equals("ores")) {
				gefunden.addAll(standardBloecke());
				continue;
			}
			Set<String> diese = new LinkedHashSet<>();
			if (alle.contains(w)) {
				diese.add(w);
			}
			// Erz-Varianten (diamond → diamond_ore, deepslate_diamond_ore)
			for (String name : alle) {
				if (standard(name) && name.contains(kern)) {
					diese.add(name);
				}
			}
			// Sonst alle Blöcke, die das Wort enthalten (z. B. chest → chest, trapped_chest, ender_chest)
			if (diese.isEmpty()) {
				for (String name : alle) {
					if (name.contains(kern) && diese.size() < 64) {
						diese.add(name);
					}
				}
			}
			if (diese.isEmpty()) {
				unbekannt.add(roh);
			}
			gefunden.addAll(diese);
		}
		return new Treffer(gefunden, unbekannt);
	}
}
