package de.znerol.survivalhelfer.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Mace-Helfer (seit 1.37.0, stark überarbeitet in 1.38.0).
 *
 * <ul>
 * <li>Fällst du mit dem Streitkolben (in der Hand oder in der Leiste), dreht er deinen Blick weich zum Gegner unter dir:
 * mit Beschleunigen und Abbremsen wie eine echte Maus, leichtem Zittern und einem Zielpunkt, der langsam wandert.</li>
 * <li>Er rechnet voraus, wo der Gegner sein wird, wenn du unten ankommst (aus seiner Bewegung der letzten Ticks).</li>
 * <li>Er haut genau dann, wenn der Gegner im Fadenkreuz und in Reichweite ist, und nimmt dafür den Streitkolben.</li>
 * <li>Elytra-Mace: Im Gleitflug steil über dem Gegner zieht er kurz vor dem Ziel den Brustpanzer aus der Leiste an
 * (Elytra aus), denn nur ohne Gleitflug gibt es den Sturz-Schlag. Nach dem Schlag zieht er die Elytra wieder an.</li>
 * </ul>
 * Er hilft nur bei Gegnern, die schon ungefähr vor dir sind (Stärke bestimmt wie weit); sonst macht er nichts.
 */
final class MaceHelfer {
	private static LivingEntity ziel;
	private static Vec3 zielAlt;
	private static Vec3 zielTempo = Vec3.ZERO;
	private static int warten = -1;
	private static double wackelX;
	private static double wackelY;
	private static float drehYaw;
	private static float drehPitch;
	/** Elytra-Wechsel: 0 nichts, 1 Brustpanzer angezogen (gleich Streitkolben nehmen), 2 nach dem Schlag: Elytra wieder an. */
	private static int wechsel;
	private static int wechselWarten;
	private static int maceSlotVorher = -1;
	/** Nach einem Wind-Charge-Wurf kurz nicht zielen (sonst kann man nicht nach unten schauen und werfen). */
	private static int windPause;

	private MaceHelfer() {
	}

	static void tick(Minecraft mc, LocalPlayer p) {
		if (wechselSchritt(mc, p)) {
			return;
		}
		int maceSlot = slot(p, s -> s.is(Items.MACE));
		// Wind Charge in der Hand und Rechtsklick (oder gerade geworfen): nicht zielen, du schaust selbst
		boolean wind = p.getMainHandItem().is(Items.WIND_CHARGE) || p.getOffhandItem().is(Items.WIND_CHARGE);
		if (wind && mc.options.keyUse.isDown()) {
			windPause = 15;
		}
		if (windPause > 0) {
			windPause--;
		}
		boolean gleitet = p.isFallFlying();
		boolean faellt = !p.onGround() && !p.isInWater() && !p.onClimbable()
				&& (gleitet ? p.getDeltaMovement().y < -0.4 : p.getDeltaMovement().y < -0.2 && p.fallDistance > 1.5);
		if (!faellt || maceSlot < 0) {
			if (maceSlot >= 0 && !p.onGround() && !p.isInWater() && p.getDeltaMovement().y > -0.2 && !gleitet) {
				status(mc, p, "wartet, bis du fällst");
			}
			zielVergessen();
			drehYaw *= 0.5F;
			drehPitch *= 0.5F;
			return;
		}
		int staerke = Einstellungen.MACE_STAERKE.wert(); // 1 ganz leicht … 5 stark
		int modus = Einstellungen.MACE_MODUS.wert(); // 0 zielen + hauen, 1 nur zielen, 2 nur hauen
		double sichtWinkel = 8 + staerke * 10; // nur Gegner, die schon fast vor dir sind (18–58 Grad); sonst nichts
		if (ziel == null || !passt(p, ziel, sichtWinkel + 20) || daneben(p, ziel) > erlaubt(p, ziel) + 2) {
			LivingEntity neu = finden(mc, p, sichtWinkel);
			if (neu != ziel) {
				zielVergessen();
				ziel = neu;
				// Reaktionszeit, bevor er auf einen neuen Gegner reagiert (wie ein Mensch, der ihn erst bemerkt)
				warten = -1;
				drehYaw *= 0.3F;
				drehPitch *= 0.3F;
			}
			if (ziel == null) {
				status(mc, p, warumKeiner(mc, p, sichtWinkel));
				return;
			}
		}
		// Wie schnell bewegt sich der Gegner? (geglättet; bei anderen Spielern ist getDeltaMovement auf deinem PC oft 0)
		Vec3 jetzt = ziel.position();
		if (zielAlt != null) {
			zielTempo = zielTempo.scale(0.6).add(jetzt.subtract(zielAlt).scale(0.4));
		}
		zielAlt = jetzt;

		// Wann bist du unten? Daraus: wo ist der Gegner dann?
		double hoehe = p.getEyePosition().y - (ziel.getY() + ziel.getBbHeight() * 0.6);
		double fallTempo = Math.max(0.4, -p.getDeltaMovement().y);
		double ticksBisUnten = Mth.clamp(hoehe / (fallTempo + 0.04 * Math.min(hoehe / fallTempo, 10)), 0, 15);
		Vec3 vorher = new Vec3(zielTempo.x, Math.max(0, zielTempo.y) * 0.5, zielTempo.z).scale(ticksBisUnten * 0.85);

		// Zielpunkt wandert langsam (wie eine Hand, die nicht ganz ruhig ist)
		wackelX = Mth.clamp(wackelX + Mensch.zufall(-0.035, 0.035), -0.22, 0.22);
		wackelY = Mth.clamp(wackelY + Mensch.zufall(-0.035, 0.035), -0.15, 0.3);
		Vec3 punkt = jetzt.add(vorher).add(wackelX, ziel.getBbHeight() * 0.62 + wackelY, -wackelX * 0.7);

		double d = p.getEyePosition().distanceTo(ziel.getBoundingBox().getCenter());
		status(mc, p, (modus == 2 ? "wartet auf " : "zielt auf ") + ziel.getName().getString() + " (" + (int) d + " m)"
				+ (gleitet ? (Einstellungen.MACE_ELYTRA.an() && slot(p, MaceHelfer::brustpanzer) >= 0 ? " – wechselt gleich"
						: " – Brustpanzer in die Leiste!") : ""));

		// Elytra-Mace: kurz vor dem Ziel Brustpanzer anziehen (nur ohne Gleitflug gibt es den Sturz-Schlag)
		if (gleitet && Einstellungen.MACE_ELYTRA.an() && modus != 1) {
			// Wo lande ich, wenn ich JETZT die Elytra ausziehe? (freier Fall mit Luftbremse, wie im Spiel)
			Vec3 pos = p.position();
			Vec3 v = p.getDeltaMovement();
			double zielY = ziel.getY() + ziel.getBbHeight() * 0.5;
			int t = 0;
			while (pos.y > zielY && t < 60) {
				v = new Vec3(v.x * 0.91, (v.y - 0.08) * 0.98, v.z * 0.91);
				pos = pos.add(v);
				t++;
			}
			Vec3 dann = jetzt.add(zielTempo.x * t, 0, zielTempo.z * t);
			double fehler = pos.subtract(dann).horizontalDistance();
			if (hoehe > 3 && t < 60 && fehler < 1.4 + 0.3 * Math.min(t, 10) * 0.2) {
				int panzer = slot(p, MaceHelfer::brustpanzer);
				if (panzer >= 0) {
					maceSlotVorher = maceSlot;
					p.getInventory().setSelectedSlot(panzer);
					mc.gameMode.useItem(p, InteractionHand.MAIN_HAND); // Brustpanzer an, Elytra in die Hand → Gleitflug aus
					wechsel = 1;
					wechselWarten = 1;
					return;
				}
			}
		}

		// Wind Charge: du schaust selbst (zum Werfen nach unten); erst wenn du wieder fällst und nicht wirfst, zielt er
		boolean selbstSchauen = windPause > 0 || wind && p.getDeltaMovement().y > -0.5;
		if (selbstSchauen) {
			status(mc, p, "Wind Charge – du schaust selbst");
		}
		// Erst kurz vor dem Aufprall zielen (früh und schnell drehen sieht nach Hack aus)
		if (modus != 2 && !selbstSchauen && ticksBisUnten < 14) {
			// Vorausdenken: aus der Augenhöhe, die du in 2 Ticks hast (beim Fallen ändert sich der Winkel schnell)
			Vec3 auge = p.getEyePosition().add(p.getDeltaMovement().scale(d < 8 ? 2 : 1));
			Vec3 r = punkt.subtract(auge);
			float yaw = (float) Math.toDegrees(Math.atan2(-r.x, r.z));
			float pitch = (float) -Math.toDegrees(Math.atan2(r.y, r.horizontalDistance()));
			float max = (float) ((0.5 + staerke * 1.1) * Mth.clamp(12 / Math.max(d, 3), 0.7, 1.6));
			mausDrehen(p, yaw, pitch, max);
		}

		if (modus != 1 && !gleitet && trifft(mc, p, ziel)) {
			if (warten < 0) {
				warten = p.getDeltaMovement().y < -0.9 ? 0 : Mensch.ticks(0, 1); // kurz zögern, beim schnellen Fall nicht
			}
			if (warten-- <= 0) {
				if (!p.getMainHandItem().is(Items.MACE)) {
					p.getInventory().setSelectedSlot(maceSlot);
				}
				Kampf.vorAngriff(mc, ziel);
				mc.gameMode.attack(p, ziel);
				p.swing(InteractionHand.MAIN_HAND);
				zielVergessen();
				if (Einstellungen.MACE_ELYTRA_ZURUECK.an() && !(p.getItemBySlot(EquipmentSlot.CHEST).has(DataComponents.GLIDER))
						&& slot(p, s -> s.has(DataComponents.GLIDER)) >= 0) {
					wechsel = 2;
					wechselWarten = Mensch.ticks(4, 7); // erst landen/abprallen lassen, dann Elytra wieder an
				}
			}
		}
	}

	/** Die Wechsel nach und nach (ein Schritt pro Tick, wie mit den Fingern). true = dieser Tick ist belegt. */
	private static boolean wechselSchritt(Minecraft mc, LocalPlayer p) {
		if (wechsel == 0) {
			return false;
		}
		if (wechselWarten-- > 0) {
			return wechsel == 1;
		}
		if (wechsel == 1) {
			// Brustpanzer ist an: Streitkolben nehmen
			if (maceSlotVorher >= 0 && p.getInventory().getItem(maceSlotVorher).is(Items.MACE)) {
				p.getInventory().setSelectedSlot(maceSlotVorher);
			} else {
				int m = slot(p, s -> s.is(Items.MACE));
				if (m >= 0) {
					p.getInventory().setSelectedSlot(m);
				}
			}
			wechsel = 0;
			return false;
		}
		// wechsel == 2: Elytra wieder anziehen, dann zurück zum Streitkolben
		int elytra = slot(p, s -> s.has(DataComponents.GLIDER));
		int mace = p.getInventory().getSelectedSlot();
		if (elytra >= 0) {
			p.getInventory().setSelectedSlot(elytra);
			mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
			maceSlotVorher = mace;
			wechsel = 1;
			wechselWarten = 1;
			return true;
		}
		wechsel = 0;
		return false;
	}

	/** Weich drehen wie mit der Maus: beschleunigen, abbremsen, kleines Zittern, kleine Fehler nicht korrigieren. */
	private static void mausDrehen(LocalPlayer p, float zielYaw, float zielPitch, float max) {
		float dy = Mth.wrapDegrees(zielYaw - p.getYRot());
		float dp = zielPitch - p.getXRot();
		float sollY = Mth.clamp(dy * 0.45F, -max, max);
		float sollP = Mth.clamp(dp * 0.45F, -max, max);
		if (Math.abs(dy) < 0.8F && Math.abs(dp) < 0.8F) {
			sollY = 0;
			sollP = 0;
		}
		// Tempo ändert sich nicht sprunghaft (Hand braucht Zeit zum Beschleunigen und Abbremsen)
		drehYaw += Mth.clamp(sollY - drehYaw, -max * 0.35F, max * 0.35F);
		drehPitch += Mth.clamp(sollP - drehPitch, -max * 0.35F, max * 0.35F);
		float zittern = (float) Math.min(0.2, (Math.abs(drehYaw) + Math.abs(drehPitch)) * 0.025);
		p.setYRot(p.getYRot() + drehYaw + (float) Mensch.zufall(-zittern, zittern));
		p.setXRot(Mth.clamp(p.getXRot() + drehPitch + (float) Mensch.zufall(-zittern, zittern) * 0.6F, -90F, 90F));
	}

	private static void zielVergessen() {
		ziel = null;
		zielAlt = null;
		zielTempo = Vec3.ZERO;
		warten = -1;
	}

	private static boolean brustpanzer(ItemStack s) {
		Equippable e = s.get(DataComponents.EQUIPPABLE);
		return e != null && e.slot() == EquipmentSlot.CHEST && !s.has(DataComponents.GLIDER);
	}

	private static int slot(LocalPlayer p, java.util.function.Predicate<ItemStack> passt) {
		if (passt.test(p.getMainHandItem())) {
			return p.getInventory().getSelectedSlot();
		}
		for (int i = 0; i < 9; i++) {
			if (passt.test(p.getInventory().getItem(i))) {
				return i;
			}
		}
		return -1;
	}

	/** Zeigt über der Leiste, was der Helfer gerade macht (abschaltbar). */
	private static void status(Minecraft mc, LocalPlayer p, String text) {
		if (Einstellungen.MACE_STATUS.an() && p.tickCount % 5 == 0) {
			p.sendOverlayMessage(Component.literal("Mace: " + text).withStyle(ChatFormatting.GOLD));
		}
	}

	/** Ist der Gegner wirklich vor dem Fadenkreuz und in Reichweite? */
	/**
	 * Trifft ein Schlag JETZT wirklich? Genau wie das Spiel: Strahl aus dem Auge in Blickrichtung, echte Reichweite,
	 * Hitbox ohne Zugabe, nichts dazwischen. Sonst lieber warten als in die Luft hauen.
	 */
	private static boolean trifft(Minecraft mc, LocalPlayer p, LivingEntity e) {
		if (mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult t && t.getEntity() == e) {
			return true; // das Fadenkreuz liegt schon drauf (wie ein normaler Linksklick)
		}
		double reichweite = p.entityInteractionRange();
		Vec3 auge = p.getEyePosition();
		AABB box = e.getBoundingBox();
		if (box.contains(auge)) {
			return true;
		}
		var treffer = box.clip(auge, auge.add(p.getViewVector(1.0F).scale(reichweite)));
		return treffer.isPresent() && treffer.get().distanceTo(auge) <= reichweite - 0.05 && p.hasLineOfSight(e);
	}

	/** Wo landest du (Höhe des Gegners), wenn du einfach weiterfällst? Abstand zu dem Ort, wo er dann ist. */
	private static double daneben(LocalPlayer p, LivingEntity e) {
		Vec3 pos = p.getEyePosition();
		Vec3 v = p.getDeltaMovement();
		double zielY = e.getY() + e.getBbHeight();
		int t = 0;
		while (pos.y > zielY + 1 && t < 40) {
			v = new Vec3(v.x * 0.91, (v.y - 0.08) * 0.98, v.z * 0.91);
			pos = pos.add(v);
			t++;
		}
		Vec3 tempo = e.position().subtract(e.xo, e.yo, e.zo);
		Vec3 dann = e.position().add(tempo.x * t, 0, tempo.z * t);
		return pos.subtract(dann).horizontalDistance();
	}

	/** So viel darf man danebenliegen: Reichweite plus, was du in der Luft noch lenken kannst. */
	private static double erlaubt(LocalPlayer p, LivingEntity e) {
		double hoehe = Math.max(0, p.getY() - e.getY());
		return p.entityInteractionRange() + Math.min(4, hoehe * 0.15);
	}

	private static boolean passt(LocalPlayer p, LivingEntity e, double winkel) {
		if (e == p || !e.isAlive() || p.distanceTo(e) > 40 || !p.hasLineOfSight(e) || !Ziele.passt("mace_helfer", p, e)) {
			return false;
		}
		if (e.getY() > p.getY() + 1) {
			return false; // nur Gegner unter dir
		}
		Vec3 zu = e.getBoundingBox().getCenter().subtract(p.getEyePosition()).normalize();
		return zu.dot(p.getViewVector(1.0F)) >= Math.cos(Math.toRadians(winkel));
	}

	/** Sagt beim nächsten Wesen, warum es nicht genommen wird – damit man weiß, was los ist. */
	private static String warumKeiner(Minecraft mc, LocalPlayer p, double winkel) {
		LivingEntity naechster = null;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof LivingEntity l && l != p && l.isAlive() && !(l instanceof net.minecraft.world.entity.decoration.ArmorStand)
					&& p.distanceTo(l) <= 48 && (naechster == null || winkelZu(p, l) < winkelZu(p, naechster))) {
				naechster = l;
			}
		}
		if (naechster == null) {
			return "niemand in der Nähe";
		}
		String name = naechster.getName().getString() + " " + (int) p.distanceTo(naechster) + "m: ";
		String grund = Ziele.grund("mace_helfer", p, naechster);
		if (grund != null) {
			return name + grund;
		}
		if (p.distanceTo(naechster) > 40) {
			return name + "zu weit";
		}
		if (naechster.getY() > p.getY() + 1) {
			return name + "nicht unter dir";
		}
		if (!p.hasLineOfSight(naechster)) {
			return name + "keine Sicht";
		}
		if (daneben(p, naechster) > erlaubt(p, naechster)) {
			return name + "nicht erreichbar (du landest " + (int) daneben(p, naechster) + " m daneben)";
		}
		return name + (int) winkelZu(p, naechster) + "° daneben (erlaubt " + (int) winkel + "°)";
	}

	private static double winkelZu(LocalPlayer p, LivingEntity e) {
		Vec3 zu = e.getBoundingBox().getCenter().subtract(p.getEyePosition()).normalize();
		return Math.toDegrees(Math.acos(Mth.clamp(zu.dot(p.getViewVector(1.0F)), -1, 1)));
	}

	private static LivingEntity finden(Minecraft mc, LocalPlayer p, double winkel) {
		// Nur, wen du beim Fallen auch erreichst; davon den, bei dem du am wenigsten danebenliegst
		LivingEntity bestes = null;
		double bester = Double.MAX_VALUE;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof LivingEntity l && passt(p, l, winkel)) {
				double dn = daneben(p, l);
				if (dn <= erlaubt(p, l) && dn < bester) {
					bester = dn;
					bestes = l;
				}
			}
		}
		return bestes;
	}
}
