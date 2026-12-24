package de.znerol.survivalhelfer.client;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.znerol.survivalhelfer.CraftPlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Bambus statt Bäume: Braucht der Bot Holz und steht Bambus näher als ein Baum, schneidet er den ab (ein Schlag, die ganze Stange fällt) und
 * macht daraus Bretter (9 Bambus = 1 Block = 2 Bretter). Der unterste Block bleibt stehen, damit er nachwächst.
 */
final class Bambus {
	private static final Set<BlockPos> LASSEN = new HashSet<>();

	private Bambus() {
	}

	private static int bretter(LocalPlayer p) {
		return Griff.zaehlen(p, s -> s.is(ItemTags.LOGS)) * 4 + Griff.zaehlen(p, s -> s.is(ItemTags.PLANKS));
	}

	private static int bambus(LocalPlayer p) {
		return Griff.zaehlen(p, s -> s.is(Items.BAMBOO));
	}

	/** Der zweite Block jeder Stange in der Nähe, der nächste zuerst. */
	private static List<BlockPos> stangen(LocalPlayer p, int chunks) {
		return Griff.sofort(p, chunks, 40, s -> s.is(Blocks.BAMBOO), (l, b) -> l.getBlockState(b.below()).is(Blocks.BAMBOO)
				&& !l.getBlockState(b.below(2)).is(Blocks.BAMBOO) && !LASSEN.contains(b)
				&& l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ()) <= b.getY() + 18);
	}

	/** Steht als Nächstes Holz an? Dann vorher schauen, ob Bambus schneller geht. */
	static void vorher(LocalPlayer p, List<Object[]> plan) {
		if (p == null || plan.isEmpty() || !((String) plan.get(0)[0]).matches("Holzwerkzeug|Holz für unterwegs.*")) {
			return;
		}
		int genug = plan.get(0)[0].equals("Holzwerkzeug") ? 14 : 24, da = bretter(p), bloecke = bambus(p) / 9;
		// Bambusblöcke gehen nur an der Werkbank, und die braucht selbst 4 Bretter: den ersten Stamm holt er immer vom Baum
		if (da >= genug || da < 4 && !Werkbank.hat(p, s -> s.is(Items.CRAFTING_TABLE))) {
			return;
		}
		if (da + bloecke * 2 >= genug || bloecke >= 7) {
			int n = Griff.zaehlen(p, s -> s.is(Items.BAMBOO_PLANKS)) + bloecke * 2;
			plan.add(0, new Object[] {"Bretter aus Bambus", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.BAMBOO_PLANKS, n)),
					"Bretter aus Bambus")});
			return;
		}
		List<BlockPos> hier = stangen(p, 3);
		if (hier.size() < 4 && bloecke == 0 || hier.isEmpty()) {
			return;
		}
		List<BlockPos> baum = Griff.sofort(p, 3, 1, s -> s.is(BlockTags.LOGS), Essen::oberirdisch);
		if (bloecke > 0 || baum.isEmpty() || hier.get(0).distSqr(p.blockPosition()) < baum.get(0).distSqr(p.blockPosition())) {
			int ziel = Math.min(128, ((genug - da + 1) / 2) * 9);
			plan.add(0, new Object[] {"Bambus", (Runnable) () -> HolBot.schrittStarten("Bambus", new Schneiden(ziel))});
		}
	}

	private static final class Schneiden implements HolBot.Schritt {
		private final int genug;
		private int ticks, dran;
		private BlockPos ziel;

		Schneiden(int genug) {
			this.genug = genug;
			LASSEN.clear();
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (++ticks > 20 * 150) {
				return bambus(p) >= 18 ? "" : "!Den Bambus bekomme ich nicht.";
			}
			if (ziel != null && !level.getBlockState(ziel).is(Blocks.BAMBOO)) {
				ziel = null;
				Sicht.loslassen(mc);
				Reise.stopp();
			}
			if (ziel == null) {
				boolean genugDa = bambus(p) >= genug;
				List<BlockPos> da = genugDa ? List.of() : stangen(p, 3);
				// Steht die nächste Stange gleich daneben, erst weiter schneiden und dann alles zusammen aufheben
				if ((da.isEmpty() || da.get(0).distToCenterSqr(p.position()) > 12) && !Griff.aufheben(mc, p, s -> s.is(Items.BAMBOO), 8)) {
					return null;
				}
				if (genugDa || da.isEmpty()) {
					return bambus(p) >= 9 ? "" : "!Hier ist kein Bambus mehr.";
				}
				ziel = da.get(0);
				dran = 0;
			}
			if (++dran > 20 * 15) {
				LASSEN.add(ziel);
				ziel = null;
				Reise.stopp();
				return null;
			}
			if (p.getEyePosition().distanceTo(Vec3.atCenterOf(ziel)) > 3.6 || !Sicht.sichtbar(level, p, ziel)) {
				if (!Reise.unterwegs()) {
					Reise.zu(ziel, dran > 100 ? 1.3 : 2.4);
				}
				if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
					LASSEN.add(ziel);
					ziel = null;
				}
				return null;
			}
			Reise.stopp();
			HolBot.tastenLos(mc);
			// Mit dem Schwert fällt Bambus sofort
			int schwert = Werkbank.leisteMit(p, s -> s.is(ItemTags.SWORDS));
			if (schwert >= 0 && p.getInventory().getSelectedSlot() != schwert) {
				p.getInventory().setSelectedSlot(schwert);
				return null;
			}
			Sicht.durch(mc, p, ziel, 22F, x -> level.getBlockState(x).canBeReplaced() || level.getBlockState(x).is(BlockTags.LEAVES)
					|| level.getBlockState(x).is(Blocks.BAMBOO));
			return null;
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
		}

		@Override
		public String was() {
			return "schneidet Bambus";
		}
	}
}
