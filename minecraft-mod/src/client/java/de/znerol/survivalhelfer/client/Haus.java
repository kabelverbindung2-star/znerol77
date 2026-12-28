package de.znerol.survivalhelfer.client;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import de.znerol.survivalhelfer.CraftPlan;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * "!haus" (seit 1.58.0): Der Hol-Bot sucht einen Platz, holt das Material und baut ein Haus mit Tür, Kisten, Ofen, Fackeln und
 * einem Feld. "!haus besser" macht es Stück für Stück schöner. Er vergleicht jedes Mal den Bauplan mit der Welt, deshalb kann er
 * jederzeit aufhören und später weitermachen.
 */
final class Haus {
	private Haus() {
	}

	/** Läuft der Modus gerade? */
	static boolean an;
	/** "!haus besser": nach dem Bauen weiter verbessern. */
	static boolean besser;
	/** "!haus zaubern": Zaubertisch ins Haus und die Ausrüstung verzaubern. */
	static boolean zaubern;
	/** "!haus dorf": Das Haus soll neben ein Dorf. */
	static boolean dorf;
	/** "!haus bewohner": einen Dorfbewohner nach Hause holen. */
	static boolean bewohner;

	// ------------------------------------------------------------------ Merken (je Welt)

	static final class Merk {
		/** Mitte vom Boden (der Block, auf dem man steht). */
		int[] mitte;
		/** Wann er zuletzt den Auftrag bekam, hier zu bauen (für "baue weiter"). */
		long zuletzt;
		/** Wohin die Tür zeigt (0–3 wie {@link Direction#from2DDataValue}). */
		int tuer;
		int[] feld;
		boolean fertig;
		/** Was beim letzten Hinsehen noch gefehlt hat (Stämme, Stein, Bretter), falls er gerade weit weg ist. */
		int[] fehlt;
		/** Steht der Zaubertisch schon? */
		boolean tisch;
		/** Ist das eigene Bett als Startpunkt gesetzt (nach dem Tod geht es zu Hause weiter)? */
		boolean start;
		/** Tiergehege: Bodenblock in der Mitte, und wann die Tiere zuletzt Weizen bekommen haben. */
		int[] gehege;
		/** Zuckerrohrbeet: das Wasserloch in der Mitte. */
		int[] beet;
		/** Das Dorf (die Glocke), neben dem das Haus steht oder stehen soll. */
		int[] dorf;
		/** Frühere Häuser, Felder und Gehege (nach !haus neu): die baut er auch nicht ab. */
		List<int[]> alt;
		long gefuettert = -1000000;
		/** Plätze mit einem Dorfbewohner im Boot (umzäunt), und wo der nächste hin soll. */
		List<int[]> staende;
		int[] standZiel;
		/** Bauart: 0 = bis 1.86 (Bruchstein mit Pyramidendach, bleibt so gültig), 1 = Fachwerk mit Satteldach. */
		int art;
		/** So viele Zierteile gehen hier nicht (Hang, Baum …): die versucht er nicht jedes Mal wieder. */
		int zierRest;
	}

	private static Map<String, Merk> alle;

	private static Path datei() {
		return FabricLoader.getInstance().getConfigDir().resolve("survivalhelfer-haus.json");
	}

	static Merk merk(Minecraft mc) {
		if (alle == null) {
			alle = new HashMap<>();
			try {
				if (Files.exists(datei())) {
					Map<String, Merk> da = new Gson().fromJson(Files.readString(datei()), new TypeToken<Map<String, Merk>>() {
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
		return alle.computeIfAbsent(w == null ? "?" : w, k -> new Merk());
	}

	static void speichern() {
		try {
			Files.writeString(datei(), new Gson().toJson(alle));
		} catch (IOException e) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Haus: konnte nicht speichern", e);
		}
	}

	static void vergessen(Minecraft mc) {
		Merk m = merk(mc);
		kastenSetzen(m);
		// Das alte Haus bleibt geschützt, sonst nähme er es als Steinbruch für das neue
		for (Kasten k : new Kasten[] {kasten, feldKasten, zaunKasten, beetKasten}) {
			if (k != null) {
				m.alt = m.alt == null ? new ArrayList<>() : m.alt;
				m.alt.add(new int[] {k.a.getX(), k.a.getY(), k.a.getZ(), k.b.getX(), k.b.getY(), k.b.getZ()});
			}
		}
		while (m.alt != null && m.alt.size() > 40) {
			m.alt.remove(0);
		}
		m.mitte = null;
		m.feld = null;
		m.fehlt = null;
		m.gehege = null;
		m.beet = null;
		m.start = false;
		m.tisch = false;
		m.zierRest = 0;
		m.fertig = false;
		kasten = null;
		feldKasten = null;
		zaunKasten = null;
		beetKasten = null;
		kastenSetzen(m);
		speichern();
	}

	static BlockPos ort(int[] a) {
		return a == null ? null : new BlockPos(a[0], a[1], a[2]);
	}

	// ------------------------------------------------------------------ Schutz: das eigene Haus nicht abbauen

	private record Kasten(BlockPos a, BlockPos b) {
		boolean drin(BlockPos p) {
			return p.getX() >= a.getX() && p.getX() <= b.getX() && p.getY() >= a.getY() && p.getY() <= b.getY() && p.getZ() >= a.getZ() && p.getZ() <= b.getZ();
		}
	}

	/** Liest auch der Wegfinder in seinem eigenen Thread. */
	private static volatile Kasten kasten, feldKasten, zaunKasten, beetKasten;
	private static volatile List<Kasten> alte = List.of();
	private static Object kastenWelt;

	/** Gehört der Block zum eigenen Haus oder Feld? Dann lässt der Bot ihn bei allem anderen in Ruhe. */
	static boolean gehoert(BlockPos b) {
		Kasten k = kasten, f = feldKasten, z = zaunKasten, r = beetKasten;
		return k != null && k.drin(b) || f != null && f.drin(b) || z != null && z.drin(b) || r != null && r.drin(b) || alt(b) || Dorf.gehoert(b) || Stash.gehoert(b);
	}

	/** Steht er im oder dicht am eigenen Haus? Dann wohin, bevor er zu graben anfängt (null = weit genug weg). */
	static BlockPos hinausZumGraben(Minecraft mc, LocalPlayer p) {
		Kasten k = kasten;
		if (k == null || p.getY() < k.a.getY() - 1 || p.getY() > k.b.getY() + 2 || p.getX() < k.a.getX() - 6 || p.getX() > k.b.getX() + 7
				|| p.getZ() < k.a.getZ() - 6 || p.getZ() > k.b.getZ() + 7) {
			return null;
		}
		Merk m = merk(mc);
		BlockPos o = ort(m.mitte);
		return o == null ? null : o.relative(tuer(m), 24);
	}

	private static boolean alt(BlockPos b) {
		for (Kasten k : alte) {
			if (k.drin(b)) {
				return true;
			}
		}
		return false;
	}

	static void kastenPruefen(Minecraft mc) {
		Stash.pruefen(mc);
		if (mc.level == null) {
			kasten = null;
			feldKasten = null;
			zaunKasten = null;
			beetKasten = null;
			kastenWelt = null;
			return;
		}
		if (kastenWelt == mc.level) {
			return;
		}
		kastenWelt = mc.level;
		kasten = null;
		feldKasten = null;
		zaunKasten = null;
		beetKasten = null;
		alte = List.of();
		if (mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
			kastenSetzen(merk(mc));
		}
	}

	static void kastenSetzen(Merk m) {
		BlockPos h = ort(m.mitte), f = ort(m.feld), g = ort(m.gehege);
		List<Kasten> l = new ArrayList<>();
		if (m.alt != null) {
			for (int[] a : m.alt) {
				l.add(new Kasten(new BlockPos(a[0], a[1], a[2]), new BlockPos(a[3], a[4], a[5])));
			}
		}
		if (m.staende != null) {
			for (int[] a : m.staende) {
				l.add(new Kasten(new BlockPos(a[0] - 2, a[1] - 1, a[2] - 2), new BlockPos(a[0] + 2, a[1] + 1, a[2] + 2)));
			}
		}
		alte = l;
		BlockPos z = ort(m.beet);
		beetKasten = z == null ? null : new Kasten(z.offset(-1, -1, -1), z.offset(1, 1, 1));
		zaunKasten = g == null ? null : new Kasten(g.offset(-3, 0, -3), g.offset(3, 1, 3));
		int weit = m.art == 0 ? 4 : 5; // mit Dachüberstand und Vordach
		kasten = h == null ? null : new Kasten(h.offset(-weit, 0, -weit), h.offset(weit, m.art == 0 ? 8 : 10, weit));
		feldKasten = f == null ? null : new Kasten(f.offset(-3, -1, -3), f.offset(3, 1, 3));
	}

	// ------------------------------------------------------------------ Bauplan

	private enum Teil {
		STAMM, WAND, BRETT, GLAS, LUFT
	}

	/** Ein Block im Plan: seitlich (rechts), hoch (1 = über dem Boden), vor (zur Tür), Fußhöhe beim Setzen. */
	private record Platz(int x, int h, int z, Teil teil, int fuss) {
	}

	/** Alte Häuser (Pyramidendach): nur noch zum Fertigbauen und Ausbessern. */
	private static final List<Platz> PLAN_ALT = new ArrayList<>();
	private static final List<Platz> PLAN_NEU = new ArrayList<>();
	/** Die letzte Dachluke setzt er beim Heruntergehen. */
	private static final Map<Long, Teil> SOLL_ALT = new HashMap<>();
	private static final Map<Long, Teil> SOLL_NEU = new HashMap<>();

	private static List<Platz> plan(Merk m) {
		return m.art == 0 && m.mitte != null ? PLAN_ALT : PLAN_NEU;
	}

	private static long schluessel(int x, int h, int z) {
		return BlockPos.asLong(x, h, z);
	}

	private static void ring(int r, int h, int fuss, Teil teil) {
		// Ecken zuerst, dann die Seiten: so ist immer schon ein Nachbar da
		for (int runde = 0; runde < 2; runde++) {
			for (int x = -r; x <= r; x++) {
				for (int z = -r; z <= r; z++) {
					boolean rand = Math.max(Math.abs(x), Math.abs(z)) == r, ecke = Math.abs(x) == r && Math.abs(z) == r;
					if (!rand || ecke != (runde == 0)) {
						continue;
					}
					boolean tuer = r == 3 && x == 0 && z == 3 && h <= 2;
					Teil t = tuer ? Teil.LUFT : h <= 4 && r == 3 ? ecke ? Teil.STAMM : Teil.WAND : teil;
					if (t != Teil.LUFT) {
						PLAN_ALT.add(new Platz(x, h, z, t, fuss));
					}
					SOLL_ALT.put(schluessel(x, h, z), t);
				}
			}
		}
	}

	static {
		ring(3, 1, 1, Teil.WAND);
		ring(3, 2, 1, Teil.WAND);
		ring(3, 3, 3, Teil.WAND);
		ring(3, 4, 3, Teil.WAND);
		ring(3, 5, 4, Teil.BRETT);
		ring(2, 5, 4, Teil.BRETT);
		ring(2, 6, 5, Teil.BRETT);
		ring(1, 6, 5, Teil.BRETT);
		ring(1, 7, 6, Teil.BRETT);
		PLAN_ALT.add(new Platz(0, 7, 0, Teil.BRETT, 5));
		SOLL_ALT.put(schluessel(0, 7, 0), Teil.BRETT);
		neuesHaus();
	}

	/**
	 * Fachwerkhaus: Sockel aus Bruchstein, Eckpfosten, Bretterwände, steiles Satteldach (First von der Tür nach hinten). Braucht etwa so viel
	 * Material wie das alte und geht genauso ganz von der Säule in der Mitte aus. Innen (bis h 6 über der Mitte) bleibt alles frei.
	 */
	private static void neuesHaus() {
		for (int h = 1; h <= 5; h++) {
			for (int runde = 0; runde < 2; runde++) {
				for (int x = -3; x <= 3; x++) {
					for (int z = -3; z <= 3; z++) {
						boolean ecke = Math.abs(x) == 3 && Math.abs(z) == 3;
						if (Math.max(Math.abs(x), Math.abs(z)) != 3 || ecke != (runde == 0)) {
							continue;
						}
						Teil t = x == 0 && z == 3 && h <= 2 ? Teil.LUFT : h == 1 && !ecke || h == 5 && Math.abs(x) == 3 ? Teil.WAND : h <= 4 && ecke ? Teil.STAMM : Teil.BRETT;
						neu(x, h, z, t, h <= 2 ? 1 : h == 5 ? 4 : 3);
					}
				}
			}
		}
		// Je Reihe erst die Giebel, dann von beiden Enden zur Mitte: so hängt jeder Block schon an einem anderen
		for (int h = 6; h <= 8; h++) {
			int b = 8 - h;
			for (int z = 3; z >= 0; z--) {
				for (int seite = z == 0 ? 1 : -1; seite <= 1; seite += 2) {
					for (int x = b; x >= 0; x--) {
						if (x < b && z < 3) {
							continue;
						}
						Teil t = x == b ? Teil.WAND : Teil.BRETT;
						int fuss = h == 8 && z == 0 ? 6 : h - 1;
						neu(x, h, z * seite, t, fuss);
						if (x > 0) {
							neu(-x, h, z * seite, t, fuss);
						}
					}
				}
			}
		}
	}

	private static void neu(int x, int h, int z, Teil t, int fuss) {
		if (t != Teil.LUFT) {
			PLAN_NEU.add(new Platz(x, h, z, t, fuss));
		}
		SOLL_NEU.put(schluessel(x, h, z), t);
	}

	private static Direction tuer(Merk m) {
		return Direction.from2DDataValue(m.tuer);
	}

	/** Vom Bauplan in die Welt. */
	private static BlockPos welt(Merk m, int x, int h, int z) {
		Direction vor = tuer(m), rechts = vor.getCounterClockWise();
		return ort(m.mitte).relative(rechts, x).relative(vor, z).above(h);
	}

	/** Gehört an diese Stelle im Haus ein Möbel (dann bleibt es stehen)? */
	static boolean moebelPlatz(LocalPlayer p, BlockPos b) {
		Merk m = merk(Minecraft.getInstance());
		return m.mitte != null && MOEBEL.stream().anyMatch(t -> welt(m, t.x, t.h, t.z).equals(b) && t.da.test(p.level().getBlockState(b)));
	}

	private static boolean stein(BlockState s) {
		return s.is(Blocks.COBBLESTONE) || s.is(Blocks.COBBLED_DEEPSLATE) || s.is(Blocks.STONE) || s.is(Blocks.STONE_BRICKS)
				|| s.is(Blocks.MOSSY_COBBLESTONE);
	}

	private static boolean steinItem(ItemStack s) {
		return s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE);
	}

	private static boolean passt(BlockState s, Teil t) {
		return switch (t) {
			case STAMM -> s.is(BlockTags.LOGS);
			case WAND -> stein(s) || s.is(BlockTags.IMPERMEABLE) || s.is(Blocks.BOOKSHELF);
			case BRETT -> s.is(BlockTags.PLANKS) || s.is(BlockTags.IMPERMEABLE) || s.is(Blocks.BOOKSHELF); // Fenster und Regale in der Bretterwand
			case GLAS -> s.is(BlockTags.IMPERMEABLE);
			case LUFT -> s.isAir() || s.getBlock() instanceof DoorBlock;
		};
	}

	private static Predicate<ItemStack> item(Teil t) {
		return switch (t) {
			case STAMM -> s -> s.is(ItemTags.LOGS);
			case WAND -> Haus::steinItem;
			case GLAS -> s -> s.is(Items.GLASS);
			default -> s -> s.is(ItemTags.PLANKS);
		};
	}

	/** Einrichtung: was, wo, und von wo aus er es hinstellt (seitlich/vor, Fußhöhe 1). */
	private record Moebel(String name, Predicate<ItemStack> item, Predicate<BlockState> da, int x, int h, int z, int vonX, int vonZ) {
	}

	private static final Moebel TUER = new Moebel("Tür", s -> s.is(ItemTags.WOODEN_DOORS), s -> s.getBlock() instanceof DoorBlock, 0, 1, 3, 0, 1);
	private static final List<Moebel> MOEBEL = List.of(
			new Moebel("Werkbank", s -> s.is(Items.CRAFTING_TABLE), s -> s.is(Blocks.CRAFTING_TABLE), -2, 1, -2, -2, 0),
			new Moebel("Ofen", s -> s.is(Items.FURNACE), s -> s.is(Blocks.FURNACE), -1, 1, -2, -1, 0),
			new Moebel("Kiste", s -> s.is(Items.CHEST), s -> s.is(Blocks.CHEST), 1, 1, -2, 1, 0),
			new Moebel("Kiste", s -> s.is(Items.CHEST), s -> s.is(Blocks.CHEST), 2, 1, -2, 2, 0),
			new Moebel("Fackel", s -> s.is(Items.TORCH), Haus::fackel, 0, 3, -2, 0, 0),
			new Moebel("Fackel", s -> s.is(Items.TORCH), Haus::fackel, 0, 3, 2, 0, 0),
			new Moebel("Fackel", s -> s.is(Items.TORCH), Haus::fackel, -1, 2, 4, -1, 6),
			new Moebel("Fackel", s -> s.is(Items.TORCH), Haus::fackel, 1, 2, 4, 1, 6));

	private static boolean fackel(BlockState s) {
		return s.is(Blocks.WALL_TORCH) || s.is(Blocks.TORCH);
	}

	// ------------------------------------------------------------------ Planen: was fehlt noch?

	static int hat(LocalPlayer p, Predicate<ItemStack> was) {
		return Griff.zaehlen(p, was);
	}

	private static boolean geladen(Merk m, LocalPlayer p) {
		BlockPos o = ort(m.mitte);
		return o != null && p.blockPosition().closerThan(o, 100) && p.level().hasChunkAt(o);
	}

	/** So viel fehlt laut Plan noch: Stämme, Stein, Bretter. */
	private static int[] fehlt = {16, 68, 77};

	private static void fehltRechnen(Merk m, LocalPlayer p) {
		if (m.mitte == null) {
			fehlt = new int[] {0, 0, 0};
			for (Platz b : plan(m)) {
				fehlt[b.teil.ordinal()]++;
			}
		} else if (geladen(m, p)) {
			int[] f = {0, 0, 0};
			for (Platz b : plan(m)) {
				if (!passt(p.level().getBlockState(welt(m, b.x, b.h, b.z)), b.teil)) {
					f[b.teil.ordinal()]++;
				}
			}
			fehlt = f;
			if (!java.util.Arrays.equals(f, m.fehlt)) {
				m.fehlt = f;
				speichern();
			}
		} else if (m.fehlt != null) {
			fehlt = m.fehlt;
		} else if (m.fertig) {
			fehlt = new int[] {0, 0, 0};
		}
	}

	/** Stamm → Bretter derselben Holzart. */
	static Item bretter(Item stamm) {
		String id = BuiltInRegistries.ITEM.getKey(stamm).getPath().replace("stripped_", "").replaceAll("_(log|wood|stem|hyphae)$", "_planks");
		Item b = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(id));
		return b == Items.AIR ? null : b;
	}

	/** false = erst die Grundausrüstung (macht der normale Plan). */
	static boolean planen(Minecraft mc, LocalPlayer p, List<Object[]> plan) {
		if (p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
			return false;
		}
		// Mitten im See oder Meer: erst an Land, dort gibt es Holz, Stein und Tiere
		if (p.isInWater() && !HolBot.unterErde(p) && p.level().getFluidState(p.blockPosition().below(2)).is(net.minecraft.tags.FluidTags.WATER)
				&& !HolBot.gesperrt(mc, "An Land gehen")) {
			plan.add(new Object[] {"An Land gehen", (Runnable) () -> HolBot.schrittStarten("An Land gehen", new EndSchritte.AnLand())});
			return true;
		}
		nurSchafe = false;
		nurKuehe = false;
		int essen = hat(p, HolBot::istEssen);
		int hunger = p.getFoodData().getFoodLevel();
		if (essen == 0 && (hunger <= 14 || p.getHealth() <= 12 && hunger < 18)) {
			plan.add(new Object[] {"Essen", "jagen 3"});
		}
		if (HolBot.stufe(p, "_pickaxe") < 2 || HolBot.stufe(p, "_axe") < 2) {
			return false;
		}
		Merk m = merk(mc);
		kastenSetzen(m);
		if (zaubern && m.fertig && m.mitte != null && !geladen(m, p)) {
			// Unterwegs nicht für jede Zutat heimlaufen
			List<Object[]> z = new ArrayList<>();
			if (!Zaubern.planen(mc, p, m.tisch, ort(m.mitte), z) && z.isEmpty()) {
				return false;
			}
			z.removeIf(x -> HolBot.gesperrt(mc, (String) x[0]));
			if (!z.isEmpty() && !AM_HAUS.contains((String) z.get(0)[0]) && !ZUHAUSE.contains((String) z.get(0)[0])) {
				plan.addAll(z);
				return true;
			}
		}
		if (besser && regaleSoll > 0 && m.mitte != null && !geladen(m, p)) {
			// Unterwegs erst alles für die Bücher holen, nicht für jede Zutat heimlaufen
			int fehlt = (regaleSoll - hat(p, s -> s.is(Items.BOOKSHELF))) * 3 - hat(p, s -> s.is(Items.BOOK));
			List<Object[]> z = new ArrayList<>();
			if (fehlt > 0) {
				buecherHolen(p, fehlt, z);
			}
			z.removeIf(x -> HolBot.gesperrt(mc, (String) x[0]));
			if (!z.isEmpty()) {
				plan.addAll(z);
				return true;
			}
		}
		if (m.mitte != null && !geladen(m, p)) {
			BlockPos o = ort(m.mitte);
			fehltRechnen(m, p);
			if (materialDa(p)) {
				plan.add(new Object[] {"Zurück zum Haus", (Runnable) () -> HolBot.geheZu(o.above(), 12, "zum Haus")});
			}
		}
		if (dorf && m.mitte == null) {
			// Erst das Dorf, dann Material: Das holt er gleich dort in der Nähe
			if (m.dorf == null) {
				if (!HolBot.gesperrt(mc, "Dorf suchen")) {
					plan.add(new Object[] {"Dorf suchen", (Runnable) () -> HolBot.schrittStarten("Dorf suchen", new Dorf.Suchen())});
					return true;
				}
			} else if (!p.blockPosition().closerThan(ort(m.dorf), 45) && materialDa(p) && !HolBot.gesperrt(mc, "Zurück zum Dorf")) {
				plan.add(new Object[] {"Zurück zum Dorf", (Runnable) () -> HolBot.geheZu(ort(m.dorf), 20, "zum Dorf")});
				return true;
			}
		}
		fehltRechnen(m, p);
		// Fehlt nach drei Durchgängen noch eine Kleinigkeit, geht sie hier nicht: dann reicht es so
		boolean offen = m.mitte == null || fehlt[0] + fehlt[1] + fehlt[2] > (bauLaeufe > 3 ? 5 : 0);
		if (offen) {
			material(mc, p, plan);
			if (plan.isEmpty() && hat(p, TUER.item) == 0 && (m.mitte == null || geladen(m, p) && !steht(m, p, TUER))) {
				// Vor dem Bauen, dann kommt die Tür gleich nach der zweiten Reihe hinein
				Item t = tuerArt(p);
				plan.add(new Object[] {"Tür", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(t, 1)), "Tür")});
			}
			if (m.mitte == null) {
				plan.add(new Object[] {"Platz für das Haus suchen", (Runnable) () -> HolBot.schrittStarten("Platz für das Haus", new Suchen())});
			}
			if (plan.isEmpty() || m.mitte != null) {
				plan.add(new Object[] {"Haus bauen", (Runnable) () -> {
					bauLaeufe++;
					HolBot.schrittStarten("Haus bauen", new Bauen());
				}});
			}
			return true;
		}
		if (!geladen(m, p)) {
			return true;
		}
		if (insBett(mc, p)) {
			plan.add(0, new Object[] {"Schlafen", (Runnable) () -> HolBot.schrittStarten("Schlafen", new Schlafen())});
			return true;
		}
		if (m.start && !bettDa(m, p)) {
			m.start = false;
			speichern();
		} else if (!m.start && bettDa(m, p) && !HolBot.gesperrt(mc, "Startpunkt setzen")) {
			plan.add(0, new Object[] {"Startpunkt setzen", (Runnable) () -> HolBot.schrittStarten("Startpunkt setzen", new Startpunkt())});
			return true;
		}
		einrichtung(mc, p, m, plan);
		if (plan.isEmpty() && aufraeumenNoetig(m, p)) {
			plan.add(new Object[] {"Haus fertig machen", (Runnable) () -> HolBot.schrittStarten("Haus fertig machen", new Bauen())});
		}
		if (!besser) {
			bettPlanen(m, p, plan);
			if (!mc.hasSingleplayerServer()) {
				schmuckPlanen(m, p, plan); // auf Servern gleich schön, in der eigenen Welt erst mit !haus besser
			}
		}
		feldPlanen(mc, p, m, plan);
		if (besser) {
			verbessern(mc, p, m, plan);
			schmuckPlanen(m, p, plan);
			beetPlanen(mc, p, m, plan);
			regalePlanen(p, m, plan);
			if (m.dorf != null || m.staende != null) {
				Handel.planen(p, plan);
			}
			Gehege.planen(mc, p, m, plan);
		}
		if (bewohner && plan.stream().allMatch(x -> HolBot.gesperrt(mc, (String) x[0]))) {
			Siedler.planen(mc, p, m, plan);
		}
		if (m.tisch != tischSteht(m, p)) {
			m.tisch = !m.tisch;
			speichern();
		}
		if (zaubern && !Zaubern.planen(mc, p, tischSteht(m, p), tischOrt(m, p), plan) && plan.isEmpty()) {
			return false; // erst eine Eisenspitzhacke
		}
		// Das Haus steht: Was gerade nicht geht (keine Kohle, kein Sand), hält ihn nicht auf
		plan.removeIf(x -> HolBot.gesperrt(mc, (String) x[0]));
		// Schmelzen und Craften zu Hause: da stehen Werkbank und Ofen
		BlockPos o = ort(m.mitte);
		// Schon tief unten? Dann erst fertig machen, was es hier gibt, statt für Kleinkram nach Hause und wieder herunter zu laufen
		if (zaubern && p.getY() < o.getY() - 25 && !plan.isEmpty() && !"Essen".equals(plan.get(0)[0])) {
			boolean eimer = plan.stream().noneMatch(x -> "Eimer füllen".equals(x[0]) || "Wassereimer".equals(x[0]));
			for (Object[] x : plan) {
				String n = (String) x[0];
				if (n.startsWith("Diamant") || n.startsWith("Lapis") || n.startsWith("Obsidian") && eimer && hat(p, s -> s.is(Items.WATER_BUCKET)) > 0) {
					plan.remove(x);
					plan.add(0, x);
					break;
				}
			}
		}
		// Nachts ohne Bett und ohne Rüstung nicht draußen herumlaufen: im Haus warten, bis es hell ist
		if (!plan.isEmpty() && nachtWarten(p, m) && !(plan.get(0)[1] instanceof String s && s.startsWith("eisen")) && !IM_HAUS.contains((String) plan.get(0)[0])
				&& !ZUHAUSE.contains((String) plan.get(0)[0]) && !HolBot.gesperrt(mc, "Nacht abwarten")) {
			plan.add(0, new Object[] {"Nacht abwarten", (Runnable) () -> HolBot.schrittStarten("Nacht abwarten", new Nacht())});
		}
		if (!plan.isEmpty() && ZUHAUSE.contains((String) plan.get(0)[0]) && !drinnen(m, p) && !HolBot.gesperrt(mc, "Ins Haus gehen")) {
			plan.add(0, new Object[] {"Ins Haus gehen", (Runnable) () -> HolBot.geheZu(o.above(), 1.0, "ins Haus")});
		}
		if (!plan.isEmpty() && AM_HAUS.contains((String) plan.get(0)[0]) && !p.blockPosition().closerThan(o, 16) && !HolBot.gesperrt(mc, "Zurück zum Haus")) {
			// Der Weg zurück zählt nicht zur Bauzeit
			plan.add(0, new Object[] {"Zurück zum Haus", (Runnable) () -> HolBot.geheZu(o.above(), 8, "zum Haus")});
		}
		if (!plan.isEmpty() && plan.get(0)[1] instanceof String s && s.matches("(eisen|kohle|diamanten|lapis) .*") && p.blockPosition().closerThan(o, 18)
				&& !HolBot.gesperrt(mc, "Vom Haus weggehen")) {
			// Nicht direkt neben dem Haus graben
			BlockPos weg = o.relative(tuer(m), 30);
			plan.add(0, new Object[] {"Vom Haus weggehen", (Runnable) () -> {
				Reise.zuXZ(weg.getX(), weg.getZ(), 6);
				HolBot.reiseStarten("weg vom Haus");
			}});
		}
		if (plan.isEmpty()) {
			m.fertig = true;
			speichern();
			plan.add(new Object[] {"Fertig", (Runnable) () -> HolBot.schrittStarten("Fertig", new Fertig(ende(m, p)))});
		}
		return true;
	}

	private static final Set<String> ZUHAUSE = Set.of("Holzkohle brennen", "Eisen schmelzen", "Glas schmelzen", "Hacke", "Fackeln", "Fackeln für draußen", "Bett", "Wassereimer", "Zaubertisch", "Brot backen",
			"Bücher", "Bücherregale craften", "Treppen und Stufen craften", "Bretter für den Boden", "Zaun und Tor", "Nacht abwarten");

	private static final Set<String> IM_HAUS = Set.of("Haus einrichten", "Haus fertig machen", "Bücherregale aufstellen", "Zaubertisch umstellen", "Ersatz-Spitzhacken", "Holzboden", "Bett aufstellen", "Fertig", "Verzaubern", "Schild", "Sachen für das Haus craften");

	private static final Set<String> AM_HAUS = Set.of("Haus einrichten", "Haus schön machen", "Haus fertig machen", "Bücherregale aufstellen", "Zaubertisch umstellen", "Feld anlegen", "Holzboden", "Licht um das Haus", "Fenster", "Bett aufstellen", "Verzaubern", "Tiergehege bauen", "Tiere schlachten", "Tiere füttern", "Zuckerrohrbeet anlegen");

	private static boolean drinnen(Merk m, LocalPlayer p) {
		BlockPos o = ort(m.mitte);
		return Math.abs(p.getX() - o.getX() - 0.5) < 2.6 && Math.abs(p.getZ() - o.getZ() - 0.5) < 2.6 && Math.abs(p.getY() - o.getY() - 1) < 2;
	}

	private static String ende(Merk m, LocalPlayer p) {
		if (bewohner) {
			String s = Siedler.offen(p);
			return s != null ? "SCHLUSS! " + s : "GESCHAFFT! Beim Haus wohnt jetzt ein Dorfbewohner. Handeln: !hol handeln. Noch einen holen: !haus bewohner";
		}
		if (zaubern) {
			if (!tischSteht(m, p)) {
				return "SCHLUSS! Den Zaubertisch bekomme ich gerade nicht fertig. Sag später nochmal !haus zaubern.";
			}
			List<ItemStack> l = Zaubern.offen(p);
			return "GESCHAFFT! " + (l.isEmpty() ? "Deine Ausrüstung ist verzaubert." : Zaubern.verzaubert + " Sachen verzaubert, " + l.size() + " noch offen"
					+ (Zaubern.zuTeuer > p.experienceLevel ? " (mir fehlen Level: ich brauche mindestens " + Zaubern.zuTeuer + ")" : "") + ". Sag später nochmal !haus zaubern.");
		}
		if (!besser) {
			return "GESCHAFFT! Das Haus steht" + (m.dorf != null && ort(m.dorf).closerThan(ort(m.mitte), 80) ? " neben dem Dorf" : "") + (m.feld != null && feldOffen(m, p)[1] < 6 ? ", mit Feld" : "") + ". Mit !haus besser mache ich es noch schöner (Dach mit Überstand, Vordach, Fensterläden, Fenster, Holzboden, Bett, mehr Licht, Gehege mit Kühen, Zuckerrohr).";
		}
		List<String> offen = new ArrayList<>();
		if (!umbauOffen(m, p, FENSTER).isEmpty()) {
			offen.add("Fenster");
		}
		if (!umbauOffen(m, p, BODEN).isEmpty()) {
			offen.add("Holzboden");
		}
		if (!bettDa(m, p)) {
			offen.add("Bett");
		}
		if (zierOffen(m, p).size() > m.zierRest) {
			offen.add("Dach und Schmuck");
		}
		String g = Gehege.offen(m, p);
		if (g != null) {
			offen.add(g);
		}
		int regale = regale(m, p);
		if (regale < REGALE.size()) {
			offen.add(tischSteht(m, p) ? "Bücherregale (" + regale + "/" + REGALE.size() + ")" : "Bücherregale (erst !haus zaubern für den Zaubertisch)");
		}
		return "GESCHAFFT! " + (offen.isEmpty() ? "Das Haus ist ausgebaut." : "Mehr geht gerade nicht. Offen: " + String.join(", ", offen) + ". Sag später nochmal !haus besser.");
	}

	// ------------------------------------------------------------------ Verbessern: Fenster, Holzboden, Bett, Licht

	/** Nur Schafe jagen (Wolle für das Bett). */
	static boolean nurSchafe;
	/** Nur Kühe jagen (Leder für das Buch). */
	static boolean nurKuehe;
	/** Sand im Ofen zu Glas schmelzen. */
	static boolean willGlas;

	private static final List<int[]> FENSTER = List.of(new int[] {-3, 2, -1}, new int[] {-3, 2, 0}, new int[] {-3, 2, 1}, new int[] {3, 2, -1}, new int[] {3, 2, 0},
			new int[] {3, 2, 1}, new int[] {-2, 2, 3}, new int[] {2, 2, 3});
	private static final List<int[]> BODEN = new ArrayList<>();
	private static final List<int[]> LICHT = List.of(new int[] {-6, -6}, new int[] {6, -6}, new int[] {-6, 6}, new int[] {6, 6});
	private static final Moebel BETT = new Moebel("Bett", s -> s.is(ItemTags.BEDS), s -> s.is(BlockTags.BEDS), 2, 1, 1, 2, -1);

	static {
		for (int z = -2; z <= 2; z++) {
			for (int x = -2; x <= 2; x++) {
				BODEN.add(new int[] {x, 0, z});
			}
		}
	}

	private static final Moebel TISCH = new Moebel("Zaubertisch", s -> s.is(Items.ENCHANTING_TABLE), Zaubern::tischDa, -1, 1, 1, 0, 0);
	/** Bis 1.61 stand er hier in der Ecke, dort wirken aber keine Bücherregale. */
	private static final int[] TISCH_ALT = {-2, 1, 2};

	/**
	 * Bücherregale in der Wand, genau zwei Blöcke vom Zaubertisch entfernt (Luft dazwischen). 14 passen hinein, damit gehen Zauber
	 * bis Level 29. Zuerst die Stellen ohne Fenster, zuletzt die, an denen draußen eine Fackel hängt.
	 */
	private static final List<int[]> REGALE = List.of(new int[] {-3, 1, 1}, new int[] {-3, 1, 0}, new int[] {-3, 1, 2}, new int[] {-3, 1, -1}, new int[] {-2, 1, 3},
			new int[] {-1, 1, 3}, new int[] {1, 1, 3}, new int[] {-3, 2, 2}, new int[] {-3, 2, -1}, new int[] {-3, 2, 0}, new int[] {-3, 2, 1}, new int[] {-2, 2, 3},
			new int[] {-1, 2, 3}, new int[] {1, 2, 3});
	/** So viele Regale baut er höchstens je {@code !haus besser} (drei Bücher pro Regal, das dauert). */
	private static final int REGALE_JE_LAUF = 3;
	private static int regaleAmAnfang = -1;
	/** So viele Regale sind in diesem Durchgang noch dran (gemerkt für unterwegs, wenn das Haus nicht geladen ist). */
	private static int regaleSoll;
	private static int kuhRunden, rohrRunden;

	static void neuerLauf() {
		Siedler.neuerLauf();
		regaleAmAnfang = -1;
		regaleSoll = 0;
		schmuckLaeufe = 0;
		kuhRunden = 0;
		rohrRunden = 0;
	}

	private static boolean tischSteht(Merk m, LocalPlayer p) {
		return steht(m, p, TISCH) || tischAlt(m, p);
	}

	private static boolean tischAlt(Merk m, LocalPlayer p) {
		return Zaubern.tischDa(p.level().getBlockState(welt(m, TISCH_ALT[0], TISCH_ALT[1], TISCH_ALT[2])));
	}

	private static BlockPos tischOrt(Merk m, LocalPlayer p) {
		return tischAlt(m, p) && !steht(m, p, TISCH) ? welt(m, TISCH_ALT[0], TISCH_ALT[1], TISCH_ALT[2]) : welt(m, TISCH.x, TISCH.h, TISCH.z);
	}

	private static int regale(Merk m, LocalPlayer p) {
		return REGALE.size() - umbauOffen(m, p, REGALE).size();
	}

	/** So viele Bücher fehlen noch: Leder und Zuckerrohr dafür holen. */
	private static void buecherHolen(LocalPlayer p, int fehlt, List<Object[]> plan) {
		int leder = hat(p, s -> s.is(Items.LEATHER)), rohr = hat(p, s -> s.is(Items.SUGAR_CANE)), papier = hat(p, s -> s.is(Items.PAPER));
		// Nach zwei Runden reicht es auch für ein Regal weniger, sonst sucht er ewig
		if (leder < fehlt && (leder < Math.min(3, fehlt) || kuhRunden < 2)) {
			plan.add(new Object[] {"Kühe für die Bücher", (Runnable) () -> {
				kuhRunden++;
				nurKuehe = true;
				HolBot.jagenStarten(Math.min(4, fehlt - leder));
			}});
		}
		int brauche = Math.min(fehlt, leder) * 3 - papier;
		if (rohr < brauche && (papier + rohr < Math.min(3, fehlt) * 3 || rohrRunden < 2)) {
			plan.add(new Object[] {"Zuckerrohr für die Bücher", (Runnable) () -> {
				rohrRunden++;
				HolBot.schrittStarten("Zuckerrohr", Zaubern.rohr(brauche));
			}});
		}
	}

	/** Bücherregale: Leder und Zuckerrohr holen, Bücher und Regale craften, einbauen. Nur, wenn schon ein Zaubertisch da ist. */
	private static void regalePlanen(LocalPlayer p, Merk m, List<Object[]> plan) {
		if (!tischSteht(m, p)) {
			return;
		}
		int da = regale(m, p);
		if (regaleAmAnfang < 0) {
			regaleAmAnfang = da;
		}
		int soll = Math.min(REGALE.size() - da, REGALE_JE_LAUF - (da - regaleAmAnfang));
		regaleSoll = soll;
		if (soll <= 0) {
			return;
		}
		if (tischAlt(m, p)) {
			plan.add(new Object[] {"Zaubertisch umstellen", (Runnable) () -> HolBot.schrittStarten("Zaubertisch umstellen", new Umstellen())});
			return;
		}
		int regal = hat(p, s -> s.is(Items.BOOKSHELF)), buch = hat(p, s -> s.is(Items.BOOK)), fehlt = (soll - regal) * 3 - buch;
		if (fehlt > 0) {
			int leder = hat(p, s -> s.is(Items.LEATHER)), rohr = hat(p, s -> s.is(Items.SUGAR_CANE)), papier = hat(p, s -> s.is(Items.PAPER));
			buecherHolen(p, fehlt, plan);
			int geht = Math.min(fehlt, Math.min(leder, (papier + rohr) / 3));
			if (geht > 0) {
				plan.add(new Object[] {"Bücher", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.BOOK, buch + geht)), "Bücher")});
			}
		}
		int neu = Math.min(buch / 3, soll - regal);
		if (neu > 0) {
			int brett = hat(p, item(Teil.BRETT)), stamm = hat(p, item(Teil.STAMM));
			if (brett + stamm * 4 < neu * 6 + 3) {
				plan.add(new Object[] {"Holz für die Regale", "holz " + ((neu * 6 + 3 - brett + 3) / 4 - stamm)});
			} else {
				plan.add(new Object[] {"Bücherregale craften", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.BOOKSHELF, regal + neu)), "Bücherregale")});
			}
		}
		if (regal > 0) {
			plan.add(new Object[] {"Bücherregale aufstellen", (Runnable) () -> HolBot.schrittStarten("Bücherregale", new Umbau(REGALE, "Bücherregale", s -> s.is(Items.BOOKSHELF)))});
		}
	}

	/** Den alten Zaubertisch aus der Ecke holen. An den neuen Platz stellt ihn {@link Einrichten}. */
	private static final class Umstellen implements HolBot.Schritt {
		private int ticks;

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			if (++ticks > 20 * 60) {
				return "!Den Zaubertisch bekomme ich nicht umgestellt.";
			}
			if (tischAlt(m, p)) {
				if (HolBot.stufe(p, "_pickaxe") < 1) {
					return "!Mir fehlt eine Spitzhacke.";
				}
				if (hin(mc, p, welt(m, -1, 1, 0), 0.45) && Sicht.durch(mc, p, tischOrt(m, p), 20F, x -> false) == Sicht.NICHT_ZU_SEHEN) {
					return "!Ich komme nicht an den Zaubertisch.";
				}
				return null;
			}
			Sicht.loslassen(mc);
			if (hat(p, TISCH.item) > 0) {
				HolBot.tastenLos(mc);
				return "Der Zaubertisch kommt an einen besseren Platz.";
			}
			Griff.aufheben(mc, p, TISCH.item, 5);
			return null;
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
		}

		@Override
		public String was() {
			return "stellt den Zaubertisch um";
		}
	}

	private static boolean umbauPasst(List<int[]> was, BlockState s) {
		return was == REGALE ? s.is(Blocks.BOOKSHELF) : was == FENSTER ? s.is(BlockTags.IMPERMEABLE) || s.is(Blocks.BOOKSHELF) : s.is(BlockTags.PLANKS);
	}

	/** Was vom Umbau noch fehlt (ohne die Stellen, auf denen etwas steht). */
	private static List<int[]> umbauOffen(Merk m, LocalPlayer p, List<int[]> was) {
		List<int[]> l = new ArrayList<>();
		for (int[] a : was) {
			BlockPos b = welt(m, a[0], a[1], a[2]);
			if (!umbauPasst(was, p.level().getBlockState(b)) && (was != BODEN || p.level().getBlockState(b.above()).getCollisionShape(p.level(), b.above()).isEmpty())) {
				l.add(a);
			}
		}
		return l;
	}

	private static boolean bettDa(Merk m, LocalPlayer p) {
		return steht(m, p, BETT);
	}

	private static BlockPos lichtOrt(Merk m, LocalPlayer p, int[] a) {
		BlockPos b = welt(m, a[0], 1, a[1]);
		return new BlockPos(b.getX(), p.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ()), b.getZ());
	}

	private static List<BlockPos> lichtOffen(Merk m, LocalPlayer p) {
		List<BlockPos> l = new ArrayList<>();
		for (int[] a : LICHT) {
			BlockPos b = lichtOrt(m, p, a);
			if (p.level().getBlockState(b).isAir() && fest((ClientLevel) p.level(), b.below()) && Math.abs(b.getY() - m.mitte[1]) < 6
					&& (feldKasten == null || !feldKasten.drin(b))) {
				l.add(b);
			}
		}
		return l;
	}

	private static void verbessern(Minecraft mc, LocalPlayer p, Merk m, List<Object[]> plan) {
		nurSchafe = false;
		// Holzboden: aus dem übrigen Holz
		int boden = umbauOffen(m, p, BODEN).size();
		if (boden > 0) {
			int brett = hat(p, item(Teil.BRETT)), stamm = hat(p, item(Teil.STAMM));
			if (brett >= boden) {
				plan.add(new Object[] {"Holzboden", (Runnable) () -> HolBot.schrittStarten("Holzboden", new Umbau(BODEN, "Holzboden", item(Teil.BRETT)))});
			} else if (brett + stamm * 4 >= boden) {
				bretterCraften(p, 0, boden - brett, plan, "Bretter für den Boden");
			} else {
				plan.add(new Object[] {"Holz für den Boden", "holz " + ((boden - brett + 3) / 4 - stamm)});
			}
		}
		int licht = lichtOffen(m, p).size();
		if (licht > 0) {
			if (hat(p, s -> s.is(Items.TORCH)) >= licht) {
				plan.add(new Object[] {"Licht um das Haus", (Runnable) () -> HolBot.schrittStarten("Licht um das Haus", new Licht())});
			} else if (hat(p, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL)) > 0) {
				plan.add(new Object[] {"Fackeln für draußen", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.TORCH, licht)), "Fackeln")});
			} else {
				holzkohle(p, plan);
			}
		}
		int fenster = umbauOffen(m, p, FENSTER).size();
		willGlas = false;
		if (fenster > 0) {
			int glas = hat(p, item(Teil.GLAS)), sand = hat(p, s -> s.is(Items.SAND));
			// Zwei mehr für die Giebelfenster, die setzt er beim Dachdecken von außen ein
			fenster += m.art == 0 ? 0 : (int) ZIER.stream().filter(z -> z.art == Zierart.GLAS && p.level().getBlockState(welt(m, z.x, z.h, z.z)).is(BlockTags.PLANKS)).count();
			if (glas >= fenster) {
				plan.add(new Object[] {"Fenster", (Runnable) () -> HolBot.schrittStarten("Fenster", new Umbau(FENSTER, "Fenster", item(Teil.GLAS)))});
			} else if (glas + sand >= fenster) {
				willGlas = true;
				if (Werkbank.hat(p, Ofen::brennstoff)) {
					plan.add(new Object[] {"Glas schmelzen", (Runnable) () -> HolBot.schmelzenMitOfen(p)});
				} else {
					plan.add(new Object[] {"Brennstoff", "holz 4"});
				}
			} else {
				plan.add(new Object[] {"Sand für die Fenster", "sand " + (fenster - glas - sand)});
			}
		}
		bettPlanen(m, p, plan);
	}

	/** Mit Bett muss er die Nächte nicht abwarten. Ohne !haus besser nur, wenn Wolle da ist oder ein Schaf in der Nähe steht. */
	private static void bettPlanen(Merk m, LocalPlayer p, List<Object[]> plan) {
		if (!bettDa(m, p)) {
			if (hat(p, BETT.item) > 0) {
				plan.add(new Object[] {"Bett aufstellen", (Runnable) () -> HolBot.schrittStarten("Bett aufstellen", new Einrichten())});
			} else {
				Item wolle = null;
				for (int i = 0; i < 36; i++) {
					ItemStack s = p.getInventory().getItem(i);
					if (s.is(ItemTags.WOOL) && hat(p, x -> x.is(s.getItem())) >= 3) {
						wolle = s.getItem();
					}
				}
				if (wolle != null) {
					Item bett = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(BuiltInRegistries.ITEM.getKey(wolle).getPath().replace("_wool", "_bed")));
					plan.add(new Object[] {"Bett", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(bett, 1)), "Bett")});
				} else if (besser || schafDa(p)) {
					plan.add(new Object[] {"Schafe für ein Bett", (Runnable) () -> {
						nurSchafe = true;
						HolBot.jagenStarten(3);
					}});
				}
			}
		}
	}

	/** Wie viel Wolle fehlt noch? Für ein Bett braucht er drei von derselben Farbe. */
	static int wolleFehlt(LocalPlayer p) {
		int beste = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (s.is(ItemTags.WOOL)) {
				beste = Math.max(beste, hat(p, x -> x.is(s.getItem())));
			}
		}
		return Math.max(0, 3 - beste);
	}

	static boolean wolleNoetig() {
		Merk m = merk(Minecraft.getInstance());
		return m == null || !m.start;
	}

	private static boolean schafDa(LocalPlayer p) {
		int n = 0;
		for (net.minecraft.world.entity.Entity e : ((ClientLevel) p.level()).entitiesForRendering()) {
			n += e instanceof net.minecraft.world.entity.animal.sheep.Sheep a && a.isAlive() && !a.isBaby() && !a.hasCustomName() && !Gehege.drin(a) && a.distanceTo(p) < 60 ? 1 : 0;
		}
		return n + hat(p, x -> x.is(ItemTags.WOOL)) >= 3;
	}

	/** Ist ein Tier ins Haus gelaufen, steht es im Weg: weg damit (Wolle und Fleisch nimmt er mit). true = noch dabei. */
	private static boolean tierRaus(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m) {
		BlockPos o = ort(m.mitte);
		var innen = new net.minecraft.world.phys.AABB(o.getX() - 2, o.getY() + 1, o.getZ() - 2, o.getX() + 3, o.getY() + 4, o.getZ() + 3);
		net.minecraft.world.entity.animal.Animal tier = null;
		for (net.minecraft.world.entity.Entity e : level.entitiesForRendering()) {
			if (e instanceof net.minecraft.world.entity.animal.Animal a && a.isAlive() && !a.hasCustomName() && !a.isLeashed() && !a.isVehicle()
					&& !(a instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame()) && a.getBoundingBox().intersects(innen)
					&& (tier == null || a.distanceToSqr(p) < tier.distanceToSqr(p))) {
				tier = a;
			}
		}
		if (tier == null) {
			if (tierTicks > 0 && tierTicks < 20 * 30) {
				tierTicks++;
				if (!Griff.aufheben(mc, p, s -> true, 4)) {
					return true;
				}
				HolBot.tastenLos(mc);
			}
			tierTicks = 0;
			return false;
		}
		if (++tierTicks > 20 * 30) {
			return false; // geht nicht: dann eben daran vorbei bauen
		}
		Vec3 mitte = tier.getBoundingBox().getCenter();
		if (p.getEyePosition().distanceTo(mitte) > 2.8) {
			hin(mc, p, tier.blockPosition(), 0.8);
			return true;
		}
		Reise.stopp();
		HolBot.tastenLos(mc);
		BotKampf.waffe(p, tier);
		if (Mensch.schauen(p, mitte, 20F) && p.getAttackStrengthScale(0.5F) > 0.95F) {
			mc.gameMode.attack(p, tier);
			p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
		}
		return true;
	}

	private static int tierTicks;

	/** Blöcke im fertigen Haus austauschen (Wand gegen Fenster, Erde gegen Holzboden), von innen. */
	private static final class Umbau implements HolBot.Schritt {
		private final List<int[]> was;
		private final String name;
		private final Predicate<ItemStack> mit;
		private final Map<int[], Integer> fehler = new HashMap<>();
		private int ticks, proTeil;
		private int[] jetzt;

		Umbau(List<int[]> was, String name, Predicate<ItemStack> mit) {
			this.was = was;
			this.name = name;
			this.mit = mit;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			if (++ticks > 20 * 60 * 5) {
				return "!" + name + ": Das dauert zu lange.";
			}
			List<int[]> offen = umbauOffen(m, p, was);
			offen.removeIf(a -> fehler.getOrDefault(a, 0) > 2);
			if (offen.isEmpty()) {
				HolBot.tastenLos(mc);
				return umbauOffen(m, p, was).isEmpty() ? name + ": fertig." : "!" + name + ": Ein paar Stellen gingen nicht.";
			}
			// Erst die angefangene Stelle fertig machen
			if (jetzt == null || !offen.contains(jetzt)) {
				jetzt = offen.get(0);
				proTeil = 0;
				Sicht.loslassen(mc);
			}
			if (++proTeil > 20 * 15) {
				schief(level, p, "Zeit", welt(m, jetzt[0], jetzt[1], jetzt[2]));
				return null;
			}
			BlockPos ziel = welt(m, jetzt[0], jetzt[1], jetzt[2]);
			// Beim Boden nicht auf der Stelle stehen, die er gerade austauscht
			int sx = was == BODEN ? jetzt[0] == 0 && jetzt[2] == 0 ? 1 : 0 : Integer.signum(jetzt[0]), sz = 0;
			if (was == REGALE && jetzt[2] == 3) {
				sx = 0; // am Zaubertisch vorbei
				sz = 1;
			}
			if (was == REGALE && hat(p, mit) == 0 && !level.getBlockState(ziel).isAir()) {
				HolBot.tastenLos(mc);
				return "Bücherregale: " + regale(m, p) + " von " + REGALE.size() + ".";
			}
			BlockPos stand = welt(m, sx, 1, sz);
			if (!HolBot.frei(level, stand)) {
				// Da steht etwas im Weg (z. B. ein Ofen): von der nächsten freien Stelle im Zimmer aus
				for (int[] a : new int[][] {{sx, -1}, {sx, 1}, {0, 0}, {0, -1}, {0, 1}, {sx, -2}}) {
					if (!(was == BODEN && a[0] == jetzt[0] && a[1] == jetzt[2]) && HolBot.frei(level, welt(m, a[0], 1, a[1]))) {
						stand = welt(m, a[0], 1, a[1]);
						break;
					}
				}
			}
			if (!hin(mc, p, stand, 0.45)) {
				return null;
			}
			BlockState s = level.getBlockState(ziel);
			if (!s.isAir() && !s.canBeReplaced()) {
				if (Sicht.durch(mc, p, ziel, 20F, x -> false) == Sicht.NICHT_ZU_SEHEN) {
					schief(level, p, "Abbau", ziel);
				}
				return null;
			}
			Sicht.loslassen(mc);
			int r = Griff.setzen(mc, p, ziel, mit);
			if (r == Griff.FEHLT) {
				return "Mir fehlt noch Material für: " + name;
			}
			if (r == Griff.GEHT_NICHT) {
				schief(level, p, "Setzen", ziel);
			}
			return null;
		}

		private void schief(ClientLevel level, LocalPlayer p, String wobei, BlockPos ziel) {
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("HAUS {} {}: {} {} von {}", name, wobei, java.util.Arrays.toString(jetzt), level.getBlockState(ziel), p.position());
			}
			fehler.merge(jetzt, 1, Integer::sum);
			jetzt = null;
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
		}

		@Override
		public String was() {
			return "baut: " + name;
		}
	}

	/** Fackeln rund ums Haus, damit dort keine Monster entstehen. */
	private static final class Licht implements HolBot.Schritt {
		private int ticks;
		private final Set<BlockPos> lassen = new HashSet<>();

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (++ticks > 20 * 60 * 3) {
				return "!Das Licht dauert zu lange.";
			}
			List<BlockPos> l = lichtOffen(merk(mc), p);
			l.removeAll(lassen);
			if (l.isEmpty()) {
				HolBot.tastenLos(mc);
				return lassen.isEmpty() ? "Rund um das Haus ist jetzt Licht." : "!Ein paar Fackeln gingen nicht.";
			}
			BlockPos b = l.get(0);
			int r = naehern(mc, p, b, 2.6);
			if (r == 0 || r == 1 && Griff.setzen(mc, p, b, s -> s.is(Items.TORCH)) != Griff.GEHT_NICHT) {
				return null;
			}
			lassen.add(b);
			return null;
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
		}

		@Override
		public String was() {
			return "stellt Fackeln um das Haus";
		}
	}

	/** Bis auf {@code nah} heran: 1 = da, 0 = unterwegs, -1 = kein Weg. */
	static int naehern(Minecraft mc, LocalPlayer p, BlockPos b, double nah) {
		if (Reise.unterwegs()) {
			Reise.Stand s = Reise.tick(mc, p);
			if (s == Reise.Stand.LAEUFT) {
				return 0;
			}
			Reise.stopp();
			HolBot.tastenLos(mc);
			return s == Reise.Stand.KEIN_WEG ? -1 : 0;
		}
		if (p.position().distanceTo(Vec3.atBottomCenterOf(b)) > nah + 0.8) {
			Reise.zu(b, nah);
			return 0;
		}
		return 1;
	}

	// ------------------------------------------------------------------ Dach decken und Schmuck

	/**
	 * Was das Haus schön macht, alles außen: Dach aus Treppen mit Überstand, Balken am Giebel, Vordach auf Pfosten, Fensterläden,
	 * Fensterbänke, Schornstein. Ohne das ist das Haus trotzdem dicht, es darf also jederzeit etwas davon fehlen.
	 */
	private enum Zierart {
		ERDE, ZAUN, STUFE_OBEN, STUFE_UNTEN, BANK, LADEN, BALKEN, TREPPE, STEIN, GLAS
	}

	/** Ein Zierteil: Stelle wie bei {@link Platz}, dazu wohin es zeigt (seitlich). {@code alt}: passt auch an die alten Häuser. */
	private record Zier(int x, int h, int z, Zierart art, int dx, boolean alt) {
	}

	private static final List<Zier> ZIER = new ArrayList<>();
	/**
	 * Von wo aus er das anbringt: seitlich, vor, Fußhöhe (über 1 auf einer Säule). Nachgerechnet, dass von hier alles zu sehen und
	 * richtig herum zu setzen ist: Treppen müssen zum First zeigen, das geht nur von außen.
	 */
	private static final List<int[]> STAENDE = new ArrayList<>();

	static {
		for (int s = -1; s <= 1; s += 2) {
			ZIER.add(new Zier(2 * s, 0, 5, Zierart.ERDE, 0, true));
			ZIER.add(new Zier(2 * s, 1, 5, Zierart.ZAUN, 0, true));
			ZIER.add(new Zier(2 * s, 2, 5, Zierart.ZAUN, 0, true));
			ZIER.add(new Zier(2 * s, 1, 4, Zierart.BANK, 0, true));
			for (int z = -1; z <= 1; z++) {
				ZIER.add(new Zier(4 * s, 1, z, Zierart.BANK, 0, true));
			}
			ZIER.add(new Zier(4 * s, 2, -2, Zierart.LADEN, s, true));
			ZIER.add(new Zier(4 * s, 2, 2, Zierart.LADEN, s, true));
		}
		for (int x = -2; x <= 2; x++) {
			ZIER.add(new Zier(x, 3, 4, Zierart.STUFE_OBEN, 0, true));
			ZIER.add(new Zier(x, 3, 5, Zierart.STUFE_UNTEN, 0, true));
		}
		for (int s = -1; s <= 1; s += 2) {
			ZIER.add(new Zier(0, 6, 3 * s, Zierart.GLAS, 0, false));
			for (int x = -3; x <= 3; x++) {
				ZIER.add(new Zier(x, 8 - Math.abs(x), 4 * s, Zierart.BALKEN, 0, false));
			}
		}
		for (int x = 4; x >= 1; x--) {
			for (int z = -4; z <= 4; z++) {
				ZIER.add(new Zier(x, 9 - x, z, Zierart.TREPPE, -1, false));
				ZIER.add(new Zier(-x, 9 - x, z, Zierart.TREPPE, 1, false));
			}
		}
		ZIER.add(new Zier(2, 8, -2, Zierart.STEIN, 0, false));
		ZIER.add(new Zier(2, 9, -2, Zierart.STEIN, 0, false));
		STAENDE.addAll(List.of(new int[] {0, 6, 1}, new int[] {0, 6, 3}, new int[] {0, 6, 5}, new int[] {0, -5, 5}));
		for (int s = 1; s >= -1; s -= 2) {
			STAENDE.addAll(List.of(new int[] {5 * s, -3 * s, 1}, new int[] {5 * s, 0, 1}, new int[] {5 * s, 3 * s, 1}));
		}
		for (int s = -1; s <= 1; s += 2) {
			for (int z = -2; z <= 2; z += 4) {
				for (int h = 5; h <= 8; h++) {
					STAENDE.add(new int[] {5 * s, z, h});
				}
			}
		}
		// Was von dort die Nachbartreppe verdeckt oder zu weit weg ist: gerade davor
		for (int s = -1; s <= 1; s += 2) {
			for (int z = -4; z <= 4; z += 4) {
				for (int h = 5; h <= 8; h++) {
					STAENDE.add(new int[] {5 * s, z, h});
				}
			}
		}
	}

	private static Predicate<ItemStack> zierItem(Zierart a) {
		return switch (a) {
			case ERDE -> s -> s.is(Items.DIRT);
			case ZAUN -> s -> s.is(ItemTags.WOODEN_FENCES);
			case STUFE_OBEN, STUFE_UNTEN -> s -> s.is(Items.COBBLESTONE_SLAB) || s.is(Items.COBBLED_DEEPSLATE_SLAB);
			case BANK -> s -> s.is(ItemTags.WOODEN_SLABS);
			case LADEN -> s -> s.is(ItemTags.WOODEN_TRAPDOORS);
			case BALKEN -> s -> s.is(ItemTags.LOGS);
			case TREPPE -> s -> s.is(Items.COBBLESTONE_STAIRS) || s.is(Items.COBBLED_DEEPSLATE_STAIRS);
			case STEIN -> Haus::steinItem;
			case GLAS -> s -> s.is(Items.GLASS);
		};
	}

	private static boolean zierPasst(ClientLevel level, Merk m, Zier z, BlockPos b, BlockState s) {
		return switch (z.art) {
			case ERDE -> fest(level, b);
			case ZAUN -> s.is(BlockTags.FENCES);
			case STUFE_OBEN, BANK -> s.getBlock() instanceof SlabBlock && s.getValue(SlabBlock.TYPE) != SlabType.BOTTOM;
			case STUFE_UNTEN -> s.getBlock() instanceof SlabBlock && s.getValue(SlabBlock.TYPE) != SlabType.TOP;
			case LADEN -> s.getBlock() instanceof TrapDoorBlock && s.getValue(TrapDoorBlock.OPEN);
			case BALKEN -> s.is(BlockTags.LOGS);
			case TREPPE -> s.getBlock() instanceof StairBlock && s.getValue(StairBlock.FACING) == seitlich(m, z.dx) && s.getValue(StairBlock.HALF) == Half.BOTTOM;
			case STEIN -> stein(s);
			case GLAS -> s.is(BlockTags.IMPERMEABLE);
		};
	}

	private static Direction seitlich(Merk m, int dx) {
		Direction rechts = tuer(m).getCounterClockWise();
		return dx < 0 ? rechts.getOpposite() : rechts;
	}

	/** So soll der Block aus diesem Stapel dort stehen. */
	private static BlockState zierSoll(Merk m, Zier z, ItemStack stapel) {
		BlockState s = net.minecraft.world.level.block.Block.byItem(stapel.getItem()).defaultBlockState();
		return switch (z.art) {
			case STUFE_OBEN, BANK -> s.setValue(SlabBlock.TYPE, SlabType.TOP);
			case STUFE_UNTEN -> s.setValue(SlabBlock.TYPE, SlabType.BOTTOM);
			case LADEN -> s.setValue(TrapDoorBlock.FACING, seitlich(m, z.dx)).setValue(TrapDoorBlock.HALF, Half.BOTTOM);
			case BALKEN -> s.hasProperty(RotatedPillarBlock.AXIS) ? s.setValue(RotatedPillarBlock.AXIS, tuer(m).getAxis()) : s;
			case TREPPE -> s.setValue(StairBlock.FACING, seitlich(m, z.dx)).setValue(StairBlock.HALF, Half.BOTTOM);
			default -> s;
		};
	}

	/** Steht vor der Tür schon ein richtiges Zierteil? Das räumt er beim Bauen nicht weg. */
	private static boolean zierSteht(Merk m, ClientLevel level, int x, int h, int z) {
		BlockPos b = welt(m, x, h, z);
		return ZIER.stream().anyMatch(t -> t.x == x && t.h == h && t.z == z && zierPasst(level, m, t, b, level.getBlockState(b)));
	}

	/** Natur, die da im Weg ist (Laub, Ast, Erde, Blumen). Anderes, was jemand hingebaut hat, bleibt stehen. */
	private static boolean imWeg(ClientLevel level, BlockPos b, BlockState s) {
		return s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(BlockTags.DIRT) || s.is(Blocks.GRASS_BLOCK) || s.is(BlockTags.SAND)
				|| s.getCollisionShape(level, b).isEmpty() && !s.hasBlockEntity() && !fackel(s) && s.getFluidState().isEmpty();
	}

	/** Was vom Schmuck noch fehlt (ohne Stellen, an denen etwas anderes steht). */
	private static List<Zier> zierOffen(Merk m, LocalPlayer p) {
		ClientLevel level = (ClientLevel) p.level();
		List<Zier> l = new ArrayList<>();
		for (Zier z : ZIER) {
			if (m.art == 0 && !z.alt || z.art == Zierart.GLAS && hat(p, zierItem(z.art)) == 0) {
				continue;
			}
			BlockPos b = welt(m, z.x, z.h, z.z);
			BlockState s = level.getBlockState(b);
			if (!zierPasst(level, m, z, b, s) && (s.canBeReplaced() || imWeg(level, b, s) || z.art == Zierart.GLAS && s.is(BlockTags.PLANKS)
					|| z.art == Zierart.LADEN && s.getBlock() instanceof TrapDoorBlock)) {
				l.add(z);
			}
		}
		return l;
	}

	/** Weg vor der Tür: nur auf ebenem Gras. */
	private static List<BlockPos> wegOffen(Merk m, ClientLevel level) {
		List<BlockPos> l = new ArrayList<>();
		for (int z = 4; z <= 9; z++) {
			for (int x = -1; x <= 1; x++) {
				BlockPos b = welt(m, x, 0, z);
				BlockState s = level.getBlockState(b), o = level.getBlockState(b.above());
				if ((z < 7 || x == 0) && (s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT)) && (o.isAir() || o.canBeReplaced() && o.getFluidState().isEmpty())) {
					l.add(b);
				}
			}
		}
		return l;
	}

	/** So oft hat er in diesem Durchgang schon am Schmuck gebaut. */
	private static int schmuckLaeufe;

	private static int zahl(List<Zier> l, Zierart... arten) {
		return (int) l.stream().filter(z -> List.of(arten).contains(z.art)).count();
	}

	/** Dunkles Dach aus Tiefenschiefer, wenn er genug davon hat (oder schon damit angefangen hat), sonst Bruchstein. */
	private static boolean dunkel(Merk m, LocalPlayer p, int noetig) {
		int hell = hat(p, s -> s.is(Items.COBBLESTONE_STAIRS)), dunkel = hat(p, s -> s.is(Items.COBBLED_DEEPSLATE_STAIRS));
		for (Zier z : ZIER) {
			if (z.art == Zierart.TREPPE) {
				BlockState s = p.level().getBlockState(welt(m, z.x, z.h, z.z));
				hell += s.is(Blocks.COBBLESTONE_STAIRS) ? 1 : 0;
				dunkel += s.is(Blocks.COBBLED_DEEPSLATE_STAIRS) ? 1 : 0;
			}
		}
		return hell + dunkel > 0 ? dunkel > hell : hat(p, s -> s.is(Items.COBBLED_DEEPSLATE)) >= noetig;
	}

	private static void schmuckPlanen(Merk m, LocalPlayer p, List<Object[]> plan) {
		List<Zier> l = zierOffen(m, p);
		int weg = wegOffen(m, (ClientLevel) p.level()).size();
		if (l.size() <= m.zierRest) {
			l = List.of();
		}
		if (schmuckLaeufe >= 3 || l.isEmpty() && (weg <= 3 || schmuckLaeufe > 0)) {
			return;
		}
		// Stein: 6 geben 4 Treppen, 3 geben 6 Stufen
		int treppen = zahl(l, Zierart.TREPPE), stufen = zahl(l, Zierart.STUFE_OBEN, Zierart.STUFE_UNTEN);
		int machT = Math.max(0, treppen - hat(p, zierItem(Zierart.TREPPE))), machS = Math.max(0, stufen - hat(p, zierItem(Zierart.STUFE_OBEN)));
		int stein = (machT + 3) / 4 * 6 + (machS + 5) / 6 * 3;
		boolean dunkel = dunkel(m, p, stein);
		Item sorte = dunkel ? Items.COBBLED_DEEPSLATE : Items.COBBLESTONE;
		int da = hat(p, s -> s.is(sorte)), geruest = l.isEmpty() ? 0 : m.art == 0 ? 4 : 10, bloecke = hat(p, Werkbank::bauBlock);
		int fehltStein = Math.max(stein - da, stein + zahl(l, Zierart.STEIN) + geruest - bloecke);
		if (fehltStein > 0) {
			plan.add(new Object[] {"Bruchstein für das schöne Dach", "stein " + Math.min(64, fehltStein + 4)});
		}
		// Holz: alles aus der Sorte, von der er am meisten hat
		int baenke = Math.max(0, zahl(l, Zierart.BANK) - hat(p, zierItem(Zierart.BANK))), laeden = Math.max(0, zahl(l, Zierart.LADEN) - hat(p, zierItem(Zierart.LADEN)));
		int zaun = Math.max(0, zahl(l, Zierart.ZAUN) - hat(p, zierItem(Zierart.ZAUN))), balken = zahl(l, Zierart.BALKEN), stamm = hat(p, item(Teil.STAMM));
		boolean schaufel = weg > 0 && hat(p, s -> s.is(ItemTags.SHOVELS)) == 0;
		int bretter = (baenke + 5) / 6 * 3 + (laeden + 1) / 2 * 6 + (zaun + 2) / 3 * 4 + (zaun > 0 || schaufel ? 4 : 0);
		Item holz = holzArt(p);
		int davon = hat(p, s -> s.is(holz)) + 4 * hat(p, s -> s.is(ItemTags.LOGS) && bretter(s.getItem()) == holz);
		int fehltHolz = Math.max(balken + (Math.max(0, bretter - hat(p, s -> s.is(holz))) + 3) / 4 - stamm, (bretter - davon + 3) / 4);
		if (fehltHolz > 0) {
			plan.add(new Object[] {"Holz für Balken und Vordach", "holz " + Math.min(16, Math.max(3, fehltHolz))});
		}
		List<CraftPlan.Wunsch> w = new ArrayList<>();
		if (fehltStein <= 0) {
			wunsch(w, p, dunkel ? Items.COBBLED_DEEPSLATE_STAIRS : Items.COBBLESTONE_STAIRS, machT);
			wunsch(w, p, dunkel ? Items.COBBLED_DEEPSLATE_SLAB : Items.COBBLESTONE_SLAB, machS);
		}
		if (fehltHolz <= 0) {
			wunsch(w, p, ausHolz(holz, "_slab"), baenke);
			wunsch(w, p, ausHolz(holz, "_trapdoor"), laeden);
			wunsch(w, p, ausHolz(holz, "_fence"), zaun);
			wunsch(w, p, Items.STONE_SHOVEL, schaufel ? 1 : 0);
		}
		if (!w.isEmpty()) {
			plan.add(new Object[] {"Treppen und Stufen craften", (Runnable) () -> HolBot.herstellen(w, "Treppen, Stufen und Fensterläden")});
		}
		if (l.stream().anyMatch(z -> hat(p, zierItem(z.art)) > 0) || weg > 0) {
			plan.add(new Object[] {"Haus schön machen", (Runnable) () -> {
				schmuckLaeufe++;
				HolBot.schrittStarten("Haus schön machen", new Schmuecken());
			}});
		}
	}

	/** Womit er das baut: Balken je Giebel aus einem Holz, sonst wovon er am meisten hat. */
	private static ItemStack zierStapel(LocalPlayer p, Merk m, Zier z) {
		for (Zier t : ZIER) {
			if (z.art == Zierart.BALKEN && t.art == z.art && t.z == z.z) {
				Item i = p.level().getBlockState(welt(m, t.x, t.h, t.z)).getBlock().asItem();
				ItemStack s = i == Items.AIR ? ItemStack.EMPTY : haeufigste(p, x -> x.is(i) && x.is(ItemTags.LOGS));
				if (!s.isEmpty()) {
					return s;
				}
			}
		}
		return haeufigste(p, zierItem(z.art));
	}

	private static void wunsch(List<CraftPlan.Wunsch> w, LocalPlayer p, Item i, int mehr) {
		if (mehr > 0) {
			w.add(new CraftPlan.Wunsch(i, hat(p, s -> s.is(i)) + mehr));
		}
	}

	/** Beim Dachdecken abgerutscht und auf dem Dach gelandet: von dort findet er keinen Weg, also seitlich hinunter (kostet höchstens ein Herz). */
	private static boolean vomDach(Minecraft mc, LocalPlayer p, Merk m, boolean aufGeruest) {
		if (m.mitte == null || m.art == 0 || aufGeruest || p.getY() < m.mitte[1] + 5.2 || p.getY() > m.mitte[1] + 11) {
			return false;
		}
		BlockPos r = welt(m, 1, 0, 0).subtract(ort(m.mitte)), v = welt(m, 0, 0, 1).subtract(ort(m.mitte));
		Vec3 d = p.position().subtract(Vec3.atBottomCenterOf(ort(m.mitte)));
		double x = d.x * r.getX() + d.z * r.getZ(), z = d.x * v.getX() + d.z * v.getZ();
		if (Math.abs(x) > 5 || Math.abs(z) > 5) {
			return false;
		}
		Sicht.loslassen(mc);
		HolBot.tastenLos(mc);
		double s = (x < 0 ? -6.5 : 6.5) - x;
		Mensch.halten(mc, p, p.position().add(r.getX() * s, 0, r.getZ() * s));
		return true;
	}

	/** Geht die Stände der Reihe nach ab und setzt von jedem aus, was von dort richtig herum geht. Zum Schluss der Weg vor der Tür. */
	private static final class Schmuecken implements HolBot.Schritt {
		private int ticks, standTicks, nr, fuss, leer, zielTicks, ruhig, klickAb, getan, ohneWeg, runde;
		private boolean aktiv, schluss, wegTeil;
		private String was = "macht das Haus schön";
		/** Steigt auf Säulen und baut sie wieder ab, wie beim Hausbau. */
		private final Bauen turm = new Bauen();
		private final Map<Object, Integer> fehler = new HashMap<>(), geklickt = new HashMap<>();
		private BlockPos naechste;
		private int naechsterFuss;
		private Vec3 naechsteLehne;
		private Zier jetzt;
		private Grossbau.Ziel ziel;

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			if (m.mitte == null || !geladen(m, p)) {
				return "!Ich bin zu weit weg vom Haus.";
			}
			if (++ticks > 20 * 60 * 13) {
				return "!Das dauert zu lange.";
			}
			if (keinWeg) {
				keinWeg = false;
				ohneWeg++;
			}
			if (vomDach(mc, p, m, turm.basis != null && turm.aufSaeule(p, m))) {
				was = "springt vom Dach";
				return null;
			}
			schluss |= ticks > 20 * 60 * 12 || ticks % 40 == 0 && insBett(mc, p);
			if (wegTeil) {
				return schluss ? spaeter(mc, p) : weg(mc, p, level, m);
			}
			boolean ende = schluss || nr >= STAENDE.size() && naechste == null;
			if (!aktiv) {
				if (!ende && naechste == null) {
					HolBot.tastenLos(mc);
					suchen(level, p, m); // je Tick nur einen Stand, das Nachrechnen kostet Zeit
					return null;
				}
				if (turm.basis != null && (ende || !turm.basis.equals(naechste))) {
					was = "baut das Gerüst ab";
					if (++standTicks < 20 * 60 && turm.abbauenSaeule(mc, p, level, m) == null) {
						return null;
					}
					turm.basis = null;
					standTicks = 0;
				}
				if (schluss) {
					return spaeter(mc, p);
				}
				if (ende) {
					wegTeil = true;
					standTicks = 0;
					return null;
				}
				turm.basis = naechste;
				fuss = naechsterFuss;
				fehler.values().removeIf(x -> x < 3); // von hier aus vielleicht
				turm.lehne = naechsteLehne;
				turm.lehnTicks = 0;
				naechste = null;
				aktiv = true;
				standTicks = 0;
				ohneWeg = 0;
				leer = 0;
				return null;
			}
			if (schluss || ++standTicks > 20 * 90 || ohneWeg > 5) {
				aktiv = false; // fertig für heute, oder da kommt er nicht hin oder nicht hinauf
				standTicks = 0;
				jetzt = null;
				Sicht.loslassen(mc);
				return null;
			}
			was = fuss > 3 ? "deckt das Dach" : "baut Vordach und Fensterläden";
			if (turm.hoehe(mc, p, level, m, fuss)) {
				arbeiten(mc, p, level, m);
			} else {
				jetzt = null;
			}
			return null;
		}

		private String spaeter(Minecraft mc, LocalPlayer p) {
			HolBot.tastenLos(mc);
			schmuckLaeufe--; // die Nacht zählt nicht als Versuch
			return "Am Haus geht es später weiter.";
		}

		private void suchen(ClientLevel level, LocalPlayer p, Merk m) {
			int[] s = STAENDE.get(nr++);
			BlockPos c = welt(m, s[0], 0, s[1]), b = null;
			if (turm.basis != null && turm.basis.getX() == c.getX() && turm.basis.getZ() == c.getZ()) {
				b = turm.basis;
			}
			for (int d = 2; d >= -4 && b == null; d--) {
				BlockPos x = c.above(d);
				if ((fest(level, x) || level.getBlockState(x).is(Blocks.DIRT_PATH)) && HolBot.frei(level, x.above()) && HolBot.frei(level, x.above(2))) {
					b = x;
				}
			}
			int f = b == null ? 99 : s[2] == 1 ? 1 : Math.max(1, s[2] - b.getY() + m.mitte[1]);
			if (f > 10) {
				return;
			}
			Vec3 lehne = f < 7 || s[0] == 0 ? null : Vec3.atLowerCornerOf(welt(m, s[0] - Integer.signum(s[0]), 0, s[1]).subtract(c)).scale(0.38);
			Vec3 auge = Vec3.atBottomCenterOf(b.above(f)).add(0, 1.62, 0).add(lehne == null ? Vec3.ZERO : lehne);
			for (Zier z : zierOffen(m, p)) {
				if (geht(level, p, m, auge, z)) {
					naechste = b;
					naechsterFuss = f;
					naechsteLehne = lehne;
					return;
				}
			}
		}

		private boolean geht(ClientLevel level, LocalPlayer p, Merk m, Vec3 auge, Zier z) {
			BlockPos b = welt(m, z.x, z.h, z.z);
			double weit = auge.distanceTo(Vec3.atCenterOf(b));
			if (weit > 5.2 || fehler.getOrDefault(z, 0) > 2) {
				return false;
			}
			ItemStack stapel = zierStapel(p, m, z);
			BlockState s = level.getBlockState(b);
			if (!s.canBeReplaced()) {
				return weit < 4 && (!stapel.isEmpty() || s.getBlock() instanceof TrapDoorBlock);
			}
			return !stapel.isEmpty() && wie(level, p, auge, b, zierSoll(m, z, stapel), stapel) != null;
		}

		private static Grossbau.Ziel wie(ClientLevel level, LocalPlayer p, Vec3 auge, BlockPos b, BlockState soll, ItemStack stapel) {
			Grossbau.nurSicher = true;
			try {
				return Grossbau.wie(level, p, auge, b, soll, stapel);
			} finally {
				Grossbau.nurSicher = false;
			}
		}

		private Object soll(Merk m, LocalPlayer p) {
			ItemStack s = zierStapel(p, m, jetzt);
			return s.isEmpty() ? null : zierSoll(m, jetzt, s);
		}

		private void gehtNicht(Minecraft mc) {
			fehler.merge(jetzt, 1, Integer::sum);
			jetzt = null;
			Sicht.loslassen(mc);
		}

		private void arbeiten(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m) {
			if (jetzt == null) {
				for (Zier z : zierOffen(m, p)) {
					if (geht(level, p, m, p.getEyePosition(), z)) {
						jetzt = z;
						ziel = null;
						zielTicks = 0;
						ruhig = 0;
						leer = 0;
						break;
					}
				}
				if (jetzt == null) {
					aktiv = ++leer < 8; // kurz warten, falls der Server noch etwas zurücknimmt
					standTicks = aktiv ? standTicks : 0;
					return;
				}
			}
			BlockPos b = welt(m, jetzt.x, jetzt.h, jetzt.z);
			BlockState s = level.getBlockState(b);
			if (zierPasst(level, m, jetzt, b, s)) {
				jetzt = null;
				return;
			}
			if (++zielTicks > 70) {
				if (Boolean.getBoolean("holbot.debug")) {
					BlockHitResult fk = Sicht.fadenkreuz(p);
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("HAUS geht nicht {} soll={} ziel={} kreuz={} {}", jetzt, soll(m, p), ziel, fk == null ? null : fk.getBlockPos(), fk == null ? null : fk.getDirection());
				}
				gehtNicht(mc);
				return;
			}
			if (jetzt.art == Zierart.LADEN && s.getBlock() instanceof TrapDoorBlock) {
				// Hängt waagerecht: aufklappen, dann liegt er als Fensterladen an der Wand
				if (ticks >= klickAb && Griff.klicken(mc, p, b, null, null) == Griff.GEKLICKT) {
					klickAb = ticks + 25;
				}
				return;
			}
			if (!s.canBeReplaced()) {
				if (Sicht.durch(mc, p, b, 22F, x -> false) == Sicht.NICHT_ZU_SEHEN) {
					gehtNicht(mc);
				}
				return;
			}
			Sicht.loslassen(mc);
			ItemStack stapel = zierStapel(p, m, jetzt);
			if (stapel.isEmpty()) {
				jetzt = null;
				return;
			}
			BlockState soll = zierSoll(m, jetzt, stapel);
			if (ziel == null || zielTicks % 25 == 0) {
				ziel = wie(level, p, p.getEyePosition(), b, soll, stapel);
				if (ziel == null) {
					gehtNicht(mc);
					return;
				}
			}
			if (!HolBot.nimm(p, x -> x.is(soll.getBlock().asItem()))) {
				return;
			}
			Mensch.flott(p, ziel.punkt(), 40F);
			BlockHitResult h = Sicht.fadenkreuz(p);
			if (h == null || !h.getBlockPos().relative(h.getDirection()).equals(b) || Sicht.geht(level, h.getBlockPos())
					|| !Grossbau.richtig(level, b, Grossbau.wird(p, p.getInventory().getSelectedItem(), h), soll)) {
				ruhig = 0;
				return;
			}
			// Der Server muss seinen Blick kennen, sonst steht die Treppe falsch herum
			if (++ruhig < 3 || ticks < klickAb) {
				return;
			}
			HolBot.gesetztUm = System.currentTimeMillis();
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
			klickAb = ticks + Mensch.ticks(4, 8);
			ruhig = 0;
			getan++;
			if (geklickt.merge(jetzt, 1, Integer::sum) > 3) {
				fehler.put(jetzt, 3); // der Server nimmt es immer wieder weg
				jetzt = null;
			}
		}

		private String weg(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m) {
			was = "legt den Weg vor der Tür an";
			List<BlockPos> l = wegOffen(m, level);
			l.removeIf(b -> fehler.getOrDefault(b, 0) > 1);
			if (l.isEmpty() || hat(p, s -> s.is(ItemTags.SHOVELS)) == 0 || ++standTicks > 20 * 90) {
				Reise.stopp();
				HolBot.tastenLos(mc);
				return fertig(p, m);
			}
			BlockPos b = l.get(0);
			int r = naehern(mc, p, b.above(), 2.2);
			if (r != 1) {
				fehler.merge(b, r < 0 ? 2 : 0, Integer::sum);
				return null;
			}
			HolBot.tastenLos(mc);
			if (!level.getBlockState(b.above()).isAir()) { // unter Gras und Blumen wird es kein Weg
				if (Sicht.durch(mc, p, b.above(), 24F, x -> false) == Sicht.NICHT_ZU_SEHEN) {
					fehler.merge(b, 1, Integer::sum);
				}
				return null;
			}
			Sicht.loslassen(mc);
			if (Griff.klicken(mc, p, b, Direction.UP, s -> s.is(ItemTags.SHOVELS)) == Griff.GEHT_NICHT) {
				fehler.merge(b, 1, Integer::sum);
			}
			return null;
		}

		private String fertig(LocalPlayer p, Merk m) {
			List<Zier> l = zierOffen(m, p);
			if (!l.isEmpty() && getan > 0 && runde++ == 0) {
				nr = 0; // manches geht erst, wenn etwas anderes schon hängt
				getan = 0;
				wegTeil = false;
				fehler.clear();
				return null;
			}
			if (l.isEmpty()) {
				return "Das Haus ist jetzt richtig schön.";
			}
			if (l.stream().allMatch(z -> hat(p, zierItem(z.art)) > 0)) {
				m.zierRest = l.size(); // am Material lag es nicht: hier geht nicht mehr
				speichern();
			}
			return "Das Haus ist schöner geworden, " + l.size() + " Teile gingen nicht.";
		}

		@Override
		public void unterbrochen() {
			jetzt = null;
			turm.unterbrochen();
		}

		@Override
		public String was() {
			return was;
		}
	}

	// ------------------------------------------------------------------ Feld

	private static boolean acker(BlockState s) {
		return s.is(BlockTags.DIRT) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.FARMLAND) || s.is(Blocks.DIRT_PATH);
	}

	/** Wie weit ist das Feld? 0 = fertig, sonst so viele Stellen sind noch offen (Wasser, Hacken, Pflanzen). */
	private static int[] feldOffen(Merk m, LocalPlayer p) {
		int hacken = 0, pflanzen = 0, wasser = 0;
		BlockPos f = ort(m.feld);
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				BlockPos b = f.offset(x, 0, z);
				BlockState s = p.level().getBlockState(b);
				if (x == 0 && z == 0) {
					wasser = s.getFluidState().isSource() ? 0 : 1;
				} else if (!s.is(Blocks.FARMLAND)) {
					hacken++;
					pflanzen++;
				} else if (p.level().getBlockState(b.above()).isAir()) {
					pflanzen++;
				}
			}
		}
		return new int[] {wasser, hacken, pflanzen};
	}

	/** So oft hat er in diesem Durchgang schon am Feld gearbeitet (damit er nicht ewig an einer Stelle weitermacht). */
	static int feldLaeufe, ernten, bauLaeufe;

	private static void feldPlanen(Minecraft mc, LocalPlayer p, Merk m, List<Object[]> plan) {
		if (m.feld == null) {
			BlockPos f = wieseSuchen((ClientLevel) p.level(), m, 2, 24);
			if (f == null) {
				return; // kein flaches Stück Wiese in der Nähe
			}
			m.feld = new int[] {f.getX(), f.getY(), f.getZ()};
			speichern();
			kastenSetzen(m);
		}
		int reif = 0;
		for (BlockPos b : BlockPos.betweenClosed(ort(m.feld).offset(-2, 1, -2), ort(m.feld).offset(2, 1, 2))) {
			BlockState s = p.level().getBlockState(b);
			reif += s.getBlock() instanceof net.minecraft.world.level.block.CropBlock c && c.isMaxAge(s) ? 1 : 0;
		}
		if (reif >= 4 && ernten < 4) {
			if (!p.blockPosition().closerThan(ort(m.feld), 6)) {
				plan.add(new Object[] {"Zum Feld gehen", (Runnable) () -> HolBot.geheZu(ort(m.feld).above(), 4, "zum Feld")});
			}
			int n = reif;
			plan.add(new Object[] {"Weizen ernten", (Runnable) () -> {
				ernten++;
				HolBot.farmStarten(s -> s.getBlock() instanceof net.minecraft.world.level.block.CropBlock c && c.isMaxAge(s), n);
			}});
		}
		int weizen = hat(p, s -> s.is(Items.WHEAT)) - Gehege.weizenFuerTiere();
		if (weizen >= 6) {
			int brot = hat(p, s -> s.is(Items.BREAD)) + weizen / 3;
			plan.add(new Object[] {"Brot backen", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.BREAD, brot)), "Brot")});
		}
		int[] o = feldOffen(m, p);
		int samen = hat(p, s -> s.is(Items.WHEAT_SEEDS));
		int gepflanzt = 24 - o[2];
		if (feldLaeufe > 4 || o[0] == 0 && o[1] <= 3 && (o[2] <= o[1] || samen == 0 && gepflanzt >= 8)) {
			return;
		}
		if (o[0] > 0 && hat(p, s -> s.is(Items.WATER_BUCKET)) == 0) {
			int eisen = hat(p, s -> s.is(Items.IRON_INGOT)), roh = hat(p, s -> s.is(Items.RAW_IRON));
			if (hat(p, s -> s.is(Items.BUCKET)) > 0 || eisen >= 3) {
				plan.add(new Object[] {hat(p, s -> s.is(Items.BUCKET)) > 0 ? "Eimer füllen" : "Wassereimer", (Runnable) () -> HolBot.schrittStarten("Wassereimer", new Durchspielen.WasserHolen())});
			} else if (eisen + roh >= (schildDa(p) ? 3 : 4)) {
				if (Werkbank.hat(p, Ofen::brennstoff)) {
					plan.add(new Object[] {"Eisen schmelzen", (Runnable) () -> HolBot.schmelzenMitOfen(p)});
				} else {
					plan.add(new Object[] {"Brennstoff", "holz 4"});
				}
			} else {
				ersatzPicken(p, plan);
				plan.add(new Object[] {"Eisen für einen Eimer", "eisen " + ((schildDa(p) ? 3 : 4) - eisen - roh)});
			}
		}
		if (!schildDa(p) && hat(p, s -> s.is(Items.IRON_INGOT)) > 0) {
			plan.add(new Object[] {"Schild", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.SHIELD, 1)), "Schild")});
		}
		if (o[1] > 0 && hat(p, s -> s.is(ItemTags.HOES)) == 0) {
			plan.add(new Object[] {"Hacke", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.STONE_HOE, 1)), "Hacke")});
		}
		if (samen + gepflanzt < 12) {
			plan.add(new Object[] {"Samen aus Gras holen", (Runnable) () -> HolBot.schrittStarten("Samen", new Samen(12 - gepflanzt))});
		}
		if (o[0] == 0 || hat(p, s -> s.is(Items.WATER_BUCKET)) > 0) {
			plan.add(new Object[] {"Feld anlegen", (Runnable) () -> {
				feldLaeufe++;
				HolBot.schrittStarten("Feld anlegen", new Feld());
			}});
		}
	}

	/** Wiese (5x5 fürs Feld, 7x7 fürs Gehege) neben dem Haus, möglichst flach, nicht vor der Tür. */
	static BlockPos wieseSuchen(ClientLevel level, Merk m, int r, double bestWert) {
		BlockPos h = ort(m.mitte), beste = null;
		Direction vor = tuer(m);
		int aussen = r == 2 && !bewohner ? 14 : 30, frei = m.art == 0 ? 0 : 1; // Platz für Überstand und Vordach
		for (int x = -aussen; x <= aussen; x++) {
			for (int z = -aussen; z <= aussen; z++) {
				if (Math.max(Math.abs(x), Math.abs(z)) < 5 + frei + r || !level.hasChunk(h.getX() + x >> 4, h.getZ() + z >> 4)) {
					continue;
				}
				int raus = x * vor.getStepX() + z * vor.getStepZ(), seite = Math.abs(x * vor.getStepZ()) + Math.abs(z * vor.getStepX());
				if (raus > 3 && seite < 2 + frei + r) {
					continue; // vor der Tür frei lassen
				}
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, h.getX() + x, h.getZ() + z) - 1;
				double wert = Math.max(Math.abs(x), Math.abs(z)) * 0.3 + Math.abs(y - h.getY()) * 2;
				BlockPos c = new BlockPos(h.getX() + x, y, h.getZ() + z);
				for (int i = -r; i <= r && wert < bestWert; i++) {
					for (int k = -r; k <= r; k++) {
						BlockPos b = c.offset(i, 0, k);
						if (zaunKasten != null && r != 3 && b.getX() >= zaunKasten.a.getX() - 1 && b.getX() <= zaunKasten.b.getX() + 1 && b.getZ() >= zaunKasten.a.getZ() - 1
								&& b.getZ() <= zaunKasten.b.getZ() + 1 || beetKasten != null && r != 1 && b.getX() >= beetKasten.a.getX() - 1 && b.getX() <= beetKasten.b.getX() + 1
								&& b.getZ() >= beetKasten.a.getZ() - 1 && b.getZ() <= beetKasten.b.getZ() + 1) {
							wert += 99; // da ist schon das Gehege oder das Beet
							break;
						}
						if (!Siedler.frei(m, b)) {
							wert += 99;
							break;
						}
						if (feldKasten != null && b.getX() >= feldKasten.a.getX() - 1 && b.getX() <= feldKasten.b.getX() + 1 && b.getZ() >= feldKasten.a.getZ() - 1
								&& b.getZ() <= feldKasten.b.getZ() + 1) {
							wert += 99; // da ist schon das Feld
							break;
						}
						int d = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ()) - 1 - y;
						BlockState s = level.getBlockState(b);
						if (Math.abs(d) > 1 || !(d < 0 ? s.canBeReplaced() && s.getFluidState().isEmpty() && acker(level.getBlockState(b.below())) : acker(s))) {
							wert += 99;
							break;
						}
						for (int o = 1; o <= 6; o++) {
							if (level.getBlockState(b.above(o)).blocksMotion() && !(o == 1 && d == 1)) {
								wert += 99; // Baum darüber
							}
						}
						wert += Math.abs(d) * 1.5;
					}
				}
				if (wert < bestWert) {
					bestWert = wert;
					beste = c;
				}
			}
		}
		return beste;
	}

	/** Gras abbauen, bis genug Weizensamen da sind. */
	private static final class Samen extends Durchspielen.Basis {
		private final int genug;
		private BlockPos gras;
		private int dran, weit;
		private final Set<BlockPos> schlecht = new HashSet<>();

		Samen(int genug) {
			this.genug = genug;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			int n = hat(p, s -> s.is(Items.WHEAT_SEEDS));
			was = "sammelt Samen (" + n + "/" + genug + ")";
			if (n >= genug) {
				return "Genug Samen.";
			}
			if (ticks % 40 == 0 && insBett(mc, p)) {
				return "Es wird dunkel, ich gehe schlafen.";
			}
			if (ticks > 20 * 60 * 6) {
				return n >= 4 ? "Ein paar Samen habe ich." : "!Hier finde ich nicht genug Samen.";
			}
			if (gras == null && !Griff.aufheben(mc, p, s -> s.is(Items.WHEAT_SEEDS), 5)) {
				return null;
			}
			if (gras != null && !gras(level.getBlockState(gras))) {
				gras = null;
				Sicht.loslassen(mc);
			}
			if (gras == null) {
				double nah = 1e9;
				for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-10, -4, -10), p.blockPosition().offset(10, 4, 10))) {
					double d = b.distSqr(p.blockPosition());
					if (d < nah && gras(level.getBlockState(b)) && !schlecht.contains(b)) {
						nah = d;
						gras = b.immutable();
					}
				}
				if (gras == null) {
					List<BlockPos> l = nebenbei(p, 40, 200, Samen::gras, null);
					if (l != null) {
						l.removeAll(schlecht);
					}
					if (l == null || l.isEmpty()) {
						return l == null || weiterziehen(mc, p, 60) ? null : "!Hier wächst kein Gras.";
					}
					gras = l.get(0);
				}
				Reise.stopp();
				dran = 0;
				weit = 0;
			}
			if (p.getEyePosition().distanceTo(Vec3.atCenterOf(gras)) > 3.8 || Reise.unterwegs()) {
				// Steht er schon nah und kommt trotzdem nicht hin (Gras viel tiefer): ganz heran, sonst eine andere Stelle
				boolean dicht = p.position().distanceTo(Vec3.atBottomCenterOf(gras)) <= 3.3;
				int r = naehern(mc, p, gras, dicht ? 0.9 : 2.4);
				if (r < 0 || r == 1 || ++weit > 20 * 20) {
					weit = 0;
					Reise.stopp();
					schlecht.add(gras);
					gras = null;
				}
				return null;
			}
			HolBot.tastenLos(mc);
			if (++dran > 40 || Sicht.durch(mc, p, gras, 30F, b -> gras(level.getBlockState(b))) == Sicht.NICHT_ZU_SEHEN) {
				Sicht.loslassen(mc);
				schlecht.add(gras);
				gras = null;
			}
			return null;
		}

		private static boolean gras(BlockState s) {
			return s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN);
		}

		@Override
		public void unterbrochen() {
			super.unterbrochen();
			gras = null;
			Reise.stopp();
		}
	}

	/** 5x5 Feld: ebnen, Wasser in die Mitte, hacken, säen. */
	/** Was am Beet noch fehlt: 5 = Wasser und vier Rohre, 0 = fertig. */
	private static int beetOffen(Merk m, LocalPlayer p) {
		BlockPos b = ort(m.beet);
		int n = p.level().getBlockState(b).getFluidState().isSource() ? 0 : 3; // ohne Wasser wächst nichts
		for (Direction d : Direction.Plane.HORIZONTAL) {
			n += p.level().getBlockState(b.relative(d).above()).is(Blocks.SUGAR_CANE) ? 0 : 1;
		}
		return n;
	}

	static int beetLaeufe;

	/** Zuckerrohrbeet neben dem Haus: für Papier und Bücher. Nur, wenn er Eimer und Zuckerrohr bekommt. */
	private static void beetPlanen(Minecraft mc, LocalPlayer p, Merk m, List<Object[]> plan) {
		if (m.beet != null && beetOffen(m, p) <= (hat(p, s -> s.is(Items.SUGAR_CANE)) > 0 ? 0 : 2) || beetLaeufe > 3 || HolBot.gesperrt(mc, "Zuckerrohrbeet anlegen")) {
			return;
		}
		boolean wasser = m.beet != null && p.level().getBlockState(ort(m.beet)).getFluidState().isSource();
		boolean eimer = hat(p, s -> s.is(Items.BUCKET)) > 0 || hat(p, s -> s.is(Items.WATER_BUCKET)) > 0;
		if (!wasser && !eimer) {
			return; // ohne Eimer lohnt es sich nicht
		}
		if (m.beet == null) {
			BlockPos b = wieseSuchen((ClientLevel) p.level(), m, 1, 40);
			if (b == null) {
				return;
			}
			m.beet = new int[] {b.getX(), b.getY(), b.getZ()};
			speichern();
			kastenSetzen(m);
		}
		if (hat(p, s -> s.is(Items.SUGAR_CANE)) < Math.min(2, beetOffen(m, p) - (wasser ? 2 : 5))) {
			plan.add(new Object[] {"Zuckerrohr für das Beet", (Runnable) () -> HolBot.schrittStarten("Zuckerrohr", Zaubern.rohr(4))});
		}
		if (!wasser && hat(p, s -> s.is(Items.WATER_BUCKET)) == 0) {
			plan.add(new Object[] {"Eimer füllen", (Runnable) () -> HolBot.schrittStarten("Wassereimer", new Durchspielen.WasserHolen())});
		}
		plan.add(new Object[] {"Zuckerrohrbeet anlegen", (Runnable) () -> {
			beetLaeufe++;
			HolBot.schrittStarten("Zuckerrohrbeet", new Feld(true));
		}});
	}

	private static final class Feld implements HolBot.Schritt {
		private int ticks, proTeil;
		private String was = "legt das Feld an";
		private final Map<BlockPos, Integer> fehler = new HashMap<>();
		private BlockPos letztes;
		/** Statt Weizen: ein Wasserloch mit vier Zuckerrohren rundherum. */
		private final boolean beet;

		Feld() {
			this(false);
		}

		Feld(boolean beet) {
			this.beet = beet;
			was = beet ? "legt das Zuckerrohrbeet an" : was;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			if (++ticks > 20 * 60 * 6 || (beet ? m.beet : m.feld) == null) {
				return "!Das Feld dauert zu lange.";
			}
			if (ticks % 40 == 0 && insBett(mc, p)) {
				Reise.stopp();
				return "Es wird dunkel, ich gehe schlafen.";
			}
			BlockPos f = ort(beet ? m.beet : m.feld), ziel = null;
			int art = 9;
			double nah = 1e9;
			for (int x = -2; x <= 2; x++) {
				for (int z = -2; z <= 2; z++) {
					BlockPos b = f.offset(x, 0, z);
					if (fehler.getOrDefault(b, 0) > 2 || beet && Math.abs(x) + Math.abs(z) > 1) {
						continue;
					}
					int a = arbeit(level, p, b, x == 0 && z == 0);
					double d = b.distToCenterSqr(p.position());
					if (beet && a == 5) {
						d = -d; // das hinterste zuerst, sonst verdeckt das Zuckerrohr die Sicht
					}
					if (a < art || a == art && d < nah) {
						art = a;
						nah = d;
						ziel = b;
					}
				}
			}
			if (ziel == null || art == 9) {
				HolBot.tastenLos(mc);
				if (beet) {
					return beetOffen(m, p) <= 2 ? "Das Zuckerrohrbeet ist fertig." : "!Das Zuckerrohrbeet klappt hier nicht richtig.";
				}
				int[] o = feldOffen(m, p);
				return o[0] + o[1] <= 3 ? "Das Feld ist fertig." : "!Das Feld klappt hier nicht richtig.";
			}
			if (!ziel.equals(letztes)) {
				letztes = ziel;
				proTeil = 0;
				Sicht.loslassen(mc);
			}
			if (++proTeil > 20 * 20) {
				fehler.merge(ziel, 1, Integer::sum);
				letztes = null;
				Reise.stopp();
				return null;
			}
			// Hacken und säen geht auch direkt unter den Füßen, auffüllen und gießen nicht
			boolean drauf = art >= 1 && art <= 3 && p.getBoundingBox().inflate(0, 0.1, 0).intersects(new net.minecraft.world.phys.AABB(ziel));
			if (p.getEyePosition().distanceTo(Vec3.atCenterOf(ziel).add(0, 0.5, 0)) > 3.6 || Reise.unterwegs() || drauf) {
				if (drauf && !Reise.unterwegs()) {
					// Nicht auf der Stelle stehen, an der er arbeitet
					Direction d = Direction.from2DDataValue((ziel.getX() + ziel.getZ() + proTeil / 60) & 3);
					Reise.zu(ziel.relative(d, 2).above(), 0.8);
				}
				if (naehern(mc, p, ziel.above(), 2) < 0) {
					fehler.merge(ziel, 1, Integer::sum);
				}
				return null;
			}
			HolBot.tastenLos(mc);
			int r = Griff.LAEUFT;
			switch (art) {
				case 0 -> { // oben drauf wegräumen
					was = "räumt das Feld frei";
					BlockPos weg = ziel.above(level.getBlockState(ziel.above(2)).blocksMotion() ? 2 : 1);
					if (Sicht.durch(mc, p, weg, 24F, b -> false) == Sicht.NICHT_ZU_SEHEN) {
						r = Griff.GEHT_NICHT;
					}
				}
				case 1 -> {
					was = "füllt Löcher auf";
					Predicate<ItemStack> erde = s -> s.is(Items.DIRT) || s.is(Items.GRASS_BLOCK);
					r = Griff.setzen(mc, p, ziel, erde);
					if (r == Griff.FEHLT) {
						return "!Mir fehlt Erde für das Feld.";
					}
				}
				case 2 -> {
					was = "gräbt das Loch für das Wasser";
					if (Sicht.durch(mc, p, ziel, 24F, b -> false) == Sicht.NICHT_ZU_SEHEN) {
						r = Griff.GEHT_NICHT;
					}
				}
				case 3 -> {
					was = "gießt das Wasser hinein";
					Sicht.loslassen(mc);
					if (HolBot.nimm(p, s -> s.is(Items.WATER_BUCKET))) {
						Vec3 punkt = insLoch(level, p, ziel);
						if (punkt == null) { // vom Rand aus nicht zu sehen: näher heran
							Reise.zu(ziel.relative(Direction.from2DDataValue(proTeil / 40 & 3)).above(), 0.4);
							return null;
						}
						boolean unten = Mensch.schauen(p, punkt, 24F);
						BlockHitResult h = Sicht.fadenkreuz(p);
						if (unten && h != null && h.getBlockPos().relative(h.getDirection()).equals(ziel) && proTeil % 10 == 5) {
							mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
							p.swing(InteractionHand.MAIN_HAND);
						}
					}
				}
				case 4 -> {
					was = "hackt die Erde";
					Sicht.loslassen(mc);
					r = Griff.klicken(mc, p, ziel, Direction.UP, s -> s.is(ItemTags.HOES));
				}
				default -> {
					was = beet ? "pflanzt Zuckerrohr" : "sät Weizen";
					Sicht.loslassen(mc);
					r = Griff.klicken(mc, p, ziel, Direction.UP, s -> s.is(beet ? Items.SUGAR_CANE : Items.WHEAT_SEEDS));
				}
			}
			if (r == Griff.GEHT_NICHT) {
				fehler.merge(ziel, 1, Integer::sum);
				letztes = null;
				if (beet && art == 5) {
					Reise.zu(ziel.offset(ziel.subtract(f)).above(), 0.6); // von außen geht es immer
				}
			}
			return null;
		}

		/** Eine Stelle im Loch (Boden oder Wand), die er von hier aus sieht. */
		private static Vec3 insLoch(ClientLevel level, LocalPlayer p, BlockPos loch) {
			List<Vec3> l = new ArrayList<>(List.of(Vec3.atBottomCenterOf(loch).add(0, 0.02, 0)));
			for (double h : new double[] {0.3, 0.6, 0.8}) {
				for (Direction d : Direction.Plane.HORIZONTAL) {
					l.add(Vec3.atBottomCenterOf(loch).add(d.getStepX() * 0.49, h, d.getStepZ() * 0.49));
				}
			}
			Vec3 auge = p.getEyePosition();
			for (Vec3 v : l) {
				BlockHitResult h = level.clip(new net.minecraft.world.level.ClipContext(auge, v.add(v.subtract(auge).normalize().scale(0.1)),
						net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
				if (h.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && h.getBlockPos().relative(h.getDirection()).equals(loch)) {
					return v;
				}
			}
			return null;
		}

		/** Was an dieser Stelle als Nächstes dran ist (kleiner = zuerst), 9 = nichts. */
		private int arbeit(ClientLevel level, LocalPlayer p, BlockPos b, boolean mitte) {
			BlockState s = level.getBlockState(b), o = level.getBlockState(b.above());
			if (o.blocksMotion() || level.getBlockState(b.above(2)).blocksMotion()) {
				return 0;
			}
			if (beet && !mitte && o.is(Blocks.SUGAR_CANE)) {
				return 9;
			}
			if (!o.isAir() && !(o.getBlock() instanceof net.minecraft.world.level.block.CropBlock) && !s.is(Blocks.FARMLAND)) {
				return 0; // Gras und Blumen
			}
			if (mitte) {
				if (s.getFluidState().isSource()) {
					return 9;
				}
				if (hat(p, x -> x.is(Items.WATER_BUCKET)) == 0) {
					return 9;
				}
				return s.isAir() || s.canBeReplaced() ? 3 : 2;
			}
			if (s.isAir() || s.canBeReplaced()) {
				return 1;
			}
			if (beet) {
				return acker(s) && o.isAir() && hat(p, x -> x.is(Items.SUGAR_CANE)) > 0 ? 5 : 9;
			}
			if (acker(s) && !s.is(Blocks.FARMLAND)) {
				return hat(p, x -> x.is(ItemTags.HOES)) > 0 ? 4 : 9;
			}
			return s.is(Blocks.FARMLAND) && o.isAir() && hat(p, x -> x.is(Items.WHEAT_SEEDS)) > 0 ? 5 : 9;
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
		}

		@Override
		public String was() {
			return was;
		}
	}

	/** Meldet das Ende (beendet den Modus). */
	private static final class Fertig implements HolBot.Schritt {
		private final String text;
		private int ticks;

		Fertig(String text) {
			this.text = text;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			return ++ticks > 20 * 30 || tuerZu(mc, p, level, merk(mc)) ? text : null;
		}

		@Override
		public String was() {
			return "macht die Tür zu";
		}
	}

	/** Hineingehen und die Tür hinter sich zumachen. true = ist zu (oder es gibt keine). */
	private static boolean tuerZu(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m) {
		BlockPos t = welt(m, TUER.x, TUER.h, TUER.z);
		BlockState s = level.getBlockState(t);
		if (!drinnen(m, p) || !(s.getBlock() instanceof DoorBlock)) {
			if (!(s.getBlock() instanceof DoorBlock)) {
				return true;
			}
			hin(mc, p, welt(m, 0, 1, 1), 0.4);
			return false;
		}
		if (!s.getValue(DoorBlock.OPEN)) {
			HolBot.tastenLos(mc);
			return true;
		}
		if (hin(mc, p, welt(m, 0, 1, 1), 0.4)) {
			Griff.klicken(mc, p, t, null, null);
		}
		return false;
	}

	/** Bett auch tagsüber einmal anklicken: Dann wacht er nach einem Tod zu Hause auf und nicht am Weltspawn. */
	private static final class Startpunkt implements HolBot.Schritt {
		private int ticks;

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			if (++ticks > 20 * 40) {
				return "!Ich komme nicht ans Bett.";
			}
			if (hin(mc, p, welt(m, BETT.vonX - 1, 1, 0), 0.5) && Griff.klicken(mc, p, welt(m, BETT.x, BETT.h, BETT.z), null, null) == Griff.GEKLICKT) {
				m.start = true;
				speichern();
				return "Startpunkt ist jetzt mein Bett.";
			}
			return null;
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
		}

		@Override
		public String was() {
			return "geht zum Bett";
		}
	}

	private static boolean nachtWarten(LocalPlayer p, Merk m) {
		long zeit = p.level().getOverworldClockTime() % 24000;
		BlockPos o = ort(m.mitte);
		return zeit > 12800 && p.getArmorValue() < 8 && p.getFoodData().getFoodLevel() > 6 && p.level().getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL
				&& Math.abs(p.getX() - o.getX()) < 24 && Math.abs(p.getZ() - o.getZ()) < 24 && p.getY() > o.getY() - 10;
	}

	/** Im Haus bleiben, Tür zu, bis es hell ist. */
	private static final class Nacht implements HolBot.Schritt {
		private int ticks;
		private boolean gesagt;

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			if (!nachtWarten(p, m) || ++ticks > 20 * 60 * 10) {
				return "Es ist hell, ich mache weiter.";
			}
			if (!tuerZu(mc, p, level, m)) {
				return null;
			}
			if (!gesagt) {
				gesagt = true;
				HolBot.melden("Es ist Nacht und ich habe weder Bett noch Rüstung. Ich warte im Haus, bis es hell ist.", false);
			}
			hin(mc, p, ort(m.mitte).above(), 0.8);
			return null;
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
		}

		@Override
		public String was() {
			return "wartet im Haus, bis es hell ist";
		}
	}

	/** Nachts im eigenen Bett schlafen. Klappt es nicht (Monster, andere Spieler wach), geht es nach einer Weile weiter. */
	private static final class Schlafen implements HolBot.Schritt {
		private int ticks, versuche, lag;
		private long zuletzt;

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			// Solange er im Bett liegt (das Schlaf-Fenster ist offen), ruht der Bot: daran merkt er, dass er geschlafen hat
			long jetzt = p.tickCount;
			boolean geruht = versuche > 0 && jetzt - zuletzt > 60 || lag > 60;
			zuletzt = jetzt;
			if (p.isSleeping()) {
				lag++;
				return null;
			}
			if (geruht || lag > 0 && !schlafenszeit(p)) {
				return schlafenszeit(p) ? "!Die Nacht ging nicht vorbei." : "Ausgeschlafen.";
			}
			if (++ticks > 20 * 90 || versuche > 6) {
				return "!Schlafen geht gerade nicht.";
			}
			if (vomDach(mc, p, m, false)) {
				return null;
			}
			if (!tuerZu(mc, p, level, m)) {
				return null;
			}
			if (hin(mc, p, welt(m, BETT.vonX - 1, 1, 0), 0.5) && Griff.klicken(mc, p, welt(m, BETT.x, BETT.h, BETT.z), null, null) == Griff.GEKLICKT) {
				versuche++;
			}
			return null;
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
		}

		@Override
		public String was() {
			return "geht schlafen";
		}
	}

	private static boolean schildDa(LocalPlayer p) {
		return p.getOffhandItem().is(Items.SHIELD) || hat(p, s -> s.is(Items.SHIELD)) > 0;
	}

	/** Vor dem Erzsuchen: drei Steinspitzhacken, damit er nicht mittendrin ohne dasteht. */
	private static void ersatzPicken(LocalPlayer p, List<Object[]> plan) {
		if (HolBot.stufe(p, "_pickaxe") <= 2 && hat(p, s -> s.is(ItemTags.LOGS)) * 4 + hat(p, s -> s.is(ItemTags.PLANKS)) < 12) {
			plan.add(new Object[] {"Holz für unterwegs", "holz 6"}); // für neue Werkzeuge unten im Gang
		}
		if (HolBot.stufe(p, "_pickaxe") <= 2 && hat(p, s -> s.is(Items.STONE_PICKAXE)) < 3
				&& hat(p, s -> s.is(net.minecraft.tags.ItemTags.STONE_TOOL_MATERIALS)) >= 6) {
			plan.add(new Object[] {"Ersatz-Spitzhacken", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.STONE_PICKAXE, 3)), "Ersatz-Spitzhacken")});
		}
	}

	/** Steht das Bett, ist es dunkel, und hat das Schlafen nicht gerade erst nicht geklappt? */
	static boolean insBett(Minecraft mc, LocalPlayer p) {
		Merk m = merk(mc);
		// Unter der Erde ist die Nacht egal, da lieber weitermachen
		return schlafenszeit(p) && geladen(m, p) && bettDa(m, p) && p.getY() > m.mitte[1] - 10 && !HolBot.gesperrt(mc, "Schlafen");
	}

	private static boolean schlafenszeit(LocalPlayer p) {
		long zeit = p.level().getOverworldClockTime() % 24000;
		return zeit > 12600 && zeit < 23000;
	}

	/** Bretter der Holzart, von der er am meisten hat. */
	private static Item holzArt(LocalPlayer p) {
		Map<Item, Integer> arten = new HashMap<>();
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			Item b = s.is(ItemTags.LOGS) ? bretter(s.getItem()) : s.is(ItemTags.PLANKS) ? s.getItem() : null;
			if (b != null) {
				arten.merge(b, s.getCount() * (s.is(ItemTags.LOGS) ? 4 : 1), Integer::sum);
			}
		}
		return arten.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(Items.OAK_PLANKS);
	}

	/** Etwas aus dieser Holzart, z. B. {@code _door}, {@code _slab}. */
	private static Item ausHolz(Item bretter, String was) {
		Item t = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(BuiltInRegistries.ITEM.getKey(bretter).getPath().replace("_planks", was)));
		return t == Items.AIR ? BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("oak" + was)) : t;
	}

	/** Tür aus dem Holz, von dem er am meisten hat. */
	private static Item tuerArt(LocalPlayer p) {
		return ausHolz(holzArt(p), "_door");
	}

	/** Welches Holz (oder welcher Stein) hierhin: dieselbe Sorte wie darunter oder daneben, sonst die häufigste. Sonst wird das Haus bunt gescheckt. */
	private static Predicate<ItemStack> sorte(LocalPlayer p, Merk m, Platz b) {
		Predicate<ItemStack> art = item(b.teil);
		List<BlockPos> neben = new ArrayList<>(List.of(welt(m, b.x, b.h - 1, b.z)));
		if (b.teil != Teil.STAMM) {
			neben.addAll(List.of(welt(m, b.x - 1, b.h, b.z), welt(m, b.x + 1, b.h, b.z), welt(m, b.x, b.h, b.z - 1), welt(m, b.x, b.h, b.z + 1)));
		} else if (b.h == 1) {
			neben.addAll(List.of(welt(m, -b.x, 1, b.z), welt(m, b.x, 1, -b.z), welt(m, -b.x, 1, -b.z)));
		}
		for (BlockPos n : neben) {
			Item i = p.level().getBlockState(n).getBlock().asItem();
			if (i != Items.AIR && art.test(new ItemStack(i)) && hat(p, s -> s.is(i)) >= (b.teil == Teil.STAMM && b.h == 1 ? 4 : 1)) {
				return s -> s.is(i);
			}
		}
		ItemStack s = haeufigste(p, art);
		return s.isEmpty() ? art : x -> x.is(s.getItem());
	}

	/** Davon hat er am meisten. */
	private static ItemStack haeufigste(LocalPlayer p, Predicate<ItemStack> art) {
		ItemStack beste = ItemStack.EMPTY;
		int n = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (!s.isEmpty() && art.test(s) && hat(p, x -> x.is(s.getItem())) > n) {
				n = hat(p, x -> x.is(s.getItem()));
				beste = s;
			}
		}
		return beste;
	}

	private static boolean materialDa(LocalPlayer p) {
		int stamm = hat(p, item(Teil.STAMM)), brett = hat(p, item(Teil.BRETT));
		return hat(p, Haus::steinItem) >= fehlt[1] && stamm >= fehlt[0] && brett + (stamm - fehlt[0]) * 4 >= fehlt[2];
	}

	private static void material(Minecraft mc, LocalPlayer p, List<Object[]> plan) {
		int stamm = hat(p, item(Teil.STAMM)), brett = hat(p, item(Teil.BRETT)), stein = hat(p, Haus::steinItem);
		// Tür, Werkbank, Kisten, Fackeln brauchen auch noch Holz
		int extra = 6 + 16 + 4;
		int brauchtStamm = fehlt[0] + Math.max(0, (fehlt[2] + extra - brett + 3) / 4);
		int brauchtStein = fehlt[1] + 8 + 14;
		if (stein < fehlt[1] + 6) {
			int n = Math.min(64, brauchtStein - stein);
			plan.add(new Object[] {"Bruchstein für die Wände (" + stein + "/" + brauchtStein + ")", "stein " + n});
		}
		if (stamm < fehlt[0] || brett + (stamm - fehlt[0]) * 4 < fehlt[2]) {
			int n = Math.min(16, brauchtStamm - stamm);
			plan.add(new Object[] {"Holz für das Haus (" + stamm + "/" + brauchtStamm + " Stämme)", "holz " + Math.max(2, n)});
		} else if (brett < fehlt[2]) {
			bretterCraften(p, fehlt[0], fehlt[2] - brett, plan, "Bretter für das Haus");
		}
	}

	/** Stämme zu Brettern, je Holzart; {@code lassen} Stämme bleiben übrig. */
	private static void bretterCraften(LocalPlayer p, int lassen, int fehlen, List<Object[]> plan, String name) {
		{
			Map<Item, Integer> arten = new LinkedHashMap<>();
			for (int i = 0; i < 36; i++) {
				ItemStack s = p.getInventory().getItem(i);
				if (s.is(ItemTags.LOGS)) {
					arten.merge(s.getItem(), s.getCount(), Integer::sum);
				}
			}
			int uebrig = hat(p, item(Teil.STAMM)) - lassen, noetig = (fehlen + 3) / 4;
			List<CraftPlan.Wunsch> l = new ArrayList<>();
			// Die häufigste Holzart zuerst: dann sind Wände und Böden aus einem Holz
			for (var e : arten.entrySet().stream().sorted(Map.Entry.<Item, Integer>comparingByValue().reversed()).toList()) {
				Item b = bretter(e.getKey());
				int n = Math.min(Math.min(e.getValue(), uebrig), noetig);
				if (b != null && n > 0) {
					l.add(new CraftPlan.Wunsch(b, hat(p, s -> s.is(b)) + n * 4));
					uebrig -= n;
					noetig -= n;
				}
			}
			if (!l.isEmpty()) {
				plan.add(new Object[] {name, (Runnable) () -> HolBot.herstellen(l, "Bretter")});
			}
		}
	}

	private static boolean steht(Merk m, LocalPlayer p, Moebel t) {
		return t.da.test(p.level().getBlockState(welt(m, t.x, t.h, t.z)));
	}

	private static List<Moebel> fehlendeMoebel(Merk m, LocalPlayer p) {
		List<Moebel> l = new ArrayList<>();
		if (!steht(m, p, TUER)) {
			l.add(TUER);
		}
		for (Moebel t : MOEBEL) {
			if (!steht(m, p, t)) {
				l.add(t);
			}
		}
		if (!steht(m, p, BETT) && hat(p, BETT.item) > 0) {
			l.add(BETT);
		}
		if ((zaubern || besser) && !tischSteht(m, p) && hat(p, TISCH.item) > 0) {
			l.add(TISCH);
		}
		return l;
	}

	private static void einrichtung(Minecraft mc, LocalPlayer p, Merk m, List<Object[]> plan) {
		List<Moebel> l = fehlendeMoebel(m, p);
		if (l.isEmpty()) {
			return;
		}
		int kisten = (int) l.stream().filter(t -> t.name.equals("Kiste")).count(), fackeln = (int) l.stream().filter(t -> t.name.equals("Fackel")).count();
		List<CraftPlan.Wunsch> w = new ArrayList<>();
		if (l.contains(TUER) && hat(p, TUER.item) == 0) {
			w.add(new CraftPlan.Wunsch(tuerArt(p), 1));
		}
		if (l.stream().anyMatch(t -> t.name.equals("Werkbank")) && hat(p, s -> s.is(Items.CRAFTING_TABLE)) == 0) {
			w.add(new CraftPlan.Wunsch(Items.CRAFTING_TABLE, 1));
		}
		if (l.stream().anyMatch(t -> t.name.equals("Ofen")) && hat(p, s -> s.is(Items.FURNACE)) == 0) {
			w.add(new CraftPlan.Wunsch(Items.FURNACE, 1));
		}
		if (hat(p, s -> s.is(Items.CHEST)) < kisten) {
			w.add(new CraftPlan.Wunsch(Items.CHEST, kisten));
		}
		if (!w.isEmpty()) {
			plan.add(new Object[] {"Sachen für das Haus craften", (Runnable) () -> HolBot.herstellen(w, "Einrichtung")});
		}
		// Erst hinstellen, was er schon hat: im Ofen macht er dann die Kohle für die Fackeln
		if (l.stream().anyMatch(t -> hat(p, t.item) > 0)) {
			plan.add(new Object[] {"Haus einrichten", (Runnable) () -> HolBot.schrittStarten("Haus einrichten", new Einrichten())});
		}
		if (hat(p, s -> s.is(Items.TORCH)) < fackeln) {
			if (hat(p, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL)) > 0) {
				plan.add(new Object[] {"Fackeln", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.TORCH, fackeln)), "Fackeln")});
			} else {
				holzkohle(p, plan);
			}
		}
	}

	/** Keine Kohle da: zwei Stämme im Ofen zu Holzkohle brennen, statt lange nach Kohle zu suchen. */
	private static void holzkohle(LocalPlayer p, List<Object[]> plan) {
		if (hat(p, item(Teil.STAMM)) + hat(p, item(Teil.BRETT)) / 4 >= 3 && hat(p, item(Teil.STAMM)) >= 2) {
			plan.add(new Object[] {"Holzkohle brennen", (Runnable) () -> {
				Ofen.holzkohle = 2;
				HolBot.schmelzenMitOfen(p);
			}});
		} else {
			plan.add(new Object[] {"Holz für Holzkohle", "holz 4"});
		}
	}

	/** Steht noch Bauschutt (z. B. die Säule in der Mitte) im Haus? */
	private static boolean aufraeumenNoetig(Merk m, LocalPlayer p) {
		for (int h = 1; h <= 6; h++) {
			if (!p.level().getBlockState(welt(m, 0, h, 0)).isAir()) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ Platz suchen

	/** Flacher Platz ohne Wasser, Bäume und fremde Sachen. Er schaut sich um und geht weiter, bis er einen hat. */
	private static final class Suchen implements HolBot.Schritt {
		private int ticks, wege, dx = -28, dz = -28;
		private double beste = 1e9;
		private BlockPos ort;
		private int tuer;
		private BlockPos um;

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (++ticks > 20 * 60 * 6) {
				return "!Ich habe keinen flachen Platz für das Haus gefunden.";
			}
			if (Reise.unterwegs()) {
				if (Reise.tick(mc, p) == Reise.Stand.LAEUFT) {
					return null;
				}
				Reise.stopp();
			}
			HolBot.tastenLos(mc);
			if (um == null) {
				um = p.blockPosition();
				dx = -28;
				dz = -28;
				beste = 1e9;
				ort = null;
			}
			for (int n = 0; n < 12; n++) {
				pruefen(level, um.getX() + dx, um.getZ() + dz);
				if ((dx += 2) > 28) {
					dx = -28;
					if ((dz += 2) > 28) {
						if (ort != null && beste < 60) {
							Merk m = merk(mc);
							m.mitte = new int[] {ort.getX(), ort.getY(), ort.getZ()};
							m.tuer = tuer;
							m.art = 1;
							m.zierRest = 0;
							m.feld = null;
							m.fertig = false;
							speichern();
							kastenSetzen(m);
							return "Hier baue ich: " + ort.getX() + " / " + ort.getY() + " / " + ort.getZ() + ".";
						}
						um = null;
						if (++wege > 8) {
							return "!Ich habe keinen flachen Platz für das Haus gefunden.";
						}
						float w = Gemerkt.richtung(level, p, false, null);
						Vec3 z = p.position().add(Vec3.directionFromRotation(0, Float.isNaN(w) ? (float) Mensch.zufall(0, 360) : w).scale(50));
						Reise.zuOben(p, (int) z.x, (int) z.z, 8);
						return null;
					}
				}
			}
			return null;
		}

		private void pruefen(ClientLevel level, int x, int z) {
			if (!level.hasChunk(x - 7 >> 4, z - 7 >> 4) || !level.hasChunk(x + 7 >> 4, z + 7 >> 4) || Gemerkt.schutz(x, z)) {
				return;
			}
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
			double wert = um.distSqr(new BlockPos(x, um.getY(), z)) > 0 ? Math.sqrt(um.distSqr(new BlockPos(x, y, z))) * 0.4 : 0;
			for (int i = -5; i <= 5; i++) {
				for (int k = -5; k <= 5; k++) {
					for (int h = 0; h <= 3; h++) {
						if (Dorf.gehoert(new BlockPos(x + i, y + h, z + k))) {
							return; // zu dicht an einem Dorfhaus oder Weg
						}
					}
				}
			}
			int[][] hoehe = new int[13][13];
			for (int i = -6; i <= 6; i++) {
				for (int k = -6; k <= 6; k++) {
					hoehe[i + 6][k + 6] = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + i, z + k) - 1 - y;
				}
			}
			BlockPos.MutableBlockPos b = new BlockPos.MutableBlockPos();
			for (int i = -3; i <= 3; i++) {
				for (int k = -3; k <= 3; k++) {
					int d = hoehe[i + 3 + 3][k + 3 + 3];
					if (d > 3 || d < -2) {
						return;
					}
					BlockState boden = level.getBlockState(b.set(x + i, y + d, z + k));
					if (!natur(boden) || !boden.getFluidState().isEmpty()) {
						return;
					}
					wert += d > 0 ? d * 2 : -d * 2;
					for (int h = 1; h <= 8; h++) {
						BlockState s = level.getBlockState(b.set(x + i, y + h, z + k));
						if (!s.isAir()) {
							if (!natur(s) && s.isSolid() || !s.getFluidState().isEmpty()) {
								return;
							}
							wert += s.is(BlockTags.LOGS) ? 4 : s.is(BlockTags.LEAVES) ? 1.5 : 0.1;
						}
					}
				}
			}
			if (wert >= beste) {
				return;
			}
			// Tür dahin, wo man gut hinauskommt
			for (int r = 0; r < 4; r++) {
				Direction d = Direction.from2DDataValue(r);
				double w = wert;
				for (int weit = 4; weit <= 6; weit++) {
					for (int s = -1; s <= 1; s++) {
						int hi = hoehe[6 + d.getStepX() * weit + d.getClockWise().getStepX() * s][6 + d.getStepZ() * weit + d.getClockWise().getStepZ() * s];
						w += Math.abs(hi) * 1.5;
						if (!level.getFluidState(b.set(x + d.getStepX() * weit, y, z + d.getStepZ() * weit)).isEmpty()) {
							w += 10;
						}
					}
				}
				if (w < beste) {
					beste = w;
					ort = new BlockPos(x, y, z);
					tuer = r;
				}
			}
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
		}

		@Override
		public String was() {
			return "sucht einen Platz für das Haus";
		}
	}

	private static boolean natur(BlockState s) {
		return s.is(BlockTags.DIRT) || s.is(Blocks.GRASS_BLOCK) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.LOGS)
				|| s.is(BlockTags.LEAVES) || s.is(Blocks.GRAVEL) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SNOW) || s.is(BlockTags.TERRACOTTA)
				|| s.is(Blocks.SANDSTONE) || s.is(Blocks.CLAY) || s.canBeReplaced() || !s.isSolid() && !s.hasBlockEntity();
	}

	// ------------------------------------------------------------------ Bauen

	private static boolean fest(ClientLevel level, BlockPos b) {
		return level.getBlockState(b).isFaceSturdy(level, b, Direction.UP);
	}

	/** Zur Mitte einer Zelle gehen und genau dort stehen bleiben. true = da. */
	static boolean hin(Minecraft mc, LocalPlayer p, BlockPos wohin, double genau) {
		BlockPos zelle = wohin;
		if (!wohin.equals(p.blockPosition()) && wohin.closerThan(p.blockPosition(), 12) && !HolBot.frei(p.level(), wohin)) {
			// Genau da steht etwas (Ofen, Kiste, Werkbank): dann eben direkt daneben
			zelle = java.util.stream.Stream.of(wohin.north(), wohin.south(), wohin.west(), wohin.east(), wohin.north().west(), wohin.north().east(), wohin.south().west(), wohin.south().east())
					.filter(b -> HolBot.frei(p.level(), b) && !HolBot.frei(p.level(), b.below())).findFirst().orElse(wohin);
		}
		BlockPos ziel = zelle;
		Vec3 z = Vec3.atBottomCenterOf(zelle);
		double weg = z.subtract(p.position()).horizontalDistance(), hoch = Math.abs(p.getY() - zelle.getY());
		if (weg < genau && hoch < 0.6) {
			if (Reise.unterwegs()) {
				Reise.stopp();
				HolBot.tastenLos(mc);
			}
			// Im letzten Moment bremsen
			HolBot.tastenLos(mc);
			return p.getDeltaMovement().horizontalDistance() < 0.05;
		}
		if (weg < 1.5 && hoch < 0.6 && p.onGround() && !Reise.unterwegs()) {
			HolBot.gehe(mc, p, z, false);
			mc.options.keyJump.setDown(false);
			mc.options.keySprint.setDown(false);
			if (weg < 0.6) {
				// Kurze Wege nur antippen, sonst läuft er vorbei
				mc.options.keyUp.setDown(mc.options.keyUp.isDown() && p.tickCount % 3 == 0);
			}
			return false;
		}
		if (p.onGround() && !Reise.unterwegs() && !HolBot.frei(p.level(), p.blockPosition())) {
			// Er steht auf einem Möbel (Zaubertisch, Bett, Kiste): von da findet die Wegsuche nichts, also erst herunter
			for (net.minecraft.core.Direction d : java.util.Arrays.stream(net.minecraft.core.Direction.Plane.HORIZONTAL.stream().toArray(net.minecraft.core.Direction[]::new))
					.sorted(java.util.Comparator.comparingDouble(d -> p.blockPosition().relative(d).distSqr(ziel))).toList()) {
				BlockPos n = p.blockPosition().relative(d);
				if (HolBot.frei(p.level(), n) && HolBot.frei(p.level(), n.above())) {
					HolBot.gehe(mc, p, Vec3.atBottomCenterOf(n), false);
					return false;
				}
			}
		}
		if (!Reise.unterwegs()) {
			Reise.zu(zelle, 0.5);
		}
		if (Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
			keinWeg = Reise.rest().isEmpty() && z.subtract(p.position()).horizontalDistance() > 1.5;
			Reise.stopp();
		}
		return false;
	}

	private static boolean keinWeg;

	/** Das ganze Haus: Boden ebnen, dann Schicht für Schicht aus der Mitte bauen (auf einer Säule, die er am Ende wieder abbaut). */
	private static final class Bauen implements HolBot.Schritt {
		private int ticks, ohneWeg, schrittTicks, sprung, schief;
		private String was = "baut das Haus";
		private final Map<BlockPos, Integer> fehler = new HashMap<>();
		private BlockPos letztes;
		private BlockPos stand;

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			if (m.mitte == null) {
				return "!Ich weiß nicht mehr, wo das Haus steht.";
			}
			if (++ticks > 20 * 60 * 15) {
				return "!Das Bauen dauert zu lange.";
			}
			if (!geladen(m, p)) {
				was = "geht zum Haus";
				if (!Reise.unterwegs()) {
					Reise.zu(ort(m.mitte).above(), 10);
				}
				if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG && ++ohneWeg > 5) {
					return "!Ich finde keinen Weg zum Haus.";
				}
				return null;
			}
			if (keinWeg) {
				keinWeg = false;
				if (++ohneWeg > 8) {
					return "!Ich komme nicht richtig an das Haus heran.";
				}
			}
			String r = vorbereiten(mc, p, level, m);
			if (r != null) {
				return r.equals("...") ? null : r;
			}
			return bauen(mc, p, level, m);
		}

		// ---------------- Löcher im Boden füllen, Gras, Bäume und Erde wegräumen

		private boolean amRand;

		private String vorbereiten(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m) {
			BlockPos ziel = null;
			boolean fuellen = false;
			double nah = 1e9;
			boolean saeule = aufSaeule(p, m);
			for (int x = -3; x <= 3; x++) {
				for (int z = -3; z <= 6; z++) {
					if (z > 3 && Math.abs(x) > 1) {
						continue;
					}
					for (int h = 0; h <= (z > 3 ? 3 : saeule ? 6 : 4); h++) {
						if (h > 4 && (m.art == 0 ? Math.max(Math.abs(x), Math.abs(z)) > 6 - h : Math.abs(x) > 7 - h || Math.abs(z) > 2)) {
							continue; // Höheres räumt er erst weg, wenn er oben steht (unter dem Dach)
						}
						BlockPos b = welt(m, x, h, z);
						if (fehler.getOrDefault(b, 0) > 3) {
							continue;
						}
						BlockState s = level.getBlockState(b);
						boolean f = false;
						if (h == 0) {
							if (z > 3 || fest(level, b)) {
								continue;
							}
							f = true;
							// Unter der Luft von oben her füllen geht nur, wenn ein Nachbar da ist: Griff sucht ihn selbst
						} else {
							if (s.isAir() || x == 0 && z == 0 && Werkbank.bauBlock(new ItemStack(s.getBlock()))) {
								continue; // frei, oder die eigene Säule
							}
							Teil t = (m.art == 0 ? SOLL_ALT : SOLL_NEU).get(schluessel(x, h, z));
							if (t != null && passt(s, t) || moebelHier(s, x, h, z) || z > 3 && zierSteht(m, level, x, h, z)) {
								continue;
							}
							if (z > 3 && !s.blocksMotion()) {
								continue; // Gras vor der Tür darf bleiben
							}
						}
						// Oben zuerst, damit nichts auf den Kopf fällt und die Bäume ganz verschwinden
						double d = b.distToCenterSqr(p.position()) - (f ? 0 : h * 3) + (f ? 0 : 50);
						if (d < nah) {
							nah = d;
							ziel = b;
							fuellen = f;
						}
					}
				}
			}
			if (ziel == null) {
				return null;
			}
			if (saeule && !fuellen && ziel.distToCenterSqr(p.getEyePosition()) > 16) {
				return null;
			}
			if (!ziel.equals(letztes)) {
				if (amRand) {
					amRand = false;
					mc.options.keyShift.setDown(false);
					HolBot.tastenLos(mc);
				}
				letztes = ziel;
				schrittTicks = 0;
				stand = null;
				Reise.stopp();
			}
			if (++schrittTicks > 20 * 14) {
				if (Boolean.getBoolean("holbot.debug")) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("HAUS Räumen geht nicht: {} {} von {}", ziel, level.getBlockState(ziel), p.position());
				}
				fehler.merge(ziel, 2, Integer::sum);
				letztes = null;
				Sicht.loslassen(mc);
				return "...";
			}
			was = fuellen ? "füllt Löcher im Boden" : "räumt den Bauplatz frei";
			if (fuellen && !saeule && (amRand || fehler.getOrDefault(ziel, 0) > 0) && Werkbank.hat(p, Werkbank::bauBlock)) {
				// Loch am Abhang: von innen sieht man keine Fläche zum Ansetzen, also schleichend über die Kante lehnen
				BlockPos von = null;
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos n = ziel.relative(d);
					if (fest(level, n) && HolBot.frei(level, n.above()) && HolBot.frei(level, n.above(2))
							&& (von == null || n.distSqr(ort(m.mitte)) < von.distSqr(ort(m.mitte)))) {
						von = n;
					}
				}
				if (von != null) {
					was = "füllt ein Loch am Rand";
					if (amRand) {
						Reise.ueberKante(mc, p, von.above(), ziel.above());
					} else if (hin(mc, p, von.above(), 0.3)) {
						amRand = true;
					}
					return "...";
				}
			}
			Vec3 auge = p.getEyePosition();
			boolean dran = auge.distanceTo(Vec3.atCenterOf(ziel)) < p.blockInteractionRange() - 0.4
					&& !(fuellen && p.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(ziel)));
			if (dran && !Reise.unterwegs() || dran && Sicht.sichtbar(level, p, ziel)) {
				Reise.stopp();
				if (fuellen) {
					Predicate<ItemStack> erde = s -> s.is(Items.DIRT) || s.is(Items.GRASS_BLOCK);
					int r = Griff.setzen(mc, p, ziel, Werkbank.hat(p, erde) ? erde : Werkbank::bauBlock);
					if (r == Griff.FEHLT) {
						return "!Mir fehlen Blöcke, um den Boden zu ebnen.";
					}
					if (r == Griff.GEHT_NICHT) {
						fehler.merge(ziel, 1, Integer::sum);
						letztes = null;
					}
					return "...";
				}
				HolBot.tastenLos(mc);
				BlockPos zb = ziel;
				int boden = ort(m.mitte).getY();
				int r = Sicht.durch(mc, p, zb, 20F, b -> b.getY() > boden && !level.getBlockState(b).hasBlockEntity());
				if (r != Sicht.NICHT_ZU_SEHEN) {
					return "...";
				}
			}
			Sicht.loslassen(mc);
			if (!Reise.unterwegs()) {
				Reise.zu(new BlockPos(ziel.getX(), Math.min(ziel.getY(), ort(m.mitte).getY() + 1), ziel.getZ()), dran || schrittTicks > 120 ? 1.5 : 3);
			}
			Reise.Stand s = Reise.tick(mc, p);
			if (s != Reise.Stand.LAEUFT) {
				Reise.stopp();
				if (s == Reise.Stand.KEIN_WEG) {
					fehler.merge(ziel, 1, Integer::sum);
					letztes = null;
				}
			}
			return "...";
		}

		private boolean moebelHier(BlockState s, int x, int h, int z) {
			if (s.hasBlockEntity() || s.is(BlockTags.BEDS) || fackel(s)) {
				return true;
			}
			if (TUER.x == x && TUER.z == z && h <= 2) {
				return s.getBlock() instanceof DoorBlock;
			}
			return MOEBEL.stream().anyMatch(t -> t.x == x && t.h == h && t.z == z && t.da.test(s));
		}

		// ---------------- Schicht für Schicht

		/** Bodenblock, auf dem die Säule steht: null = in der Mitte vom Haus, sonst draußen (für Dach und Schmuck). */
		private BlockPos basis;

		private BlockPos basis(Merk m) {
			return basis == null ? ort(m.mitte) : basis;
		}

		private boolean aufSaeule(LocalPlayer p, Merk m) {
			Vec3 v = Vec3.atBottomCenterOf(basis(m));
			return p.position().subtract(v).horizontalDistance() < 0.75 && p.getY() > v.y + 1.6 && p.getY() < v.y + (basis == null ? 8.4 : 12);
		}

		private String bauen(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m) {
			Platz naechster = null;
			boolean halbHoch = true;
			for (Platz b : plan(m)) {
				BlockPos w = welt(m, b.x, b.h, b.z);
				if (passt(level.getBlockState(w), b.teil) || fehler.getOrDefault(w, 0) > 5) {
					continue;
				}
				halbHoch = b.h > 2;
				naechster = b;
				break;
			}
			// Sobald die ersten zwei Reihen stehen: Tür hinein, dann kommt nichts mehr herein
			if (halbHoch && !steht(m, p, TUER) && hat(p, TUER.item) > 0 && !aufSaeule(p, m)) {
				BlockPos t = welt(m, TUER.x, TUER.h, TUER.z);
				if (fehler.getOrDefault(t, 0) < 4 && saeuleHoehe(level, m) == 0) {
					was = "setzt die Tür ein";
					if (hin(mc, p, welt(m, TUER.vonX, 1, TUER.vonZ), 0.3)) {
						int r = Griff.setzen(mc, p, t, TUER.item);
						if (r == Griff.GEHT_NICHT) {
							fehler.merge(t, 1, Integer::sum);
						}
					}
					return null;
				}
			}
			if (platzMachen != null) {
				// Ein eigener Block sitzt vor einer Lücke: kurz heraus damit, er kommt danach wieder hin
				if (level.getBlockState(platzMachen).isAir() || ++schrittTicks > 20 * 8) {
					Sicht.loslassen(mc);
					platzMachen = null;
					schrittTicks = 0;
				} else {
					HolBot.tastenLos(mc);
					BlockPos weg = platzMachen;
					Sicht.durch(mc, p, weg, 24F, b -> false);
				}
				return null;
			}
			if (naechster == null) {
				return abbauenSaeule(mc, p, level, m);
			}
			Teil teil = naechster.teil;
			if (!Werkbank.hat(p, item(teil))) {
				String a = abbauenSaeule(mc, p, level, m);
				return a == null ? null : "Mir fehlt noch Material (" + (teil == Teil.STAMM ? "Stämme" : teil == Teil.WAND ? "Bruchstein" : "Bretter") + ").";
			}
			was = naechster.h <= 4 ? "baut die Wände (Reihe " + naechster.h + " von 4)" : "baut das Dach";
			if (!hoehe(mc, p, level, m, naechster.fuss)) {
				return null;
			}
			BlockPos ziel = welt(m, naechster.x, naechster.h, naechster.z);
			BlockState da = level.getBlockState(ziel);
			if (!da.isAir() && !da.canBeReplaced()) {
				// Laub oder ein Ast ist noch im Weg
				if (++schrittTicks > 20 * 12 || Sicht.durch(mc, p, ziel, 24F, b -> level.getBlockState(b).is(BlockTags.LEAVES)) == Sicht.NICHT_ZU_SEHEN) {
					fehler.merge(ziel, 2, Integer::sum);
					schrittTicks = 0;
				}
				return null;
			}
			schrittTicks = 0;
			int r = Griff.setzen(mc, p, ziel, sorte(p, m, naechster));
			if (r == Griff.GEHT_NICHT) {
				if (Boolean.getBoolean("holbot.debug")) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("HAUS geht nicht: {} bei {} von {}", naechster, level.getBlockState(ziel), p.position());
				}
				fehler.merge(ziel, 1, Integer::sum);
				BlockHitResult h = level.clip(new net.minecraft.world.level.ClipContext(p.getEyePosition(), Vec3.atCenterOf(ziel),
						net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
				if (h.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && fehler.getOrDefault(ziel, 0) < 5) {
					for (Platz b : plan(m).subList(plan(m).indexOf(naechster) + 1, plan(m).size())) {
						if (welt(m, b.x, b.h, b.z).equals(h.getBlockPos())) {
							platzMachen = h.getBlockPos();
							schrittTicks = 0;
						}
					}
				}
			}
			return null;
		}

		private BlockPos platzMachen;

		private int saeuleHoehe(ClientLevel level, Merk m) {
			int n = 0;
			for (int h = 1; h <= (basis == null ? 6 : 10); h++) {
				BlockState s = level.getBlockState(basis(m).above(h));
				if (basis == null ? !s.isAir() : Werkbank.bauBlock(new ItemStack(s.getBlock()))) {
					n = h;
				}
			}
			return n;
		}

		/** null = noch dabei, sonst fertig. */
		private String abbauenSaeule(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m) {
			int n = saeuleHoehe(level, m);
			if (n == 0 && !aufSaeule(p, m)) {
				Sicht.loslassen(mc);
				return "Das Haus steht.";
			}
			was = "baut die Säule wieder ab";
			if (hoehe(mc, p, level, m, 1) && n > 0) {
				// Er steht darunter, und ein Rest hängt noch oben (heruntergefallen, bevor alles weg war)
				BlockPos b = basis(m).above();
				while (level.getBlockState(b).isAir()) {
					b = b.above();
				}
				Sicht.durch(mc, p, b, 20F, x -> false);
			}
			return null;
		}

		/** Oben auf der Säule so weit zum Haus hin an die Kante treten (sonst sind die obersten Treppen ein paar Zentimeter zu weit weg). */
		private Vec3 lehne;
		private int lehnTicks;

		/** Bringt ihn in die Mitte vom Haus, Füße in dieser Höhe (1 = Boden). true = steht richtig. */
		private boolean hoehe(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m, int fuss) {
			BlockPos mitte = basis(m);
			Vec3 v = Vec3.atBottomCenterOf(mitte);
			double weg = p.position().subtract(v).horizontalDistance();
			int saeule = saeuleHoehe(level, m);
			boolean oben = aufSaeule(p, m);
			if (!oben && saeule > 0 && !(weg < 0.75)) {
				// Die Säule steht noch, er aber daneben: von unten abbauen
				BlockPos b = mitte.above();
				for (int h = 1; h <= saeule; h++) {
					if (!level.getBlockState(mitte.above(h)).isAir()) {
						b = mitte.above(h);
						break;
					}
				}
				if (b.getY() > mitte.getY() + 3) {
					hin(mc, p, mitte.above(), 0.2); // der Rest hängt zu hoch: von genau darunter
					return false;
				}
				if (p.getEyePosition().distanceTo(Vec3.atCenterOf(b)) < 4 && Sicht.durch(mc, p, b, 20F, x -> false) != Sicht.NICHT_ZU_SEHEN) {
					HolBot.tastenLos(mc);
					return false;
				}
				hin(mc, p, basis == null ? welt(m, 1, 1, 1) : mitte.above().relative(Direction.getApproximateNearest(mitte.getX() - m.mitte[0], 0, mitte.getZ() - m.mitte[2])), 0.4);
				return false;
			}
			if (!oben && (weg > 0.2 || Math.abs(p.getY() - v.y - 1) > 0.6 && p.onGround())) {
				sprung = 0;
				hin(mc, p, mitte.above(), 0.2);
				return false;
			}
			int jetzt = (int) Math.round(p.getY() - v.y);
			// Weggeschubst oder schief gelandet: erst wieder genau über die Mitte, sonst wächst die Säule in der falschen Spalte
			if (p.onGround() && weg > (lehne == null ? 0.28 : jetzt == fuss ? 0.6 : 0.16)) {
				sprung = 0;
				Sicht.loslassen(mc);
				HolBot.tastenLos(mc);
				Mensch.halten(mc, p, new Vec3(v.x, p.getY(), v.z));
				mc.options.keyShift.setDown(fest(level, mitte.above(jetzt - 1))); // steht er schon auf der Säule: nicht hinunterfallen
				if (++schief > 60) {
					// Er steht auf einem Block daneben: den wegnehmen, dann kommt er wieder in die Mitte
					BlockPos daneben = BlockPos.containing(p.getX(), p.getY() - 0.5, p.getZ());
					if (!daneben.equals(mitte.above(jetzt - 1)) && daneben.getY() > mitte.getY()) {
						Sicht.durch(mc, p, daneben, 30F, x -> false);
					}
				}
				return false;
			}
			schief = 0;
			if (!p.onGround()) {
				if (sprung > 0) {
					Mensch.halten(mc, p, new Vec3(v.x, p.getY(), v.z));
					springen(mc, p, level);
				}
				return false;
			}
			if (jetzt == fuss) {
				sprung = 0;
				HolBot.tastenLos(mc);
				if (lehne != null && lehnTicks < 60 && p.position().subtract(v.add(lehne)).horizontalDistance() > 0.13) {
					lehnTicks++;
					Mensch.halten(mc, p, new Vec3(v.x + lehne.x, p.getY(), v.z + lehne.z));
					mc.options.keyShift.setDown(true);
					return false;
				}
				return true;
			}
			if (jetzt > fuss) {
				sprung = 0;
				HolBot.tastenLos(mc);
				BlockPos unter = mitte.above(jetzt - 1);
				if (!level.getBlockState(unter).isAir()) {
					Sicht.durch(mc, p, unter, 30F, x -> false);
				}
				return false;
			}
			for (int h = 2; h <= 2; h++) {
				BlockPos kopf = p.blockPosition().above(h);
				if (level.getBlockState(kopf).blocksMotion()) {
					HolBot.tastenLos(mc);
					Sicht.durch(mc, p, kopf, 24F, b -> true); // Ast oder Laub über dem Kopf
					return false;
				}
			}
			springen(mc, p, level);
			return false;
		}

		/** Hochbauen: springen und im Sprung einen Block unter sich setzen. */
		private void springen(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Sicht.loslassen(mc);
			Predicate<ItemStack> erde = s -> s.is(Items.DIRT);
			if (!HolBot.nimm(p, hat(p, erde) >= 6 ? erde : Werkbank::bauBlock)) {
				return;
			}
			sprung++;
			mc.options.keyUp.setDown(false);
			mc.options.keySprint.setDown(false);
			Mensch.drehen(p, p.getYRot(), 88F, 30F);
			mc.options.keyJump.setDown(p.onGround() && p.getXRot() > 75F);
			BlockPos unter = p.blockPosition().below();
			if (!p.onGround() && p.getY() > unter.getY() + 1.05 && level.getBlockState(unter).canBeReplaced()) {
				BlockPos boden = unter.below();
				BlockHitResult h = Sicht.fadenkreuz(p);
				BlockHitResult klick = h != null && h.getBlockPos().relative(h.getDirection()).equals(unter) ? h
						: new BlockHitResult(new Vec3(boden.getX() + 0.5, boden.getY() + 1, boden.getZ() + 0.5), Direction.UP, boden, false);
				mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, klick);
				p.swing(InteractionHand.MAIN_HAND);
			}
		}

		@Override
		public void unterbrochen() {
			if (amRand) {
				amRand = false;
				Minecraft.getInstance().options.keyShift.setDown(false);
			}
			Reise.stopp();
			sprung = 0;
		}

		@Override
		public String was() {
			return was;
		}
	}

	// ------------------------------------------------------------------ Einrichten

	private static final class Einrichten implements HolBot.Schritt {
		private int ticks, proTeil;
		private String was = "richtet das Haus ein";
		private final Set<Moebel> lassen = new HashSet<>();
		private Moebel letztes;

		Einrichten() {
			tierTicks = 0;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			if (++ticks > 20 * 60 * 3) {
				return "!Das Einrichten klappt gerade nicht.";
			}
			if (tierTicks < 20 * 30 && geladen(m, p) && p.blockPosition().closerThan(ort(m.mitte), 8) && tierRaus(mc, p, level, m)) {
				was = "holt ein Tier aus dem Haus";
				return null;
			}
			for (Moebel t : fehlendeMoebel(m, p)) {
				if (lassen.contains(t) || hat(p, t.item) == 0) {
					continue;
				}
				if (t != letztes) {
					letztes = t;
					proTeil = 0;
				}
				if (++proTeil > 20 * 25) {
					lassen.add(t);
					Reise.stopp();
					return null;
				}
				was = "stellt auf: " + t.name;
				if (hin(mc, p, welt(m, t.vonX, 1, t.vonZ), 0.35) && Griff.setzen(mc, p, welt(m, t.x, t.h, t.z), t.item) == Griff.GEHT_NICHT) {
					lassen.add(t);
				}
				return null;
			}
			HolBot.tastenLos(mc);
			return lassen.isEmpty() ? "Das Haus ist eingerichtet." : "!Etwas von der Einrichtung passt nicht: " + lassen.iterator().next().name;
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
		}

		@Override
		public String was() {
			return was;
		}
	}
}
