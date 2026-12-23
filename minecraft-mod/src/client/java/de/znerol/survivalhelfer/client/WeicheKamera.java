package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * Weiche Kamera beim Hol-Bot (seit 1.53.0): Der Bot dreht den Kopf nur in jedem Tick, also 20-mal pro Sekunde. Das Bild hat
 * viel mehr Bilder, dadurch ruckelte die Sicht. Hier folgt die Kamera in jedem Bild weich nach, wie bei einer echten Maus.
 * Nur das Bild ändert sich, der Bot selbst schaut und zielt genau wie vorher.
 */
public final class WeicheKamera {
	private static float yaw;
	private static float pitch;
	private static float tempoYaw;
	private static float tempoPitch;
	private static long zuletzt;
	private static boolean da;

	private WeicheKamera() {
	}

	/** Einmal pro Bild. true = {@link #yaw()} und {@link #pitch()} benutzen. */
	public static boolean bild(float teil) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null || !HolBot.steuert() || p.isPassenger()) {
			da = false;
			return false;
		}
		float zielYaw = Mth.rotLerp(teil, p.yRotO, p.getYRot());
		float zielPitch = Mth.lerp(teil, p.xRotO, p.getXRot());
		long jetzt = System.nanoTime();
		float dt = Math.min(0.1F, (jetzt - zuletzt) / 1.0E9F);
		zuletzt = jetzt;
		if (!da) {
			da = true;
			yaw = p.getYRot();
			pitch = p.getXRot();
			tempoYaw = 0;
			tempoPitch = 0;
			return true;
		}
		// Gedämpfte Feder ohne Überschwingen: fährt weich an und bremst weich ab
		float s = 24F;
		for (float rest = dt; rest > 0; rest -= 0.004F) {
			float h = Math.min(rest, 0.004F);
			float dy = Mth.wrapDegrees(zielYaw - yaw);
			tempoYaw += (s * s * dy - 2 * s * tempoYaw) * h;
			tempoPitch += (s * s * (zielPitch - pitch) - 2 * s * tempoPitch) * h;
			yaw += tempoYaw * h;
			pitch += tempoPitch * h;
		}
		pitch = Mth.clamp(pitch, -90F, 90F);
		return true;
	}

	public static float yaw() {
		return yaw;
	}

	public static float pitch() {
		return pitch;
	}
}
