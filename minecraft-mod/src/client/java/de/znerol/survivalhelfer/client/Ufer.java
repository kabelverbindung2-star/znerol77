package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Zuckerrohr, Ton und Sand gibt es am Wasser: Dort sucht der Bot, statt auf Berge zu laufen. Er geht nur zu Ufern, die er sieht. */
final class Ufer {
	private static final Deque<BlockPos> WAR = new ArrayDeque<>();
	private static Object verbindung;

	private Ufer() {
	}

	/** Wächst oder liegt das, was er sucht, am Wasser? */
	static boolean dort(Predicate<BlockState> was) {
		return was != null && (was.test(Blocks.SUGAR_CANE.defaultBlockState()) || was.test(Blocks.CLAY.defaultBlockState()) || was.test(Blocks.SAND.defaultBlockState()));
	}

	/** Das nächste Stück Ufer, das er sieht und an dem er noch nicht war. null = keins zu sehen. */
	static BlockPos naechstes(ClientLevel level, LocalPlayer p) {
		if (verbindung != p.connection) {
			verbindung = p.connection;
			WAR.clear();
		}
		BlockPos hier = p.blockPosition();
		if (WAR.isEmpty() || WAR.peekLast().distSqr(hier) > 36) {
			WAR.addLast(hier);
			if (WAR.size() > 150) {
				WAR.removeFirst();
			}
		}
		List<BlockPos> liste = new ArrayList<>();
		for (int dx = -112; dx <= 112; dx += 4) {
			for (int dz = -112; dz <= 112; dz += 4) {
				int x = hier.getX() + dx, z = hier.getZ() + dz;
				if (dx * dx + dz * dz < 14 * 14 || !level.hasChunk(x >> 4, z >> 4)) {
					continue;
				}
				BlockPos b = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
				if (!wasser(level, b)) {
					continue;
				}
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos n = b.relative(d, 3);
					if (!level.hasChunk(n.getX() >> 4, n.getZ() >> 4)) {
						continue;
					}
					BlockPos land = new BlockPos(n.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, n.getX(), n.getZ()), n.getZ());
					if (Math.abs(land.getY() - b.getY() - 1) <= 3 && !wasser(level, land.below()) && WAR.stream().noneMatch(w -> flach(w, land) < 14 * 14)) {
						liste.add(land);
						break;
					}
				}
			}
		}
		liste.sort(Comparator.comparingDouble(b -> flach(b, hier)));
		int versuche = 0;
		for (BlockPos b : liste) {
			if (++versuche > 60) {
				break;
			}
			if (Gesehen.sichtbar(level, p.getEyePosition(), b.above(), 128)) {
				return b;
			}
		}
		return null;
	}

	/** Hier kommt er nicht hin oder war schon. */
	static void abhaken(BlockPos b) {
		WAR.addLast(b);
	}

	private static double flach(BlockPos a, BlockPos b) {
		double x = a.getX() - b.getX(), z = a.getZ() - b.getZ();
		return x * x + z * z;
	}

	private static boolean wasser(ClientLevel level, BlockPos b) {
		return level.getFluidState(b).is(FluidTags.WATER);
	}
}
