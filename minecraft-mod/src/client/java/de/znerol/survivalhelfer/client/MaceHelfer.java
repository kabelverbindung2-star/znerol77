package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Mace-Helfer (seit 1.37.0): Fällst du mit dem Streitkolben in der Hand (z. B. Elytra-Mace), dreht er deinen Blick
 * leicht und weich zum Gegner unter dir – nur wenn er schon ungefähr vor dir ist (kein Herumreißen) – und haut
 * automatisch, sobald der Gegner wirklich im Fadenkreuz und in Reichweite ist. Mit kleiner Reaktionszeit und einem
 * Zielpunkt, der langsam wandert, damit es nicht wie ein Hack aussieht.
 */
final class MaceHelfer {
	private static LivingEntity ziel;
	private static int warten = -1;
	private static double wackelX;
	private static double wackelY;

	private MaceHelfer() {
	}

	static void tick(Minecraft mc, LocalPlayer p) {
		int maceSlot = maceSlot(p);
		boolean gleitet = p.isFallFlying();
		// Fallen (Schlag zählt) oder im Gleitflug nach unten stürzen (nur zielen: im Gleitflug gibt es keinen Sturz-Schlag)
		boolean faellt = !p.onGround() && !p.isInWater() && !p.onClimbable()
				&& (gleitet ? p.getDeltaMovement().y < -0.4 : p.getDeltaMovement().y < -0.2 && p.fallDistance > 1.5);
		if (!faellt || maceSlot < 0) {
			if (maceSlot >= 0 && !p.onGround() && !p.isInWater() && p.getDeltaMovement().y > -0.2) {
				status(mc, p, "wartet, bis du fällst");
			}
			ziel = null;
			warten = -1;
			return;
		}
		int staerke = Einstellungen.MACE_STAERKE.wert(); // 1 ganz leicht … 5 stark
		int modus = Einstellungen.MACE_MODUS.wert(); // 0 zielen + hauen, 1 nur zielen, 2 nur hauen
		double sichtWinkel = 8 + staerke * 10; // nur Gegner, die schon fast vor dir sind (18–58 Grad); sonst nichts
		if (ziel == null || !passt(p, ziel, sichtWinkel + 15)) {
			ziel = finden(mc, p, sichtWinkel);
			warten = -1;
			if (ziel == null) {
				status(mc, p, "kein Gegner fast vor dir (unter dir, bis " + (int) sichtWinkel + "° neben dem Fadenkreuz)");
				return;
			}
		}
		status(mc, p, (modus == 2 ? "wartet auf " : "zielt auf ") + ziel.getName().getString() + " ("
				+ (int) p.distanceTo(ziel) + " m)" + (gleitet ? " – Gleitflug: Sturz-Schlag erst ohne Elytra!" : ""));
		// Zielpunkt wandert langsam (wie eine Hand, die nicht ganz ruhig ist)
		wackelX = Mth.clamp(wackelX + Mensch.zufall(-0.04, 0.04), -0.25, 0.25);
		wackelY = Mth.clamp(wackelY + Mensch.zufall(-0.04, 0.04), -0.2, 0.3);
		Vec3 punkt = ziel.position().add(wackelX, ziel.getBbHeight() * 0.65 + wackelY, wackelX * 0.6)
				.add(ziel.getDeltaMovement().scale(2));
		// Je näher, desto entschlossener – aber nie ruckartig
		double d = p.getEyePosition().distanceTo(ziel.getBoundingBox().getCenter());
		float tempo = (float) ((0.5 + staerke * 1.5) * Mth.clamp(12 / Math.max(d, 3), 0.6, 1.6));
		// Vorausdenken: dahin schauen, wo es aus deiner Augenhöhe in 2 Ticks hinzeigt (beim Fallen ändert sich der Winkel schnell)
		Vec3 auge = p.getEyePosition().add(p.getDeltaMovement().scale(d < 8 ? 2 : 1));
		Vec3 r = punkt.subtract(auge);
		float yaw = (float) Math.toDegrees(Math.atan2(-r.x, r.z));
		float pitch = (float) -Math.toDegrees(Math.atan2(r.y, r.horizontalDistance()));
		if (modus != 2) {
			Mensch.drehen(p, yaw, pitch, d < 8 ? tempo * 1.8F : tempo);
		}

		if (modus != 1 && !gleitet && imBlick(p, ziel)) {
			if (warten < 0) {
				// kurze Reaktionszeit; beim schnellen Fall bleibt nur ein Tick, dann sofort
				warten = p.getDeltaMovement().y < -0.9 ? 0 : Mensch.ticks(0, 1);
			}
			if (warten-- <= 0) {
				if (!p.getMainHandItem().is(Items.MACE)) {
					p.getInventory().setSelectedSlot(maceSlot); // Streitkolben aus der Leiste nehmen
				}
				Kampf.vorAngriff(mc, ziel);
				mc.gameMode.attack(p, ziel);
				p.swing(InteractionHand.MAIN_HAND);
				ziel = null;
				warten = -1;
			}
		}
	}

	/** Streitkolben in der Hand oder in der Leiste (dann nimmt er ihn zum Schlag)? -1 = keiner. */
	private static int maceSlot(LocalPlayer p) {
		if (p.getMainHandItem().is(Items.MACE)) {
			return p.getInventory().getSelectedSlot();
		}
		for (int i = 0; i < 9; i++) {
			if (p.getInventory().getItem(i).is(Items.MACE)) {
				return i;
			}
		}
		return -1;
	}

	/** Zeigt über der Leiste, was der Helfer gerade macht (abschaltbar). */
	private static void status(Minecraft mc, LocalPlayer p, String text) {
		if (Einstellungen.MACE_STATUS.an() && p.tickCount % 5 == 0) {
			p.sendOverlayMessage(net.minecraft.network.chat.Component.literal("Mace-Helfer: " + text)
					.withStyle(net.minecraft.ChatFormatting.GOLD));
		}
	}

	/** Ist der Gegner wirklich vor dem Fadenkreuz und in Reichweite? (Selbst geprüft, das Spiel-Fadenkreuz ist beim Fallen zu spät.) */
	private static boolean imBlick(LocalPlayer p, LivingEntity e) {
		double reichweite = p.entityInteractionRange() + 0.2;
		Vec3 auge = p.getEyePosition();
		net.minecraft.world.phys.AABB box = e.getBoundingBox().inflate(0.2);
		if (box.contains(auge)) {
			return true;
		}
		return box.clip(auge, auge.add(p.getViewVector(1.0F).scale(reichweite))).isPresent()
				&& p.hasLineOfSight(e);
	}

	private static boolean passt(LocalPlayer p, LivingEntity e, double winkel) {
		if (e == p || !e.isAlive() || e.isInvulnerable() || p.distanceTo(e) > 24 || !p.hasLineOfSight(e)) {
			return false;
		}
		if (!Ziele.passt("mace_helfer", p, e)) {
			return false;
		}
		if (e.getY() > p.getY() + 1) {
			return false; // nur Gegner unter dir
		}
		Vec3 zu = e.getBoundingBox().getCenter().subtract(p.getEyePosition()).normalize();
		return zu.dot(p.getViewVector(1.0F)) >= Math.cos(Math.toRadians(winkel));
	}

	private static LivingEntity finden(Minecraft mc, LocalPlayer p, double winkel) {
		LivingEntity bestes = null;
		double besterWinkel = -2;
		Vec3 blick = p.getViewVector(1.0F);
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof LivingEntity l && passt(p, l, winkel)) {
				double c = l.getBoundingBox().getCenter().subtract(p.getEyePosition()).normalize().dot(blick);
				if (c > besterWinkel) {
					besterWinkel = c;
					bestes = l;
				}
			}
		}
		return bestes;
	}

}
