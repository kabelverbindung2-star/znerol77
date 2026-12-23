package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Flugbahnen: rechnet den Flug von Pfeil, Perle, Trank … genau wie das Spiel nach. Trifft er ein Wesen, leuchtet es und
 * bekommt einen Rahmen, sonst wird der Block markiert, auf dem er landet.
 */
public final class Flugbahn {
	private static final int TRIFFT = 0xFF5DFF8F, FREUND = 0xFFFFAA33;

	/** {@code wurf}: Schwerkraft und Bremsen kommen vor dem Bewegen (Perlen, Tränke), bei Pfeilen danach. */
	private record Schuss(double tempo, double schwer, double bremse, double imWasser, float hoeher, boolean wurf, boolean mitSchwung,
			int farbe) {
	}

	/** Wen der Schuss gerade treffen würde (leuchtet, siehe LevelExtractorMixin). */
	private static int getroffen = -1;
	private static int getroffenFarbe;
	private static long getroffenZeit;

	private Flugbahn() {
	}

	/** Leucht-Farbe für dieses Wesen oder 0. */
	public static int leuchtet(Entity e) {
		return e.getId() == getroffen && System.currentTimeMillis() - getroffenZeit < 300 ? getroffenFarbe : 0;
	}

	private static Schuss schuss(LocalPlayer p, ItemStack s, boolean benutzt) {
		if (s.is(Items.BOW)) {
			float t = p.getTicksUsingItem() / 20F;
			float kraft = Math.min(1F, (t * t + t * 2F) / 3F);
			return !benutzt || kraft < 0.1F ? null : new Schuss(3 * kraft, 0.05, 0.99, 0.6, 0, false, true, 0xFFFFFFFF);
		}
		if (s.is(Items.CROSSBOW)) {
			var geladen = s.get(DataComponents.CHARGED_PROJECTILES);
			if (geladen == null || geladen.isEmpty() || geladen.contains(Items.FIREWORK_ROCKET)) {
				return null;
			}
			return new Schuss(3.15, 0.05, 0.99, 0.6, 0, false, false, 0xFFFFFFFF);
		}
		if (s.is(Items.TRIDENT)) {
			return benutzt ? new Schuss(2.5, 0.05, 0.99, 0.99, 0, false, true, 0xFF6FE3D6) : null;
		}
		if (s.is(Items.ENDER_PEARL)) {
			return new Schuss(1.5, 0.03, 0.99, 0.8, 0, true, true, 0xFFCC77FF);
		}
		if (s.is(Items.SNOWBALL) || s.is(Items.EGG) || s.is(Items.BLUE_EGG) || s.is(Items.BROWN_EGG)) {
			return new Schuss(1.5, 0.03, 0.99, 0.8, 0, true, true, 0xFFFFFFFF);
		}
		if (s.is(Items.WIND_CHARGE)) {
			return new Schuss(1.5, 0, 1, 1, 0, true, true, 0xFFBFE4FF);
		}
		if (s.is(Items.EXPERIENCE_BOTTLE)) {
			return new Schuss(0.7, 0.07, 0.99, 0.8, -20, true, true, 0xFFD6FF66);
		}
		if (s.is(Items.SPLASH_POTION) || s.is(Items.LINGERING_POTION)) {
			return new Schuss(0.5, 0.05, 0.99, 0.8, -20, true, true, 0xFFFF9AD5);
		}
		return null;
	}

	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p) {
		if (Freecam.aktiv()) {
			return;
		}
		// Was gespannt wird, sonst Haupthand, sonst Nebenhand
		boolean links = false;
		Schuss s;
		if (p.isUsingItem()) {
			s = schuss(p, p.getUseItem(), true);
			links = p.getUsedItemHand() == net.minecraft.world.InteractionHand.OFF_HAND;
		} else {
			s = schuss(p, p.getMainHandItem(), false);
			if (s == null) {
				s = schuss(p, p.getOffhandItem(), false);
				links = true;
			}
		}
		if (s == null) {
			return;
		}
		links ^= p.getMainArm() == HumanoidArm.LEFT;

		float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		float yaw = p.getViewYRot(pt) * Mth.DEG_TO_RAD, neigung = p.getViewXRot(pt) * Mth.DEG_TO_RAD;
		Vec3 v = new Vec3(-Mth.sin(yaw) * Mth.cos(neigung), -Mth.sin(neigung + s.hoeher() * Mth.DEG_TO_RAD), Mth.cos(yaw) * Mth.cos(neigung))
				.normalize().scale(s.tempo());
		if (s.mitSchwung()) { // dein eigenes Tempo fliegt mit
			Vec3 ich = p.getKnownMovement();
			v = v.add(ich.x, p.onGround() ? 0 : ich.y, ich.z);
		}
		Vec3 auge = p.getEyePosition(pt);
		Vec3 pos = auge.add(0, -0.1, 0);

		List<Entity> da = new ArrayList<>();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e != p && e.canBeHitByProjectile() && !e.isPassengerOfSameVehicle(p) && e.distanceToSqr(p) < 160 * 160) {
				da.add(e);
			}
		}
		List<Vec3> weg = new ArrayList<>();
		weg.add(pos);
		BlockHitResult block = null;
		Entity wen = null;
		for (int i = 0; i < 200 && block == null && wen == null; i++) {
			boolean nass = mc.level.getFluidState(BlockPos.containing(pos)).is(FluidTags.WATER);
			double bremse = nass ? s.imWasser() : s.bremse();
			if (s.wurf()) {
				v = v.add(0, -s.schwer(), 0).scale(bremse);
			}
			Vec3 bis = pos.add(v);
			BlockHitResult hit = mc.level.clip(new ClipContext(pos, bis, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			if (hit.getType() != HitResult.Type.MISS) {
				block = hit;
				bis = hit.getLocation();
			}
			// Das Spiel macht die Trefferfläche mit der Flugzeit größer, bis 0,3 Blöcke
			double rand = Math.max(0, Math.min(0.3, (i - 2) / 20.0));
			double nah = Double.MAX_VALUE;
			AABB strecke = new AABB(pos, bis).inflate(1);
			Vec3 ort = null;
			for (Entity e : da) {
				AABB box = e.getBoundingBox().inflate(rand);
				if (!box.intersects(strecke)) {
					continue;
				}
				Optional<Vec3> treffer = box.contains(pos) ? Optional.of(pos) : box.clip(pos, bis);
				if (treffer.isPresent() && treffer.get().distanceToSqr(pos) < nah) {
					nah = treffer.get().distanceToSqr(pos);
					ort = treffer.get();
					wen = e;
				}
			}
			if (wen != null) {
				block = null;
				bis = ort;
			}
			weg.add(bis);
			pos = bis;
			if (!s.wurf()) {
				v = v.scale(bremse).add(0, -s.schwer(), 0);
			}
			if (pos.y < mc.level.getMinY() - 10) {
				break;
			}
		}

		boolean freund = wen instanceof net.minecraft.world.entity.player.Player l && Ziele.verbuendet(p, l);
		int farbe = wen == null ? s.farbe() : freund ? FREUND : TRIFFT;
		bogen(weg, auge, p, yaw, links, farbe);
		if (wen != null) {
			getroffen = wen.getId();
			getroffenFarbe = farbe;
			getroffenZeit = System.currentTimeMillis();
			AABB box = wen.getBoundingBox().move(wen.getPosition(pt).subtract(wen.position()));
			Leinwand.kasten(box.inflate(0.06), farbe, true);
			Leinwand.ring(pos, Direction.getApproximateNearest(pos.subtract(box.getCenter())), 0.12 + 0.006 * pos.distanceTo(auge), farbe);
			String zeile = Math.round(wen.distanceTo(p)) + " m" + (wen instanceof LivingEntity l ? " · " + Math.round(l.getHealth()) + " ❤" : "");
			HelferHud.zielKarte(g, mc, new Vec3(box.getCenter().x, box.maxY + 0.4, box.getCenter().z), farbe,
					(freund ? "Vorsicht, Freund: " : "Trifft: ") + wen.getName().getString(), zeile);
		} else if (block != null) {
			BlockPos b = block.getBlockPos();
			HelferHud.blockRahmenStark(mc, b, farbe);
			Leinwand.ring(pos, block.getDirection(), 0.3 + 0.008 * pos.distanceTo(auge), farbe);
			HelferHud.zielKarte(g, mc, pos.add(0, 0.5 + 0.02 * pos.distanceTo(auge), 0), farbe,
					mc.level.getBlockState(b).getBlock().getName().getString(), Math.round(pos.distanceTo(auge)) + " m");
		}
	}

	/** Der Bogen. Er fängt an der Hand an (vom Auge aus wäre er nur ein Strich nach unten) und läuft dann auf die echte Bahn. */
	private static void bogen(List<Vec3> weg, Vec3 auge, LocalPlayer p, float yaw, boolean links, int farbe) {
		double seite = links ? -0.55 : 0.55;
		Vec3 hand = new Vec3(-Mth.cos(yaw) * seite, -0.35, -Mth.sin(yaw) * seite);
		double ganz = 0;
		for (int i = 1; i < weg.size(); i++) {
			ganz += weg.get(i).distanceTo(weg.get(i - 1));
		}
		double auslauf = Math.min(14, ganz * 0.7);
		double gelaufen = 0;
		Vec3 vorher = null;
		for (int i = 1; i < weg.size(); i++) {
			Vec3 a = weg.get(i - 1), b = weg.get(i);
			double lang = a.distanceTo(b);
			int teile = gelaufen < auslauf ? Math.max(1, (int) Math.ceil(lang / 0.6)) : 1;
			for (int t = vorher == null ? 0 : 1; t <= teile; t++) {
				double d = gelaufen + lang * t / teile;
				double noch = Math.max(0, 1 - d / Math.max(0.01, auslauf));
				Vec3 ort = a.lerp(b, (double) t / teile).add(hand.scale(noch * noch));
				if (d < 1.2) {
					continue; // direkt vor dem Gesicht stört er nur
				}
				if (vorher != null) {
					float deck = (float) Math.min(1, (d - 1.2) / 3);
					double dick = Math.max(0.9, Math.min(2, 16 / Math.max(1, ort.distanceTo(auge))));
					Leinwand.linie3(vorher, ort, dick + 1, Stil.deck(0x60000000, deck), Stil.deck(0x60000000, deck));
					Leinwand.linie3(vorher, ort, dick, Stil.deck(farbe, 0.9F * deck), Stil.deck(farbe, 0.9F * deck));
				}
				vorher = ort;
			}
			gelaufen += lang;
		}
	}
}
