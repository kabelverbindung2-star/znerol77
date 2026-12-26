package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Er steckt im Pulverschnee und friert: den Schnee um sich herum wegmachen, danach findet er selbst einen Weg hinaus. */
final class Schneeloch {
	private static BlockPos dran;
	private static int ticks, bis;

	private Schneeloch() {
	}

	private static boolean schnee(ClientLevel level, BlockPos b) {
		return level.getBlockState(b).is(Blocks.POWDER_SNOW);
	}

	/** Was als Nächstes weg muss: Kopf, Füße, dann die Felder daneben (oben zuerst), zuletzt unter ihm. */
	private static BlockPos naechster(ClientLevel level, LocalPlayer p) {
		BlockPos f = p.blockPosition(), k = BlockPos.containing(p.getEyePosition());
		if (schnee(level, k)) {
			return k;
		}
		if (schnee(level, f)) {
			return f;
		}
		for (int y = 1; y >= 0; y--) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos b = f.above(y).relative(d);
				if (schnee(level, b) && (y == 1 || !level.getBlockState(b.above()).blocksMotion())) {
					return b;
				}
			}
		}
		return null;
	}

	/** true = er gräbt sich gerade frei. */
	static boolean tick(Minecraft mc, LocalPlayer p) {
		ClientLevel level = (ClientLevel) p.level();
		boolean drin = schnee(level, p.blockPosition()) || schnee(level, BlockPos.containing(p.getEyePosition()));
		if (drin) {
			bis = p.tickCount + 40; // auch das drumherum noch wegmachen
		}
		if (!drin && (dran == null || p.tickCount > bis || bis - p.tickCount > 200)) {
			dran = null;
			return false;
		}
		BlockPos b = naechster(level, p);
		if (b == null) {
			dran = null;
			mc.gameMode.stopDestroyBlock();
			return false;
		}
		if (!b.equals(dran)) {
			HolBot.tastenLos(mc);
			Sicht.loslassen(mc);
			dran = b;
			ticks = 0;
		}
		HolBot.tastenLos(mc);
		HolBot.besteWerkzeug(p, level.getBlockState(b));
		Mensch.schauen(p, Vec3.atCenterOf(b), 30F);
		BlockHitResult h = Sicht.fadenkreuz(p);
		if (h != null && schnee(level, h.getBlockPos())) {
			mc.gameMode.continueDestroyBlock(h.getBlockPos(), h.getDirection());
			p.swing(InteractionHand.MAIN_HAND);
		}
		if (++ticks > 60) {
			dran = null; // kommt nicht dran: die normale Wegsuche versuchen lassen
			return false;
		}
		return true;
	}
}
