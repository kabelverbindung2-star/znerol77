package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Boot fahren für den Hol-Bot (seit 1.43.0, Basen-Suche): Wasser in Laufrichtung und ein Boot dabei → Boot aufs
 * Wasser, einsteigen, geradeaus fahren, am Ufer aussteigen, Boot abbauen und aufheben.
 */
final class Boot {
	private enum Schritt { HINGEHEN, SETZEN, EINSTEIGEN, FAHREN, AUSSTEIGEN, ABBAUEN, AUFHEBEN }

	private static boolean laeuft;
	private static Schritt schritt;
	private static float richtung;
	private static int ticks;
	private static int versuche;
	private static int steht;
	private static AbstractBoat boot;

	private Boot() {
	}

	static boolean laeuft() {
		return laeuft;
	}

	static boolean hatBoot(LocalPlayer p) {
		return Werkbank.hat(p, s -> s.is(ItemTags.BOATS) && !s.is(ItemTags.CHEST_BOATS));
	}

	/** Liegt in diese Richtung (3–8 Blöcke) eine Wasserfläche? */
	static boolean wasserVorne(ClientLevel level, LocalPlayer p, float yaw) {
		Vec3 r = Vec3.directionFromRotation(0, yaw);
		int wasser = 0;
		for (int w = 3; w <= 8; w++) {
			BlockPos s = oberflaeche(level, BlockPos.containing(p.position().add(r.scale(w))), p.getBlockY());
			if (s != null && level.getFluidState(s).is(FluidTags.WATER)) {
				wasser++;
			}
		}
		return wasser >= 3;
	}

	/** Oberster nicht-leerer Block in der Spalte um die Höhe y (Wasser zählt). */
	private static BlockPos oberflaeche(ClientLevel level, BlockPos xz, int y) {
		for (int dy = 3; dy >= -5; dy--) {
			BlockPos b = xz.atY(y + dy);
			if (!level.getBlockState(b).isAir()) {
				return b;
			}
		}
		return null;
	}

	static void starten(float yaw) {
		laeuft = true;
		schritt = Schritt.HINGEHEN;
		richtung = yaw;
		ticks = 0;
		versuche = 0;
		steht = 0;
		boot = null;
		HolBot.melden("Da ist Wasser. Ich nehme das Boot.", false);
	}

	private static int pruefen;

	/**
	 * Für lange Reisen des Hol-Bots: Liegt zwischen ihm und dem Ziel viel Wasser und hat er ein Boot, fährt er. true = das
	 * Boot steuert gerade, sonst nichts tun.
	 */
	static boolean reise(Minecraft mc, LocalPlayer p, double x, double z) {
		double weit = Math.hypot(x - p.getX(), z - p.getZ());
		float yaw = (float) Math.toDegrees(Math.atan2(-(x - p.getX()), z - p.getZ()));
		if (laeuft) {
			if (schritt == Schritt.FAHREN) {
				richtung = yaw;
				if (weit < 30) {
					HolBot.tastenLos(mc);
					schritt = Schritt.AUSSTEIGEN;
					ticks = 0;
				}
			}
			tick(mc, p);
			return true;
		}
		if (p.getVehicle() instanceof AbstractBoat) {
			weiterfahren(yaw);
			return true;
		}
		if (++pruefen % 20 != 0 || weit < 80 || !hatBoot(p) || !p.onGround() && !p.isInWater() || p.isUnderWater()
				|| !p.level().canSeeSky(p.blockPosition())) {
			return false;
		}
		Vec3 r = Vec3.directionFromRotation(0, yaw);
		int wasser = 0;
		for (int w = 3; w <= 48; w += 3) {
			BlockPos s = oberflaeche(mc.level, BlockPos.containing(p.position().add(r.scale(w))), p.getBlockY());
			if (s != null && mc.level.getFluidState(s).is(FluidTags.WATER)) {
				wasser++;
			}
		}
		if (wasser < 13 || !wasserVorne(mc.level, p, yaw)) {
			return false;
		}
		Reise.stopp();
		starten(yaw);
		return true;
	}

	static void abbrechen(Minecraft mc) {
		laeuft = false;
		HolBot.tastenLos(mc);
	}

	/** Sitzt im Boot, ohne dass die Boot-Fahrt läuft (z. B. aus Versehen eingestiegen): weiterfahren bis ans Ufer. */
	static void weiterfahren(float yaw) {
		starten(yaw);
		schritt = Schritt.FAHREN;
	}

	private static Schritt vorher;

	static void tick(Minecraft mc, LocalPlayer p) {
		ClientLevel level = mc.level;
		ticks++;
		if (schritt != vorher && Boolean.getBoolean("holbot.debug")) {
			System.out.println("BOOT " + schritt + " fahrzeug=" + p.getVehicle());
		}
		vorher = schritt;
		if (ticks > 20 * 60 * 5 && schritt != Schritt.FAHREN || ticks > 20 * 60 * 15) {
			ende(mc, "Mit dem Boot klappt es gerade nicht.");
			return;
		}
		switch (schritt) {
			case HINGEHEN -> {
				// bis ans Wasser laufen (das Wasser muss in Reichweite sein)
				BlockPos w = wasserInReichweite(level, p);
				if (w != null) {
					HolBot.tastenLos(mc);
					schritt = Schritt.SETZEN;
					ticks = 0;
					return;
				}
				Mensch.drehen(p, richtung, 20F, 10F);
				mc.options.keyUp.setDown(true);
				mc.options.keyJump.setDown(p.horizontalCollision);
				if (ticks > 200) {
					ende(mc, "Ich komme nicht ans Wasser.");
				}
			}
			case SETZEN -> {
				BlockPos w = wasserInReichweite(level, p);
				if (w == null) {
					schritt = Schritt.HINGEHEN;
					return;
				}
				if (!HolBot.nimm(p, s -> s.is(ItemTags.BOATS) && !s.is(ItemTags.CHEST_BOATS))) {
					if (!hatBoot(p)) {
						ende(mc, "Ich habe kein Boot mehr.");
					}
					return;
				}
				Vec3 ziel = Vec3.atCenterOf(w).add(0, 0.4, 0);
				Vec3 auge = p.getEyePosition();
				double dx = ziel.x - auge.x, dy = ziel.y - auge.y, dz = ziel.z - auge.z;
				float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
				float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
				if (Mensch.drehen(p, yaw, pitch, 12F) && ticks % 8 == 0) {
					mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
					schritt = Schritt.EINSTEIGEN;
					ticks = 0;
				}
			}
			case EINSTEIGEN -> {
				if (p.getVehicle() instanceof AbstractBoat b) {
					boot = b;
					schritt = Schritt.FAHREN;
					ticks = 0;
					return;
				}
				AbstractBoat b = naechstesBoot(level, p);
				if (b == null) {
					if (ticks > 30) {
						schritt = Schritt.SETZEN; // nicht gesetzt: nochmal
						ticks = 0;
						if (++versuche > 4) {
							ende(mc, "Das Boot will nicht aufs Wasser.");
						}
					}
					return;
				}
				Vec3 auge = p.getEyePosition();
				Vec3 m = b.position();
				double dx = m.x - auge.x, dy = m.y + 0.3 - auge.y, dz = m.z - auge.z;
				if (Mensch.drehen(p, (float) Math.toDegrees(Math.atan2(-dx, dz)),
						(float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))), 15F) && ticks % 6 == 0) {
					mc.gameMode.interact(p, b, new EntityHitResult(b), InteractionHand.MAIN_HAND);
				}
				if (ticks > 100) {
					ende(mc, "Ich komme nicht ins Boot.");
				}
			}
			case FAHREN -> {
				if (!(p.getVehicle() instanceof AbstractBoat b)) {
					schritt = Schritt.ABBAUEN;
					ticks = 0;
					return;
				}
				boot = b;
				float diff = Mth.wrapDegrees(richtung - b.getYRot());
				mc.options.keyLeft.setDown(diff < -6);
				mc.options.keyRight.setDown(diff > 6);
				mc.options.keyUp.setDown(Math.abs(diff) < 60);
				Mensch.drehenWeich(p, richtung, 15F, 6F);
				HolBot.obenText(p, "fährt Boot", net.minecraft.ChatFormatting.AQUA);
				// Ufer voraus?
				Vec3 vorne = b.position().add(Vec3.directionFromRotation(0, b.getYRot()).scale(2.2));
				BlockPos v = BlockPos.containing(vorne.x, b.getY() + 0.3, vorne.z);
				boolean ufer = !level.getBlockState(v).getCollisionShape(level, v).isEmpty() && !level.getFluidState(v).is(FluidTags.WATER);
				double tempo = b.getDeltaMovement().horizontalDistance();
				steht = tempo < 0.03 ? steht + 1 : 0;
				if (ufer || steht > 60) {
					HolBot.tastenLos(mc);
					schritt = Schritt.AUSSTEIGEN;
					ticks = 0;
				}
			}
			case AUSSTEIGEN -> {
				mc.options.keyShift.setDown(p.getVehicle() != null && ticks % 10 < 5); // Shift-Stöße, bis er draußen ist
				if (p.getVehicle() == null && ticks > 4) {
					mc.options.keyShift.setDown(false);
					// ein Stück ans Ufer springen
					Mensch.drehen(p, richtung, 0F, 20F);
					mc.options.keyUp.setDown(ticks < 14);
					mc.options.keyJump.setDown(ticks < 14);
					if (ticks > 16) {
						HolBot.tastenLos(mc);
						schritt = Schritt.ABBAUEN;
						ticks = 0;
					}
				}
				if (ticks > 100) {
					schritt = Schritt.ABBAUEN;
					ticks = 0;
				}
			}
			case ABBAUEN -> {
				if (p.getVehicle() != null) {
					schritt = Schritt.AUSSTEIGEN;
					ticks = 0;
					return;
				}
				if (boot == null || boot.isRemoved() || boot.distanceTo(p) > 6) {
					schritt = Schritt.AUFHEBEN;
					ticks = 0;
					return;
				}
				Vec3 auge = p.getEyePosition();
				Vec3 m = boot.position();
				double dx = m.x - auge.x, dy = m.y + 0.3 - auge.y, dz = m.z - auge.z;
				if (Mensch.drehen(p, (float) Math.toDegrees(Math.atan2(-dx, dz)),
						(float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))), 15F) && ticks % 5 == 0) {
					mc.gameMode.attack(p, boot);
					p.swing(InteractionHand.MAIN_HAND);
				}
				if (ticks > 120) {
					schritt = Schritt.AUFHEBEN;
					ticks = 0;
				}
			}
			case AUFHEBEN -> {
				// zum Boot-Item laufen (liegt meist direkt daneben)
				ItemEntity item = null;
				for (Entity e : level.getEntities(p, p.getBoundingBox().inflate(6))) {
					if (e instanceof ItemEntity i && i.getItem().is(ItemTags.BOATS) && (item == null || i.distanceTo(p) < item.distanceTo(p))) {
						item = i;
					}
				}
				if (item == null || ticks > 80) {
					ende(mc, null);
					return;
				}
				double dx = item.getX() - p.getX(), dz = item.getZ() - p.getZ();
				Mensch.drehen(p, (float) Math.toDegrees(Math.atan2(-dx, dz)), 30F, 15F);
				mc.options.keyUp.setDown(true);
				mc.options.keyJump.setDown(p.horizontalCollision || p.isInWater());
			}
		}
	}

	private static void ende(Minecraft mc, String text) {
		laeuft = false;
		HolBot.tastenLos(mc);
		if (text != null) {
			HolBot.melden(text, false);
		}
	}

	private static BlockPos wasserInReichweite(ClientLevel level, LocalPlayer p) {
		Vec3 r = Vec3.directionFromRotation(0, richtung);
		for (double w = 3.5; w >= 1; w -= 0.5) { // lieber weiter draußen (Platz fürs Boot)
			BlockPos s = oberflaeche(level, BlockPos.containing(p.position().add(r.scale(w))), p.getBlockY());
			if (s != null && level.getFluidState(s).is(FluidTags.WATER) && level.getBlockState(s.above()).isAir() && rundumWasser(level, s)
					&& Vec3.atCenterOf(s).distanceTo(p.getEyePosition()) < 4.3) {
				return s;
			}
		}
		return null;
	}

	/** Das Boot ist breiter als ein Block: die 4 Nachbarn müssen auch Wasser sein (sonst passt es nicht hin). */
	private static boolean rundumWasser(ClientLevel level, BlockPos s) {
		for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			BlockPos n = s.relative(d);
			if (!level.getFluidState(n).is(FluidTags.WATER) || !level.getBlockState(n.above()).isAir()) {
				return false;
			}
		}
		return true;
	}

	private static AbstractBoat naechstesBoot(ClientLevel level, LocalPlayer p) {
		AbstractBoat best = null;
		for (Entity e : level.getEntities(p, p.getBoundingBox().inflate(5))) {
			if (e instanceof AbstractBoat b && b.getPassengers().isEmpty() && (best == null || b.distanceTo(p) < best.distanceTo(p))) {
				best = b;
			}
		}
		return best;
	}
}
