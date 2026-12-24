package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Pfeilen ausweichen (seit 1.61.0): Er rechnet für jeden Pfeil die Flugbahn der nächsten Ticks aus und für sich selbst, wo er
 * dann ist, wenn er so weiterläuft wie gerade. Trifft es ihn, probiert er alle acht Richtungen durch und nimmt die, bei der
 * der Pfeil vorbeifliegt und die am wenigsten vom Weg abweicht. Trifft es ihn nicht, läuft er einfach weiter.
 */
final class Pfeile {
	private Pfeile() {
	}

	private static final int WEIT = 22;
	private static int halten;
	private static float richtung;
	private static boolean stehen;

	/** Die Bahnen aller Geschosse, die in die Nähe kommen: ein Punkt pro Tick, endet an einer Wand. */
	private static List<Vec3[]> bahnen(LocalPlayer p) {
		ClientLevel level = (ClientLevel) p.level();
		List<Vec3[]> l = new ArrayList<>();
		for (Entity e : level.getEntities(p, p.getBoundingBox().inflate(32), x -> x instanceof AbstractArrow
				|| x instanceof net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile)) {
			Vec3 v = e.getDeltaMovement();
			if (e.onGround() || v.lengthSqr() < 0.04 || e.tickCount < 1 || e instanceof Projectile g && g.getOwner() == p) {
				continue;
			}
			Vec3 pos = e.position();
			if (p.getBoundingBox().getCenter().subtract(pos).dot(v) <= 0) {
				continue; // schon vorbei
			}
			boolean pfeil = e instanceof AbstractArrow;
			Vec3[] b = new Vec3[WEIT + 1];
			b[0] = pos;
			for (int t = 1; t <= WEIT; t++) {
				Vec3 neu = pos.add(v);
				var h = level.clip(new ClipContext(pos, neu, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
				if (h.getType() == HitResult.Type.BLOCK) {
					b[t] = h.getLocation();
					break;
				}
				pos = neu;
				b[t] = pos;
				v = pfeil ? v.scale(0.99).subtract(0, 0.05, 0) : v.scale(1.03);
			}
			l.add(b);
		}
		return l;
	}

	/** Wo ist er in den nächsten Ticks, wenn er in diese Richtung läuft (NaN = stehen bleiben)? */
	private static Vec3[] ich(LocalPlayer p, float yaw, boolean sprint) {
		ClientLevel level = (ClientLevel) p.level();
		Vec3[] o = new Vec3[WEIT + 1];
		Vec3 pos = p.position();
		Vec3 v = new Vec3(p.getDeltaMovement().x, 0, p.getDeltaMovement().z);
		Vec3 r = Float.isNaN(yaw) ? Vec3.ZERO : Vec3.directionFromRotation(0, yaw).scale(p.onGround() ? sprint ? 0.127 : 0.098 : 0.02);
		double bremse = p.onGround() ? 0.546 : 0.91;
		o[0] = pos;
		for (int t = 1; t <= WEIT; t++) {
			v = v.add(r);
			Vec3 neu = pos.add(v);
			if (platz(level, p, new Vec3(neu.x, pos.y, pos.z))) {
				pos = new Vec3(neu.x, pos.y, pos.z);
			}
			if (platz(level, p, new Vec3(pos.x, pos.y, neu.z))) {
				pos = new Vec3(pos.x, pos.y, neu.z);
			}
			o[t] = pos;
			v = v.scale(bremse);
		}
		return o;
	}

	private static boolean platz(ClientLevel level, LocalPlayer p, Vec3 pos) {
		return level.noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(pos).inflate(-0.01, 0, -0.01).setMinY(pos.y + 0.55));
	}

	/** Ist in dieser Richtung wenigstens ein Block Platz? */
	static boolean platzNach(LocalPlayer p, Vec3 d) {
		return platz((ClientLevel) p.level(), p, p.position().add(d.normalize().scale(0.9)));
	}

	/** 0 = nichts trifft, 1 = knapp vorbei, 10 und mehr = Treffer (früher ist schlimmer). */
	private static double gefahr(LocalPlayer p, List<Vec3[]> bahnen, Vec3[] ich) {
		double g = 0;
		for (Vec3[] b : bahnen) {
			for (int t = 1; t <= WEIT && b[t] != null; t++) {
				AABB box = p.getDimensions(p.getPose()).makeBoundingBox(ich[t].lerp(ich[t - 1], 0.5));
				if (box.inflate(0.36).clip(b[t - 1], b[t]).isPresent() || box.inflate(0.36).contains(b[t])) {
					g += 10 + (WEIT - t) * 0.1;
					break;
				}
				if (box.inflate(0.6).clip(b[t - 1], b[t]).isPresent()) {
					g += 1;
					break;
				}
			}
		}
		return g;
	}

	/** In welche Richtung schieben ihn die Tasten gerade? NaN = in keine. */
	static float tasten(Minecraft mc, LocalPlayer p) {
		int vor = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
		int rechts = (mc.options.keyRight.isDown() ? 1 : 0) - (mc.options.keyLeft.isDown() ? 1 : 0);
		return vor == 0 && rechts == 0 ? Float.NaN : p.getYRot() + (float) Math.toDegrees(Math.atan2(rechts, vor));
	}

	/** Drückt die Tasten, die ihn (egal, wohin er schaut) in diese Richtung bringen. */
	static void druecken(Minecraft mc, LocalPlayer p, float yaw) {
		float d = Float.isNaN(yaw) ? 0 : Mth.wrapDegrees(yaw - p.getYRot()), ab = Math.abs(d);
		boolean los = !Float.isNaN(yaw);
		mc.options.keyUp.setDown(los && ab < 67.5F);
		mc.options.keyDown.setDown(los && ab > 112.5F);
		mc.options.keyRight.setDown(los && d > 22.5F && d < 157.5F);
		mc.options.keyLeft.setDown(los && d < -22.5F && d > -157.5F);
	}

	static void vergessen() {
		halten = 0;
	}

	/** Nach dem normalen Tick: nur eingreifen, wenn ihn sonst ein Pfeil trifft. true = weicht gerade aus. */
	static boolean tick(Minecraft mc, LocalPlayer p) {
		if (p.isPassenger() || p.isInWater() || p.isBlocking() || mc.options.keyShift.isDown() || p.onClimbable()) {
			halten = 0;
			return false;
		}
		List<Vec3[]> bahnen = bahnen(p);
		if (bahnen.isEmpty()) {
			halten = 0;
			return false;
		}
		float wunsch = tasten(mc, p);
		boolean sprint = mc.options.keySprint.isDown() || p.isSprinting();
		if (gefahr(p, bahnen, ich(p, wunsch, sprint)) == 0) {
			halten = 0;
			return false;
		}
		// Einmal entschieden bleibt er kurz dabei, sonst zappelt er hin und her
		if (halten > 0 && gefahr(p, bahnen, ich(p, stehen ? Float.NaN : richtung, false)) < 1) {
			halten--;
			los(mc, p);
			return true;
		}
		double beste = gefahr(p, bahnen, ich(p, wunsch, sprint)) - 0.2;
		boolean gefunden = false;
		Vec3 v = p.getDeltaMovement();
		float lauf = v.horizontalDistanceSqr() > 0.002 ? (float) Math.toDegrees(Math.atan2(-v.x, v.z)) : Float.NaN;
		for (int i = -1; i < 8; i++) {
			float w = i < 0 ? Float.NaN : p.getYRot() + i * 45F;
			if (i >= 0 && HolBot.abgrund(p, Vec3.directionFromRotation(0, w), 3)) {
				continue;
			}
			double g = gefahr(p, bahnen, ich(p, w, false));
			float bezug = Float.isNaN(wunsch) ? lauf : wunsch;
			g += i < 0 ? 0.8 : Float.isNaN(bezug) ? 0.2 : Math.abs(Mth.wrapDegrees(w - bezug)) / 180 * 1.6;
			if (g < beste) {
				beste = g;
				richtung = w;
				stehen = i < 0;
				gefunden = true;
			}
		}
		if (Boolean.getBoolean("holbot.debug")) {
			Vec3[] b = bahnen.getFirst();
			int n = 0;
			while (n < WEIT && b[n + 1] != null) {
				n++;
			}
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("PFEIL n={} weit={} tempo={} vorher={} jetzt={} dreh={} stehen={} gefunden={}", bahnen.size(), String.format("%.1f", b[0].distanceTo(p.position())),
					String.format("%.2f", b[1].distanceTo(b[0])), String.format("%.1f", gefahr(p, bahnen, ich(p, wunsch, sprint))), String.format("%.1f", beste), (int) Mth.wrapDegrees(richtung - p.getYRot()), stehen, gefunden);
		}
		if (!gefunden) {
			return false;
		}
		halten = 6;
		los(mc, p);
		return true;
	}

	private static void los(Minecraft mc, LocalPlayer p) {
		druecken(mc, p, stehen ? Float.NaN : richtung);
		if (stehen || Math.abs(Mth.wrapDegrees(richtung - p.getYRot())) > 50F) {
			mc.options.keySprint.setDown(false);
		}
		mc.options.keyJump.setDown(false);
	}
}
