package de.znerol.survivalhelfer.client;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/**
 * Freelook (seit 1.35.0): Taste halten, dann dreht die Maus nur die Kamera um deine Figur herum (3. Person).
 * Deine Figur schaut und läuft weiter in ihre Richtung. Loslassen: alles wie vorher.
 */
public final class Freelook {
	private static boolean aktiv;
	private static float yaw;
	private static float pitch;
	private static CameraType vorher;

	private Freelook() {
	}

	public static boolean aktiv() {
		return aktiv;
	}

	public static float yaw() {
		return yaw;
	}

	public static float pitch() {
		return pitch;
	}

	/** Mausbewegung (wie Entity.turn). */
	public static void drehen(double dx, double dy) {
		yaw += (float) dx * 0.15F;
		pitch = Mth.clamp(pitch + (float) dy * 0.15F, -90F, 90F);
	}

	/** Jeden Tick: Taste gehalten? */
	static void tick(Minecraft mc, boolean taste) {
		boolean soll = taste && mc.player != null && mc.gui.screen() == null && !Freecam.aktiv() && Erlaubt.hier(mc);
		if (soll && !aktiv) {
			aktiv = true;
			yaw = mc.player.getYRot();
			pitch = mc.player.getXRot();
			vorher = mc.options.getCameraType();
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		} else if (!soll && aktiv) {
			aktiv = false;
			if (vorher != null) {
				mc.options.setCameraType(vorher);
			}
		} else if (aktiv && mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		}
	}
}
