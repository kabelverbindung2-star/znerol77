package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Gänge und Räume ablaufen wie ein Spieler: immer zur nächsten Ecke, in die er noch nicht hineingeschaut hat. */
final class Erkunden {
	/** Hier hat er schon hineingeschaut (Fußplätze). */
	private static final LongOpenHashSet BEKANNT = new LongOpenHashSet();
	private static final LongOpenHashSet AUFGEGEBEN = new LongOpenHashSet();
	private static int zuletzt;

	private Erkunden() {
	}

	static void vergessen() {
		BEKANNT.clear();
		AUFGEGEBEN.clear();
	}

	private static boolean leer(ClientLevel level, BlockPos b) {
		BlockState s = level.getBlockState(b);
		return s.getCollisionShape(level, b).isEmpty() && s.getFluidState().isEmpty() || s.is(BlockTags.WOODEN_DOORS);
	}

	private static boolean platz(ClientLevel level, BlockPos b) {
		return leer(level, b) && leer(level, b.above()) && !leer(level, b.below()) && level.getFluidState(b.below()).isEmpty();
	}

	/** Alle paar Ticks: was er von hier aus sieht, ist bekannt. */
	static void umsehen(LocalPlayer p) {
		if (Math.abs(p.tickCount - zuletzt) < 6) {
			return;
		}
		zuletzt = p.tickCount;
		ClientLevel level = (ClientLevel) p.level();
		Vec3 auge = p.getEyePosition();
		laufen(level, p.blockPosition(), 1500, (b, n) -> {
			if (!BEKANNT.contains(b.asLong()) && b.distSqr(p.blockPosition()) < 22 * 22
					&& (b.distSqr(p.blockPosition()) < 4 || Gesehen.sichtbar(level, auge, b.below(), 24) || Gesehen.sichtbar(level, auge, b, 24))) {
				BEKANNT.add(b.asLong());
			}
			return false;
		});
	}

	/** Der nächste Platz, den er zu Fuß erreicht und noch nicht kennt. null = alles gesehen. */
	static BlockPos naechster(LocalPlayer p) {
		BlockPos[] fund = new BlockPos[1];
		laufen((ClientLevel) p.level(), p.blockPosition(), 30000, (b, n) -> {
			if (!BEKANNT.contains(b.asLong()) && !AUFGEGEBEN.contains(b.asLong())) {
				fund[0] = b;
				return true;
			}
			return false;
		});
		return fund[0];
	}

	/** Da kommt er nicht hin: diese Ecke auslassen. */
	static void aufgeben(BlockPos ort) {
		for (BlockPos b : BlockPos.betweenClosed(ort.offset(-1, -1, -1), ort.offset(1, 1, 1))) {
			AUFGEGEBEN.add(b.asLong());
		}
	}

	private interface Besuch {
		boolean fertig(BlockPos b, int schritte);
	}

	/** Breitensuche über alles, was man ohne Graben und Bauen erreicht. */
	private static void laufen(ClientLevel level, BlockPos start, int hoechstens, Besuch was) {
		ArrayDeque<BlockPos> offen = new ArrayDeque<>();
		Long2IntOpenHashMap weit = new Long2IntOpenHashMap();
		BlockPos s = platz(level, start) ? start : platz(level, start.above()) ? start.above() : platz(level, start.below()) ? start.below() : start;
		offen.add(s);
		weit.put(s.asLong(), 0);
		while (!offen.isEmpty() && weit.size() < hoechstens) {
			BlockPos b = offen.poll();
			int n = weit.get(b.asLong());
			if (was.fertig(b, n)) {
				return;
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos k = b.relative(d);
				BlockPos z = null;
				if (platz(level, k)) {
					z = k;
				} else if (leer(level, b.above(2)) && platz(level, k.above())) {
					z = k.above();
				} else if (leer(level, k) && leer(level, k.above())) {
					for (int t = 1; t <= 3 && z == null; t++) {
						if (platz(level, k.below(t))) {
							z = k.below(t);
						} else if (!leer(level, k.below(t))) {
							break;
						}
					}
				}
				if (z != null && !weit.containsKey(z.asLong())) {
					weit.put(z.asLong(), n + 1);
					offen.add(z.immutable());
				}
			}
		}
	}
}
