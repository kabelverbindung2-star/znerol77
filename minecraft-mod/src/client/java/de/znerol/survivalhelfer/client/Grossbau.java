package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.CraftPlan;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.SeagrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Die große Stash im Überleben (seit 1.85.0), derselbe Entwurf wie im Kreativ-Modus. Er baut von oben nach unten: immer drei Reihen
 * ausgraben, den Schutt wegwerfen, Material machen oder kaufen, verkleiden, dann drei Reihen tiefer. So ist der Fels unter ihm sein
 * Gerüst und er kommt überall ohne Leiter hin. Alles mit normalen Klicks und normaler Reichweite.
 */
final class Grossbau {
	private Grossbau() {
	}

	/** So hoch steht er (Füße), von oben nach unten; bei 0 macht er den Boden. */
	private static final int[] BAND = {16, 13, 10, 7, 4, 1, 0};
	static final int OBEN = BAND[0];
	private static final double WEIT = 4.35;

	private static int grabFehler, kaeufe, bastelt, runde, band = -1;
	private static final Set<BlockPos> aufgegeben = new HashSet<>();
	/** Reste in den Stücken darüber, an die er gerade nicht herankommt: die macht er am Schluss beim Ausbessern, mit Gerüst. */
	private static final Set<BlockPos> obenLassen = new HashSet<>();
	private static final Map<BlockPos, Integer> versucht = new HashMap<>();

	static void neu() {
		geldGesagt = false;
		nachgeholt = 0;
		getauscht.clear();
		wartet = 0;
		grabFehler = 0;
		kaeufe = 0;
		bastelt = 0;
		runde = 0;
		band = -1;
		aufgegeben.clear();
		obenLassen.clear();
		nass.clear();
		stopfen.clear();
		see.clear();
		glas.clear();
		glasWar.clear();
		versucht.clear();
	}

	private static void log(String text, Object... was) {
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("GROSS " + text, was);
		}
	}

	private static Bauplan plan(ClientLevel level) {
		return Bauplan.laden(level, "stash");
	}

	private static BlockPos mitte(Stash.Merk m) {
		return Haus.ort(m.mitte);
	}

	private static Item item(String name) {
		return BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(name));
	}

	// ------------------------------------------------------------------ Material

	/** Was er nimmt, wenn es das Gewünschte hier nicht gibt (das Letzte macht er aus dem Schutt). */
	/** So viele Blöcke gräbt er für die ganze Halle ungefähr. */
	private static final int GRABEN = 11_000;
	private static final Map<String, List<String>> ERSATZ = new HashMap<>();
	/** Was er selbst macht: Ergebnis → Zutat, Zutaten je Mal, Ergebnis je Mal. */
	private record Rezept(String aus, int nimmt, int gibt) {
	}

	private static final Map<String, Rezept> MACHEN = new LinkedHashMap<>();

	static {
		String selbst = "deepslate_tiles";
		ERSATZ.put("pearlescent_froglight", List.of("sea_lantern", "verdant_froglight", "ochre_froglight", "shroomlight", "glowstone", selbst));
		ERSATZ.put("sea_lantern", List.of("pearlescent_froglight", "glowstone", "shroomlight", selbst));
		ERSATZ.put("amethyst_block", List.of("purpur_block", "purple_concrete", "purple_terracotta", "polished_deepslate"));
		ERSATZ.put("purpur_block", List.of("amethyst_block", "purple_concrete", "purple_terracotta", "polished_deepslate"));
		ERSATZ.put("purple_stained_glass", List.of("magenta_stained_glass", "tinted_glass", "glass", selbst));
		ERSATZ.put("magenta_stained_glass", List.of("purple_stained_glass", "pink_stained_glass", "glass", selbst));
		ERSATZ.put("light_blue_stained_glass", List.of("glass", "purple_stained_glass", selbst));
		ERSATZ.put("glass", List.of("light_blue_stained_glass", "purple_stained_glass", selbst));
		ERSATZ.put("purple_stained_glass_pane", List.of("magenta_stained_glass_pane", "glass_pane"));
		ERSATZ.put("quartz_block", List.of("smooth_quartz", "calcite", "polished_diorite", selbst));
		ERSATZ.put("smooth_quartz", List.of("quartz_block", "calcite", "polished_diorite", selbst));
		ERSATZ.put("quartz_bricks", List.of("quartz_block", "smooth_quartz", "calcite", "polished_diorite", selbst));
		ERSATZ.put("quartz_pillar", List.of("quartz_block", "smooth_quartz", "calcite", "polished_diorite", selbst));
		ERSATZ.put("calcite", List.of("quartz_block", "smooth_quartz", "polished_diorite", selbst));
		ERSATZ.put("smooth_quartz_stairs", List.of("quartz_stairs", "polished_diorite_stairs", "deepslate_tile_stairs"));
		ERSATZ.put("smooth_quartz_slab", List.of("quartz_slab", "polished_diorite_slab", "deepslate_tile_slab"));
		ERSATZ.put("purpur_stairs", List.of("smooth_quartz_stairs", "quartz_stairs", "deepslate_tile_stairs"));
		ERSATZ.put("soul_sand", List.of(selbst));
		// Reihenfolge: erst Fertiges, dann seine Zutaten
		MACHEN.put("smooth_quartz_stairs", new Rezept("smooth_quartz", 6, 4));
		MACHEN.put("quartz_stairs", new Rezept("quartz_block", 6, 4));
		MACHEN.put("polished_diorite_stairs", new Rezept("polished_diorite", 6, 4));
		MACHEN.put("purpur_stairs", new Rezept("purpur_block", 6, 4));
		MACHEN.put("smooth_quartz_slab", new Rezept("smooth_quartz", 3, 6));
		MACHEN.put("quartz_slab", new Rezept("quartz_block", 3, 6));
		MACHEN.put("purple_stained_glass_pane", new Rezept("purple_stained_glass", 6, 16));
		MACHEN.put("magenta_stained_glass_pane", new Rezept("magenta_stained_glass", 6, 16));
		MACHEN.put("glass_pane", new Rezept("glass", 6, 16));
		MACHEN.put("quartz_bricks", new Rezept("quartz_block", 4, 4));
		MACHEN.put("quartz_pillar", new Rezept("quartz_block", 2, 2));
		MACHEN.put("deepslate_tile_stairs", new Rezept("deepslate_tiles", 6, 4));
		MACHEN.put("deepslate_tile_slab", new Rezept("deepslate_tiles", 3, 6));
		MACHEN.put("deepslate_tiles", new Rezept("deepslate_bricks", 4, 4));
		MACHEN.put("deepslate_bricks", new Rezept("polished_deepslate", 4, 4));
		MACHEN.put("polished_deepslate", new Rezept("cobbled_deepslate", 4, 4));
	}

	private static String name(Item i) {
		return BuiltInRegistries.ITEM.getKey(i).getPath();
	}

	private static boolean zuBekommen(String n) {
		for (int i = 0; i < 6; i++) {
			if (n.equals("cobbled_deepslate")) {
				return true;
			}
			if (Einkauf.NICHT_DA.contains(item(n))) {
				return false;
			}
			Rezept r = MACHEN.get(n);
			if (r == null) {
				return true;
			}
			n = r.aus;
		}
		return true;
	}

	/** Was er für dieses Teil nimmt, null = gibt es hier nicht. */
	private static String wahl(Stash.Merk m, String n) {
		String w = m.wahl.getOrDefault(n, n);
		if (zuBekommen(w)) {
			return w;
		}
		for (String e : ERSATZ.getOrDefault(n, List.of())) {
			if (zuBekommen(e)) {
				m.wahl.put(n, e);
				log("statt {} nimmt er {}", n, e);
				return e;
			}
		}
		return null;
	}

	/** Was ein Stoff in dieser Menge ungefähr kostet (Stein gräbt er selbst). */
	private static double kosten(String n, double menge) {
		while (MACHEN.containsKey(n)) {
			Rezept r = MACHEN.get(n);
			menge = Math.ceil(menge / r.gibt) * r.nimmt;
			n = r.aus;
		}
		if (n.equals("cobbled_deepslate")) {
			return 0;
		}
		double p = Einkauf.mittel(item(n), menge);
		return menge * (p >= 0 ? p : n.contains("froglight") || n.contains("amethyst") ? 1500 : 250); // nicht im Shop: geraten
	}

	/** Woraus er das macht (bis zu dem, was er kaufen muss) und wie viel er davon braucht. */
	private static boolean genug(String n, double menge) {
		while (MACHEN.containsKey(n)) {
			Rezept r = MACHEN.get(n);
			menge = Math.ceil(menge / r.gibt) * r.nimmt;
			n = r.aus;
		}
		return n.equals("cobbled_deepslate") || Einkauf.genug(item(n), menge);
	}

	/** Alle Blöcke, die er für die Halle setzen muss. */
	private static Map<String, Integer> menge(ClientLevel level) {
		Map<String, Integer> menge = new HashMap<>();
		plan(level).bloecke.forEach((b, s) -> {
			if (!s.isAir() && !(s.getBlock() instanceof LiquidBlock) && !(s.getBlock() instanceof SeagrassBlock) && !s.is(Blocks.REDSTONE_WIRE) && !versteckt(level).contains(b) && !hinterKiste.contains(b)) {
				menge.merge(name(s.getBlock().asItem()), 1, Integer::sum);
			}
		});
		return menge;
	}

	/** So viel hält er für die Technik und die Tiere am Schluss zurück. */
	private static double zurueck(Stash.Merk m) {
		return Math.min(60_000, (m.budget + m.ausgegeben) * 0.08);
	}

	/**
	 * Vor jedem Stück: Reicht das Geld noch für den Rest? Preise steigen, und einmal sterben kostet auch. Sonst nimmt er für das
	 * Teuerste ab hier etwas Billigeres, damit am Schluss noch Geld für die Kisten da ist. Was schon steht, bleibt.
	 */
	private static void nachrechnen(ClientLevel level, Stash.Merk m) {
		Map<String, Integer> menge = new HashMap<>();
		plan(level).bloecke.forEach((b, s) -> {
			if (!s.isAir() && !(s.getBlock() instanceof LiquidBlock) && !(s.getBlock() instanceof SeagrassBlock) && !s.is(Blocks.REDSTONE_WIRE) && !versteckt(level).contains(b)
					&& !hinterKiste.contains(b) && !steht(level, m, mitte(m).offset(b), s)) {
				menge.merge(name(s.getBlock().asItem()), 1, Integer::sum);
			}
		});
		double eisen = Einkauf.mittel(Items.IRON_PICKAXE, 12), hacken = GRABEN * (BAND.length - m.band) / (double) BAND.length / 250 * (eisen > 0 ? eisen : 3000);
		java.util.function.DoubleSupplier summe = () -> menge.entrySet().stream().mapToDouble(e -> kosten(m.wahl.getOrDefault(e.getKey(), e.getKey()), e.getValue())).sum() + hacken;
		double darf = (m.budget - zurueck(m)) * 0.9;
		log("Rest kostet etwa {}, dafür da {}, das Teuerste {}", (long) summe.getAsDouble(), (long) darf, menge.entrySet().stream()
				.sorted(Comparator.comparingDouble(e -> -kosten(m.wahl.getOrDefault(e.getKey(), e.getKey()), e.getValue()))).limit(6)
				.map(e -> m.wahl.getOrDefault(e.getKey(), e.getKey()) + " " + e.getValue() + " = " + (long) kosten(m.wahl.getOrDefault(e.getKey(), e.getKey()), e.getValue())).toList());
		if (m.wahlVorher == null) {
			m.wahlVorher = new HashMap<>(m.wahl);
		}
		for (int mal = 0; mal < 12 && summe.getAsDouble() > darf; mal++) {
			// Immer das, was gerade am meisten spart
			String was = null, statt = null;
			double spart = 500;
			for (String n : menge.keySet()) {
				double jetzt = kosten(m.wahl.getOrDefault(n, n), menge.get(n));
				for (String e : ERSATZ.getOrDefault(n, List.of())) {
					double k = kosten(e, menge.get(n));
					if (Block.byItem(item(n)).defaultBlockState().getLightEmission() > 0 && Block.byItem(item(e)).defaultBlockState().getLightEmission() == 0) {
						break; // am Licht spart er nicht: im Dunkeln spawnen Monster in der Halle
					}
					if (k < jetzt * 0.6 && zuBekommen(e)) {
						if (jetzt - k > spart) {
							was = n;
							statt = e;
							spart = jetzt - k;
						}
						break; // der erste, der deutlich billiger ist: die weiter hinten sehen schlechter aus
					}
				}
			}
			if (was == null) {
				break;
			}
			m.wahl.put(was, statt);
			log("spart ab hier: statt {} nimmt er {} ({})", was, statt, (long) spart);
		}
		Stash.speichern();
	}

	/** Für die letzten paar Stück keinen ganzen teuren Stapel kaufen, wenn er etwas Ähnliches schon dabei hat. */
	private static final Set<String> getauscht = new HashSet<>();

	private static boolean kleinkram(ClientLevel level, LocalPlayer p, Stash.Merk m, Map<String, Integer> nehmen) {
		Map<String, Integer> rest = null;
		for (Map.Entry<String, Integer> x : nehmen.entrySet()) {
			String n = x.getKey();
			int fehlt = x.getValue() - zahl(p, n);
			if (fehlt <= 0 || fehlt > 12 || !ERSATZ.containsKey(n) || getauscht.contains(n) || kosten(n, 64) < m.budget * 0.02) {
				continue;
			}
			rest = rest == null ? rest(p) : rest;
			int alle = rest.getOrDefault(n, 0);
			if (alle > 16) {
				continue; // später braucht er noch viel mehr davon
			}
			for (String e : ERSATZ.get(n)) {
				if (zahl(p, e) < alle + nehmen.getOrDefault(e, 0) || !zuBekommen(e)) {
					continue;
				}
				boolean neu = false;
				for (String q : menge(level).keySet()) {
					if (m.wahl.getOrDefault(q, q).equals(n)) {
						m.wahl.put(q, e);
						neu = true;
					}
				}
				if (!neu) {
					break; // nur eine Zutat für etwas anderes
				}
				getauscht.add(n); // sonst tauscht er hin und her
				log("nur noch {} {}: nimmt dafür {}, das hat er schon", alle, n, e);
				return true;
			}
		}
		return false;
	}

	/** So oft ist er schon zum Stück mit der Technik zurückgegangen. */
	private static int nachgeholt;
	private static boolean geldGesagt;

	/** Das Geld ist alle, und ohne geht es nicht weiter: sagen, was fehlt und wie er mehr bekommt. */
	private static void geldAlle(Stash.Merk m, List<Einkauf.Wunsch> l) {
		if (geldGesagt) {
			return;
		}
		geldGesagt = true;
		HolBot.melden("Von deinem Geld für die Stash sind nur noch " + Markt.kurz(m.budget) + " übrig. Es fehlt: " + l.stream().sorted(Comparator.comparingInt(w -> -w.anzahl())).limit(3)
				.map(w -> w.anzahl() + "x " + w.item().getDefaultInstance().getHoverName().getString()).collect(java.util.stream.Collectors.joining(", ")) + ". Gib mir mehr mit: !baue die Stash mit 200 Tausend weiter", true);
	}

	/** Was er sich vor dem Einteilen noch im Auktionshaus ansehen muss: alles in größerer Menge und den Ersatz dafür. */
	static List<Item> nachsehen(ClientLevel level) {
		Set<Item> l = new java.util.LinkedHashSet<>();
		for (Item i : List.of(Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE)) { // welche lohnt sich?
			if (Einkauf.unbekannt(i)) {
				l.add(i);
			}
		}
		menge(level).entrySet().stream().filter(e -> e.getValue() >= 16).sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).forEach(e -> {
			List<String> namen = new ArrayList<>(List.of(e.getKey()));
			namen.addAll(ERSATZ.getOrDefault(e.getKey(), List.of()));
			for (String n : namen) {
				while (MACHEN.containsKey(n)) {
					n = MACHEN.get(n).aus;
				}
				if (!n.equals("cobbled_deepslate") && Einkauf.unbekannt(item(n))) {
					l.add(item(n));
				}
			}
		});
		return List.copyOf(l);
	}

	/**
	 * Reicht das Geld für die ganze Halle? Wenn nicht, nimmt er für das Teuerste gleich überall etwas Billigeres, damit
	 * sie nicht halb so und halb so aussieht. Reicht auch das nicht, wird es die kleine. Gibt zurück, was er dazu sagt.
	 */
	static String einteilen(ClientLevel level, Stash.Merk m) {
		Map<String, Integer> menge = menge(level);
		// Wovon es zu wenig gibt, das nimmt er gleich nirgends: sonst wechselt mitten in der Halle das Material
		menge.forEach((n, k) -> {
			if (k >= 16 && !(zuBekommen(n) && genug(n, k))) {
				ERSATZ.getOrDefault(n, List.of()).stream().filter(e -> zuBekommen(e) && genug(e, k)).findFirst().ifPresent(e -> {
					m.wahl.put(n, e);
					log("zu wenig {} ({} nötig), nimmt überall {}", n, k, e);
				});
			}
		});
		// Beim ersten Einkauf war fast alles für die Spitzhacke; davon braucht er etwa sechs, jede höchstens ein Zehntel vom Rest.
		// Mit wenig Geld gräbt er mit Eisen (siehe spitzhacke), davon gehen rund 45 Stück drauf
		double eisen = Einkauf.mittel(Items.IRON_PICKAXE, 24);
		double werkzeug = m.budget < 3_000_000 && eisen > 0 && eisen * 45 < m.budget * 0.5 ? eisen * 45 : 6 * Math.clamp(Math.max(m.ausgegeben, Einkauf.preis(Items.DIAMOND_PICKAXE)), 2000, Math.max(2000, m.budget * 0.1));
		Einkauf.HackenWahl hacke = Einkauf.hacke(GRABEN, m.budget);
		if (hacke != null) {
			werkzeug = hacke.stueck() * hacke.jede();
			log("Spitzhacken: {}", hacke);
		}
		double fuerHacken = werkzeug;
		java.util.function.DoubleSupplier summe = () -> menge.entrySet().stream().mapToDouble(e -> kosten(m.wahl.getOrDefault(e.getKey(), e.getKey()), e.getValue())).sum() + fuerHacken;
		double voll = summe.getAsDouble();
		log("Halle kostet etwa {} (Werkzeug {}), Budget {}, das Teuerste {}", (long) voll, (long) werkzeug, (long) m.budget, menge.entrySet().stream()
				.sorted(Comparator.comparingDouble(e -> -kosten(e.getKey(), e.getValue()))).limit(8).map(e -> e.getKey() + " " + e.getValue() + " = " + (long) kosten(e.getKey(), e.getValue())).toList());
		if (voll <= m.budget * 0.85) {
			return null;
		}
		List<String> teuer = menge.keySet().stream().sorted(Comparator.comparingDouble(n -> -kosten(n, menge.get(n)))).toList();
		for (String n : teuer) {
			if (summe.getAsDouble() <= m.budget * 0.85) {
				break;
			}
			double jetzt = kosten(m.wahl.getOrDefault(n, n), menge.get(n));
			ERSATZ.getOrDefault(n, List.of()).stream().filter(e -> zuBekommen(e) && genug(e, menge.get(n)) && kosten(e, menge.get(n)) < jetzt * 0.5).findFirst().ifPresent(e -> {
				m.wahl.put(n, e);
				log("spart: statt {} nimmt er {}", n, e);
			});
		}
		double spar = summe.getAsDouble();
		String etwa = "Für die große Stash brauche ich hier etwa " + Markt.kurz(voll) + ".";
		if (spar > m.budget * 0.95) {
			m.wahl.clear();
			m.gross = false;
			return etwa + " Das reicht nicht, ich baue mit " + Markt.kurz(m.budget) + " eine kleinere.";
		}
		return etwa + " Mit " + Markt.kurz(m.budget) + " wird das knapp, also nehme ich für das Teuerste billigere Blöcke.";
	}

	/** Was jetzt an diese Stelle soll. Wasser und was darunter und darüber gehört, kommt ganz zum Schluss. */
	private static BlockState soll(Stash.Merk m, BlockState s) {
		if (s.isAir()) {
			return s;
		}
		if (s.getBlock() instanceof LiquidBlock || s.getBlock() instanceof SeagrassBlock) {
			return Blocks.AIR.defaultBlockState();
		}
		if (s.is(Blocks.REDSTONE_WIRE)) {
			return s;
		}
		String n = name(s.getBlock().asItem());
		String w = wahl(m, n);
		if (w == null) {
			return Blocks.AIR.defaultBlockState();
		}
		return w.equals(n) ? s : Block.byItem(item(w)).withPropertiesOf(s);
	}

	/** Steht das Richtige da? Bei Froschlichtern ist egal, wie herum; nach zwei Runden auch bei Säulen. */
	private static boolean passt(BlockState da, BlockState soll) {
		if (Bauplan.passt(da, soll)) {
			return true;
		}
		if (soll.isAir()) {
			return da.getBlock() instanceof LiquidBlock && !da.getFluidState().isSource();
		}
		return da.getBlock() == soll.getBlock() && soll.hasProperty(BlockStateProperties.AXIS) && (runde > 1 || name(soll.getBlock().asItem()).endsWith("froglight"));
	}

	private static boolean fertig(ClientLevel level, BlockPos b, BlockState soll) {
		BlockState da = level.getBlockState(b);
		return passt(da, soll) || halbeKiste(level, b, da, soll);
	}

	/** Die erste Hälfte einer Doppelkiste: stimmt schon, die zweite fehlt noch. */
	private static boolean halbeKiste(ClientLevel level, BlockPos b, BlockState da, BlockState soll) {
		return soll.getBlock() instanceof ChestBlock && da.is(soll.getBlock()) && soll.getValue(ChestBlock.TYPE) != ChestType.SINGLE && da.getValue(ChestBlock.TYPE) == ChestType.SINGLE
				&& da.getValue(ChestBlock.FACING) == soll.getValue(ChestBlock.FACING) && !level.getBlockState(b.relative(ChestBlock.getConnectedDirection(soll))).is(soll.getBlock());
	}

	private static Set<BlockPos> versteckt;
	/** Die Wand hinter den Kisten: da genügt der dunkle Fels, der schon da ist, nur Löcher macht er zu. */
	private static final Set<BlockPos> hinterKiste = new HashSet<>();

	/** Blöcke mitten in der Wand, die man von innen nie sieht: da darf der Fels bleiben. */
	private static Set<BlockPos> versteckt(ClientLevel level) {
		if (versteckt == null) {
			Map<BlockPos, BlockState> l = plan(level).bloecke;
			versteckt = new HashSet<>();
			hinterKiste.clear();
			l.forEach((b, s) -> {
				if (dicht(s) && java.util.Arrays.stream(Direction.values()).allMatch(d -> !l.containsKey(b.relative(d)) || verdeckt(l.get(b.relative(d)), d.getOpposite()))) {
					versteckt.add(b);
				} else if (dicht(s) && s.getLightEmission() == 0 && java.util.Arrays.stream(Direction.values()).allMatch(d -> !l.containsKey(b.relative(d)) || verdeckt(l.get(b.relative(d)), d.getOpposite())
						|| d.getAxis().isHorizontal() && l.get(b.relative(d)).getBlock() instanceof ChestBlock)) {
					hinterKiste.add(b);
				}
			});
			log("{} von {} Blöcken sieht man nie, {} sind hinter Kisten", versteckt.size(), l.size(), hinterKiste.size());
		}
		return versteckt;
	}

	private static boolean dicht(BlockState s) {
		return Bauplan.voll(s) && s.canOcclude();
	}

	/** Verdeckt dieser Nachbar die Seite ganz? Das kann auch die flache Seite einer Treppe oder Stufe, Glas nicht. */
	private static boolean verdeckt(BlockState s, Direction seite) {
		return s.canOcclude() && s.isFaceSturdy(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO, seite);
	}

	/** Ist da laut Plan Luft oder Wasser? Dann sieht man, was daneben steht. */
	private static boolean offenZu(Map<BlockPos, BlockState> pl, BlockPos x) {
		BlockState s = pl.get(x);
		return s != null && (s.isAir() || s.getBlock() instanceof LiquidBlock);
	}

	/** Alles, was bis zu dieser Höhe noch nicht stimmt. {@code graben}: was weg muss, sonst: was hin muss. */
	private static Map<BlockPos, BlockState> offen(ClientLevel level, Stash.Merk m, int von, boolean graben) {
		Map<BlockPos, BlockState> l = new HashMap<>();
		BlockPos o = mitte(m);
		for (Map.Entry<BlockPos, BlockState> e : plan(level).bloecke.entrySet()) {
			if (e.getKey().getY() < von || versteckt(level).contains(e.getKey())) {
				continue;
			}
			BlockPos b = o.offset(e.getKey());
			if (GrossEinrichten.spaeter(e.getKey())) {
				// Was später oben hineinkommt (Falltüren, oberstes Glas): nur den Fels heraus
				if (graben && e.getKey().getY() >= 1 && !level.getBlockState(b).canBeReplaced() && level.getBlockState(b).canOcclude() && !aufgegeben.contains(b)) {
					l.put(b, Blocks.AIR.defaultBlockState());
				}
				continue;
			}
			if (aufgegeben.contains(b) || obenLassen.contains(b)) {
				continue;
			}
			BlockState s = soll(m, e.getValue());
			if (steht(level, m, b, e.getValue()) || graben && (nass.contains(b) || gestopft(level, b))) {
				continue;
			}
			boolean leer = level.getBlockState(b).canBeReplaced();
			if (graben ? !leer : leer && !s.isAir()) {
				l.put(b, s);
			}
		}
		return l;
	}

	/** Bis zu dieser Höhe (ohne sie) reicht das Stück, an dem er gerade baut; darüber ist schon alles verkleidet. */
	private static int bis(Stash.Merk m) {
		return m.band <= 0 || m.band >= BAND.length ? Integer.MAX_VALUE : BAND[m.band - 1];
	}

	/** Was in den Stücken darüber noch fehlt, nicht durch die fertige Decke angraben. true = da war etwas. */
	private static boolean obenLassen(Stash.Merk m, Collection<BlockPos> l) {
		int bis = bis(m), oy = mitte(m).getY();
		List<BlockPos> o = l.stream().filter(b -> b.getY() - oy >= bis).toList();
		obenLassen.addAll(o);
		l.removeAll(o);
		if (!o.isEmpty()) {
			log("lässt {} Stellen weiter oben für den Schluss", o.size());
		}
		return !o.isEmpty();
	}

	/** Richtig verbaut? Wo er inzwischen Ersatz nimmt, zählt das Original auch (sonst risse er es wieder heraus). */
	private static boolean steht(ClientLevel level, Stash.Merk m, BlockPos b, BlockState plan) {
		BlockState s = soll(m, plan);
		BlockState da = level.getBlockState(b);
		if (hinterKiste.contains(b.subtract(mitte(m)))) {
			if (da.is(Blocks.DEEPSLATE) || da.is(Blocks.TUFF) || da.is(Blocks.COBBLED_DEEPSLATE)) {
				return true;
			}
		}
		if (!plan.isAir() && !da.isAir() && ERSATZ.getOrDefault(name(plan.getBlock().asItem()), List.of()).contains(name(da.getBlock().asItem()))
				&& (Bauplan.voll(plan) || fertig(level, b, da.getBlock().withPropertiesOf(plan)))) {
			return true; // ein anderer Ersatz, den er früher genommen hat: den lässt er drin (auch Treppen und Scheiben)
		}
		return fertig(level, b, s) || !plan.isAir() && !(plan.getBlock() instanceof LiquidBlock) && !(plan.getBlock() instanceof SeagrassBlock) && s.getBlock() != plan.getBlock() && fertig(level, b, plan);
	}

	/** Hier kam Wasser oder Lava aus dem Fels: Da steckt ein Stein drin, den tauscht er erst, wenn er den richtigen Block hat. */
	private static final Set<BlockPos> nass = new HashSet<>();
	/** Quellen, die er in der Halle und ihren Wänden schon gesehen hat: Sind es viele, liegt hier ein ganzer See. */
	private static final Set<BlockPos> see = new HashSet<>();

	private static boolean amSee(LocalPlayer p, ClientLevel level, Stash.Merk m) {
		see.removeIf(b -> !plan(level).bloecke.containsKey(b.subtract(mitte(m)))); // der See vom letzten Platz zählt hier nicht
		Vec3 a = p.getEyePosition();
		for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-8, -4, -8), p.blockPosition().offset(8, 5, 8))) {
			if (level.getFluidState(b).isSource() && !see.contains(b) && plan(level).bloecke.containsKey(b.subtract(mitte(m)))) {
				BlockHitResult h = level.clip(new ClipContext(a, Vec3.atCenterOf(b), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
				if (h.getType() == HitResult.Type.MISS) {
					see.add(b.immutable());
				}
			}
		}
		return see.size() > 45;
	}

	/** Weg vom Wasser, so weit, dass die ganze Halle daneben passt. */
	static BlockPos wegVomSee(LocalPlayer p, Stash.Merk m) {
		double x = m.wegVon[0], z = m.wegVon[2];
		if (!see.isEmpty()) {
			x = see.stream().mapToInt(BlockPos::getX).average().orElse(x);
			z = see.stream().mapToInt(BlockPos::getZ).average().orElse(z);
		}
		double dx = m.wegVon[0] - x, dz = m.wegVon[2] - z;
		boolean quer = Math.abs(dx) > Math.abs(dz);
		return new BlockPos(m.wegVon[0] + (quer ? dx < 0 ? -45 : 45 : 0), p.getBlockY(), m.wegVon[2] + (quer ? 0 : dz < 0 ? -55 : 55));
	}

	/** Steine, mit denen er mitten in der Halle eine Quelle zugesetzt hat, und bis wann sie mindestens bleiben. */
	private static final Map<BlockPos, Long> stopfen = new HashMap<>();

	/** Nimmt er so einen Stein gleich wieder heraus, läuft die Stelle von nebenan sofort voll: erst rundherum alles trocken. */
	private static boolean gestopft(ClientLevel level, BlockPos b) {
		Long bis = stopfen.get(b);
		if (bis == null) {
			return false;
		}
		if (level.getBlockState(b).canBeReplaced()) {
			stopfen.remove(b);
			return false;
		}
		return level.getGameTime() < bis && java.util.Arrays.stream(Direction.values()).anyMatch(d -> !level.getFluidState(b.relative(d)).isEmpty());
	}
	/** Glas, das noch einmal heraus muss, und welches schon einmal heraus war. */
	private static final Set<BlockPos> glas = new HashSet<>(), glasWar = new HashSet<>();

	/** Notsteine in der Wand, die noch gegen den richtigen Block getauscht werden müssen. Vor Lava bleiben sie drin. */
	private static Map<BlockPos, BlockState> tauschen(ClientLevel level, Stash.Merk m, int von) {
		Map<BlockPos, BlockState> l = new HashMap<>();
		for (BlockPos b : nass) {
			BlockState s = plan(level).bloecke.get(b.subtract(mitte(m)));
			if (s != null && b.getY() - mitte(m).getY() >= von && !level.getBlockState(b).canBeReplaced() && !steht(level, m, b, s) && !soll(m, s).isAir()
					&& java.util.Arrays.stream(Direction.values()).noneMatch(d -> level.getFluidState(b.relative(d)).is(net.minecraft.tags.FluidTags.LAVA))) {
				l.put(b, soll(m, s));
			}
		}
		return l;
	}

	/** Läuft hier Wasser oder Lava von draußen herein, wo eine Wand hin soll? */
	private static boolean leck(ClientLevel level, Stash.Merk m, BlockPos b) {
		BlockState s = plan(level).bloecke.get(b.subtract(mitte(m)));
		if (s == null || !Bauplan.voll(s) || level.getFluidState(b).isEmpty()) {
			return false;
		}
		return java.util.Arrays.stream(Direction.values()).anyMatch(d -> d != Direction.DOWN && !level.getFluidState(b.relative(d)).isEmpty()
				&& (!plan(level).bloecke.containsKey(b.relative(d).subtract(mitte(m))) || versteckt(level).contains(b.relative(d).subtract(mitte(m)))));
	}

	private static final String ZURUECK = "Zurück in die Halle";
	private static boolean festgesessen;
	/** So oft ist er hintereinander nach draußen geraten, ohne etwas zu schaffen. */
	private static int vergeblich;
	private static int umwege;

	/** Er sitzt auf einem Sims oder einer Säule fest: ein Platz, von dem aus er an die offenen Stellen kommt. */
	private static BlockPos andererPlatz(ClientLevel level, Stash.Merk m, LocalPlayer p, Set<BlockPos> offen) {
		Set<BlockPos> u = umgebung(level, m, p.blockPosition()).keySet();
		BlockPos beste = null;
		for (Map.Entry<BlockPos, BlockState> e : plan(level).bloecke.entrySet()) {
			BlockPos s = mitte(m).offset(e.getKey());
			if (e.getValue().isAir() && !u.contains(s) && (beste == null || s.distSqr(p.blockPosition()) < beste.distSqr(p.blockPosition())) && begehbar(level, s)
					&& offen.stream().anyMatch(b -> b.distSqr(s) < 14 && b.getY() >= s.getY() - 1)) {
				beste = s;
			}
		}
		return beste != null ? beste : offen.stream().min(Comparator.comparingDouble(b -> b.distSqr(p.blockPosition()))).orElse(null);
	}
	private static int rettungen;

	/** Steht er unter dem Hallenboden, ohne Weg hinauf (in einer Höhle, in einem Loch)? */
	static boolean abgeschnitten(ClientLevel level, Stash.Merk m, LocalPlayer p) {
		if (!p.onGround() || p.getY() > mitte(m).getY() + 0.9) {
			return false;
		}
		return umgebung(level, m, p.blockPosition()).keySet().stream().noneMatch(s -> {
			BlockPos r = s.subtract(mitte(m));
			return r.getY() >= 1 && Math.abs(r.getX()) < 6;
		});
	}

	private static boolean draussen(ClientLevel level, Stash.Merk m, BlockPos b) {
		BlockPos r = b.subtract(mitte(m));
		Bauplan pl = plan(level);
		return Math.abs(r.getX()) > pl.bisX + 1 || Math.abs(r.getZ()) > pl.bisZ + 1;
	}

	/** Der nächste Platz in der Halle, auf dem er stehen kann. */
	private static BlockPos standplatz(ClientLevel level, Stash.Merk m, BlockPos hier) {
		BlockPos beste = null;
		for (Map.Entry<BlockPos, BlockState> e : plan(level).bloecke.entrySet()) {
			BlockPos b = e.getKey();
			if (e.getValue().isAir() && Math.abs(b.getX()) < 6 && b.getY() >= 1) {
				BlockPos s = mitte(m).offset(b);
				if ((beste == null || s.distSqr(hier) < beste.distSqr(hier)) && begehbar(level, s)) {
					beste = s;
				}
			}
		}
		return beste;
	}

	private static int von(Stash.Merk m) {
		int f = BAND[Math.min(m.band, BAND.length - 1)];
		return f == 0 ? -9 : f;
	}

	/** So weit über dem Boden steht er gerade. */
	static int hoehe(Stash.Merk m) {
		return Math.max(1, BAND[Math.min(m.band, BAND.length - 1)]);
	}

	private static int zahl(LocalPlayer p, String n) {
		Item i = item(n);
		return Griff.zaehlen(p, s -> s.is(i));
	}

	/** Schutt: Steine, die er beim Graben bekommt. */
	private static boolean schutt(ItemStack s) {
		return s.is(Items.COBBLED_DEEPSLATE) || s.is(Items.COBBLESTONE) || s.is(Items.TUFF) || s.is(Items.GRANITE) || s.is(Items.DIORITE) || s.is(Items.ANDESITE) || s.is(Items.DIRT)
				|| s.is(Items.GRAVEL) || s.is(Items.RAW_COPPER) || s.is(Items.CLAY_BALL) || s.is(Items.SMOOTH_BASALT) || s.is(Items.POINTED_DRIPSTONE) || s.is(Items.DRIPSTONE_BLOCK)
				|| s.is(Items.LAPIS_LAZULI) || s.is(Items.FLINT) || s.is(Items.ROTTEN_FLESH) || s.is(Items.BONE) || s.is(Items.ARROW) || s.is(Items.STRING)
				|| s.is(Items.SPIDER_EYE) || s.is(Items.GUNPOWDER) || s.is(Items.RAW_IRON) || s.is(Items.RAW_GOLD) || s.is(Items.AMETHYST_SHARD) || s.is(Items.GLOW_LICHEN) || s.is(Items.MOSS_BLOCK);
	}

	// ------------------------------------------------------------------ Was als Nächstes?

	static void planen(Minecraft mc, LocalPlayer p, Stash.Merk m, List<Object[]> plan) {
		ClientLevel level = (ClientLevel) p.level();
		if (band != m.band) {
			band = m.band;
			kaeufe = 0;
			bastelt = 0;
			runde = 0;
			grabFehler = 0;
			umwege = 0;
			vergeblich = 0;
			festgesessen = false;
			versucht.clear();
			obenLassen.clear();
			if (band > 0 && band < BAND.length && m.budget > 0 && Markt.da(mc)) {
				nachrechnen(level, m);
			}
		}
		if (m.band >= BAND.length && !m.eingerichtet && !ausgebessert && nachgeholt < 2) {
			// Fehlt unten noch etwas Wichtiges (kein Geld gehabt, zugebaut)? Dann das Stück mit der Technik noch einmal
			Map<String, Integer> l = new HashMap<>();
			offen(level, m, 1, false).forEach((b, s) -> {
				if (b.getY() - mitte(m).getY() < BAND[4] && (s.is(Blocks.REDSTONE_WIRE) || s.is(Blocks.NOTE_BLOCK) || s.is(Blocks.OBSERVER) || s.hasBlockEntity() || s.getBlock() instanceof net.minecraft.world.level.block.ButtonBlock)) {
					l.merge(s.is(Blocks.REDSTONE_WIRE) ? "redstone" : name(s.getBlock().asItem()), 1, Integer::sum);
				}
			});
			if (!l.isEmpty()) {
				nachgeholt++;
				log("unten fehlt noch {}, macht Stück 6 noch einmal", l);
				m.band = 5;
				Stash.speichern();
				planen(mc, p, m, plan);
				return;
			}
		}
		if (!m.eingerichtet && (draussen(level, m, p.blockPosition()) || m.band >= BAND.length && abgeschnitten(level, m, p)) && !HolBot.gesperrt(mc, ZURUECK)) {
			// Beim Kämpfen oder Weglaufen in eine Höhle nebenan geraten
			BlockPos hin = standplatz(level, m, p.blockPosition());
			if (hin != null) {
				log("ist draußen bei {}, geht zurück nach {}", p.blockPosition().subtract(mitte(m)).toShortString(), hin.subtract(mitte(m)).toShortString());
				if (m.band >= BAND.length && rettungen++ < 3) {
					m.band = BAND.length - 1; // auf dem Weg hinauf geht etwas kaputt: danach noch einmal nachsehen
					Stash.speichern();
				}
				plan.add(new Object[] {ZURUECK, (Runnable) () -> HolBot.geheZu(hin, 1.2, "zurück in die Halle")});
				return;
			}
		}
		if (m.band < BAND.length) {
			ausgebessert = false;
		} else if (!ausgebessert && !HolBot.gesperrt(mc, "Oben ausbessern")) {
			plan.add(new Object[] {"Oben ausbessern", (Runnable) () -> HolBot.schrittStarten("Oben ausbessern", new Ausbessern())});
			return;
		}
		if (m.band >= BAND.length && !m.eingerichtet) {
			// Zum Schluss Wasser, Falltüren, Tiere und Rüstungsständer
			List<Einkauf.Wunsch> l = m.budget > 0 && Markt.da(mc) && kaeufe < 6 ? GrossEinrichten.braucht(level, p, m) : List.of();
			log("Einrichten braucht {}, Budget {}, Markt {}, Käufe {}, nicht da {}", l.stream().map(w -> name(w.item()) + " " + w.anzahl()).toList(), m.budget, Markt.da(mc), kaeufe, Einkauf.NICHT_DA);
			if (!l.isEmpty() && !HolBot.gesperrt(mc, "Einkaufen")) {
				if (platz(p) < 16 && ueberfluessig(p, 64) > 0 || platz(p) < 2 && !HolBot.gesperrt(mc, "Schutt wegwerfen")) {
					plan.add(new Object[] {"Schutt wegwerfen", (Runnable) () -> HolBot.schrittStarten("Schutt wegwerfen", new Wegwerfen(64, 2))});
					return;
				}
				kaufen(plan, m, l);
				return;
			}
			plan.add(new Object[] {"Einrichten", (Runnable) () -> HolBot.schrittStarten("Einrichten", new GrossEinrichten(level, m))});
			return;
		}
		if (m.band >= BAND.length) {
			Set<BlockPos> falsch = new HashSet<>(offen(level, m, -9, true).keySet());
			falsch.addAll(offen(level, m, -9, false).keySet());
			falsch.addAll(tauschen(level, m, -9).keySet());
			int n = falsch.size();
			Map<BlockPos, BlockState> pl = plan(level).bloecke;
			// Wo gar keine Luft daneben ist, steckt die Stelle hinter Kisten und Treppen
			int zuSehen = (int) falsch.stream().map(b -> b.subtract(mitte(m))).filter(b -> java.util.Arrays.stream(Direction.values()).map(b::relative).anyMatch(x -> offenZu(pl, x))).count();
			log("fertig, falsch oder offen: {}, davon zu sehen {}, aufgegeben {}", n, zuSehen, aufgegeben.size());
			plan.add(new Object[] {"Fertig", (Runnable) () -> HolBot.schrittStarten("Fertig", Stash.fertig(n + aufgegeben.size(), zuSehen + aufgegeben.size()))});
			return;
		}
		int von = von(m);
		boolean boden = von < 0;
		boolean kaufen = m.budget > 0 && Markt.da(mc);
		Map<BlockPos, BlockState> weg = offen(level, m, von, true);
		Einkauf.nochmal(hackt(p) < 6 ? 50 : 240, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE, Items.IRON_INGOT);
		int holz = Griff.zaehlen(p, s -> s.is(ItemTags.LOGS)) * 4 + Griff.zaehlen(p, s -> s.is(ItemTags.PLANKS));
		// Werkzeug und Essen
		if (kaufen && kaeufe < 12) {
			List<Einkauf.Wunsch> l = new ArrayList<>();
			if (hackt(p) < Math.min(500, weg.size() + 60) && !weg.isEmpty()) {
				spitzhacke(p, m, l);
				if (l.isEmpty() && zahl(p, "iron_ingot") < 3 && !Einkauf.NICHT_DA.contains(Items.IRON_INGOT)) {
					l.add(new Einkauf.Wunsch(Items.IRON_INGOT, 9, Math.max(m.budget * 0.05, 10_000))); // keine zu kaufen: dann macht er sich welche
				}
			}
			if (Griff.zaehlen(p, HolBot::istEssen) < 6) {
				Item e = Einkauf.NICHT_DA.contains(Items.COOKED_BEEF) ? Items.GOLDEN_CARROT : Items.COOKED_BEEF;
				if (!Einkauf.NICHT_DA.contains(e)) {
					l.add(new Einkauf.Wunsch(e, 32, m.budget * 0.03));
				}
			}
			if (holz < 4 && (zahl(p, "crafting_table") == 0 || hackt(p) < 60 && Einkauf.NICHT_DA.contains(Items.IRON_PICKAXE))) {
				// Werkbänke verkauft kaum jemand: dann eben Holz, daraus macht er sich eine
				List.of(Items.CRAFTING_TABLE, Items.OAK_PLANKS, Items.OAK_LOG, Items.SPRUCE_LOG, Items.BIRCH_LOG, Items.DARK_OAK_LOG).stream().filter(i -> !Einkauf.NICHT_DA.contains(i)).findFirst()
						.ifPresent(i -> l.add(new Einkauf.Wunsch(i, i == Items.CRAFTING_TABLE ? 1 : 4, Math.max(m.budget * 0.01, 2000))));
			}
			if (!l.isEmpty()) {
				if (platz(p) < 3 && !HolBot.gesperrt(mc, "Schutt wegwerfen")) {
					plan.add(new Object[] {"Schutt wegwerfen", (Runnable) () -> HolBot.schrittStarten("Schutt wegwerfen", new Wegwerfen(64, 3))});
					return;
				}
				kaufen(plan, m, l);
				return;
			}
		}
		if (hackt(p) < Math.min(500, weg.size() + 60) && !weg.isEmpty() && zahl(p, "iron_ingot") >= 3 && holz >= 4 && platz(p) >= 2 && !HolBot.gesperrt(mc, "Spitzhacken machen")) {
			plan.add(new Object[] {"Spitzhacken machen", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.IRON_PICKAXE, zahl(p, "iron_pickaxe") + zahl(p, "iron_ingot") / 3)), "Spitzhacken")});
			return;
		}
		if (hackt(p) < Math.min(60, weg.size() + 5) && zahl(p, "cobbled_deepslate") + zahl(p, "cobblestone") >= 6 && !HolBot.gesperrt(mc, "Ersatz-Spitzhacken")) {
			int brauchtPlatz = holz < 4 ? 7 : 3; // Stöcke und Spitzhacken brauchen Platz, und wer erst Holz holen muss, sammelt oben noch mehr ein
			if (platz(p) < brauchtPlatz && !HolBot.gesperrt(mc, "Schutt wegwerfen")) {
				plan.add(new Object[] {"Schutt wegwerfen", (Runnable) () -> HolBot.schrittStarten("Schutt wegwerfen", new Wegwerfen(64, brauchtPlatz))});
				return;
			}
			plan.add(new Object[] {"Ersatz-Spitzhacken", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.STONE_PICKAXE, zahl(p, "stone_pickaxe") + 2)), "Ersatz-Spitzhacken")});
			return;
		}
		if (hackt(p) < 6 && weg.size() > 3 && kaufen && wartet < 40) {
			if (wartet++ == 0) {
				HolBot.melden("Gerade verkauft niemand eine Spitzhacke. Ich warte und schaue jede Minute nach.", true);
			}
			kaeufe = Math.min(kaeufe, 10);
			plan.add(new Object[] {"Auf eine Spitzhacke warten", (Runnable) () -> HolBot.schrittStarten("Auf eine Spitzhacke warten", new Warten())});
			return;
		}
		if (hackt(p) >= 60) {
			wartet = 0;
		}
		if (hackt(p) < 6 && weg.size() > 3) { // ohne Spitzhacke fängt er gar nicht erst an
			plan.add(new Object[] {"Aufhören", (Runnable) () -> HolBot.schrittStarten("Aufhören", new Aufhoeren("SCHLUSS! Meine Spitzhacke ist kaputt, und ich bekomme gerade keine neue. Gib mir bitte eine und sag dann: !baue weiter"))});
			return;
		}
		if (festgesessen && umwege < 6 && !weg.isEmpty()) {
			festgesessen = false;
			BlockPos hin = andererPlatz(level, m, p, weg.keySet());
			if (hin != null) {
				umwege++;
				grabFehler = 0;
				runde = 0;
				log("sitzt fest bei {}, geht hinüber nach {}", p.blockPosition().subtract(mitte(m)).toShortString(), hin.subtract(mitte(m)).toShortString());
				plan.add(new Object[] {"Zum nächsten Stück gehen", (Runnable) () -> HolBot.geheZu(hin, level.getBlockState(hin).isAir() ? 1.2 : 2.6, "zum nächsten Stück")});
				return;
			}
		}
		if (grabFehler > 3) {
			plan.add(new Object[] {"Aufhören", (Runnable) () -> HolBot.schrittStarten("Aufhören", new Aufhoeren("SCHLUSS! Ich komme an " + weg.size() + " Blöcke nicht heran. Schau bitte nach, was im Weg ist, und sag dann: !baue weiter"))});
			return;
		}
		if (!boden && weg.size() > (runde == 0 ? 0 : 3) && !HolBot.gesperrt(mc, "Halle graben")) {
			plan.add(new Object[] {"Halle graben", (Runnable) () -> HolBot.schrittStarten("Halle graben", new Arbeit(true))});
			return;
		}
		// Was fehlt an Material?
		Map<BlockPos, BlockState> hin = offen(level, m, von, false);
		if (boden) {
			hin.putAll(weg);
		}
		hin.putAll(tauschen(level, m, von));
		Map<String, Integer> braucht = new HashMap<>();
		hin.values().forEach(s -> {
			if (!s.isAir()) {
				braucht.merge(s.is(Blocks.REDSTONE_WIRE) ? "redstone" : name(s.getBlock().asItem()), 1, Integer::sum);
			}
		});
		if (m.band == BAND.length - 1) { // was er oben gelassen hat, macht er gleich danach: das Material dafür mitbringen
			for (BlockPos b : obenLassen) {
				BlockPos r = b.subtract(mitte(m));
				BlockState s = plan(level).bloecke.get(r);
				if (s != null && !s.isAir() && !s.is(Blocks.REDSTONE_WIRE) && level.getBlockState(b).canBeReplaced() && !soll(m, s).isAir()
						&& java.util.Arrays.stream(Direction.values()).map(r::relative).anyMatch(x -> offenZu(plan(level).bloecke, x))) {
					braucht.merge(name(soll(m, s).getBlock().asItem()), 1, Integer::sum);
				}
			}
		}
		List<CraftPlan.Wunsch> machen = new ArrayList<>();
		Map<String, Integer> nehmen = new LinkedHashMap<>(braucht);
		for (Map.Entry<String, Rezept> e : MACHEN.entrySet()) {
			int fehlt = nehmen.getOrDefault(e.getKey(), 0) - zahl(p, e.getKey());
			if (fehlt > 0) {
				Rezept r = e.getValue();
				int mal = (fehlt + r.gibt - 1) / r.gibt;
				nehmen.merge(r.aus, mal * r.nimmt, Integer::sum);
				machen.add(0, new CraftPlan.Wunsch(item(e.getKey()), zahl(p, e.getKey()) + mal * r.gibt));
			}
		}
		int steine = nehmen.getOrDefault("cobbled_deepslate", 0);
		List<Einkauf.Wunsch> l = new ArrayList<>();
		if (kaufen && kaeufe < 12) {
			if (kleinkram(level, p, m, nehmen)) {
				planen(mc, p, m, plan);
				return;
			}
			// Nur noch das Zurückgelegte übrig: dann höchstens noch Kisten, Stein gräbt er selbst
			boolean arm = m.band < BAND.length && m.budget - zurueck(m) < 2000;
			if (arm && nehmen.keySet().stream().anyMatch(n -> !n.equals("cobbled_deepslate") && !MACHEN.containsKey(n) && zahl(p, n) < nehmen.get(n))) {
				geldAlle(m, nehmen.entrySet().stream().filter(e -> !e.getKey().equals("cobbled_deepslate") && !MACHEN.containsKey(e.getKey()) && zahl(p, e.getKey()) < e.getValue())
						.map(e -> new Einkauf.Wunsch(item(e.getKey()), e.getValue() - zahl(p, e.getKey()), 0)).toList());
			}
			nehmen.forEach((n, k) -> {
				if (!n.equals("cobbled_deepslate") && !MACHEN.containsKey(n) && zahl(p, n) < k && !Einkauf.NICHT_DA.contains(item(n)) && (!arm || n.equals("chest") && m.budget > 8000)) {
					// Ein Viertel vom Rest, aber mindestens, was die Menge nach den Preisen kostet, die er gesehen hat (sonst fehlen am Ende die Kisten)
					l.add(new Einkauf.Wunsch(item(n), k, Math.max(m.budget * 0.25, Math.min(m.budget * 0.8, kosten(n, k) * 1.5))));
				}
			});
			if (!arm && zahl(p, "cobbled_deepslate") < steine && !Einkauf.NICHT_DA.contains(Items.COBBLED_DEEPSLATE)) {
				l.add(new Einkauf.Wunsch(Items.COBBLED_DEEPSLATE, steine, m.budget * 0.05));
			}
		} else if (!kaufen) {
			boolean neu = false;
			for (Map.Entry<String, Integer> e : nehmen.entrySet()) { // kein Geld: was er nicht hat, gibt es nicht
				String n = e.getKey();
				if (!n.equals("cobbled_deepslate") && !MACHEN.containsKey(n) && zahl(p, n) == 0) {
					neu |= Einkauf.NICHT_DA.add(item(n));
				}
			}
			if (neu) {
				planen(mc, p, m, plan);
				return;
			}
		}
		int stapel = l.stream().mapToInt(w -> (w.anzahl() - Griff.zaehlen(p, s -> s.is(w.item())) + 63) / 64).sum() + (machen.isEmpty() ? 0 : 4);
		if (platz(p) < Math.min(26, stapel + 2) && ueberfluessig(p, steine + 64) > 0) {
			plan.add(new Object[] {"Schutt wegwerfen", (Runnable) () -> HolBot.schrittStarten("Schutt wegwerfen", new Wegwerfen(steine + 64))});
			return;
		}
		// Nur, was auch hineinpasst; den Rest holt er, wenn das verbaut ist
		int frei = machen.isEmpty() ? platz(p) - 1 : Math.max(platz(p) > 2 ? 1 : 0, platz(p) - 4); // auch fast voll noch das Nötigste, aber zwei Plätze bleiben zum Craften
		Einkauf.Wunsch teil = null;
		for (java.util.Iterator<Einkauf.Wunsch> it = l.iterator(); it.hasNext();) {
			Einkauf.Wunsch w = it.next();
			int st = (w.anzahl() - Griff.zaehlen(p, s -> s.is(w.item())) + 63) / 64;
			if (st > frei) {
				it.remove();
				teil = teil == null && frei > 0 ? new Einkauf.Wunsch(w.item(), (Griff.zaehlen(p, s -> s.is(w.item())) / 64 + Math.max(1, frei / 2)) * 64, w.hoechstens()) : teil;
			} else {
				frei -= st;
			}
		}
		if (teil != null && (l.isEmpty() || frei > 0)) {
			l.add(teil); // wenigstens so viel, wie noch hineinpasst
		}
		if (!l.isEmpty()) { // auch wenn es eben etwas nicht gab: der Ersatz dafür ist ein neuer Versuch (kaeufe begrenzt das)
			HolBot.entsperren("Einkaufen");
			log("Band {}: kauft {}", m.band, l.stream().map(w -> name(w.item()) + " " + w.anzahl()).toList());
			kaufen(plan, m, l);
			return;
		}
		// Ohne freien Platz passt das Ergebnis nirgends hin: dann erst verbauen, was er schon hat
		if (!machen.isEmpty() && platz(p) >= 1 && bastelt < 30 && !HolBot.gesperrt(mc, "Material machen")) {
			// Nur, wofür die Zutaten reichen
			Map<String, Integer> da = new HashMap<>();
			List<CraftPlan.Wunsch> geht = new ArrayList<>();
			for (CraftPlan.Wunsch w : machen) {
				String n = name(w.item());
				Rezept r = MACHEN.get(n);
				int alt = da.getOrDefault(n, zahl(p, n)), zutat = da.getOrDefault(r.aus, zahl(p, r.aus));
				int mal = Math.min((w.anzahl() - alt + r.gibt - 1) / r.gibt, zutat / r.nimmt);
				if (mal > 0) {
					da.put(r.aus, zutat - mal * r.nimmt);
					da.put(n, alt + mal * r.gibt);
					geht.add(new CraftPlan.Wunsch(w.item(), alt + mal * r.gibt));
				}
			}
			if (!geht.isEmpty()) {
				// Eins nach dem anderen, sonst verplant er die Zutaten doppelt
				CraftPlan.Wunsch w = geht.get(0);
				int jetzt = zahl(p, name(w.item())), gibt = MACHEN.get(name(w.item())).gibt;
				if (w.anzahl() - jetzt > 48 * gibt) { // auf einmal so viel verplant er nicht
					w = new CraftPlan.Wunsch(w.item(), jetzt + 48 * gibt);
				}
				CraftPlan.Wunsch eins = w;
				bastelt++;
				log("Band {}: macht {} {}", m.band, w.anzahl(), name(w.item()));
				plan.add(new Object[] {"Material machen", (Runnable) () -> HolBot.herstellen(List.of(eins), "Material")});
				return;
			}
		}
		if (!hin.isEmpty() && runde < 4 && !HolBot.gesperrt(mc, "Halle bauen")) {
			plan.add(new Object[] {"Halle bauen", (Runnable) () -> HolBot.schrittStarten("Halle bauen", new Arbeit(false))});
			return;
		}
		if (!hin.isEmpty()) {
			log("Band {}: {} Stellen bleiben erst einmal offen: {}", m.band, hin.size(), hin.entrySet().stream().limit(90).map(e -> e.getKey().subtract(mitte(m)).toShortString() + " " + name(e.getValue().getBlock().asItem())).toList());
		}
		if (!boden && weg.size() > 150) { // nicht die halbe Halle überspringen
			plan.add(new Object[] {"Aufhören", (Runnable) () -> HolBot.schrittStarten("Aufhören", new Aufhoeren("SCHLUSS! Ich komme an " + weg.size() + " Blöcke nicht heran. Schau bitte nach, was im Weg ist, und sag dann: !baue weiter"))});
			return;
		}
		m.band++;
		Stash.speichern();
		dauer(level, m);
		planen(mc, p, m, plan);
	}

	/** Nach jedem Stück sagen, wie weit er ist und wie lange es ungefähr noch dauert (gemessen: gut eine Sekunde je Block graben, knapp eine setzen). */
	private static void dauer(ClientLevel level, Stash.Merk m) {
		int graben = 0, setzen = 0;
		for (Map.Entry<BlockPos, BlockState> e : plan(level).bloecke.entrySet()) {
			BlockPos b = mitte(m).offset(e.getKey());
			if (versteckt(level).contains(e.getKey()) || steht(level, m, b, e.getValue())) {
				continue;
			}
			graben += level.getBlockState(b).canBeReplaced() ? 0 : 1;
			setzen += e.getValue().isAir() || e.getValue().getBlock() instanceof LiquidBlock ? 0 : 1;
		}
		long minuten = Math.round((graben * 1.15 + setzen * 0.9) / 60);
		log("Stück {} von {} fertig, noch {} graben, {} setzen, etwa {} min", m.band, BAND.length, graben, setzen, minuten);
		if (m.band < BAND.length && minuten >= 5) {
			HolBot.melden("Stück " + m.band + " von " + BAND.length + " ist fertig. Es dauert noch ungefähr " + (minuten < 90 ? Math.round(minuten / 5D) * 5 + " Minuten." : String.format(java.util.Locale.GERMAN, "%.1f Stunden.", minuten / 60D).replace(",0", "")), true);
		}
	}

	/** Gestorben und alles weg: erst eine neue Spitzhacke, ein Schwert und Essen kaufen, dann zurück zur Baustelle. */
	static boolean neuAusruesten(Minecraft mc, LocalPlayer p, Stash.Merk m, List<Object[]> plan) {
		if (m.budget <= 0 || !Markt.da(mc) || HolBot.gesperrt(mc, "Einkaufen")) {
			return false;
		}
		List<Einkauf.Wunsch> l = new ArrayList<>();
		if (hackt(p) < 300) {
			spitzhacke(p, m, l);
		}
		if (HolBot.stufe(p, "_sword") < 3 && HolBot.stufe(p, "_axe") < 3 && !Einkauf.NICHT_DA.contains(Items.IRON_SWORD)) {
			l.add(new Einkauf.Wunsch(Items.IRON_SWORD, 1, m.budget * 0.02));
		}
		if (Griff.zaehlen(p, HolBot::istEssen) < 6 && !Einkauf.NICHT_DA.contains(Items.COOKED_BEEF)) {
			l.add(new Einkauf.Wunsch(Items.COOKED_BEEF, 16, m.budget * 0.03));
		}
		ruestung(p, m, l);
		if (l.isEmpty()) {
			return false;
		}
		kaufen(plan, m, l);
		return true;
	}

	/** Mit wenig Geld lieber drei aus Eisen (die ganze Halle frisst rund zehn aus Diamant), sonst Diamant; gibt es die eine nicht, dann die andere. */
	private static void spitzhacke(LocalPlayer p, Stash.Merk m, List<Einkauf.Wunsch> l) {
		Einkauf.HackenWahl w = Einkauf.hacke(GRABEN * (BAND.length - Math.min(m.band, BAND.length - 1)) / (double) BAND.length, m.budget);
		if (w != null && !Einkauf.NICHT_DA.contains(w.item())) {
			boolean diamant = w.item() == Items.DIAMOND_PICKAXE;
			int n = diamant ? 1 : Math.min(3, w.stueck());
			l.add(new Einkauf.Wunsch(w.item(), zahl(p, diamant ? "diamond_pickaxe" : "iron_pickaxe") + n, Math.min(m.budget * 0.6, Math.max(n * w.jede() * 1.6, 20_000))));
			return;
		}
		boolean eisen = m.budget < 3_000_000 && !Einkauf.NICHT_DA.contains(Items.IRON_PICKAXE) || Einkauf.NICHT_DA.contains(Items.DIAMOND_PICKAXE);
		if (!eisen) {
			l.add(new Einkauf.Wunsch(Items.DIAMOND_PICKAXE, zahl(p, "diamond_pickaxe") + 1, Math.max(m.budget * 0.1, Math.min(m.budget * 0.5, 60_000))));
		} else if (!Einkauf.NICHT_DA.contains(Items.IRON_PICKAXE)) {
			l.add(new Einkauf.Wunsch(Items.IRON_PICKAXE, zahl(p, "iron_pickaxe") + 3, Math.max(m.budget * 0.05, Math.min(m.budget * 0.5, 20_000)))); // ohne Werkzeug geht gar nichts, auch wenn das Geld knapp wird
		}
	}

	/** Unten ist es dunkel, und eine Rüstung kostet weniger als alles, was er beim Sterben verliert. */
	static void ruestung(LocalPlayer p, Stash.Merk m, List<Einkauf.Wunsch> l) {
		boolean reich = m.budget > 20_000_000;
		Item[][] teile = {{Items.IRON_CHESTPLATE, Items.DIAMOND_CHESTPLATE}, {Items.IRON_LEGGINGS, Items.DIAMOND_LEGGINGS}, {Items.IRON_HELMET, Items.DIAMOND_HELMET}, {Items.IRON_BOOTS, Items.DIAMOND_BOOTS}};
		String[] endungen = {"_chestplate", "_leggings", "_helmet", "_boots"};
		for (int k = 0; k < 4; k++) {
			Item i = teile[k][reich && !Einkauf.NICHT_DA.contains(teile[k][1]) ? 1 : 0];
			if (HolBot.stufe(p, endungen[k]) < 3 && !Einkauf.NICHT_DA.contains(i)) {
				l.add(new Einkauf.Wunsch(i, 1, m.budget * 0.02));
			}
		}
		if (!p.getOffhandItem().is(Items.SHIELD) && zahl(p, "shield") == 0 && !Einkauf.NICHT_DA.contains(Items.SHIELD)) {
			l.add(new Einkauf.Wunsch(Items.SHIELD, 1, m.budget * 0.02));
		}
	}

	private static void kaufen(List<Object[]> plan, Stash.Merk m, List<Einkauf.Wunsch> liste) {
		double frei = m.budget - zurueck(m);
		boolean kisten = m.band < BAND.length && frei < m.budget * 0.3 && liste.stream().anyMatch(w -> w.item() == Items.CHEST);
		// Wird das Geld knapp, sind die Kisten das Wichtigste: dafür geht er auch an das Zurückgelegte
		List<Einkauf.Wunsch> l = kisten ? liste.stream().filter(w -> w.item() == Items.CHEST).map(w -> new Einkauf.Wunsch(w.item(), w.anzahl(), m.budget * 0.8)).toList() : liste;
		plan.add(new Object[] {"Einkaufen", (Runnable) () -> {
			kaeufe++;
			// Für Wassereimer, Falltüren und Seelensand am Schluss bleibt etwas zurück; nur für Werkzeug geht er da heran
			boolean werkzeug = l.stream().anyMatch(w -> w.item() == Items.IRON_PICKAXE || w.item() == Items.DIAMOND_PICKAXE);
			double zurueck = m.band >= BAND.length || werkzeug ? 0 : kisten ? m.budget * 0.2 : zurueck(m);
			HolBot.schrittStarten("Einkaufen", new Einkauf(l, Math.max(0, m.budget - zurueck), d -> {
				m.budget -= d;
				m.ausgegeben += d;
				Stash.speichern();
			}));
		}});
	}

	private static int hackt(LocalPlayer p) {
		int n = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			n += s.is(ItemTags.PICKAXES) ? s.getMaxDamage() - s.getDamageValue() : 0;
		}
		return n;
	}

	private static int platz(LocalPlayer p) {
		int n = 0;
		for (int i = 0; i < 36; i++) {
			n += p.getInventory().getItem(i).isEmpty() ? 1 : 0;
		}
		return n;
	}

	/** Wie viel Baumaterial die ganze Halle noch braucht (auch die Zutaten); was nicht darin steht, ist kein Baumaterial. */
	private static Map<String, Integer> rest(LocalPlayer p) {
		ClientLevel level = (ClientLevel) p.level();
		Stash.Merk m = Stash.merk(Minecraft.getInstance());
		Map<String, Integer> l = new HashMap<>();
		plan(level).bloecke.forEach((b, s) -> {
			if (s.isAir() || s.getBlock() instanceof LiquidBlock || s.getBlock() instanceof SeagrassBlock) {
				return;
			}
			BlockState w = soll(m, s);
			String n = s.is(Blocks.REDSTONE_WIRE) ? "redstone" : name((w.isAir() ? s : w).getBlock().asItem());
			l.merge(n, versteckt(level).contains(b) || steht(level, m, mitte(m).offset(b), s) ? 0 : 1, Integer::sum);
		});
		MACHEN.forEach((n, r) -> {
			int fehlt = l.getOrDefault(n, 0) - zahl(p, n);
			l.merge(r.aus, fehlt > 0 ? (fehlt + r.gibt - 1) / r.gibt * r.nimmt : 0, Integer::sum);
			l.merge(n, 0, Integer::sum);
		});
		if (m.band >= BAND.length) {
			// Fertig gebaut: Was übrig ist, braucht er zum Einrichten nicht mehr, nur ein wenig für den Boden und das Aquarium
			l.replaceAll((n, k) -> n.equals("polished_deepslate") || n.equals("deepslate_tiles") ? 64 : n.equals("glass") ? 16 : n.equals("soul_sand") ? 7 : 0);
		}
		l.remove("cobbled_deepslate"); // das zählt er selbst
		l.put("bucket", 6); // leere Eimer liegen einzeln herum, mehr braucht er zum Schöpfen nicht
		return l;
	}

	private static Set<String> stoffe;

	/** Gehört das zur großen Halle? Dann wirft das normale Aufräumen es nicht weg, was zu viel ist, weiß nur {@link #uebrig}. */
	static boolean material(ItemStack s) {
		if (stoffe == null && Minecraft.getInstance().level != null) {
			Set<String> l = new HashSet<>(List.of("redstone", "soul_sand", "bucket", "water_bucket", "axolotl_bucket", "armor_stand"));
			plan(Minecraft.getInstance().level).bloecke.values().forEach(b -> l.add(name(b.getBlock().asItem())));
			ERSATZ.values().forEach(l::addAll);
			MACHEN.forEach((n, r) -> l.addAll(List.of(n, r.aus)));
			l.remove("air");
			stoffe = l;
		}
		return stoffe != null && (stoffe.contains(name(s.getItem())) || s.is(ItemTags.WOODEN_TRAPDOORS));
	}

	/** Baumaterial, von dem er auch ohne diesen Stapel genug hat ({@code da} = was er bis hier gezählt hat). */
	private static boolean uebrig(Map<String, Integer> rest, Map<String, Integer> da, ItemStack s) {
		String n = name(s.getItem());
		if (s.isEmpty() || !rest.containsKey(n)) {
			return false;
		}
		int vorher = da.getOrDefault(n, 0);
		da.put(n, vorher + s.getCount());
		return vorher >= rest.get(n);
	}

	/** Wie viele Stapel Schutt er wegwerfen kann, wenn er so viele Tiefenschiefer-Steine behält. */
	private static int ueberfluessig(LocalPlayer p, int behalten) {
		int n = 0, da = 0;
		Map<String, Integer> rest = rest(p), hat = new HashMap<>();
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (s.is(Items.COBBLED_DEEPSLATE)) {
				n += da >= behalten ? 1 : 0;
				da += s.getCount();
			} else {
				n += schutt(s) || uebrig(rest, hat, s) ? 1 : 0;
			}
		}
		return n;
	}

	/** So oft hat er schon vergeblich auf eine Spitzhacke gewartet. */
	private static int wartet;

	/** Eine Minute ruhig stehen bleiben. */
	private static final class Warten implements HolBot.Schritt {
		private int ticks;

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			HolBot.tastenLos(mc);
			return ++ticks > 20 * 60 ? "Ich schaue noch einmal nach." : null;
		}

		@Override
		public String was() {
			return "wartet auf neue Angebote im Auktionshaus";
		}
	}

	private record Aufhoeren(String text) implements HolBot.Schritt {
		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			return text;
		}

		@Override
		public String was() {
			return "hört auf";
		}
	}

	// ------------------------------------------------------------------ Schutt wegwerfen

	private static final class Wegwerfen implements HolBot.Schritt {
		private final int behalten, mindestens;
		private int pause = 6, ticks;
		private Map<String, Integer> rest;
		private Float yaw;

		Wegwerfen(int behalten) {
			this(behalten, 0);
		}

		/** So viele Plätze müssen danach mindestens frei sein, notfalls geht auch billiges Baumaterial weg. */
		Wegwerfen(int behalten, int mindestens) {
			this.behalten = behalten;
			this.mindestens = mindestens;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			HolBot.tastenLos(mc);
			if (++ticks > 20 * 40) {
				return "Genug weggeworfen.";
			}
			if (yaw == null) {
				// Dahin werfen, wo am meisten Platz ist, dann sammelt er es nicht gleich wieder ein
				double best = -1;
				for (int i = 0; i < 16; i++) {
					float y = i * 22.5F;
					Vec3 d = Vec3.directionFromRotation(10, y);
					BlockHitResult h = level.clip(new ClipContext(p.getEyePosition(), p.getEyePosition().add(d.scale(12)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
					double w = h.getLocation().distanceTo(p.getEyePosition());
					if (w > best) {
						best = w;
						yaw = y;
					}
				}
			}
			Mensch.schauen(p, p.getEyePosition().add(Vec3.directionFromRotation(5, yaw).scale(5)), 24F);
			if (--pause > 0) {
				return null;
			}
			int da = 0;
			rest = rest == null ? rest(p) : rest;
			Map<String, Integer> hat = new HashMap<>();
			for (int i = 0; i < 36; i++) {
				ItemStack s = p.getInventory().getItem(i);
				boolean weg = schutt(s) || uebrig(rest, hat, s);
				if (s.is(Items.COBBLED_DEEPSLATE)) {
					weg = da >= behalten;
					da += s.getCount();
				}
				if (weg) {
					mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, i < 9 ? 36 + i : i, 1, ContainerInput.THROW, p);
					pause = Mensch.ticks(2, 4);
					return null;
				}
			}
			if (platz(p) < mindestens) {
				int billig = -1;
				double preis = 0;
				for (int i = 0; i < 36; i++) {
					ItemStack s = p.getInventory().getItem(i);
					String n = name(s.getItem());
					double k = kosten(n, s.getCount()) + s.getCount(); // was gleich viel kostet: der kleinere Stapel
					if (!s.isEmpty() && (s.is(Items.COBBLED_DEEPSLATE) || s.getItem() instanceof BlockItem && rest.containsKey(n) && !n.equals("crafting_table")) && (billig < 0 || k < preis)) {
						billig = i;
						preis = k;
					}
				}
				if (billig < 0) {
					return "!Mein Inventar ist voll, und ich brauche alles davon.";
				}
				log("kein Platz, wirft weg: {}", p.getInventory().getItem(billig));
				mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, billig < 9 ? 36 + billig : billig, 1, ContainerInput.THROW, p);
				pause = Mensch.ticks(3, 5);
				return null;
			}
			return "Der Schutt ist weg.";
		}

		@Override
		public String was() {
			return "wirft den Schutt weg";
		}
	}

	// ------------------------------------------------------------------ Laufen

	/** Flaches fließendes Wasser macht nichts, da läuft er durch. */
	private static boolean fuss(ClientLevel level, BlockPos b) {
		return HolBot.frei(level, b) || level.getBlockState(b).is(Blocks.WATER) && !level.getFluidState(b).isSource();
	}

	private static boolean begehbar(ClientLevel level, BlockPos b) {
		return fuss(level, b) && HolBot.frei(level, b.above()) && !Graben.offen(level, b.below());
	}

	/** Alle Stellen, zu denen er laufen, hüpfen (1) oder herunterspringen (3) kann, die nächste zuerst; Wert = woher. */
	private static LinkedHashMap<BlockPos, BlockPos> umgebung(ClientLevel level, Stash.Merk m, BlockPos start0) {
		BlockPos start = start0;
		LinkedHashMap<BlockPos, BlockPos> da = new LinkedHashMap<>();
		if (!fuss(level, start) || !HolBot.frei(level, start.above())) {
			BlockPos s = start; // er steht am Rand einer Kette, Stufe …
			Vec3 ich = Minecraft.getInstance().player.position();
			start = Direction.Plane.HORIZONTAL.stream().map(s::relative).filter(n -> begehbar(level, n)).min(Comparator.comparingDouble(n -> Vec3.atBottomCenterOf(n).distanceToSqr(ich))).orElse(null);
			da.put(start0, start0); // erst einmal dort hinüber, dann weiter
			if (start == null) {
				return da; // eingesperrt
			}
		}
		BlockPos o = mitte(m);
		Bauplan pl = plan(level);
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		da.put(start, start0);
		q.add(start);
		while (!q.isEmpty() && da.size() < 5000) {
			BlockPos b = q.poll();
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = b.relative(d);
				if (Math.abs(n.getX() - o.getX()) > pl.bisX + 1 || Math.abs(n.getZ() - o.getZ()) > pl.bisZ + 1) {
					continue;
				}
				BlockPos z = null;
				if (begehbar(level, n)) {
					z = n;
				} else if (begehbar(level, n.above()) && HolBot.frei(level, b.above(2))) {
					z = n.above();
				} else if (HolBot.frei(level, n) && HolBot.frei(level, n.above())) {
					for (int i = 1; i <= 3 && z == null && HolBot.frei(level, n.below(i)); i++) {
						z = begehbar(level, n.below(i)) ? n.below(i) : null;
					}
				}
				if (z != null && !da.containsKey(z)) {
					da.put(z, b);
					q.add(z);
				}
			}
		}
		return da;
	}

	/** Unter dem Boden oder hinter der Wand gefangen: dann darf er auch durch fertige Blöcke (die setzt er danach neu). */
	private static boolean notfall;

	/** Fels, durch den er sich einen Gang graben darf: alles, was nicht schon fertig verbaut ist. */
	private static boolean fels(ClientLevel level, Stash.Merk m, BlockPos b) {
		BlockState da = level.getBlockState(b);
		if (!da.getFluidState().isEmpty() || da.getDestroySpeed(level, b) < 0 || da.hasBlockEntity()) {
			return false;
		}
		BlockState s = plan(level).bloecke.get(b.subtract(mitte(m)));
		return s == null ? !name(da.getBlock().asItem()).endsWith("_tiles") : notfall && Bauplan.voll(da) && da.canOcclude() || !steht(level, m, b, s);
	}

	private record Knoten(BlockPos b, double preis) {
	}

	/** Weg mit Graben, wenn eine Säule oder ein Bogen dazwischen ist: durch den Fels außen herum oder unten durch. */
	private static List<BlockPos> tunnel(ClientLevel level, Stash.Merk m, BlockPos start, java.util.function.Predicate<BlockPos> ziel) {
		BlockPos o = mitte(m);
		Bauplan pl = plan(level);
		int rand = draussen(level, m, start) ? 3 : 1; // außen herum durch eine Höhle gilt als draußen, dann ginge er gleich wieder zurück
		Map<BlockPos, BlockPos> her = new HashMap<>();
		Map<BlockPos, Double> preis = new HashMap<>();
		java.util.PriorityQueue<Knoten> q = new java.util.PriorityQueue<>(Comparator.comparingDouble(Knoten::preis));
		q.add(new Knoten(start, 0));
		her.put(start, start);
		preis.put(start, 0D);
		for (int i = 0; i < 25000 && !q.isEmpty(); i++) {
			Knoten k = q.poll();
			BlockPos b = k.b;
			if (k.preis > preis.get(b)) {
				continue;
			}
			if (!b.equals(start) && ziel.test(b)) {
				return weg(her, b);
			}
			BlockPos u = b.below();
			if (fels(level, m, u) && !Graben.offen(level, b.below(2)) && k.preis + 6 < preis.getOrDefault(u, 1e9)) { // gerade hinunter, wenn darunter fester Boden ist
				preis.put(u, k.preis + 6);
				her.put(u, b);
				q.add(new Knoten(u, k.preis + 6));
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				for (int dy = -1; dy <= 1; dy++) {
					BlockPos n = b.relative(d).above(dy);
					if (Math.abs(n.getX() - o.getX()) > pl.bisX + rand || Math.abs(n.getZ() - o.getZ()) > pl.bisZ + rand || Graben.offen(level, n.below()) || selbstWeg(her, b, n.below())) {
						continue;
					}
					double w = 1;
					BlockPos[] muss = dy > 0 ? new BlockPos[] {n, n.above(), b.above(2)} : dy < 0 ? new BlockPos[] {n, n.above(), n.above(2)} : new BlockPos[] {n, n.above()};
					for (BlockPos x : muss) {
						w += HolBot.frei(level, x) ? 0 : fels(level, m, x) ? 5 : 1000;
					}
					double neu = k.preis + w;
					if (w < 1000 && neu < preis.getOrDefault(n, 1e9)) {
						preis.put(n, neu);
						her.put(n, b);
						q.add(new Knoten(n, neu));
					}
				}
			}
		}
		return null;
	}

	/** Hat er den Boden {@code u} auf dem Weg bis {@code b} selbst schon weggegraben (als Platz für den Kopf)? */
	private static boolean selbstWeg(Map<BlockPos, BlockPos> her, BlockPos b, BlockPos u) {
		for (int i = 0; i < 12; i++) {
			if (u.getX() == b.getX() && u.getZ() == b.getZ() && u.getY() >= b.getY() && u.getY() <= b.getY() + 2) {
				return true;
			}
			BlockPos v = her.get(b);
			if (v == null || v.equals(b)) {
				return false;
			}
			b = v;
		}
		return false;
	}

	/** Die Zelle, in der seine Füße stehen; auf einer Kiste ist das die darüber, nicht die Kiste selbst. */
	private static BlockPos stand(LocalPlayer p) {
		return BlockPos.containing(p.getX(), p.getY() + 0.2, p.getZ());
	}

	private static List<BlockPos> weg(Map<BlockPos, BlockPos> von, BlockPos ziel) {
		List<BlockPos> l = new ArrayList<>();
		for (BlockPos b = ziel; !von.get(b).equals(b); b = von.get(b)) {
			l.add(b);
		}
		Collections.reverse(l);
		return l;
	}

	// ------------------------------------------------------------------ Setzen

	record Ziel(BlockPos b, BlockState soll, ItemStack stapel, Vec3 punkt, BlockPos an, Direction seite) {
	}

	static BlockState wird(LocalPlayer p, ItemStack s, BlockHitResult h) {
		return s.getItem() instanceof BlockItem i ? i.getBlock().getStateForPlacement(new BlockPlaceContext(p, InteractionHand.MAIN_HAND, s, h)) : null;
	}

	static boolean richtig(ClientLevel level, BlockPos b, BlockState wird, BlockState soll) {
		return wird != null && (passt(wird, soll) || halbeKiste(level, b, wird, soll));
	}

	/** Wie setzt er von hier aus den Block so, dass er richtig herum steht? null = von hier aus nicht. */
	/** Steht er im Becken und macht vor sich die Scheibe zu? Dann käme er nicht mehr heraus. */
	private static boolean sperrtEin(ClientLevel level, Vec3 auge, BlockPos b, BlockState soll) {
		if (soll.canOcclude() || !Bauplan.voll(soll) || soll.hasBlockEntity()) {
			return false;
		}
		BlockPos o = mitte(Stash.merk(Minecraft.getInstance())), v = b.subtract(o);
		Vec3 a = auge.subtract(Vec3.atCenterOf(b));
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockState da = plan(level).bloecke.get(v.relative(d));
			if (v.getX() * d.getStepX() + v.getZ() * d.getStepZ() > 0 && a.x * d.getStepX() + a.z * d.getStepZ() > 0.5 && da != null && !da.canOcclude() && !Bauplan.voll(da)) {
				return true;
			}
		}
		return false;
	}

	/** Nur Stellen, die er auch trifft, wenn er ein paar Zentimeter daneben steht (fürs Hausdach). */
	static boolean nurSicher;

	private static boolean sicher(ClientLevel level, LocalPlayer p, Vec3 auge, Vec3 q, BlockPos n, Direction seite) {
		for (int i = 0; i < 6; i++) {
			Direction d = Direction.values()[i];
			Vec3 a = auge.add(d.getStepX() * 0.09, d.getStepY() * 0.04, d.getStepZ() * 0.09), r = q.subtract(auge);
			BlockHitResult h = level.clip(new ClipContext(a, a.add(r.scale(1.05)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
			if (h.getType() != HitResult.Type.BLOCK || !h.getBlockPos().equals(n) || h.getDirection() != seite) {
				return false;
			}
		}
		return true;
	}

	static Ziel wie(ClientLevel level, LocalPlayer p, Vec3 oben, BlockPos b, BlockState soll, ItemStack stapel) {
		if (sperrtEin(level, oben, b, soll)) {
			return null;
		}
		float yaw = p.getYRot(), pitch = p.getXRot(), kopf = p.getYHeadRot();
		boolean richtung = soll.hasProperty(BlockStateProperties.HALF) || soll.hasProperty(BlockStateProperties.SLAB_TYPE);
		try {
			for (Direction d : Direction.values()) {
				BlockPos n = b.relative(d);
				if (Graben.offen(level, n) || Sicht.geht(level, n) || level.getBlockState(n).canBeReplaced()) {
					continue;
				}
				Direction seite = d.getOpposite();
				// Am Notenblock setzt er im Schleichen, da sind die Augen tiefer
				Vec3 auge = level.getBlockState(n).is(Blocks.NOTE_BLOCK) && !p.isShiftKeyDown() ? oben.subtract(0, 0.35, 0) : oben;
				for (double u : new double[] {0, 0.32, -0.32}) {
					for (double v : new double[] {0, 0.32, -0.32}) {
						if (d.getAxis() != Direction.Axis.Y && richtung && u == 0) {
							continue;
						}
						Vec3 q = Vec3.atCenterOf(n).add(seite.getStepX() * 0.5 + (d.getAxis() == Direction.Axis.X ? 0 : v), seite.getStepY() * 0.5 + (d.getAxis() == Direction.Axis.Y ? 0 : u),
								seite.getStepZ() * 0.5 + (d.getAxis() == Direction.Axis.Z ? 0 : d.getAxis() == Direction.Axis.Y ? u : v));
						if (auge.distanceTo(q) > p.blockInteractionRange() - 0.2) {
							continue;
						}
						BlockHitResult h = level.clip(new ClipContext(auge, q.subtract(seite.getStepX() * 0.02, seite.getStepY() * 0.02, seite.getStepZ() * 0.02), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
						if (h.getType() != HitResult.Type.BLOCK || !h.getBlockPos().equals(n) || h.getDirection() != seite || nurSicher && !sicher(level, p, auge, q, n, seite)) {
							continue;
						}
						Vec3 w = q.subtract(auge);
						double quer = Math.toDegrees(Math.atan2(Math.abs(w.x), Math.abs(w.z)));
						if (nurSicher && Math.abs(quer - 45) < 4) {
							continue; // genau schräg: mal steht die Treppe so herum, mal so
						}
						p.setYRot((float) Math.toDegrees(Math.atan2(-w.x, w.z)));
						p.setYHeadRot(p.getYRot());
						p.setXRot((float) -Math.toDegrees(Math.atan2(w.y, w.horizontalDistance())));
						if (richtig(level, b, wird(p, stapel, h), soll)) {
							return new Ziel(b, soll, stapel, q, n, seite);
						}
					}
				}
			}
			return null;
		} finally {
			p.setYRot(yaw);
			p.setXRot(pitch);
			p.setYHeadRot(kopf);
		}
	}

	private static ItemStack stapel(LocalPlayer p, BlockState s) {
		Item i = s.is(Blocks.REDSTONE_WIRE) ? Items.REDSTONE : s.getBlock().asItem();
		if (p.getInventory().getSelectedItem().is(i)) {
			return p.getInventory().getSelectedItem();
		}
		for (int k = 0; k < 36; k++) {
			if (p.getInventory().getItem(k).is(i)) {
				return p.getInventory().getItem(k);
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ Oben ausbessern

	private static boolean ausgebessert;

	/**
	 * Was oben noch falsch ist und man sieht (Löcher vom Zurückkommen, Notsteine), macht er zum Schluss von einem
	 * kleinen Gerüst aus richtig. Danach gräbt er das Gerüst unter sich wieder weg.
	 */
	private static final class Ausbessern implements HolBot.Schritt {
		private final Arbeit a = new Arbeit(false);
		private final Set<BlockPos> geht_nicht = new HashSet<>(), hierNicht = new HashSet<>();
		private final Map<BlockPos, Integer> mal = new HashMap<>(), mindestens = new HashMap<>();
		private BlockPos unten, dran;
		private int hoehe, ticks, dauer, pause, fertig, fehler, zuletztFertig;
		private boolean oben, runter;
		private Map<BlockPos, BlockState> gemerkt;
		private int neuIn;

		Ausbessern() {
			a.offen = new HashMap<>();
		}

		private static Map<BlockPos, BlockState> falsch(ClientLevel level, Stash.Merk m, LocalPlayer p) {
			Map<BlockPos, BlockState> l = new HashMap<>(offen(level, m, 5, false));
			l.putAll(tauschen(level, m, 5));
			offen(level, m, 1, true).forEach((b, s) -> l.put(b, soll(m, plan(level).bloecke.get(b.subtract(mitte(m))))));
			Map<BlockPos, BlockState> pl = plan(level).bloecke;
			l.entrySet().removeIf(e -> {
				BlockPos b = e.getKey().subtract(mitte(m));
				return !e.getValue().isAir() && (stapel(p, e.getValue()) == null || java.util.Arrays.stream(Direction.values()).map(b::relative).noneMatch(x -> offenZu(pl, x)));
			});
			return l;
		}

		private boolean von(ClientLevel level, LocalPlayer p, Vec3 auge, BlockPos b, BlockState s) {
			if (Vec3.atCenterOf(b).distanceTo(auge) > WEIT) {
				return false;
			}
			return level.getBlockState(b).canBeReplaced() ? !s.isAir() && s.canSurvive(level, b) && wie(level, p, auge, b, s, stapel(p, s)) != null : a.frei(level, p, auge, b);
		}

		/** Ein Platz am Boden, über dem frei ist und von dem aus er oben an eine der Stellen kommt. */
		private boolean suchen(ClientLevel level, Stash.Merk m, LocalPlayer p) {
			Map<BlockPos, BlockPos> u = umgebung(level, m, p.blockPosition());
			Map<BlockPos, BlockState> pl = plan(level).bloecke;
			// Das Nächste zuerst, nicht kreuz und quer
			List<Map.Entry<BlockPos, BlockState>> der = new ArrayList<>(falsch(level, m, p).entrySet());
			der.sort(Comparator.comparingDouble(e -> Math.hypot(e.getKey().getX() + 0.5 - p.getX(), e.getKey().getZ() + 0.5 - p.getZ())));
			for (Map.Entry<BlockPos, BlockState> e : der) {
				BlockPos b = e.getKey();
				if (geht_nicht.contains(b)) {
					continue;
				}
				BlockPos beste = null;
				int wie = 99;
				for (BlockPos s : u.keySet()) {
					int dx = Math.abs(s.getX() - b.getX()), dz = Math.abs(s.getZ() - b.getZ());
					if (dx > 3 || dz > 3 || dx + dz == 0 || s.getY() > b.getY() || s.getY() <= mitte(m).getY()) {
						continue;
					}
					// Auf Scheiben und Zäunen findet das Gerüst keinen Halt
					boolean fest = level.getBlockState(s.below()).isFaceSturdy(level, s.below(), Direction.UP);
					for (int t = Math.max(mindestens.getOrDefault(b, 0), b.getY() - s.getY() - 5); (fest || t == 0) && t <= b.getY() - s.getY() + 1 && t < wie && t <= 14; t++) {
						boolean frei = true;
						for (int k = 0; k <= t + 2 && frei; k++) {
							BlockState soll = pl.get(s.above(k).subtract(mitte(m)));
							frei = HolBot.frei(level, s.above(k)) && level.getFluidState(s.above(k)).isEmpty() && (k > t + 1 || soll != null && soll.isAir());
						}
						if (!frei) {
							break;
						}
						if (von(level, p, Vec3.atBottomCenterOf(s).add(0, t + 1.62, 0), b, e.getValue())) {
							beste = s;
							wie = t;
							break;
						}
					}
				}
				if (beste == null) {
					geht_nicht.add(b);
					return !falsch(level, m, p).keySet().stream().allMatch(geht_nicht::contains);
				}
				mindestens.put(b, wie + 1); // klappt es so nicht, versucht er es beim nächsten Mal von weiter oben
				if (mal.merge(b, 1, Integer::sum) >= 3) {
					geht_nicht.add(b); // noch dieser Versuch, dann reicht es: sonst baut er immer wieder dasselbe Gerüst
				}
				unten = beste;
				hoehe = wie;
				dran = b;
				oben = runter = false;
				fehler = 0;
				dauer = 0;
				hierNicht.clear();
				a.weg = weg(u, beste);
				log("Gerüst bei {}, {} hoch, für {}", beste.subtract(mitte(m)).toShortString(), wie, b.subtract(mitte(m)).toShortString());
				return true;
			}
			return false;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Stash.Merk m = Stash.merk(mc);
			dauer++;
			if (pause > 0 || a.pause > 0) {
				pause--;
				a.pause--;
				HolBot.tastenLos(mc);
				return null;
			}
			if (unten == null) {
				HolBot.tastenLos(mc);
				// Solange es vorangeht, macht er weiter
				boolean schluss = ++ticks > 20 * 60 * 45 || ticks - zuletztFertig > 20 * 60 * 4;
				if (schluss || !p.onGround()) {
					return schluss ? ende(mc) : null;
				}
				return suchen(level, m, p) ? null : ende(mc);
			}
			ticks++;
			if (!a.weg.isEmpty()) {
				a.laufen(mc, p, level);
				if (dauer > 20 * 40) {
					aufgeben();
				}
				return null;
			}
			boolean saeule = p.getBlockX() == unten.getX() && p.getBlockZ() == unten.getZ();
			if (!saeule) {
				aufgeben();
				return null;
			}
			if (runter) {
				HolBot.tastenLos(mc);
				if (p.onGround() && p.getBlockY() <= unten.getY() || dauer > 20 * 60 * 3) {
					Sicht.loslassen(mc);
					unten = null;
					return null;
				}
				BlockPos b = p.blockPosition().below();
				if (p.onGround() && !level.getBlockState(b).canBeReplaced()) {
					Sicht.durch(mc, p, b, 50F, b::equals);
				}
				return null;
			}
			if (!oben) {
				if (a.hoch != Integer.MIN_VALUE) {
					a.hoch(mc, p, level);
					if (a.hoch == Integer.MIN_VALUE && !a.hochGing && ++fehler > 1) {
						geht_nicht.add(dran);
						runter = true;
						dauer = 0;
					}
					return null;
				}
				if (p.onGround()) {
					if (p.getBlockY() >= unten.getY() + hoehe) {
						oben = true;
						gemerkt = null;
						dauer = 0;
					} else {
						a.hoch = p.getBlockY();
					}
				}
				return null;
			}
			if (a.ziel != null) {
				a.setzen(mc, p, level);
				if (a.ziel == null) {
					fertig++;
					zuletztFertig = ticks;
					gemerkt = null;
				}
				return null;
			}
			HolBot.tastenLos(mc);
			Vec3 auge = p.getEyePosition();
			if (gemerkt == null || --neuIn <= 0) { // die ganze Halle durchsehen kostet, das reicht ab und zu
				gemerkt = falsch(level, m, p);
				gemerkt.keySet().removeIf(b -> b.getX() == unten.getX() && b.getZ() == unten.getZ() && b.getY() < p.getY()); // sein Gerüst
				neuIn = 10;
			}
			Map<BlockPos, BlockState> l = gemerkt;
			if (dran == null || !l.containsKey(dran) || hierNicht.contains(dran) || !von(level, p, auge, dran, l.get(dran))) {
				dran = l.keySet().stream().filter(b -> !hierNicht.contains(b) && von(level, p, auge, b, l.get(b))).min(Comparator.comparingDouble(b -> Vec3.atCenterOf(b).distanceTo(auge))).orElse(null);
				dauer = 0;
			}
			if (dran == null) {
				Sicht.loslassen(mc);
				runter = true;
				dauer = 0;
				return null;
			}
			if (dauer > 20 * 8) { // geht von hier wohl doch nicht
				hierNicht.add(dran);
				geht_nicht.add(dran);
				return null;
			}
			if (level.getBlockState(dran).canBeReplaced()) {
				Sicht.loslassen(mc);
				a.ziel = wie(level, p, auge, dran, l.get(dran), stapel(p, l.get(dran)));
				a.zielTicks = 0;
				a.ruhig = 0;
			} else {
				Sicht.durch(mc, p, dran, 40F, dran::equals);
			}
			return null;
		}

		private void aufgeben() {
			if (dran != null) {
				geht_nicht.add(dran);
			}
			a.weg.clear();
			unten = null;
		}

		private String ende(Minecraft mc) {
			ausgebessert = true;
			Sicht.loslassen(mc);
			HolBot.tastenLos(mc);
			mc.options.keyShift.setDown(false);
			log("Ausbessern fertig nach {} s: {} gesetzt, geht nicht {}", ticks / 20, fertig, geht_nicht.stream().map(b -> b.subtract(mitte(Stash.merk(mc))).toShortString()).toList());
			return "Oben ist ausgebessert.";
		}

		@Override
		public void unterbrochen() {
			a.unterbrochen();
			a.hoch = Integer.MIN_VALUE;
			unten = null; // danach sucht er neu (eine Säule, die noch steht, ist dann eine falsche Stelle)
		}

		@Override
		public String was() {
			return "bessert oben aus";
		}
	}

	// ------------------------------------------------------------------ Graben und Bauen

	private static final class Arbeit implements HolBot.Schritt {
		private final boolean graben;
		private int ticks, pause, zielTicks, ruhig, steht, leer, seit, getan, wegFehler, blind;
		private Map<BlockPos, BlockState> offen = Map.of(), loch = Map.of();
		private BlockPos grab, zuerst, fuer, hin;
		private Ziel ziel;
		private List<BlockPos> weg = new ArrayList<>();
		private final Map<BlockPos, Set<BlockPos>> nichtVon = new HashMap<>();
		private final Set<BlockPos> nirgends = new HashSet<>();
		private int klickAb;
		private final Map<BlockPos, Integer> grabNicht = new HashMap<>();
		private final Map<BlockPos, Integer> dichtMal = new HashMap<>();
		private int standAlt = -1, standSeit, standMal;
		private final Map<BlockPos, Integer> dichtNicht = new HashMap<>();
		private boolean tunnel;
		private final int[] zeit = new int[6];
		private final Set<BlockPos> gewesen = new HashSet<>();
		private int tunnelFehler, damals = -1, leiste = 3;
		private Vec3 letzte = Vec3.ZERO;

		Arbeit(boolean graben) {
			this.graben = graben;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Stash.Merk m = Stash.merk(mc);
			// Ein Rechtsklick auf den Notenblock spielt nur einen Ton: zum Setzen schleichen
			boolean leise = ziel != null && level.getBlockState(ziel.an()).is(Blocks.NOTE_BLOCK);
			mc.options.keyShift.setDown(leise);
			if (p.onGround() && draussen(level, m, p.blockPosition()) && !HolBot.gesperrt(mc, ZURUECK) && standplatz(level, m, p.blockPosition()) != null) {
				vergeblich = getan > 0 ? 0 : vergeblich + 1;
				return ende(mc, "Ich bin aus der Halle geraten, ich gehe zurück.");
			}
			if (++ticks > 20 * 60 * 60) {
				return ende(mc, "!Das dauert zu lange.");
			}
			if (ticks % 600 == 0) {
				log("{} Band {} Runde {}: {} s, offen {}, nirgends {}, bei {}", graben ? "gräbt" : "baut", m.band, runde, ticks / 20, offen.size(), nirgends.size(), p.blockPosition().subtract(mitte(m)).toShortString() + " Zeit " + java.util.Arrays.toString(zeit) + " " + lage(m));
				java.util.Arrays.fill(zeit, 0);
			}
			// Wächter: tut sich eine Minute lang gar nichts, fängt er an dieser Stelle neu an
			int stand = offen.size() * 31 + loch.size() * 7 + getan;
			if (stand != standAlt) {
				standAlt = stand;
				standSeit = ticks;
			} else if (ticks - standSeit > 1200) {
				standSeit = ticks;
				log("nichts tut sich, {}", lage(m));
				if (zuerst != null) {
					dichtNicht.put(zuerst, ticks + 2400);
				}
				if (fuer != null) {
					nirgends.add(fuer);
				}
				zuerst = null;
				fuer = null;
				ziel = null;
				grab = null;
				tunnel = false;
				weg.clear();
				Sicht.loslassen(mc);
				HolBot.tastenLos(mc);
				if (++standMal >= 3) {
					runde++;
					grabFehler += graben ? 1 : 0;
					return ende(mc, "Hier komme ich gerade nicht weiter, ich mache woanders weiter.");
				}
			}
			if (pause > 0) {
				pause--;
				zeit[4] += graben ? 0 : 1;
				HolBot.tastenLos(mc);
				return null;
			}
			if (ticks == 1 || --seit <= 0) {
				seit = 12;
				offen = offen(level, m, von(m), graben);
				if (!graben) {
					loch = von(m) < 0 ? offen(level, m, von(m), true) : new HashMap<>();
					glas.removeIf(b -> level.getBlockState(b).canBeReplaced());
					glas.forEach(b -> loch.put(b, soll(m, plan(level).bloecke.get(b.subtract(mitte(m))))));
					tauschen(level, m, von(m)).forEach((b, s) -> {
						if (stapel(p, s) != null) {
							loch.put(b, s);
						}
					});
				}
				offen.keySet().removeAll(nirgends);
			}
			if (raus != null) {
				HolBot.tastenLos(mc);
				BlockPos r = raus;
				if (HolBot.frei(level, r) || ++rausTicks > 100) {
					raus = null;
					Sicht.loslassen(mc);
				} else {
					Sicht.durch(mc, p, r, 50F, r::equals);
				}
				return null;
			}
			if (hoch != Integer.MIN_VALUE) {
				hoch(mc, p, level);
				return null;
			}
			if (dicht(mc, p, level, m)) {
				return null;
			}
			if (graben && m.band <= 2 && m.umzuege < 3 && ticks % 40 == 0 && amSee(p, level, m)) {
				log("See: {} Quellen gesehen, zieht weiter", see.size());
				m.umzuege++;
				m.unten = false;
				m.wegVon = m.mitte;
				m.mitte = null;
				m.band = 0;
				Stash.speichern();
				HolBot.melden("Hier unten ist ein ganzer See. Ich baue die Stash lieber ein Stück weiter weg, sonst läuft sie voll.", true);
				return ende(mc, "Hier ist zu viel Wasser.");
			}
			if (graben) {
				if (hackt(p) < 6 && offen.size() > 3) {
					return ende(mc, "Meine Spitzhacke ist gleich kaputt, ich brauche eine neue.");
				}
				return graben(mc, p, level, m, offen);
			}
			if (ziel != null) {
				zeit[0]++;
				setzen(mc, p, level);
				return null;
			}
			if (!weg.isEmpty() && !tunnel && !genau && weg.size() > 1 && p.onGround() && ticks % 3 == 0 && unterwegs(p, level)) {
				weg.clear(); // von hier aus geht schon etwas: gleich setzen statt erst vorbeizulaufen
				steht = 0;
				dahin = 0;
				HolBot.tastenLos(mc);
			}
			if (!weg.isEmpty()) {
				zeit[1]++;
				laufen(mc, p, level);
				return null;
			}
			// Beim Boden: ein paar Steine heraus, gleich die neuen hinein
			if (!loch.isEmpty() && (grab != null || offen.entrySet().stream().filter(e -> e.getKey().distSqr(p.blockPosition()) < 16 && geht(level, p, e.getKey(), e.getValue())).count() < 6)) {
				if (grab == null || !loch.containsKey(grab) || level.getBlockState(grab).canBeReplaced()) {
					grab = null;
					Vec3 a = p.getEyePosition();
					for (BlockPos b : loch.keySet().stream().filter(b -> Vec3.atCenterOf(b).distanceTo(a) < WEIT && !unter(p, b) && grabNicht.getOrDefault(b, 0) < ticks)
							.sorted(Comparator.comparingDouble(b -> Vec3.atCenterOf(b).distanceTo(a))).limit(40).toList()) {
						if (Sicht.sichtPunkt(level, p, b) != null) {
							grab = b;
							break;
						}
					}
				}
				if (grab != null) {
					zeit[3]++;
					HolBot.tastenLos(mc);
					if (Sicht.durch(mc, p, grab, 40F, loch::containsKey) == Sicht.NICHT_ZU_SEHEN || ++zielTicks > 80) {
						grabNicht.put(grab, ticks + 400); // von hier geht es nicht, erst einmal ein anderer
						grab = null;
						zielTicks = 0;
					} else if (level.getBlockState(grab).canBeReplaced()) {
						offen.put(grab, loch.remove(grab));
						grab = null;
						zielTicks = 0;
					}
					return null;
				}
			}
			Sicht.loslassen(mc);
			zeit[2]++;
			return bauen(mc, p, level, m);
		}

		/** Der letzte Schritt muss genau in die Mitte der Zelle. */
		private boolean genau;
		private boolean hochGing;

		/** Kann er auf dem Weg schon mindestens zwei Stellen von hier aus setzen? */
		private boolean unterwegs(LocalPlayer p, ClientLevel level) {
			Vec3 a = p.getEyePosition();
			AABB ich = p.getBoundingBox().inflate(0.3);
			int geprueft = 0, gut = 0;
			for (Map.Entry<BlockPos, BlockState> e : offen.entrySet()) {
				BlockPos b = e.getKey();
				if (Vec3.atCenterOf(b).distanceTo(a) > WEIT - 0.2 || ich.intersects(new AABB(b)) || !geht(level, p, b, e.getValue()) || nichtVon.getOrDefault(b, Set.of()).contains(stand(p))) {
					continue;
				}
				if (wie(level, p, a, b, e.getValue(), stapel(p, e.getValue())) != null && ++gut >= 2) {
					return true;
				}
				if (++geprueft >= 8) {
					return false;
				}
			}
			return false;
		}

		private int hoch = Integer.MIN_VALUE, hochTicks, festMal, rausTicks;
		private BlockPos festBei, raus, dahinter;
		private final Map<BlockPos, Integer> hochMal = new HashMap<>();
		/** So viele Ticks läuft er schon auf dieselbe Stelle zu. */
		private int dahin;

		private int notaus;

		/** Eingesperrt (zum Beispiel hinter der Wand)? Dann gräbt er sich in die Halle zurück. */
		private boolean notausgang(ClientLevel level, Stash.Merk m, LocalPlayer p, Map<BlockPos, BlockPos> u) {
			if (u.keySet().stream().anyMatch(s -> drin(level, m, s))) {
				notaus = 0;
				notfall = false;
				return false;
			}
			if (notaus >= 6) {
				return false;
			}
			notfall = ++notaus > 2;
			List<BlockPos> t = tunnel(level, m, stand(p), s -> {
				return drin(level, m, s) && !u.containsKey(s) && begehbar(level, s);
			});
			log("eingesperrt, Notausgang: {} (durch Fertiges {})", t == null ? null : t.size(), notfall);
			if (t == null) {
				return durchsGlas(level, p);
			}
			weg = t;
			tunnel = true;
			steht = 0;
			return true;
		}

		private boolean drin(ClientLevel level, Stash.Merk m, BlockPos s) {
			BlockPos r = s.subtract(mitte(m));
			BlockState b = plan(level).bloecke.get(r);
			return b != null && b.isAir() && Math.abs(r.getX()) < 6 && r.getY() >= 1;
		}

		/** Hinter Glas gefangen: zwei Scheiben zur Mitte hin heraus, von draußen macht er sie wieder zu. */
		private boolean durchsGlas(ClientLevel level, LocalPlayer p) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (hinten(p.blockPosition(), d)) {
					continue;
				}
				for (int i = 1; i <= 4; i++) {
					BlockPos f = p.blockPosition().relative(d, i);
					boolean da = false;
					for (BlockPos n : new BlockPos[] {f, f.above()}) {
						BlockState s = level.getBlockState(n);
						if (Bauplan.voll(s) && !s.canOcclude() && !s.hasBlockEntity() && plan(level).bloecke.get(n.subtract(mitte(Stash.merk(Minecraft.getInstance())))) != null) {
							da |= glas.add(n);
						}
					}
					if (da) {
						log("macht sich durch das Glas frei");
						return true;
					}
					if (!HolBot.frei(level, f)) {
						break;
					}
				}
			}
			return false;
		}

		/** Hat er sich selbst eingebaut? Dann hebt er sich mit einem Stein unter den Füßen heraus. */
		private boolean eingebaut(ClientLevel level, LocalPlayer p, Stash.Merk m, Map<BlockPos, BlockPos> u) {
			BlockPos b = p.blockPosition();
			if (u.size() > 8 || !p.onGround() && !p.isInWater() || !b.equals(stand(p)) || !HolBot.frei(level, b.above(2)) || !Werkbank.hat(p, Werkbank::bauBlock)) {
				return false;
			}
			if (hochMal.getOrDefault(b.above(), 0) + hochMal.getOrDefault(b, 0) > 2) {
				return false; // das hat hier schon ein paarmal nichts gebracht
			}
			// Nur wenn er von dort oben wirklich weiter kommt (ein Block höher, dann noch einen hüpfen)
			return Direction.Plane.HORIZONTAL.stream().map(b::relative).anyMatch(n -> begehbar(level, n.above(2)) && HolBot.frei(level, b.above(3)) || begehbar(level, n.above()));
		}

		/** Hüpfen und einen Stein unter sich setzen. */
		private void hoch(Minecraft mc, LocalPlayer p, ClientLevel level) {
			BlockPos unter = new BlockPos(p.getBlockX(), hoch, p.getBlockZ());
			if (++hochTicks > 100 || p.onGround() && p.getBlockY() > hoch) {
				boolean oben = p.onGround() && p.getBlockY() > hoch || !level.getBlockState(unter).canBeReplaced(); // mitten im Hüpfer zählt nicht
				log("hebt sich heraus: {}", oben);
				hochGing = oben;
				hochMal.merge(unter, 1, Integer::sum);
				hoch = Integer.MIN_VALUE;
				hochTicks = 0;
				mc.options.keyJump.setDown(false);
				return;
			}
			HolBot.tastenLos(mc);
			mc.options.keyShift.setDown(false);
			if (!HolBot.nimm(p, Werkbank::bauBlock)) {
				return;
			}
			if (p.onGround() && hochTicks < 50 && Math.hypot(p.getX() - unter.getX() - 0.5, p.getZ() - unter.getZ() - 0.5) > 0.17) {
				// Erst in die Mitte: am Rand stößt er sich beim Hüpfen am Block daneben den Kopf
				HolBot.gehe(mc, p, Vec3.atBottomCenterOf(unter), false);
				mc.options.keyShift.setDown(true);
				return;
			}
			Mensch.schauen(p, p.getEyePosition().add(0.02, -3, 0), 40F);
			boolean schaut = p.getXRot() > 80F;
			if (p.onGround()) {
				mc.options.keyJump.setDown(schaut);
				return;
			}
			mc.options.keyJump.setDown(p.isInWater());
			BlockHitResult h = Sicht.fadenkreuz(p);
			if (schaut && p.getY() > hoch + 1.02 && level.getBlockState(unter).canBeReplaced() && h != null && h.getBlockPos().equals(unter.below()) && h.getDirection() == Direction.UP) {
				HolBot.gesetztUm = System.currentTimeMillis();
				mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
				p.swing(InteractionHand.MAIN_HAND);
			}
		}

		private String lage(Stash.Merk m) {
			BlockPos o = mitte(m);
			return "dicht " + (zuerst == null ? "-" : zuerst.subtract(o).toShortString()) + ", Ziel " + (ziel == null ? "-" : ziel.b().subtract(o).toShortString()) + ", gräbt " + (grab == null ? "-" : grab.subtract(o).toShortString())
					+ ", Weg " + weg.size() + (weg.isEmpty() ? "" : " über " + weg.get(0).subtract(o).toShortString()) + ", nass " + nass.size() + ", Loch " + loch.size();
		}

		private String ende(Minecraft mc, String text) {
			Sicht.loslassen(mc);
			mc.options.keyShift.setDown(false);
			HolBot.tastenLos(mc);
			if (!graben && Boolean.getBoolean("holbot.debug")) {
				Stash.Merk m = Stash.merk(mc);
				log("noch offen: {}", offen(mc.level, m, von(m), false).entrySet().stream().limit(150).map(e -> e.getKey().subtract(mitte(m)).toShortString().replace(" ", "") + " " + name(e.getValue().getBlock().asItem())).toList());
			}
			log("{} fertig nach {} s: {} gesetzt, {} offen ({}), nebenbei {}", graben ? "Graben" : "Bauen", ticks / 20, getan, offen.size(), text, dazu);
			return text;
		}

		private boolean unter(LocalPlayer p, BlockPos b) {
			return b.getY() < p.getY() && p.getBoundingBox().move(0, -0.6, 0).intersects(new AABB(b));
		}

		/** Unter ihm ist eine Höhle: Da braucht er erst wieder Boden. (Sein eigener Gang ist nur zwei tief.) */
		private boolean loch(ClientLevel level, Stash.Merk m, BlockPos b) {
			int h = b.getY() - mitte(m).getY();
			return von(m) > 1 && h == von(m) - 1 && plan(level).bloecke.containsKey(b.subtract(mitte(m)).above()) && level.getBlockState(b).isAir() && level.getBlockState(b.below()).isAir()
					&& level.getBlockState(b.below(2)).isAir();
		}

		/** Läuft Wasser oder Lava herein: die Quelle mit einem Stein zumachen. Löcher im Boden auch. */
		private boolean dicht(Minecraft mc, LocalPlayer p, ClientLevel level, Stash.Merk m) {
			if (ticks % 5 != 0 && zuerst == null) {
				return false;
			}
			Vec3 a = p.getEyePosition();
			dichtNicht.values().removeIf(t -> t < ticks);
			if (zuerst == null || !loch(level, m, zuerst) && level.getFluidState(zuerst).isEmpty()) {
				zuerst = null;
				BlockPos o = mitte(m);
				for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-4, -3, -4), p.blockPosition().offset(4, 5, 4))) {
					BlockState s = plan(level).bloecke.get(b.subtract(o));
					var f = level.getFluidState(b);
					if (s == null || !loch(level, m, b) && (f.isEmpty() || !f.isSource() && !f.is(net.minecraft.tags.FluidTags.LAVA) && !leck(level, m, b)) || p.getBoundingBox().intersects(new AABB(b)) || Vec3.atCenterOf(b).distanceTo(a) > WEIT || dichtNicht.containsKey(b) || !Griff.setzbar(level, p, a, b)) {
						continue;
					}
					zuerst = b.immutable();
					break;
				}
			}
			if (zuerst == null) {
				return false;
			}
			ziel = null;
			Sicht.loslassen(mc);
			Griff.eilig = true;
			BlockState s = plan(level).bloecke.get(zuerst.subtract(mitte(m)));
			boolean wand = s != null && Bauplan.voll(s) && !level.getFluidState(zuerst).isEmpty();
			ItemStack gut = wand && !soll(m, s).isAir() ? stapel(p, soll(m, s)) : null;
			if (wand) {
				nass.add(zuerst);
			}
			int r = Griff.setzen(mc, p, zuerst, gut != null ? x -> x.is(gut.getItem()) : Werkbank::bauBlock);
			Griff.eilig = false;
			if (!wand) {
				stopfen.put(zuerst, level.getGameTime() + 20 * 240);
			}
			if (r == Griff.GEHT_NICHT || r == Griff.FEHLT) {
				int mal = dichtMal.merge(zuerst, 1, Integer::sum);
				dichtNicht.put(zuerst, ticks + (mal < 2 ? 200 : mal < 4 ? 1200 : 12000)); // immer seltener, sonst kommt er zu nichts anderem
				zuerst = null;
			}
			return true;
		}

		private String graben(Minecraft mc, LocalPlayer p, ClientLevel level, Stash.Merk m, Map<BlockPos, BlockState> l) {
			if (!weg.isEmpty()) {
				zeit[3]++;
				laufen(mc, p, level);
				return null;
			}
			zeit[4]++;
			if (grab != null && (!l.containsKey(grab) || level.getBlockState(grab).canBeReplaced())) {
				l.remove(grab);
				grab = null;
			}
			if (grab == null) {
				zielTicks = 0;
				blind = 0;
				Vec3 a = p.getEyePosition();
				Vec3 blick = p.getViewVector(1F); // was ungefähr vor ihm liegt, zuerst: das spart das Umdrehen
				BlockPos notfalls = null;
				for (BlockPos b : l.keySet().stream().filter(b -> Vec3.atCenterOf(b).distanceTo(a) < WEIT && !nichtVon.getOrDefault(b, Set.of()).contains(stand(p)))
						.sorted(Comparator.comparingDouble(b -> Vec3.atCenterOf(b).distanceTo(a) - (b.getY() - p.getBlockY()) * 0.5 - 3 * blick.dot(Vec3.atCenterOf(b).subtract(a).normalize()))).toList()) {
					if (Sicht.sichtPunkt(level, p, b) != null) {
						if (!unter(p, b)) {
							grab = b;
							break;
						}
						notfalls = notfalls == null && !Graben.offen(level, b.below()) ? b : notfalls;
					}
				}
				grab = grab == null ? notfalls : grab;
			}
			if (grab != null) {
				leer = 0;
				HolBot.tastenLos(mc);
				var fk = Sicht.fadenkreuz(p);
				int was = fk != null && fk.getBlockPos().equals(grab) ? 0 : fk != null && l.containsKey(fk.getBlockPos()) ? 1 : 2;
				zeit[was]++;
				blind = was == 2 ? blind + 1 : 0;
				if (blind > 25) {
					log("trifft {} nicht, davor {}", grab.subtract(mitte(m)).toShortString(), fk == null ? null : fk.getBlockPos().subtract(mitte(m)).toShortString());
				}
				if (++zielTicks > 160 || blind > 25 || Sicht.durch(mc, p, grab, 60F, l::containsKey) == Sicht.NICHT_ZU_SEHEN) {
					nichtVon.computeIfAbsent(grab, x -> new HashSet<>()).add(stand(p));
					grab = null;
				}
				return null;
			}
			Sicht.loslassen(mc);
			if (l.isEmpty()) {
				if (++leer < 15) {
					return null;
				}
				return ende(mc, "Dieses Stück ist ausgegraben.");
			}
			if (!p.onGround() && !p.isInWater()) {
				return null; // im Sprung rechnet er sonst von zu weit oben
			}
			Map<BlockPos, BlockPos> u = umgebung(level, m, stand(p));
			if (eingebaut(level, p, m, u)) {
				hoch = p.getBlockY();
				return null;
			}
			for (BlockPos s : u.keySet()) {
				Vec3 a = Vec3.atBottomCenterOf(s).add(0, 1.62, 0);
				for (BlockPos b : l.keySet()) {
					if (Vec3.atCenterOf(b).distanceTo(a) < WEIT - 0.5 && !nichtVon.getOrDefault(b, Set.of()).contains(s) && !s.equals(stand(p)) && frei(level, p, a, b)) {
						weg = weg(u, s);
						tunnel = false;
						fuer = b;
						hin = s;
						steht = 0;
						return null;
					}
				}
			}
			if (++leer < 20) {
				HolBot.tastenLos(mc);
				return null;
			}
			if (obenLassen(m, l.keySet())) {
				leer = 0;
				return null;
			}
			if (tunnelFehler < 6) {
				List<BlockPos> t = tunnel(level, m, stand(p), s -> !gewesen.contains(s) && java.util.stream.Stream.of(s, s.above(), s.north(), s.south(), s.east(), s.west(), s.above().north(), s.above().south(), s.above().east(), s.above().west(), s.above(2))
						.anyMatch(l::containsKey));
				log("Gang zum nächsten Stück: {}", t == null ? null : t.size());
				if (t != null) {
					gewesen.add(t.get(t.size() - 1));
					weg = t;
					tunnel = true;
					leer = 0;
					return null;
				}
			}
			if (notausgang(level, m, p, u)) {
				return null;
			}
			log("kommt an {} nicht heran, z. B. {}", l.size(), l.keySet().stream().limit(8).map(b -> b.subtract(mitte(m)).toShortString()).toList());
			boolean viele = l.size() > 40;
			aufgegeben.addAll(viele && (runde < 2 || l.size() > 150) ? Set.of() : l.keySet());
			festgesessen = viele;
			runde++;
			grabFehler += viele ? 1 : 0;
			return ende(mc, viele ? "Da komme ich nicht hin, ich versuche es noch einmal." : "Dieses Stück ist ausgegraben.");
		}

		private boolean frei(ClientLevel level, LocalPlayer p, Vec3 auge, BlockPos b) {
			for (Direction d : Direction.values()) {
				Vec3 q = Vec3.atCenterOf(b).add(d.getStepX() * 0.48, d.getStepY() * 0.48, d.getStepZ() * 0.48);
				BlockHitResult h = level.clip(new ClipContext(auge, q, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
				if (h.getType() == HitResult.Type.MISS || h.getBlockPos().equals(b)) {
					return true;
				}
			}
			return false;
		}

		private boolean geht(ClientLevel level, LocalPlayer p, BlockPos b, BlockState s) {
			return level.getBlockState(b).canBeReplaced() && !versucht(b) && stapel(p, s) != null && s.canSurvive(level, b) && (runde > 1 || !davor(level, p, b, s)) && (runde > 2 || !drahtFehlt(level, p, b, s));
		}

		/** Redstone, das er damit zubauen würde, kommt zuerst (nur worauf es liegen muss, darf vorher hin). */
		private boolean drahtFehlt(ClientLevel level, LocalPlayer p, BlockPos b, BlockState s) {
			if (s.is(Blocks.REDSTONE_WIRE)) {
				return false;
			}
			BlockPos o = mitte(Stash.merk(Minecraft.getInstance()));
			for (Direction d : Direction.values()) {
				BlockPos n = b.relative(d);
				BlockState w = d == Direction.UP || !level.getBlockState(n).canBeReplaced() || aufgegeben.contains(n) ? null : plan(level).bloecke.get(n.subtract(o));
				if (w == null || !w.is(Blocks.REDSTONE_WIRE) || stapel(p, w) == null) {
					continue;
				}
				BlockState unten = plan(level).bloecke.get(n.below().subtract(o));
				if (w.canSurvive(level, n) || unten != null && stapel(p, unten) != null) {
					return true;
				}
			}
			return false;
		}

		/** Glas vor einem Licht: erst das Licht dahinter, sonst kommt er da nie mehr hin. */
		private boolean davor(ClientLevel level, LocalPlayer p, BlockPos b, BlockState s) {
			if (s.canOcclude()) {
				// Zwei Werfer übereinander: der untere zuerst, sonst verdeckt der obere die Fläche dahinter
				if (s.getBlock() instanceof net.minecraft.world.level.block.DispenserBlock) {
					return offenDa(level, p, b.below());
				}
				// Ein Block, der später ringsum verbaut ist, geht nur von oben: erst den, dann den darüber
				return nurVonOben(level, b.below()) && offenDa(level, p, b.below());
			}
			if (offenDa(level, p, b.below())) {
				return true; // eine Treppe steht nicht auf einem Loch im Boden
			}
			if (offenDa(level, p, b.above())) {
				return true; // Glas und Treppen an der Decke: erst der Block darüber, danach kommt er nicht mehr heran
			}
			boolean glas = Bauplan.voll(s) && !s.hasBlockEntity();
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (!hinten(b, d)) {
					continue;
				}
				// Beim Aquarium sind es zwei Scheiben: auch durch das Becken bis zur Rückwand schauen
				for (int i = 1; i <= (glas ? 4 : 1); i++) {
					BlockPos n = b.relative(d, i);
					if (offenDa(level, p, n) || offenDa(level, p, n.below()) && nurVonOben(level, n.below())) {
						return true; // auch die Reihe darunter: über die obere Kiste hinweg sieht er sie nicht mehr
					}
					BlockState w = plan(level).bloecke.get(n.subtract(mitte(Stash.merk(Minecraft.getInstance()))));
					if (w == null || w.canOcclude()) {
						break;
					}
				}
			}
			return false;
		}

		private boolean nurVonOben(ClientLevel level, BlockPos b) {
			Map<BlockPos, BlockState> pl = plan(level).bloecke;
			BlockPos r = b.subtract(mitte(Stash.merk(Minecraft.getInstance())));
			BlockState s = pl.get(r);
			return s != null && s.canOcclude() && Direction.Plane.HORIZONTAL.stream().map(r::relative).noneMatch(n -> pl.containsKey(n) && pl.get(n).isAir());
		}

		/** Fehlt dort noch ein voller Block, den er dabei hat (in der ersten Runde auch einer, den er erst noch kauft)? */
		private boolean offenDa(ClientLevel level, LocalPlayer p, BlockPos n) {
			BlockState s = level.getBlockState(n).canBeReplaced() && !aufgegeben.contains(n) ? offenBei(level, n) : null;
			return s != null && !s.isAir() && (runde == 0 || stapel(p, s) != null);
		}

		private boolean hinten(BlockPos b, Direction d) {
			BlockPos v = b.subtract(mitte(Stash.merk(Minecraft.getInstance())));
			return v.getX() * d.getStepX() + v.getZ() * d.getStepZ() > 0;
		}

		/** Der volle Block, der laut Plan dort hin muss (oder null). */
		private BlockState offenBei(ClientLevel level, BlockPos n) {
			Stash.Merk m = Stash.merk(Minecraft.getInstance());
			BlockPos r = n.subtract(mitte(m));
			BlockState s = plan(level).bloecke.get(r);
			// Was erst mit einem anderen Stück drankommt, darauf braucht hier nichts zu warten
			return s == null || !Bauplan.voll(s) || r.getY() < von(m) || obenLassen.contains(n) || versteckt(level).contains(r) || GrossEinrichten.spaeter(r) ? null : soll(m, s);
		}

		/** Hier fehlt Redstone, und er kommt nicht mehr heran: was davor sitzt, noch einmal weg. */
		private boolean drahtFrei(ClientLevel level, Stash.Merk m, BlockPos draht) {
			Map<BlockPos, BlockState> pl = plan(level).bloecke;
			ArrayDeque<BlockPos> q = new ArrayDeque<>(List.of(draht));
			Set<BlockPos> war = new HashSet<>(q);
			boolean neu = false;
			while (!q.isEmpty()) {
				BlockPos b = q.poll();
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos n = b.relative(d);
					BlockState s = pl.get(n.subtract(mitte(m)));
					if (s == null || !war.add(n)) {
						continue;
					}
					if (s.is(Blocks.REDSTONE_WIRE)) {
						q.add(n);
					} else if (Bauplan.voll(s) && !s.hasBlockEntity() && !s.is(Blocks.NOTE_BLOCK) && !(s.getBlock() instanceof ObserverBlock) && !level.getBlockState(n).canBeReplaced()
							&& java.util.Arrays.stream(Direction.values()).anyMatch(k -> pl.getOrDefault(n.relative(k).subtract(mitte(m)), Blocks.STONE.defaultBlockState()).isAir()) && glasWar.add(n)) {
						glas.add(n);
						log("macht {} noch einmal auf, dahinter fehlt Redstone bei {}", n.subtract(mitte(m)).toShortString(), draht.subtract(mitte(m)).toShortString());
						neu = true;
					}
				}
			}
			return neu;
		}

		/** Stellen hinter schon gesetztem Glas: das Glas muss noch einmal heraus. true = da ist etwas zu tun. */
		private boolean glasWeg(ClientLevel level, Stash.Merk m) {
			boolean neu = false;
			for (Map.Entry<BlockPos, BlockState> x : offen(level, m, von(m), false).entrySet()) {
				BlockPos b = x.getKey();
				if (x.getValue().is(Blocks.REDSTONE_WIRE)) {
					neu |= drahtFrei(level, m, b);
					continue;
				}
				// Loch im Boden unter einer Treppe: die Treppe noch einmal weg
				BlockState auf = level.getBlockState(b.above()), oben = plan(level).bloecke.get(b.above().subtract(mitte(m)));
				if (oben != null && !oben.isAir() && !oben.canOcclude() && !auf.canBeReplaced() && !auf.canOcclude() && !auf.hasBlockEntity() && glasWar.add(b.above())) {
					glas.add(b.above());
					neu = true;
				}
				for (Direction d : Direction.Plane.HORIZONTAL) {
					for (int i = 1; i <= 4; i++) {
						BlockPos f = b.relative(d.getOpposite(), i);
						BlockState s = level.getBlockState(f), soll = plan(level).bloecke.get(f.subtract(mitte(m)));
						if (!hinten(f, d) || soll == null || soll.canOcclude() || s.canOcclude()) {
							break;
						}
						if (!soll.isAir() && Bauplan.voll(s) && !s.hasBlockEntity() && glasWar.add(f)) {
							glas.add(f);
							neu = true;
						}
					}
				}
			}
			if (neu) {
				log("nimmt {} Glas noch einmal heraus", glas.size());
				seit = 0;
			}
			return neu;
		}

		private boolean versucht(BlockPos b) {
			return versucht.getOrDefault(b, 0) > 5 + runde * 4;
		}

		private String bauen(Minecraft mc, LocalPlayer p, ClientLevel level, Stash.Merk m) {
			HolBot.tastenLos(mc);
			Vec3 a = p.getEyePosition();
			AABB ich = p.getBoundingBox().inflate(0.02);
			ItemStack hand = p.getInventory().getSelectedItem();
			Vec3 blick = p.getViewVector(1F); // was in Blickrichtung liegt, zuerst: das spart das Umdrehen
			List<BlockPos> nah = offen.keySet().stream().filter(b -> Vec3.atCenterOf(b).distanceTo(a) < WEIT + 0.3 && !ich.intersects(new AABB(b)) && geht(level, p, b, offen.get(b))
					&& !nichtVon.getOrDefault(b, Set.of()).contains(stand(p)))
					.sorted(Comparator.comparingDouble(b -> (hand.is(offen.get(b).getBlock().asItem()) ? 0 : Werkbank.leisteMit(p, x -> x.is(offen.get(b).getBlock().asItem())) >= 0 ? 3 : 5) + Vec3.atCenterOf(b).distanceTo(a) * 0.6 - b.getY() * 0.8 + 3 * Math.acos(Math.clamp(blick.dot(Vec3.atCenterOf(b).subtract(a).normalize()), -1, 1)) - (partner(level, b, offen.get(b)) ? 9 : 0))).toList();
			for (BlockPos b : nah) {
				ziel = wie(level, p, a, b, offen.get(b), stapel(p, offen.get(b)));
				if (ziel != null) {
					zielTicks = 0;
					ruhig = 0;
					leer = 0;
					setzen(mc, p, level); // gleich hinschauen
					return null;
				}
			}
			// Woanders hin: für die nächste offene Stelle einen Platz suchen, von dem aus es geht
			if (!p.onGround() && !p.isInWater()) {
				return null; // im Sprung rechnet er sonst von zu weit oben
			}
			Map<BlockPos, BlockPos> u = umgebung(level, m, stand(p));
			if (eingebaut(level, p, m, u)) {
				hoch = p.getBlockY();
				return null;
			}
			Map<BlockPos, List<BlockPos>> spalten = new HashMap<>();
			u.keySet().forEach(s -> spalten.computeIfAbsent(new BlockPos(s.getX(), 0, s.getZ()), x -> new ArrayList<>()).add(s));
			Map<BlockPos, Integer> nr = new HashMap<>();
			u.keySet().forEach(s -> nr.put(s, nr.size()));
			int oben = bis(m) == Integer.MAX_VALUE ? bis(m) : mitte(m).getY() + bis(m);
			List<BlockPos> l = offen.entrySet().stream().filter(e -> geht(level, p, e.getKey(), e.getValue())).map(Map.Entry::getKey)
					.toList();
			// Der Weg zählt, nicht die Luftlinie: hinter dem Geländer ist es oft gleich nebenan und trotzdem 50 Schritte weit
			Map<BlockPos, Integer> tiefe = new HashMap<>();
			u.forEach((s, von) -> tiefe.put(s, s.equals(von) ? 0 : tiefe.getOrDefault(von, 0) + 1));
			Map<BlockPos, Double> weit = new HashMap<>();
			for (BlockPos b : l) {
				int nahe = 400;
				for (int x = -3; x <= 3; x++) {
					for (int z = -3; z <= 3; z++) {
						for (BlockPos s : spalten.getOrDefault(new BlockPos(b.getX() + x, 0, b.getZ() + z), List.of())) {
							if (Math.abs(s.getY() + 1.6 - b.getY() - 0.5) < 3.5 && tiefe.get(s) < nahe && !nichtVon.getOrDefault(b, Set.of()).contains(s)) {
								nahe = tiefe.get(s);
							}
						}
					}
				}
				weit.put(b, nahe + Vec3.atCenterOf(b).distanceTo(a) * 0.3 - b.getY() * 1.2 + (b.getY() >= oben ? 200 : 0)); // Reste ganz oben zuletzt
			}
			l = l.stream().sorted(Comparator.comparingDouble(weit::get)).toList();
			int probiert = 0;
			long start = System.nanoTime();
			for (BlockPos b : l) {
				// Der Rest kommt im nächsten Tick dran, sonst ruckelt das Spiel
				if (++probiert > 25 || probiert > 1 && System.nanoTime() - start > 8_000_000L) {
					probiert = 26;
					break;
				}
				List<BlockPos> st = new ArrayList<>();
				for (int x = -4; x <= 4; x++) {
					for (int z = -4; z <= 4; z++) {
						for (BlockPos s : spalten.getOrDefault(new BlockPos(b.getX() + x, 0, b.getZ() + z), List.of())) {
							if (Vec3.atBottomCenterOf(s).add(0, 1.62, 0).distanceTo(Vec3.atCenterOf(b)) < WEIT && !b.equals(s) && !b.equals(s.above()) && !nichtVon.getOrDefault(b, Set.of()).contains(s)) {
								st.add(s);
							}
						}
					}
				}
				st.sort(Comparator.comparingInt(nr::get));
				BlockPos beste = null;
				double wert = 0;
				int gut = 0;
				for (BlockPos s : st) {
					if (gut >= 5 || beste != null && System.nanoTime() - start > 8_000_000L) {
						break;
					}
					if (wie(level, p, Vec3.atBottomCenterOf(s).add(0, 1.62, 0), b, offen.get(b), stapel(p, offen.get(b))) != null) {
						if (s.equals(stand(p))) {
							// Er steht schon da, nur nicht genau in der Mitte
							if (Math.hypot(p.getX() - s.getX() - 0.5, p.getZ() - s.getZ() - 0.5) < 0.3) {
								nichtVon.computeIfAbsent(b, x -> new HashSet<>()).add(s);
								continue;
							}
							beste = s;
							break;
						}
						// Lieber einen Schritt weiter, wenn er von dort gleich viel mehr setzen kann
						gut++;
						Vec3 e = Vec3.atBottomCenterOf(s).add(0, 1.62, 0);
						long viele = l.stream().filter(x -> Vec3.atCenterOf(x).distanceTo(e) < WEIT - 0.3).count();
						double w = Math.min(40, viele + 1) / (weg(u, s).size() + 5D);
						if (w > wert) {
							wert = w;
							beste = s;
						}
					}
				}
				if (beste != null) {
					if (Boolean.getBoolean("holbot.debug") && weg(u, beste).size() > 14) {
						log("läuft weit ({}) für {} {}, offen {}, geprüft {}", weg(u, beste).size(), b.subtract(mitte(m)).toShortString(), name(offen.get(b).getBlock().asItem()), l.size(), probiert);
					}
					genau = beste.equals(stand(p)); // von irgendwo in der Zelle ging es nicht, also genau in die Mitte
					weg = genau ? new ArrayList<>(List.of(beste)) : weg(u, beste);
					steht = 0;
					leer = 0;
					fuer = b;
					hin = beste;
					return null;
				}
				nirgends.add(b);
			}
			offen.keySet().removeAll(nirgends);
			if (probiert > 25) {
				return null;
			}
			if (getan != damals) { // jetzt hängt anderes daneben, daran geht es vielleicht
				tunnelFehler = getan > damals + 5 ? 0 : tunnelFehler;
				damals = getan;
				nirgends.clear();
				seit = 0;
				return null;
			}
			if (tunnelFehler < 6 && vergeblich < 4) {
				Map<BlockPos, BlockState> r = offen(level, m, von(m), false);
				obenLassen(m, r.keySet());
				long vor = System.nanoTime();
				notfall = false;
				List<BlockPos> t = r.isEmpty() ? null : tunnel(level, m, stand(p), s -> {
					if (u.containsKey(s) || !begehbar(level, s)) {
						return false;
					}
					Vec3 e = Vec3.atBottomCenterOf(s).add(0, 1.62, 0);
					return r.entrySet().stream().anyMatch(x -> Vec3.atCenterOf(x.getKey()).distanceTo(e) < WEIT && !nichtVon.getOrDefault(x.getKey(), Set.of()).contains(s) && geht(level, p, x.getKey(), x.getValue())
							&& wie(level, p, e, x.getKey(), x.getValue(), stapel(p, x.getValue())) != null);
				});
				if (System.nanoTime() - vor > 100_000_000L) {
					log("Suche nach einem Gang: {} ms", (System.nanoTime() - vor) / 1_000_000);
				}
				tunnelFehler += t == null ? 2 : 0; // nicht jeden Tick dasselbe suchen
				if (t != null) {
					log("Gang auf die andere Seite: {} nach {}, offen {}", t.size(), t.get(t.size() - 1).subtract(mitte(m)).toShortString(), r.size());
					weg = t;
					tunnel = true;
					nirgends.clear();
					tunnelFehler++;
					return null;
				}
			}
			if (notausgang(level, m, p, u)) {
				return null;
			}
			boolean material = offen(level, m, von(m), false).values().stream().anyMatch(s -> stapel(p, s) == null);
			if (++leer < 15) {
				return null;
			}
			if (!loch.isEmpty() && leer < 20 * 20) {
				// Zum nächsten Stück Boden, das noch heraus muss
				for (BlockPos s : u.keySet()) {
					Vec3 e = Vec3.atBottomCenterOf(s).add(0, 1.62, 0);
					if (!s.equals(stand(p)) && loch.keySet().stream().anyMatch(b -> !b.equals(s.below()) && grabNicht.getOrDefault(b, 0) < ticks && Vec3.atCenterOf(b).distanceTo(e) < WEIT - 0.7 && frei(level, p, e, b))) {
						weg = weg(u, s);
						steht = 0;
						return null;
					}
				}
				return null;
			}
			if (!material && runde < 2 && glasWeg(level, m)) {
				leer = 0;
				return null;
			}
			if (!material || getan == 0) {
				runde += getan == 0 && runde > 0 ? 2 : 1; // zweimal nichts gegangen: dann nicht noch einmal alles ablaufen
			}
			if (material) {
				Map<String, Integer> f = new java.util.TreeMap<>();
				offen(level, m, von(m), false).values().stream().filter(s -> stapel(p, s) == null).forEach(s -> f.merge(name(s.getBlock().asItem()), 1, Integer::sum));
				log("fehlt: {}, Käufe {}, gebastelt {}, Platz {}, gesetzt {}", f, kaeufe, bastelt, platz(p), getan);
				if (getan > 0) { // es geht voran: dann darf er auch wieder einkaufen und basteln
					kaeufe = Math.min(kaeufe, 6);
					bastelt = 0;
				}
			}
			return ende(mc, material ? "Mir fehlt noch Material." : "Dieses Stück ist verkleidet.");
		}

		/** Die zweite Hälfte einer Kiste, deren erste schon steht: gleich danach, damit sie zusammenwachsen. */
		private boolean partner(ClientLevel level, BlockPos b, BlockState s) {
			return s.getBlock() instanceof ChestBlock && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE && level.getBlockState(b.relative(ChestBlock.getConnectedDirection(s))).is(s.getBlock());
		}

		/** Auf dem Weg zum Ziel zeigt das Fadenkreuz oft schon auf eine andere Stelle, an die derselbe Block muss: gleich mitnehmen. */
		private boolean nebenbei(Minecraft mc, LocalPlayer p, ClientLevel level, BlockHitResult h) {
			if (ticks < klickAb || h == null || h.getType() != HitResult.Type.BLOCK) {
				return false;
			}
			BlockPos c = h.getBlockPos().relative(h.getDirection());
			BlockState s = offen.get(c);
			ItemStack hand = p.getInventory().getSelectedItem();
			if (s == null || c.equals(ziel.b) || !Bauplan.voll(s) || !hand.is(s.getBlock().asItem()) || p.getBoundingBox().inflate(0.02).intersects(new AABB(c)) || !geht(level, p, c, s)
					|| Sicht.geht(level, h.getBlockPos()) || level.getBlockState(h.getBlockPos()).is(Blocks.NOTE_BLOCK) || sperrtEin(level, p.getEyePosition(), c, s) || !richtig(level, c, wird(p, hand, h), s)) {
				return false;
			}
			HolBot.gesetztUm = System.currentTimeMillis();
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
			versucht.merge(c, 1, Integer::sum);
			getan++;
			dazu++;
			offen.remove(c);
			klickAb = ticks + Mensch.ticks(3, 5);
			return true;
		}

		private int dazu;

		private void setzen(Minecraft mc, LocalPlayer p, ClientLevel level) {
			HolBot.tastenLos(mc);
			BlockPos b = ziel.b;
			Item i = ziel.stapel.isEmpty() ? null : ziel.stapel.getItem();
			if (i == null || !level.getBlockState(b).canBeReplaced() || ++zielTicks > 45) {
				if (zielTicks > 45) {
					nichtVon.computeIfAbsent(b, x -> new HashSet<>()).add(stand(p));
				}
				ziel = null;
				return;
			}
			if (!inDieHand(mc, p, i)) {
				zeit[5]++;
				return;
			}
			boolean ruhe = Mensch.flott(p, ziel.punkt, 50F);
			BlockHitResult h = Sicht.fadenkreuz(p);
			if (nebenbei(mc, p, level, h)) {
				return;
			}
			if (h == null || h.getType() != HitResult.Type.BLOCK || !h.getBlockPos().relative(h.getDirection()).equals(b) || Sicht.geht(level, h.getBlockPos())
					|| !richtig(level, b, wird(p, p.getInventory().getSelectedItem(), h), ziel.soll)) {
				ruhig = 0;
				if (ruhe && zielTicks > 20) {
					zielTicks += 5;
				}
				return;
			}
			if (level.getBlockState(h.getBlockPos()).is(Blocks.NOTE_BLOCK) && !p.isShiftKeyDown()) {
				return;
			}
			var block = ziel.soll.getBlock();
			boolean dreht = ziel.soll.hasProperty(BlockStateProperties.HORIZONTAL_FACING) || ziel.soll.hasProperty(BlockStateProperties.FACING);
			// Der Server muss seinen Blick kennen, sonst steht das Teil falsch herum
			if (++ruhig < (block instanceof ObserverBlock || block instanceof DispenserBlock ? 5 : dreht ? 3 : 1)) {
				return;
			}
			if (ticks < klickAb) {
				return; // so schnell klickt niemand
			}
			HolBot.gesetztUm = System.currentTimeMillis();
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
			versucht.merge(b, 1, Integer::sum);
			getan++;
			offen.remove(b);
			ziel = null;
			klickAb = ticks + Mensch.ticks(3, 5); // beim Warten schaut er schon zum nächsten
			if (seit > 3 && dreht) {
				seit = 3;
			}
		}

		/** Aus dem Inventar mit der Zifferntaste auf einen der hinteren Plätze der Leiste, immer reihum. */
		private boolean inDieHand(Minecraft mc, LocalPlayer p, Item i) {
			if (p.getInventory().getSelectedItem().is(i) || Werkbank.leisteMit(p, s -> s.is(i)) >= 0 || p.containerMenu != p.inventoryMenu || !p.containerMenu.getCarried().isEmpty()) {
				return HolBot.nimm(p, s -> s.is(i));
			}
			for (int k = 9; k < 36; k++) {
				if (p.getInventory().getItem(k).is(i)) {
					int frei = -1;
					for (int v = 0; v < 9 && frei < 0; v++) {
						leiste = leiste >= 8 ? 0 : leiste + 1;
						ItemStack s = p.getInventory().getItem(leiste);
						if (s.isEmpty() || !s.is(ItemTags.PICKAXES) && !s.is(ItemTags.SWORDS) && !s.is(ItemTags.AXES) && !HolBot.istEssen(s) && !s.is(Items.SHIELD)) {
							frei = leiste;
						}
					}
					mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, k, Math.max(0, frei), ContainerInput.SWAP, p);
					pause = Mensch.ticks(4, 8);
					return false;
				}
			}
			return false;
		}

		private void laufen(Minecraft mc, LocalPlayer p, ClientLevel level) {
			BlockPos n = weg.get(0);
			// Auf ebener Strecke geradeaus statt im Zickzack
			int weit = 0;
			for (int i = 1; i < Math.min(9, weg.size()) && weg.get(i).getY() == p.getBlockY() && n.getY() == p.getBlockY(); i++) {
				if (geradeaus(level, p.position(), Vec3.atBottomCenterOf(weg.get(i)))) {
					weit = i;
				}
			}
			for (int i = 0; i < weit; i++) {
				weg.remove(0);
			}
			n = weg.get(0);
			if (tunnel) {
				int y = p.getBlockY();
				List<BlockPos> muss = new ArrayList<>(List.of(n.above(), n));
				if (n.getX() == p.getBlockX() && n.getZ() == p.getBlockZ() && n.getY() < y) {
					muss = new ArrayList<>(List.of(p.blockPosition().below())); // gerade hinunter
				} else if (n.getY() > y) {
					muss.add(0, p.blockPosition().above(2));
				} else if (n.getY() < y) {
					muss.add(0, n.above(2));
				}
				for (BlockPos x : muss) {
					if (!HolBot.frei(level, x) && level.getFluidState(x).isEmpty()) {
						HolBot.tastenLos(mc);
						Stash.Merk m = Stash.merk(mc);
						if (++zielTicks > 200 || !fels(level, m, x) || Sicht.durch(mc, p, x, 60F, y2 -> fels(level, m, y2)) == Sicht.NICHT_ZU_SEHEN && zielTicks > 40) {
							weg.clear();
							zielTicks = 0;
							tunnelFehler++;
						}
						steht = 0;
						return;
					}
				}
				Sicht.loslassen(mc);
			}
			Vec3 z = Vec3.atBottomCenterOf(n);
			double d = Math.hypot(p.getX() - z.x, p.getZ() - z.z);
			boolean letzter = weg.size() == 1;
			if (d < (letzter && (graben || tunnel || genau) ? 0.25 : letzter ? 0.5 : 0.4) && Math.abs(p.getY() - n.getY()) < 0.6 && p.onGround()) {
				weg.remove(0);
				steht = 0;
				dahin = 0;
				zielTicks = 0;
				if (weg.isEmpty()) {
					tunnel = false;
					genau = false;
					notfall = false;
					wegFehler = 0;
					HolBot.tastenLos(mc);
					pause = 2;
				}
				return;
			}
			steht = letzte.distanceToSqr(p.position()) < 0.0009 ? steht + 1 : Math.max(0, steht - 1);
			letzte = p.position();
			dahin = n.equals(dahinter) ? dahin + 1 : 0;
			dahinter = n;
			if (steht > 30 || dahin > 140 || !tunnel && !begehbar(level, n) && Math.abs(n.getY() - p.getY()) < 1.5 && HolBot.frei(level, n.below())) {
				BlockPos o = mitte(Stash.merk(mc));
				log("hängt bei {} auf dem Weg nach {} ({} Schritte, Gang {}), frei {} {} {}, Boden {}", p.position().subtract(Vec3.atLowerCornerOf(o)), n.subtract(o).toShortString(), weg.size(), tunnel, HolBot.frei(level, n),
						HolBot.frei(level, n.above()), HolBot.frei(level, p.blockPosition().above(2)), level.getBlockState(n.below()).getBlock());
				weg.clear();
				steht = 0;
				dahin = 0;
				HolBot.tastenLos(mc);
				// Dreimal an derselben Stelle: Da steht etwas Dünnes im Weg (Leuchtstab, Kette), das muss kurz heraus
				festMal = p.blockPosition().equals(festBei) ? festMal + 1 : 1;
				festBei = p.blockPosition();
				if (festMal >= 3) {
					festMal = 0;
					Vec3 zu = Vec3.atBottomCenterOf(n).subtract(p.position());
					Direction d2 = Direction.getApproximateNearest(zu.x, 0, zu.z);
					for (BlockPos b : new BlockPos[] {festBei, festBei.above(), festBei.relative(d2), festBei.relative(d2).above()}) {
						BlockState s = level.getBlockState(b);
						if (!HolBot.frei(level, b) && s.getFluidState().isEmpty() && !s.hasBlockEntity() && !s.isCollisionShapeFullBlock(level, b)) {
							raus = b;
							rausTicks = 0;
							log("macht sich frei: {} bei {}", s.getBlock(), b.subtract(o).toShortString());
							return;
						}
					}
				}
				if (tunnel) {
					tunnel = false;
					tunnelFehler++;
					return;
				}
				if (fuer != null && ++wegFehler > 2) {
					nichtVon.computeIfAbsent(fuer, x -> new HashSet<>()).add(hin); // da kommt er nicht hin
					wegFehler = 0;
				}
				return;
			}
			HolBot.gehe(mc, p, z, n.getY() > p.getY() + 0.6);
			if (letzter && d < 1.2) {
				mc.options.keySprint.setDown(false);
				if (d < 0.6) {
					mc.options.keyUp.setDown(mc.options.keyUp.isDown() && p.tickCount % 3 == 0);
				}
			}
			if (n.getY() <= p.getY() + 0.6) {
				mc.options.keyJump.setDown(false);
			}
		}

		private boolean geradeaus(ClientLevel level, Vec3 a, Vec3 b) {
			double l = a.distanceTo(b);
			int y = (int) Math.floor(a.y + 0.01);
			for (double t = 0; t <= l; t += 0.25) {
				Vec3 v = a.lerp(b, t / Math.max(0.01, l));
				for (int e = 0; e < 4; e++) {
					if (!begehbar(level, BlockPos.containing(v.x + (e < 2 ? 0.32 : -0.32), y, v.z + ((e & 1) == 0 ? 0.32 : -0.32)))) {
						return false;
					}
				}
			}
			return true;
		}

		@Override
		public void unterbrochen() {
			ziel = null;
			grab = null;
			zuerst = null;
			weg.clear();
			Griff.eilig = false;
			Minecraft.getInstance().options.keyShift.setDown(false);
			Sicht.loslassen(Minecraft.getInstance());
		}

		@Override
		public String was() {
			int gesamt = BAND.length;
			return (graben ? "gräbt die große Stash aus" : "baut die große Stash") + " (Stück " + Math.min(gesamt, Stash.merk(Minecraft.getInstance()).band + 1) + " von " + gesamt + ", noch " + (offen.size() + loch.size()) + " Blöcke)";
		}
	}
}
