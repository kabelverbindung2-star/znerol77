package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

/**
 * Base-ESP (seit 1.37.0): sucht in den geladenen Chunks nach Zeichen, dass dort jemand gebaut hat, und markiert
 * diese Stellen. Jeder Chunk bekommt Punkte für Dinge, die Spieler aufstellen (Shulker, Betten, Öfen, Schienen, Beton,
 * Äcker, Gemälde …). Natürliche Bauwerke (Dorf, Verlies, Mine, Stronghold …) erkennt er an ihren typischen Blöcken und
 * zählt sie nicht als Base, außer es gibt dort klare Spieler-Zeichen. Der Mod liest nur, was dein Spiel sowieso schon
 * geladen hat, und schickt nichts an den Server. Auf Servern mit Anti-X-Ray (verschleiert Blöcke unter der Erde) findet
 * er vergrabene Basen erst, wenn du näher kommst.
 */
public final class BaseEsp {
	/** Eine gefundene Base: Mitte, Punkte, was gefunden wurde, und die einzelnen Blöcke. */
	record Base(ChunkPos chunk, Vec3 mitte, int punkte, String inhalt, List<BlockPos> bloecke, double stark, Map<String, Integer> was) {
	}

	/** Ein erkanntes natürliches Bauwerk (Trial Chamber, Dorf, Ruined Portal …): zählt nicht als Base. */
	record Struktur(String name, Vec3 mitte, int punkte, boolean sicher) {
	}

	/** Was in einem Chunk gezählt wurde (für die Pie-Chart). */
	record Stat(Map<String, Integer> dinge, double punkte, double stark, String bauwerk) {
	}

	private static Stat letzte;

	/** Einen Chunk zählen (ohne ihn als Base zu merken). */
	static Stat statistik(ClientLevel level, LevelChunk chunk) {
		letzte = null;
		pruefen(level, chunk);
		return letzte;
	}

	private static final Map<String, String> ART_NAMEN = Map.ofEntries(Map.entry("kupfer", "Kupfer/Tuff"), Map.entry("stadt", "Sculk"),
			Map.entry("endportal", "Endportal-Rahmen"), Map.entry("stronghold", "Silberfisch-Steine"), Map.entry("steinziegel", "Steinziegel"), Map.entry("prismarin", "Prismarin"),
			Map.entry("purpur", "Purpur"), Map.entry("verdaechtig", "Seltsamer Kies/Sand"), Map.entry("netherrack", "Netherrack"),
			Map.entry("magma_block", "Magma"), Map.entry("gold_block", "Goldblock"), Map.entry("cobweb", "Spinnweben"),
			Map.entry("rail", "Schienen"), Map.entry("nether_bricks", "Netherziegel"), Map.entry("gilded_blackstone", "Vergoldeter Schwarzstein"),
			Map.entry("polished_blackstone_bricks", "Schwarzsteinziegel"), Map.entry("tnt", "TNT"), Map.entry("mossy_cobblestone", "Bemooster Bruchstein"),
			Map.entry("tripwire_hook", "Stolperdraht-Haken"), Map.entry("lagerfeuer", "Lagerfeuer"), Map.entry("dirt_path", "Trampelpfad"), Map.entry("hay_block", "Heu"),
			Map.entry("iron_bars", "Gitter"), Map.entry("bell", "Glocke"), Map.entry("trial_spawner", "Trial-Spawner"),
			Map.entry("vault", "Tresor"), Map.entry("mob_spawner", "Spawner"), Map.entry("villager", "Dorfbewohner"),
			Map.entry("iron_golem", "Eisengolem"), Map.entry("pillager", "Plünderer"), Map.entry("drachenkopf", "Drachenkopf"));

	/**
	 * Was ein Block bedeutet. {@code art}: Erkennungszeichen für natürliche Bauwerke; {@code punkte}/{@code hoechstens}:
	 * Zeichen für Spieler; {@code sicher}: kommt in keinem natürlichen Bauwerk vor; {@code name}: Sammelname für die Anzeige;
	 * {@code ort}: sein Platz zählt für die Mitte (Massenware wie Netherrack nicht).
	 */
	private static final class Merkmal {
		String art;
		double punkte;
		int hoechstens;
		boolean sicher;
		String name;
		boolean ort = true;
	}

	private static final Map<Block, Merkmal> MERKMALE = new HashMap<>();
	private static final Map<Long, Struktur> STRUKTUREN = new HashMap<>();
	/** Was sicher von Spielern kommt, mit Punkten – ist davon genug da, ist es trotz Bauwerk eine Base. */
	private static final Map<String, Double> STARK = Map.ofEntries(Map.entry("Shulker", 8.0), Map.entry("Endertruhe", 6.0),
			Map.entry("Leuchtfeuer", 15.0), Map.entry("Schild", 3.0), Map.entry("Trichter", 3.0), Map.entry("Rahmen", 2.0),
			Map.entry("Rüstungsständer", 3.0), Map.entry("Endkristall", 4.0), Map.entry("zahmes Tier", 2.0),
			Map.entry("Tier mit Namen", 2.0), Map.entry("Crafter", 4.0), Map.entry("Aquisitor", 6.0), Map.entry("Zaubertisch", 6.0),
			Map.entry("Jukebox", 3.0), Map.entry("Regal", 2.0), Map.entry("Gemälde", 2.0), Map.entry("Trichterlore", 3.0),
			Map.entry("Truhenboot", 3.0), Map.entry("Kupfergolem", 3.0), Map.entry("Leine", 2.0));

	private static final Map<Long, Base> GEFUNDEN = new HashMap<>();
	private static final Set<Long> GEMELDET = new HashSet<>();
	private static List<Long> warteschlange = new ArrayList<>();
	private static ClientLevel letzteWelt;

	private static Merkmal merkmal(Block b) {
		return MERKMALE.computeIfAbsent(b, k -> new Merkmal());
	}

	private static void spieler(String id, double punkte, int hoechstens, boolean sicher, String name) {
		Block b = BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(id));
		if (b != Blocks.AIR) {
			Merkmal m = merkmal(b);
			m.punkte = punkte;
			m.hoechstens = hoechstens;
			m.sicher = sicher;
			m.name = name;
		}
	}

	static {
		for (Block b : BuiltInRegistries.BLOCK) {
			String id = BuiltInRegistries.BLOCK.getKey(b).getPath();
			String art = id.contains("copper") && !id.contains("ore") && !id.startsWith("raw_") ? "kupfer"
					: id.startsWith("tuff_brick") || id.equals("chiseled_tuff") || id.equals("chiseled_tuff_bricks") ? "kupfer"
					: id.equals("sculk_shrieker") || id.equals("sculk_catalyst") || id.equals("reinforced_deepslate") ? "stadt"
					: id.equals("deepslate_bricks") || id.equals("deepslate_tiles") || id.equals("deepslate_tile_stairs") ? "tiefziegel"
					: id.equals("end_portal_frame") ? "endportal" : id.startsWith("infested_") && id.contains("brick") ? "stronghold"
					: id.equals("stone_bricks") || id.equals("mossy_stone_bricks") || id.equals("cracked_stone_bricks") ? "steinziegel"
					: id.equals("prismarine") || id.equals("prismarine_bricks") || id.equals("dark_prismarine") ? "prismarin"
					: id.equals("purpur_block") || id.equals("purpur_pillar") ? "purpur"
					: id.equals("suspicious_gravel") || id.equals("suspicious_sand") ? "verdaechtig"
					: id.equals("mud_bricks") || id.equals("mud_brick_stairs") ? "lehmziegel"
					: id.endsWith("_terracotta") && !id.contains("glazed") && !id.equals("orange_terracotta") ? "keramik"
					: id.endsWith("_trapdoor") && !id.startsWith("iron") ? "falltuer"
					: id.endsWith("campfire") ? "lagerfeuer" : id.endsWith("_wool") ? "wolle"
					: id.endsWith("_planks") ? id.equals("birch_planks") || id.equals("dark_oak_planks") ? id : "bretter"
					: switch (id) {
						case "water", "crying_obsidian", "obsidian", "netherrack", "magma_block", "gold_block", "nether_portal", "cobweb", "rail",
								"nether_bricks", "gilded_blackstone", "polished_blackstone_bricks", "tnt", "mossy_cobblestone",
								"tripwire_hook", "dirt_path", "hay_block", "iron_bars", "cauldron", "potted_red_mushroom", "snow_block",
								"white_carpet", "dark_oak_log", "cobblestone", "orange_terracotta", "cut_sandstone" -> id;
						case "dragon_head", "dragon_wall_head" -> "drachenkopf";
						default -> null;
					};
			if (art != null) {
				Merkmal m = merkmal(b);
				m.art = art;
				m.ort = !Set.of("water", "netherrack", "magma_block", "obsidian", "snow_block", "cobblestone", "bretter", "birch_planks", "dark_oak_planks",
						"dark_oak_log", "falltuer", "cut_sandstone", "orange_terracotta", "keramik", "white_carpet", "wolle").contains(art);
			}
			// Dinge, die nur Spieler bauen
			if (b instanceof AnvilBlock) {
				spieler(id, 5, 2, !id.equals("damaged_anvil"), "Amboss");
			} else if (id.endsWith("_concrete")) {
				spieler(id, 0.3, 30, true, "Beton");
			} else if (id.endsWith("_glazed_terracotta")) {
				spieler(id, 0.3, 20, false, "Glasierte Keramik");
			} else if (id.endsWith("_bed")) {
				spieler(id, 0.35, 6, false, "Bett"); // zwei Hälften
			} else if (id.matches("(bamboo|cherry|mangrove|crimson|warped|pale_oak)_planks")) {
				spieler(id, 0.2, 25, true, "Besonderes Holz");
			} else if (id.endsWith("_planks")) {
				spieler(id, 0.04, 60, false, "Bretter");
			} else if (id.endsWith("_stained_glass")) {
				spieler(id, 0.2, 15, false, "Glas");
			} else if (id.equals("player_head") || id.equals("player_wall_head")) {
				spieler(id, 4, 3, true, "Spielerkopf");
			} else if (id.endsWith("copper_chest")) {
				spieler(id, 1.5, 6, true, "Kupfertruhe");
			} else if (id.endsWith("lightning_rod")) {
				spieler(id, 2, 2, true, "Blitzableiter");
			}
		}
		spieler("nether_portal", 4, 1, false, "Netherportal");
		spieler("observer", 1, 8, true, "Beobachter");
		spieler("piston", 0.6, 8, true, "Kolben");
		spieler("sticky_piston", 0.6, 8, false, "Kolben");
		spieler("comparator", 1, 4, false, "Komparator");
		spieler("repeater", 0.7, 6, false, "Verstärker");
		spieler("redstone_wire", 0.1, 20, false, "Redstone");
		spieler("redstone_lamp", 0.3, 4, false, "Redstone-Lampe");
		spieler("daylight_detector", 2, 3, true, "Tageslichtsensor");
		spieler("note_block", 1, 3, false, "Notenblock");
		spieler("powered_rail", 0.7, 8, true, "Antriebsschiene");
		spieler("detector_rail", 1, 4, true, "Sensorschiene");
		spieler("activator_rail", 1, 4, true, "Aktivierungsschiene");
		spieler("target", 2, 2, false, "Zielblock");
		spieler("slime_block", 1, 6, true, "Schleimblock");
		spieler("honey_block", 1, 6, true, "Honigblock");
		spieler("tinted_glass", 1, 4, true, "Getöntes Glas");
		spieler("glass", 0.2, 15, false, "Glas");
		spieler("crafting_table", 1, 3, false, "Werkbank");
		spieler("grindstone", 0.5, 2, false, "Schleifstein");
		spieler("smithing_table", 0.5, 2, false, "Schmiedetisch");
		spieler("stonecutter", 0.5, 2, false, "Steinsäge");
		spieler("bookshelf", 0.15, 20, false, "Bücherregal");
		spieler("obsidian", 0.05, 40, false, "Obsidian");
		spieler("respawn_anchor", 6, 1, true, "Seelenanker");
		spieler("lodestone", 5, 1, true, "Leitstein");
		spieler("scaffolding", 0.3, 10, true, "Gerüst");
		spieler("iron_block", 2, 4, true, "Eisenblock");
		spieler("emerald_block", 2, 4, true, "Smaragdblock");
		spieler("diamond_block", 2, 4, false, "Diamantblock");
		spieler("netherite_block", 8, 4, true, "Netheritblock");
		spieler("dried_kelp_block", 1, 4, true, "Seetangblock");
		spieler("honeycomb_block", 1, 4, true, "Wabenblock");
		spieler("cake", 3, 1, true, "Kuchen");
		spieler("beehive", 2, 3, true, "Bienenstock");
		spieler("smooth_stone", 0.1, 20, false, "Glatter Stein");
		spieler("quartz_block", 0.2, 20, false, "Quarz");
		spieler("cobblestone", 0.02, 150, false, "Bruchstein");
		spieler("cobbled_deepslate", 0.02, 150, false, "Bruchtiefenschiefer");
		spieler("farmland", 0.2, 30, false, "Acker");
		spieler("torch", 0.1, 15, false, "Fackel");
		spieler("wall_torch", 0.1, 15, false, "Fackel");
		spieler("soul_torch", 0.3, 10, true, "Seelenfackel");
		spieler("soul_wall_torch", 0.3, 10, true, "Seelenfackel");
	}

	private BaseEsp() {
	}

	/** Punkte für einen Block mit Block-Entity (Kiste, Ofen, Schild …). Negativ: natürliches Bauwerk. */
	private static double punkte(BlockEntity be, Map<String, Integer> was) {
		String id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()).getPath();
		return switch (id) {
			case "shulker_box" -> zaehle(was, "Shulker", 8);
			case "ender_chest" -> zaehle(was, "Endertruhe", 6);
			case "beacon" -> zaehle(was, "Leuchtfeuer", 15);
			case "enchanting_table" -> zaehle(was, "Zaubertisch", 6);
			case "brewing_stand" -> zaehle(was, "Braustand", 4);
			case "sign", "hanging_sign" -> zaehle(was, "Schild", 3);
			case "hopper" -> zaehle(was, "Trichter", 3);
			case "banner" -> zaehle(was, "Banner", 3);
			case "jukebox" -> zaehle(was, "Jukebox", 3);
			case "crafter" -> zaehle(was, "Crafter", 4);
			case "conduit" -> zaehle(was, "Aquisitor", 6);
			case "barrel" -> zaehle(was, "Kiste", 2.5); // Fässer gibt es kaum von Natur aus
			case "chest", "trapped_chest" -> BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).getPath().contains("copper") ? 0
					: zaehle(was, "Kiste", be.getBlockState().getValue(net.minecraft.world.level.block.ChestBlock.TYPE)
							== net.minecraft.world.level.block.state.properties.ChestType.SINGLE ? 1.5 : 2); // Doppeltruhe: fast immer ein Spieler; Kupfertruhen zählt die Block-Tabelle
			case "furnace", "blast_furnace", "smoker" -> zaehle(was, "Ofen", 1);
			case "shelf" -> zaehle(was, "Regal", 2);
			case "copper_golem_statue" -> zaehle(was, "Kupfergolem", 3);
			case "dispenser", "dropper" -> zaehle(was, "Werfer", 1);
			case "decorated_pot", "chiseled_bookshelf" -> zaehle(was, "Deko", 1);
			case "mob_spawner", "trial_spawner", "vault" -> zaehle(was, "Spawner (natürlich)", -8);
			case "lectern", "bell" -> zaehle(was, "Dorf", -1);
			default -> 0;
		};
	}

	/** Wie oft dieselbe Sache höchstens zählt (sonst machen z. B. 6 Banner einer Plünderer-Wache eine "Base"). */
	private static final Map<String, Integer> HOECHSTENS = Map.of("Banner", 2, "Schild", 5, "Kiste", 12, "Ofen", 4, "Regal", 4,
			"Werfer", 3, "Trichter", 6, "Rahmen", 6, "zahmes Tier", 3, "Tier mit Namen", 3);

	private static double zaehle(Map<String, Integer> was, String name, double p) {
		int n = was.merge(name, 1, Integer::sum);
		return n > HOECHSTENS.getOrDefault(name, 99) ? 0.0001 : p;
	}

	/** Wann ein Chunk zuletzt geprüft wurde (in Ticks). */
	private static final Map<Long, Integer> GEPRUEFT = new HashMap<>();
	private static int tick;
	private static long hierVorher = Long.MIN_VALUE;

	private static void vergessen(ClientLevel level) {
		GEFUNDEN.clear();
		GEMELDET.clear();
		GEMELDET_ORTE.clear();
		STRUKTUREN.clear();
		GEPRUEFT.clear();
		warteschlange.clear();
		gruppenCache = List.of();
		strukturenCache = List.of();
		letzteWelt = level;
	}

	/**
	 * Jeden Tick ein paar Chunks prüfen, höchstens 2 ms lang (damit es nicht ruckelt). Neue Chunks kommen zuerst dran, die
	 * nahen vor den fernen; schon geprüfte nur ab und zu wieder. Läufst oder fliegst du weiter, wird die Liste gleich neu gemacht.
	 */
	static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		LocalPlayer p = mc.player;
		if (level != letzteWelt) {
			vergessen(level);
		}
		if (!HelferState.baseEsp || level == null || p == null || !Erlaubt.hier(mc)) {
			return;
		}
		tick++;
		int cx = p.blockPosition().getX() >> 4, cz = p.blockPosition().getZ() >> 4;
		long hier = ChunkPos.pack(cx, cz);
		if (hier != hierVorher || tick % 20 == 0) {
			hierVorher = hier;
			listeMachen(mc, level, cx, cz);
		}
		long ende = System.nanoTime() + 2_000_000L;
		while (!warteschlange.isEmpty() && System.nanoTime() < ende) {
			long k = warteschlange.remove(warteschlange.size() - 1);
			LevelChunk chunk = level.getChunkSource().getChunk(ChunkPos.getX(k), ChunkPos.getZ(k), ChunkStatus.FULL, false);
			if (chunk == null) {
				continue;
			}
			GEPRUEFT.put(k, tick);
			Base b = pruefen(level, chunk);
			if (b == null || Haus.gehoert(BlockPos.containing(b.mitte()))) { // das selbst gebaute Haus ist keine fremde Base
				GEFUNDEN.remove(k);
			} else {
				GEFUNDEN.put(k, b);
			}
		}
		// Im Chat melden: nur zusammengefasste Basen mit genug Punkten, jede Gegend einmal
		if (Einstellungen.BASE_MELDEN.an() && tick % 20 == 0) {
			for (Base b : gruppen()) {
				if (!GEMELDET.contains(b.chunk().pack()) && nachbarnGeprueft(level, b)) {
					GEMELDET.add(b.chunk().pack());
					if (schonGemeldetNah(b)) {
						continue;
					}
					GEMELDET_ORTE.add(b.mitte());
					String sorte = sorte(b);
					p.sendSystemMessage(Component.literal("[Base-ESP] Mögliche Base" + (sorte.isEmpty() ? "" : " (" + sorte + ")") + " bei "
							+ (int) b.mitte().x + " " + (int) b.mitte().y + " " + (int) b.mitte().z + " ("
							+ (int) Math.sqrt(b.mitte().distanceToSqr(p.position())) + " m): " + b.inhalt()).withStyle(ChatFormatting.LIGHT_PURPLE));
				}
			}
		}
	}

	private static void listeMachen(Minecraft mc, ClientLevel level, int cx, int cz) {
		int weite = mc.options.getEffectiveRenderDistance();
		warteschlange.clear();
		Map<Long, Integer> rang = new HashMap<>();
		for (int x = cx - weite; x <= cx + weite; x++) {
			for (int z = cz - weite; z <= cz + weite; z++) {
				long k = ChunkPos.pack(x, z);
				Integer wann = GEPRUEFT.get(k);
				int weit = Math.max(Math.abs(x - cx), Math.abs(z - cz));
				if (wann != null && tick - wann < (weit <= 3 ? 40 : 200)) {
					continue; // gerade erst geprüft
				}
				if (level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) != null) {
					warteschlange.add(k);
					rang.put(k, weit + (wann == null ? 0 : 1000));
				}
			}
		}
		warteschlange.sort(java.util.Comparator.comparingInt((Long k) -> -rang.get(k))); // von hinten abgearbeitet
		// Weg damit, was nicht mehr geladen ist
		GEPRUEFT.keySet().removeIf(k -> level.getChunkSource().getChunk(ChunkPos.getX(k), ChunkPos.getZ(k), ChunkStatus.FULL, false) == null);
		GEFUNDEN.keySet().removeIf(k -> !GEPRUEFT.containsKey(k));
		STRUKTUREN.keySet().removeIf(k -> !GEPRUEFT.containsKey(k));
	}

	/** Erst melden, wenn drumherum alles angeschaut ist – sonst wird der Rand von einem Dorf kurz als Base gemeldet. */
	private static boolean nachbarnGeprueft(ClientLevel level, Base b) {
		ChunkPos c = b.chunk();
		for (int x = c.x() - 3; x <= c.x() + 3; x++) {
			for (int z = c.z() - 3; z <= c.z() + 3; z++) {
				// Wenig gefunden und daneben ist noch nicht alles geladen: abwarten
				if (!GEPRUEFT.containsKey(ChunkPos.pack(x, z)) && (b.stark() < 6 || level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) != null)) {
					return false;
				}
			}
		}
		return true;
	}

	/** So weit (in Chunks) reicht ein Bauwerk um einen Chunk, in dem es sicher erkannt wurde. */
	private static int reicht(String name) {
		return name.startsWith("Dorf") || name.startsWith("Trial") || name.startsWith("Stronghold") || name.startsWith("Antike") ? 3
				: name.startsWith("Waldanwesen") || name.startsWith("Netherfestung") || name.startsWith("Bastion") || name.startsWith("Endstadt")
				|| name.startsWith("Ozeanmonument") || name.startsWith("Pfadruine") || name.startsWith("Mine") ? 2 : 1;
	}

	/** Gehört dieser Fund nur zu einem Bauwerk nebenan? Nicht bei einem Kistenlager und nicht bei klaren Spieler-Zeichen. */
	private static boolean gehoertZuBauwerk(Base b) {
		boolean lager = b.was().getOrDefault("Kiste", 0) >= 4; // nur im Waldanwesen stehen von Natur aus so viele Kisten
		if (b.stark() >= Math.max(Einstellungen.BASE_PUNKTE.wert(), 12)) {
			return false;
		}
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				Struktur s = STRUKTUREN.get(ChunkPos.pack(b.chunk().x() + dx, b.chunk().z() + dz));
				if (s != null && !immerZeigen(s.name()) && (!lager || s.name().equals("Waldanwesen")) && Math.max(Math.abs(dx), Math.abs(dz)) <= reicht(s.name())
						&& Math.abs(s.mitte().y - b.mitte().y) <= (reicht(s.name()) == 3 ? 24 : 14)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Was für eine Base ist das? Leer, wenn es sich nicht sagen lässt. */
	static String sorte(Base b) {
		Map<String, Integer> w = b.was();
		int redstone = w.getOrDefault("Beobachter", 0) + w.getOrDefault("Kolben", 0) + w.getOrDefault("Komparator", 0) + w.getOrDefault("Verstärker", 0)
				+ w.getOrDefault("Trichter", 0);
		boolean wohnen = w.containsKey("Bett") && (w.containsKey("Ofen") || w.containsKey("Kiste"));
		return w.getOrDefault("Kiste", 0) + w.getOrDefault("Shulker", 0) + w.getOrDefault("Kupfertruhe", 0) >= 8 ? "Lager"
				: redstone >= 8 ? "Redstone-Anlage" : wohnen ? "Haus" : w.getOrDefault("Acker", 0) >= 15 ? "Feld"
				: w.containsKey("Netherportal") ? "Portal" : "";
	}

	static void verpasstTick(Minecraft mc) {
		if (HelferState.baseEsp && mc.level != null && Erlaubt.hier(mc)) {
			verpasstPruefen(mc);
		}
	}

	private static Base pruefen(ClientLevel level, LevelChunk chunk) {
		Map<String, Integer> was = new LinkedHashMap<>();
		List<BlockPos> bloecke = new ArrayList<>();
		double punkte = 0;
		double sx = 0, sy = 0, sz = 0;
		int n = 0;
		Map<String, Integer> arten = new HashMap<>();
		double ay = 0, ax = 0, az = 0;
		int an = 0;
		for (BlockEntity be : chunk.getBlockEntities().values()) {
			String beId = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()).getPath();
			if (beId.equals("bell") || beId.equals("trial_spawner") || beId.equals("vault") || beId.equals("mob_spawner")) {
				arten.merge(beId, 1, Integer::sum);
				if (be instanceof net.minecraft.world.level.block.entity.SpawnerBlockEntity sp) {
					// Höhlenspinnen-Spawner gibt es nur in Minen; Verliese haben Zombie, Skelett oder Spinne
					Entity mob = sp.getSpawner().getOrCreateDisplayEntity(level, be.getBlockPos());
					if (mob != null) {
						String typ = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
						arten.merge("spawner_" + typ, 1, Integer::sum);
					}
				}
				ay += be.getBlockPos().getY();
				ax += be.getBlockPos().getX();
				az += be.getBlockPos().getZ();
				an++;
			}
			if (beId.equals("chest") && be.getBlockState().hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)
					&& be.getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)) {
				arten.merge("wasserkiste", 1, Integer::sum); // Kiste unter Wasser: Schiffswrack oder Ozean-Ruine
			}
			if (beId.equals("chest") && (be.getBlockPos().getX() & 15) == 9 && (be.getBlockPos().getZ() & 15) == 9 && imSand(level, be.getBlockPos())) {
				arten.merge("schatz", 1, Integer::sum); // vergrabener Schatz liegt immer bei Chunk-Block 9/9, im Sand
			}
			double pk = punkte(be, was);
			if (pk == 0) {
				continue;
			}
			punkte += pk;
			if (pk > 0) {
				BlockPos pos = be.getBlockPos();
				bloecke.add(pos);
				sx += pos.getX();
				sy += pos.getY();
				sz += pos.getZ();
				n++;
			}
		}
		Map<String, Integer> dingeBE = new HashMap<>(was);
		// Blöcke ohne Block-Entity (Amboss, Beton, Redstone, Bretter …): erst je Abschnitt zählen, nur bei Bedarf Orte suchen
		Map<Block, Integer> anzahl = new HashMap<>();
		Map<String, Integer> gezaehlt = new HashMap<>();
		Map<String, double[]> haufen = new LinkedHashMap<>(); // Kleinkram: {Punkte, Summe x, y, z, Zahl}
		double starkBloecke = 0;
		LevelChunkSection[] abschnitte = chunk.getSections();
		int[] suchen = new int[1];
		for (int s = 0; s < abschnitte.length; s++) {
			LevelChunkSection sec = abschnitte[s];
			if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(st -> MERKMALE.containsKey(st.getBlock()))) {
				continue;
			}
			suchen[0] = 0;
			sec.getStates().count((st, c) -> {
				Merkmal m = MERKMALE.get(st.getBlock());
				if (m != null && c > 0) {
					anzahl.merge(st.getBlock(), c, Integer::sum);
					if (m.art != null) {
						arten.merge(m.art, c, Integer::sum);
					}
					if (m.punkte > 0 && m.name != null || m.art != null && m.ort) {
						suchen[0] += c;
					}
				}
			});
			int y0 = chunk.getSectionYFromSectionIndex(s) << 4;
			for (int i = 0; i < 4096 && suchen[0] > 0; i++) {
				int x = i & 15, z = i >> 4 & 15, y = i >> 8;
				Merkmal m = MERKMALE.get(sec.getBlockState(x, y, z).getBlock());
				if (m == null || !(m.punkte > 0 && m.name != null || m.art != null && m.ort)) {
					continue;
				}
				suchen[0]--;
				BlockPos pos = new BlockPos(chunk.getPos().getMinBlockX() + x, y0 + y, chunk.getPos().getMinBlockZ() + z);
				if (m.art != null && m.ort) {
					ay += pos.getY();
					ax += pos.getX();
					az += pos.getZ();
					an++;
				}
				if (m.punkte > 0 && m.name != null && gezaehlt.merge(m.name, 1, Integer::sum) <= m.hoechstens) {
					punkte += m.punkte;
					starkBloecke += m.sicher ? m.punkte : 0;
					if (m.punkte >= 1) {
						bloecke.add(pos);
						sx += pos.getX();
						sy += pos.getY();
						sz += pos.getZ();
						n++;
					} else {
						double[] h = haufen.computeIfAbsent(m.name, k -> new double[5]);
						h[0] += m.punkte;
						h[1] += pos.getX();
						h[2] += pos.getY();
						h[3] += pos.getZ();
						h[4]++;
					}
				}
			}
		}
		// Viel vom gleichen Kleinkram ist auch ein Ort (Betonbau, Feld, Schienen); Fackeln, Holz und Bruchstein allein nicht
		for (Map.Entry<String, double[]> e : haufen.entrySet()) {
			double[] h = e.getValue();
			if (h[0] >= 2 && !Set.of("Fackel", "Bretter", "Bruchstein", "Bruchtiefenschiefer", "Glatter Stein", "Obsidian").contains(e.getKey())) {
				sx += h[1] / h[4];
				sy += h[2] / h[4];
				sz += h[3] / h[4];
				n++;
			}
		}
		gezaehlt.forEach((name, c) -> {
			int zahl = name.equals("Bett") ? (c + 1) / 2 : c;
			if (name.equals("Bett") || c >= 8 || !haufen.containsKey(name)) {
				was.merge(name, zahl, Integer::sum);
			}
		});
		// Viele Kisten auf einem Haufen: Lager
		if (was.getOrDefault("Kiste", 0) >= 4) {
			punkte += 4;
		}
		// Dinge, die Spieler aufstellen (über der Erde, auch mit Anti-X-Ray sichtbar)
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(minX, level.getMinY(), minZ, minX + 16, level.getMaxY(), minZ + 16);
		Map<String, Integer> vorEntities = new HashMap<>(was);
		for (Entity e : level.getEntities((Entity) null, box, e -> !(e instanceof Player))) {
			String typ = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
			if (typ.equals("villager") || typ.equals("iron_golem") || typ.equals("pillager") || typ.equals("chest_minecart") || typ.equals("witch")) {
				arten.merge(typ, 1, Integer::sum);
			}
			double pk = e instanceof ItemFrame ? zaehle(was, "Rahmen", 2)
					: e instanceof ArmorStand ? zaehle(was, "Rüstungsständer", 3)
					: e instanceof EndCrystal ? zaehle(was, "Endkristall", 4)
					: e instanceof net.minecraft.world.entity.decoration.painting.Painting ? zaehle(was, "Gemälde", 2)
					: e instanceof net.minecraft.world.entity.decoration.LeashFenceKnotEntity ? zaehle(was, "Leine", 2)
					: e instanceof net.minecraft.world.entity.vehicle.minecart.MinecartHopper ? zaehle(was, "Trichterlore", 3)
					: e instanceof net.minecraft.world.entity.vehicle.boat.AbstractChestBoat ? zaehle(was, "Truhenboot", 3)
					: e instanceof net.minecraft.world.entity.animal.golem.CopperGolem ? zaehle(was, "Kupfergolem", 3)
					: e instanceof TamableAnimal t && t.isTame() ? zaehle(was, "zahmes Tier", 2)
					: e instanceof net.minecraft.world.entity.animal.equine.AbstractHorse h && h.isTamed() ? zaehle(was, "zahmes Tier", 2)
					: e.hasCustomName() ? zaehle(was, "Tier mit Namen", 2) : 0;
			if (pk > 0) {
				punkte += pk;
				sx += e.getX();
				sy += e.getY();
				sz += e.getZ();
				n++;
			}
		}
		// Natürliches Bauwerk? Dann zählt es nur als Base, wenn klare Spieler-Zeichen da sind.
		long schluessel = chunk.getPos().pack();
		double bauY = an > 0 ? ay / an : Double.NaN;
		String bauwerk = bauwerk(arten, was, bauY, n > 0 ? sy / n : Double.NaN);
		if (bauwerk != null && bauwerk.startsWith("Verlies (Spawner")) {
			boolean randFehlt = false; // Nachbar-Chunk noch nicht da: dort könnte der Spawner stehen
			for (int d = 0; d < 9; d++) {
				randFehlt |= level.getChunkSource().getChunk(chunk.getPos().x() + d % 3 - 1, chunk.getPos().z() + d / 3 - 1, ChunkStatus.FULL, false) == null;
			}
			boolean oben = false; // Kiste (fast) an der Oberfläche: ein Haus mit Findling daneben, kein Verlies
			for (BlockPos b : bloecke) {
				oben |= level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, b.getX(), b.getZ()) - b.getY() < 5;
			}
			if (oben) {
				bauwerk = null;
			} else if (randFehlt || spawnerNah(level, bloecke)) {
				bauwerk = "Verlies"; // Spawner steht im Nachbar-Chunk (Verlies auf der Chunk-Grenze)
			}
		}
		boolean sicher = bauwerk != null;
		// Spieler-Sachen weit über/unter dem Bauwerk (z. B. Kisten an der Oberfläche über einer Stronghold): gehören nicht dazu
		if (bauwerk != null && n > 0 && !Double.isNaN(bauY) && Math.abs(sy / n - bauY) > (reicht(bauwerk) == 3 ? 24 : 14)) {
			bauwerk = null;
			sicher = false;
		}
		// Bretter und Bruchstein allein sind Minen und Verliese: nur mit etwas Wohnlichem dabei zählen sie
		if (!was.containsKey("Bett") && !was.containsKey("Ofen") && !was.containsKey("Werkbank") && !was.containsKey("Glas")) {
			for (String name : List.of("Bretter", "Bruchstein", "Bruchtiefenschiefer", "Glatter Stein", "Fackel")) {
				punkte -= haufen.containsKey(name) ? haufen.get(name)[0] : 0;
			}
		}
		if (bauwerk == null) {
			// Spawner in oder unter einer Base ist kein Abzug
			punkte += 8 * was.getOrDefault("Spawner (natürlich)", 0) + was.getOrDefault("Dorf", 0);
		}
		double stark = starkBloecke;
		for (Map.Entry<String, Integer> e : was.entrySet()) {
			stark += STARK.getOrDefault(e.getKey(), 0.0) * Math.min(e.getValue(), HOECHSTENS.getOrDefault(e.getKey(), 99));
		}
		{
			// Für die Pie-Chart: alles Auffällige mit Namen zählen
			Map<String, Integer> dinge = new HashMap<>(dingeBE);
			anzahl.forEach((b, c) -> {
				if (MERKMALE.get(b).name == null) {
					return;
				}
				// Holz, Bruchstein und Fackeln würden sonst fast den ganzen Kreis füllen
				if (!Set.of("Bretter", "Bruchstein", "Bruchtiefenschiefer", "Glatter Stein", "Fackel").contains(MERKMALE.get(b).name)) {
					dinge.merge(MERKMALE.get(b).name, c, Integer::sum);
				}
			});
			was.forEach((k, c) -> {
				int neu = c - vorEntities.getOrDefault(k, 0);
				if (neu > 0) {
					dinge.merge(k, neu, Integer::sum);
				}
			});
			arten.forEach((k, c) -> {
				String name = ART_NAMEN.get(k);
				if (name != null) {
					dinge.merge(name, c, Integer::sum);
				}
			});
			double st = stark;
			if (bauwerk != null && bauwerk.startsWith("Endstadt")) {
				st -= Math.min(was.getOrDefault("Endertruhe", 0), 1) * 6 + Math.min(was.getOrDefault("Rahmen", 0), 1) * 2;
			}
			letzte = new Stat(dinge, punkte, st, bauwerk);
		}
		if (bauwerk != null && bauwerk.startsWith("Endstadt")) {
			stark -= Math.min(was.getOrDefault("Endertruhe", 0), 1) * 6 + Math.min(was.getOrDefault("Rahmen", 0), 1) * 2; // Endschiff
		}
		// In einem Bauwerk braucht es deutliche Spieler-Zeichen (mind. 12 sichere Punkte), sonst ist es nur das Bauwerk
		if (bauwerk != null && stark < Math.max(Einstellungen.BASE_PUNKTE.wert(), 12)) {
			// Mitte der typischen Blöcke (Spawner, Kupfer …) – genau genug, um einen Weg hin zu suchen
			Vec3 mitte = an > 0 ? new Vec3(ax / an + 0.5, ay / an + 0.5, az / an + 0.5)
					: n > 0 ? new Vec3(sx / n + 0.5, sy / n + 0.5, sz / n + 0.5)
					: new Vec3(chunk.getPos().getMiddleBlockX(), 64, chunk.getPos().getMiddleBlockZ());
			// unsicher: nur vom Nachbar-Chunk geschlossen, oder es sind auch ein paar Spieler-Zeichen da
			STRUKTUREN.put(schluessel, new Struktur(bauwerk, mitte, (int) Math.round(punkte), sicher && stark < (bauwerk.startsWith("Trial") ? 12 : 6)));
			return null;
		}
		STRUKTUREN.remove(schluessel);
		// Teil einer Base: schon wenig reicht (Kisten liegen oft über zwei Chunks verteilt); ob es zusammen genug ist,
		// entscheidet gruppen()
		if (punkte < Math.min(1.5, Einstellungen.BASE_PUNKTE.wert()) || n == 0) {
			return null;
		}
		was.keySet().removeIf(name -> name.startsWith("Spawner") || name.equals("Dorf"));
		return new Base(chunk.getPos(), mitte(bloecke, new Vec3(sx / n, sy / n + 0.5, sz / n)), (int) Math.round(punkte),
				inhalt(was, bauwerk), bloecke, stark, was);
	}

	/** „12x Kiste, 3x Ofen“ – das Wichtigste zuerst, höchstens 7 Sachen. */
	private static String inhalt(Map<String, Integer> was, String bauwerk) {
		List<Map.Entry<String, Integer>> l = new ArrayList<>(was.entrySet());
		boolean mehr = l.size() > 1;
		l.removeIf(e -> mehr && Set.of("Bretter", "Bruchstein", "Bruchtiefenschiefer", "Fackel", "Glatter Stein", "Obsidian").contains(e.getKey()));
		l.sort(java.util.Comparator.comparingDouble(e -> -(STARK.getOrDefault(e.getKey(), e.getKey().equals("Kiste") ? 1.5 : 0.1)
				* Math.min(e.getValue(), 12))));
		StringBuilder b = new StringBuilder(bauwerk != null ? "in " + bauwerk + ": " : "");
		for (int i = 0; i < Math.min(7, l.size()); i++) {
			b.append(i == 0 ? "" : ", ").append(l.get(i).getValue()).append("x ").append(l.get(i).getKey());
		}
		return b.append(l.size() > 7 ? " …" : "").toString();
	}

	/** Welches natürliche Bauwerk ist das? null = keins erkannt. */
	/** Mobs, die zu einer Base gehören: Dorfbewohner, Eisengolem, gezähmte, benannte, angeleinte Tiere. */
	private static void mobsZeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font, Base b) {
		double r = Einstellungen.BASE_RADIUS.wert() + 16;
		Set<String> beschriftet = new HashSet<>();
		int n = 0;
		for (Entity e : mc.level.getEntities((Entity) null, new AABB(b.mitte(), b.mitte()).inflate(r, 24, r), e -> !(e instanceof Player))) {
			String name = baseMob(e);
			if (name == null || n++ > 40) {
				continue;
			}
			int farbe = e instanceof net.minecraft.world.entity.npc.villager.AbstractVillager ? 0xFF55DD55
					: e instanceof net.minecraft.world.entity.animal.golem.IronGolem ? 0xFFDDDDDD : 0xFF66CCFF;
			HelferHud.kastenRahmen(g, mc, weich(mc, e), farbe);
			if (beschriftet.add(name)) {
				double[] s = HelferHud.projizieren(g, mc, new Vec3(e.getX(), e.getBoundingBox().maxY + 0.3, e.getZ()));
				if (s != null) {
					HelferHud.kleinText(g, font, name, s[0], s[1], farbe);
				}
			}
		}
	}

	/** Der Kasten eines Mobs dort, wo er in diesem Bild gerade gezeichnet wird (sonst ruckelt er hinterher). */
	static AABB weich(Minecraft mc, Entity e) {
		return e.getBoundingBox().move(e.getPosition(mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)).subtract(e.position()));
	}

	private static String baseMob(Entity e) {
		if (e instanceof net.minecraft.world.entity.npc.villager.AbstractVillager) {
			return e instanceof net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader ? null : "Dorfbewohner";
		}
		if (e instanceof net.minecraft.world.entity.animal.golem.IronGolem) {
			return "Eisengolem";
		}
		if (e instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame()) {
			return "Gezähmt: " + e.getType().getDescription().getString();
		}
		if (e instanceof net.minecraft.world.entity.animal.equine.AbstractHorse h && h.isTamed()) {
			return "Gezähmt: " + e.getType().getDescription().getString();
		}
		if (e instanceof net.minecraft.world.entity.Mob m && (m.isLeashed() || m.hasCustomName())) {
			return m.hasCustomName() ? "„" + m.getCustomName().getString() + "“" : "Angeleint: " + e.getType().getDescription().getString();
		}
		if (e instanceof net.minecraft.world.entity.decoration.ArmorStand) {
			return "Rüstungsständer";
		}
		return null;
	}

	/** Mitte der verdächtigen Blöcke selbst (auf ihrer Höhe), damit die Markierung nicht darüber schwebt. */
	private static Vec3 mitte(List<BlockPos> bloecke, Vec3 sonst) {
		if (bloecke.isEmpty()) {
			return sonst;
		}
		double x = 0, y = 0, z = 0;
		for (BlockPos p : bloecke) {
			x += p.getX();
			y += p.getY();
			z += p.getZ();
		}
		int n = bloecke.size();
		return new Vec3(x / n + 0.5, y / n + 0.5, z / n + 0.5);
	}

	/** Steht in bis zu 7 Blöcken um eine der Kisten ein Spawner? */
	private static boolean spawnerNah(ClientLevel level, List<BlockPos> bloecke) {
		for (BlockPos k : bloecke) {
			if (!level.getBlockState(k).is(net.minecraft.world.level.block.Blocks.CHEST)) {
				continue;
			}
			for (BlockPos p : BlockPos.betweenClosed(k.offset(-7, -4, -7), k.offset(7, 4, 7))) {
				if (level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.SPAWNER)) {
					return true;
				}
			}
		}
		return false;
	}

	private static List<Struktur> strukturenCache = List.of();
	private static long strukturenZeit;

	/** Bauwerke, die angezeigt werden (höchstens alle 0,5 s neu berechnet). */
	static List<Struktur> sichtbareStrukturen() {
		long jetzt = System.currentTimeMillis();
		if (jetzt - strukturenZeit > 500) {
			strukturenZeit = jetzt;
			strukturenCache = strukturenRechnen();
		}
		return strukturenCache;
	}

	/** Minen, Portale und Ozean-Ruinen gibt es überall – die nur zeigen, wenn dort etwas zu holen ist oder du es angehakt hast. */
	private static boolean unwichtig(Struktur s) {
		return (s.name().startsWith("Mine") || s.name().startsWith("Ruined Portal") || s.name().startsWith("Ozean-Ruine"))
				&& s.punkte() < Einstellungen.BASE_PUNKTE.wert() && !BaseWeg.zielAn(s.name());
	}

	/** Ein Bauwerk geht über viele Chunks: gleiche Art in der Nähe wird ein Schild, an dem Stück, das am meisten in der Mitte liegt. */
	private static List<Struktur> strukturenRechnen() {
		List<Struktur> alle = new ArrayList<>(STRUKTUREN.values());
		alle.removeIf(BaseEsp::unwichtig);
		List<Struktur> schilder = new ArrayList<>();
		boolean[] weg = new boolean[alle.size()];
		for (int i = 0; i < alle.size(); i++) {
			if (weg[i]) {
				continue;
			}
			weg[i] = true;
			String name = alle.get(i).name();
			double r = immerZeigen(name) ? 12 : reicht(name) * 16 + 8;
			List<Struktur> teile = new ArrayList<>(List.of(alle.get(i)));
			for (int t = 0; t < teile.size(); t++) { // wächst, solange Nachbarn dazukommen
				for (int j = 0; j < alle.size(); j++) {
					if (!weg[j] && alle.get(j).name().equals(name)
							&& Math.hypot(alle.get(j).mitte().x - teile.get(t).mitte().x, alle.get(j).mitte().z - teile.get(t).mitte().z) <= r) {
						weg[j] = true;
						teile.add(alle.get(j));
					}
				}
			}
			double x = 0, y = 0, z = 0;
			int punkte = 0;
			boolean sicher = true;
			for (Struktur s : teile) {
				x += s.mitte().x / teile.size();
				y += s.mitte().y / teile.size();
				z += s.mitte().z / teile.size();
				punkte += s.punkte();
				sicher &= s.sicher();
			}
			Vec3 mitte = new Vec3(x, y, z);
			teile.sort(java.util.Comparator.comparingDouble(s -> s.mitte().distanceToSqr(mitte)));
			schilder.add(new Struktur(name, teile.get(0).mitte(), punkte, sicher));
		}
		return schilder;
	}

	/** Mindestens 2 der 6 Nachbarn sind Sand, Sandstein oder Kies. */
	private static boolean imSand(ClientLevel level, BlockPos pos) {
		int sand = 0;
		for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
			String id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos.relative(d)).getBlock()).getPath();
			if (id.equals("sand") || id.equals("red_sand") || id.endsWith("sandstone") || id.equals("gravel")) {
				sand++;
			}
		}
		return sand >= 2;
	}

	/** Diese Bauwerke werden immer angezeigt (auch mit wenigen Punkten). */
	private static boolean immerZeigen(String name) {
		return name.startsWith("Vergrabener Schatz") || name.startsWith("Verlies");
	}

	private static String bauwerk(Map<String, Integer> a, Map<String, Integer> was, double hoehe, double fundHoehe) {
		java.util.function.ToIntFunction<String> z = k -> a.getOrDefault(k, 0);
		if (z.applyAsInt("schatz") > 0 && was.getOrDefault("Kiste", 0) == 1) {
			return "Vergrabener Schatz";
		}
		int bretter = z.applyAsInt("bretter") + z.applyAsInt("birch_planks") + z.applyAsInt("dark_oak_planks");
		int kistenZahl = was.getOrDefault("Kiste", 0);
		boolean wohnt = was.containsKey("Bett") || was.containsKey("Ofen") || was.containsKey("Werkbank") || was.containsKey("Glas");
		boolean holzBau = !wohnt && fundHoehe > 35 && z.applyAsInt("mob_spawner") + z.applyAsInt("cobweb") + z.applyAsInt("dirt_path") + z.applyAsInt("bell") == 0;
		if (holzBau && (kistenZahl <= 3 && z.applyAsInt("wasserkiste") > 0 && bretter >= 15
				|| kistenZahl > 0 && !was.containsKey("Fackel") && (kistenZahl <= 4 && bretter >= 60 && z.applyAsInt("falltuer") >= 1
				|| kistenZahl <= 3 && fundHoehe < 64 && bretter >= 40 && z.applyAsInt("water") >= 100))) {
			return "Schiffswrack";
		}
		if (z.applyAsInt("wasserkiste") > 0 && kistenZahl <= 3) {
			return "Ozean-Ruine";
		}
		if (z.applyAsInt("trial_spawner") + z.applyAsInt("vault") > 0 || z.applyAsInt("kupfer") >= 25) {
			return "Trial Chamber";
		}
		if (z.applyAsInt("stadt") >= 2 && z.applyAsInt("tiefziegel") >= 5 || z.applyAsInt("tiefziegel") >= 120 && hoehe < -20) {
			return "Antike Stadt";
		}
		if (z.applyAsInt("stronghold") > 0 && kistenZahl <= 1 && was.containsKey("Braustand")) {
			return "Iglu"; // Keller mit Braustand und Dorfbewohner
		}
		if (z.applyAsInt("endportal") > 0 || z.applyAsInt("steinziegel") >= 80 && (z.applyAsInt("stronghold") > 0
				|| z.applyAsInt("steinziegel") >= 150 && z.applyAsInt("iron_bars") >= 2)) {
			return "Stronghold";
		}
		if (z.applyAsInt("nether_portal") == 0 && (z.applyAsInt("crying_obsidian") > 0 || z.applyAsInt("obsidian") >= 3
				&& (z.applyAsInt("netherrack") >= 4 && z.applyAsInt("netherrack") < 400 || z.applyAsInt("gold_block") > 0
				|| z.applyAsInt("steinziegel") + z.applyAsInt("polished_blackstone_bricks") >= 5))
				&& was.getOrDefault("Kiste", 0) <= 1) {
			return "Ruined Portal";
		}
		if (kistenZahl <= 1 && (z.applyAsInt("lehmziegel") >= 40 || z.applyAsInt("verdaechtig") > 0
				&& (z.applyAsInt("lehmziegel") > 0 || z.applyAsInt("keramik") + z.applyAsInt("orange_terracotta") >= 10 && z.applyAsInt("cut_sandstone") == 0))) {
			return "Pfadruine";
		}
		if (z.applyAsInt("tnt") >= 5 && z.applyAsInt("cut_sandstone") >= 10 || z.applyAsInt("cut_sandstone") >= 40 && z.applyAsInt("orange_terracotta") >= 4 && kistenZahl <= 4) {
			return "Wüstentempel";
		}
		if (z.applyAsInt("tripwire_hook") >= 2 && z.applyAsInt("mossy_cobblestone") >= 10) {
			return "Dschungeltempel";
		}
		if (z.applyAsInt("prismarin") >= 40) {
			return "Ozeanmonument";
		}
		// Außenposten und Waldanwesen: Schwarzeiche + Birke, der Außenposten mit bemoostem Bruchstein
		if (z.applyAsInt("birch_planks") >= 20 && z.applyAsInt("dark_oak_planks") + z.applyAsInt("dark_oak_log") >= 30 && (kistenZahl <= 3 || z.applyAsInt("birch_planks") >= 100)) {
			if (z.applyAsInt("mossy_cobblestone") >= 5 && kistenZahl <= 3) {
				return "Plünderer-Außenposten";
			}
			if (z.applyAsInt("dark_oak_log") >= 5 && z.applyAsInt("cobblestone") >= 10) {
				return "Waldanwesen";
			}
		}
		if (z.applyAsInt("potted_red_mushroom") > 0 && z.applyAsInt("cauldron") > 0 && kistenZahl == 0) {
			return "Hexenhütte";
		}
		if (z.applyAsInt("snow_block") >= 15 && z.applyAsInt("white_carpet") >= 2 && was.containsKey("Ofen") && was.containsKey("Bett")
				&& kistenZahl <= 1 && !was.containsKey("Zaubertisch")) {
			return "Iglu";
		}
		// Zeltlager (aus Datapacks und Struktur-Mods): Bett oder Zelt am Lagerfeuer oder Trampelpfad, aber nichts zum Arbeiten.
		// Wer wirklich dort wohnt, hat eine Werkbank, einen Ofen, Fackeln oder mehr Kisten.
		if (kistenZahl <= 3 && z.applyAsInt("bell") + z.applyAsInt("villager") + z.applyAsInt("iron_golem") + z.applyAsInt("pillager") == 0
				&& !was.containsKey("Ofen") && !was.containsKey("Werkbank") && !was.containsKey("Glas") && !was.containsKey("Fackel")
				&& !was.containsKey("Acker") && STARK.keySet().stream().noneMatch(was::containsKey)
				&& (z.applyAsInt("lagerfeuer") > 0 && (was.containsKey("Bett") || z.applyAsInt("wolle") >= 8 || z.applyAsInt("dirt_path") >= 3)
				|| was.containsKey("Bett") && z.applyAsInt("dirt_path") >= 3)) {
			return "Zeltlager";
		}
		// Golem/Dorfbewohner allein reichen nur bei wenigen Kisten (Eisenfarm, Handelshalle in einer Base sind keine Dörfer)
		boolean wenigKisten = was.getOrDefault("Kiste", 0) <= 3;
		if (z.applyAsInt("bell") > 0 || wenigKisten && (z.applyAsInt("iron_golem") > 0 && (z.applyAsInt("dirt_path") > 0 || was.containsKey("Bett")) || z.applyAsInt("villager") >= 2
				|| z.applyAsInt("villager") > 0 && was.getOrDefault("Bett", 0) > 0) || wenigKisten && z.applyAsInt("dirt_path") >= 12) {
			return "Dorf";
		}
		if (z.applyAsInt("pillager") > 0) {
			return "Plünderer-Außenposten";
		}
		if (z.applyAsInt("cobweb") >= 4 && z.applyAsInt("rail") >= 3 || z.applyAsInt("cobweb") > 0 && (z.applyAsInt("rail") >= 6 || bretter >= 15 && hoehe < 55)
				|| z.applyAsInt("chest_minecart") > 0 && z.applyAsInt("rail") >= 2) {
			return "Mine";
		}
		if (z.applyAsInt("mob_spawner") > 0 && z.applyAsInt("nether_bricks") >= 10) {
			return "Netherfestung";
		}
		if (z.applyAsInt("mob_spawner") > 0 && z.applyAsInt("polished_blackstone_bricks") >= 10) {
			return "Bastion";
		}
		if (z.applyAsInt("spawner_silverfish") > 0) {
			return "Stronghold";
		}
		if (z.applyAsInt("mob_spawner") > 0 && kistenZahl <= 3) { // mit vielen Kisten: Spawner-Farm von Spielern
			return z.applyAsInt("cobweb") >= 2 || z.applyAsInt("spawner_cave_spider") > 0 || z.applyAsInt("rail") >= 2 ? "Mine" : "Verlies";
		}
		// Verlies-Form (bemooster Bruchstein + 1–2 Kisten), aber kein Spawner: jemand hat ihn abgebaut
		int kisten = was.getOrDefault("Kiste", 0);
		if (z.applyAsInt("mossy_cobblestone") >= 8 && kisten >= 1 && kisten <= 2 && z.applyAsInt("cobblestone") >= 5
				&& z.applyAsInt("steinziegel") < 5 && z.applyAsInt("dirt_path") == 0 && !wohnt && bretter < 20) {
			return "Verlies (Spawner abgebaut?)";
		}
		if (z.applyAsInt("nether_bricks") >= 40) {
			return "Netherfestung";
		}
		if (z.applyAsInt("gilded_blackstone") > 0 || z.applyAsInt("polished_blackstone_bricks") >= 40) {
			return "Bastion";
		}
		if (z.applyAsInt("purpur") >= 30 || z.applyAsInt("drachenkopf") > 0) {
			return z.applyAsInt("drachenkopf") > 0 || was.getOrDefault("Rahmen", 0) > 0 ? "Endstadt mit Schiff (Elytra?)" : "Endstadt";
		}
		if (z.applyAsInt("verdaechtig") >= 1) {
			return hoehe >= 63 ? "Wüstenbrunnen" : "Ozean-Ruine";
		}
		return null;
	}

	/** Markierungen: ein großes Schild je Base, nah dran auch die einzelnen Blöcke. */
	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font) {
		if (!HelferState.baseEsp || mc.player == null) {
			return;
		}
		Vec3 ich = mc.player.position();
		if (Einstellungen.BASE_STRUKTUREN.an() && !HolBot.ruhe()) {
			// je Bauwerk nur ein Schild (das nächste Stück), grau
			// Nur Bauwerke, die sonst als Base gezählt hätten (sonst ist alles voll mit Minen und Verliesen);
			// gleiche Art im Umkreis von 64 Blöcken = ein Bauwerk, ein Schild
			List<Struktur> schilder = sichtbareStrukturen();
			Struktur nah = null;
			for (Struktur s : schilder) {
				int sf = s.name().startsWith("Vergrabener") ? 0xFFFFD700 : s.name().startsWith("Verlies") ? 0xFF55CCCC
						: s.sicher() ? 0xFFAAAAAA : 0xFFDDCC88;
				if (BaseWeg.istZiel(s.mitte())) {
					// das Weg-Schild zeigt es schon
				} else if (s.mitte().distanceToSqr(ich) > 100 * 100 || HelferHud.einfach() && Besucht.weglassen(s.name(), s.mitte())) {
					HelferHud.schildKlein(g, mc, font, s.mitte(), sf, s.name()); // weit weg: nur klein, sonst wird es zu voll
				} else {
					HelferHud.schild(g, mc, font, s.mitte(), sf, immerZeigen(s.name()) || s.sicher() ? s.name() : s.name() + " · Spieler-Spuren?",
							(int) Math.sqrt(s.mitte().distanceToSqr(ich)) + " m" + (Besucht.weglassen(s.name(), s.mitte()) ? " · besucht" : s.sicher() && !immerZeigen(s.name()) ? " · keine Base" : ""));
				}
				if (Besucht.weglassen(s.name(), s.mitte())) {
					continue; // da warst du schon: kein Pfeil
				}
				if (nah == null || s.mitte().distanceToSqr(ich) < nah.mitte().distanceToSqr(ich)) {
					nah = s;
				}
			}
			if (nah != null && Esp.pfeil("bauwerke")) {
				HelferHud.pfeil(g, mc, font, nah.mitte(), nah.sicher() ? 0xFFAAAAAA : 0xFFDDCC88,
						nah.name() + " " + (int) Math.sqrt(nah.mitte().distanceToSqr(ich)) + "m", 3);
			}
		}
		Base naechste = null;
		for (Base b : gruppen()) {
			int farbe = farbe(b);
			String zusatz = sorte(b).isEmpty() ? "" : " · " + sorte(b);
			if (HelferHud.einfach() && Besucht.weglassen("Base", b.mitte())) {
				HelferHud.schildKlein(g, mc, font, b.mitte(), farbe, "Base · besucht");
			} else if (!BaseWeg.istZiel(b.mitte())) HelferHud.schild(g, mc, font, b.mitte(), farbe, b.punkte() >= Math.max(Einstellungen.BASE_PUNKTE.wert() * 2, 25) ? "BASE" + zusatz : "Base?" + zusatz,
					(int) Math.sqrt(b.mitte().distanceToSqr(ich)) + " m · " + b.punkte() + " Punkte" + (Besucht.weglassen("Base", b.mitte()) ? " · besucht" : ""));
			boolean war = Besucht.weglassen("Base", b.mitte());
			if (!war && (naechste == null || b.mitte().distanceToSqr(ich) < naechste.mitte().distanceToSqr(ich))) {
				naechste = b;
			}
			if (b.mitte().distanceToSqr(ich) < 64 * 64) {
				mobsZeichnen(g, mc, font, b);
				// die verdächtigen Blöcke umranden (die nächsten 24), jede Sorte einmal mit Namen
				List<BlockPos> nah = new ArrayList<>(b.bloecke());
				nah.sort(java.util.Comparator.comparingDouble(pos -> pos.distToCenterSqr(ich)));
				Set<String> beschriftet = new HashSet<>();
				for (int i = 0; i < Math.min(24, nah.size()); i++) {
					BlockPos pos = nah.get(i);
					net.minecraft.world.level.block.Block block = mc.level.getBlockState(pos).getBlock();
					if (HelferState.truhenEsp && (block instanceof net.minecraft.world.level.block.ChestBlock
							|| block instanceof net.minecraft.world.level.block.BarrelBlock || block instanceof net.minecraft.world.level.block.EnderChestBlock
							|| block instanceof net.minecraft.world.level.block.ShulkerBoxBlock)) {
						continue; // zeigt schon das Truhen-ESP
					}
					int bf = HelferHud.blockFarbe(block);
					HelferHud.blockRahmen(g, mc, pos, bf);
					String name = block.getName().getString();
					if (beschriftet.add(name) && pos.distToCenterSqr(ich) < 40 * 40) {
						HelferHud.blockName(g, mc, pos, name, bf);
					}
				}
			}
		}
		if (naechste != null && Esp.pfeil("base_esp")) {
			HelferHud.pfeil(g, mc, font, naechste.mitte(), farbe(naechste),
					(int) Math.sqrt(naechste.mitte().distanceToSqr(ich)) + " m", 0);
		}
		verpasstZeichnen(g, mc, font);
	}

	// ---------------------------------------------------------------- Verpasst-Warnung

	/** Was er über eine Base weiß: angeschaut? schon geleuchtet/getönt? */
	private static final class Zustand {
		Vec3 mitte;
		int punkte;
		boolean gesehen;
		long geleuchtet;
		boolean getont;
	}

	private static final Map<Long, Zustand> ZUSTAND = new HashMap<>();
	private static long leuchtenBis;
	private static Zustand leuchtenFuer;

	/** Schaust du gerade (fast) auf die Base? Dann gilt sie als gesehen. */
	private static void gesehenPruefen(Minecraft mc, List<Base> gruppen) {
		Vec3 auge = mc.player.getEyePosition();
		Vec3 blick = mc.player.getViewVector(1.0F);
		double rand = mc.options.getEffectiveRenderDistance() * 16 - 24;
		for (Base b : gruppen) {
			if (!ZUSTAND.containsKey(b.chunk().pack()) && Math.hypot(b.mitte().x - auge.x, b.mitte().z - auge.z) > rand) {
				continue; // weit weg (z. B. nach Teleport noch gemerkt): nicht als „verpasst“ zählen
			}
			Zustand z = ZUSTAND.computeIfAbsent(b.chunk().pack(), k -> new Zustand());
			z.mitte = b.mitte();
			z.punkte = b.punkte();
			Vec3 zu = b.mitte().subtract(auge);
			if (zu.length() < 12 || zu.normalize().dot(blick) > Math.cos(Math.toRadians(12))) {
				z.gesehen = true;
			}
		}
	}

	private static Vec3 letztePos;

	private static void verpasstPruefen(Minecraft mc) {
		int stufe = Einstellungen.BASE_VERPASST.wert();
		if (stufe == 0 || mc.player == null) {
			return;
		}
		// Teleport (/tp, /home, Tod …): weit gesprungen = nichts „verpasst“, alte Basen einfach vergessen
		Vec3 hier = mc.player.position();
		if (letztePos != null && letztePos.distanceToSqr(hier) > 64 * 64) {
			ZUSTAND.values().forEach(z -> z.gesehen = true);
		}
		letztePos = hier;
		List<Base> gruppen = gruppen();
		gesehenPruefen(mc, gruppen);
		Set<Long> da = new HashSet<>();
		for (Base b : gruppen) {
			da.add(b.chunk().pack());
		}
		double rand = mc.options.getEffectiveRenderDistance() * 16 - 24;
		long jetzt = System.currentTimeMillis();
		int sicher = Math.max(Einstellungen.BASE_PUNKTE.wert() * 2, 25);
		java.util.Iterator<Map.Entry<Long, Zustand>> it = ZUSTAND.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Long, Zustand> e = it.next();
			Zustand z = e.getValue();
			double weit = Math.hypot(z.mitte.x - mc.player.getX(), z.mitte.z - mc.player.getZ());
			boolean amRand = !da.contains(e.getKey()) || weit > rand;
			if (z.gesehen) {
				if (weit > rand + 300) {
					it.remove();
				}
				continue;
			}
			if (amRand && z.geleuchtet == 0) {
				z.geleuchtet = jetzt;
				leuchtenBis = jetzt + 900;
				leuchtenFuer = z;
			} else if (stufe == 2 && z.geleuchtet > 0 && !z.getont && jetzt - z.geleuchtet > 2500 && z.punkte >= sicher) {
				z.getont = true;
				mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
						net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BELL.value(), 1.2F, 0.6F));
				leuchtenBis = jetzt + 900;
				leuchtenFuer = z;
			}
			if (weit > rand + 300) {
				it.remove();
			}
		}
	}

	/** Kurzes helles Leuchten um das Fadenkreuz, mit Pfeil zur verpassten Base. */
	private static void verpasstZeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font) {
		long rest = leuchtenBis - System.currentTimeMillis();
		if (rest <= 0 || leuchtenFuer == null) {
			return;
		}
		float staerke = Math.min(1F, rest / 600F);
		int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
		Leinwand.fleck(cx, cy, 60, 60, 0.05, Stil.deck(0xFFFFEE88, staerke * 0.45F));
		HelferHud.pfeil(g, mc, font, leuchtenFuer.mitte, 0xFFFFFF55, "Base verpasst? "
				+ (int) Math.hypot(leuchtenFuer.mitte.x - mc.player.getX(), leuchtenFuer.mitte.z - mc.player.getZ()) + " m", 0);
	}

	static java.util.Collection<Base> basen() {
		return gruppen();
	}

	private static final List<Vec3> GEMELDET_ORTE = new ArrayList<>();

	private static boolean schonGemeldetNah(Base b) {
		double r = Einstellungen.BASE_RADIUS.wert();
		for (Vec3 v : GEMELDET_ORTE) {
			if (v.distanceToSqr(b.mitte()) <= r * r) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Fundstellen nah beieinander (im eingestellten Radius) zu einer Base zusammenfassen – sonst zeigt ein großes Lager
	 * mit vielen Kisten 20 "Basen" an. Punkte werden zusammengezählt, die Mitte ist der stärkste Teil.
	 */
	private static List<Base> gruppenCache = List.of();
	private static long gruppenZeit;

	/** Zusammengefasste Basen (höchstens alle 0,5 s neu berechnet, sonst ruckelt es bei vielen Basen). */
	static List<Base> gruppen() {
		long jetzt = System.currentTimeMillis();
		if (jetzt - gruppenZeit > 500) {
			gruppenZeit = jetzt;
			gruppenCache = gruppenRechnen();
		}
		return gruppenCache;
	}

	private static List<Base> gruppenRechnen() {
		List<Base> alle = new ArrayList<>(GEFUNDEN.values());
		alle.removeIf(BaseEsp::gehoertZuBauwerk);
		alle.sort((a, b) -> Integer.compare(b.punkte(), a.punkte()));
		double r = Einstellungen.BASE_RADIUS.wert();
		List<Base> ergebnis = new ArrayList<>();
		boolean[] weg = new boolean[alle.size()];
		for (int i = 0; i < alle.size(); i++) {
			if (weg[i]) {
				continue;
			}
			Base kern = alle.get(i);
			int punkte = kern.punkte();
			int teile = 1;
			double stark = kern.stark();
			Map<String, Integer> was = new LinkedHashMap<>(kern.was());
			List<BlockPos> bloecke = new ArrayList<>(kern.bloecke());
			for (int j = i + 1; j < alle.size(); j++) {
				if (!weg[j] && alle.get(j).mitte().distanceToSqr(kern.mitte()) <= r * r) {
					weg[j] = true;
					punkte += alle.get(j).punkte();
					bloecke.addAll(alle.get(j).bloecke());
					alle.get(j).was().forEach((name, c) -> was.merge(name, c, Integer::sum));
					stark += alle.get(j).stark();
					teile++;
				}
			}
			if (punkte < Einstellungen.BASE_PUNKTE.wert()) {
				continue; // zusammen zu wenig
			}
			ergebnis.add(teile == 1 ? kern : new Base(kern.chunk(), mitte(bloecke, kern.mitte()), punkte, inhalt(was, null), bloecke, stark, was));
		}
		return ergebnis;
	}

	private static int farbe(Base b) {
		return b.punkte() >= 30 ? 0xFFFF55FF : b.punkte() >= 18 ? 0xFFFFAA00 : 0xFFFFFF55;
	}

	/** Für die Karte im Menü. */
	static String anzahl() {
		return GEFUNDEN.size() + " gefunden";
	}
}
