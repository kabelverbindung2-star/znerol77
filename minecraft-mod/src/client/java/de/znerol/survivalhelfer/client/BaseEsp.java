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
 * diese Stellen. Gezählt werden Dinge, die es in der Natur (fast) nicht gibt: Shulkerkisten, Endertruhen, Leuchtfeuer,
 * Zaubertische, Ambosse, Schilder, Trichter, viele Kisten, Redstone, Beton, Rahmen, Rüstungsständer, zahme Tiere …
 * Typische Bauwerke (Dörfer, Verliese, Minen) zählen kaum. Der Mod liest nur, was dein Spiel sowieso schon geladen hat,
 * und schickt nichts an den Server: Ein Anti-Cheat sieht davon nichts. Auf Servern mit Anti-X-Ray (verschleiert
 * Blöcke unter der Erde) findet er vergrabene Basen erst, wenn du näher kommst – oberirdische Zeichen (Bauten,
 * Rahmen, Rüstungsständer, zahme Tiere) zählen trotzdem.
 */
public final class BaseEsp {
	/** Eine gefundene Base: Mitte, Punkte, was gefunden wurde, und die einzelnen Blöcke. */
	record Base(ChunkPos chunk, Vec3 mitte, int punkte, String inhalt, List<BlockPos> bloecke) {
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
			Map.entry("stronghold", "Endportal/Silberfisch"), Map.entry("steinziegel", "Steinziegel"), Map.entry("prismarin", "Prismarin"),
			Map.entry("purpur", "Purpur"), Map.entry("verdaechtig", "Seltsamer Kies/Sand"), Map.entry("netherrack", "Netherrack"),
			Map.entry("magma_block", "Magma"), Map.entry("gold_block", "Goldblock"), Map.entry("cobweb", "Spinnweben"),
			Map.entry("rail", "Schienen"), Map.entry("nether_bricks", "Netherziegel"), Map.entry("gilded_blackstone", "Vergoldeter Schwarzstein"),
			Map.entry("polished_blackstone_bricks", "Schwarzsteinziegel"), Map.entry("tnt", "TNT"), Map.entry("mossy_cobblestone", "Bemooster Bruchstein"),
			Map.entry("tripwire_hook", "Stolperdraht-Haken"), Map.entry("dirt_path", "Trampelpfad"), Map.entry("hay_block", "Heu"),
			Map.entry("iron_bars", "Gitter"), Map.entry("bell", "Glocke"), Map.entry("trial_spawner", "Trial-Spawner"),
			Map.entry("vault", "Tresor"), Map.entry("mob_spawner", "Spawner"), Map.entry("villager", "Dorfbewohner"),
			Map.entry("iron_golem", "Eisengolem"), Map.entry("pillager", "Plünderer"), Map.entry("drachenkopf", "Drachenkopf"));

	/** Blöcke, an denen man Bauwerke erkennt (Art → wird gezählt). */
	private static final Map<Block, String> ART = new HashMap<>();
	private static final Map<Long, Struktur> STRUKTUREN = new HashMap<>();
	/** Was sicher von Spielern kommt, mit Punkten – ist davon genug da, ist es trotz Bauwerk eine Base. */
	private static final Map<String, Double> STARK = Map.ofEntries(Map.entry("Shulker", 8.0), Map.entry("Endertruhe", 6.0),
			Map.entry("Leuchtfeuer", 15.0), Map.entry("Schild", 3.0), Map.entry("Trichter", 3.0), Map.entry("Rahmen", 2.0),
			Map.entry("Rüstungsständer", 3.0), Map.entry("Endkristall", 4.0), Map.entry("zahmes Tier", 2.0),
			Map.entry("Tier mit Namen", 2.0), Map.entry("Crafter", 4.0), Map.entry("Aquisitor", 6.0), Map.entry("Zaubertisch", 6.0));

	private static final Map<Block, double[]> BLOECKE = new HashMap<>(); // {Punkte, Höchstzahl}
	private static final Map<Long, Base> GEFUNDEN = new HashMap<>();
	private static final Set<Long> GEMELDET = new HashSet<>();
	private static List<Long> warteschlange = new ArrayList<>();
	private static ClientLevel letzteWelt;

	static {
		for (Block b : BuiltInRegistries.BLOCK) {
			String id = BuiltInRegistries.BLOCK.getKey(b).getPath();
			if (b instanceof AnvilBlock) {
				BLOECKE.put(b, new double[] {5, 2});
			} else if (id.endsWith("_concrete")) {
				BLOECKE.put(b, new double[] {0.3, 30});
			} else if (id.endsWith("_glazed_terracotta")) {
				BLOECKE.put(b, new double[] {0.3, 20});
			}
		}
		for (Block b : BuiltInRegistries.BLOCK) {
			String id = BuiltInRegistries.BLOCK.getKey(b).getPath();
			String art = id.contains("copper") && !id.contains("ore") && !id.startsWith("raw_") ? "kupfer"
					: id.startsWith("tuff_brick") || id.equals("chiseled_tuff") || id.equals("chiseled_tuff_bricks") ? "kupfer"
					: id.equals("sculk_shrieker") || id.equals("sculk_catalyst") || id.equals("reinforced_deepslate") ? "stadt"
					: id.equals("end_portal_frame") || id.startsWith("infested_") ? "stronghold"
					: id.equals("stone_bricks") || id.equals("mossy_stone_bricks") || id.equals("cracked_stone_bricks") ? "steinziegel"
					: id.equals("prismarine") || id.equals("prismarine_bricks") || id.equals("dark_prismarine") ? "prismarin"
					: id.equals("purpur_block") || id.equals("purpur_pillar") ? "purpur"
					: id.equals("suspicious_gravel") || id.equals("suspicious_sand") ? "verdaechtig"
					: switch (id) {
						case "crying_obsidian", "obsidian", "netherrack", "magma_block", "gold_block", "nether_portal", "cobweb", "rail",
								"nether_bricks", "gilded_blackstone", "polished_blackstone_bricks", "tnt", "mossy_cobblestone",
								"tripwire_hook", "dirt_path", "hay_block", "iron_bars" -> id;
						case "dragon_head", "dragon_wall_head" -> "drachenkopf";
						default -> null;
					};
			if (art != null) {
				ART.put(b, art);
			}
		}
		BLOECKE.put(Blocks.NETHER_PORTAL, new double[] {4, 1});
		BLOECKE.put(Blocks.OBSERVER, new double[] {1, 8});
		BLOECKE.put(Blocks.PISTON, new double[] {0.6, 8});
		BLOECKE.put(Blocks.STICKY_PISTON, new double[] {0.6, 8});
		BLOECKE.put(Blocks.COMPARATOR, new double[] {1, 4});
		BLOECKE.put(Blocks.REDSTONE_LAMP, new double[] {0.3, 4});
		// Antike Stadt (tief unten, mit Redstone-Lampen): zieht Punkte ab
		BLOECKE.put(Blocks.REINFORCED_DEEPSLATE, new double[] {-1, 12});
		BLOECKE.put(Blocks.SCULK_SHRIEKER, new double[] {-2, 5});
		BLOECKE.put(Blocks.TARGET, new double[] {2, 2});
		BLOECKE.put(Blocks.CRAFTING_TABLE, new double[] {1, 3});
		BLOECKE.put(Blocks.GRINDSTONE, new double[] {0.5, 2});
		BLOECKE.put(Blocks.OBSIDIAN, new double[] {0.1, 40});
		BLOECKE.put(Blocks.CRYING_OBSIDIAN, new double[] {0, 0});
		BLOECKE.put(Blocks.RESPAWN_ANCHOR, new double[] {6, 1});
		BLOECKE.put(Blocks.SCAFFOLDING, new double[] {0.3, 10});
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
			case "chest", "trapped_chest", "barrel" -> zaehle(was, "Kiste", 1.5);
			case "furnace", "blast_furnace", "smoker" -> zaehle(was, "Ofen", 1);
			case "bed" -> zaehle(was, "Bett", 0.7);
			case "dispenser", "dropper" -> zaehle(was, "Werfer", 1);
			case "decorated_pot", "chiseled_bookshelf" -> zaehle(was, "Deko", 1);
			case "mob_spawner", "trial_spawner", "vault" -> zaehle(was, "Spawner (natürlich)", -8);
			case "lectern", "bell" -> zaehle(was, "Dorf", -1);
			default -> 0;
		};
	}

	/** Wie oft dieselbe Sache höchstens zählt (sonst machen z. B. 6 Banner einer Plünderer-Wache eine "Base"). */
	private static final Map<String, Integer> HOECHSTENS = Map.of("Banner", 2, "Schild", 5, "Kiste", 12, "Ofen", 4, "Bett", 3,
			"Werfer", 3, "Trichter", 6, "Rahmen", 6, "zahmes Tier", 3, "Tier mit Namen", 3);

	private static double zaehle(Map<String, Integer> was, String name, double p) {
		int n = was.merge(name, 1, Integer::sum);
		return n > HOECHSTENS.getOrDefault(name, 99) ? 0.0001 : p;
	}

	/** Alle 10 Ticks ein paar Chunks prüfen (verteilt, damit es nicht ruckelt). */
	static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		LocalPlayer p = mc.player;
		if (!HelferState.baseEsp || level == null || p == null || !Erlaubt.hier(mc)) {
			if (level != letzteWelt) {
				GEFUNDEN.clear();
				GEMELDET.clear();
				GEMELDET_ORTE.clear();
				STRUKTUREN.clear();
				warteschlange.clear();
				letzteWelt = level;
			}
			return;
		}
		if (level != letzteWelt) {
			GEFUNDEN.clear();
			GEMELDET.clear();
			GEMELDET_ORTE.clear();
			STRUKTUREN.clear();
			warteschlange.clear();
			letzteWelt = level;
		}
		if (warteschlange.isEmpty()) {
			int weite = mc.options.getEffectiveRenderDistance();
			int cx = p.blockPosition().getX() >> 4;
			int cz = p.blockPosition().getZ() >> 4;
			for (int x = cx - weite; x <= cx + weite; x++) {
				for (int z = cz - weite; z <= cz + weite; z++) {
					warteschlange.add(ChunkPos.pack(x, z));
				}
			}
			// Nahe Chunks zuerst (es wird von hinten abgearbeitet)
			warteschlange.sort(java.util.Comparator.comparingInt((Long k) -> -(Math.abs(ChunkPos.getX(k) - cx) + Math.abs(ChunkPos.getZ(k) - cz))));
			// Weg damit, was nicht mehr geladen ist
			GEFUNDEN.keySet().removeIf(k -> level.getChunkSource().getChunk(ChunkPos.getX(k), ChunkPos.getZ(k), ChunkStatus.FULL, false) == null);
			STRUKTUREN.keySet().removeIf(k -> level.getChunkSource().getChunk(ChunkPos.getX(k), ChunkPos.getZ(k), ChunkStatus.FULL, false) == null);
		}
		for (int i = 0; i < 12 && !warteschlange.isEmpty(); i++) {
			long k = warteschlange.remove(warteschlange.size() - 1);
			LevelChunk chunk = level.getChunkSource().getChunk(ChunkPos.getX(k), ChunkPos.getZ(k), ChunkStatus.FULL, false);
			if (chunk == null) {
				GEFUNDEN.remove(k);
				STRUKTUREN.remove(k);
				continue;
			}
			Base b = pruefen(level, chunk);
			if (b == null) {
				GEFUNDEN.remove(k);
				continue;
			}
			GEFUNDEN.put(k, b);
		}
		// Im Chat melden: nur zusammengefasste Basen mit genug Punkten, jede Gegend einmal
		if (Einstellungen.BASE_MELDEN.an() && p.tickCount % 20 == 0) {
			for (Base b : gruppen()) {
				if (GEMELDET.add(b.chunk().pack()) && !schonGemeldetNah(b)) {
					GEMELDET_ORTE.add(b.mitte());
					p.sendSystemMessage(Component.literal("[Base-ESP] Mögliche Base bei " + (int) b.mitte().x + " " + (int) b.mitte().y + " "
							+ (int) b.mitte().z + " (" + (int) Math.sqrt(b.mitte().distanceToSqr(p.position())) + " m): " + b.inhalt())
							.withStyle(ChatFormatting.LIGHT_PURPLE));
				}
			}
		}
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
		// Gebaute Blöcke ohne Block-Entity (Amboss, Beton, Redstone …): nur Abschnitte prüfen, die so etwas enthalten können
		Map<Block, Integer> anzahl = new HashMap<>();
		LevelChunkSection[] abschnitte = chunk.getSections();
		for (int s = 0; s < abschnitte.length; s++) {
			LevelChunkSection sec = abschnitte[s];
			if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(st -> BLOECKE.containsKey(st.getBlock()) || ART.containsKey(st.getBlock()))) {
				continue;
			}
			int y0 = chunk.getSectionYFromSectionIndex(s) << 4;
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						BlockState st = sec.getBlockState(x, y, z);
						String art = ART.get(st.getBlock());
						if (art != null) {
							arten.merge(art, 1, Integer::sum);
							ay += y0 + y;
							ax += chunk.getPos().getMinBlockX() + x;
							az += chunk.getPos().getMinBlockZ() + z;
							an++;
						}
						double[] w = BLOECKE.get(st.getBlock());
						if (w == null) {
							continue;
						}
						int c = anzahl.merge(st.getBlock(), 1, Integer::sum);
						if (c <= w[1] && w[0] < 0) {
							punkte += w[0];
						} else if (c <= w[1] && w[0] > 0) {
							punkte += w[0];
							if (w[0] >= 1) {
								BlockPos pos = new BlockPos(chunk.getPos().getMinBlockX() + x, y0 + y, chunk.getPos().getMinBlockZ() + z);
								bloecke.add(pos);
								sx += pos.getX();
								sy += pos.getY();
								sz += pos.getZ();
								n++;
							}
						}
					}
				}
			}
		}
		for (Map.Entry<Block, Integer> e : anzahl.entrySet()) {
			if (BLOECKE.get(e.getKey())[0] >= 1 || (BLOECKE.get(e.getKey())[0] > 0 && e.getValue() >= 8)) {
				was.merge(e.getKey().getName().getString(), e.getValue(), Integer::sum);
			}
		}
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
			if (typ.equals("villager") || typ.equals("iron_golem") || typ.equals("pillager")) {
				arten.merge(typ, 1, Integer::sum);
			}
			double pk = e instanceof ItemFrame ? zaehle(was, "Rahmen", 2)
					: e instanceof ArmorStand ? zaehle(was, "Rüstungsständer", 3)
					: e instanceof EndCrystal ? zaehle(was, "Endkristall", 4)
					: e instanceof TamableAnimal t && t.isTame() ? zaehle(was, "zahmes Tier", 2)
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
		String bauwerk = bauwerk(arten, was);
		if (bauwerk != null && bauwerk.startsWith("Verlies (Spawner") && spawnerNah(level, bloecke)) {
			bauwerk = "Verlies"; // Spawner steht im Nachbar-Chunk (Verlies auf der Chunk-Grenze)
		}
		boolean sicher = bauwerk != null;
		double bauY = an > 0 ? ay / an : Double.NaN;
		if (bauwerk == null && was.getOrDefault("Kiste", 0) < 4) {
			// Nachbar-Chunk ist ein Bauwerk (nicht bei einem Kistenlager: das ist von Spielern) → dieser Teil gehört wohl dazu (Bauwerke sind größer als ein Chunk)
			for (int dx = -1; dx <= 1 && bauwerk == null; dx++) {
				for (int dz = -1; dz <= 1 && bauwerk == null; dz++) {
					Struktur s = STRUKTUREN.get(ChunkPos.pack(chunk.getPos().x() + dx, chunk.getPos().z() + dz));
					if ((dx != 0 || dz != 0) && s != null && s.sicher() && !immerZeigen(s.name())) {
						bauwerk = s.name();
						bauY = s.mitte().y;
					}
				}
			}
		}
		// Spieler-Sachen weit über/unter dem Bauwerk (z. B. Kisten an der Oberfläche über einer Stronghold): gehören nicht dazu
		if (bauwerk != null && n > 0 && !Double.isNaN(bauY) && Math.abs(sy / n - bauY) > 12) {
			bauwerk = null;
			sicher = false;
		}
		double stark = 0;
		for (Map.Entry<String, Integer> e : was.entrySet()) {
			stark += STARK.getOrDefault(e.getKey(), 0.0) * Math.min(e.getValue(), HOECHSTENS.getOrDefault(e.getKey(), 99));
		}
		{
			// Für die Pie-Chart: alles Auffällige mit Namen zählen
			Map<String, Integer> dinge = new HashMap<>(dingeBE);
			anzahl.forEach((b, c) -> dinge.merge(b.getName().getString(), c, Integer::sum));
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
			STRUKTUREN.put(schluessel, new Struktur(bauwerk, mitte, (int) Math.round(punkte), sicher && stark < 3));
			return null;
		}
		STRUKTUREN.remove(schluessel);
		// Teil einer Base: schon wenig reicht (Kisten liegen oft über zwei Chunks verteilt); ob es zusammen genug ist,
		// entscheidet gruppen()
		if (punkte < Math.min(1.5, Einstellungen.BASE_PUNKTE.wert()) || n == 0) {
			return null;
		}
		StringBuilder inhalt = new StringBuilder(bauwerk != null ? "in " + bauwerk + ": " : "");
		int laenge = inhalt.length();
		was.forEach((name, c) -> {
			if (!name.startsWith("Spawner") && !name.equals("Dorf")) {
				inhalt.append(inhalt.length() == laenge ? "" : ", ").append(c).append("x ").append(name);
			}
		});
		return new Base(chunk.getPos(), mitte(bloecke, new Vec3(sx / n, sy / n + 0.5, sz / n)), (int) Math.round(punkte), inhalt.toString(), bloecke);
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
			HelferHud.kastenRahmen(g, mc, e.getBoundingBox(), farbe);
			if (beschriftet.add(name)) {
				double[] s = HelferHud.projizieren(g, mc, new Vec3(e.getX(), e.getBoundingBox().maxY + 0.3, e.getZ()));
				if (s != null) {
					HelferHud.kleinText(g, font, name, s[0], s[1], farbe);
				}
			}
		}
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

	/** Bauwerke, die angezeigt werden: genug Punkte, immer angezeigt (Verlies, Schatz) oder ein Weg-Ziel; gleiche Art
	 * im Umkreis von 64 Blöcken nur einmal. */
	static List<Struktur> sichtbareStrukturen() {
		List<Struktur> schilder = new ArrayList<>();
		for (Struktur s : STRUKTUREN.values()) {
			if (s.punkte() < Einstellungen.BASE_PUNKTE.wert() && !immerZeigen(s.name()) && !BaseWeg.zielAn(s.name())) {
				continue;
			}
			boolean doppelt = false;
			for (Struktur t : schilder) {
				if (t.name().equals(s.name()) && t.mitte().distanceToSqr(s.mitte()) < 64 * 64) {
				doppelt = true;
				break;
				}
			}
			if (!doppelt) {
				schilder.add(s);
			}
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

	private static String bauwerk(Map<String, Integer> a, Map<String, Integer> was) {
		java.util.function.ToIntFunction<String> z = k -> a.getOrDefault(k, 0);
		if (z.applyAsInt("schatz") > 0 && was.getOrDefault("Kiste", 0) == 1) {
			return "Vergrabener Schatz";
		}
		if (z.applyAsInt("wasserkiste") > 0 && was.getOrDefault("Kiste", 0) <= 3) {
			return "Schiffswrack/Ozean-Ruine";
		}
		if (z.applyAsInt("trial_spawner") + z.applyAsInt("vault") > 0 || z.applyAsInt("kupfer") >= 25) {
			return "Trial Chamber";
		}
		if (z.applyAsInt("stadt") >= 2) {
			return "Antike Stadt";
		}
		if (z.applyAsInt("stronghold") > 0 || z.applyAsInt("steinziegel") >= 40 && z.applyAsInt("iron_bars") >= 2) {
			return "Stronghold";
		}
		if (z.applyAsInt("nether_portal") == 0 && (z.applyAsInt("crying_obsidian") > 0 || z.applyAsInt("obsidian") >= 3
				&& (z.applyAsInt("netherrack") >= 4 || z.applyAsInt("magma_block") > 0 || z.applyAsInt("gold_block") > 0))
				&& was.getOrDefault("Kiste", 0) <= 1) {
			return "Ruined Portal";
		}
		// Golem/Dorfbewohner allein reichen nur bei wenigen Kisten (Eisenfarm, Handelshalle in einer Base sind keine Dörfer)
		boolean wenigKisten = was.getOrDefault("Kiste", 0) <= 3;
		if (z.applyAsInt("bell") > 0 || wenigKisten && (z.applyAsInt("iron_golem") > 0 || z.applyAsInt("villager") >= 2
				|| z.applyAsInt("villager") > 0 && was.getOrDefault("Bett", 0) > 0) || z.applyAsInt("dirt_path") >= 15 && z.applyAsInt("hay_block") >= 2) {
			return "Dorf";
		}
		if (z.applyAsInt("pillager") > 0) {
			return "Plünderer-Außenposten";
		}
		if (z.applyAsInt("cobweb") >= 4 && z.applyAsInt("rail") >= 3) {
			return "Mine";
		}
		if (z.applyAsInt("mob_spawner") > 0) {
			return z.applyAsInt("cobweb") >= 2 || z.applyAsInt("spawner_cave_spider") > 0 || z.applyAsInt("rail") >= 2 ? "Mine" : "Verlies";
		}
		// Verlies-Form (bemooster Bruchstein + 1–2 Kisten), aber kein Spawner: jemand hat ihn abgebaut
		int kisten = was.getOrDefault("Kiste", 0);
		if (z.applyAsInt("mossy_cobblestone") >= 8 && kisten >= 1 && kisten <= 2 && z.applyAsInt("tripwire_hook") == 0) {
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
		if (z.applyAsInt("tnt") >= 5) {
			return "Wüstentempel";
		}
		if (z.applyAsInt("tripwire_hook") >= 2 && z.applyAsInt("mossy_cobblestone") >= 10) {
			return "Dschungeltempel";
		}
		if (z.applyAsInt("prismarin") >= 40) {
			return "Ozeanmonument";
		}
		if (z.applyAsInt("verdaechtig") >= 2) {
			return "Ruine";
		}
		return null;
	}

	/** Markierungen: ein großes Schild je Base, nah dran auch die einzelnen Blöcke. */
	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font) {
		if (!HelferState.baseEsp || mc.player == null) {
			return;
		}
		Vec3 ich = mc.player.position();
		if (Einstellungen.BASE_STRUKTUREN.an()) {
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
				} else if (s.mitte().distanceToSqr(ich) > 100 * 100) {
					HelferHud.schildKlein(g, mc, font, s.mitte(), sf, s.name()); // weit weg: nur klein, sonst wird es zu voll
				} else {
					HelferHud.schild(g, mc, font, s.mitte(), sf, immerZeigen(s.name()) || s.sicher() ? s.name() : "Struktur/Base? " + s.name(),
							(int) Math.sqrt(s.mitte().distanceToSqr(ich)) + " m" + (s.sicher() && !immerZeigen(s.name()) ? " · keine Base" : ""));
				}
				if (nah == null || s.mitte().distanceToSqr(ich) < nah.mitte().distanceToSqr(ich)) {
					nah = s;
				}
			}
			if (nah != null && Esp.pfeil("bauwerke")) {
				HelferHud.pfeil(g, mc, font, nah.mitte(), nah.sicher() ? 0xFFAAAAAA : 0xFFDDCC88,
						nah.name() + " " + (int) Math.sqrt(nah.mitte().distanceToSqr(ich)) + "m");
			}
		}
		Base naechste = null;
		for (Base b : gruppen()) {
			int farbe = farbe(b);
			if (!BaseWeg.istZiel(b.mitte())) HelferHud.schild(g, mc, font, b.mitte(), farbe, b.punkte() >= Math.max(Einstellungen.BASE_PUNKTE.wert() * 2, 25) ? "BASE" : "Base?",
					(int) Math.sqrt(b.mitte().distanceToSqr(ich)) + " m · " + b.punkte() + " Punkte");
			if (naechste == null || b.mitte().distanceToSqr(ich) < naechste.mitte().distanceToSqr(ich)) {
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
					int bf = HelferHud.blockFarbe(block);
					HelferHud.blockRahmen(g, mc, pos, bf);
					String name = block.getName().getString();
					if (beschriftet.add(name) && pos.distToCenterSqr(ich) < 40 * 40) {
						double[] s = HelferHud.projizieren(g, mc, Vec3.atCenterOf(pos).add(0, 0.7, 0));
						if (s != null) {
							HelferHud.kleinText(g, font, name, s[0], s[1], bf);
						}
					}
				}
			}
		}
		if (naechste != null && Esp.pfeil("base_esp")) {
			HelferHud.pfeil(g, mc, font, naechste.mitte(), farbe(naechste),
					(int) Math.sqrt(naechste.mitte().distanceToSqr(ich)) + " m");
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
		for (int r = 34; r >= 6; r -= 4) {
			int alpha = (int) (staerke * (60 - r)) & 0xFF;
			g.fill(cx - r, cy - r, cx + r, cy + r, alpha << 24 | 0xFFEE88);
		}
		HelferHud.pfeil(g, mc, font, leuchtenFuer.mitte, 0xFFFFFF55, "Base verpasst? "
				+ (int) Math.hypot(leuchtenFuer.mitte.x - mc.player.getX(), leuchtenFuer.mitte.z - mc.player.getZ()) + " m");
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
			List<BlockPos> bloecke = new ArrayList<>(kern.bloecke());
			for (int j = i + 1; j < alle.size(); j++) {
				if (!weg[j] && alle.get(j).mitte().distanceToSqr(kern.mitte()) <= r * r) {
					weg[j] = true;
					punkte += alle.get(j).punkte();
					bloecke.addAll(alle.get(j).bloecke());
					teile++;
				}
			}
			if (punkte < Einstellungen.BASE_PUNKTE.wert()) {
				continue; // zusammen zu wenig
			}
			ergebnis.add(teile == 1 ? kern : new Base(kern.chunk(), mitte(bloecke, kern.mitte()), punkte, kern.inhalt() + " (+" + (teile - 1) + " Teile)", bloecke));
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
