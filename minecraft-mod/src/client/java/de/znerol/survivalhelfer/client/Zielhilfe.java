package de.znerol.survivalhelfer.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * Dreht deinen Blick weich zu einem Ziel (seit 1.61.0), und zwar in jedem Bild wie eine echte Maus, nicht 20-mal pro Sekunde
 * in Stücken. Fährt weich an, bremst weich ab und schwingt nicht über das Ziel hinaus. Deine eigene Mausbewegung kommt dazu.
 */
public final class Zielhilfe {
	private Zielhilfe() {
	}

	private static float zielYaw;
	private static float zielPitch;
	private static float staerke;
	private static float grenze;
	private static int bis = -1;
	private static float tempoYaw;
	private static float tempoPitch;
	private static long zuletzt;

	/** Ziel für die nächsten Bilder. {@code sekunden}: so schnell soll er da sein, {@code max}: höchstens so viel Grad pro Sekunde. */
	static void ziel(LocalPlayer p, float yaw, float pitch, double sekunden, float max) {
		zielYaw = yaw;
		zielPitch = Mth.clamp(pitch, -90F, 90F);
		staerke = (float) Mth.clamp(4.7 / Math.max(0.05, sekunden), 5, 24);
		grenze = max;
		bis = p.tickCount + 1;
	}

	/** Einmal pro Bild, gleich nach deiner eigenen Mausbewegung. */
	public static void bild(LocalPlayer p) {
		long jetzt = System.nanoTime();
		float dt = Math.min(0.1F, (jetzt - zuletzt) / 1.0E9F);
		zuletzt = jetzt;
		boolean an = bis >= p.tickCount && bis - p.tickCount <= 1;
		if (!an && Math.abs(tempoYaw) < 1F && Math.abs(tempoPitch) < 1F) {
			tempoYaw = 0;
			tempoPitch = 0;
			return;
		}
		float yaw = p.getYRot(), pitch = p.getXRot(), vorherYaw = yaw, vorherPitch = pitch;
		for (float rest = dt; rest > 0; rest -= 0.004F) {
			float h = Math.min(rest, 0.004F);
			if (an) {
				float s = staerke;
				tempoYaw += (s * s * Mth.wrapDegrees(zielYaw - yaw) - 2 * s * tempoYaw) * h;
				tempoPitch += (s * s * (zielPitch - pitch) - 2 * s * tempoPitch) * h;
				float v = (float) Math.sqrt(tempoYaw * tempoYaw + tempoPitch * tempoPitch);
				if (v > grenze) {
					tempoYaw *= grenze / v;
					tempoPitch *= grenze / v;
				}
			} else {
				float b = Math.max(0, 1 - 14 * h); // auslaufen lassen, nicht abrupt stehen bleiben
				tempoYaw *= b;
				tempoPitch *= b;
			}
			yaw += tempoYaw * h;
			pitch = Mth.clamp(pitch + tempoPitch * h, -90F, 90F);
		}
		// Auch den Blick vom letzten Tick mitnehmen, genau wie bei der echten Maus: dann ist es sofort zu sehen
		p.setYRot(yaw);
		p.setXRot(pitch);
		p.yRotO += yaw - vorherYaw;
		p.xRotO = Mth.clamp(p.xRotO + pitch - vorherPitch, -90F, 90F);
	}
}
