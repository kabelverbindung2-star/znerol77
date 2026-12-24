package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.CraftPlan;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.cow.AbstractCow;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Tierfarm für {@code !haus besser}: ein Zaun (7x7) mit Tor neben dem Haus, zwei Kühe oder Schafe mit Weizen
 * hineinlocken, füttern, damit es mehr werden, und die überzähligen schlachten (Fleisch, Leder, Wolle).
 */
final class Gehege {
	private Gehege() {
	}

	private static final int R = 3;
	private static final long PAUSE = 20 * 60 * 6;

	/** Kann der Bot das Tier in den Zaun locken? Kühe und Schafe mögen beide Weizen. */
	private static boolean art(Entity e) {
		return e instanceof AbstractCow || e instanceof Sheep;
	}

	private static BlockPos mitte(Haus.Merk m) {
		return Haus.ort(m.gehege);
	}

	/** Seite, auf der das Tor ist: zum Haus hin. */
	private static Direction vorn(Haus.Merk m) {
		BlockPos g = mitte(m), h = Haus.ort(m.mitte);
		int dx = h.getX() - g.getX(), dz = h.getZ() - g.getZ();
		return Math.abs(dx) > Math.abs(dz) ? dx > 0 ? Direction.EAST : Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
	}

	private static BlockPos tor(Haus.Merk m) {
		return mitte(m).relative(vorn(m), R).above();
	}

	/** Das Tor ist zwei breit: Durch ein einzelnes passt eine Kuh kaum. */
	private static BlockPos tor2(Haus.Merk m) {
		return tor(m).relative(vorn(m).getClockWise());
	}

	private static boolean offen(ClientLevel level, BlockPos t) {
		BlockState s = level.getBlockState(t);
		return s.getBlock() instanceof FenceGateBlock && s.getValue(FenceGateBlock.OPEN);
	}

	private static int torFehlt(Haus.Merk m, ClientLevel level) {
		return (level.getBlockState(tor(m)).getBlock() instanceof FenceGateBlock ? 0 : 1) + (level.getBlockState(tor2(m)).getBlock() instanceof FenceGateBlock ? 0 : 1);
	}

	/** Steht dieses Tier im eigenen Gehege? Dann ist es kein Jagdziel. */
	static boolean drin(Entity e) {
		Haus.Merk m = Haus.merk(Minecraft.getInstance());
		return m != null && m.gehege != null && e.level().dimension() == net.minecraft.world.level.Level.OVERWORLD && drin(m, e, 0.2);
	}

	private static boolean drin(Haus.Merk m, Entity e, double rand) {
		BlockPos g = mitte(m);
		return Math.abs(e.getX() - g.getX() - 0.5) < R - 0.5 + rand && Math.abs(e.getZ() - g.getZ() - 0.5) < R - 0.5 + rand && Math.abs(e.getY() - g.getY() - 1) < 1.6;
	}

	private static List<Animal> tiere(Haus.Merk m, ClientLevel level, boolean auchKleine) {
		List<Animal> l = new ArrayList<>();
		for (Entity e : level.entitiesForRendering()) {
			if (e instanceof Animal a && art(a) && a.isAlive() && (auchKleine || !a.isBaby()) && drin(m, a, 0)) {
				l.add(a);
			}
		}
		return l;
	}

	private static boolean zaun(BlockState s) {
		return s.is(BlockTags.FENCES);
	}

	private static List<BlockPos> ring(Haus.Merk m) {
		List<BlockPos> l = new ArrayList<>();
		BlockPos g = mitte(m), t = tor(m), t2 = tor2(m);
		for (int x = -R; x <= R; x++) {
			for (int z = -R; z <= R; z++) {
				BlockPos b = g.offset(x, 1, z);
				if (Math.max(Math.abs(x), Math.abs(z)) == R && !b.equals(t) && !b.equals(t2)) {
					l.add(b);
				}
			}
		}
		return l;
	}

	private static int zaunFehlt(Haus.Merk m, ClientLevel level) {
		int n = 0;
		for (BlockPos b : ring(m)) {
			n += zaun(level.getBlockState(b)) ? 0 : 1;
		}
		return n;
	}

	private static boolean torDa(Haus.Merk m, ClientLevel level) {
		return torFehlt(m, level) == 0;
	}

	static boolean fertig(Haus.Merk m, LocalPlayer p) {
		return m.gehege != null && zaunFehlt(m, (ClientLevel) p.level()) == 0 && torDa(m, (ClientLevel) p.level());
	}

	/** Wie viel Weizen er für die Tiere behalten soll. */
	static int weizenFuerTiere() {
		return Haus.an && Haus.besser ? 4 : 0;
	}

	/** Was für das Gehege noch zu tun ist. */
	static void planen(Minecraft mc, LocalPlayer p, Haus.Merk m, List<Object[]> plan) {
		ClientLevel level = (ClientLevel) p.level();
		if (m.gehege == null) {
			BlockPos b = Haus.wieseSuchen(level, m, R, 52);
			if (b == null) {
				return; // keine ebene Wiese in der Nähe
			}
			m.gehege = new int[] {b.getX(), b.getY(), b.getZ()};
			Haus.speichern();
			Haus.kastenSetzen(m);
		}
		int loecher = 0;
		for (BlockPos b : BlockPos.betweenClosed(mitte(m).offset(-R, 0, -R), mitte(m).offset(R, 0, R))) {
			loecher += level.getBlockState(b).canBeReplaced() ? 1 : 0;
		}
		int erde = Haus.hat(p, s -> s.is(Items.DIRT) || Werkbank.bauBlock(s));
		if (loecher > erde) {
			plan.add(new Object[] {"Erde für das Gehege", "erde " + (loecher - erde + 2)});
			return;
		}
		int fehlt = zaunFehlt(m, level), haben = Haus.hat(p, s -> s.is(ItemTags.WOODEN_FENCES));
		int tore = Math.max(0, torFehlt(m, level) - Haus.hat(p, s -> s.is(ItemTags.FENCE_GATES)));
		if (fehlt > 0 || !torDa(m, level)) {
			if (haben >= fehlt && tore == 0) {
				plan.add(new Object[] {"Tiergehege bauen", (Runnable) () -> HolBot.schrittStarten("Tiergehege bauen", new Bauen())});
				return;
			}
			int zaeune = (Math.max(0, fehlt - haben) + 2) / 3 * 3;
			// 3 Zäune aus 4 Brettern und 2 Stöcken, das Tor aus 2 Brettern und 4 Stöcken
			int bretter = zaeune / 3 * 5 + tore * 4 + 1;
			Item art = holz(p, bretter);
			if (art == null) {
				int n = Haus.hat(p, s -> s.is(ItemTags.LOGS));
				plan.add(new Object[] {"Holz für den Zaun", "holz " + Math.min(16, Math.max(3, (bretter + 3) / 4 + 1 - n / 2))});
				return;
			}
			List<CraftPlan.Wunsch> l = new ArrayList<>();
			String name = BuiltInRegistries.ITEM.getKey(art).getPath().replace("_planks", "");
			if (zaeune > 0) {
				Item zaun = ding(name + "_fence");
				l.add(new CraftPlan.Wunsch(zaun, Haus.hat(p, s -> s.is(zaun)) + zaeune));
			}
			if (tore > 0) {
				Item gatter = ding(name + "_fence_gate");
				l.add(new CraftPlan.Wunsch(gatter, Haus.hat(p, s -> s.is(gatter)) + tore));
			}
			plan.add(new Object[] {"Zaun und Tor", (Runnable) () -> HolBot.herstellen(l, "Zaun und Tor")});
			return;
		}
		int gross = tiere(m, level, false).size(), alle = tiere(m, level, true).size();
		int weizen = Haus.hat(p, s -> s.is(Items.WHEAT));
		if (gross > 3) {
			plan.add(new Object[] {"Tiere schlachten", (Runnable) () -> HolBot.schrittStarten("Tiere schlachten", new Pflegen(true))});
		}
		if (alle < 2 && weizen > 0) {
			plan.add(new Object[] {"Tiere holen", (Runnable) () -> HolBot.schrittStarten("Tiere holen", new Holen())});
		}
		if (gross >= 2 && gross <= 3 && weizen >= 2 && level.getGameTime() - m.gefuettert > PAUSE) {
			plan.add(new Object[] {"Tiere füttern", (Runnable) () -> HolBot.schrittStarten("Tiere füttern", new Pflegen(false))});
		}
	}

	private static Item ding(String id) {
		return BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(id));
	}

	/** Holzart, von der er genug für so viele Bretter hat (als Bretter gezählt), oder null. */
	private static Item holz(LocalPlayer p, int bretter) {
		Map<Item, Integer> n = new HashMap<>();
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			Item b = s.is(ItemTags.LOGS) ? Haus.bretter(s.getItem()) : s.is(ItemTags.PLANKS) ? s.getItem() : null;
			if (b != null) {
				n.merge(b, s.getCount() * (s.is(ItemTags.LOGS) ? 4 : 1), Integer::sum);
			}
		}
		return n.entrySet().stream().filter(e -> e.getValue() >= bretter).max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
	}

	static String offen(Haus.Merk m, LocalPlayer p) {
		if (m.gehege == null) {
			return "Tiergehege (hier ist keine ebene Wiese)";
		}
		if (!fertig(m, p)) {
			return "Tiergehege";
		}
		return tiere(m, (ClientLevel) p.level(), true).size() < 2 ? "Tiere fürs Gehege (dafür brauche ich reifen Weizen vom Feld und Kühe oder Schafe in der Nähe)" : null;
	}

	// ------------------------------------------------------------------ Bauen

	/** Boden ebnen, Zaun rundherum, zuletzt das Tor von innen, dann hinausgehen und zumachen. */
	private static final class Bauen implements HolBot.Schritt {
		private int ticks, proTeil;
		private String was = "baut das Tiergehege";
		private final Map<BlockPos, Integer> fehler = new HashMap<>();
		private BlockPos letztes;
		private final Tor tor = new Tor();

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Haus.Merk m = Haus.merk(mc);
			if (++ticks > 20 * 60 * 7) {
				return "!Das Tiergehege dauert zu lange.";
			}
			if (ticks % 40 == 0 && Haus.insBett(mc, p)) {
				Reise.stopp();
				return "Es wird dunkel, ich gehe schlafen.";
			}
			BlockPos g = mitte(m), ziel = null;
			if (!g.closerThan(p.blockPosition(), 24)) {
				Haus.naehern(mc, p, g.above(), 6);
				return null;
			}
			int art = 9;
			double nah = 1e9;
			for (int x = -R; x <= R; x++) {
				for (int z = -R; z <= R; z++) {
					BlockPos b = g.offset(x, 0, z);
					if (fehler.getOrDefault(b, 0) > 3) {
						continue;
					}
					boolean rand = Math.max(Math.abs(x), Math.abs(z)) == R;
					int a = arbeit(level, p, b, rand && !b.above().equals(tor(m)) && !b.above().equals(tor2(m)));
					double d = b.distToCenterSqr(p.position()) - (b.equals(letztes) ? 6 : 0); // bei einer Stelle bleiben, nicht hin und her
					if (a < art || a == art && d < nah) {
						art = a;
						nah = d;
						ziel = b;
					}
				}
			}
			if (ziel == null || art == 9) {
				if (zaunFehlt(m, level) > 0) {
					return "!Der Zaun klappt hier nicht richtig.";
				}
				if (!torDa(m, level)) {
					was = "setzt das Tor ein";
					// Von innen, dann steht es richtig herum
					if (++proTeil > 20 * 40) {
						return "!Das Tor klappt nicht.";
					}
					if (Haus.hin(mc, p, g.relative(vorn(m), 1).above(), 0.35)
							&& Griff.setzen(mc, p, level.getBlockState(tor2(m)).getBlock() instanceof FenceGateBlock ? tor(m) : tor2(m), s -> s.is(ItemTags.FENCE_GATES)) == Griff.FEHLT) {
						return "!Mir fehlt das Tor.";
					}
					return null;
				}
				was = "geht aus dem Gehege";
				Boolean r = tor.gehen(mc, p, level, m, false);
				return r == null ? null : r ? "Das Tiergehege ist fertig." : "!Das Tor geht nicht zu.";
			}
			if (!ziel.equals(letztes)) {
				letztes = ziel;
				proTeil = 0;
				Sicht.loslassen(mc);
				int n = fehler.getOrDefault(ziel, 0);
				if (n > 0) { // letztes Mal ging es nicht: von einer anderen Seite versuchen
					Reise.zu(ziel.relative(Direction.from2DDataValue(n + ziel.getX() + ziel.getZ() & 3), 2).above(), 1);
				}
			}
			if (proTeil % 40 == 1 && Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("GEHEGE art={} ziel={} teil={} fehler={} reise={}", art, ziel, proTeil, fehler.get(ziel), Reise.unterwegs());
			}
			if (++proTeil > 20 * 15) {
				fehler.merge(ziel, 1, Integer::sum);
				letztes = null;
				Reise.stopp();
				return null;
			}
			if (art == 1 && fehler.getOrDefault(ziel, 0) < 3) {
				// Ein Loch am Rand sieht er nur, wenn er direkt davor steht
				BlockPos steh = null;
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos s = ziel.relative(d);
					if (level.getBlockState(s).isFaceSturdy(level, s, Direction.UP) && !level.getBlockState(s.above()).blocksMotion()
							&& (steh == null || s.distSqr(g) < steh.distSqr(g))) {
						steh = s;
					}
				}
				if (steh != null && !Haus.hin(mc, p, steh.above(), 0.3)) {
					return null;
				}
			}
			boolean drauf = art >= 1 && p.getBoundingBox().inflate(0.05, art == 1 ? 0 : 0.1, 0.05).intersects(new net.minecraft.world.phys.AABB(art == 2 ? ziel.above() : ziel));
			if (p.getEyePosition().distanceTo(Vec3.atCenterOf(ziel).add(0, 0.5, 0)) > 3.6 || Reise.unterwegs() || drauf) {
				if (drauf && !Reise.unterwegs()) {
					// Einen Schritt nach innen, dann kommt er an die Stelle heran
					int sx = Integer.signum(g.getX() - ziel.getX()), sz = Integer.signum(g.getZ() - ziel.getZ());
					Reise.zu(ziel.offset(sx == 0 && sz == 0 ? 2 : 2 * sx, 1, 2 * sz), 0.8);
				}
				if (Haus.naehern(mc, p, ziel.above(), 2) < 0) {
					fehler.merge(ziel, 1, Integer::sum);
				}
				return null;
			}
			HolBot.tastenLos(mc);
			int r = Griff.LAEUFT;
			switch (art) {
				case 0 -> {
					was = "ebnet das Gehege";
					BlockPos weg = ziel.above(level.getBlockState(ziel.above(2)).blocksMotion() ? 2 : 1);
					if (Sicht.durch(mc, p, weg, 24F, b -> false) == Sicht.NICHT_ZU_SEHEN) {
						r = Griff.GEHT_NICHT;
					}
				}
				case 1 -> {
					was = "füllt Löcher auf";
					r = Griff.setzen(mc, p, ziel, s -> s.is(Items.DIRT) || s.is(Items.GRASS_BLOCK) || Werkbank.bauBlock(s));
					if (r == Griff.FEHLT) {
						return "!Mir fehlt Erde für das Gehege.";
					}
				}
				default -> {
					was = "setzt den Zaun";
					Sicht.loslassen(mc);
					r = Griff.setzen(mc, p, ziel.above(), s -> s.is(ItemTags.WOODEN_FENCES));
					if (r == Griff.FEHLT) {
						return "!Mir fehlen Zäune.";
					}
				}
			}
			if (r == Griff.GEHT_NICHT && proTeil > 25) {
				fehler.merge(ziel, 1, Integer::sum);
				letztes = null;
			}
			return null;
		}

		private int arbeit(ClientLevel level, LocalPlayer p, BlockPos b, boolean rand) {
			BlockState s = level.getBlockState(b), o = level.getBlockState(b.above());
			if (zaun(o) || o.getBlock() instanceof FenceGateBlock) {
				return 9;
			}
			if (o.blocksMotion() || level.getBlockState(b.above(2)).blocksMotion()) {
				return 0;
			}
			if (s.isAir() || s.canBeReplaced()) {
				return 1;
			}
			return rand ? !o.canBeReplaced() ? 0 : 2 : 9;
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
			tor.neu();
		}

		@Override
		public String was() {
			return was;
		}
	}

	/** Durch das Tor hinein oder hinaus und es hinter sich zumachen. */
	private static final class Tor {
		private int ticks;

		void neu() {
			ticks = 0;
		}

		/** null = läuft, true = da und zu, false = klappt nicht. */
		Boolean gehen(Minecraft mc, LocalPlayer p, ClientLevel level, Haus.Merk m, boolean rein) {
			if (++ticks > 20 * 60) {
				return false;
			}
			BlockPos t = tor(m), g = mitte(m);
			Direction v = vorn(m);
			BlockState s = level.getBlockState(t);
			if (!(s.getBlock() instanceof FenceGateBlock)) {
				return false;
			}
			boolean auf = offen(level, t), auf2 = offen(level, tor2(m));
			double tiefe = (p.getX() - g.getX() - 0.5) * v.getStepX() + (p.getZ() - g.getZ() - 0.5) * v.getStepZ();
			double seite = Math.abs((p.getX() - g.getX() - 0.5) * v.getStepZ()) + Math.abs((p.getZ() - g.getZ() - 0.5) * v.getStepX());
			boolean innen = tiefe < R - 0.4 && tiefe > -R && seite < R, imTor = Math.abs(tiefe - R) < 0.85 && seite < 0.8;
			if (innen == rein && !imTor) {
				if (!auf && !auf2) {
					Reise.stopp();
					ticks = 0;
					return true;
				}
				HolBot.tastenLos(mc);
				if (p.getEyePosition().distanceTo(Vec3.atCenterOf(t)) > 3.2) {
					Haus.hin(mc, p, g.relative(v, rein ? R - 1 : R + 2).above(), 0.5);
				} else {
					Griff.klicken(mc, p, auf ? t : tor2(m), null, null);
				}
				return null;
			}
			// Vor das Tor stellen, aufmachen, geradeaus durch
			BlockPos start = g.relative(v, rein ? R + 1 : R - 1).above(), ziel = g.relative(v, rein ? R - 2 : R + 2).above();
			if (imTor && auf || auf && seite < 0.35 && Math.abs(tiefe - (rein ? R + 1 : R - 1)) < 0.9) {
				Reise.stopp();
				HolBot.gehe(mc, p, Vec3.atBottomCenterOf(ziel), false);
				mc.options.keyJump.setDown(false);
				mc.options.keySprint.setDown(false);
				return null;
			}
			if (Haus.hin(mc, p, start, 0.3) && !auf) {
				Griff.klicken(mc, p, t, null, null);
			}
			return null;
		}
	}

	// ------------------------------------------------------------------ Tiere holen

	/** Zwei Kühe (sonst Schafe) suchen und mit Weizen in der Hand ins Gehege locken. */
	private static final class Holen extends Durchspielen.Basis {
		private Animal tier;
		private final Set<Integer> schlecht = new HashSet<>();
		private int stufe, lockt, weit;
		private final Tor tor = new Tor();

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Haus.Merk m = Haus.merk(mc);
			if (++ticks > 20 * 60 * 9) {
				return "!Die Tiere kommen nicht mit.";
			}
			if (Haus.hat(p, s -> s.is(Items.WHEAT)) == 0) {
				return "!Ich habe keinen Weizen mehr zum Anlocken.";
			}
			if (ticks % 40 == 0 && Haus.insBett(mc, p)) {
				Reise.stopp();
				return "Es wird dunkel, ich gehe schlafen.";
			}
			List<Animal> da = tiere(m, level, true);
			if (stufe == 0 && da.size() >= 2) {
				return "Im Gehege sind jetzt " + da.size() + " Tiere.";
			}
			if (stufe == 0 && (tier == null || !tier.isAlive() || tier.isRemoved() || schlecht.contains(tier.getId()) || drin(m, tier, 0))) {
				tier = naechstes(m, p, level, da);
				lockt = 0;
				if (tier == null) {
					was = "sucht Kühe oder Schafe";
					if (++weit > 20 * 60 * 3) {
						return "!Hier gibt es keine Kühe oder Schafe.";
					}
					return weiterziehen(mc, p, 60) ? null : "!Ich finde hier keine Tiere.";
				}
				Reise.stopp();
			}
			return switch (stufe) {
				case 0 -> locken(mc, p, m);
				case 1 -> hinein(mc, p, level, m);
				default -> hinaus(mc, p, level, m);
			};
		}

		/** Lieber Kühe (Leder); ist schon ein Tier drin, dann dieselbe Art, sonst gibt es keine Jungen. */
		private Animal naechstes(Haus.Merk m, LocalPlayer p, ClientLevel level, List<Animal> da) {
			Animal beste = null;
			double wert = 1e9;
			for (Entity e : level.entitiesForRendering()) {
				if (!(e instanceof Animal a) || !art(a) || !a.isAlive() || a.isBaby() || schlecht.contains(a.getId()) || drin(m, a, 0) || a.isLeashed()
						|| !da.isEmpty() && a.getType() != da.get(0).getType()) {
					continue;
				}
				double d = a.distanceTo(p) + Math.abs(a.getY() - p.getY()) * 3 + (a instanceof AbstractCow ? 0 : 30);
				if (d < wert) {
					wert = d;
					beste = a;
				}
			}
			return beste;
		}

		private String locken(Minecraft mc, LocalPlayer p, Haus.Merk m) {
			double d = tier.distanceTo(p);
			BlockPos vorTor = mitte(m).relative(vorn(m), R + 2).above();
			boolean amTor = p.position().distanceTo(Vec3.atBottomCenterOf(vorTor)) < 1.6;
			if (++lockt > 20 * 150) {
				schlecht.add(tier.getId());
				return null;
			}
			if (d > (Reise.unterwegs() ? 7.5 : 5)) {
				if (d > 9 || !weizen(p) || p.tickCount % 200 > 60) {
					// Zu weit weg: wieder näher heran
					was = "geht zum Tier";
					weizen(p);
					if (!folgt || !Reise.unterwegs()) {
						Reise.zu(tier.blockPosition(), 3);
						folgt = true;
					}
					if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
						schlecht.add(tier.getId());
						folgt = false;
					}
					return null;
				}
				HolBot.tastenLos(mc); // kurz warten, bis es nachkommt
				Mensch.schauen(p, tier.getEyePosition(), 10F);
				return null;
			}
			was = "lockt ein Tier mit Weizen";
			if (!weizen(p)) {
				return null;
			}
			if (folgt) {
				Reise.stopp();
				folgt = false;
			}
			if (amTor) {
				Reise.stopp();
				HolBot.tastenLos(mc);
				if (d < 4.5) {
					stufe = 1;
					tor.neu();
				}
				return null;
			}
			if (!Reise.unterwegs()) {
				Reise.zu(vorTor, 1);
				Reise.nurLaufen(); // über Brücken und durch Löcher kommt kein Tier mit
			}
			if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
				schlecht.add(tier.getId());
			}
			mc.options.keySprint.setDown(false);
			return null;
		}

		private boolean folgt;
		private int innen;

		/** Tor auf, bis zur hinteren Wand gehen; das Tier kommt nach. */
		private String hinein(Minecraft mc, LocalPlayer p, ClientLevel level, Haus.Merk m) {
			was = "führt das Tier hinein";
			if (!weizen(p)) {
				return null;
			}
			if (++innen > 20 * 45 || !tier.isAlive()) {
				schlecht.add(tier.getId());
				stufe = 2;
				innen = 0;
				tor.neu();
				return null;
			}
			BlockPos g = mitte(m);
			Direction v = vorn(m);
			boolean auf = offen(level, tor(m)) && offen(level, tor2(m));
			double tiefe = (p.getX() - g.getX() - 0.5) * v.getStepX() + (p.getZ() - g.getZ() - 0.5) * v.getStepZ();
			if (tiefe > R + 0.6 && !auf) {
				if (Haus.hin(mc, p, g.relative(v, R + 1).above(), 0.35)) {
					Griff.klicken(mc, p, offen(level, tor(m)) ? tor2(m) : tor(m), null, null);
				}
				return null;
			}
			if (drin(m, tier, -0.3)) {
				stufe = 2;
				innen = 0;
				tor.neu();
				return null;
			}
			// Geradeaus bis an die hintere Wand, dann warten und das Tier ansehen
			if (tiefe > -1.4) {
				HolBot.gehe(mc, p, Vec3.atBottomCenterOf(g.relative(v, -(R - 1)).above()), false);
				mc.options.keySprint.setDown(false);
				mc.options.keyJump.setDown(false);
			} else {
				HolBot.tastenLos(mc);
				Mensch.schauen(p, tier.getEyePosition(), 10F);
			}
			return null;
		}

		/** Weizen weg (sonst laufen sie mit), Tor hinter sich zu. */
		private String hinaus(Minecraft mc, LocalPlayer p, ClientLevel level, Haus.Merk m) {
			was = "macht das Gehege zu";
			if (!HolBot.nimm(p, s -> !s.is(Items.WHEAT))) {
				return null;
			}
			Boolean r = tor.gehen(mc, p, level, m, false);
			if (r != null) {
				stufe = 0;
				tier = null;
				if (!r) {
					return "!Das Tor klemmt.";
				}
			}
			return null;
		}

		private static boolean weizen(LocalPlayer p) {
			return HolBot.nimm(p, s -> s.is(Items.WHEAT));
		}

		@Override
		public void unterbrochen() {
			super.unterbrochen();
			Reise.stopp();
			folgt = false;
		}
	}

	// ------------------------------------------------------------------ Füttern und schlachten

	private static final class Pflegen implements HolBot.Schritt {
		private final boolean schlachten;
		private int ticks, stufe, satt, pause;
		private final Set<Integer> gefuettert = new HashSet<>();
		private final Tor tor = new Tor();

		Pflegen(boolean schlachten) {
			this.schlachten = schlachten;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			Haus.Merk m = Haus.merk(mc);
			if (++ticks > 20 * 60 * 3) {
				return "!Das dauert zu lange mit den Tieren.";
			}
			if (stufe == 0) {
				if (!mitte(m).closerThan(p.blockPosition(), 12)) {
					Haus.naehern(mc, p, mitte(m).relative(vorn(m), R + 2).above(), 1.5);
					return null;
				}
				Boolean r = tor.gehen(mc, p, level, m, true);
				if (r != null) {
					if (!r) {
						return "!Das Tor klemmt.";
					}
					stufe = 1;
				}
				return null;
			}
			if (stufe == 1) {
				List<Animal> l = tiere(m, level, false);
				Animal a = l.stream().filter(x -> !gefuettert.contains(x.getId())).min(java.util.Comparator.comparingDouble(x -> x.distanceToSqr(p))).orElse(null);
				if (pause > 0) {
					pause--;
					return null;
				}
				if (a == null || (schlachten ? l.size() <= 2 : satt >= 2 || Haus.hat(p, s -> s.is(Items.WHEAT)) == 0) || ticks > 20 * 120) {
					if (schlachten && !Griff.aufheben(mc, p, s -> true, 5) && ticks < 20 * 150) {
						return null;
					}
					stufe = 2;
					tor.neu();
					return null;
				}
				Vec3 z = a.getBoundingBox().getCenter();
				if (p.getEyePosition().distanceTo(z) > 2.6) {
					HolBot.gehe(mc, p, a.position(), false);
					mc.options.keySprint.setDown(false);
					mc.options.keyJump.setDown(false);
					return null;
				}
				HolBot.tastenLos(mc);
				if (schlachten) {
					BotKampf.waffe(p, a);
					if (Mensch.schauen(p, z, 20F) && p.getAttackStrengthScale(0.5F) > 0.95F) {
						mc.gameMode.attack(p, a);
						p.swing(InteractionHand.MAIN_HAND);
					}
				} else if (HolBot.nimm(p, s -> s.is(Items.WHEAT)) && Mensch.schauen(p, z, 16F)) {
					mc.gameMode.interact(p, a, new EntityHitResult(a), InteractionHand.MAIN_HAND);
					p.swing(InteractionHand.MAIN_HAND);
					gefuettert.add(a.getId());
					satt++;
					pause = Mensch.ticks(8, 14);
				}
				return null;
			}
			if (!HolBot.nimm(p, s -> !s.is(Items.WHEAT))) {
				return null;
			}
			Boolean r = tor.gehen(mc, p, level, m, false);
			if (r == null) {
				return null;
			}
			if (!schlachten) {
				m.gefuettert = level.getGameTime();
				Haus.speichern();
			}
			return !r ? "!Das Tor klemmt." : schlachten ? "Fertig geschlachtet, zwei Tiere bleiben." : "Die Tiere sind gefüttert.";
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
			tor.neu();
		}

		@Override
		public String was() {
			return schlachten ? "schlachtet" : "füttert die Tiere";
		}
	}
}
