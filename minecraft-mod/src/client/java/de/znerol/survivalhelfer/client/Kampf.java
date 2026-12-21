package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Kampf-Hacks: Shield-Breaker, Auto-Totem, Kill-Aura, Trigger-Bot, Kritische Treffer.
 * Nur in der eigenen Welt und auf Servern aus der Liste "Mod-Server" (Erlaubt.hier).
 */
public final class Kampf {
	private static final double AURA_REICHWEITE = 3.6;

	private static int slotVorher = -1;
	private static int zurueckIn;
	private static int totemPause;

	private Kampf() {
	}

	/** Am Anfang jedes Ticks. */
	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.gameMode == null || !Erlaubt.hier(mc) || p.isSpectator() || !p.isAlive()) {
			slotVorher = -1;
			return;
		}
		if (HelferState.autoTotem) {
			autoTotem(mc, p);
		}
		axtZurueck(p);
		if (mc.gui.screen() != null || p.isUsingItem()) {
			return;
		}
		if (HelferState.aimAssist) {
			zielen(mc, p);
		}
		boolean bereit = p.getAttackStrengthScale(0.5F) >= 0.95F;
		if (HelferState.schildBrecher && mc.hitResult instanceof EntityHitResult t && t.getEntity() instanceof Player g && g.isBlocking()) {
			axtNehmen(p); // dein eigener Klick trifft dann mit der Axt
		}
		if (!bereit) {
			return;
		}
		if (HelferState.killAura) {
			LivingEntity ziel = naechstesZiel(mc, p);
			if (ziel != null) {
				angreifen(mc, p, ziel);
				return;
			}
		}
		if (HelferState.triggerBot && mc.hitResult instanceof EntityHitResult t && t.getEntity() instanceof LivingEntity e && gegner(p, e)) {
			angreifen(mc, p, e);
		}
	}

	/** Spieler-ESP: andere Spieler leuchten durch Wände. */
	public static boolean spielerLeuchten(Minecraft mc, Entity e) {
		return HelferState.spielerEsp && e instanceof Player && e != mc.player && Erlaubt.hier(mc);
	}

	/** Wird direkt vor jedem Schlag aufgerufen (auch vor deinem eigenen Linksklick). */
	public static void vorAngriff(Minecraft mc, Entity ziel) {
		LocalPlayer p = mc.player;
		if (p == null || !Erlaubt.hier(mc) || !(ziel instanceof LivingEntity)) {
			return;
		}
		if (HelferState.schildBrecher && ziel instanceof Player g && g.isBlocking()) {
			axtNehmen(p);
		}
		if (HelferState.kritisch && mc.getConnection() != null && p.onGround() && !p.isInWater() && !p.isInLava()
				&& !p.onClimbable() && !p.isPassenger() && !p.isFallFlying()) {
			// Kurz "in der Luft" melden: Der Server zählt den Schlag dann als kritischen Treffer
			double x = p.getX(), y = p.getY(), z = p.getZ();
			mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(x, y + 0.0625, z, false, p.horizontalCollision));
			mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(x, y, z, false, p.horizontalCollision));
		}
	}

	private static void angreifen(Minecraft mc, LocalPlayer p, Entity ziel) {
		vorAngriff(mc, ziel);
		mc.gameMode.attack(p, ziel);
		p.swing(InteractionHand.MAIN_HAND);
	}

	/** Spieler (nicht im Kreativ-/Zuschauermodus) und Monster, die man sieht und erreicht. */
	private static boolean gegner(LocalPlayer p, LivingEntity e) {
		if (e == p || !e.isAlive() || e instanceof ArmorStand || e.isInvulnerable()) {
			return false;
		}
		if (e instanceof Player s) {
			return !s.isCreative() && !s.isSpectator() && !p.isAlliedTo(s);
		}
		return e instanceof Enemy;
	}

	private static LivingEntity naechstesZiel(Minecraft mc, LocalPlayer p) {
		LivingEntity bestes = null;
		double besteDist = AURA_REICHWEITE * AURA_REICHWEITE;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof LivingEntity l && gegner(p, l) && p.hasLineOfSight(l)) {
				double d = p.distanceToSqr(l);
				// Spieler zuerst, dann das nächste Monster
				if (l instanceof Player) {
					d -= 100;
				}
				if (d < besteDist) {
					besteDist = d;
					bestes = l;
				}
			}
		}
		return bestes;
	}

	/** Aim-Assist: Gegner bis 6 Blöcke, die schon fast im Fadenkreuz sind (unter 35 Grad), sanft anvisieren. */
	private static void zielen(Minecraft mc, LocalPlayer p) {
		Vec3 blick = p.getViewVector(1.0F);
		LivingEntity bestes = null;
		double besterWinkel = Math.cos(Math.toRadians(35));
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e instanceof LivingEntity l && gegner(p, l) && p.distanceToSqr(l) < 36 && p.hasLineOfSight(l)) {
				Vec3 zu = l.getBoundingBox().getCenter().subtract(p.getEyePosition()).normalize();
				double c = zu.dot(blick);
				if (c > besterWinkel) {
					besterWinkel = c;
					bestes = l;
				}
			}
		}
		if (bestes != null) {
			Mensch.schauen(p, bestes.getBoundingBox().getCenter(), 3.5F);
		}
	}

	// ---------------------------------------------------------------- Shield-Breaker

	private static void axtNehmen(LocalPlayer p) {
		Inventory inv = p.getInventory();
		if (inv.getItem(inv.getSelectedSlot()).is(ItemTags.AXES)) {
			zurueckIn = 10;
			return;
		}
		for (int i = 0; i < 9; i++) {
			if (inv.getItem(i).is(ItemTags.AXES)) {
				if (slotVorher < 0) {
					slotVorher = inv.getSelectedSlot();
				}
				inv.setSelectedSlot(i);
				zurueckIn = 10;
				return;
			}
		}
	}

	private static void axtZurueck(LocalPlayer p) {
		if (slotVorher < 0 || --zurueckIn > 0) {
			return;
		}
		p.getInventory().setSelectedSlot(slotVorher);
		slotVorher = -1;
	}

	// ---------------------------------------------------------------- Auto-Totem

	private static void autoTotem(Minecraft mc, LocalPlayer p) {
		if (totemPause > 0) {
			totemPause--;
			return;
		}
		if (p.getOffhandItem().is(Items.TOTEM_OF_UNDYING) || !p.containerMenu.getCarried().isEmpty()
				|| p.containerMenu != p.inventoryMenu) {
			return;
		}
		Inventory inv = p.getInventory();
		for (int i = 0; i < 36; i++) {
			if (inv.getItem(i).is(Items.TOTEM_OF_UNDYING)) {
				int slot = i < 9 ? 36 + i : i; // Platz im Inventar-Fenster
				mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, slot, 40, ContainerInput.SWAP, p);
				totemPause = 4;
				return;
			}
		}
	}
}
