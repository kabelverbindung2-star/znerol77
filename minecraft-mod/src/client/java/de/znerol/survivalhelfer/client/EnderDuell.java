package de.znerol.survivalhelfer.client;

import java.util.Comparator;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/**
 * Ein wütender Enderman oder ein Witherskelett ist da: den Kampf mit Schild und Schwert zu Ende bringen. Essen, Weglaufen,
 * Hochbauen oder Weitersuchen kostet hier nur Leben, denn sie sind sofort wieder da und treffen einen ohne Schild.
 */
final class EnderDuell {
	private static int bis = -1, ruhig, pauseBis = -1;
	private static float leben;

	private EnderDuell() {
	}

	/** Gegen wen er gerade kämpft. */
	static String wer = "Enderman";

	private static boolean gegner(LocalPlayer p, Monster m) {
		return m instanceof EnderMan e && Endermen.boese(e)
				|| m instanceof WitherSkeleton && Math.abs(m.getY() - p.getY()) < 2.5 && (m.distanceTo(p) < 4 || m.distanceTo(p) < 10 && p.hasLineOfSight(m));
	}

	/** Schlägt einmal pro Sekunde zu und kann mit dem Schild abgefangen werden. */
	static boolean imTakt(net.minecraft.world.entity.Entity e) {
		return e instanceof EnderMan || e instanceof WitherSkeleton;
	}

	/** true = steuert den Bot in diesem Tick. */
	static boolean tick(Minecraft mc, LocalPlayer p) {
		if (bis > p.tickCount + 200 || pauseBis > p.tickCount + 400) { // neue Welt, neuer Zähler
			bis = pauseBis = -1;
		}
		if (p.level().dimension() == Level.END || !p.getOffhandItem().is(Items.SHIELD) || p.isInWater() || EnderDach.steht()
				|| !Werkbank.hat(p, s -> s.is(Items.IRON_SWORD) || s.is(Items.DIAMOND_SWORD) || s.is(Items.NETHERITE_SWORD))) {
			return false;
		}
		Monster e = p.level().getEntitiesOfClass(Monster.class, p.getBoundingBox().inflate(14, 6, 14), x -> x.isAlive() && gegner(p, x))
				.stream().min(Comparator.comparingDouble(x -> x.distanceToSqr(p))).orElse(null);
		boolean getroffen = p.getHealth() < leben - 0.5F;
		leben = p.getHealth();
		if (e == null) {
			ruhig = 0;
			return false;
		}
		double d = e.distanceTo(p);
		boolean sicht = p.hasLineOfSight(e);
		if (getroffen || d < 4) {
			ruhig = getroffen || e.swinging ? 0 : ruhig;
			if (getroffen) {
				pauseBis = -1;
			}
		}
		if (p.tickCount < pauseBis) {
			return false;
		}
		if (d < 4 || sicht && d < 9) {
			bis = p.tickCount + 70;
		}
		if (p.tickCount > bis) {
			ruhig = 0;
			return false;
		}
		if (++ruhig > 20 * 9) { // er kommt nicht heran (steckt fest, steht oben): weitermachen
			ruhig = 0;
			pauseBis = p.tickCount + 20 * 12;
			return false;
		}
		// Kommen noch andere dazu, entscheidet wie immer der Bot (zurückziehen, hochbauen, eingraben)
		int andere = 0;
		for (net.minecraft.world.entity.Entity x : p.level().getEntities(p, p.getBoundingBox().inflate(6), x -> x instanceof Enemy && x.isAlive() && x != e)) {
			if (x instanceof Creeper) {
				return false;
			}
			if (HolBot.angreifbar(x) || x instanceof net.minecraft.world.entity.monster.zombie.ZombifiedPiglin z && z.isAggressive()) {
				andere++;
			}
		}
		// Witherskelette erreichen ihn auch auf dem Turm (sie springen) und laufen genauso schnell: auch gegen mehrere durchziehen
		if (andere > (e instanceof WitherSkeleton ? 9 : 1)) {
			return false;
		}
		Reise.stopp();
		if (sicht || d < 4) {
			wer = e.getName().getString();
			HolBot.kaempfen(mc, p, e);
			return true;
		}
		HolBot.tastenLos(mc);
		HolBot.nimm(p, s -> s.is(net.minecraft.tags.ItemTags.SWORDS));
		mc.options.keyUse.setDown(true);
		float yaw = (float) Math.toDegrees(Math.atan2(p.getX() - e.getX(), e.getZ() - p.getZ()));
		Mensch.drehen(p, Mth.wrapDegrees(yaw), 25F, 25F);
		return true;
	}
}
