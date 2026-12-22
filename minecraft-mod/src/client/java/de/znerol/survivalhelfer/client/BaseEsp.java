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
				warteschlange.clear();
				letzteWelt = level;
			}
			return;
		}
		if (level != letzteWelt) {
			GEFUNDEN.clear();
			GEMELDET.clear();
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
		}
		for (int i = 0; i < 20 && !warteschlange.isEmpty(); i++) {
			long k = warteschlange.remove(warteschlange.size() - 1);
			LevelChunk chunk = level.getChunkSource().getChunk(ChunkPos.getX(k), ChunkPos.getZ(k), ChunkStatus.FULL, false);
			if (chunk == null) {
				GEFUNDEN.remove(k);
				continue;
			}
			Base b = pruefen(level, chunk);
			if (b == null) {
				GEFUNDEN.remove(k);
				continue;
			}
			GEFUNDEN.put(k, b);
			if (Einstellungen.BASE_MELDEN.an() && GEMELDET.add(k)) {
				p.sendSystemMessage(Component.literal("[Base-ESP] Mögliche Base bei " + (int) b.mitte().x + " " + (int) b.mitte().y + " "
						+ (int) b.mitte().z + " (" + (int) Math.sqrt(b.mitte().distanceToSqr(p.position())) + " m): " + b.inhalt())
						.withStyle(ChatFormatting.LIGHT_PURPLE));
			}
		}
	}

	private static Base pruefen(ClientLevel level, LevelChunk chunk) {
		Map<String, Integer> was = new LinkedHashMap<>();
		List<BlockPos> bloecke = new ArrayList<>();
		double punkte = 0;
		double sx = 0, sy = 0, sz = 0;
		int n = 0;
		for (BlockEntity be : chunk.getBlockEntities().values()) {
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
		// Gebaute Blöcke ohne Block-Entity (Amboss, Beton, Redstone …): nur Abschnitte prüfen, die so etwas enthalten können
		Map<Block, Integer> anzahl = new HashMap<>();
		LevelChunkSection[] abschnitte = chunk.getSections();
		for (int s = 0; s < abschnitte.length; s++) {
			LevelChunkSection sec = abschnitte[s];
			if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(st -> BLOECKE.containsKey(st.getBlock()))) {
				continue;
			}
			int y0 = chunk.getSectionYFromSectionIndex(s) << 4;
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						BlockState st = sec.getBlockState(x, y, z);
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
		for (Entity e : level.getEntities((Entity) null, box, e -> !(e instanceof Player))) {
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
		if (punkte < Einstellungen.BASE_PUNKTE.wert() || n == 0) {
			return null;
		}
		StringBuilder inhalt = new StringBuilder();
		was.forEach((name, c) -> {
			if (!name.startsWith("Spawner") && !name.equals("Dorf")) {
				inhalt.append(inhalt.isEmpty() ? "" : ", ").append(c).append("x ").append(name);
			}
		});
		return new Base(chunk.getPos(), new Vec3(sx / n, sy / n + 1, sz / n), (int) Math.round(punkte), inhalt.toString(), bloecke);
	}

	/** Markierungen: ein großes Schild je Base, nah dran auch die einzelnen Blöcke. */
	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font) {
		if (!HelferState.baseEsp || mc.player == null) {
			return;
		}
		Vec3 ich = mc.player.position();
		for (Base b : GEFUNDEN.values()) {
			int farbe = b.punkte() >= 30 ? 0xFFFF55FF : b.punkte() >= 18 ? 0xFFFFAA00 : 0xFFFFFF55;
			HelferHud.markierung(g, mc, font, b.mitte(), farbe, "Base? " + b.punkte() + " P", 100000);
			if (b.mitte().distanceToSqr(ich) < 48 * 48) {
				for (BlockPos pos : b.bloecke()) {
					HelferHud.markierung(g, mc, font, Vec3.atCenterOf(pos), farbe & 0x99FFFFFF, "", -1);
				}
			}
		}
	}

	/** Für die Karte im Menü. */
	static String anzahl() {
		return GEFUNDEN.size() + " gefunden";
	}
}
