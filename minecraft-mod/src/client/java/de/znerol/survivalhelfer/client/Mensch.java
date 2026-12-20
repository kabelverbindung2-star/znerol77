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

	/**
	 * Dreht ein Stück zum Ziel: am Anfang schnell, kurz vorm Ziel langsamer, mit leichtem Zittern.
	 * Gibt true zurück, wenn der Blick ungefähr da ist.
	 */
	static boolean drehen(LocalPlayer p, float zielYaw, float zielPitch, float maxProTick) {
		float dy = Mth.wrapDegrees(zielYaw - p.getYRot());
		float dp = zielPitch - p.getXRot();
		float anteil = (float) zufall(0.28, 0.5);
		// Bei großen Drehungen manchmal etwas zu weit drehen, dann zurück (wie mit der Maus)
		if (Math.abs(dy) > 25F && ZUFALL.nextInt(3) == 0) {
			anteil = (float) zufall(1.04, 1.14);
		}
		float sy = Mth.clamp(dy * anteil, -maxProTick, maxProTick);
		float sp = Mth.clamp(dp * anteil, -maxProTick, maxProTick);
		// Hand zittert ein bisschen, auch wenn man schon draufschaut
		sy += (float) zufall(-0.35, 0.35);
		sp += (float) zufall(-0.25, 0.25);
		p.setYRot(p.getYRot() + sy);
		p.setXRot(Mth.clamp(p.getXRot() + sp, -90F, 90F));
		return Math.abs(dy) < 5F && Math.abs(dp) < 5F;
	}

	/**
	 * Weich drehen beim Laufen: gleichmäßig, ohne Überdrehen und fast ohne Zittern, kleine Abweichungen
	 * werden nicht korrigiert (sonst wackelt der Blick).
	 */
	static boolean drehenWeich(LocalPlayer p, float zielYaw, float zielPitch, float maxProTick) {
		float dy = Mth.wrapDegrees(zielYaw - p.getYRot());
		float dp = zielPitch - p.getXRot();
		float sy = Math.abs(dy) < 1.5F ? 0F : Mth.clamp(dy * 0.3F, -maxProTick, maxProTick);
		float sp = Math.abs(dp) < 2F ? 0F : Mth.clamp(dp * 0.2F, -maxProTick * 0.5F, maxProTick * 0.5F);
		p.setYRot(p.getYRot() + sy);
		p.setXRot(Mth.clamp(p.getXRot() + sp, -90F, 90F));
		return Math.abs(dy) < 6F;
	}

	/** Weich zu einem Punkt schauen. */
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
