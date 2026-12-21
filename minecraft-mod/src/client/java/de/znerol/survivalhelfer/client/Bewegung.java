package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Bewegungs-Hacks: Auto-Laufen, Jesus, Spider, Speed, Elytra-Fly, Boot-Fly.
 * Nur in der eigenen Welt und auf Servern aus der Liste "Mod-Server" (Erlaubt.hier).
 */
public final class Bewegung {
	private static boolean laufGesetzt;

	private Bewegung() {
	}

	/** Am Anfang jedes Ticks. */
	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		Options o = mc.options;
		boolean erlaubt = p != null && Erlaubt.hier(mc) && !p.isSpectator() && !HelferState.freecam;
		// Auto-Laufen: die Vorwärts-Taste bleibt gedrückt
		if (erlaubt && HelferState.autoLaufen && mc.gui.screen() == null) {
			o.keyUp.setDown(true);
			laufGesetzt = true;
		} else if (laufGesetzt) {
			o.keyUp.setDown(false);
			laufGesetzt = false;
		}
		if (!erlaubt) {
			return;
		}
		Vec3 v = p.getDeltaMovement();
		boolean laeuft = o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown();

		// Boot-Fly: Leertaste hebt das Boot (oder Pferd …) an, Schleichen senkt es
		Entity fahrzeug = p.getVehicle();
		if (HelferState.bootFly && fahrzeug != null && fahrzeug.getControllingPassenger() == p) {
			Vec3 fv = fahrzeug.getDeltaMovement();
			double y = o.keyJump.isDown() ? 0.35 : o.keyShift.isDown() ? -0.35 : 0.04;
			fahrzeug.setDeltaMovement(fv.x, y, fv.z);
			return;
		}
		// Elytra-Fly: mit der Elytra fliegen wie mit Fliegen (Blickrichtung, Leertaste hoch, Schleichen runter)
		if (HelferState.elytraFly && p.isFallFlying()) {
			Vec3 neu = o.keyUp.isDown() ? p.getLookAngle().scale(1.6) : Vec3.ZERO;
			double y = o.keyJump.isDown() ? 0.8 : o.keyShift.isDown() ? -0.8 : neu.y + 0.02;
			p.setDeltaMovement(neu.x, y, neu.z);
			return;
		}
		// Jesus: auf Wasser und Lava laufen (Schleichen = untertauchen)
		if (HelferState.jesus && !o.keyShift.isDown()) {
			if (p.isInWater() || p.isInLava()) {
				// im Wasser: nach oben drücken, bis die Füße an der Oberfläche sind
				p.setDeltaMovement(v.x, Math.max(v.y, 0.12), v.z);
				v = p.getDeltaMovement();
			} else if (v.y < 0 && !p.onGround()) {
				// knapp über dem Wasser: nicht wieder reinfallen (du stehst auf der Oberfläche)
				BlockPos unten = BlockPos.containing(p.getX(), p.getY() - 0.1, p.getZ());
				if (!p.level().getFluidState(unten).isEmpty() && p.level().getFluidState(unten.above()).isEmpty()
						&& p.getY() - unten.getY() < 1.2) {
					p.setDeltaMovement(v.x, 0, v.z);
					p.fallDistance = 0;
					v = p.getDeltaMovement();
				}
			}
		}
		// Spider: Wände hochklettern
		if (HelferState.spider && p.horizontalCollision && o.keyUp.isDown() && !p.onClimbable()) {
			p.setDeltaMovement(v.x, 0.22, v.z);
			v = p.getDeltaMovement();
		}
		// Speed: am Boden schneller laufen
		if (HelferState.speed && p.onGround() && laeuft && !p.isInWater() && !p.isInLava() && !o.keyShift.isDown()) {
			double h = v.horizontalDistance();
			double ziel = p.isSprinting() ? 0.42 : 0.32;
			if (h > 0.01 && h < ziel) {
				double f = ziel / h;
				p.setDeltaMovement(v.x * f, v.y, v.z * f);
			}
		}
	}
}
