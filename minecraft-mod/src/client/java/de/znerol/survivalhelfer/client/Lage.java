package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

/**
 * Wo steht der Bot gerade (seit 1.61.0)? Sitzt er in einem Loch fest, aus dem er zu Fuß nicht herauskommt? Kann er da vorn
 * hinaufspringen? Und wo in der Nähe muss er nur ein paar Blöcke setzen, um ringsum zu zu sein?
 */
final class Lage {
	private Lage() {
	}

	/** So weit muss er laufen können, damit er nicht als gefangen zählt. */
	private static final int FREI_AB = 6;

	private static BlockPos altOrt;
	private static int altZeit = -100;
	private static boolean altGefangen;

	private static boolean offen(ClientLevel level, BlockPos b) {
		return HolBot.frei(level, b) || level.getFluidState(b).is(FluidTags.WATER) && level.getBlockState(b).getCollisionShape(level, b).isEmpty();
	}

	private static boolean fest(ClientLevel level, BlockPos b) {
		return !level.getBlockState(b).getCollisionShape(level, b).isEmpty();
	}

	/** Alle Stellen, zu denen er zu Fuß kommt (eine Stufe hoch, höchstens drei hinunter), mit dem Vorgänger. */
	private static Map<BlockPos, BlockPos> wege(ClientLevel level, BlockPos von, int weit, int hoechstens) {
		Map<BlockPos, BlockPos> da = new HashMap<>();
		ArrayDeque<BlockPos> offen = new ArrayDeque<>();
		da.put(von, null);
		offen.add(von);
		while (!offen.isEmpty() && da.size() < hoechstens) {
			BlockPos b = offen.poll();
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = b.relative(d);
				if (Math.max(Math.abs(n.getX() - von.getX()), Math.abs(n.getZ() - von.getZ())) > weit) {
					continue;
				}
				BlockPos z = null;
				if (fest(level, n)) {
					if (offen(level, b.above(2)) && offen(level, n.above()) && offen(level, n.above(2)) && hoch(level, n) <= 1.01) {
						z = n.above();
					}
				} else if (offen(level, n) && offen(level, n.above())) {
					for (int t = 0; t <= 3; t++) {
						BlockPos u = n.below(t);
						if (level.getFluidState(u).is(FluidTags.WATER) || fest(level, u.below())) {
							z = u;
							break;
						}
						if (!offen(level, u.below())) {
							break;
						}
					}
				}
				if (z != null && !da.containsKey(z)) {
					da.put(z, b);
					offen.add(z);
				}
			}
		}
		return da;
	}

	/** Wie hoch ist der Block (Zaun und Mauer sind höher als ein Block, da kommt man nicht hinauf)? */
	private static double hoch(ClientLevel level, BlockPos b) {
		return level.getBlockState(b).getCollisionShape(level, b).max(Direction.Axis.Y);
	}

	static boolean stufe(ClientLevel level, BlockPos b) {
		return hoch(level, b) <= 1.01;
	}

	/** Sitzt er in einem Loch oder ist er eingebaut, sodass Weglaufen gar nicht geht? */
	static boolean gefangen(LocalPlayer p) {
		BlockPos hier = p.blockPosition();
		if (hier.equals(altOrt) && p.tickCount - altZeit >= 0 && p.tickCount - altZeit < 5) {
			return altGefangen;
		}
		altOrt = hier;
		altZeit = p.tickCount;
		altGefangen = false;
		if (p.isPassenger() || p.onClimbable() || !p.onGround() && !p.isInWater() && p.fallDistance > 1.5) {
			return false;
		}
		ClientLevel level = (ClientLevel) p.level();
		BlockPos von = hier;
		for (int i = 0; i < 2 && !p.isInWater() && !fest(level, von.below()); i++) {
			von = von.below(); // mitten im Sprung: vom Boden aus rechnen
		}
		if (!fest(level, von.below()) && !p.isInWater()) {
			return false; // steht auf der Kante eines Blocks
		}
		int n = 0;
		for (BlockPos b : wege(level, von, FREI_AB, 60).keySet()) {
			n++;
			if (Math.max(Math.abs(b.getX() - von.getX()), Math.abs(b.getZ() - von.getZ())) >= FREI_AB) {
				return false;
			}
		}
		altGefangen = n < 40;
		return altGefangen;
	}

	/** Ist es um ihn herum so eng, dass es nichts zu sehen gibt? Dann schaut ein Mensch sich nicht um. */
	static boolean eng(LocalPlayer p) {
		ClientLevel level = (ClientLevel) p.level();
		if (level.canSeeSky(p.blockPosition()) && !gefangen(p)) {
			return false;
		}
		Vec3 auge = p.getEyePosition();
		int nah = 0;
		for (int i = 0; i < 8; i++) {
			Vec3 r = Vec3.directionFromRotation(0, i * 45F);
			var h = level.clip(new net.minecraft.world.level.ClipContext(auge, auge.add(r.scale(6)), net.minecraft.world.level.ClipContext.Block.COLLIDER,
					net.minecraft.world.level.ClipContext.Fluid.NONE, p));
			nah += h.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && h.getLocation().distanceTo(auge) < 2.6 ? 1 : 0;
		}
		return nah >= 6;
	}

	/** Ist da vorn ein Block, auf den man springen kann? Vor einer Wand hüpft ein Mensch nicht. */
	static boolean stufeVor(LocalPlayer p, Vec3 richtung) {
		if (richtung.horizontalDistanceSqr() < 1.0E-6) {
			return false;
		}
		ClientLevel level = (ClientLevel) p.level();
		Vec3 r = new Vec3(richtung.x, 0, richtung.z).normalize();
		int y = Mth.floor(p.getY() + 0.01);
		BlockPos hier = BlockPos.containing(p.getX(), y, p.getZ());
		if (!offen(level, hier.above(2))) {
			return false;
		}
		Vec3 quer = new Vec3(-r.z, 0, r.x);
		for (double seite : new double[] {0, 0.28, -0.28}) {
			for (double vor : new double[] {0.45, 0.8}) {
				BlockPos b = BlockPos.containing(p.getX() + r.x * vor + quer.x * seite, y, p.getZ() + r.z * vor + quer.z * seite);
				if (b.equals(hier) || !fest(level, b)) {
					continue;
				}
				if (hoch(level, b) <= 1.01 && offen(level, b.above()) && offen(level, b.above(2))) {
					return true;
				}
			}
		}
		return false;
	}

	/** Welche Blöcke fehlen, damit diese Stelle ringsum und oben zu ist? Zuerst unten, dann in Kopfhöhe, dann der Deckel. */
	static List<BlockPos> luecken(ClientLevel level, BlockPos b) {
		List<BlockPos> l = new ArrayList<>();
		for (int dy = 0; dy <= 1; dy++) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = b.above(dy).relative(d);
				if (!zu(level, n)) {
					l.add(n);
				}
			}
		}
		if (!zu(level, b.above(2))) {
			l.add(b.above(2));
		}
		return l;
	}

	static boolean zu(ClientLevel level, BlockPos b) {
		return level.getBlockState(b).blocksMotion() && hoch(level, b) > 0.9;
	}

	private static boolean geht(ClientLevel level, BlockPos platz, List<BlockPos> fehlt) {
		for (BlockPos b : fehlt) {
			if (!level.getBlockState(b).canBeReplaced() || !level.getFluidState(b).isEmpty()) {
				return false; // Tür, Pflanze, Wasser
			}
			if (b.getY() == platz.getY() && !fest(level, b.below())) {
				return false; // daneben geht es hinunter: nichts zum Anklicken
			}
			if (b.getY() == platz.getY() + 2) {
				boolean halt = false;
				for (Direction d : Direction.Plane.HORIZONTAL) {
					halt |= fest(level, b.relative(d));
				}
				if (!halt) {
					return false; // der Deckel braucht oben eine Wand
				}
			}
		}
		return true;
	}

	/** Weg zu einer Stelle in der Nähe, die er mit wenigen Blöcken schneller zumachen kann, als die Monster da sind; sonst null. */
	static List<BlockPos> unterschlupf(LocalPlayer p, int bloecke) {
		ClientLevel level = (ClientLevel) p.level();
		if (!p.onGround() || p.isInWater()) {
			return null;
		}
		List<Entity> feinde = level.getEntities(p, p.getBoundingBox().inflate(20, 8, 20), e -> e instanceof Enemy && e.isAlive());
		Map<BlockPos, BlockPos> wege = wege(level, p.blockPosition(), 9, 220);
		List<BlockPos> bester = null;
		double beste = 1e9;
		for (BlockPos b : wege.keySet()) {
			if (level.getFluidState(b).is(FluidTags.WATER) || !fest(level, b.below())) {
				continue;
			}
			List<BlockPos> fehlt = luecken(level, b);
			if (fehlt.size() > Math.min(6, bloecke) || !geht(level, b, fehlt)) {
				continue;
			}
			List<BlockPos> weg = new ArrayList<>();
			for (BlockPos x = b; x != null; x = wege.get(x)) {
				weg.addFirst(x);
			}
			double dauer = weg.size() * 4.5 + fehlt.size() * 9;
			boolean zuSpaet = false;
			for (Entity e : feinde) {
				double da = (Math.sqrt(e.distanceToSqr(Vec3.atBottomCenterOf(b))) - 1.6) / 0.2;
				zuSpaet |= da < dauer + 4;
				for (BlockPos x : weg) {
					zuSpaet |= e.distanceToSqr(Vec3.atBottomCenterOf(x)) < 2.2 && x != weg.getFirst(); // nicht mitten durch sie hindurch
				}
			}
			if (!zuSpaet && dauer < beste) {
				beste = dauer;
				bester = weg;
			}
		}
		return bester;
	}

	/** Weg (höchstens {@code weit} Schritte) zur nächsten Stelle, an der ihn kein Schütze mehr sieht, nicht an einem Monster vorbei; sonst null. */
	static List<BlockPos> versteck(LocalPlayer p, int weit) {
		ClientLevel level = (ClientLevel) p.level();
		if (!p.onGround() || p.isInWater()) {
			return null;
		}
		List<Entity> feinde = level.getEntities(p, p.getBoundingBox().inflate(18, 9, 18), e -> e instanceof Enemy && e.isAlive() && p.hasLineOfSight(e)
				&& !(e instanceof net.minecraft.world.entity.monster.EnderMan) && !(e instanceof net.minecraft.world.entity.monster.zombie.ZombifiedPiglin));
		BlockPos start = p.blockPosition();
		Map<BlockPos, BlockPos> wege = wege(level, start, 9, 260);
		List<BlockPos> bester = null;
		double beste = 1e9;
		for (BlockPos b : wege.keySet()) {
			if (b.equals(start) || level.getFluidState(b).is(FluidTags.WATER) || !fest(level, b.below())) {
				continue;
			}
			List<BlockPos> weg = new ArrayList<>();
			for (BlockPos x = b; x != null; x = wege.get(x)) {
				weg.addFirst(x);
			}
			double note = weg.size();
			if (weg.size() - 1 > weit || note >= beste) {
				continue;
			}
			boolean schlecht = false;
			for (Entity e : feinde) {
				double eng = e instanceof net.minecraft.world.entity.monster.Creeper ? 9 : 3.5;
				for (int i = 1; i < weg.size() && !schlecht; i++) {
					schlecht = e.distanceToSqr(Vec3.atBottomCenterOf(weg.get(i))) < eng;
				}
				if (schlecht || HolBot.schiesst(e) && gesehen(level, e, b)) {
					schlecht = true;
					break;
				}
				note += e.distanceToSqr(Vec3.atBottomCenterOf(b)) < e.distanceToSqr(p) ? 2 : 0; // lieber von ihnen weg
			}
			if (!schlecht && note < beste) {
				beste = note;
				bester = weg;
			}
		}
		return bester;
	}

	private static boolean gesehen(ClientLevel level, Entity e, BlockPos b) {
		for (double h : new double[] {1.6, 0.5}) {
			if (level.clip(new net.minecraft.world.level.ClipContext(e.getEyePosition(), Vec3.atBottomCenterOf(b).add(0, h, 0), net.minecraft.world.level.ClipContext.Block.COLLIDER,
					net.minecraft.world.level.ClipContext.Fluid.NONE, e)).getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
				return true;
			}
		}
		return false;
	}

	/** Wie viele Blöcke muss er hier noch nach unten, bis er mit einem Deckel ganz zu ist? -1 = geht nicht. */
	static int tiefe(LocalPlayer p) {
		ClientLevel level = (ClientLevel) p.level();
		BlockPos f = p.blockPosition();
		for (int n = 0; n <= 3; n++) {
			boolean ok = true;
			for (int dy = 0; dy <= 1 && ok; dy++) {
				for (Direction d : Direction.Plane.HORIZONTAL) {
					ok &= zu(level, f.below(n).above(dy).relative(d));
				}
			}
			boolean halt = false;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				halt |= zu(level, f.below(n).above(2).relative(d));
			}
			if (ok && (halt || zu(level, f.below(n).above(2)))) {
				return n;
			}
		}
		return -1;
	}

	/**
	 * Er hängt an einer Ranke oder Leiter, und der Weg geht nach unten. Wer dabei gegen etwas drückt (Laub vor dem Kopf), klettert hoch statt
	 * runter und hängt für immer fest. Also erst loslassen, bis er unten ist, dann weitergehen.
	 */
	static void rankeRunter(net.minecraft.client.Minecraft mc, LocalPlayer p, double y) {
		if (!p.onClimbable() || p.onGround() || p.isInWater() || p.getY() <= y + 0.9) {
			return;
		}
		for (var t : new net.minecraft.client.KeyMapping[] {mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight, mc.options.keyJump, mc.options.keyShift}) {
			t.setDown(false);
		}
	}
}
