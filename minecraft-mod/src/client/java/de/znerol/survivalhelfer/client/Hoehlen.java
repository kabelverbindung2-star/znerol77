package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Vordenken beim Erz-Holen: Wohin kommt er zu Fuß durch Höhlen, ohne zu graben, und wo liegt dort Erz offen an der Wand? Erst wenn es
 * keine Höhle gibt, gräbt er eine Treppe. Rechnet im Hintergrund.
 */
final class Hoehlen {
	private static final int WEIT = 80, MAX = 220_000;

	/** Ein Erz an der Höhlenwand, von wo aus er es abbaut, und wie viele Schritte es bis dahin sind. */
	record Fund(BlockPos erz, BlockPos steh, int schritte) {
	}

	static final class Plan implements Runnable {
		private final ClientLevel level;
		private final BlockPos start;
		private final Predicate<BlockState> erz;
		private final int hoehe;
		private final Set<BlockPos> war;
		final List<Fund> funde = new ArrayList<>();
		/** Tief unten in einer Höhle, wo er noch nicht war (null = keine Höhle zu Fuß erreichbar). */
		BlockPos tief;
		/** Eine Höhle, an die er erst herangraben muss (null = keine in der Nähe). */
		BlockPos zu;
		private volatile boolean fertig;

		Plan(LocalPlayer p, BlockPos start, Predicate<BlockState> erz, int hoehe, Set<BlockPos> war) {
			level = (ClientLevel) p.level();
			this.start = start;
			this.erz = erz;
			this.hoehe = hoehe;
			this.war = new HashSet<>(war);
			Thread t = new Thread(this, "Survival-Helfer Höhlen");
			t.setDaemon(true);
			t.setPriority(Thread.MIN_PRIORITY);
			t.start();
		}

		boolean fertig() {
			return fertig;
		}

		private boolean leer(BlockPos b) {
			BlockState s = level.getBlockState(b);
			return s.isAir() || s.getFluidState().isEmpty() && s.getCollisionShape(level, b).isEmpty() && !s.is(Blocks.FIRE) && !s.is(Blocks.COBWEB)
					&& !s.is(Blocks.SWEET_BERRY_BUSH);
		}

		private boolean boden(BlockPos b) {
			BlockState s = level.getBlockState(b);
			return s.isFaceSturdy(level, b, Direction.UP) && !s.is(Blocks.MAGMA_BLOCK) && !s.is(Blocks.CACTUS);
		}

		private boolean steh(BlockPos b) {
			return leer(b) && leer(b.above()) && boden(b.below());
		}

		private boolean unten(BlockPos b) {
			return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ()) > b.getY() + 3;
		}

		private boolean lava(BlockPos b) {
			for (Direction d : Direction.values()) {
				if (level.getFluidState(b.relative(d)).is(FluidTags.LAVA)) {
					return true;
				}
			}
			return false;
		}

		@Override
		public void run() {
			try {
				Long2IntOpenHashMap schritte = new Long2IntOpenHashMap();
				schritte.defaultReturnValue(-1);
				ArrayDeque<BlockPos> dran = new ArrayDeque<>();
				Set<BlockPos> gesehen = new HashSet<>();
				dran.add(start);
				schritte.put(start.asLong(), 0);
				double beste = 1e9;
				while (!dran.isEmpty() && schritte.size() < MAX) {
					BlockPos b = dran.poll();
					int n = schritte.get(b.asLong());
					if (unten(b)) {
						erzAnDerWand(b, n, gesehen);
						// Am liebsten nah an der Erz-Höhe und nicht zu weit
						double w = Math.abs(b.getY() - hoehe) * 3 + n;
						if (w < beste && start.getY() - b.getY() + n / 8 > 8 && n > 12 && war.stream().noneMatch(x -> x.closerThan(b, 20))) {
							beste = w;
							tief = b;
						}
					}
					for (Direction d : Direction.Plane.HORIZONTAL) {
						BlockPos v = b.relative(d);
						if (Math.abs(v.getX() - start.getX()) > WEIT || Math.abs(v.getZ() - start.getZ()) > WEIT || !level.hasChunkAt(v)) {
							continue;
						}
						BlockPos z = null;
						if (steh(v)) {
							z = v;
						} else if (leer(b.above(2)) && steh(v.above())) {
							z = v.above();
						} else if (leer(v) && leer(v.above())) {
							for (int i = 1; i <= 3 && leer(v.below(i)); i++) {
								if (steh(v.below(i))) {
									z = v.below(i);
									break;
								}
							}
						}
						if (z != null && schritte.get(z.asLong()) < 0 && !Gemerkt.schutz(z) && !lava(z)) {
							schritte.put(z.asLong(), n + 1);
							dran.add(z);
						}
					}
				}
				if (funde.isEmpty() && tief == null) {
					zugraben(schritte);
				}
				funde.sort(Comparator.comparingInt(Fund::schritte));
				if (Boolean.getBoolean("holbot.debug")) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE Höhlen: {} Felder, {} Erze, erstes {}, tief {}, zu {}", schritte.size(), funde.size(),
							funde.isEmpty() ? null : funde.get(0), tief, zu);
				}
			} catch (RuntimeException e) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Höhlen: abgebrochen", e);
			} finally {
				fertig = true;
			}
		}

		private void erzAnDerWand(BlockPos b, int n, Set<BlockPos> gesehen) {
			for (int y = -1; y <= 3; y++) {
				for (int[] d : new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
					BlockPos e = b.offset(d[0], y, d[1]);
					if (y >= 0 && y < 2 && d[0] == 0 && d[1] == 0 || !erz.test(level.getBlockState(e)) || !gesehen.add(e)) {
						continue;
					}
					if (y > 1 && !leer(b.above(y - (d[0] == 0 && d[1] == 0 ? 1 : 0))) || lava(e) || Gemerkt.schutz(e)) {
						gesehen.remove(e);
						continue;
					}
					funde.add(new Fund(e, b, n));
				}
			}
		}

		/** Oben drüber ist ein See oder Fluss: da gräbt man nicht hinunter. */
		private boolean nass(int x, int z) {
			return !level.getFluidState(new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z)).isEmpty();
		}

		/** Keine offene Höhle: die nächste größere unter ihm, zu der sich das Graben lohnt. */
		private void zugraben(Long2IntOpenHashMap schon) {
			double nah = 60;
			for (int x = -28; x <= 28; x += 2) {
				for (int z = -28; z <= 28; z += 2) {
					if (nass(start.getX() + x, start.getZ() + z)) {
						continue;
					}
					for (int y = start.getY() - 6; y >= Math.max(hoehe - 8, start.getY() - 45); y--) {
						BlockPos b = new BlockPos(start.getX() + x, y, start.getZ() + z);
						double d = Math.max(start.getY() - y, Math.sqrt(x * x + z * z)) + Math.sqrt(x * x + z * z) * 0.3;
						if (d >= nah || !level.hasChunkAt(b) || !steh(b) || !unten(b) || lava(b) || schon.get(b.asLong()) >= 0 || war.stream().anyMatch(w -> w.closerThan(b, 16))) {
							continue;
						}
						int luft = 0;
						for (BlockPos l : BlockPos.betweenClosed(b.offset(-3, 0, -3), b.offset(3, 2, 3))) {
							luft += level.getBlockState(l).isAir() ? 1 : 0;
						}
						if (luft >= 50) {
							nah = d;
							zu = b;
						}
					}
				}
			}
		}
	}

	private Hoehlen() {
	}
}
