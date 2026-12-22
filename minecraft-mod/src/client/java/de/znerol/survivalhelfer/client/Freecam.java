package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;

/**
 * Freecam: Die Kamera löst sich von deiner Figur und fliegt frei herum, auch durch Wände.
 * Deine Figur bleibt stehen. Nur die Kamera bewegt sich, an der Welt ändert sich nichts.
 */
public final class Freecam {
	private static ArmorStand kamera;
	private static net.minecraft.client.CameraType vorherPerspektive;
	private static boolean smartCullVorher;
	private static Vec3 tempoJetzt = Vec3.ZERO;

	private Freecam() {
	}

	public static ArmorStand kamera() {
		return kamera;
	}

	public static boolean aktiv() {
		return kamera != null;
	}

	public static void starten(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || kamera != null) {
			return;
		}
		Vec3 start = player.position();
		kamera = new ArmorStand(mc.level, start.x, start.y, start.z);
		kamera.setInvisible(true);
		kamera.noPhysics = true;
		kamera.snapTo(start.x, start.y, start.z, player.getYRot(), player.getXRot());
		kamera.setOldPosAndRot();
		tempoJetzt = Vec3.ZERO;
		// Immer aus der Ich-Sicht (in F5 wären vorne/hinten und links/rechts vertauscht)
		vorherPerspektive = mc.options.getCameraType();
		mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
		// In Wänden nichts wegschneiden (sonst sieht man in Höhlen und durch Wände fast nichts)
		smartCullVorher = mc.smartCull;
		mc.smartCull = false;
		mc.setCameraEntity(kamera);
	}

	/** Mausrad in der Freecam: Tempo ändern. */
	public static void scrollen(Minecraft mc, double y) {
		Einstellungen.FREECAM_TEMPO.setzen(Einstellungen.FREECAM_TEMPO.wert() + (y > 0 ? 1 : -1));
		if (mc.player != null) {
			mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("Freecam-Tempo: " + Einstellungen.FREECAM_TEMPO.wert()
					+ " (Mausrad, Sprint-Taste = 3x)"));
		}
	}

	public static void beenden(Minecraft mc) {
		if (kamera == null) {
			return;
		}
		kamera = null;
		if (vorherPerspektive != null) {
			mc.options.setCameraType(vorherPerspektive);
			vorherPerspektive = null;
		}
		mc.smartCull = smartCullVorher;
		if (mc.player != null) {
			mc.setCameraEntity(mc.player);
		}
	}

	/** Jeden Tick: Kamera mit W/A/S/D, Leertaste (hoch) und Shift (runter) bewegen. */
	/** Läuft der Hol-Bot, steuert er die Figur: dann zählen für die Kamera nur deine echten Tasten. */
	private static boolean taste(Minecraft mc, net.minecraft.client.KeyMapping k) {
		return HolBot.aktiv() ? HolBot.physisch(mc, k) : k.isDown();
	}

	/** Figur anhalten? Nur ohne Hol-Bot (mit Bot läuft die Figur weiter, und du schaust mit der Kamera zu). */
	public static boolean figurAnhalten() {
		return aktiv() && !HolBot.aktiv();
	}

	public static void tick(Minecraft mc) {
		if (kamera == null) {
			return;
		}
		kamera.setOldPosAndRot();

		double vor = 0;
		double seite = 0;
		double hoch = 0;
		if (taste(mc, mc.options.keyUp)) vor += 1;
		if (taste(mc, mc.options.keyDown)) vor -= 1;
		if (taste(mc, mc.options.keyLeft)) seite += 1;
		if (taste(mc, mc.options.keyRight)) seite -= 1;
		if (taste(mc, mc.options.keyJump)) hoch += 1;
		if (taste(mc, mc.options.keyShift)) hoch -= 1;

		if (!mc.options.getCameraType().isFirstPerson()) {
			mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON); // F5 in der Freecam: zurück
		}
		double grund = Einstellungen.FREECAM_TEMPO.wert() * 0.25;
		double tempo = taste(mc, mc.options.keySprint) ? grund * 3 : grund;
		// Richtung so, wie du gerade schaust (wie im Zuschauermodus)
		double yaw = Math.toRadians(kamera.getYRot());
		double sin = Math.sin(yaw);
		double cos = Math.cos(yaw);
		double laenge = Math.max(1, Math.sqrt(vor * vor + seite * seite));
		Vec3 ziel = new Vec3((-sin * vor + cos * seite) / laenge * tempo, hoch * tempo, (cos * vor + sin * seite) / laenge * tempo);
		// Weich anfahren und abbremsen
		tempoJetzt = tempoJetzt.scale(0.45).add(ziel.scale(0.55));
		if (tempoJetzt.lengthSqr() < 1.0E-4) {
			tempoJetzt = Vec3.ZERO;
		}
		Vec3 pos = kamera.position();
		kamera.setPos(pos.x + tempoJetzt.x, pos.y + tempoJetzt.y, pos.z + tempoJetzt.z);
	}
}
