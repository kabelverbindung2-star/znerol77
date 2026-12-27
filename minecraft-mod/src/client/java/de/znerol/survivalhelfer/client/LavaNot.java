package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * In Lava gefallen: so schnell wie möglich heraus. Ist der Rand nah und niedrig, schwimmt er hin; sonst setzt er sich Blöcke in die Lava
 * und steigt darauf (am Boden oder an einer Wand hält der erste, daran der zweite).
 */
final class LavaNot {
	private static BlockPos raus, block;
	private static int zeit, blockZeit, sperre;

	private LavaNot() {
	}

	static void vergessen() {
		raus = null;
		block = null;
		zeit = 0;
		blockZeit = 0;
		sperre = 0;
	}

	private static boolean lava(ClientLevel level, BlockPos b) {
		return level.getFluidState(b).is(FluidTags.LAVA);
	}

	private static boolean frei(ClientLevel level, BlockPos b) {
		return level.getBlockState(b).getCollisionShape(level, b).isEmpty() && level.getFluidState(b).isEmpty();
	}

	private static boolean fest(ClientLevel level, BlockPos b) {
		return level.getBlockState(b).isCollisionShapeFullBlock(level, b);
	}

	/** Kann man darauf stehen (auch Seelensand, der etwas niedriger ist)? */
	private static boolean traegt(ClientLevel level, BlockPos b) {
		var s = level.getBlockState(b).getCollisionShape(level, b);
		return !s.isEmpty() && s.max(Direction.Axis.Y) > 0.8 && s.max(Direction.Axis.Y) <= 1;
	}

	/** Die oberste Lava in seiner Säule. */
	private static int spiegel(LocalPlayer p, ClientLevel level) {
		BlockPos b = BlockPos.containing(p.getX(), p.getY() + 0.1, p.getZ());
		if (!lava(level, b) && lava(level, b.below())) {
			b = b.below();
		}
		while (lava(level, b.above())) {
			b = b.above();
		}
		return b.getY();
	}

	/** Der Platz, den er schwimmend am schnellsten erreicht: höchstens einen Block über der Lava. */
	private static BlockPos ufer(LocalPlayer p, ClientLevel level, int oben) {
		BlockPos beste = null;
		double b0 = 1e9;
		BlockPos hier = BlockPos.containing(p.getX(), oben, p.getZ());
		for (BlockPos b : BlockPos.betweenClosed(hier.offset(-8, 0, -8), hier.offset(8, 1, 8))) {
			if (!traegt(level, b.below()) || !frei(level, b) || !frei(level, b.above())) {
				continue;
			}
			double dx = Math.max(0, Math.abs(b.getX() + 0.5 - p.getX()) - 0.8), dz = Math.max(0, Math.abs(b.getZ() + 0.5 - p.getZ()) - 0.8);
			double w = Math.sqrt(dx * dx + dz * dz) + (b.getY() > oben + 1 ? 2 : 0) + 0.05 * Math.sqrt(b.distToCenterSqr(p.position()));
			if (w < b0) {
				b0 = w;
				beste = b.immutable();
			}
		}
		return beste;
	}

	/** Eine Lava-Zelle neben ihm, in die ein Block passt, auf den er dann steigen kann (zuerst der, der schon Halt hat). */
	private static BlockPos platz(LocalPlayer p, ClientLevel level, int oben) {
		BlockPos hier = BlockPos.containing(p.getX(), oben, p.getZ()), beste = null;
		double b0 = 1e9;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos b = hier.relative(d);
			if (!lava(level, b) || !frei(level, b.above()) || !frei(level, b.above(2))) {
				continue;
			}
			double ab = Math.abs(d.getStepX() != 0 ? b.getX() + 0.5 - p.getX() : b.getZ() + 0.5 - p.getZ());
			boolean halt = fest(level, b.below());
			for (Direction e : Direction.Plane.HORIZONTAL) {
				halt |= e != d.getOpposite() && fest(level, b.relative(e));
			}
			if (halt && ab < b0) {
				b0 = ab;
				beste = b;
			} else if (!halt && lava(level, b.below()) && fest(level, b.below(2)) && ab + 1.5 < b0) {
				b0 = ab + 1.5;
				beste = b.below(); // erst den unteren, auf dem hält der obere
			}
		}
		return beste;
	}

	private static BlockPos dicht;
	private static int dichtZeit, dichtPause;

	/** Lava direkt neben ihm (Fuß- oder Kopfhöhe): einen Block davor, bevor er dort steht und arbeitet. Eine Berührung kostet fast das ganze Leben. */
	static boolean abdichten(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (dichtPause > 0) {
			dichtPause--;
			return false;
		}
		if (!p.onGround() || p.isInWater() || p.isInLava() || !Werkbank.hat(p, Werkbank::bauBlock)) {
			return false;
		}
		BlockPos fuss = p.blockPosition();
		if (dicht == null || !lava(level, dicht) || dicht.distManhattan(fuss) > 3) {
			dicht = null;
			dichtZeit = 0;
			double b0 = 1.3; // nur, was er mit einem falschen Schritt berührt
			for (Direction d : Direction.Plane.HORIZONTAL) {
				for (int h = 0; h < 2; h++) {
					BlockPos b = fuss.relative(d).above(h);
					double weit = Math.abs(d.getStepX() != 0 ? b.getX() + 0.5 - p.getX() : b.getZ() + 0.5 - p.getZ()) + h * 0.1;
					if (lava(level, b) && weit < b0) {
						b0 = weit;
						dicht = b;
					}
				}
			}
		}
		if (dicht == null) {
			return false;
		}
		Griff.eilig = true;
		int r = Griff.setzen(mc, p, dicht, Werkbank::bauBlock);
		Griff.eilig = false;
		if (r == Griff.GEHT_NICHT || r == Griff.FEHLT || ++dichtZeit > 50) {
			dicht = null;
			dichtPause = 60;
			return false;
		}
		return true;
	}

	/** Er brennt noch lange und hat kein Wasser dabei: Ist welches ganz nah, rennt er hin. */
	private static boolean insWasser(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (nass == null) {
			if (!p.isOnFire() || warLava < 20 * 6 || !p.onGround() || Werkbank.hat(p, s -> s.is(Items.WATER_BUCKET)) || level.dimension() == net.minecraft.world.level.Level.NETHER || warLava % 10 != 0) {
				return false;
			}
			BlockPos f = p.blockPosition();
			double b0 = 81;
			for (BlockPos b : BlockPos.betweenClosed(f.offset(-8, -4, -8), f.offset(8, 3, 8))) {
				if (level.getFluidState(b).is(FluidTags.WATER) && b.distSqr(f) < b0 && Sicht.sichtbar(level, p, b.below())) {
					b0 = b.distSqr(f);
					nass = b.immutable();
				}
			}
			if (nass == null) {
				return false;
			}
			Reise.zu(nass, 0.9);
		}
		if (!p.isOnFire() || p.isInWater() || warLava <= 0 || Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
			Reise.stopp();
			nass = null;
			return false;
		}
		return true;
	}

	private static BlockPos nass;
	private static int loescht, warLava;
	private static BlockPos wasser;

	/** Er brennt nach der Lava noch 15 Sekunden: Wasser unter die Füße und wieder aufheben. true = ist dabei. */
	static boolean loeschen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (p.isInLava()) {
			warLava = 20 * 16;
			loescht = 0;
			wasser = null;
			return false;
		}
		warLava--;
		if (wasser == null && insWasser(mc, p, level)) {
			return true;
		}
		if (wasser == null) {
			if (!p.isOnFire() || warLava <= 0 && p.getHealth() > 10 || !p.onGround() || p.isInWaterOrRain() || level.dimension() == net.minecraft.world.level.Level.NETHER
					|| !Werkbank.hat(p, s -> s.is(Items.WATER_BUCKET)) || loescht > 60) {
				loescht = p.isOnFire() ? loescht : 0;
				return false;
			}
			BlockPos unten = BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ());
			if (!fest(level, unten)) {
				return false;
			}
			loescht++;
			HolBot.tastenLos(mc);
			if (!p.getMainHandItem().is(Items.WATER_BUCKET)) {
				Griff.schnellNehmen(mc, p, s -> s.is(Items.WATER_BUCKET));
				HolBot.nimm(p, s -> s.is(Items.WATER_BUCKET));
				return true;
			}
			Mensch.schauen(p, new Vec3(Mth.clamp(p.getX(), unten.getX() + 0.2, unten.getX() + 0.8), unten.getY() + 1, Mth.clamp(p.getZ(), unten.getZ() + 0.2, unten.getZ() + 0.8)), 45F);
			var h = Sicht.fadenkreuz(p);
			if (h != null && h.getBlockPos().equals(unten) && h.getDirection() == Direction.UP) {
				mc.gameMode.useItem(p, net.minecraft.world.InteractionHand.MAIN_HAND);
				p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
				wasser = unten.above();
				loescht = 0;
			}
			return true;
		}
		// Warten, bis es aus ist, dann das Wasser wieder mitnehmen
		loescht++;
		HolBot.tastenLos(mc);
		boolean da = level.getFluidState(wasser).is(FluidTags.WATER) && level.getFluidState(wasser).isSource();
		if (loescht > 60 || !da && loescht > 15 || p.isInLava()) {
			wasser = null;
			loescht = p.isOnFire() ? 61 : 0;
			return false;
		}
		if (loescht < 5 || p.isOnFire() && loescht < 25 || !p.getMainHandItem().is(Items.BUCKET) && !HolBot.nimm(p, s -> s.is(Items.BUCKET))) {
			return true;
		}
		Mensch.schauen(p, Vec3.atBottomCenterOf(wasser).add(0, 0.1, 0), 45F);
		if (loescht % 6 == 0) {
			mc.gameMode.useItem(p, net.minecraft.world.InteractionHand.MAIN_HAND);
			p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
		}
		return true;
	}

	/** Steuert ihn, solange er in der Lava ist. */
	static String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
		zeit++;
		int oben = spiegel(p, level);
		if (raus == null || zeit % 5 == 0) {
			raus = ufer(p, level, oben);
		}
		double weit = raus == null ? 99 : Math.max(Math.abs(raus.getX() + 0.5 - p.getX()), Math.abs(raus.getZ() + 0.5 - p.getZ())) - 0.8;
		if (block != null && !lava(level, block)) {
			block = null; // sitzt (oder ist wieder weg): neu schauen
			blockZeit = 0;
			raus = ufer(p, level, oben);
			weit = raus == null ? 99 : 0;
		}
		if (weit > 1.6 && --sperre <= 0 && Werkbank.hat(p, Werkbank::bauBlock)) {
			BlockPos b = platz(p, level, oben);
			if (b != null) {
				if (!b.equals(block)) {
					block = b;
					blockZeit = 0;
				}
				Griff.schnellNehmen(mc, p, Werkbank::bauBlock);
				Griff.eilig = true;
				int r = Griff.setzen(mc, p, b, Werkbank::bauBlock);
				Griff.eilig = false;
				mc.options.keyJump.setDown(p.getY() < oben + 0.45); // an der Oberfläche bleiben, sonst sieht er nichts
				if (r == Griff.GEHT_NICHT || ++blockZeit > 30) {
					sperre = 20;
					block = null;
				}
				return "setzt einen Block in die Lava";
			}
		}
		HolBot.tastenLos(mc);
		if (raus != null) {
			Vec3 z = Vec3.atBottomCenterOf(raus);
			float yaw = (float) Math.toDegrees(Math.atan2(p.getX() - z.x, z.z - p.getZ()));
			Mensch.drehenWeich(p, yaw, 10F, 40F);
			if (Math.abs(Mth.wrapDegrees(yaw - p.getYRot())) < 100) {
				Mensch.laufTasten(mc, p, yaw);
			}
		}
		mc.options.keyJump.setDown(true);
		return "rettet sich aus der Lava";
	}
}
