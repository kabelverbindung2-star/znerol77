package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Kämpfen neben einem Abgrund oder neben Lava: Ein einziger Treffer schleudert einen hinunter. Der Bot geht deshalb beim
 * Kämpfen von der Kante weg, bis genug Boden hinter ihm ist.
 */
final class Rand {
	private static final int WEIT = 4;
	private static Vec3 richtung;
	private static int bis = -100;

	private Rand() {
	}

	/** Geht es in dieser Spalte tief hinunter oder liegt dort Lava? */
	private static boolean schlimm(Level level, int x, int y, int z) {
		for (int i = 1; i >= -5; i--) {
			BlockPos b = new BlockPos(x, y + i, z);
			if (level.getFluidState(b).is(FluidTags.LAVA)) {
				return true;
			}
			if (level.getFluidState(b).is(FluidTags.WATER) || !level.getBlockState(b).getCollisionShape(level, b).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/** Abstand zur nächsten Kante (höchstens {@link #WEIT}). */
	private static double abstand(Level level, double px, double y, double pz) {
		double best = WEIT;
		int bx = (int) Math.floor(px), by = (int) Math.floor(y + 0.1), bz = (int) Math.floor(pz);
		for (int x = -WEIT; x <= WEIT; x++) {
			for (int z = -WEIT; z <= WEIT; z++) {
				double d = Math.hypot(bx + x + 0.5 - px, bz + z + 0.5 - pz);
				if (d < best && schlimm(level, bx + x, by, bz + z)) {
					best = d;
				}
			}
		}
		return best;
	}

	/** Wie nah führt dieser Weg (drei Blöcke) an einem Abgrund oder Lava vorbei? 0 = weit genug weg, 1 = direkt an der Kante. */
	static double entlang(LocalPlayer p, Vec3 d) {
		double best = 2;
		int by = (int) Math.floor(p.getY() + 0.1);
		for (int k = 1; k <= 3; k++) {
			double px = p.getX() + d.x * k, pz = p.getZ() + d.z * k;
			int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
			for (int x = -2; x <= 2; x++) {
				for (int z = -2; z <= 2; z++) {
					double w = Math.hypot(bx + x + 0.5 - px, bz + z + 0.5 - pz);
					if (w < best && schlimm(p.level(), bx + x, by, bz + z)) {
						best = w;
					}
				}
			}
		}
		return (2 - best) / 2;
	}

	/** Drückt statt der normalen Kampf-Schritte die Tasten weg von der Kante. false = hier ist genug Platz. */
	static boolean weg(Minecraft mc, LocalPlayer p, Entity ziel, double d) {
		// Ein Pfeil stößt auch von weitem: vor Schützen schon aus der Ferne weg von der Kante
		if (d > (HolBot.schiesst(ziel) ? 20 : 7) || !p.onGround() || p.isInWater() || ziel instanceof Creeper) {
			return false;
		}
		if (p.tickCount > bis || p.tickCount < bis - 20) {
			bis = p.tickCount + 4;
			richtung = null;
			Level level = p.level();
			double hier = abstand(level, p.getX(), p.getY(), p.getZ());
			if (hier < 3.4) {
				double best = hier + 0.6;
				Vec3 hin = new Vec3(ziel.getX() - p.getX(), 0, ziel.getZ() - p.getZ());
				for (int i = 0; i < 16; i++) {
					double w = i * Math.PI / 8;
					Vec3 r = new Vec3(Math.cos(w), 0, Math.sin(w));
					if (!begehbar(p, r)) {
						continue;
					}
					double a = abstand(level, p.getX() + r.x * 2, p.getY(), p.getZ() + r.z * 2);
					// Nicht mitten durch den Gegner
					if (hin.lengthSqr() > 0.01 && d < 3 && hin.normalize().dot(r) > 0.85) {
						a -= 0.8;
					}
					if (a > best) {
						best = a;
						richtung = r;
					}
				}
			}
		}
		if (richtung == null) {
			return false;
		}
		Vec3 vorn = Vec3.directionFromRotation(0, p.getYRot());
		double v = vorn.dot(richtung), r = -vorn.z * richtung.x + vorn.x * richtung.z;
		mc.options.keyUp.setDown(v > 0.38);
		mc.options.keyDown.setDown(v < -0.38);
		mc.options.keyRight.setDown(r > 0.38);
		mc.options.keyLeft.setDown(r < -0.38);
		mc.options.keySprint.setDown(false);
		mc.options.keyJump.setDown(p.horizontalCollision && Lage.stufeVor(p, richtung));
		return true;
	}

	private static boolean begehbar(LocalPlayer p, Vec3 r) {
		Level level = p.level();
		int y = (int) Math.floor(p.getY() + 0.1);
		for (double k : new double[] {0.8, 1.6, 2.2}) {
			int x = (int) Math.floor(p.getX() + r.x * k), z = (int) Math.floor(p.getZ() + r.z * k);
			BlockPos kopf = new BlockPos(x, y + 1, z);
			if (schlimm(level, x, y, z) || !level.getBlockState(kopf).getCollisionShape(level, kopf).isEmpty()) {
				return false;
			}
		}
		return true;
	}
}
