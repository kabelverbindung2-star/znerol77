package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * In Höhlen gegen eine Gruppe oder gegen Skelette weiter unten: nicht hinterherlaufen, sondern hinter die nächste Ecke gehen, wo ihn keiner
 * sieht. Dort mit dem Schild warten, essen und jeden einzeln erledigen, der um die Ecke kommt.
 */
final class Deckung {
	private static LinkedList<BlockPos> weg;
	private static BlockPos platz;
	private static Vec3 gefahr;
	private static int ticks, ruhe, pause, letzterTick;
	private static boolean da;

	private Deckung() {
	}

	/** Steht er gerade hinter der Ecke? Dann schlägt er nur, was ganz nah kommt, und läuft keinem hinterher. */
	static boolean wartet(LocalPlayer p) {
		return platz != null && da && Math.abs(p.tickCount - letzterTick) < 5;
	}

	static void ende(Minecraft mc) {
		if (platz != null) {
			HolBot.tastenLos(mc);
			mc.options.keyUse.setDown(false);
		}
		platz = null;
		weg = null;
		da = false;
	}

	private static List<Entity> gegner(LocalPlayer p, double weit) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(weit, 10, weit), e -> e instanceof Enemy && e.isAlive() && e.distanceTo(p) < weit && p.hasLineOfSight(e)
				&& !(e instanceof net.minecraft.world.entity.monster.EnderMan) && !(e instanceof net.minecraft.world.entity.monster.zombie.ZombifiedPiglin));
	}

	/** true = er kümmert sich gerade darum. */
	static boolean tick(Minecraft mc, LocalPlayer p) {
		if (p.tickCount < letzterTick || p.tickCount - letzterTick > 40 && platz != null) {
			ende(mc);
			pause = 0;
		}
		letzterTick = p.tickCount;
		if (pause > 0) {
			pause--;
		}
		ClientLevel level = (ClientLevel) p.level();
		if (Boolean.getBoolean("holbot.alt") || level.dimension() != Level.OVERWORLD || level.canSeeSky(p.blockPosition()) || p.isInWater()) {
			ende(mc);
			return false;
		}
		List<Entity> da2 = gegner(p, 16);
		if (platz == null) {
			if (pause > 0 || !p.onGround() || !noetig(p, da2)) {
				return false;
			}
			weg = suchen(level, p, da2);
			if (weg == null) {
				pause = 40;
				return false;
			}
			gefahr = mitte(da2);
			platz = weg.getLast();
			ticks = 0;
			ruhe = 0;
			da = false;
			Sicht.loslassen(mc);
			HolBot.melden("Das sind viele auf einmal. Ich gehe hinter die Ecke und lasse sie kommen.", false);
		}
		ticks++;
		Entity nah = null;
		for (Entity e : da2) {
			if (nah == null || e.distanceTo(p) < nah.distanceTo(p)) {
				nah = e;
			}
		}
		if (!da) {
			if (ticks > 20 * 6 || nah != null && nah.distanceTo(p) < 2.2) {
				ende(mc); // sie sind schneller: doch gleich hier kämpfen
				pause = 60;
				return false;
			}
			while (weg.size() > 1 && Vec3.atBottomCenterOf(weg.getFirst()).subtract(p.position()).horizontalDistance() < 0.6) {
				weg.removeFirst();
			}
			Vec3 ziel = Vec3.atBottomCenterOf(weg.getFirst());
			if (weg.size() == 1 && ziel.subtract(p.position()).horizontalDistance() < 0.35) {
				da = true;
				ticks = 0;
				HolBot.tastenLos(mc);
				return true;
			}
			HolBot.tastenLos(mc);
			HolBot.gehe(mc, p, ziel, true);
			return true;
		}
		if (!p.blockPosition().closerThan(platz, 2.5)) {
			ende(mc); // weggestoßen oder im Kampf weiter weg gelaufen
			pause = 100;
			return false;
		}
		ruhe = nah == null || nah.distanceTo(p) > 7 ? ruhe + 1 : 0;
		boolean fit = p.getHealth() >= 15 || !Werkbank.hat(p, HolBot::istEssen);
		if (ticks > 20 * 45 || ruhe > 20 * (fit ? 6 : 16)) {
			ende(mc);
			pause = 20 * 20; // die Zombies sind erledigt: mit den Schützen, die übrig sind, kommt er jetzt klar
			return false;
		}
		if (nah != null && nah.distanceTo(p) < 4.5) {
			mc.options.keyUse.setDown(false);
			return false; // der normale Kampf übernimmt (ohne Verfolgen)
		}
		HolBot.tastenLos(mc);
		if (p.getFoodData().needsFood() && (nah == null || nah.distanceTo(p) > 7) && (p.getHealth() < 17 || p.getFoodData().getFoodLevel() < 15) && HolBot.nimm(p, HolBot::istEssen)) {
			Sicht.essen(mc, p);
			return true;
		}
		HolBot.nimm(p, s -> s.is(ItemTags.SWORDS));
		Vec3 blick = nah != null ? nah.getEyePosition() : gefahr;
		Mensch.schauen(p, blick, 18F);
		mc.options.keyUse.setDown(p.getOffhandItem().is(Items.SHIELD));
		return true;
	}

	private static boolean noetig(LocalPlayer p, List<Entity> gegner) {
		double wert = 0;
		boolean unten = false;
		for (Entity e : gegner) {
			boolean schuetze = HolBot.schiesst(e);
			wert += schuetze ? 1.3 : e instanceof net.minecraft.world.entity.monster.Creeper ? 1.3 : 1;
			unten |= schuetze && e.distanceTo(p) > 5 && e.getY() < p.getY() - 3;
		}
		return wert >= 3 || unten || wert >= 2 && p.getHealth() <= 12;
	}

	private static Vec3 mitte(List<Entity> l) {
		Vec3 m = Vec3.ZERO;
		for (Entity e : l) {
			m = m.add(e.getEyePosition());
		}
		return m.scale(1.0 / l.size());
	}

	private static boolean leer(ClientLevel level, BlockPos b) {
		return level.getBlockState(b).getCollisionShape(level, b).isEmpty() && level.getFluidState(b).isEmpty();
	}

	private static boolean steh(ClientLevel level, BlockPos b) {
		return leer(level, b) && leer(level, b.above()) && level.getBlockState(b.below()).isFaceSturdy(level, b.below(), Direction.UP)
				&& !level.getBlockState(b.below()).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK);
	}

	private static boolean sieht(ClientLevel level, Entity e, BlockPos b) {
		for (double h : new double[] {0.4, 1.6}) {
			Vec3 z = Vec3.atBottomCenterOf(b).add(0, h, 0);
			if (level.clip(new ClipContext(e.getEyePosition(), z, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS) {
				return true;
			}
		}
		return false;
	}

	/** Der nächste Platz zu Fuß, den keiner der Gegner sieht. Lieber schmal, und nicht an ihnen vorbei. */
	private static LinkedList<BlockPos> suchen(ClientLevel level, LocalPlayer p, List<Entity> gegner) {
		BlockPos start = p.blockPosition();
		Map<BlockPos, BlockPos> von = new HashMap<>();
		Map<BlockPos, Integer> n = new HashMap<>();
		ArrayDeque<BlockPos> dran = new ArrayDeque<>();
		dran.add(start);
		n.put(start, 0);
		BlockPos beste = null;
		double best = 99;
		while (!dran.isEmpty() && n.size() < 700) {
			BlockPos b = dran.poll();
			int s = n.get(b);
			if (s > 0 && s - 3 < best && gegner.stream().noneMatch(e -> sieht(level, e, b))) {
				int offen = 0;
				for (Direction d : Direction.Plane.HORIZONTAL) {
					offen += leer(level, b.relative(d)) ? 1 : 0;
				}
				double w = s + (offen >= 3 ? 3 : offen == 2 ? 0 : 1);
				if (w < best) {
					best = w;
					beste = b;
				}
			}
			if (s >= 14) {
				continue;
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos v = b.relative(d);
				BlockPos z = steh(level, v) ? v : steh(level, v.above()) && leer(level, b.above(2)) ? v.above() : leer(level, v) && leer(level, v.above()) && steh(level, v.below()) ? v.below() : null;
				if (z == null || n.containsKey(z)) {
					continue;
				}
				boolean dran2 = false;
				for (Entity e : gegner) {
					double vorher = e.position().distanceToSqr(Vec3.atBottomCenterOf(b)), nachher = e.position().distanceToSqr(Vec3.atBottomCenterOf(z));
					dran2 |= nachher < 16 && nachher < vorher;
				}
				if (dran2) {
					continue;
				}
				n.put(z, s + 1);
				von.put(z, b);
				dran.add(z);
			}
		}
		if (beste == null) {
			return null;
		}
		LinkedList<BlockPos> w = new LinkedList<>();
		for (BlockPos b = beste; b != null && !b.equals(start); b = von.get(b)) {
			w.addFirst(b);
		}
		return w;
	}
}
