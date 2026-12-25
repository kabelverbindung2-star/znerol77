package de.znerol.survivalhelfer.client;

import java.util.Comparator;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Der alte Trick gegen wütende Endermen: Wassereimer vor die eigenen Füße. Wasser tut ihnen weh, sie kommen nicht mehr an ihn
 * heran. Er bleibt mitten drin, isst, schlägt zu, wenn doch einer nah genug steht, und nimmt das Wasser danach wieder mit.
 */
final class WasserKreis {
	static final int NEIN = 0, BESETZT = 1, STEHT = 2;

	private static BlockPos quelle;
	private static int ticks;
	private static int ruhe;
	private static int pause;
	static String was = "";

	private WasserKreis() {
	}

	static void vergessen() {
		quelle = null;
	}

	private static List<EnderMan> wuetend(LocalPlayer p, double weit) {
		return p.level().getEntitiesOfClass(EnderMan.class, p.getBoundingBox().inflate(weit, 6, weit), e -> e.isAlive() && Endermen.boese(e) && Gesehen.wesen(p, e));
	}

	/** NEIN = nichts zu tun, BESETZT = dieser Tick ist vergeben, STEHT = er steht geschützt und darf von dort aus schießen. */
	static int tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (pause > 0) {
			pause--;
		}
		ticks++;
		if (quelle == null) {
			return aufstellen(mc, p, level);
		}
		if (level.getEntitiesOfClass(net.minecraft.world.entity.AreaEffectCloud.class, new net.minecraft.world.phys.AABB(quelle).inflate(4)).stream()
				.anyMatch(w -> w.position().distanceTo(Vec3.atCenterOf(quelle)) < w.getRadius() + 1.5)) {
			quelle = null; // Drachenatem im Wasser: hier kann er nicht bleiben
			pause = 20 * 3;
			return NEIN;
		}
		boolean da = level.getFluidState(quelle).is(FluidTags.WATER) && level.getFluidState(quelle).isSource();
		if (!da && ticks > 15 || ticks > 20 * 120 || Vec3.atCenterOf(quelle).distanceTo(p.position()) > 14) {
			quelle = null;
			return NEIN;
		}
		mc.options.keyShift.setDown(false);
		List<EnderMan> da2 = wuetend(p, 14);
		ruhe = da2.isEmpty() ? ruhe + 1 : 0;
		if (ruhe > 30 && (p.getHealth() >= 16 || p.getFoodData().getFoodLevel() < 18)) {
			// Vorbei: Wasser wieder einpacken
			was = "nimmt sein Wasser wieder mit";
			Reise.stopp();
			int r = Griff.schoepfen(mc, p, quelle);
			mc.options.keyJump.setDown(false);
			if (r == Griff.FEHLT || r == Griff.GEHT_NICHT || ruhe > 30 + 20 * 8) {
				quelle = null;
			}
			return BESETZT;
		}
		Vec3 mitte = Vec3.atBottomCenterOf(quelle);
		if (mitte.subtract(p.position()).horizontalDistance() > 1.5) {
			was = "geht zurück in sein Wasser";
			Reise.stopp();
			HolBot.gehe(mc, p, mitte, p.horizontalCollision);
			return BESETZT;
		}
		EnderMan nah = da2.stream().filter(e -> BotKampf.trefferPunkt(p, e, p.entityInteractionRange()) != null).min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
		if (nah != null) {
			was = "kämpft aus dem Wasser gegen Enderman";
			HolBot.tastenLos(mc);
			mc.options.keyJump.setDown(false);
			Mensch.halten(mc, p, mitte);
			HolBot.nimm(p, s -> s.is(ItemTags.SWORDS));
			Vec3 punkt = BotKampf.trefferPunkt(p, nah, p.entityInteractionRange());
			if (Mensch.schauen(p, punkt, 30F) && p.getAttackStrengthScale(0.5F) >= 0.95F) {
				mc.gameMode.attack(p, nah);
				Endermen.geschlagen(p);
				p.swing(InteractionHand.MAIN_HAND);
			}
			return BESETZT;
		}
		if (p.getHealth() < 19 && p.getFoodData().needsFood() && Werkbank.hat(p, HolBot::istEssen)) {
			was = "steht im Wasser und isst";
			HolBot.tastenLos(mc);
			mc.options.keyJump.setDown(false);
			if (HolBot.nimm(p, HolBot::istEssen)) {
				Sicht.essen(mc, p);
			}
			return BESETZT;
		}
		was = "steht sicher in seinem Wasser";
		Mensch.halten(mc, p, mitte);
		mc.options.keyJump.setDown(false);
		return STEHT;
	}

	private static int aufstellen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		if (pause > 0 || level.dimension() == net.minecraft.world.level.Level.NETHER || !p.onGround() || p.isInWater() || !Werkbank.hat(p, s -> s.is(Items.WATER_BUCKET))) {
			return NEIN;
		}
		List<EnderMan> da = wuetend(p, 16);
		if (da.size() == 1 && p.getHealth() >= 13) {
			return NEIN; // mit einem allein wird er so fertig
		}
		double nah = da.stream().mapToDouble(e -> e.distanceTo(p)).min().orElse(99);
		if (nah > (p.getHealth() < 14 ? 9 : 5)) {
			return NEIN;
		}
		BlockPos unten = BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ());
		if (!level.getBlockState(unten).isFaceSturdy(level, unten, Direction.UP) || !level.getBlockState(unten.above()).canBeReplaced()) {
			return NEIN;
		}
		was = "stellt Wasser gegen die Endermen hin";
		Reise.stopp();
		HolBot.tastenLos(mc);
		if (!p.getMainHandItem().is(Items.WATER_BUCKET)) {
			Griff.schnellNehmen(mc, p, s -> s.is(Items.WATER_BUCKET));
			HolBot.nimm(p, s -> s.is(Items.WATER_BUCKET));
			return BESETZT;
		}
		Mensch.schauen(p, new Vec3(Mth.clamp(p.getX(), unten.getX() + 0.2, unten.getX() + 0.8), unten.getY() + 1, Mth.clamp(p.getZ(), unten.getZ() + 0.2, unten.getZ() + 0.8)), 45F);
		var h = Sicht.fadenkreuz(p);
		if (h != null && h.getBlockPos().equals(unten) && h.getDirection() == Direction.UP) {
			mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
			p.swing(InteractionHand.MAIN_HAND);
			quelle = unten.above();
			ticks = 0;
			ruhe = 0;
			pause = 20 * 4;
		}
		return BESETZT;
	}
}
