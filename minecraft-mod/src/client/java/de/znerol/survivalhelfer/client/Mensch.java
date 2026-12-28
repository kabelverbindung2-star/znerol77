package de.znerol.survivalhelfer.client;

import java.util.Random;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Damit Bots wie ein Mensch aussehen: weich drehen statt springen, kleines Zittern,
 * nie genau die Blockmitte, kleine zufällige Pausen. Ändert nur das Aussehen.
 */
final class Mensch {
	private Mensch() {
	}

	private static final Random ZUFALL = new Random();

	static double zufall(double von, double bis) {
		return von + ZUFALL.nextDouble() * (bis - von);
	}

	static int ticks(int von, int bis) {
		return von + ZUFALL.nextInt(bis - von + 1);
	}

	/** Wie eine Hand an der Maus: die Drehung hat Schwung, wird schneller und bremst wieder ab. */
	private static float tempoYaw;
	private static float tempoPitch;
	private static int letzterTick = -10;
	/** Langsames Wandern des Ziels (die Hand ist nie ganz ruhig, aber zittert auch nicht). */
	private static float wanderYaw;
	private static float wanderPitch;

	private static void schwung(LocalPlayer p, float dy, float dp, float max, float anfahren, float bremsen, float pitchAnteil) {
		if (p.tickCount - letzterTick > 2) {
			tempoYaw = 0; // neue Bewegung: aus der Ruhe anfangen
			tempoPitch = 0;
		}
		letzterTick = p.tickCount;
		// Wunsch-Tempo: weit weg schnell, nah langsam (bremst vor dem Ziel)
		float sollY = Mth.clamp(dy * bremsen, -max, max);
		float sollP = Mth.clamp(dp * bremsen, -max * pitchAnteil, max * pitchAnteil);
		// Tempo ändert sich nur allmählich (Beschleunigen und Abbremsen brauchen Zeit)
		float a = Math.max(0.6F, max * anfahren);
		tempoYaw += Mth.clamp(sollY - tempoYaw, -a, a);
		tempoPitch += Mth.clamp(sollP - tempoPitch, -a, a);
		wanderYaw = Mth.clamp(wanderYaw + (float) zufall(-0.08, 0.08), -0.6F, 0.6F);
		wanderPitch = Mth.clamp(wanderPitch + (float) zufall(-0.06, 0.06), -0.4F, 0.4F);
		// beim schnellen Drehen etwas ungenauer
		float unruhe = Math.min(0.25F, (Math.abs(tempoYaw) + Math.abs(tempoPitch)) * 0.02F);
		p.setYRot(p.getYRot() + tempoYaw + wanderYaw * 0.1F + (float) zufall(-unruhe, unruhe));
		p.setXRot(Mth.clamp(p.getXRot() + tempoPitch + wanderPitch * 0.1F + (float) zufall(-unruhe, unruhe) * 0.5F, -90F, 90F));
	}

	/**
	 * Dreht ein Stück zum Ziel: anfahren, schnell, vor dem Ziel abbremsen; bei großen Drehungen manchmal
	 * leicht drüber und zurück. Gibt true zurück, wenn der Blick ungefähr da ist.
	 */
	static boolean drehen(LocalPlayer p, float zielYaw, float zielPitch, float maxProTick) {
		zielPitch = ohneEnderman(p, zielYaw, zielPitch);
		float dy = Mth.wrapDegrees(zielYaw - p.getYRot());
		float dp = zielPitch - p.getXRot();
		// Schon fast drauf: ruhig halten, nicht nachzittern (ein Mensch korrigiert kleine Abweichungen nicht)
		if (Math.abs(dy) < 1.5F && Math.abs(dp) < 1.5F) {
			tempoYaw *= 0.4F;
			tempoPitch *= 0.4F;
			return true;
		}
		float bremsen = 0.35F;
		if (Math.abs(dy) > 45F && ZUFALL.nextInt(6) == 0) {
			bremsen = 0.5F; // etwas zu schwungvoll: dreht kurz drüber und kommt zurück
		}
		schwung(p, dy, dp, maxProTick, 0.35F, bremsen, 1F);
		return Math.abs(dy) < 5F && Math.abs(dp) < 5F;
	}

	/**
	 * Weich drehen beim Laufen: Kurven statt Ecken, kaum Zittern, kleine Abweichungen
	 * werden nicht korrigiert (sonst wackelt der Blick).
	 */
	static boolean drehenWeich(LocalPlayer p, float zielYaw, float zielPitch, float maxProTick) {
		zielPitch = ohneEnderman(p, zielYaw, zielPitch);
		float dy = Mth.wrapDegrees(zielYaw - p.getYRot());
		float dp = zielPitch - p.getXRot();
		if (Math.abs(dy) < 2F) {
			dy = 0;
		}
		if (Math.abs(dp) < 3F) {
			dp = 0;
		}
		schwung(p, dy, dp, maxProTick, 0.2F, 0.22F, 0.4F);
		return Math.abs(dy) < 6F;
	}

	/**
	 * Lauftasten für eine Richtung, auch wenn der Blick noch nicht ganz dort ist: schräg mit W+A / W+D, notfalls seitwärts.
	 * So läuft er in Kurven einfach weiter, statt stehen zu bleiben, bis der Kopf herum ist.
	 */
	static void laufTasten(net.minecraft.client.Minecraft mc, LocalPlayer p, float zielYaw) {
		float d = Mth.wrapDegrees(zielYaw - p.getYRot());
		float ab = Math.abs(d);
		mc.options.keyUp.setDown(ab < 68F);
		mc.options.keyRight.setDown(d > 24F && ab < 135F);
		mc.options.keyLeft.setDown(d < -24F && ab < 135F);
		mc.options.keyDown.setDown(false);
	}

	/** Einen kleinen Schritt in diese Richtung, ohne den Kopf zu drehen: nur mit W, A, S, D. */
	static void schritt(net.minecraft.client.Minecraft mc, LocalPlayer p, float zielYaw) {
		float d = Mth.wrapDegrees(zielYaw - p.getYRot()), ab = Math.abs(d);
		mc.options.keyUp.setDown(ab < 67.5F);
		mc.options.keyDown.setDown(ab > 112.5F);
		mc.options.keyRight.setDown(d > 22.5F && d < 157.5F);
		mc.options.keyLeft.setDown(d < -22.5F && d > -157.5F);
	}

	/** Auf der Stelle bleiben (z. B. in fließendem Wasser), ohne den Blick zu drehen: gegen das Abtreiben ansteuern. */
	static void halten(net.minecraft.client.Minecraft mc, LocalPlayer p, Vec3 ort) {
		Vec3 weg = ort.subtract(p.position().add(p.getDeltaMovement().scale(3)));
		boolean los = weg.horizontalDistance() > 0.12;
		float d = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-weg.x, weg.z)) - p.getYRot()), ab = Math.abs(d);
		mc.options.keyUp.setDown(los && ab < 67.5F);
		mc.options.keyDown.setDown(los && ab > 112.5F);
		mc.options.keyRight.setDown(los && d > 22.5F && d < 157.5F);
		mc.options.keyLeft.setDown(los && d < -22.5F && d > -157.5F);
	}

	private static boolean starrt;
	/** Wann er zuletzt mit Absicht hingeschaut hat: dann nicht im selben Moment wieder wegschauen. */
	private static int starrZeit = -99;

	/** Einem Enderman mit Absicht in die Augen schauen (macht ihn wütend). */
	static void starren(LocalPlayer p, Vec3 augen, float maxProTick) {
		starrt = true;
		starrZeit = p.tickCount;
		schauen(p, augen, maxProTick);
		starrt = false;
	}

	/** Der Bot schaut ruhigen Endermen nicht aus Versehen in die Augen: er senkt den Blick, wie ein Mensch. */
	static float ohneEnderman(LocalPlayer p, float yaw, float pitch) {
		if (starrt || !HolBot.aktiv()) {
			return pitch;
		}
		Vec3 auge = p.getEyePosition();
		for (var e : p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.EnderMan.class, p.getBoundingBox().inflate(48, 24, 48),
				e -> e.isAlive() && !e.isCreepy())) {
			Vec3 d = e.getEyePosition().subtract(auge);
			double weit = Math.max(1, d.length());
			float ey = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
			float ep = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
			// So eng muss man hinschauen, damit er es merkt (wie im Spiel gerechnet), plus Reserve
			float eng = (float) Math.toDegrees(Math.acos(Math.max(-1, 1 - 0.025 / weit))) + 5F;
			if (Math.abs(Mth.wrapDegrees(ey - yaw)) < eng + 6F && Math.abs(ep - pitch) < eng && p.hasLineOfSight(e)) {
				pitch = Math.min(80F, ep + eng + 4F);
			}
		}
		return pitch;
	}

	/**
	 * Nach jedem Tick: Läuft oder springt ein ruhiger Enderman genau in seinen Blick, schaut er sofort weg. Das gilt auch, wenn
	 * er gerade nur dasteht und den Kopf gar nicht bewegt.
	 */
	static void wegschauen(LocalPlayer p) {
		if (starrt || p == null || !HolBot.aktiv() || Math.abs(p.tickCount - starrZeit) <= 2) {
			return;
		}
		Vec3 auge = p.getEyePosition(), blick = p.getViewVector(1F);
		for (var e : p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.EnderMan.class, p.getBoundingBox().inflate(64, 32, 64), e -> e.isAlive())) {
			Vec3 d = e.getEyePosition().subtract(auge);
			double weit = Math.max(1, d.length()), punkt = d.normalize().dot(blick);
			if (e.isCreepy() || !p.hasLineOfSight(e)) {
				continue;
			}
			double eng = Math.toDegrees(Math.acos(Math.max(-1, 1 - 0.025 / weit))) + 2.5;
			if (Math.toDegrees(Math.acos(Mth.clamp(punkt, -1, 1))) < eng) {
				p.setXRot(Math.min(85F, p.getXRot() + 14F));
				return;
			}
		}
	}

	/** Weich zu einem Punkt schauen. */
	/** Wie {@link #schauen}, aber mit geübter Hand: für das zügige Bauen, wo ein Block neben dem anderen liegt. */
	static boolean flott(LocalPlayer p, Vec3 ziel, float maxProTick) {
		Vec3 d = ziel.subtract(p.getEyePosition());
		float dy = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-d.x, d.z)) - p.getYRot());
		float dp = ohneEnderman(p, p.getYRot() + dy, (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()))) - p.getXRot();
		if (Math.abs(dy) < 1.5F && Math.abs(dp) < 1.5F) {
			tempoYaw *= 0.4F;
			tempoPitch *= 0.4F;
			return true;
		}
		schwung(p, dy, dp, maxProTick, 0.45F, 0.5F, 1F);
		return Math.abs(dy) < 5F && Math.abs(dp) < 5F;
	}

	static boolean schauen(LocalPlayer p, Vec3 ziel, float maxProTick) {
		Vec3 d = ziel.subtract(p.getEyePosition());
		float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
		float pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
		return drehen(p, yaw, pitch, maxProTick);
	}

	/** Irgendein Punkt im Block, nicht genau die Mitte. */
	static Vec3 punktIn(BlockPos pos) {
		return new Vec3(pos.getX() + zufall(0.25, 0.75), pos.getY() + zufall(0.25, 0.75), pos.getZ() + zufall(0.25, 0.75));
	}

	/** Ein zufälliger Punkt zum Umschauen: etwas daneben, mal oben, mal unten. */
	static Vec3 umschauPunkt(LocalPlayer p) {
		if (Lage.eng(p)) { // im Loch oder Gang gibt es nichts zu sehen: der Blick bleibt fast ruhig
			return p.getEyePosition().add(Vec3.directionFromRotation(p.getXRot() + (float) zufall(-4, 4), p.getYRot() + (float) zufall(-6, 6)).scale(8));
		}
		float yaw = p.getYRot() + (float) zufall(-70, 70);
		float pitch = (float) zufall(-15, 25);
		return p.getEyePosition().add(Vec3.directionFromRotation(pitch, yaw).scale(8));
	}

	static boolean chance(double wahrscheinlichkeit) {
		return ZUFALL.nextDouble() < wahrscheinlichkeit;
	}

	/** Kleiner Versatz für Wegpunkte, damit der Weg nicht schnurgerade ist. */
	static Vec3 versatz(double stark) {
		return new Vec3(zufall(-stark, stark), 0, zufall(-stark, stark));
	}
}
