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
		mc.setCameraEntity(kamera);
	}

	public static void beenden(Minecraft mc) {
		if (kamera == null) {
			return;
		}
		kamera = null;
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

		double grund = Einstellungen.FREECAM_TEMPO.wert() * 0.2;
		double tempo = taste(mc, mc.options.keySprint) ? grund * 2.5 : grund;
		double yaw = Math.toRadians(kamera.getYRot());
		double sin = Math.sin(yaw);
		double cos = Math.cos(yaw);
		double dx = (-sin * vor + cos * seite) * tempo;
		double dz = (cos * vor + sin * seite) * tempo;
		double dy = hoch * tempo;

		Vec3 pos = kamera.position();
		kamera.setPos(pos.x + dx, pos.y + dy, pos.z + dz);
	}
}
