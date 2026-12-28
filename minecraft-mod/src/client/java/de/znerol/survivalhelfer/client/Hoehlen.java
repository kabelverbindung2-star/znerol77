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
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;

/**
 * Vordenken beim Erz-Holen: Wohin kommt er zu Fuß durch die Höhle, ohne zu graben, und wo liegt dort Erz an der Wand? Es zählt nur, was
 * er von hier aus sehen kann oder schon gesehen hat: Er geht so weit, wie er sieht, und schaut dann neu. Rechnet im Hintergrund.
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
		private final Set<BlockPos> war, weg;
		final List<Fund> funde = new ArrayList<>();
		/** Der nächste Aussichtspunkt in der Höhle, wo er noch nicht war (null = keine Höhle zu sehen). */
		BlockPos tief;
		/** Geht es zu Fuß nicht weiter: eine Stelle, die er gesehen hat, aber nur mit Brücke, Hochbauen oder Graben erreicht (oder null). */
		BlockPos weiter;
		private final Vec3 auge;
		private volatile boolean fertig;

		Plan(LocalPlayer p, BlockPos start, Predicate<BlockState> erz, int hoehe, Set<BlockPos> war, Set<BlockPos> weg) {
			level = (ClientLevel) p.level();
			auge = p.getEyePosition();
			this.start = start;
			this.erz = erz;
			this.hoehe = hoehe;
			this.war = new HashSet<>(war);
			this.weg = new HashSet<>(weg);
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
						// So weit, wie er sehen kann, am liebsten in Richtung der Erz-Höhe. Sonst zurück zu einer Abzweigung, die er schon gesehen hat
						// Im Hellen ist es nur ein Felsvorsprung, keine Höhle: Dafür läuft er höchstens ein paar Schritte, nicht den halben Berg wieder zurück
						// Unten im eigenen Gang angekommen: nicht für eine Höhle weit oben wieder alles hinauf
						if (n > 5 && !(start.getY() <= hoehe + 10 && b.getY() > start.getY() + 14) && (b.getX() + b.getZ() & 1) == 0 && (n <= 16 || level.getBrightness(LightLayer.SKY, b) <= 7)) {
							boolean sieht = sicht(b), bekannt = !sieht && OFFEN.contains(b);
							double war0 = 40; // weg von da, wo er schon war: weiter hinein statt im Kreis
							for (BlockPos x : war) {
								war0 = Math.min(war0, Math.sqrt(x.distSqr(b)));
							}
							double w = Math.max(0, Math.abs(b.getY() - hoehe) - 12) * 1.5 - war0 + (sieht ? -Math.min(n, 30) : 40 + n)
									+ (weg.stream().anyMatch(x -> x.closerThan(b, 8)) ? 40 : 0); // da ist er schon vorbeigekommen: erst das Neue
							if ((sieht || bekannt) && w < beste + 60 && war.stream().noneMatch(x -> x.closerThan(b, 13)) && geraeumig(b)) {
								if (sieht && (b.getX() & 3) == 0 && OFFEN.size() < 4000) {
									OFFEN.add(b);
								}
								if (w < beste) {
									beste = w;
									tief = b;
								}
							}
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
						if (z != null && schritte.get(z.asLong()) < 0 && !Gemerkt.schutz(z) && !lava(z) && !(n > 2 && Reise.gemieden(z))) {
							schritte.put(z.asLong(), n + 1);
							dran.add(z);
						}
					}
				}
				funde.sort(Comparator.comparingInt(Fund::schritte));
				drueben(schritte);
				if (Boolean.getBoolean("holbot.debug")) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE Höhlen: {} Felder, {} Erze, weiter {}, erstes {}, tief {}, gemerkt {}", schritte.size(), funde.size(), weiter,
							funde.isEmpty() ? null : funde.get(0), tief, OFFEN.size());
				}
			} catch (RuntimeException e) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Höhlen: abgebrochen", e);
			} finally {
				fertig = true;
			}
		}

		/** Schaut rundum: Wo geht die Höhle hinter einem Abgrund, über Wasser oder weiter oben weiter? */
		private void drueben(Long2IntOpenHashMap schritte) {
			if (unten(BlockPos.containing(auge))) {
				for (int i = 0; i < 500; i++) {
					double hoch = 1 - 2 * (i + 0.5) / 500, r = Math.sqrt(1 - hoch * hoch), w = i * 2.399963; // gleichmäßig in alle Richtungen
					Vec3 ende = auge.add(Math.cos(w) * r * 44, hoch * 44, Math.sin(w) * r * 44);
					var h = level.clip(new ClipContext(auge, ende, ClipContext.Block.VISUAL, ClipContext.Fluid.ANY, net.minecraft.world.phys.shapes.CollisionContext.empty()));
					if (h.getType() == net.minecraft.world.phys.HitResult.Type.MISS || h.getLocation().distanceToSqr(auge) < 49) {
						continue;
					}
					BlockPos b = h.getBlockPos().relative(h.getDirection());
					for (int t = 0; t < 4 && !steh(b) && leer(b.below()); t++) {
						b = b.below();
					}
					if (steh(b) && sicht(b) && DRUEBEN.size() < 3000) {
						DRUEBEN.add(b.immutable());
					}
				}
			}
			double beste = 70;
			for (BlockPos b : DRUEBEN) {
				double d = Math.sqrt(b.distSqr(start));
				if (schritte.get(b.asLong()) >= 0 || d < 8) {
					if (d < 8) {
						DRUEBEN.remove(b); // da ist er jetzt
					}
					continue;
				}
				double k = d + Math.max(0, Math.abs(b.getY() - hoehe) - 12) * 1.5 + Math.max(0, b.getY() - start.getY()) * 1.5;
				if (d > 50 || k >= beste || !level.hasChunkAt(b) || !unten(b) || level.getBrightness(LightLayer.SKY, b) > 7 || !steh(b) || lava(b) || Gemerkt.schutz(b)
						|| Reise.gemieden(b) || war.stream().anyMatch(x -> x.closerThan(b, 13)) || !geraeumig(b)) {
					continue;
				}
				beste = k;
				weiter = b;
			}
		}

		private void erzAnDerWand(BlockPos b, int n, Set<BlockPos> gesehen) {
			for (int y = -1; y <= 3; y++) {
				for (int[] d : new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
					BlockPos e = b.offset(d[0], y, d[1]);
					if (y >= 0 && y < 2 && d[0] == 0 && d[1] == 0 || !erz.test(level.getBlockState(e)) || !gesehen.add(e)) {
						continue;
					}
					if (y > 1 && !leer(b.above(y - (d[0] == 0 && d[1] == 0 ? 1 : 0))) || lava(e) || Gemerkt.schutz(e) || !Gesehen.kennt(level, auge, e, 48)) {
						gesehen.remove(e);
						continue;
					}
					funde.add(new Fund(e, b, n));
				}
			}
		}

		/** Eine echte Höhle, nicht nur sein eigener Gang. */
		private boolean geraeumig(BlockPos b) {
			return Hoehlen.geraeumig(level, b);
		}

		/** Sieht er diese freie Stelle von hier aus? */
		private boolean sicht(BlockPos b) {
			Vec3 m = Vec3.atBottomCenterOf(b).add(0, 0.9, 0);
			return m.distanceToSqr(auge) < 48 * 48 && level.clip(new ClipContext(auge, m, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
					net.minecraft.world.phys.shapes.CollisionContext.empty())).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
		}
	}

	/** Stellen in Höhlen, die er gesehen hat (Abzweigungen für später). */
	private static final Set<BlockPos> OFFEN = java.util.concurrent.ConcurrentHashMap.newKeySet();

	/** Stellen, die er gesehen hat, aber zu Fuß nicht erreicht: hinter einem Abgrund, über Wasser, weiter oben. */
	private static final Set<BlockPos> DRUEBEN = java.util.concurrent.ConcurrentHashMap.newKeySet();

	static void vergessen() {
		OFFEN.clear();
		DRUEBEN.clear();
	}

	/** Eine echte Höhle, nicht nur ein gegrabener Gang (b = Fußboden-Luft). */
	static boolean geraeumig(ClientLevel level, BlockPos b) {
		int luft = 0, hoch = 0; // seine Gänge sind nur zwei hoch: wo es oft drei hoch frei ist, ist es eine Höhle
		for (BlockPos l : BlockPos.betweenClosed(b.offset(-3, 0, -3), b.offset(3, 0, 3))) {
			boolean a = level.getBlockState(l).isAir(), m = level.getBlockState(l.above()).isAir(), o = level.getBlockState(l.above(2)).isAir();
			luft += (a ? 1 : 0) + (m ? 1 : 0) + (o ? 1 : 0);
			hoch += a && m && o ? 1 : 0;
		}
		return luft >= 46 && hoch >= 12;
	}

	private Hoehlen() {
	}
}
