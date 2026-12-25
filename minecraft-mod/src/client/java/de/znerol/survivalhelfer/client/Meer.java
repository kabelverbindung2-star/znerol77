package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Ertrunkene im tiefen Wasser: Kämpfen bringt dort nichts, sie kommen von unten und werfen Dreizacke.
 * Er schwimmt deshalb sofort los, am liebsten zum nächsten Land, an dem keiner von ihnen im Weg ist.
 */
final class Meer {
	private Meer() {
	}

	private static float richtung = Float.NaN;
	private static int ruhe, neu;
	/** Wohin er wollte, und wie oft er zuletzt schon umkehren musste. */
	private static Reise.Ziel wollteHin;
	private static int fluchten, letzteFlucht;

	private static boolean nass(ClientLevel level, int x, int z) {
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
		return level.getFluidState(new BlockPos(x, y, z)).is(FluidTags.WATER);
	}

	/** Wie viel vom Weg in diese Richtung ist Wasser (0 bis 1)? Nur, was geladen ist. */
	static double anteil(ClientLevel level, Vec3 von, float winkel, int weit) {
		Vec3 r = Vec3.directionFromRotation(0, winkel);
		int n = 0, w = 0;
		for (int k = 6; k <= weit; k += 4) {
			int x = Mth.floor(von.x + r.x * k), z = Mth.floor(von.z + r.z * k);
			if (!level.hasChunk(x >> 4, z >> 4)) {
				break;
			}
			n++;
			w += nass(level, x, z) ? 1 : 0;
		}
		return n == 0 ? 0 : (double) w / n;
	}

	/** Möglichst die gewünschte Richtung, aber nicht hinaus aufs Meer. */
	static float trocken(ClientLevel level, Vec3 von, float winkel, int weit) {
		float beste = winkel;
		double wenig = 9;
		for (int d : new int[] {0, 35, -35, 70, -70, 105, -105, 140, -140, 180}) {
			double a = anteil(level, von, winkel + d, weit);
			if (a < 0.4) {
				return winkel + d;
			}
			if (a < wenig - 0.05) {
				wenig = a;
				beste = winkel + d;
			}
		}
		return beste;
	}

	/** true = schwimmt gerade vor Ertrunkenen weg (dieser Tick ist vergeben). */
	static boolean tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
		BlockPos fuss = p.blockPosition();
		boolean tief = p.isInWater() && !p.isPassenger() && level.getFluidState(fuss.below()).is(FluidTags.WATER);
		if (!tief) {
			// Ein Stück weiter an Land laufen, sonst steht er gleich wieder im Wasser
			if (!Float.isNaN(richtung)) {
				aus(mc);
			}
			return false;
		}
		List<Entity> feinde = new ArrayList<>();
		for (Entity e : level.getEntities(p, p.getBoundingBox().inflate(Float.isNaN(richtung) ? 14 : 28), e -> e instanceof Drowned && e.isAlive() && e.isInWater() && Gesehen.wesen(p, e))) {
			feinde.add(e);
		}
		// Gut ausgerüstet und nur einer oder zwei ohne Dreizack: mit denen wird er im Kampf fertig
		boolean dreizack = feinde.stream().anyMatch(e -> ((Drowned) e).getMainHandItem().is(net.minecraft.world.item.Items.TRIDENT));
		boolean stark = p.getHealth() > 12 && p.getArmorValue() >= 10 && Werkbank.hat(p, s -> s.is(net.minecraft.tags.ItemTags.SWORDS));
		if (stark && !dreizack && feinde.size() <= 2) {
			if (!Float.isNaN(richtung)) {
				aus(mc);
			}
			return false;
		}
		boolean los = feinde.stream().anyMatch(e -> e.distanceTo(p) < 12);
		if (Float.isNaN(richtung)) {
			if (!los) {
				return false;
			}
			Sicht.loslassen(mc);
			if (Math.abs(p.tickCount - letzteFlucht) > 20 * 90) {
				fluchten = 0;
				wollteHin = null;
			}
			fluchten++;
			letzteFlucht = p.tickCount;
			if (Reise.unterwegs() && Reise.ziel() != null) {
				wollteHin = Reise.ziel();
			}
			Reise.stopp();
			neu = 0;
		}
		ruhe = feinde.isEmpty() ? ruhe + 1 : 0;
		if (ruhe > 40) {
			aus(mc);
			return false;
		}
		if (--neu <= 0) {
			neu = 20;
			richtung = suchen(level, p, feinde);
		}
		schwimmen(mc, p, level);
		return true;
	}

	private static void aus(Minecraft mc) {
		richtung = Float.NaN;
		ruhe = 0;
		HolBot.tastenLos(mc);
	}

	private static float suchen(ClientLevel level, LocalPlayer p, List<Entity> feinde) {
		float beste = richtung;
		double wenig = 1e9;
		// Schon einmal umgekehrt und wieder dieselben getroffen: nicht hin und her, sondern an ihnen vorbei zum Ziel. Kraulend ist er schneller als sie
		boolean vorbei = fluchten >= 2 && wollteHin != null && p.getFoodData().getFoodLevel() > 6;
		double rest = vorbei ? wollteHin.rest(p.getBlockX(), p.getBlockY(), p.getBlockZ()) : 0;
		for (int i = 0; i < 24; i++) {
			float w = i * 15F;
			Vec3 r = Vec3.directionFromRotation(0, w);
			double wert = 60;
			for (int k = 2; k <= 56; k += 2) {
				int x = Mth.floor(p.getX() + r.x * k), z = Mth.floor(p.getZ() + r.z * k);
				if (!level.hasChunk(x >> 4, z >> 4)) {
					break;
				}
				if (!nass(level, x, z)) {
					int hoch = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - Mth.floor(p.getY());
					wert = k + (hoch > 3 ? 8 : 0); // Steilküste: da kommt er nicht gleich hinauf
					break;
				}
			}
			if (vorbei) {
				wert = wert * 0.4 + (wollteHin.rest(Mth.floor(p.getX() + r.x * 40), p.getBlockY(), Mth.floor(p.getZ() + r.z * 40)) - rest);
			}
			for (Entity e : feinde) {
				Vec3 hin = e.position().subtract(p.position()).multiply(1, 0, 1);
				double weit = hin.length();
				if (weit < 14 && weit > 0.1) {
					wert += Math.max(0, hin.scale(1 / weit).dot(r)) * (16 - weit) * 1.6;
				}
			}
			if (!Float.isNaN(richtung)) {
				wert += Math.abs(Mth.wrapDegrees(w - richtung)) * 0.08; // nicht hin und her
			}
			if (wert < wenig) {
				wenig = wert;
				beste = w;
			}
		}
		return beste;
	}

	private static void schwimmen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		int oben = level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getBlockX(), p.getBlockZ()) - 1;
		Vec3 r = Vec3.directionFromRotation(0, richtung);
		boolean ufer = !nass(level, Mth.floor(p.getX() + r.x * 2.5), Mth.floor(p.getZ() + r.z * 2.5)) || p.horizontalCollision;
		boolean kraulen = !ufer && p.getFoodData().getFoodLevel() > 6 && p.getAirSupply() > 60;
		boolean runter = kraulen && !p.isUnderWater() && !p.isSwimming();
		float pitch = !kraulen ? 0F : runter ? 35F : (float) Mth.clamp((p.getY() - oben - 0.05) * 45, -30, 30);
		Mensch.drehenWeich(p, richtung, pitch, 28F);
		boolean hin = Math.abs(Mth.wrapDegrees(richtung - p.getYRot())) < 60F;
		mc.options.keyUp.setDown(hin);
		mc.options.keySprint.setDown(hin);
		mc.options.keyLeft.setDown(false);
		mc.options.keyRight.setDown(false);
		mc.options.keyDown.setDown(false);
		mc.options.keyUse.setDown(false);
		mc.options.keyJump.setDown(!kraulen);
		mc.options.keyShift.setDown(runter);
	}
}
