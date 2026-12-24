package de.znerol.survivalhelfer.client;

import java.util.function.Predicate;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Der Hol-Bot fliegt weite Strecken mit der Elytra: Elytra anziehen, abspringen, mit Raketen steigen, weit gleiten, flach landen und den
 * Brustpanzer wieder anziehen. Nur in der Oberwelt, nur mit Raketen und nur, wenn du es ihm nicht verboten hast ("!hol keine Elytra").
 */
final class Flug {
	private enum Teil {
		AUS, ANZIEHEN, ABSPRUNG, FLUG, UMZIEHEN
	}

	/** So weit muss das Ziel weg sein, damit es sich lohnt. */
	static final double LOHNT = 150;

	private static Teil teil = Teil.AUS;
	private static double zielX, zielZ;
	private static int ticks, seitRakete, ausweichen, sperre;
	private static boolean steigt, landet, umgelenkt;
	private static int steht;
	/** Er hat für den Flug seinen Brustpanzer ausgezogen. */
	private static boolean getauscht;
	private static float seite, startYaw;

	private Flug() {
	}

	private static boolean elytra(ItemStack s) {
		return s.has(DataComponents.GLIDER) && s.getMaxDamage() - s.getDamageValue() > 60;
	}

	private static boolean panzer(ItemStack s) {
		var e = s.get(DataComponents.EQUIPPABLE);
		return e != null && e.slot() == EquipmentSlot.CHEST && !s.has(DataComponents.GLIDER);
	}

	/** Raketen ohne Sterne (mit Sternen tun sie beim Fliegen weh). */
	private static boolean rakete(ItemStack s) {
		var f = s.get(DataComponents.FIREWORKS);
		return s.is(Items.FIREWORK_ROCKET) && (f == null || f.explosions().isEmpty());
	}

	private static int raketen(LocalPlayer p) {
		int n = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			n += rakete(s) ? s.getCount() : 0;
		}
		return n;
	}

	static boolean moeglich(LocalPlayer p) {
		return sperre <= p.tickCount && !Regeln.gilt(Regeln.KEINE_ELYTRA) && p.level().dimension() == Level.OVERWORLD && !p.isPassenger()
				&& (elytra(p.getItemBySlot(EquipmentSlot.CHEST)) || Werkbank.hat(p, Flug::elytra)) && raketen(p) >= 4;
	}

	/** Wie weit er am Stück in eine neue Gegend geht: mit Elytra viel weiter. */
	static double weite(LocalPlayer p, double zuFuss) {
		return moeglich(p) ? 420 : zuFuss;
	}

	static boolean laeuft() {
		return teil != Teil.AUS;
	}

	/** Lohnt sich das Fliegen dorthin, und kann er hier starten? Dann geht es los. */
	static boolean starten(LocalPlayer p, double x, double z) {
		if (laeuft() || !p.onGround() || p.isInWater() || Math.hypot(x - p.getX(), z - p.getZ()) < LOHNT || p.getHealth() < 10 || !moeglich(p)
				|| p.getY() < p.level().getHeight(Heightmap.Types.MOTION_BLOCKING, p.getBlockX(), p.getBlockZ())) {
			return false;
		}
		float hin = (float) Math.toDegrees(Math.atan2(-(x - p.getX()), z - p.getZ()));
		startYaw = Float.NaN;
		for (int d : new int[] {0, 30, -30, 60, -60, 90, -90, 135, -135, 180}) {
			if (luftFrei(p, hin + d)) {
				startYaw = hin + d;
				break;
			}
		}
		if (Float.isNaN(startYaw)) {
			return false; // überall Äste oder Wände: erst ein Stück weiter
		}
		sperre = 0;
		zielX = x;
		zielZ = z;
		ticks = 0;
		ausweichen = 0;
		landet = false;
		umgelenkt = false;
		steigt = true;
		teil = Teil.ANZIEHEN;
		return true;
	}

	/** Neuer Auftrag, während er noch in der Luft ist: erst sicher landen. */
	static void landen() {
		if (teil == Teil.FLUG) {
			landet = true;
		} else if (teil != Teil.UMZIEHEN) {
			teil = Teil.AUS;
		}
	}

	/** Kommt er in diese Richtung steil nach oben weg, ohne an Ästen hängen zu bleiben? */
	private static boolean luftFrei(LocalPlayer p, float yaw) {
		Vec3 vor = Vec3.directionFromRotation(0, yaw), quer = new Vec3(-vor.z, 0, vor.x).scale(0.7);
		Vec3 ab = p.position().add(vor.scale(1.5)).add(0, 1.2, 0), hoch = Vec3.directionFromRotation(-48, yaw).scale(34);
		for (int k = -1; k <= 1; k++) {
			Vec3 von = ab.add(quer.scale(k));
			for (double y : new double[] {0, 1.5}) {
				if (p.level().clip(new ClipContext(p.position().add(0, 1, 0), von.add(0, y, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p))
						.getType() != HitResult.Type.MISS || p.level().clip(new ClipContext(von.add(0, y, 0), von.add(0, y, 0).add(hoch),
						ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) {
					return false;
				}
			}
		}
		return true;
	}

	/** Sofort aufhören zu steuern (Stopp, neuer Auftrag). */
	static void stopp() {
		teil = Teil.AUS;
	}

	private static void ende(Minecraft mc, LocalPlayer p) {
		HolBot.tastenLos(mc);
		teil = getauscht && (p.onGround() || p.isInWater()) ? Teil.UMZIEHEN : Teil.AUS;
		ticks = 0;
		sperre = p.tickCount + 200; // danach erst ein Stück laufen
		if (umgelenkt) {
			Reise.stopp();
		} else {
			Reise.neuPlanen();
		}
	}

	/** In die Hand nehmen und benutzen. true = gemacht. */
	private static boolean benutzen(Minecraft mc, LocalPlayer p, Predicate<ItemStack> was) {
		int platz = Werkbank.leisteMit(p, was);
		if (platz < 0) {
			Griff.schnellNehmen(mc, p, was);
			return false;
		}
		if (p.getInventory().getSelectedSlot() != platz) {
			p.getInventory().setSelectedSlot(platz);
			return false;
		}
		mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
		return true;
	}

	/** Der Bot ist fertig, der Brustpanzer aber noch aus (z. B. im Wasser gelandet): schnell wieder anziehen. */
	static void nachher(Minecraft mc, LocalPlayer p) {
		if (!getauscht || !p.isAlive() || p.isFallFlying() || !p.onGround() && !p.isInWater() || mc.gui.screen() != null || p.tickCount % 5 != 0) {
			return;
		}
		if (panzer(p.getItemBySlot(EquipmentSlot.CHEST)) || !Werkbank.hat(p, Flug::panzer)) {
			getauscht = false;
			return;
		}
		benutzen(mc, p, Flug::panzer);
	}

	/** Ein Tick Fliegen. false = er fliegt nicht (mehr), alles andere darf weitermachen. */
	static boolean tick(Minecraft mc, LocalPlayer p) {
		if (teil == Teil.AUS) {
			// Wurde das Umziehen gestört (Kampf …): später nachholen
			if (!getauscht || p.tickCount % 40 != 0 || !p.onGround() && !p.isInWater() || p.hurtTime > 0 || mc.gui.screen() != null) {
				return false;
			}
			if (panzer(p.getItemBySlot(EquipmentSlot.CHEST)) || !Werkbank.hat(p, Flug::panzer)) {
				getauscht = false;
				return false;
			}
			teil = Teil.UMZIEHEN;
			ticks = 0;
		}
		if (teil != Teil.UMZIEHEN && p.isInWater() || p.isInLava() || p.isPassenger()) {
			ende(mc, p);
			return false;
		}
		ticks++;
		seitRakete++;
		HolBot.tastenLos(mc);
		mc.options.keyShift.setDown(false);
		switch (teil) {
			case ANZIEHEN, UMZIEHEN -> {
				if (!p.onGround() && !p.isInWater()) { // nie in der Luft umziehen; rutscht er irgendwo runter, Flügel wieder auf
					if (p.fallDistance > 2 && elytra(p.getItemBySlot(EquipmentSlot.CHEST))) {
						teil = Teil.FLUG;
						landet = true;
					}
					return true;
				}
				Predicate<ItemStack> was = teil == Teil.ANZIEHEN ? Flug::elytra : Flug::panzer;
				if (was.test(p.getItemBySlot(EquipmentSlot.CHEST))) {
					teil = teil == Teil.ANZIEHEN ? Teil.ABSPRUNG : Teil.AUS;
					ticks = 0;
				} else if (ticks > 60 || p.hurtTime > 0) {
					teil = Teil.AUS;
					sperre = p.tickCount + 1200;
				} else if (ticks % 5 == 4) {
					getauscht |= teil == Teil.ANZIEHEN && panzer(p.getItemBySlot(EquipmentSlot.CHEST));
					benutzen(mc, p, was);
				}
			}
			case ABSPRUNG -> absprung(mc, p);
			case FLUG -> fliegen(mc, p, (ClientLevel) p.level());
			default -> {
			}
		}
		return true;
	}

	private static float kurs(LocalPlayer p) {
		return (float) Math.toDegrees(Math.atan2(-(zielX - p.getX()), zielZ - p.getZ()));
	}

	private static void absprung(Minecraft mc, LocalPlayer p) {
		if (p.isFallFlying()) {
			teil = Teil.FLUG;
			ticks = 0;
			seitRakete = 99;
			return;
		}
		if (ticks > 80) {
			ende(mc, p);
			sperre = p.tickCount + 1200;
			return;
		}
		Mensch.drehen(p, startYaw, -50, 25);
		if (Werkbank.leisteMit(p, Flug::rakete) < 0) {
			Griff.schnellNehmen(mc, p, Flug::rakete);
		}
		if (p.onGround()) {
			mc.options.keyJump.setDown(ticks > 8);
		} else { // oben im Sprung nochmal drücken: Flügel auf
			mc.options.keyJump.setDown(p.getDeltaMovement().y < 0 && ticks % 2 == 0);
		}
	}

	private static int boden(ClientLevel level, double x, double z) {
		int bx = Mth.floor(x), bz = Mth.floor(z);
		int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
		return h > level.getMinY() + 1 ? h : level.getSeaLevel() + 15; // noch nicht geladen: lieber etwas zu hoch schätzen
	}

	private static void fliegen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (p.onGround()) { // erst wenn er wirklich steht (nicht nur eine Baumkrone oder einen Hang streift)
			if (++steht > 10) {
				ende(mc, p);
			}
			return;
		}
		steht = 0;
		if (!p.isFallFlying()) { // Flügel zu (z. B. hast du kurz gesteuert): wieder aufmachen
			mc.options.keyJump.setDown(ticks % 2 == 0);
			return;
		}
		Vec3 v = p.getDeltaMovement();
		double tempo = v.horizontalDistance();
		double dx = zielX - p.getX(), dz = zielZ - p.getZ();
		double weit = Math.hypot(dx, dz);
		float yaw = kurs(p);
		int unten = boden(level, p.getX(), p.getZ());
		int vorn = unten, nah = unten;
		for (int i = 6; i <= 90; i += 6) {
			vorn = Math.max(vorn, boden(level, p.getX() + dx / weit * i, p.getZ() + dz / weit * i));
			nah = i <= 36 ? vorn : nah;
		}
		double hoehe = p.getY() - unten;
		// Unterwegs etwas zu essen gesehen: dort landen
		if (Essen.an && !landet && ticks % 40 == 0) {
			Notizen.Ort o = Notizen.naechster(mc, p, 140, Essen::passt);
			if (o != null) {
				zielX = o.x;
				zielZ = o.z;
				umgelenkt = true;
			}
		}
		if (!landet && weit < Math.max(110, hoehe * 4.2 + 40)) {
			landet = true;
		}
		float pitch;
		boolean schub = false;
		if (!landet) {
			double oben = Math.min(vorn + 25 + Math.min(85, weit / 9), 300);
			if (p.getY() < vorn + 22 || tempo < 0.5 && v.y < -0.4) {
				steigt = true;
			} else if (p.getY() > oben) {
				steigt = false;
			}
			pitch = steigt ? ticks < 30 ? -65 : -42 : 3;
			schub = steigt && seitRakete > 24;
			if (steigt && seitRakete > 45 && raketen(p) == 0) {
				landet = true; // keine Raketen mehr: hier runter
			}
		} else {
			double ueber = Math.min(hoehe, p.getY() - nah); // auch über den Hang oder die Bäume gleich vor ihm
			// Steil runter, kurz vor dem Boden abfangen, langsam werden und flach aufsetzen
			if (ueber > 12 - v.y * 8) {
				pitch = weit > hoehe * 2.5 ? 22 : 45;
			} else if (tempo > 0.75) {
				pitch = ueber < 2 ? -40 : -28;
			} else {
				pitch = (float) Mth.clamp(15 + (v.y + 0.35) * 120, -30, 40);
			}
			if (hoehe < 8 && level.getFluidState(new BlockPos(p.getBlockX(), unten - 1, p.getBlockZ())).is(FluidTags.LAVA)) {
				pitch = -35;
				schub = seitRakete > 24;
			}
		}
		// Berg, Baum oder Haus voraus: hochziehen und zur freien Seite drehen
		if (ausweichen > 0) {
			ausweichen--;
			yaw = p.getYRot() + seite;
			pitch = Math.min(pitch, landet ? -15 : -50);
		} else if (tempo > 0.35 && trifft(p, v, 0, 26)) {
			boolean links = trifft(p, v, -50, 30), rechts = trifft(p, v, 50, 30);
			seite = links == rechts ? Mth.wrapDegrees(yaw - p.getYRot()) < 0 ? -30 : 30 : links ? 30 : -30;
			ausweichen = 12;
			schub = !landet && seitRakete > 12;
		}
		if (!landet && ticks < 24) {
			yaw = startYaw;
		}
		Mensch.drehen(p, yaw, pitch, landet ? 14 : 10);
		if (schub && p.getXRot() < -15) {
			if (benutzen(mc, p, Flug::rakete)) {
				seitRakete = 0;
			}
		}
		if (Boolean.getBoolean("holbot.debug") && ticks % 20 == 0) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE flug weit={} hoehe={} vorn={} tempo={} vy={} steigt={} landet={} raketen={}", (int) weit,
					(int) hoehe, vorn, String.format("%.2f", tempo), String.format("%.2f", v.y), steigt, landet, raketen(p));
		}
	}

	/** Ist in Flugrichtung (um so viel Grad gedreht) in den nächsten Ticks etwas im Weg? */
	private static boolean trifft(LocalPlayer p, Vec3 v, float dreh, double ticksVoraus) {
		Vec3 von = p.position().add(0, 0.3, 0);
		Vec3 r = new Vec3(v.x, Math.max(v.y, -0.05), v.z).yRot((float) -Math.toRadians(dreh)).scale(ticksVoraus);
		return p.level().clip(new ClipContext(von, von.add(r), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS;
	}

	static String was() {
		return switch (teil) {
			case ANZIEHEN -> "zieht die Elytra an";
			case UMZIEHEN -> "zieht den Brustpanzer wieder an";
			default -> landet ? "landet" : "fliegt";
		};
	}
}
