package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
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
	/** Ohne festes Ziel: einfach neues Gelände erkunden, möglichst weiter in dieselbe Richtung. */
	private boolean frei;
	private Vec3 richtung;
	private BlockPos grabAb;
	private int zeit, hoechstens;
	private double beste = 1e9;
	private int ohneFortschritt;

	/** Erkunden ohne festes Ziel. */
	void erkunden(Minecraft mc, LocalPlayer p) {
		frei = true;
		if (richtung == null) {
			double w = Math.random() * Math.PI * 2;
			richtung = new Vec3(Math.cos(w), 0, Math.sin(w));
		}
		tick(mc, p, (int) (p.getX() + richtung.x * 200), (int) (p.getZ() + richtung.z * 200));
	}

	/** Kommt er seinem Ziel schon lange nicht mehr näher (z. B. ein Lavameer dazwischen)? */
	boolean haengt() {
		if (ohneFortschritt < 7) {
			return false;
		}
		ohneFortschritt = 0;
		beste = 1e9;
		return true;
	}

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
		zeit++;
		if (zeit % 20 == 0) {
			spur(p, 14);
		}
		Reise.Stand st = zeit > hoechstens ? Reise.Stand.KEIN_WEG : Reise.tick(mc, p);
		if (st == Reise.Stand.LAEUFT) {
			if (!graebt || p.tickCount % 10 != 0 || !p.onGround() || zeit < 40 || frei && nahWar(p.blockPosition(), 24) && grabAb.closerThan(p.blockPosition(), 45) || !offen(p, level)) {
				return;
			}
			Reise.stopp(); // der Gang ist in einer Höhle herausgekommen: neu umschauen statt stur weiterzugraben
		}
		if (st == Reise.Stand.DA || graebt || zeit > 20 * 8) {
			Reise.stopp();
			spur(p, 0);
			stellen.clear();
			schauen = DREHEN;
		} else {
			BlockPos h = hin;
			stellen.removeIf(b -> b.closerThan(h, 10)); // kein Weg dorthin: die nächstbeste Stelle
		}
		hin = null;
	}

	/** Seine Spur: dort muss er nicht noch einmal suchen. */
	private void spur(LocalPlayer p, double abstand) {
		if (abstand == 0 || !nahWar(p.blockPosition(), abstand)) {
			war.add(p.blockPosition());
			if (war.size() > 400) {
				war.remove(0);
			}
		}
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
		hin = null;
		BlockPos seite = null;
		double best = 6, bestSeite = -60;
		for (BlockPos b : stellen) {
			double w = gut(p, b, jetzt, zx, zz);
			if (w <= bestSeite && w <= best) {
				continue;
			}
			w -= 1.6 * lava(p, level, b); // Brücken über Lava dauern lange und sind gefährlich: lieber am Ufer entlang
			if (w > best && !(frei && nahWar(b, 38))) {
				best = w;
				hin = b;
			}
			// Geradeaus geht es nicht weiter: lieber im Offenen zur Seite, wo er noch nicht war
			if (w > bestSeite && !b.closerThan(p.blockPosition(), 24) && war.stream().noneMatch(x -> x.closerThan(b, frei ? 38 : 30))) {
				bestSeite = w;
				seite = b;
			}
		}
		if (hin == null) {
			hin = seite;
		}
		double rest = frei ? 0 : jetzt;
		ohneFortschritt = rest < beste - 25 ? 0 : ohneFortschritt + 1;
		beste = ohneFortschritt == 0 ? rest : beste;
		if (hin != null) {
			Vec3 d = Vec3.atBottomCenterOf(hin).subtract(p.position()).multiply(1, 0, 1).normalize();
			richtung = richtung == null ? d : richtung.scale(0.4).add(d.scale(0.6)).normalize();
		} else if (frei) {
			// Alles hier schon gesehen: weg von der eigenen Spur, durch die Wand oder über die Lava, bis neues Gelände kommt
			Vec3 weg = Vec3.ZERO;
			for (BlockPos x : war) {
				Vec3 v = p.position().subtract(Vec3.atBottomCenterOf(x)).multiply(1, 0, 1);
				double d = Math.max(4, v.length());
				weg = weg.add(v.scale(1 / (d * d)));
			}
			richtung = (weg.length() < 0.01 ? richtung : weg.normalize().add(richtung.scale(0.4))).yRot((float) ((Math.random() - 0.5) * 1.2)).normalize();
		}
		zeit = 0;
		graebt = hin == null;
		if (graebt) {
			double k = Math.min(1, 36 / Math.max(1, jetzt));
			hin = frei ? BlockPos.containing(p.position().add(richtung.scale(70)))
					: BlockPos.containing(p.getX() + (zx - p.getX()) * k, p.getY(), p.getZ() + (zz - p.getZ()) * k);
			grabAb = p.blockPosition();
		}
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("FERN {} Stellen, hin {} graebt {} ziel {}/{}", stellen.size(), hin, graebt, zx, zz);
		}
		hoechstens = 20 * (graebt ? 120 : 15 + (int) (Math.sqrt(hin.distToCenterSqr(p.position())) * 0.6));
		Reise.stopp();
	}

	/** Wie viele Blöcke Lava liegen auf der geraden Linie dorthin? */
	private static int lava(LocalPlayer p, ClientLevel level, BlockPos b) {
		double dx = b.getX() + 0.5 - p.getX(), dz = b.getZ() + 0.5 - p.getZ(), weit = Math.hypot(dx, dz);
		int n = 0, oben = Math.max(p.getBlockY(), b.getY());
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (double t = 2; t < weit; t += 2) {
			for (int y = oben; y > oben - 40; y--) {
				BlockState s = level.getBlockState(m.set(p.getX() + dx * t / weit, y, p.getZ() + dz * t / weit));
				if (!s.isAir()) {
					n += s.getFluidState().is(FluidTags.LAVA) ? 2 : 0;
					break;
				}
			}
		}
		return n;
	}

	private boolean nahWar(BlockPos b, double weit) {
		return war.stream().anyMatch(x -> x.closerThan(b, weit));
	}

	/** Näher am Ziel ist gut; weit, hoch oder tief kostet Zeit; wo er schon war, nur ungern. */
	private double gut(LocalPlayer p, BlockPos b, double jetzt, int zx, int zz) {
		double weit = Math.hypot(b.getX() - p.getX(), b.getZ() - p.getZ());
		double naeher = jetzt - Math.hypot(zx - b.getX(), zz - b.getZ());
		if (frei) {
			naeher = 0.6 * weit + 0.4 * naeher; // Hauptsache weiter weg, die Richtung ist nicht so wichtig
		}
		return naeher - 0.35 * weit - 0.6 * Math.abs(b.getY() - p.getY())
				- (nahWar(b, 18) ? 60 : nahWar(b, 38) ? 35 : 0);
	}

	private void los(LocalPlayer p) {
		if (graebt) {
			Reise.zuXZ(hin.getX(), hin.getZ(), 6);
		} else {
			Reise.zu(hin, 3);
			Reise.imOffenen();
			Reise.hoechstens(30 + 3 * Math.sqrt(hin.distToCenterSqr(p.position())));
		}
	}
}
