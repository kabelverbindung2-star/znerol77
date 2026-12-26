package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Bewegungs-Hacks: Auto-Laufen, Jesus, Spider, Speed, Elytra-Fly, Boot-Fly,
 * Safe-Walk, Parkour, Schnell-Klettern, Reichweite.
 * Nur in der eigenen Welt und auf Servern aus der Liste "Mod-Server" (Erlaubt.hier).
 */
public final class Bewegung {
	/** Reichweite: Schläge (in Zehnteln). Der Server lässt höchstens 6 zu. Kein Rückstoß: so viel Prozent bleiben. */
	public static final Einstellungen.Zahl REICHWEITE = new Einstellungen.Zahl("reichweite", 31, 60, 40);
	public static final Einstellungen.Zahl RUECKSTOSS = new Einstellungen.Zahl("rueckstoss", 0, 100, 0);

	private static boolean laufGesetzt;

	private Bewegung() {
	}

	private static boolean ich(net.minecraft.world.entity.player.Player p) {
		Minecraft mc = Minecraft.getInstance();
		return p == mc.player && Erlaubt.hier(mc);
	}

	/** Safe-Walk und Scaffold: an der Kante stehen bleiben (wie beim Schleichen, nur ohne langsam zu sein). */
	public static boolean anKanteHalten(net.minecraft.world.entity.player.Player p) {
		return (HelferState.safeWalk || HelferState.scaffold) && ich(p) && (HelferState.safeWalk || Geruest.haelt((LocalPlayer) p));
	}

	public static double reichweite(net.minecraft.world.entity.player.Player p, double normal, boolean schlag) {
		if (!HelferState.reichweite || !ich(p)) {
			return normal;
		}
		return schlag ? Math.max(normal, REICHWEITE.wert() / 10.0) : normal + 1; // Blöcke: mehr als 1 weiter nimmt der Server nicht an
	}

	/** Kein Rückstoß: wie viel vom Stoß übrig bleibt (1 = normal). */
	public static double stoss() {
		if (HelferState.botVoll && Erlaubt.hier(Minecraft.getInstance())) {
			return 0;
		}
		return HelferState.keinRueckstoss && Erlaubt.hier(Minecraft.getInstance()) ? RUECKSTOSS.wert() / 100.0 : 1;
	}

	/** No-Slow: beim Essen, Blocken und Bogenspannen normal laufen. */
	public static boolean nichtBremsen() {
		return HelferState.noSlow && Erlaubt.hier(Minecraft.getInstance());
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
		// Schnell-Klettern: Leitern und Ranken doppelt so schnell hoch
		if (HelferState.schnellKlettern && p.onClimbable() && (p.horizontalCollision && o.keyUp.isDown() || o.keyJump.isDown())) {
			p.setDeltaMovement(v.x, 0.42, v.z);
			v = p.getDeltaMovement();
		}
		// Parkour: genau an der Kante abspringen
		if (HelferState.parkour && !HelferState.scaffold && p.onGround() && laeuft && !o.keyShift.isDown() && !o.keyJump.isDown() && v.horizontalDistance() > 0.05
				&& p.level().noCollision(p, p.getBoundingBox().move(v.x, -0.6, v.z).deflate(0.01, 0, 0.01))) {
			p.jumpFromGround();
			v = p.getDeltaMovement();
		}
		// Speed: am Boden schneller laufen
		if ((HelferState.speed || HelferState.botVoll && !Reise.brueckt(p) && !HolBot.haengtUeber(p)) && p.onGround() && laeuft && !p.isInWater() && !p.isInLava() && !o.keyShift.isDown()) {
			double h = v.horizontalDistance();
			double ziel = HelferState.botVoll && p.isSprinting() ? 0.55 : p.isSprinting() ? 0.42 : 0.32;
			if (h > 0.01 && h < ziel) {
				double f = ziel / h;
				p.setDeltaMovement(v.x * f, v.y, v.z * f);
			}
		}
	}
}
