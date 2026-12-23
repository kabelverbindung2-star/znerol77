package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Deckung am Lohen-Spawner (seit 1.51.0): ein kleines Häuschen aus Bruchstein. Darin isst und erholt er sich. Sehen
 * die Lohen ihn ein paar Sekunden nicht, vergessen sie ihn: dann macht er die Tür auf, stürmt hinaus, schlägt zu,
 * holt die Ruten und geht wieder hinein, bevor es zu viele Feuerbälle werden.
 */
final class Stellung {
	private Stellung() {
	}

	private static BlockPos ort;
	private static Direction vorn;
	private static boolean draussen;
	private static int ruhig;
	private static int schildFrei;
	private static int klick;
	private static int zeit;
	private static int zuSeit;
	private static int voll;
	private static int draussenSeit;
	private static boolean tuerAuf;
	private static int mitten;
	private static int amBlock;
	private static BlockPos letzterBlock;
	private static final Map<BlockPos, Integer> GEHT_NICHT = new HashMap<>();

	static void vergessen() {
		ort = null;
	}

	/** Der Platz für die Deckung (oder null, wenn dort keiner passt). */
	static BlockPos platz(ClientLevel level, BlockPos spawner) {
		if (ort != null && ort.closerThan(spawner, 4)) {
			return ort;
		}
		BlockPos beste = null;
		int note = Integer.MAX_VALUE;
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				for (int dy = -1; dy <= 0; dy++) {
					BlockPos f = spawner.offset(dx, dy, dz);
					if (dx == 0 && dz == 0 || !leer(level, f) || !leer(level, f.above())
							|| !level.getBlockState(f.below()).isFaceSturdy(level, f.below(), Direction.UP)) {
						continue;
					}
					int n = (Math.abs(dx) + Math.abs(dz) - 2) * (Math.abs(dx) + Math.abs(dz) - 2) * 3; // zwei Blöcke daneben ist am besten
					n += Math.abs(dx) == 2 && Math.abs(dz) == 2 ? 6 : 0;
					for (Direction d : Direction.Plane.HORIZONTAL) {
						n += leer(level, f.relative(d)) ? 1 : 0;
						n += leer(level, f.relative(d).above()) ? 0 : 3; // hier wäre kein Fenster möglich
					}
					if (n < note) {
						note = n;
						beste = f;
					}
				}
			}
		}
		if (beste != null) {
			ort = beste.immutable();
			int x = spawner.getX() - ort.getX();
			int z = spawner.getZ() - ort.getZ();
			vorn = Math.abs(x) >= Math.abs(z) ? x > 0 ? Direction.EAST : Direction.WEST : z > 0 ? Direction.SOUTH : Direction.NORTH;
			draussen = false;
			ruhig = 0;
			tuerAuf = false;
			GEHT_NICHT.clear();
		}
		return ort;
	}

	private static boolean leer(ClientLevel level, BlockPos b) {
		BlockState s = level.getBlockState(b);
		return s.getCollisionShape(level, b).isEmpty() && s.getFluidState().isEmpty();
	}

	static boolean steht(LocalPlayer p) {
		return ort != null && p.blockPosition().equals(ort);
	}

	/** Der letzte halbe Schritt: genau in die Mitte des Platzes. */
	static boolean fastDa(Minecraft mc, LocalPlayer p) {
		Vec3 m = Vec3.atBottomCenterOf(ort);
		if (m.subtract(p.position()).horizontalDistance() > 1.1 || Math.abs(m.y - p.getY()) > 0.6) {
			return false;
		}
		Reise.stopp();
		HolBot.gehe(mc, p, m, false);
		mc.options.keySprint.setDown(false);
		return true;
	}

	/** Mehrere Schützen und die Deckung ist nah: erst dorthin statt draußen zu kämpfen. */
	static boolean hin(LocalPlayer p) {
		if (ort == null || steht(p) || !ort.closerThan(p.blockPosition(), 22)) {
			return false;
		}
		int n = schuetzen(p).size();
		// Lange nichts getroffen: Sie sind so nicht zu erreichen. Hineingehen, essen, dann neu ansetzen
		boolean patt = BotKampf.ohneSchlag(p) > 20 * 7 && zeitSeit(p) > 20 * 7;
		if (draussen && n > 0 && (schwach(p, n) || patt)) {
			draussen = false; // genug, zurück ins Häuschen
		}
		return !draussen && n > 0;
	}

	private static int rausTick;

	private static int zeitSeit(LocalPlayer p) {
		return p.tickCount < rausTick ? 9999 : p.tickCount - rausTick;
	}

	/** Ist er gerade nicht zum Kämpfen draußen? */
	static boolean rein() {
		return !draussen;
	}

	private static boolean schwach(LocalPlayer p, int schuetzen) {
		return p.getHealth() <= (schuetzen >= 3 ? 16 : schuetzen == 2 ? 13 : 9);
	}

	static boolean istDraussen() {
		return draussen;
	}

	/** Die nächste Lohe, zu der er hinlaufen kann (nicht zu hoch oder zu tief), oder null. */
	static Entity naechste(LocalPlayer p, boolean weit) {
		return p.level().getEntities(p, new net.minecraft.world.phys.AABB(ort).inflate(weit ? 15 : 5, 1.5, weit ? 15 : 5), e -> e instanceof net.minecraft.world.entity.monster.Blaze && e.isAlive())
				.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
	}

	private static List<Entity> schuetzen(LocalPlayer p) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(20), e -> e instanceof Enemy && e.isAlive()
				&& (e instanceof net.minecraft.world.entity.monster.Blaze || e instanceof net.minecraft.world.entity.monster.Ghast) && p.hasLineOfSight(e));
	}

	private static boolean fehlt(ClientLevel level, BlockPos b) {
		return leer(level, b) && GEHT_NICHT.getOrDefault(b, -9999) < zeit;
	}

	private static BlockPos naechsterBlock(ClientLevel level) {
		// Zuerst zu den Füßen und in Kopfhöhe rundherum, dann das Dach
		for (int h = 0; h <= 1; h++) {
			for (Direction d : new Direction[] {vorn, vorn.getClockWise(), vorn.getCounterClockWise(), vorn.getOpposite()}) {
				BlockPos b = ort.above(h).relative(d);
				if (fehlt(level, b)) {
					if (h == 0 && leer(level, b.below()) && fehlt(level, b.below())) {
						return b.below(); // hier geht es hinunter: erst den Boden
					}
					return b;
				}
			}
		}
		BlockPos dach = ort.above(2);
		if (fehlt(level, dach)) {
			boolean halt = !leer(level, dach.above());
			for (Direction d : Direction.Plane.HORIZONTAL) {
				halt |= !leer(level, dach.relative(d));
			}
			BlockPos rand = dach.relative(vorn.getOpposite());
			if (halt || fehlt(level, rand)) {
				return halt ? dach : rand;
			}
		}
		return null;
	}

	/** Hier geht er hinaus: eine Seite mit Boden, am liebsten vorn. */
	private static Direction tuer(ClientLevel level) {
		for (Direction d : new Direction[] {vorn, vorn.getClockWise(), vorn.getCounterClockWise(), vorn.getOpposite()}) {
			BlockPos b = ort.relative(d);
			if (level.getBlockState(b.below()).isFaceSturdy(level, b.below(), Direction.UP) && !level.getBlockState(b).is(Blocks.SPAWNER)
					&& !level.getBlockState(b.above()).is(Blocks.SPAWNER)) {
				return d;
			}
		}
		return vorn;
	}

	/** Einmal pro Tick, solange er in der Deckung steht. false = der Bot soll etwas anderes tun (z. B. Ruten holen). */
	static boolean tick(Minecraft mc, LocalPlayer p, boolean beuteDraussen) {
		ClientLevel level = (ClientLevel) p.level();
		zeit++;
		List<Entity> feinde = p.level().getEntities(p, p.getBoundingBox().inflate(16), e -> e instanceof Enemy && e.isAlive()
				&& !(e instanceof net.minecraft.world.entity.monster.zombie.ZombifiedPiglin) && p.hasLineOfSight(e));
		ruhig = feinde.isEmpty() ? ruhig + 1 : 0;
		float hp = p.getHealth();
		if (draussen) {
			if (zeit - draussenSeit < 80 && !schwach(p, schuetzen(p).size())) {
				HolBot.tastenLos(mc);
				HolBot.oben(p, "stürmt hinaus", net.minecraft.ChatFormatting.RED);
				HolBot.gehe(mc, p, Vec3.atBottomCenterOf(ort.relative(tuer(level), 2)), p.horizontalCollision);
				return true; // erst ganz vor die Tür, dann kämpfen
			}
			draussen = false;
			zuSeit = zeit;
		}
		// Erholt und eine Weile unsichtbar gewesen: die Lohen haben ihn vergessen. Jetzt hinaus und schnell zuschlagen.
		voll = hp >= 19F ? voll + 1 : 0; // je länger er drin sitzt, desto mehr Lohen kommen dazu
		boolean satt = p.getFoodData().getFoodLevel() >= 18 || !Werkbank.hat(p, HolBot::istEssen);
		if (satt && (voll > 20 * 7 || voll > 10 && ruhig > 30 && anDerTuer(p, tuer(level)) <= 2 || zeit - zuSeit > 20 * 40 && hp > 14) || tuerAuf) {
			tuerAuf = hp > 10;
			Direction t = tuer(level);
			for (BlockPos x : new BlockPos[] {ort.above().relative(t), ort.relative(t)}) {
				if (!leer(level, x) && tuerAuf) {
					HolBot.tastenLos(mc);
					mc.options.keyUse.setDown(false);
					HolBot.oben(p, "macht die Tür auf", net.minecraft.ChatFormatting.AQUA);
					Sicht.abbauen(mc, p, x, 30F);
					return true;
				}
			}
			if (tuerAuf) {
				tuerAuf = false;
				voll = 0;
				draussen = true;
				draussenSeit = zeit;
				rausTick = p.tickCount;
				Sicht.loslassen(mc);
				return false;
			}
		}
		for (BlockPos x : new BlockPos[] {ort, ort.above()}) {
			if (level.getBlockState(x).is(net.minecraft.tags.BlockTags.FIRE)) {
				HolBot.tastenLos(mc);
				mc.options.keyUse.setDown(false);
				HolBot.oben(p, "macht das Feuer aus", net.minecraft.ChatFormatting.RED);
				Sicht.abbauen(mc, p, x, 35F);
				return true;
			}
		}
		HolBot.tastenLos(mc);
		// Steht eine Lohe direkt neben ihm, bringt Mauern nichts (sie steht im Weg und schlägt zu): erst sie erledigen
		for (Entity e : feinde) {
			Vec3 punkt = e.distanceTo(p) < 2.6F ? treffPunkt(p, level, e) : null;
			if (punkt != null) {
				kaempfen(mc, p, e, punkt);
				return true;
			}
		}
		Vec3 mitte = Vec3.atBottomCenterOf(ort);
		if (Math.max(Math.abs(mitte.x - p.getX()), Math.abs(mitte.z - p.getZ())) > 0.17 && ++mitten < 25) {
			// Ragt er in den Nachbarblock, geht dort keine Wand hin
			mc.options.keyUse.setDown(false);
			HolBot.gehe(mc, p, mitte, false);
			mc.options.keySprint.setDown(false);
			mc.options.keyShift.setDown(true);
			return true;
		}
		if (mitten > 0) {
			mitten = mitten >= 25 ? mitten + 1 : 0;
			if (mitten > 60) {
				mitten = 0;
			}
		}
		BlockPos b = Griff.zaehlen(p, Werkbank::bauBlock) > 0 ? naechsterBlock(level) : null;
		if (b != null) {
			mc.options.keyUse.setDown(false);
			HolBot.oben(p, "baut sich eine Deckung", net.minecraft.ChatFormatting.AQUA);
			int r = Griff.setzen(mc, p, b, Werkbank::bauBlock);
			if (b.getY() == ort.getY() + 2 && !b.equals(ort.above(2))) {
				mc.options.keyJump.setDown(true); // oben auf die Wand: das sieht er nur im Sprung
			}
			amBlock = b.equals(letzterBlock) ? amBlock + 1 : 0;
			letzterBlock = b.immutable();
			if (r == Griff.GEHT_NICHT || amBlock > 60) {
				if (Boolean.getBoolean("holbot.debug")) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE Deckung: {} geht nicht (Platz {}, vorn {}) r={} am={} unten={} hand={} bei={} blick={}/{}", b, ort, vorn, r, amBlock, level.getBlockState(b.below()), p.getMainHandItem(), p.position(), (int) p.getYRot(), (int) p.getXRot());
				}
				GEHT_NICHT.put(b.immutable(), zeit + 20 * 45);
				amBlock = 0;
			}
			return true;
		}
		// Etwas ist mit hereingekommen oder ein Block fehlt noch: zuschlagen
		for (Entity e : feinde) {
			Vec3 punkt = treffPunkt(p, level, e);
			if (punkt != null) {
				kaempfen(mc, p, e, punkt);
				return true;
			}
		}
		HolBot.oben(p, hp < 18 ? "erholt sich in der Deckung (" + (int) hp / 2 + " Herzen)" : "wartet in der Deckung", net.minecraft.ChatFormatting.GOLD);
		if (p.getFoodData().needsFood() && HolBot.nimm(p, HolBot::istEssen)) {
			Sicht.essen(mc, p);
		} else {
			mc.options.keyUse.setDown(false);
		}
		return true;
	}

	/** Wie viele Lohen warten direkt vor der Tür? */
	private static int anDerTuer(LocalPlayer p, Direction t) {
		return p.level().getEntities(p, new net.minecraft.world.phys.AABB(ort.relative(t, 2)).inflate(2.5), e -> e instanceof net.minecraft.world.entity.monster.Blaze && e.isAlive()).size();
	}

	/** Ein Punkt des Gegners, den er von hier aus trifft (oder null). */
	private static Vec3 treffPunkt(LocalPlayer p, ClientLevel level, Entity e) {
		var k = e.getBoundingBox().deflate(0.06);
		Vec3 auge = p.getEyePosition();
		List<Vec3> punkte = new ArrayList<>();
		punkte.add(new Vec3(Mth.clamp(auge.x, k.minX, k.maxX), Mth.clamp(auge.y, k.minY, k.maxY), Mth.clamp(auge.z, k.minZ, k.maxZ)));
		for (double h : new double[] {0.8, 0.5, 0.15}) {
			punkte.add(new Vec3((k.minX + k.maxX) / 2, Mth.lerp(h, k.minY, k.maxY), (k.minZ + k.maxZ) / 2));
		}
		for (Vec3 z : punkte) {
			if (auge.distanceTo(z) <= p.entityInteractionRange() - 0.05
					&& level.clip(new ClipContext(auge, z, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) {
				return z;
			}
		}
		return null;
	}

	private static void kaempfen(Minecraft mc, LocalPlayer p, Entity ziel, Vec3 punkt) {
		HolBot.oben(p, "kämpft aus der Deckung gegen " + ziel.getName().getString(), net.minecraft.ChatFormatting.RED);
		Sicht.loslassen(mc);
		BotKampf.waffe(p, ziel);
		boolean drauf = Mensch.schauen(p, punkt, 30F);
		float bereit = p.getAttackStrengthScale(0.5F);
		if (bereit < 0.75F) {
			mc.options.keyUse.setDown(p.getOffhandItem().is(Items.SHIELD));
			schildFrei = 2;
			return;
		}
		mc.options.keyUse.setDown(false);
		if (schildFrei-- > 0 || bereit < 0.95F || !drauf || klick-- > 0) {
			return;
		}
		klick = Mensch.ticks(0, 2);
		mc.gameMode.attack(p, ziel);
		p.swing(InteractionHand.MAIN_HAND);
	}
}
