package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Weite Strecken durch den Nether wie ein Mensch: stehen bleiben, sich einmal umschauen, die beste Stelle aussuchen, die man in der
 * Ferne sieht, dorthin laufen, wieder schauen. Im Offenen ist er schneller als in einem selbst gegrabenen Gang, und er sieht dabei
 * Festungen und Wirrwälder. Nur wenn von hier aus nichts weiterführt, gräbt er sich ein Stück geradeaus.
 */
final class Fernblick {
	private static final double WEIT = 110;
	private static final int DREHEN = 32;

	private final List<BlockPos> stellen = new ArrayList<>();
	private final List<BlockPos> war = new ArrayList<>();
	private int schauen = DREHEN;
	private BlockPos hin;
	private boolean graebt;

	/** Ein Tick in Richtung (zx, zz). */
	void tick(Minecraft mc, LocalPlayer p, int zx, int zz) {
		ClientLevel level = (ClientLevel) p.level();
		if (schauen > 0) {
			HolBot.tastenLos(mc);
			if (!p.onGround() && !p.isInWater()) {
				return;
			}
			schauen--;
			Mensch.drehen(p, p.getYRot() + 360F / (DREHEN - 2), schauen % 16 < 8 ? 4F : 22F, 16F);
			merken(p, level);
			return;
		}
		if (hin == null) {
			waehlen(p, level, zx, zz);
		}
		if (!Reise.unterwegs()) { // unterbrochen (Kampf, Essen …)
			los(p);
		}
		Reise.Stand st = Reise.tick(mc, p);
		if (st == Reise.Stand.LAEUFT) {
			if (!graebt || p.tickCount % 10 != 0 || !p.onGround() || !war.isEmpty() && war.getLast().closerThan(p.blockPosition(), 12) || !offen(p, level)) {
				return;
			}
			Reise.stopp(); // der Gang ist in einer Höhle herausgekommen: neu umschauen statt stur weiterzugraben
		}
		if (st == Reise.Stand.DA || graebt) {
			war.add(p.blockPosition());
			if (war.size() > 60) {
				war.remove(0);
			}
			stellen.clear();
			schauen = DREHEN;
		} else {
			BlockPos h = hin;
			stellen.removeIf(b -> b.closerThan(h, 10)); // kein Weg dorthin: die nächstbeste Stelle
		}
		hin = null;
	}

	/** Alles, wo man stehen kann und was er beim Umdrehen gerade sieht. */
	private void merken(LocalPlayer p, ClientLevel level) {
		Vec3 auge = p.getEyePosition();
		for (int i = 0; i < 45; i++) {
			float yaw = p.getYRot() + (float) ((Math.random() - 0.5) * 80), pitch = p.getXRot() + (float) ((Math.random() - 0.5) * 50);
			BlockHitResult h = level.clip(new ClipContext(auge, auge.add(Vec3.directionFromRotation(pitch, yaw).scale(WEIT)), ClipContext.Block.VISUAL,
					ClipContext.Fluid.ANY, p));
			if (h.getType() == HitResult.Type.MISS || h.getDirection() == Direction.DOWN) {
				continue;
			}
			BlockPos b = h.getBlockPos().relative(h.getDirection());
			if (h.getDirection() != Direction.UP) { // eine Wand: der Boden davor, wenn er den auch sieht
				for (int t = 0; t < 14 && level.getBlockState(b.below()).isAir(); t++) {
					b = b.below();
				}
				if (level.clip(new ClipContext(auge, Vec3.atBottomCenterOf(b).add(0, 0.2, 0), ClipContext.Block.VISUAL, ClipContext.Fluid.ANY, p)).getType() != HitResult.Type.MISS) {
					continue;
				}
			}
			if (h.getLocation().distanceTo(auge) > 14 && stehbar(level, b)) {
				stellen.add(b);
			}
		}
	}

	/** Kann er von hier aus in die Ferne sehen? */
	private static boolean offen(LocalPlayer p, ClientLevel level) {
		Vec3 auge = p.getEyePosition();
		int weit = 0;
		for (int i = 0; i < 24; i++) {
			BlockHitResult h = level.clip(new ClipContext(auge, auge.add(Vec3.directionFromRotation(i % 3 * 10 - 5, i * 15).scale(24)), ClipContext.Block.VISUAL,
					ClipContext.Fluid.NONE, p));
			weit += h.getType() == HitResult.Type.MISS || h.getLocation().distanceTo(auge) > 18 ? 1 : 0;
		}
		return weit >= 6;
	}

	private static boolean stehbar(ClientLevel level, BlockPos b) {
		BlockState u = level.getBlockState(b.below());
		if (u.getCollisionShape(level, b.below()).isEmpty() || u.is(Blocks.MAGMA_BLOCK) || Gemerkt.schutz(b)) {
			return false;
		}
		for (int y = 0; y < 2; y++) {
			BlockState s = level.getBlockState(b.above(y));
			if (!s.getCollisionShape(level, b.above(y)).isEmpty() || !s.getFluidState().isEmpty() || s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE)) {
				return false;
			}
		}
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (level.getFluidState(b.relative(d).below()).is(FluidTags.LAVA)) {
				return false;
			}
		}
		return true;
	}

	private void waehlen(LocalPlayer p, ClientLevel level, int zx, int zz) {
		double jetzt = Math.hypot(zx - p.getX(), zz - p.getZ());
		hin = stellen.stream().filter(b -> gut(p, b, jetzt, zx, zz) > 6).max(Comparator.comparingDouble(b -> gut(p, b, jetzt, zx, zz))).orElse(null);
		if (hin == null) {
			// Geradeaus geht es nicht weiter: lieber im Offenen zur Seite, wo er noch nicht war
			hin = stellen.stream().filter(b -> !b.closerThan(p.blockPosition(), 24) && war.stream().noneMatch(x -> x.closerThan(b, 26)))
					.max(Comparator.comparingDouble(b -> gut(p, b, jetzt, zx, zz))).filter(b -> gut(p, b, jetzt, zx, zz) > -50).orElse(null);
		}
		graebt = hin == null;
		if (graebt) {
			double k = Math.min(1, 36 / Math.max(1, jetzt));
			hin = BlockPos.containing(p.getX() + (zx - p.getX()) * k, p.getY(), p.getZ() + (zz - p.getZ()) * k);
		}
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("FERN {} Stellen, hin {} graebt {} ziel {}/{}", stellen.size(), hin, graebt, zx, zz);
		}
		Reise.stopp();
	}

	/** Näher am Ziel ist gut; weit, hoch oder tief kostet Zeit; wo er schon war, nur ungern. */
	private double gut(LocalPlayer p, BlockPos b, double jetzt, int zx, int zz) {
		double weit = Math.hypot(b.getX() - p.getX(), b.getZ() - p.getZ());
		return jetzt - Math.hypot(zx - b.getX(), zz - b.getZ()) - 0.35 * weit - 0.6 * Math.abs(b.getY() - p.getY())
				- 25 * war.stream().filter(x -> x.closerThan(b, 18)).count();
	}

	private void los(LocalPlayer p) {
		if (graebt) {
			Reise.zuXZ(hin.getX(), hin.getZ(), 6);
		} else {
			Reise.zu(hin, 3);
			Reise.imOffenen();
			Reise.hoechstens(40 + 4 * Math.sqrt(hin.distToCenterSqr(p.position())));
		}
	}
}
