package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Düngen mit Knochenmehl (seit 1.24.0, ungetestet): Pflanzen in der Nähe, die noch nicht reif sind, mit Knochenmehl
 * anklicken, bis sie reif sind oder das Knochenmehl alle ist. Danach erntet der Bot sie.
 */
final class Duenger {
	private Duenger() {
	}

	private static boolean laeuft;
	private static BlockPos ziel;
	private static Vec3 punkt;
	private static int ticks;
	private static int pause;
	private static int gedüngt;

	static boolean laeuft() {
		return laeuft;
	}

	static int gedüngt() {
		return gedüngt;
	}

	static void starten() {
		laeuft = true;
		ziel = null;
		ticks = 0;
		pause = 0;
		gedüngt = 0;
	}

	static void abbrechen() {
		laeuft = false;
	}

	/** Gibt es eine unreife Pflanze in der Nähe, die man sieht? */
	static BlockPos unreif(LocalPlayer p, int weite) {
		BlockPos fuss = p.blockPosition();
		BlockPos beste = null;
		double besteD = Double.MAX_VALUE;
		for (BlockPos b : BlockPos.betweenClosed(fuss.offset(-weite, -2, -weite), fuss.offset(weite, 2, weite))) {
			BlockState s = p.level().getBlockState(b);
			if (s.getBlock() instanceof CropBlock c && !c.isMaxAge(s) && Sicht.sichtbar(p.level(), p, b)) {
				double d = b.distToCenterSqr(p.position());
				if (d < besteD) {
					besteD = d;
					beste = b.immutable();
				}
			}
		}
		return beste;
	}

	/** null = läuft, true = fertig. */
	static Boolean tick(Minecraft mc, LocalPlayer p) {
		ticks++;
		if (pause > 0) {
			pause--;
			return null;
		}
		if (!Werkbank.hat(p, s -> s.is(Items.BONE_MEAL)) || ticks > 20 * 90) {
			laeuft = false;
			return true;
		}
		if (ziel == null || !(p.level().getBlockState(ziel).getBlock() instanceof CropBlock c) || c.isMaxAge(p.level().getBlockState(ziel))) {
			ziel = unreif(p, 12);
			punkt = null;
			if (ziel == null) {
				laeuft = false;
				return true;
			}
		}
		if (p.getEyePosition().distanceTo(Vec3.atCenterOf(ziel)) > p.blockInteractionRange() - 0.5) {
			HolBot.gehe(mc, p, Vec3.atBottomCenterOf(ziel), p.horizontalCollision);
			mc.options.keySprint.setDown(false);
			return null;
		}
		HolBot.tastenLos(mc);
		if (!HolBot.nimm(p, s -> s.is(Items.BONE_MEAL))) {
			return null;
		}
		if (punkt == null) {
			punkt = new Vec3(ziel.getX() + Mensch.zufall(0.3, 0.7), ziel.getY() + Mensch.zufall(0.1, 0.3), ziel.getZ() + Mensch.zufall(0.3, 0.7));
		}
		if (Mensch.schauen(p, punkt, 16F)) {
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND,
					new BlockHitResult(punkt, net.minecraft.core.Direction.UP, ziel, false));
			p.swing(InteractionHand.MAIN_HAND);
			gedüngt++;
			pause = Mensch.ticks(5, 11);
		}
		return null;
	}
}
