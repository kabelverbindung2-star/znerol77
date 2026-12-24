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
import net.minecraft.world.level.block.state.BlockState;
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

	// ------------------------------------------------------------------ Merken (je Welt)

	static final class Merk {
		/** Mitte vom Boden (der Block, auf dem man steht). */
		int[] mitte;
		/** Wohin die Tür zeigt (0–3 wie {@link Direction#from2DDataValue}). */
		int tuer;
		int[] feld;
		boolean fertig;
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

	private static void speichern() {
		try {
			Files.writeString(datei(), new Gson().toJson(alle));
		} catch (IOException e) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Haus: konnte nicht speichern", e);
		}
	}

	static void vergessen(Minecraft mc) {
		Merk m = merk(mc);
		m.mitte = null;
		m.feld = null;
		m.fertig = false;
		kasten = null;
		feldKasten = null;
		speichern();
	}

	private static BlockPos ort(int[] a) {
		return a == null ? null : new BlockPos(a[0], a[1], a[2]);
	}

	// ------------------------------------------------------------------ Schutz: das eigene Haus nicht abbauen

	private record Kasten(BlockPos a, BlockPos b) {
		boolean drin(BlockPos p) {
			return p.getX() >= a.getX() && p.getX() <= b.getX() && p.getY() >= a.getY() && p.getY() <= b.getY() && p.getZ() >= a.getZ() && p.getZ() <= b.getZ();
		}
	}

	/** Liest auch der Wegfinder in seinem eigenen Thread. */
	private static volatile Kasten kasten, feldKasten;
	private static Object kastenWelt;

	/** Gehört der Block zum eigenen Haus oder Feld? Dann lässt der Bot ihn bei allem anderen in Ruhe. */
	static boolean gehoert(BlockPos b) {
		Kasten k = kasten, f = feldKasten;
		return k != null && k.drin(b) || f != null && f.drin(b);
	}

	static void kastenPruefen(Minecraft mc) {
		if (mc.level == null) {
			kasten = null;
			feldKasten = null;
			kastenWelt = null;
			return;
		}
		if (kastenWelt == mc.level) {
			return;
		}
		kastenWelt = mc.level;
		kasten = null;
		feldKasten = null;
		if (mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
			kastenSetzen(merk(mc));
		}
	}

	private static void kastenSetzen(Merk m) {
		BlockPos h = ort(m.mitte), f = ort(m.feld);
		kasten = h == null ? null : new Kasten(h.offset(-4, 0, -4), h.offset(4, 8, 4));
		feldKasten = f == null ? null : new Kasten(f.offset(-3, -1, -3), f.offset(3, 1, 3));
	}

	// ------------------------------------------------------------------ Bauplan

	private enum Teil {
		STAMM, WAND, BRETT, GLAS, LUFT
	}

	/** Ein Block im Plan: seitlich (rechts), hoch (1 = über dem Boden), vor (zur Tür), Fußhöhe beim Setzen. */
	private record Platz(int x, int h, int z, Teil teil, int fuss) {
	}

	private static final List<Platz> PLAN = new ArrayList<>();
	/** Die letzte Dachluke setzt er beim Heruntergehen. */
	private static final Map<Long, Teil> SOLL = new HashMap<>();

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
						PLAN.add(new Platz(x, h, z, t, fuss));
					}
					SOLL.put(schluessel(x, h, z), t);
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
		PLAN.add(new Platz(0, 7, 0, Teil.BRETT, 5));
		SOLL.put(schluessel(0, 7, 0), Teil.BRETT);
	}

	private static Direction tuer(Merk m) {
		return Direction.from2DDataValue(m.tuer);
	}

	/** Vom Bauplan in die Welt. */
	private static BlockPos welt(Merk m, int x, int h, int z) {
		Direction vor = tuer(m), rechts = vor.getCounterClockWise();
		return ort(m.mitte).relative(rechts, x).relative(vor, z).above(h);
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
			case WAND -> stein(s) || s.is(BlockTags.IMPERMEABLE);
			case BRETT -> s.is(BlockTags.PLANKS);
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

	private static int hat(LocalPlayer p, Predicate<ItemStack> was) {
		return Griff.zaehlen(p, was);
	}

	private static boolean geladen(Merk m, LocalPlayer p) {
		BlockPos o = ort(m.mitte);
		return o != null && p.blockPosition().closerThan(o, 100) && p.level().hasChunkAt(o);
	}

	/** So viel fehlt laut Plan noch: Stämme, Stein, Bretter. */
	private static int[] fehlt = {16, 78, 73};

	private static void fehltRechnen(Merk m, LocalPlayer p) {
		if (m.mitte == null) {
			fehlt = new int[] {0, 0, 0};
			for (Platz b : PLAN) {
				fehlt[b.teil.ordinal()]++;
			}
		} else if (geladen(m, p)) {
			int[] f = {0, 0, 0};
			for (Platz b : PLAN) {
				if (!passt(p.level().getBlockState(welt(m, b.x, b.h, b.z)), b.teil)) {
					f[b.teil.ordinal()]++;
				}
			}
			fehlt = f;
		}
	}

	/** Stamm → Bretter derselben Holzart. */
	private static Item bretter(Item stamm) {
		String id = BuiltInRegistries.ITEM.getKey(stamm).getPath().replace("stripped_", "").replaceAll("_(log|wood|stem|hyphae)$", "_planks");
		Item b = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(id));
		return b == Items.AIR ? null : b;
	}

	/** false = erst die Grundausrüstung (macht der normale Plan). */
	static boolean planen(Minecraft mc, LocalPlayer p, List<Object[]> plan) {
		if (p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
			return false;
		}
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
		if (m.mitte != null && !geladen(m, p)) {
			BlockPos o = ort(m.mitte);
			fehltRechnen(m, p);
			if (materialDa(p)) {
				plan.add(new Object[] {"Zurück zum Haus", (Runnable) () -> HolBot.geheZu(o.above(), 12, "zum Haus")});
			}
		}
		fehltRechnen(m, p);
		boolean offen = m.mitte == null || fehlt[0] + fehlt[1] + fehlt[2] > 0;
		if (offen) {
			material(mc, p, plan);
			if (m.mitte == null) {
				plan.add(new Object[] {"Platz für das Haus suchen", (Runnable) () -> HolBot.schrittStarten("Platz für das Haus", new Suchen())});
			}
			if (plan.isEmpty() || m.mitte != null) {
				plan.add(new Object[] {"Haus bauen", (Runnable) () -> HolBot.schrittStarten("Haus bauen", new Bauen())});
			}
			return true;
		}
		if (!geladen(m, p)) {
			return true;
		}
		einrichtung(mc, p, m, plan);
		if (plan.isEmpty() && aufraeumenNoetig(m, p)) {
			plan.add(new Object[] {"Haus fertig machen", (Runnable) () -> HolBot.schrittStarten("Haus fertig machen", new Bauen())});
		}
		if (plan.isEmpty()) {
			m.fertig = true;
			speichern();
			plan.add(new Object[] {"Fertig", (Runnable) () -> HolBot.schrittStarten("Fertig", new Fertig("GESCHAFFT! Das Haus steht."))});
		}
		return true;
	}

	/** Meldet das Ende (beendet den Modus). */
	private record Fertig(String text) implements HolBot.Schritt {
		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			return text;
		}

		@Override
		public String was() {
			return "fertig";
		}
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
			// Übrige Stämme zu Brettern, je Holzart
			Map<Item, Integer> arten = new LinkedHashMap<>();
			for (int i = 0; i < 36; i++) {
				ItemStack s = p.getInventory().getItem(i);
				if (s.is(ItemTags.LOGS)) {
					arten.merge(s.getItem(), s.getCount(), Integer::sum);
				}
			}
			int uebrig = stamm - fehlt[0], noetig = (fehlt[2] - brett + 3) / 4;
			List<CraftPlan.Wunsch> l = new ArrayList<>();
			for (var e : arten.entrySet()) {
				Item b = bretter(e.getKey());
				int n = Math.min(Math.min(e.getValue(), uebrig), noetig);
				if (b != null && n > 0) {
					l.add(new CraftPlan.Wunsch(b, hat(p, s -> s.is(b)) + n * 4));
					uebrig -= n;
					noetig -= n;
				}
			}
			if (!l.isEmpty()) {
				plan.add(new Object[] {"Bretter für das Dach", (Runnable) () -> HolBot.herstellen(l, "Bretter")});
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
			w.add(new CraftPlan.Wunsch(Items.OAK_DOOR, 1));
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
		if (hat(p, s -> s.is(Items.TORCH)) < fackeln) {
			if (hat(p, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL)) > 0) {
				plan.add(new Object[] {"Fackeln", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.TORCH, fackeln)), "Fackeln")});
			} else {
				plan.add(new Object[] {"Kohle für Fackeln", "kohle 2"});
			}
		}
		if (l.stream().anyMatch(t -> hat(p, t.item) > 0)) {
			plan.add(new Object[] {"Haus einrichten", (Runnable) () -> HolBot.schrittStarten("Haus einrichten", new Einrichten())});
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
						Reise.zuXZ((int) z.x, (int) z.z, 8);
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
					for (int h = 1; h <= 7; h++) {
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
	private static boolean hin(Minecraft mc, LocalPlayer p, BlockPos zelle, double genau) {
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
		private int ticks, ohneWeg, schrittTicks, sprung;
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
					for (int h = 0; h <= (z > 3 ? 3 : 7); h++) {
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
							Teil t = SOLL.get(schluessel(x, h, z));
							if (t != null && passt(s, t) || moebelHier(s, x, h, z)) {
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
				letztes = ziel;
				schrittTicks = 0;
				stand = null;
				Reise.stopp();
			}
			if (++schrittTicks > 20 * 25) {
				fehler.merge(ziel, 2, Integer::sum);
				letztes = null;
				Sicht.loslassen(mc);
				return "...";
			}
			was = fuellen ? "füllt Löcher im Boden" : "räumt den Bauplatz frei";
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
				int r = Sicht.durch(mc, p, zb, 20F, b -> !level.getBlockState(b).hasBlockEntity());
				if (r != Sicht.NICHT_ZU_SEHEN) {
					return "...";
				}
			}
			Sicht.loslassen(mc);
			if (!Reise.unterwegs()) {
				Reise.zu(new BlockPos(ziel.getX(), Math.min(ziel.getY(), ort(m.mitte).getY() + 1), ziel.getZ()), schrittTicks > 200 ? 1.5 : 3);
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

		private boolean aufSaeule(LocalPlayer p, Merk m) {
			Vec3 v = Vec3.atBottomCenterOf(ort(m.mitte));
			return p.position().subtract(v).horizontalDistance() < 0.75 && p.getY() > v.y + 1.6 && p.getY() < v.y + 8;
		}

		private String bauen(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m) {
			Platz naechster = null;
			boolean halbHoch = true;
			for (Platz b : PLAN) {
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
			int r = Griff.setzen(mc, p, ziel, item(teil));
			if (r == Griff.GEHT_NICHT) {
				if (Boolean.getBoolean("holbot.debug")) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("HAUS geht nicht: {} bei {} von {}", naechster, level.getBlockState(ziel), p.position());
				}
				fehler.merge(ziel, 1, Integer::sum);
			}
			return null;
		}

		private int saeuleHoehe(ClientLevel level, Merk m) {
			int n = 0;
			for (int h = 1; h <= 6; h++) {
				if (!level.getBlockState(welt(m, 0, h, 0)).isAir()) {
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
			hoehe(mc, p, level, m, 1);
			return null;
		}

		/** Bringt ihn in die Mitte vom Haus, Füße in dieser Höhe (1 = Boden). true = steht richtig. */
		private boolean hoehe(Minecraft mc, LocalPlayer p, ClientLevel level, Merk m, int fuss) {
			BlockPos mitte = ort(m.mitte);
			Vec3 v = Vec3.atBottomCenterOf(mitte);
			double weg = p.position().subtract(v).horizontalDistance();
			int saeule = saeuleHoehe(level, m);
			boolean oben = aufSaeule(p, m);
			if (!oben && saeule > 0 && !(weg < 0.75)) {
				// Die Säule steht noch, er aber daneben: von unten abbauen
				BlockPos b = welt(m, 0, 1, 0);
				for (int h = 1; h <= saeule; h++) {
					if (!level.getBlockState(welt(m, 0, h, 0)).isAir()) {
						b = welt(m, 0, h, 0);
						if (h <= 3) {
							break;
						}
					}
				}
				if (p.getEyePosition().distanceTo(Vec3.atCenterOf(b)) < 4 && Sicht.durch(mc, p, b, 20F, x -> false) != Sicht.NICHT_ZU_SEHEN) {
					HolBot.tastenLos(mc);
					return false;
				}
				hin(mc, p, welt(m, 1, 1, 1), 0.4);
				return false;
			}
			if (!oben && (weg > 0.2 || Math.abs(p.getY() - v.y - 1) > 0.6 && p.onGround())) {
				sprung = 0;
				hin(mc, p, mitte.above(), 0.2);
				return false;
			}
			int jetzt = (int) Math.round(p.getY() - v.y);
			if (!p.onGround()) {
				if (sprung > 0) {
					springen(mc, p, level);
				}
				return false;
			}
			if (jetzt == fuss) {
				sprung = 0;
				HolBot.tastenLos(mc);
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

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Merk m = merk(mc);
			if (++ticks > 20 * 60 * 3) {
				return "!Das Einrichten klappt gerade nicht.";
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
