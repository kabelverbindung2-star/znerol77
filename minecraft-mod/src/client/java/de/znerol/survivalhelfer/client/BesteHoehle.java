package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Nur mit Cheats (Modus 1 und 2): die beste Höhle im Umkreis. Schaut durch den Boden, fasst alle Hohlräume zu Höhlen zusammen und zählt, wie
 * groß sie sind und wie viel vom gesuchten Erz dort offen an der Wand liegt. Rechnet im Hintergrund.
 */
final class BesteHoehle implements Runnable {
	private static final int S = 4;
	private final ClientLevel level;
	private final BlockPos start;
	private final int weit, hoehe;
	private final Predicate<BlockState> erz;
	private final List<BlockPos> war;
	volatile boolean fertig;
	/** Wohin er gehen soll (null = keine gute Höhle), wie viele Erze dort offen liegen und wie groß sie ist. */
	BlockPos ziel;
	int erze, groesse;

	BesteHoehle(LocalPlayer p, int weit, int hoehe, Predicate<BlockState> erz, List<BlockPos> war) {
		level = (ClientLevel) p.level();
		start = p.blockPosition();
		this.weit = weit;
		this.hoehe = hoehe;
		this.erz = erz;
		this.war = new ArrayList<>(war);
		Thread t = new Thread(this, "Survival-Helfer beste Höhle");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY);
		t.start();
	}

	boolean in(ClientLevel l) {
		return l == level;
	}

	BlockPos von() {
		return start;
	}

	@Override
	public void run() {
		try {
			Set<BlockPos> felder = new HashSet<>(); // x und z in Viererschritten, y genau
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
			for (int x = (start.getX() - weit) / S * S; x <= start.getX() + weit; x += S) {
				for (int z = (start.getZ() - weit) / S * S; z <= start.getZ() + weit; z += S) {
					if (!level.hasChunkAt(m.set(x, 64, z))) {
						continue;
					}
					int oben = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 6;
					boolean luft = false;
					for (int y = oben; y > level.getMinY() + 3; y--) {
						boolean jetzt = level.getBlockState(m.set(x, y, z)).isAir();
						if (!jetzt && luft && level.getBlockState(m).isFaceSturdy(level, m, Direction.UP)) {
							BlockPos b = new BlockPos(x, y + 1, z);
							if (Hoehlen.geraeumig(level, b)) {
								felder.add(b);
							}
						}
						luft = jetzt;
					}
				}
			}
			double best = 0;
			Set<BlockPos> offen = new HashSet<>(felder);
			for (BlockPos a : felder) {
				if (!offen.remove(a)) {
					continue;
				}
				List<BlockPos> hoehle = new ArrayList<>();
				ArrayDeque<BlockPos> dran = new ArrayDeque<>(List.of(a));
				while (!dran.isEmpty()) {
					BlockPos b = dran.poll();
					hoehle.add(b);
					for (int dx = -S; dx <= S; dx += S) {
						for (int dz = -S; dz <= S; dz += S) {
							for (int dy = -4; dy <= 4; dy++) {
								BlockPos n = b.offset(dx, dy, dz);
								if (offen.remove(n)) {
									dran.add(n);
								}
							}
						}
					}
				}
				if (hoehle.size() < 4) {
					continue;
				}
				// Der Teil der Höhle, der am besten liegt: dort sollen auch die Erze sein
				Set<BlockPos> gezaehlt = new HashSet<>();
				double nah = 1e9;
				BlockPos hin = null;
				int lava = 0;
				for (BlockPos b : hoehle) {
					if (war.stream().anyMatch(w -> w.closerThan(b, 24))) {
						continue;
					}
					int hier = erzeBei(b, gezaehlt);
					lava += level.getFluidState(b.offset(2, -1, 2)).is(FluidTags.LAVA) ? 1 : 0;
					double weg = Math.hypot(b.getX() - start.getX(), b.getZ() - start.getZ()) + 1.3 * Math.abs(b.getY() - start.getY()) - Math.min(4, hier) * 8;
					if (weg < nah) {
						nah = weg;
						hin = b;
					}
				}
				if (hin == null) {
					continue;
				}
				double wert = 12 * Math.min(12, gezaehlt.size()) + 0.5 * Math.min(60, hoehle.size()) - 0.7 * nah - 0.4 * Math.max(0, Math.abs(hin.getY() - hoehe) - 20)
						- 3 * Math.min(10, lava) + 40;
				if (wert > best && (gezaehlt.size() >= 3 || hoehle.size() >= 25)) {
					best = wert;
					ziel = hin;
					erze = gezaehlt.size();
					groesse = hoehle.size();
				}
			}
		} catch (RuntimeException e) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Beste Höhle: abgebrochen", e);
		} finally {
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE beste Höhle: ziel {} erze {} groesse {}", ziel, erze, groesse);
			}
			fertig = true;
		}
	}

	/** Erze, die um diese Stelle offen an der Luft liegen. */
	private int erzeBei(BlockPos b, Set<BlockPos> gezaehlt) {
		int n = 0;
		for (BlockPos e : BlockPos.betweenClosed(b.offset(-3, -1, -3), b.offset(3, 4, 3))) {
			if (!erz.test(level.getBlockState(e))) {
				continue;
			}
			for (Direction d : Direction.values()) {
				if (level.getBlockState(e.relative(d)).isAir()) {
					n++;
					gezaehlt.add(e.immutable());
					break;
				}
			}
		}
		return n;
	}
}
