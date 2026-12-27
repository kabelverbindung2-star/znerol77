package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

/** Im engen Gang kommt eine ganze Gruppe Monster: den Gang hinter sich zumauern, statt gegen alle zu kämpfen. */
final class Mauer {
	private Mauer() {
	}

	/** Mehrere Monster unter der Erde, die ihn sehen. */
	static boolean pulk(LocalPlayer p) {
		if (p.level().canSeeSky(p.blockPosition())) {
			return false;
		}
		if (p.getArmorValue() >= 15) {
			// Mit guter Rüstung hält er im Gang viele aus. Im Freien umringen sie ihn: dann rechtzeitig weg, nicht erst mit drei Herzen
			return p.getHealth() <= 14 && !eng(p) && p.level().getEntities(p, p.getBoundingBox().inflate(6, 3, 6), e -> e instanceof Enemy && e.isAlive()
					&& !(e instanceof net.minecraft.world.entity.monster.EnderMan) && !HolBot.schiesst(e)).size() >= 4;
		}
		int n = p.level().getEntities(p, p.getBoundingBox().inflate(9, 5, 9), e -> e instanceof Enemy && e.isAlive()
				&& !(e instanceof net.minecraft.world.entity.monster.EnderMan) && p.hasLineOfSight(e)).size();
		if (p.getArmorValue() < 10 && !p.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD)) {
			// Ohne Schild und Rüstung zählt jeder Bogenschütze doppelt: zwei davon sind schon zu viele
			n += p.level().getEntities(p, p.getBoundingBox().inflate(14, 6, 14), e -> e instanceof Enemy && e.isAlive() && HolBot.schiesst(e) && p.hasLineOfSight(e)).size();
		}
		if (n >= 1 && n < 3 && eng(p)) {
			// Im engen Gang verdeckt der erste die anderen: die hört er
			n = Math.max(n, p.level().getEntities(p, p.getBoundingBox().inflate(9, 2, 9), e -> e instanceof Enemy && e.isAlive()
					&& !(e instanceof net.minecraft.world.entity.monster.EnderMan)).size());
		}
		return n >= 3 && (eng(p) || p.getHealth() <= 13);
	}

	private static boolean zu(ClientLevel level, BlockPos b) {
		return level.getBlockState(b).blocksMotion();
	}

	/** Steht er in einem Gang, der nur einen Block breit ist? */
	static boolean eng(LocalPlayer p) {
		for (Direction.Axis a : new Direction.Axis[] {Direction.Axis.X, Direction.Axis.Z}) {
			if (engQuer(p, a)) {
				return true;
			}
		}
		return false;
	}

	private static boolean engQuer(LocalPlayer p, Direction.Axis quer) {
		ClientLevel level = (ClientLevel) p.level();
		Direction d = Direction.fromAxisAndDirection(quer, Direction.AxisDirection.POSITIVE);
		for (int dy = 0; dy <= 1; dy++) {
			if (!zu(level, p.blockPosition().above(dy).relative(d)) || !zu(level, p.blockPosition().above(dy).relative(d.getOpposite()))) {
				return false;
			}
		}
		return true;
	}

	/** Welcher Block fehlt noch, damit das Monster nicht durchkommt? null = keiner oder es geht hier nicht. */
	private static BlockPos luecke(LocalPlayer p, Entity monster) {
		ClientLevel level = (ClientLevel) p.level();
		Vec3 v = monster.position().subtract(p.position());
		Direction d = Math.abs(v.x) > Math.abs(v.z) ? v.x > 0 ? Direction.EAST : Direction.WEST : v.z > 0 ? Direction.SOUTH : Direction.NORTH;
		if (!engQuer(p, d.getClockWise().getAxis())) {
			return null;
		}
		BlockPos c = p.blockPosition().relative(d);
		int unten = zu(level, c) ? 1 : 0; // Treppe nach oben: eine Stufe höher zumachen
		BlockPos oben = c.above(unten + 1);
		return !zu(level, oben) ? oben : !zu(level, c.above(unten)) ? c.above(unten) : null;
	}

	/** Ist der Gang zu diesem Monster hin so eng, dass zwei Blöcke reichen? */
	static boolean moeglich(LocalPlayer p, Entity monster) {
		return p.onGround() && !p.isInWater() && Werkbank.hat(p, Werkbank::bauBlock) && Math.abs(monster.getY() - p.getY()) < 1.6 && luecke(p, monster) != null;
	}

	private static BlockPos unten;
	private static int rest;

	/** Oben ist zu, die Monster sehen ihn nicht mehr: den unteren Block noch setzen. */
	static boolean fertigmachen(Minecraft mc, LocalPlayer p) {
		if (rest <= 0 || unten == null) {
			return false;
		}
		rest--;
		if (zu((ClientLevel) p.level(), unten) || !p.blockPosition().closerThan(unten, 2.5) || !zu((ClientLevel) p.level(), unten.above())) {
			rest = 0;
			return false;
		}
		int r = setzen(mc, p, unten);
		if (r == Griff.GEHT_NICHT || r == Griff.FEHLT) {
			rest = 0;
		}
		return true;
	}

	private static int setzen(Minecraft mc, LocalPlayer p, BlockPos b) {
		boolean vorher = Griff.eilig;
		Griff.eilig = true;
		int r = Griff.setzen(mc, p, b, Werkbank::bauBlock);
		Griff.eilig = vorher;
		return r;
	}

	private static boolean besetzt(LocalPlayer p, BlockPos b) {
		return !p.level().getEntities(p, new net.minecraft.world.phys.AABB(b), e -> e instanceof net.minecraft.world.entity.LivingEntity).isEmpty();
	}

	/** true = mauert gerade (dieser Tick ist vergeben). */
	static boolean tick(Minecraft mc, LocalPlayer p, Entity monster, double nah) {
		if (nah < 1.2 || !p.onGround() || p.isInWater() || p.level().canSeeSky(p.blockPosition()) || !Werkbank.hat(p, Werkbank::bauBlock)) {
			return false;
		}
		BlockPos b = luecke(p, monster);
		if (b == null || !p.level().getFluidState(b).isEmpty()) {
			return false;
		}
		// Steht schon einer im Loch, geht oben noch der andere Block; sonst erst zurückschlagen
		if (besetzt(p, b)) {
			b = b.below();
			if (zu((ClientLevel) p.level(), b) || besetzt(p, b)) {
				return false;
			}
		}
		if (!zu((ClientLevel) p.level(), b.below())) {
			unten = b.below();
			rest = 40;
		}
		int r = setzen(mc, p, b);
		if (r == Griff.GEKLICKT) {
			Graben.mauer(b);
		}
		if (Boolean.getBoolean("holbot.debug")) {
			var fk = Sicht.fadenkreuz(p);
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("MAUER {} r={} nah={} hand={} blick={}/{} kreuz={}", b.toShortString(), r, String.format("%.1f", nah), p.getMainHandItem().getItem(), (int) p.getYRot(), (int) p.getXRot(), fk == null ? null : fk.getBlockPos().toShortString() + fk.getDirection());
		}
		return r != Griff.GEHT_NICHT && r != Griff.FEHLT;
	}
}
