package de.znerol.survivalhelfer.client;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Reisen über jede Strecke (seit 1.49.0): sucht im Hintergrund einen Weg und läuft ihn. Er kann laufen (auch schräg),
 * springen, über Lücken springen, bis 3 Blöcke fallen, schwimmen, Türen öffnen, sich durchgraben, rückwärts schleichend
 * Brücken bauen und sich hochbauen. Lava, Feuer und Abgründen geht er aus dem Weg. Ist das Ziel weiter weg als die
 * geladene Welt, läuft er ein Stück in die Richtung und plant unterwegs schon das nächste.
 */
final class Reise {
	private Reise() {
	}

	enum Stand { LAEUFT, DA, KEIN_WEG }

	/** Wohin: {@code rest} ist die grobe Entfernung (0 = da), {@code da} sagt, ob dieser Platz reicht. */
	interface Ziel {
		double rest(int x, int y, int z);

		boolean da(int x, int y, int z);

		/** Ein Ziel, zu dem er auch fliegen darf (nur x und z zählen), sonst null. */
		default Vec3 fern() {
			return null;
		}

		/** Höher als hier geht der Weg nicht. */
		default int hoechstens() {
			return 9999;
		}
	}

	private static final int GRENZE = 90_000;
	private static final boolean DEBUG_SCHRITT = new java.io.File("schritt.an").exists();
	private static final double WAAGRECHT = 1.2;

	// ------------------------------------------------------------------ Was ein Block für den Weg bedeutet

	/** Frei, Wasser, fest (mit Abbau-Zeit), gefährlich. */
	private static final int FREI = 0, WASSER = 1, FEST = 2, GEFAHR = 3, LAVA = 4, RAND = 5, TUER = 6;

	private record Art(int typ, boolean boden, double graben, boolean faellt, boolean ersetzbar) {
	}

	private static final Art UNGELADEN = new Art(RAND, false, -1, false, false);

	/** Eine Suche: läuft in einem eigenen Thread, liest nur. */
	private static final class Suche implements Runnable {
		final ClientLevel level;
		final BlockPos start;
		final Ziel ziel;
		final boolean graben;
		final int bloecke;
		/** Wassereimer dabei (und er verdampft hier nicht): er darf von Klippen springen. */
		final boolean mlg;
		private final List<Zone> zonen;
		private final double lavaKosten;
		final List<ItemStack> werkzeug;
		final Map<Long, Integer> sperren;
		final boolean nether;
		final boolean oberwelt;
		/** Teurer darf der Weg nicht werden: dann gar nicht erst weitersuchen. */
		final double deckel = hoechstens;
		final Map<BlockState, Art> arten = new IdentityHashMap<>();
		volatile boolean fertig;
		volatile boolean abbrechen;
		List<BlockPos> weg = List.of();
		/** Kam er bis ans Ziel, oder nur ein Stück in die Richtung? */
		boolean ganz;
		int knoten;
		double kostet;
		private LevelChunk letzterChunk;

		Suche(LocalPlayer p, BlockPos start, Ziel ziel, boolean graben, boolean bauen) {
			this.level = (ClientLevel) p.level();
			this.start = start;
			this.ziel = ziel;
			this.graben = graben;
			this.werkzeug = new ArrayList<>();
			int n = 0;
			for (int i = 0; i < 36; i++) {
				ItemStack s = p.getInventory().getItem(i);
				if (s.isEmpty()) {
					continue;
				}
				if (s.isDamageableItem()) {
					werkzeug.add(s.copy());
				}
				if (Werkbank.bauBlock(s)) {
					n += s.getCount();
				}
			}
			this.bloecke = bauen ? n : 0;
			this.mlg = p.level().dimension() != net.minecraft.world.level.Level.NETHER && p.getHealth() > 6 + 4 * Lernen.gefahr("fall") && Lernen.gefahr("fall") < 2 && !p.isInWater()
					&& Einstellungen.MLG_AB.wert() <= 8 && Werkbank.hat(p, s -> s.is(net.minecraft.world.item.Items.WATER_BUCKET));
			this.sperren = new HashMap<>(SPERREN);
			ZONEN.removeIf(z0 -> System.currentTimeMillis() > z0.bis);
			// Steht er selbst schon darin, hindert sie den Weg nicht mehr; als Ziel bleibt die Stelle aber gesperrt
			this.zonen = level.dimension() == net.minecraft.world.level.Level.OVERWORLD ? ZONEN.stream().filter(z0 -> !z0.mitte.closerThan(start, z0.radius * 0.5)).toList() : List.of();
			Map<Long, Integer> gelernt = new HashMap<>();
			Lernen.wege(gelernt);
			gelernt.forEach((k, v) -> sperren.merge(k, v, Integer::sum));
			GELERNT = gelernt.keySet();
			this.lavaKosten = (level.dimension() == net.minecraft.world.level.Level.OVERWORLD ? 6 : 2.5) * (1 + Lernen.gefahr("lava")); // ein Schritt daneben kostet dort fast immer das Leben
			this.oberwelt = level.dimension() == net.minecraft.world.level.Level.OVERWORLD;
			this.nether = level.dimension() == net.minecraft.world.level.Level.NETHER;
		}

		private Art art(int x, int y, int z) {
			if (y < level.getMinY() || y > level.getMaxY()) {
				return y > level.getMaxY() ? new Art(FREI, false, 0, false, true) : UNGELADEN;
			}
			LevelChunk c = letzterChunk;
			if (c == null || c.getPos().x() != x >> 4 || c.getPos().z() != z >> 4) {
				c = level.getChunkSource().getChunk(x >> 4, z >> 4, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
				if (c == null) {
					return UNGELADEN;
				}
				letzterChunk = c;
			}
			BlockState s = c.getBlockState(new BlockPos(x, y, z));
			return arten.computeIfAbsent(s, k -> bestimmen(k, werkzeug));
		}

		private Art art(BlockPos b) {
			return art(b.getX(), b.getY(), b.getZ());
		}

		/** Kosten, diese Zelle frei zu bekommen: 0 = frei, unter 0 = geht nicht. */
		private double raeumen(int x, int y, int z) {
			Art a = art(x, y, z);
			if (a.typ == FREI) {
				return 0;
			}
			if (a.typ == TUER) {
				return 1;
			}
			if (a.typ != FEST || !graben || a.graben < 0 || Gemerkt.schutz(new BlockPos(x, y, z))) {
				return -1;
			}
			double k = a.graben * grabMal;
			for (int i = 0; i < 5; i++) { // oben und an den vier Seiten
				int t = art(x + SX[i], y + SY[i], z + SZ[i]).typ;
				if (t == LAVA) {
					return -1;
				}
				if (t == WASSER) {
					k += i == 0 ? 40 : 15; // Wasser von oben überflutet den ganzen Gang
				}
			}
			if (art(x, y + 1, z).faellt) {
				k += 5;
			}
			return k;
		}

		private static final int[] SX = {0, 1, -1, 0, 0};
		private static final int[] SY = {1, 0, 0, 0, 0};
		private static final int[] SZ = {0, 0, 0, 1, -1};

		/** Aufschlag für gefährliche Nachbarn (Lava neben dem Weg) und gesperrte Stellen. */
		private double aufschlag(int x, int y, int z) {
			double k = 0;
			for (int i = 1; i < 5; i++) {
				if (art(x + SX[i], y - 1, z + SZ[i]).typ == LAVA || art(x + SX[i], y, z + SZ[i]).typ == LAVA) {
					k += lavaKosten;
				}
			}
			// Offene Höhle statt Gang: dort warten im Dunkeln Monster, lieber den eigenen Gang nehmen
			if (oberwelt && y < 58) {
				int luft = 0;
				for (int i = 1; i < 5; i++) {
					if (art(x + SX[i], y + 1, z + SZ[i]).typ == FREI) {
						luft++;
					}
				}
				if (luft >= 3 || luft == 2 && art(x, y + 3, z).typ == FREI) {
					k += 2;
				}
			}
			Integer s = sperren.get(BlockPos.asLong(x, y, z));
			for (Zone z0 : zonen) {
				if (z0.mitte.distToCenterSqr(x + 0.5, y + 0.5, z + 0.5) < z0.radius * z0.radius) {
					k += 7;
					break;
				}
			}
			return s == null ? k : k + s;
		}

		@Override
		public void run() {
			try {
				suchen();
				if (!ganz && !abbrechen && knoten >= GRENZE) {
					// Verzettelt (dicker Stein, riesige Höhlen, weite Hügel): nochmal, erst möglichst zu Fuß außen herum, sonst zielstrebig
					nochmal(2.2, 3);
					if (!ganz && !abbrechen && (weg.isEmpty() || rest(weg) > ziel.rest(start.getX(), start.getY(), start.getZ()) - 50)) {
						nochmal(25, 1);
					}
				}
			} catch (RuntimeException e) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.warn("Reise: Suche abgebrochen", e);
			} finally {
				fertig = true;
			}
		}

		private double gewicht = 1;
		private double grabMal = Reise.grabMal;

		/** Noch eine Suche mit anderen Regeln; der bessere Weg bleibt (Kosten bis dorthin plus geschätzter Rest). */
		private void nochmal(double wieGierig, double grabenTeurer) {
			List<BlockPos> weg1 = weg;
			double kostet1 = kostet, vorher = grabMal;
			int knoten1 = knoten;
			weg = List.of();
			knoten = 0;
			kostet = 0;
			gewicht = wieGierig;
			grabMal = Reise.grabMal * grabenTeurer;
			schluessel.clear();
			suchen();
			// Auch wenn der neue Weg ganz ankommt: hundert Blöcke Tunnel dauern viel länger, als erst ein Stück oben zu laufen
			boolean tunnel = ganz && !weg1.isEmpty() && ziel.rest(start.getX(), start.getY(), start.getZ()) - rest(weg1) > 12 && kostet1 + rest(weg1) * 5 < kostet;
			if (tunnel || !ganz && !weg1.isEmpty() && (weg.isEmpty() || kostet1 + rest(weg1) * 3 <= kostet + rest(weg) * 3)) {
				weg = weg1;
				kostet = kostet1;
				ganz = false;
			}
			grabMal = vorher;
			knoten += knoten1;
		}

		private double rest(List<BlockPos> w) {
			BlockPos e = w.get(w.size() - 1);
			return ziel.rest(e.getX(), e.getY(), e.getZ());
		}

		private PriorityQueue<double[]> offen;
		private Long2DoubleOpenHashMap kosten;
		private Long2LongOpenHashMap herkunft;
		private final List<Long> schluessel = new ArrayList<>();

		private void dazu(long von, double g, int x, int y, int z, double k) {
			double neu = g + k + aufschlag(x, y, z);
			long nl = BlockPos.asLong(x, y, z);
			if (neu < kosten.get(nl) - 0.01) {
				kosten.put(nl, neu);
				herkunft.put(nl, von);
				schluessel.add(nl);
				offen.add(new double[] {neu + ziel.rest(x, y, z) * WAAGRECHT * gewicht, schluessel.size() - 1, neu});
			}
		}

		private void suchen() {
			offen = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
			kosten = new Long2DoubleOpenHashMap();
			kosten.defaultReturnValue(Double.MAX_VALUE);
			herkunft = new Long2LongOpenHashMap();
			long s = start.asLong();
			kosten.put(s, 0);
			schluessel.add(s);
			double startRest = ziel.rest(start.getX(), start.getY(), start.getZ());
			offen.add(new double[] {startRest, 0, 0});
			long bester = s, naechster = s;
			double besterWert = Double.MAX_VALUE, nah = Double.MAX_VALUE;
			long ende = System.currentTimeMillis() + (gewicht == 1 ? 3000 : 2000);
			while (!offen.isEmpty() && knoten < GRENZE && !abbrechen) {
				double[] kopf = offen.poll();
				long jetzt = schluessel.get((int) kopf[1]);
				double g = kosten.get(jetzt);
				if (kopf[2] > g + 0.01) {
					continue;
				}
				if (gewicht == 1 && kopf[0] > deckel) {
					break; // alles Weitere wäre zu teuer
				}
				if ((++knoten & 1023) == 0 && System.currentTimeMillis() > ende) {
					break;
				}
				int x = BlockPos.getX(jetzt), y = BlockPos.getY(jetzt), z = BlockPos.getZ(jetzt);
				if (ziel.da(x, y, z)) {
					ganz = true;
					bester = jetzt;
					break;
				}
				double wert = ziel.rest(x, y, z) + g * 0.12 + (art(x, y + 1, z).typ == WASSER ? 40 : 0);
				if (wert < besterWert) {
					besterWert = wert;
					bester = jetzt;
				}
				wert = ziel.rest(x, y, z) + g * 0.005 + (art(x, y + 1, z).typ == WASSER ? 40 : 0);
				if (wert < nah) {
					nah = wert;
					naechster = jetzt;
				}
				if (y <= ziel.hoechstens()) {
					nachbarn(jetzt, g, x, y, z);
				}
			}
			if (!ganz && startRest - ziel.rest(BlockPos.getX(bester), BlockPos.getY(bester), BlockPos.getZ(bester)) < 4) {
				bester = naechster; // hartes Gestein ringsum: jeder Schritt kostet mehr, als er näher bringt. Trotzdem hin, sonst steht er hier für immer
			}
			if (abbrechen || !ganz && startRest - ziel.rest(BlockPos.getX(bester), BlockPos.getY(bester), BlockPos.getZ(bester)) < 4) {
				return;
			}
			List<BlockPos> l = new ArrayList<>();
			for (long k = bester; k != s; k = herkunft.get(k)) {
				l.add(BlockPos.of(k));
			}
			l.add(start);
			Collections.reverse(l);
			kostet = kosten.get(bester);
			weg = l;
		}

		private void nachbarn(long von, double g, int x, int y, int z) {
			boolean schwimmt = art(x, y, z).typ == WASSER;
			boolean kannBauen = bloecke > 3 && !schwimmt && !Gemerkt.schutz(new BlockPos(x, y, z));
			boolean[] flach = new boolean[4];
			boolean[] nass = new boolean[4];
			for (int d = 0; d < 4; d++) {
				int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0), nz = z + (d == 2 ? 1 : d == 3 ? -1 : 0);
				Art nf = art(nx, y, nz), nk = art(nx, y + 1, nz), nb = art(nx, y - 1, nz);
				if (nf.typ == RAND || nb.typ == RAND && y > level.getMinY()) {
					continue;
				}
				double kopf = nk.typ == WASSER ? 5 : raeumen(nx, y + 1, nz);
				// Ins Wasser oder im Wasser weiter
				if (nf.typ == WASSER) {
					if (kopf >= 0) {
						// Nur ins Wasser, wenn der Weg außen herum viel länger wäre (man ist dort langsam und wehrlos)
						dazu(von, g, nx, y, nz, (schwimmt ? 2.4 : 9) + kopf);
						nass[d] = schwimmt && kopf == 0;
					}
					continue;
				}
				double fuss = raeumen(nx, y, nz);
				double grabFaktor = schwimmt ? 5 : 1;
				// Geradeaus
				if (kopf >= 0 && fuss >= 0) {
					if (nb.boden) {
						flach[d] = kopf + fuss == 0;
						dazu(von, g, nx, y, nz, 1 + (kopf + fuss) * grabFaktor);
					} else if (kannBauen && nb.ersetzbar) {
						dazu(von, g, nx, y, nz, (nb.typ == LAVA ? 9 : 4.5) + kopf + fuss); // Brücke
					}
				}
				// Eine Stufe hoch
				if (nf.boden) {
					double a = raeumen(x, y + 2, z), b = raeumen(nx, y + 1, nz), c = raeumen(nx, y + 2, nz);
					if (a >= 0 && b >= 0 && c >= 0) {
						dazu(von, g, nx, y + 1, nz, 1.7 + (a + b + c) * grabFaktor);
					}
				}
				// Runter: eine Stufe (auch graben) oder bis 3 Blöcke fallen
				if (kopf >= 0 && fuss >= 0 && !nb.boden || kopf >= 0 && fuss >= 0 && nb.graben >= 0) {
					double k = kopf + fuss;
					for (int t = 1; t <= 3; t++) {
						Art ziel = art(nx, y - t, nz);
						if (ziel.typ == WASSER) {
							dazu(von, g, nx, y - t, nz, 8 + 0.6 * t + k);
							break;
						}
						double r = t == 1 ? raeumen(nx, y - 1, nz) : ziel.typ == FREI ? 0 : -1;
						if (r < 0) {
							break;
						}
						k += r;
						if (art(nx, y - t - 1, nz).boden) {
							dazu(von, g, nx, y - t, nz, 1 + 0.6 * t + k * grabFaktor);
							break;
						}
						if (r > 0) {
							break; // unter dem ausgegrabenen Block ist ein Loch
						}
						if (t == 3 && mlg && !schwimmt && kopf == 0 && fuss == 0) {
							klippe(von, g, nx, y, nz);
						}
					}
				}
				// Über eine Lücke springen (nur wenn der Sturz nicht schlimm wäre)
				if (!schwimmt && nf.typ == FREI && nk.typ == FREI && nb.typ == FREI) {
					int wx = nx + (nx - x), wz = nz + (nz - z);
					if (art(wx, y, wz).typ == FREI && art(wx, y + 1, wz).typ == FREI && art(wx, y - 1, wz).boden
							&& art(x, y + 2, z).typ == FREI && art(nx, y + 2, nz).typ == FREI && art(wx, y + 2, wz).typ == FREI
							&& sturzOk(nx, y - 1, nz)) {
						dazu(von, g, wx, y, wz, 3);
					}
				}
			}
			// Schräg
			for (int i = 0; i < 2; i++) {
				for (int j = 2; j < 4; j++) {
					if (flach[i] && flach[j]) {
						int nx = x + (i == 0 ? 1 : -1), nz = z + (j == 2 ? 1 : -1);
						if (art(nx, y, nz).typ == FREI && art(nx, y + 1, nz).typ == FREI && art(nx, y - 1, nz).boden) {
							dazu(von, g, nx, y, nz, 1.41);
						}
					} else if (nass[i] && nass[j]) {
						int nx = x + (i == 0 ? 1 : -1), nz = z + (j == 2 ? 1 : -1);
						if (art(nx, y, nz).typ == WASSER && art(nx, y + 1, nz).typ == FREI) {
							dazu(von, g, nx, y, nz, 3.4);
						}
					}
				}
			}
			// Hoch und runter auf der Stelle
			if (schwimmt) {
				int o = art(x, y + 1, z).typ;
				double a = art(x, y + 2, z).typ == WASSER ? 0 : raeumen(x, y + 2, z); // oben muss auch der Kopf hinpassen
				if (o == WASSER && a >= 0) {
					dazu(von, g, x, y + 1, z, 1.6 + a * 5);
				}
				if (art(x, y - 1, z).typ == WASSER) {
					dazu(von, g, x, y - 1, z, 6); // tauchen nur, wenn es wirklich sein muss (Luft!)
				}
			} else {
				if (kannBauen) { // jeder erreichte Platz hat Boden, echten oder gerade gebauten
					double o = raeumen(x, y + 2, z);
					if (o >= 0) {
						dazu(von, g, x, y + 1, z, 4.5 + o);
					}
				}
				double u = raeumen(x, y - 1, z);
				if (u > 0 && art(x, y - 2, z).boden && y - 2 > level.getMinY()) {
					dazu(von, g, x, y - 1, z, 6.5 + u); // senkrecht runter: lieber im Zickzack, da sieht er, was unter der nächsten Stufe ist (nur, wenn darunter wieder fester Boden ist)
				}
			}
		}

		/** Von der Klippe springen und unten mit dem Wassereimer landen (oder gleich im Wasser). */
		private void klippe(long von, double g, int x, int y, int z) {
			for (int t = 4; t <= 48; t++) {
				Art a = art(x, y - t, z);
				if (a.typ == WASSER) {
					if (art(x, y - t - 1, z).typ == WASSER) {
						dazu(von, g, x, y - t, z, 8 + 0.12 * t);
					}
					return;
				}
				if (a.typ != FREI) {
					return;
				}
				if (art(x, y - t - 1, z).boden) {
					for (int i = -1; i <= 1; i++) {
						for (int j = -1; j <= 1; j++) {
							int n = art(x + i, y - t, z + j).typ, u = art(x + i, y - t - 1, z + j).typ;
							if (n == LAVA || n == GEFAHR || n == RAND || u == LAVA || u == GEFAHR) {
								return;
							}
						}
					}
					if (t >= 6) { // darunter macht Auto-MLG nichts
						dazu(von, g, x, y - t, z, 9 + 0.12 * t);
					}
					return;
				}
			}
		}

		/** Ein Sturz hier wäre harmlos: höchstens 4 tief, unten kein Feuer und keine Lava. */
		private boolean sturzOk(int x, int y, int z) {
			for (int t = 0; t < 5; t++) {
				Art a = art(x, y - t, z);
				if (a.typ == WASSER || a.boden) {
					return true;
				}
				if (a.typ != FREI) {
					return false;
				}
			}
			return false;
		}
	}

	private static Art bestimmen(BlockState s, List<ItemStack> werkzeug) {
		if (s.isAir()) {
			return new Art(FREI, false, 0, false, true);
		}
		if (s.getFluidState().is(FluidTags.LAVA)) {
			return new Art(LAVA, false, -1, false, true);
		}
		VoxelShape form;
		try {
			form = s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty());
		} catch (RuntimeException e) {
			return new Art(RAND, false, -1, false, false);
		}
		boolean leer = form.isEmpty();
		if (s.getFluidState().is(FluidTags.WATER) && leer) {
			return new Art(s.is(Blocks.BUBBLE_COLUMN) ? GEFAHR : WASSER, false, 0, false, true);
		}
		if (s.is(BlockTags.FIRE) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.POWDER_SNOW)
				|| s.is(Blocks.NETHER_PORTAL) || s.is(Blocks.END_PORTAL) || s.is(Blocks.END_GATEWAY)) {
			return new Art(GEFAHR, false, -1, false, s.canBeReplaced());
		}
		double hoch = leer ? 0 : form.max(Direction.Axis.Y);
		if ((s.getBlock() instanceof DoorBlock && !s.is(Blocks.IRON_DOOR) || s.getBlock() instanceof FenceGateBlock)) {
			return new Art(s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN) ? FREI : TUER, false, 1, false, false);
		}
		double grab = grabZeit(s, werkzeug);
		if (s.is(Blocks.COBWEB)) {
			return new Art(FEST, false, grab, false, false);
		}
		if (leer || hoch <= 0.2 && !(s.getBlock() instanceof TrapDoorBlock)) {
			return new Art(FREI, false, 0, false, s.canBeReplaced());
		}
		boolean gefaehrlich = s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.CACTUS) || s.is(BlockTags.CAMPFIRES);
		// Auf Spitzen, Ketten, Scheiben und Stangen steht man nicht sicher: zu schmal
		boolean breit = !leer && form.max(Direction.Axis.X) - form.min(Direction.Axis.X) >= 0.6 && form.max(Direction.Axis.Z) - form.min(Direction.Axis.Z) >= 0.6;
		boolean boden = hoch <= 1.01 && hoch >= 0.4 && breit && !gefaehrlich && !s.is(BlockTags.LEAVES) || s.is(BlockTags.LEAVES);
		return new Art(FEST, boden, grab, s.getBlock() instanceof FallingBlock, false);
	}

	/** Abbau-Kosten (eine Einheit = ein Block laufen) mit dem besten Werkzeug, unter 0 = nicht anfassen. */
	private static double grabZeit(BlockState s, List<ItemStack> werkzeug) {
		float hart = s.getBlock().defaultDestroyTime();
		if (hart < 0 || s.hasBlockEntity() || s.is(BlockTags.BEDS) || s.is(Blocks.TNT) || s.is(Blocks.OBSIDIAN) || s.is(Blocks.CRYING_OBSIDIAN)) {
			return -1;
		}
		double ticks = hart * (s.requiresCorrectToolForDrops() ? 100 : 30);
		for (ItemStack w : werkzeug) {
			float tempo = w.getDestroySpeed(s);
			boolean passt = !s.requiresCorrectToolForDrops() || w.isCorrectToolForDrops(s);
			ticks = Math.min(ticks, hart * (passt ? 30 : 100) / Math.max(1F, tempo));
		}
		if (ticks > 400) {
			return -1;
		}
		boolean silberfisch = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().startsWith("infested_");
		return (ticks + 8) / 4.5 + (silberfisch ? 20 : 0);
	}

	// ------------------------------------------------------------------ Aufträge

	private static final java.util.concurrent.ExecutorService THREAD = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Survival-Helfer Reise");
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY + 1);
		return t;
	});

	private static Ziel ziel;
	/** Wohin er zuletzt wollte, wenn es eine bestimmte Stelle war, sonst null. */
	static BlockPos zielPunkt;
	private static boolean darfGraben = true;
	private static boolean darfBauen = true;
	/** Teurer als das (1 = ein Block laufen): lieber lassen. */
	private static boolean luftHolen;
	private static boolean nassGeplant;
	private static double hoechstens = Double.MAX_VALUE;
	private static Suche suche;
	private static Suche voraus;
	private static List<BlockPos> weg = List.of();
	private static boolean ganz;
	private static int i;
	private static int stecken;
	private static int fehlversuche;
	private static int schrittTicks;
	private static int abseits;
	private static Vec3 letztePos = Vec3.ZERO;
	private static float gehBlick = 12F;
	private static int blickWechsel;
	private static boolean brueckeRueckwaerts;
	private static int zuTief;
	private static BlockPos turmAb;
	/** Stellen, die nicht geklappt haben: Aufschlag für die nächste Suche. */
	/** Zellen, um die er aus Erfahrung einen Bogen macht ({@link Lernen}): auch nicht quer darüber abkürzen. */
	private static java.util.Set<Long> GELERNT = java.util.Set.of();
	private static final Map<Long, Integer> SPERREN = new HashMap<>();

	/** Hier lieber außen herum: ein Monster-Spawner oder ein Haufen Monster, vor dem er gerade geflohen ist. */
	private record Zone(BlockPos mitte, double radius, long bis) {
	}

	private static final List<Zone> ZONEN = new java.util.concurrent.CopyOnWriteArrayList<>();

	static void meiden(BlockPos mitte, double radius, int ticks) {
		double r = radius;
		for (Zone z0 : ZONEN) {
			if (z0.mitte.closerThan(mitte, 6) && System.currentTimeMillis() < z0.bis) {
				r = Math.max(r, z0.radius); // eine größere Sperre nicht wieder kleiner machen
			}
		}
		ZONEN.removeIf(z0 -> z0.mitte.closerThan(mitte, 6));
		ZONEN.add(new Zone(mitte.immutable(), r, System.currentTimeMillis() + ticks * 50L));
	}
	/** Fertig geplant, aber der Weg führt nur ein Stück in die Richtung und nicht bis ans Ziel? */
	static boolean nurTeilweg() {
		return suche == null && !ganz;
	}

	/** Liegt diese Stelle gerade in so einer Ecke? */
	static boolean gemieden(BlockPos b) {
		for (Zone z0 : ZONEN) {
			if (System.currentTimeMillis() < z0.bis && z0.mitte.closerThan(b, z0.radius)) {
				return true;
			}
		}
		return false;
	}

	private static String was = "";
	static boolean fehltBau;

	/** Bis auf {@code nah} Blöcke an diese Stelle heran. */
	static void zu(BlockPos z, double nah) {
		zu(z, nah, false);
	}

	/** Mit {@code trocken} zählt eine Stelle im Wasser nicht als angekommen: Im Schwimmen baut man fünfmal so langsam ab. */
	static void zu(BlockPos z, double nah, boolean trocken) {
		net.minecraft.world.level.Level welt = Minecraft.getInstance().level;
		starten(new Ziel() {
			@Override
			public double rest(int x, int y, int zz) {
				double dx = Math.abs(x - z.getX()), dz = Math.abs(zz - z.getZ()), dy = Math.abs(y - z.getY());
				return Math.max(dx, dz) + 0.41 * Math.min(dx, dz) + dy * 1.1;
			}

			@Override
			public boolean da(int x, int y, int zz) {
				double dx = x - z.getX(), dz = zz - z.getZ(), dy = y - z.getY();
				return dx * dx + dy * dy + dz * dz <= nah * nah && !(trocken && welt.getFluidState(new BlockPos(x, y, zz)).is(FluidTags.WATER));
			}
		});
		zielPunkt = z.immutable();
	}

	/** Zu einer Stelle an der Oberfläche: von unten erst hinauf und dann hin, statt tief durch die Höhlen. {@code hoehe} = ungefähr so hoch liegt sie. */
	static void zuOben(int zx, int zz, int hoehe, double nah) {
		int ab = hoehe - 8;
		starten(new Ziel() {
			@Override
			public Vec3 fern() {
				return new Vec3(zx, 0, zz);
			}

			@Override
			public double rest(int x, int y, int z) {
				double dx = Math.abs(x - zx), dz = Math.abs(z - zz);
				return Math.max(dx, dz) + 0.41 * Math.min(dx, dz) + Math.max(0, ab - y) * 2.5;
			}

			@Override
			public boolean da(int x, int y, int z) {
				double dx = x - zx, dz = z - zz;
				return y >= ab && dx * dx + dz * dz <= nah * nah;
			}
		});
	}

	/** Irgendwohin an der Oberfläche der Oberwelt; in den anderen Welten ist die Höhe egal. */
	static void zuOben(LocalPlayer p, int zx, int zz, double nah) {
		if (p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD) {
			zuOben(zx, zz, 62, nah);
		} else {
			zuXZ(zx, zz, nah);
		}
	}

	/** Zu einer Stelle, egal auf welcher Höhe. */
	static void zuXZ(int zx, int zz, double nah) {
		zuXZ(zx, zz, nah, 9999);
	}

	/** Das Ziel darf höchstens auf dieser Höhe liegen (unten im Berg: nicht die eigene Treppe wieder ganz hinauf). */
	static void zuXZ(int zx, int zz, double nah, int hoechstensY) {
		net.minecraft.world.level.Level welt = Minecraft.getInstance().level;
		starten(new Ziel() {
			@Override
			public int hoechstens() {
				return hoechstensY;
			}

			@Override
			public Vec3 fern() {
				return new Vec3(zx, 0, zz);
			}

			@Override
			public double rest(int x, int y, int z) {
				double dx = Math.abs(x - zx), dz = Math.abs(z - zz);
				return Math.max(dx, dz) + 0.41 * Math.min(dx, dz) + Math.max(0, y - hoechstensY);
			}

			@Override
			public boolean da(int x, int y, int z) {
				double dx = x - zx, dz = z - zz;
				return dx * dx + dz * dz <= nah * nah && (hoechstensY == 9999 || y <= hoechstensY && !welt.getFluidState(new BlockPos(x, y, z)).is(FluidTags.WATER));
			}
		});
	}

	static void starten(Ziel z) {
		stopp();
		zielPunkt = null;
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE los nach {} von {}", z.fern(), StackWalker.getInstance().walk(st -> st.skip(1).limit(4).map(x -> x.getMethodName() + ":" + x.getLineNumber()).toList()));
		}
		SPERREN.clear();
		fehlversuche = 0;
		fehltBau = false;
		ziel = z;
		darfGraben = true;
		darfBauen = true;
		grabMal = 1;
		hoechstens = Double.MAX_VALUE;
		vorratPruefen = false;
		brauchtBloecke = 0;
	}

	/** Nach {@link #zu}: nichts kaputt machen und nichts hinsetzen (z. B. beim Umschauen oben). */
	static void nurLaufen() {
		darfGraben = false;
		darfBauen = false;
	}

	private static double grabMal = 1;

	/** Nach {@link #zu}: lieber außen herum laufen als durch den Stein (beim Suchen sieht er im Gang nichts). */
	static void imOffenen() {
		grabMal = 3;
	}

	private static boolean vorratPruefen;
	/** So viele Blöcke sollte er dabeihaben (nur nach {@link #vorratPruefen}, wenn KEIN_WEG kam). */
	static int brauchtBloecke;

	/** Nach {@link #zu}: nicht mit zu wenig Blöcken auf eine lange Brücke gehen, sondern vorher KEIN_WEG und {@link #brauchtBloecke}. */
	static void vorratPruefen() {
		vorratPruefen = true;
	}

	/** So viele Blöcke muss er auf diesem Weg setzen. */
	private static int setzt(ClientLevel level, List<BlockPos> w) {
		int n = 0;
		for (int k = 1; k < w.size(); k++) {
			BlockPos a = w.get(k - 1), b = w.get(k);
			int weite = Math.abs(a.getX() - b.getX()) + Math.abs(a.getZ() - b.getZ());
			if (weite == 0 ? b.getY() > a.getY() : weite == 1 && b.getY() >= a.getY() && art(level, b).typ != WASSER && art(level, b.below()).typ != FEST) {
				n++;
			}
		}
		return n;
	}

	/** Nach {@link #zu}: aufgeben, wenn der Weg aufwendiger ist. */
	static void hoechstens(double kosten) {
		hoechstens = kosten;
	}

	static Ziel ziel() {
		return ziel;
	}

	static boolean unterwegs() {
		return ziel != null;
	}

	static void stopp() {
		if (suche != null) {
			suche.abbrechen = true;
		}
		if (voraus != null) {
			voraus.abbrechen = true;
		}
		suche = null;
		voraus = null;
		weg = List.of();
		i = 0;
		ziel = null;
		turmAb = null;
		brueckeRueckwaerts = false;
	}

	/** Nach einem Kampf oder Essen: vom jetzigen Platz neu planen (das Ziel bleibt). */
	static void neuPlanen() {
		if (suche != null) {
			suche.abbrechen = true;
		}
		if (voraus != null) {
			voraus.abbrechen = true;
		}
		suche = null;
		voraus = null;
		weg = List.of();
		i = 0;
		turmAb = null;
		brueckeRueckwaerts = false;
	}

	/** Was er gerade macht, für die Anzeige. */
	static String was() {
		return was;
	}

	/** Der Rest vom Weg (zum Zeichnen). */
	static List<BlockPos> rest() {
		return i < weg.size() ? weg.subList(Math.max(0, i), weg.size()) : List.of();
	}

	private static BlockPos grabZelle;
	private static int grabTicks;

	private static BlockPos standort(LocalPlayer p) {
		ClientLevel level = (ClientLevel) p.level();
		BlockPos b = p.blockPosition();
		if (p.getY() - b.getY() > 0.4 && !level.getBlockState(b).getCollisionShape(level, b).isEmpty()) {
			return b.above(); // steht auf einer Stufe, Truhe …
		}
		if (!p.isInWater() && level.getBlockState(b.below()).getCollisionShape(level, b.below()).isEmpty()) {
			// Steht am Rand: der Block, der ihn wirklich trägt. Auch wenn darüber etwas Schmales steht (Tropfstein, Spitze, Zaun) oder er nur
			// mit einer Ecke darauf steht. Sonst hält er die Luft neben der Kante für seinen Platz und läuft hinunter
			if (p.onGround()) {
				BlockPos halt = null;
				double nah = 9;
				for (BlockPos u : BlockPos.betweenClosed(b.offset(-1, -1, -1), b.offset(1, -1, 1))) {
					VoxelShape form = level.getBlockState(u).getCollisionShape(level, u);
					double weit = Vec3.atBottomCenterOf(u).subtract(p.position()).horizontalDistance();
					if (weit < nah && !form.isEmpty() && Math.abs(p.getY() - u.getY() - form.max(Direction.Axis.Y)) < 0.05
							&& form.bounds().move(u).inflate(0, 0.1, 0).intersects(p.getBoundingBox())) {
						nah = weit;
						halt = u.above();
					}
				}
				if (halt != null) {
					return halt;
				}
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = b.relative(d);
				VoxelShape niedrig = level.getBlockState(n).getCollisionShape(level, n);
				if (!niedrig.isEmpty() && Math.abs(p.getY() - n.getY() - niedrig.max(Direction.Axis.Y)) < 0.05 && p.getY() - n.getY() > 0.4
						&& Vec3.atBottomCenterOf(n).subtract(p.position()).horizontalDistance() < 0.85) {
					return n.above(); // am Rand von Seelensand, Schlamm, einer Stufe …: der Block ist niedriger, er steht trotzdem darauf
				}
				if (!level.getBlockState(n.below()).getCollisionShape(level, n.below()).isEmpty()
						&& level.getBlockState(n).getCollisionShape(level, n).isEmpty()
						&& Vec3.atBottomCenterOf(n).subtract(p.position()).horizontalDistance() < 0.85) {
					return n;
				}
			}
		}
		return b;
	}

	/** Ein Tick Reisen. */
	static Stand tick(Minecraft mc, LocalPlayer p) {
		if (ziel == null) {
			return Stand.DA;
		}
		Vec3 fern = ziel.fern();
		if (fern != null && p.tickCount % 10 == 0 && Flug.starten(p, fern.x, fern.z)) {
			los(mc);
			return Stand.LAEUFT; // weite Strecke und Elytra dabei: ab hier fliegt er
		}
		ClientLevel level = (ClientLevel) p.level();
		BlockPos hier = standort(p);
		if (p.isUnderWater() && p.getAirSupply() < 90) {
			// Luft wird knapp: erst auftauchen
			neuPlanen();
			los(mc);
			mc.options.keyJump.setDown(true);
			was = "taucht auf, um Luft zu holen";
			return Stand.LAEUFT;
		}
		if (i >= weg.size()) {
			if (suche == null) {
				los(mc);
				if (ziel.da(hier.getX(), hier.getY(), hier.getZ())) {
					stopp();
					return Stand.DA;
				}
				if (!p.onGround() && !p.isInWater()) {
					return Stand.LAEUFT;
				}
				if (voraus != null && voraus.fertig && !voraus.weg.isEmpty() && voraus.weg.get(0).distManhattan(hier) <= 2) {
					suche = voraus;
				} else {
					suche = new Suche(p, hier, ziel, darfGraben, darfBauen);
					THREAD.submit(suche);
				}
				voraus = null;
			}
			if (!suche.fertig) {
				bremsen(mc, p);
				was = "überlegt den Weg";
				return Stand.LAEUFT;
			}
			Suche s = suche;
			suche = null;
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE weg={} ganz={} knoten={} kosten={} von={} bis={}", s.weg.size(), s.ganz,
						s.knoten, (int) s.kostet, s.start, s.weg.isEmpty() ? null : s.weg.get(s.weg.size() - 1));
			}
			if (s.kostet > hoechstens) {
				stopp();
				return Stand.KEIN_WEG;
			}
			if (s.weg.isEmpty()) {
				fehltBau = s.bloecke <= 3;
				if (++fehlversuche >= 3) {
					stopp();
					return Stand.KEIN_WEG;
				}
				SPERREN.clear();
				return Stand.LAEUFT;
			}
			if (vorratPruefen) {
				int n = setzt(level, s.weg);
				if (!s.ganz) { // erst ein Stück geplant: hochrechnen
					double ab = ziel.rest(s.start.getX(), s.start.getY(), s.start.getZ());
					BlockPos e = s.weg.get(s.weg.size() - 1);
					double geschafft = ab - ziel.rest(e.getX(), e.getY(), e.getZ());
					n = geschafft > 1 ? (int) (n * Math.min(4, ab / geschafft)) : n;
				}
				n = Math.min(n + n / 10 + 4, 300);
				if (n > 12 && Griff.zaehlen(p, Werkbank::bauBlock) < n) {
					stopp();
					brauchtBloecke = n + 24; // etwas mehr holen, sonst reicht es nach dem Umplanen wieder knapp nicht
					return Stand.KEIN_WEG;
				}
			}
			weg = s.weg;
			ganz = s.ganz;
			nassGeplant = p.isInWater();
			i = Math.min(1, weg.size() - 1);
			schrittTicks = 0;
			stecken = 0;
			abseits = 0;
			letztePos = p.position();
		}
		// Unterwegs schon das nächste Stück planen, damit er nicht stehen bleibt
		if (!ganz && voraus == null && weg.size() - i < 25 && suche == null) {
			voraus = new Suche(p, weg.get(weg.size() - 1), ziel, darfGraben, darfBauen);
			THREAD.submit(voraus);
		}
		return gehen(mc, p, level);
	}

	private static void bremsen(Minecraft mc, LocalPlayer p) {
		HolBot.tastenLos(mc);
		mc.options.keyShift.setDown(false);
		if (p.tickCount % 40 == 0) {
			gehBlick = (float) Mensch.zufall(5, 18);
		}
	}

	/** Tasten loslassen und den Abbau beenden. */
	private static void los(Minecraft mc) {
		HolBot.tastenLos(mc);
		mc.options.keyShift.setDown(false);
	}

	private static Stand misslungen(Minecraft mc, LocalPlayer p, String grund) {
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE neu: {} bei {} nach {}", grund, p.position(), i < weg.size() ? weg.get(i) : null);
		}
		if (i < weg.size()) {
			SPERREN.merge(weg.get(i).asLong(), 25, Integer::sum);
		}
		Sicht.loslassen(mc);
		Sicht.wegVergessen();
		los(mc);
		neuPlanen();
		if (++fehlversuche > 12) {
			stopp();
			return Stand.KEIN_WEG;
		}
		return Stand.LAEUFT;
	}

	private static Map<BlockState, Art> jetztArten = new IdentityHashMap<>();
	private static int artenAlter;

	/** Wie {@link Suche#art}, für die Ausführung (Werkzeug spielt hier keine Rolle). */
	private static Art art(ClientLevel level, BlockPos b) {
		return jetztArten.computeIfAbsent(level.getBlockState(b), k -> bestimmen(k, List.of()));
	}

	private static boolean passt(LocalPlayer p, BlockPos b, double nah) {
		double d = Vec3.atBottomCenterOf(b).subtract(p.position()).horizontalDistance();
		if (p.isInWater()) {
			return d < nah && Math.abs(p.getY() - b.getY()) < 1.1;
		}
		ClientLevel level = (ClientLevel) p.level();
		double dy = p.getY() - bodenHoehe(level, b);
		int unten = art(level, b.below()).typ;
		return d < nah && dy > -0.1 && dy < 0.8 && (unten == FEST || art(level, b).typ == WASSER);
	}

	/** Schritt von a nach b, bei dem gebaut oder senkrecht gearbeitet wird? */
	private static boolean besonders(ClientLevel level, BlockPos a, BlockPos b) {
		return a.getX() == b.getX() && a.getZ() == b.getZ() || art(level, b.below()).typ != FEST && art(level, b).typ != WASSER
				|| a.distManhattan(b) == 2 && a.getY() == b.getY() && (a.getX() == b.getX() || a.getZ() == b.getZ());
	}

	private static Stand gehen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		schrittTicks++;
		// Erreichte Wegpunkte abhaken (auch welche, die er schon überholt hat)
		int vorher = i;
		for (int k = Math.min(weg.size() - 1, i + 4); k >= i; k--) {
			BlockPos b = weg.get(k);
			boolean genau = k + 1 < weg.size() && besonders(level, b, weg.get(k + 1));
			if (passt(p, b, genau ? 0.3 : k == i ? 0.5 : 0.35) && (p.onGround() || p.isInWater() || !genau)
					&& (k == i || strecke(level, i, k))) {
				i = k + 1;
				break;
			}
		}
		// Abkürzung genommen: Wegpunkte überspringen, an denen er schon vorbei ist
		for (int k = Math.min(weg.size() - 1, i + 16); i == vorher && k > i; k--) {
			if (Vec3.atBottomCenterOf(weg.get(k)).subtract(p.position()).horizontalDistance()
					<= Vec3.atBottomCenterOf(weg.get(i)).subtract(p.position()).horizontalDistance()
					&& (nurGehen(level, i, k) && gerader(level, p.position(), weg.get(k)) || p.isInWater() && schwimmstrecke(level, i, k))) {
				i = k;
			}
		}
		if (i != vorher) {
			schrittTicks = 0;
			stecken = 0;
			turmAb = null;
			Sicht.loslassen(mc);
			fehlversuche = Math.max(0, fehlversuche - 1);
			letztePos = p.position();
		}
		if (i >= weg.size()) {
			brueckeRueckwaerts = false;
			boolean amZiel = ganz;
			weg = List.of();
			i = 0;
			if (amZiel) {
				stopp();
				los(mc);
				return Stand.DA;
			}
			return Stand.LAEUFT;
		}
		BlockPos nach = weg.get(i);
		BlockPos von = weg.get(Math.max(0, i - 1));
		int dy = nach.getY() - von.getY();
		int weite = Math.abs(nach.getX() - von.getX()) + Math.abs(nach.getZ() - von.getZ());
		boolean schwimmt = p.isInWater() || art(level, nach).typ == WASSER;
		if (DEBUG_SCHRITT) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("SCHRITT {} von {} nach {} | {} {} {} v={} boden={} shift={} up={} jump={} was={}", i, von.toShortString(), nach.toShortString(),
					String.format("%.2f", p.getX()), String.format("%.2f", p.getY()), String.format("%.2f", p.getZ()), p.getDeltaMovement(), p.onGround(), p.isShiftKeyDown(), mc.options.keyUp.isDown(), mc.options.keyJump.isDown(), was);
		}

		// Weit vom Weg ab (gestoßen, gefallen)? Neu planen
		Vec3 zu = Vec3.atBottomCenterOf(nach).subtract(p.position());
		if (zu.horizontalDistance() > 3.2 || Math.abs(zu.y) > 3.5 && p.onGround() && !(dy < -3 && Math.abs(p.getY() - von.getY()) < 1.5)) {
			if (++abseits > 8) {
				return misslungen(mc, p, "abseits");
			}
		} else {
			abseits = 0;
		}
		// Eine Stufe hinuntergefallen: der nächste Schritt ist jetzt zu hoch, da hilft kein Hüpfen
		if (p.onGround() && !schwimmt && !(weite == 0 && dy > 0) && art(level, nach.below()).typ == FEST && bodenHoehe(level, nach) - p.getY() > 1.3
				|| p.onGround() && !schwimmt && weite > 0 && nach.getY() - p.getY() > 1.6) {
			if (++zuTief > (haengt() ? 2 : 12)) {
				zuTief = 0;
				return misslungen(mc, p, "zu tief");
			}
		} else if (p.onGround()) {
			zuTief = 0;
		}
		if (schrittTicks > 20 * (p.isUnderWater() ? 60 : 25)) { // unter Wasser gräbt man viel langsamer
			return misslungen(mc, p, "dauert zu lange");
		}

		// 1. Zellen frei machen
		BlockPos zelle = blockiert(level, von, nach, dy, weite);
		if (zelle != null) {
			Art a = art(level, zelle);
			if (a.typ == LAVA || a.typ == GEFAHR || a.typ == RAND) {
				return misslungen(mc, p, "gefährlich: " + level.getBlockState(zelle).getBlock());
			}
			mc.options.keyShift.setDown(false);
			if (a.typ == TUER) {
				was = "öffnet eine Tür";
				tuer(mc, p, zelle);
				return Stand.LAEUFT;
			}
			for (Direction d : Direction.values()) {
				if (level.getFluidState(zelle.relative(d)).is(FluidTags.LAVA)) {
					return misslungen(mc, p, "Lava hinter dem Block");
				}
			}
			if (p.isUnderWater() && !nassGeplant) {
				// Der Gang ist vollgelaufen: das war nicht der Plan, neu überlegen (unter Wasser graben ist teuer)
				nassGeplant = true;
				Sicht.loslassen(mc);
				neuPlanen();
				return Stand.LAEUFT;
			}
			was = "gräbt sich durch";
			// Erst an den Platz gehen, von dem aus er gräbt
			if (!passt(p, von, weite == 0 && dy < 0 ? 0.24 : 0.75) && !p.isInWater() && schrittTicks < 100) {
				if (p.onGround() && !von.equals(p.blockPosition()) && (art(level, von).typ == FEST || art(level, von.above()).typ == FEST)) {
					HolBot.tastenLos(mc);
					Sicht.loslassen(mc);
					neuPlanen(); // auf seinen Platz ist Kies gerutscht: nicht dagegenlaufen, von hier aus neu überlegen
					return Stand.LAEUFT;
				}
				// Ist er eine Stufe heruntergerutscht, muss er wieder hinaufhüpfen
				double hoch = bodenHoehe(level, von) - p.getY();
				laufe(mc, p, Vec3.atBottomCenterOf(von), false, p.onGround() && hoch > 0.6 && hoch < 1.3 && p.horizontalCollision);
				return Stand.LAEUFT;
			}
			HolBot.tastenLos(mc);
			if (p.isInWater()) {
				// Schwimmend gräbt man fünfmal langsamer: hinstellen, solange die Luft reicht
				if (p.getAirSupply() < 80) {
					luftHolen = true;
				} else if (p.getAirSupply() > 220) {
					luftHolen = false;
				}
				if (!luftHolen && (art(level, p.blockPosition().below()).typ == FEST || art(level, p.blockPosition().below(2)).typ == FEST)) {
					mc.options.keyJump.setDown(false);
				}
			}
			BlockPos zf = zelle;
			int r = Sicht.durch(mc, p, zelle, 19F, b -> b.distManhattan(zf) <= 2 && !b.equals(p.blockPosition().below())
					&& (level.getBlockState(b).canBeReplaced() && level.getFluidState(b).isEmpty() // Laubhaufen, Gras: einfach weghauen
					|| art(level, b).graben >= 0 && art(level, b).typ == FEST && !lavaAn(level, b)));
			// Kommt er an diesen Block nicht heran (etwas ist im Weg, das er nicht abbauen darf), nicht ewig davorstehen
			grabTicks = zelle.equals(grabZelle) ? grabTicks + 1 : 0;
			grabZelle = zelle;
			if (grabTicks > 70 + 12 * a.graben && !p.isInWater()) {
				grabTicks = 0;
				return misslungen(mc, p, "Block geht nicht weg");
			}
			if (schrittTicks % 60 == 59 && Boolean.getBoolean("holbot.debug")) {
				var fk = Sicht.fadenkreuz(p);
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE gräbt lange: {} {} von {} nach {} r={} imWeg={} kreuz={} bei={} boden={} gemerkt={}", zelle, level.getBlockState(zelle).getBlock(), von.toShortString(), nach.toShortString(), r, Sicht.imWeg, fk == null ? null : fk.getBlockPos().toShortString(), p.position(), p.onGround(), mc.gameMode.isDestroying());
			}
			if (r == Sicht.NICHT_ZU_SEHEN || r == Sicht.IM_WEG && Sicht.imWeg != null && art(level, Sicht.imWeg).graben < 0 && !level.getBlockState(Sicht.imWeg).canBeReplaced()) {
				return misslungen(mc, p, "Block nicht zu sehen");
			}
			return Stand.LAEUFT;
		}
		Sicht.loslassen(mc);

		// 2. Senkrecht: hochbauen, oder unten durchgegraben und fallen
		if (weite == 0 && !schwimmt) {
			if (dy > 0) {
				was = "baut sich hoch";
				return hochbauen(mc, p, level, von);
			}
			los(mc);
			return Stand.LAEUFT; // Block unter den Füßen ist weg: er fällt
		}

		// 3. Boden fehlt: Brücke bauen
		BlockPos boden = nach.below();
		boolean luecke = weite == 2 && dy == 0 && (von.getX() == nach.getX() || von.getZ() == nach.getZ());
		if (!schwimmt && !luecke && art(level, boden).typ != FEST) {
			if (dy < 0) {
				return misslungen(mc, p, "Boden weg");
			}
			was = "baut eine Brücke";
			return bruecke(mc, p, level, von, nach);
		}
		// Auf der Brücke rückwärts weiterschleichen, wenn gleich der nächste Brückenblock kommt
		if (brueckeRueckwaerts) {
			if (i + 1 < weg.size() && nach.getY() == weg.get(i + 1).getY() && art(level, weg.get(i + 1).below()).typ != FEST
					&& weg.get(i + 1).getX() - nach.getX() == nach.getX() - von.getX() && weg.get(i + 1).getZ() - nach.getZ() == nach.getZ() - von.getZ()) {
				if (!schnellBruecke(mc, p, level, von, nach)) {
					rueckwaerts(mc, p, von, nach);
				}
				return Stand.LAEUFT;
			}
			brueckeRueckwaerts = false;
		}

		// 4. Laufen
		boolean gefahr = lavaNah(level, p.blockPosition()) || lavaNah(level, nach);
		mc.options.keyShift.setDown(false);
		int zielIndex = i;
		stoesstAn = p.horizontalCollision && p.onGround() ? stoesstAn + 1 : Math.max(0, stoesstAn - 1);
		if (!p.horizontalCollision || Math.hypot(p.getX() - haengtX, p.getZ() - haengtZ) > 0.25) {
			haengtX = p.getX();
			haengtZ = p.getZ();
			haengtSeit = p.tickCount;
		}
		// Hüpft er an einer Stufe und bleibt mit der Schulter am Block daneben hängen, ist er kaum am Boden: das zählt auch
		boolean haengt = haengt();
		if (haengt) {
			genauBis = Math.max(genauBis, p.tickCount + 10);
		}
		if (!luecke && !gefahr && stoesstAn < 6 && !haengt) { // hängt er an einer Ecke: erst genau den nächsten Schritt machen
			for (int k = i; k <= Math.min(weg.size() - 1, i + 14); k++) {
				if (!nurGehen(level, i, k)) {
					break;
				}
				if (gerader(level, p.position(), weg.get(k))) {
					zielIndex = k; // weiter schauen: hinter einer Ecke kann es wieder gerade gehen
				}
			}
		}
		Vec3 punkt = Vec3.atBottomCenterOf(weg.get(zielIndex));
		boolean bald = gefahr; // gleich kommt Lava oder ein Abgrund: vorher den Schwung herausnehmen, sonst rutscht er in der Kurve hinein
		for (int k = i + 1; k <= Math.min(weg.size() - 1, i + 3) && !bald; k++) {
			bald = lavaNah(level, weg.get(k));
		}
		boolean weit = !bald && (zielIndex > i + 1 || zielIndex == i && weg.size() - i > 3 && dy >= 0);
		boolean springen = false;
		double hoehe = bodenHoehe(level, nach) - p.getY();
		if (luecke) {
			// Anlauf und am Rand abspringen
			double rand = Vec3.atBottomCenterOf(von).subtract(p.position()).horizontalDistance();
			springen = p.onGround() && rand > 0.35 && zu.horizontalDistance() < 1.75;
			if (springen) {
				sprungZiel = punkt;
				sprungAb = p.tickCount;
			}
			weit = weite > 2; // eine Lücke von einem Block schafft man ohne Anlauf, mit Sprint fliegt man leicht darüber hinaus
		} else if (zielIndex > i && p.onGround()) {
			// Auf der geraden Linie: kommt gleich eine Stufe hoch?
			Vec3 r = new Vec3(punkt.x - p.getX(), 0, punkt.z - p.getZ()).normalize();
			for (double t = 0.5; t <= 1.0 && !springen; t += 0.25) {
				BlockPos b = BlockPos.containing(p.getX() + r.x * t, p.getY() + 0.3, p.getZ() + r.z * t);
				springen = art(level, b).typ == FEST && bodenHoehe(level, b.above()) - p.getY() > 0.6;
			}
			springen |= p.horizontalCollision && Lage.stufeVor(p, r); // vor einer Wand nicht hüpfen
		} else if (hoehe > 0.6 && p.onGround()) {
			springen = zu.horizontalDistance() < 1.35;
		} else if (p.horizontalCollision && p.onGround() && stecken > (Lage.stufeVor(p, zu) ? 0 : 1)) {
			springen = true;
		}
		// Hängt er in der Strömung an einer Ecke, drückt ihn das Wasser immer wieder zurück: erst quer genau vor die Öffnung, dann hinein
		eckeTicks = p.isInWater() && p.horizontalCollision && weite == 1 ? eckeTicks + 1 : Math.max(0, eckeTicks - 1);
		if (eckeTicks >= 5) {
			eckeBis = p.tickCount + 16;
		}
		if (weite == 1 && p.isInWater() && p.tickCount < eckeBis && eckeBis - p.tickCount <= 16) {
			boolean laengsX = von.getX() != nach.getX();
			double quer = laengsX ? nach.getZ() + 0.5 - p.getZ() : nach.getX() + 0.5 - p.getX();
			if (Math.abs(quer) > 0.17) {
				los(mc);
				Mensch.drehenWeich(p, (float) Math.toDegrees(Math.atan2(-(nach.getX() + 0.5 - p.getX()), nach.getZ() + 0.5 - p.getZ())), 12F, 10F);
				Mensch.schritt(mc, p, (float) Math.toDegrees(Math.atan2(laengsX ? 0 : -quer, laengsX ? quer : 0))); // nur mit den Tasten
				return Stand.LAEUFT;
			}
		}
		if (schwimmt && kraulen(mc, p, level, nach)) {
			return Stand.LAEUFT;
		}
		was = schwimmt ? "schwimmt" : "läuft";
		if (!p.onGround() && !schwimmt && !p.onClimbable() && !p.isInLava() && dy <= 0 && p.getDeltaMovement().y < 0 && p.getY() > nach.getY() - 0.1 && abgrundNeben(level, von, nach)) {
			steuern(mc, p, Vec3.atBottomCenterOf(nach)); // schmaler Absatz über einem Abgrund: genau darauf landen, nicht darüber hinaus
			return Stand.LAEUFT;
		}
		laufe(mc, p, punkt, weit, springen, gefahr || luecke || schwimmt || abgrundNeben(level, von, nach) ? null : vorausBlick(level, p));
		if (!luecke && !schwimmt && p.onGround() && !springen) {
			// Mit Schwung auf eine tiefe Kante oder Lava zu (z. B. nach einem neuen Plan): bremsen, geduckt fällt man nicht
			Vec3 v = new Vec3(p.getDeltaMovement().x, 0, p.getDeltaMovement().z);
			boolean aufDerKante = HolBot.haengtUeber(p); // an der Kante entlang: ein Schritt weiter, und ihn trägt nichts mehr
			// Will er genau hier hinunter (tief ins Wasser): nicht bremsen, sonst steht er ewig geduckt an der Kante. Nur gerade darauf zu und ohne Sprint
			Vec3 hin = new Vec3(nach.getX() + 0.5 - p.getX(), 0, nach.getZ() + 0.5 - p.getZ());
			boolean hinunter = dy <= -3 && weite == 1 && zielIndex == i && hin.length() < 1.5 && (v.lengthSqr() < 0.0004 || v.normalize().dot(hin.normalize()) > 0.85);
			if (hinunter) {
				mc.options.keySprint.setDown(false);
				p.setSprinting(false);
			} else if (aufDerKante || v.lengthSqr() > 0.004 && HolBot.abgrund(p, v.normalize(), Math.max(4, -dy + 1))) {
				mc.options.keySprint.setDown(false);
				p.setSprinting(false);
				mc.options.keyShift.setDown(true);
				Vec3 r = v.lengthSqr() > 1.0E-6 ? v.normalize() : Vec3.ZERO;
				BlockPos davor = BlockPos.containing(p.getX() + r.x * 0.75, p.getY() + 0.1, p.getZ() + r.z * 0.75);
				if (level.getFluidState(davor).is(FluidTags.LAVA)) { // Lava auf gleicher Höhe: Schleichen hält ihn da nicht auf, gegensteuern
					float zurueck = (float) Math.toDegrees(Math.atan2(r.x, -r.z));
					Mensch.laufTasten(mc, p, zurueck);
					mc.options.keyDown.setDown(Math.abs(Mth.wrapDegrees(zurueck - p.getYRot())) > 112F);
				}
			}
		}
		boolean watet = schwimmt && p.onGround() && nach.getY() <= p.getY() + 0.3 && art(level, p.blockPosition().above()).typ == FREI;
		if (schwimmt && !watet) {
			boolean runter = nach.getY() < p.getY() - 0.8 && (weite == 0 || zu.horizontalDistance() < 0.6);
			// Niedrige Öffnung vor ihm: Treibt er zu hoch, stößt er mit dem Kopf an die Kante und kommt nie hinein. Dann erst sinken lassen
			boolean kopfAn = weite == 1 && p.getY() > nach.getY() + 0.12 && p.getY() < nach.getY() + 1.5 && zu.horizontalDistance() < 1.4 && art(level, nach.above(2)).typ == FEST
					&& (p.horizontalCollision || p.getY() + 1.8 > nach.getY() + 2.05);
			boolean tiefer = runter || dy < 0 && nach.getY() < p.getY() - 0.1 || kopfAn; // eine Stufe tiefer: nicht oben treiben
			mc.options.keyJump.setDown(!tiefer);
			mc.options.keyShift.setDown(runter);
		}

		// Steckt er fest?
		if (schrittTicks % 25 == 0) {
			// Hüpft er nur auf der Stelle (die Stufe ist zu hoch), kommt er auch nicht voran
			Vec3 vor = p.position().subtract(letztePos);
			if (vor.horizontalDistance() < 0.35 && Math.abs(vor.y) < 1.35 && ++stecken >= 3) {
				if (i < weg.size()) {
					Lernen.hing(weg.get(i));
				}
				return misslungen(mc, p, "steckt fest");
			}
			letztePos = p.position();
		}
		return Stand.LAEUFT;
	}

	/** Sind die Schritte von a bis k flach, frei und ohne Bauen? */
	private static boolean strecke(ClientLevel level, int a, int k) {
		for (int x = Math.max(1, a); x <= k; x++) {
			BlockPos n = weg.get(x);
			BlockPos v = weg.get(x - 1);
			if (x > a && n.getY() != v.getY() || art(level, n).typ != FREI || art(level, n.above()).typ != FREI || art(level, n.below()).typ != FEST
					|| x > a && Math.max(Math.abs(n.getX() - v.getX()), Math.abs(n.getZ() - v.getZ())) > 1) {
				return false;
			}
		}
		return true;
	}

	/** Steht man in dieser Zelle frei und auf festem Boden? */
	private static boolean stehbar(ClientLevel level, BlockPos b) {
		return art(level, b).typ == FREI && art(level, b.above()).typ == FREI && art(level, b.below()).typ == FEST && art(level, b.below()).boden;
	}

	/**
	 * Kommt man von hier auf gerader Linie dorthin, auch quer und über einzelne Stufen (hoch springen, runter laufen)?
	 * So läuft er schräg über Hügel statt von Block zu Block.
	 */
	static boolean gerader(ClientLevel level, Vec3 von, BlockPos bis) {
		Vec3 ende = Vec3.atBottomCenterOf(bis);
		Vec3 d = new Vec3(ende.x - von.x, 0, ende.z - von.z);
		double laenge = d.length();
		if (laenge < 0.01) {
			return Math.abs(von.y - bis.getY()) < 0.6;
		}
		Vec3 quer = new Vec3(-d.z / laenge * 0.32, 0, d.x / laenge * 0.32);
		int y = (int) Math.floor(von.y + 0.3);
		int hoch = 0;
		for (double t = 0; t <= laenge; t += 0.25) {
			Vec3 m = von.add(d.scale(t / laenge));
			BlockPos c = BlockPos.containing(m.x, y, m.z);
			if (!stehbar(level, c)) {
				if (stehbar(level, c.above()) && art(level, c.above(2)).typ == FREI) {
					BlockPos vor = BlockPos.containing(m.x - d.x / laenge * 0.8, y + 2, m.z - d.z / laenge * 0.8);
					if (art(level, vor).typ != FREI || ++hoch > 3) {
						return false; // kein Platz zum Springen
					}
					y++;
				} else if (stehbar(level, c.below()) && art(level, c.above()).typ == FREI && art(level, c).typ == FREI) {
					y--;
				} else {
					return false;
				}
			}
			for (int s = -1; s <= 1; s += 2) {
				BlockPos b = BlockPos.containing(m.x + quer.x * s, y, m.z + quer.z * s);
				if (art(level, b.above()).typ != FREI || art(level, b).typ != FREI && !stehbar(level, b.above())
						|| art(level, b.below()).typ != FEST && art(level, b.below(2)).typ != FEST || SPERREN.containsKey(b.asLong()) || GELERNT.contains(b.asLong())) {
					return false;
				}
			}
			if (lavaNah(level, new BlockPos(c.getX(), y, c.getZ()))) {
				return false;
			}
		}
		return y == bis.getY();
	}

	/** Sind die Schritte von a bis k einfach nur Laufen (auch Stufen), ohne Graben, Bauen und Lücken? */
	private static boolean nurGehen(ClientLevel level, int a, int k) {
		for (int x = Math.max(1, a); x <= k; x++) {
			BlockPos n = weg.get(x), v = weg.get(x - 1);
			if (!stehbar(level, n) || Math.abs(n.getY() - v.getY()) > 1 || Math.max(Math.abs(n.getX() - v.getX()), Math.abs(n.getZ() - v.getZ())) != 1) {
				return false;
			}
		}
		return true;
	}

	/** Führt der Weg hier ohne Graben, Bauen und Wasser weiter? Zum Schauen dürfen es auch Sprünge und kleine Absätze sein. */
	private static boolean nurSchauen(ClientLevel level, int k) {
		return stehbar(level, weg.get(k)) && (k == 0 || Math.abs(weg.get(k).getY() - weg.get(k - 1).getY()) <= 3);
	}

	private static boolean schwimmstrecke(ClientLevel level, int a, int k) {
		for (int x = a; x <= k; x++) {
			if (art(level, weg.get(x)).typ != WASSER || weg.get(x).getY() != weg.get(a).getY()) {
				return false;
			}
		}
		return true;
	}

	/** Gerade Linie nur durch Wasser (an der Oberfläche, darunter mindestens noch ein Block Wasser)? */
	private static boolean wasserGerade(ClientLevel level, Vec3 von, BlockPos bis) {
		Vec3 d = Vec3.atBottomCenterOf(bis).subtract(von);
		double laenge = d.horizontalDistance();
		Vec3 quer = new Vec3(-d.z / Math.max(laenge, 0.01) * 0.35, 0, d.x / Math.max(laenge, 0.01) * 0.35);
		for (double t = 0; t <= laenge; t += 0.4) {
			for (int s = -1; s <= 1; s += 2) {
				BlockPos b = BlockPos.containing(von.x + d.x * t / laenge + quer.x * s, bis.getY() + 0.1, von.z + d.z * t / laenge + quer.z * s);
				if (art(level, b).typ != WASSER || art(level, b.above()).typ == FEST) {
					return false;
				}
			}
		}
		return true;
	}

	private static int kraulPause, kraulZeit;
	private static Vec3 kraulOrt = Vec3.ZERO;

	/** Richtig schwimmen (Kraulen): kurz abtauchen, Sprint halten, knapp unter der Oberfläche bleiben. */
	private static boolean kraulen(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos nach) {
		if (p.getFoodData().getFoodLevel() <= 6 || luftHolen && p.getAirSupply() < 250 || !p.isInWater() || p.onGround() && !p.isSwimming()) {
			return false; // im Flachen (steht am Grund) einfach waten
		}
		// Kommt er so nicht voran, eine Weile normal weiterschwimmen
		if (p.tickCount < kraulPause) {
			return false;
		}
		if (p.tickCount - kraulZeit > 30) {
			if (p.tickCount - kraulZeit < 40 && p.position().distanceTo(kraulOrt) < 1) {
				kraulPause = p.tickCount + 100;
				kraulZeit = 0;
				return false;
			}
			kraulZeit = p.tickCount;
			kraulOrt = p.position();
		}
		if (p.getAirSupply() < 80) {
			luftHolen = true; // kurz oben weiterschwimmen
			return false;
		}
		luftHolen = false;
		int bis = i;
		for (int k = i + 1; k <= Math.min(weg.size() - 1, i + 24) && schwimmstrecke(level, i, k) && wasserGerade(level, p.position(), weg.get(k)); k++) {
			bis = k;
		}
		if (!schwimmstrecke(level, i, i) || art(level, nach.below()).typ != WASSER) {
			return false;
		}
		Vec3 punkt = Vec3.atBottomCenterOf(weg.get(bis));
		double weit = punkt.subtract(p.position()).horizontalDistance();
		if (!p.isSwimming() && weit < 5 || weit < 1.5) {
			return false;
		}
		was = "schwimmt";
		float yaw = (float) Math.toDegrees(Math.atan2(-(punkt.x - p.getX()), punkt.z - p.getZ()));
		boolean runter = !p.isUnderWater();
		double soll = nach.getY() + 0.05;
		float pitch = runter ? 35F : (float) Mth.clamp((p.getY() - soll) * 45, -30, 30);
		Mensch.drehenWeich(p, yaw, pitch, 16F);
		boolean hin = Math.abs(Mth.wrapDegrees(yaw - p.getYRot())) < 50F;
		mc.options.keyUp.setDown(hin);
		mc.options.keySprint.setDown(hin);
		mc.options.keyLeft.setDown(false);
		mc.options.keyRight.setDown(false);
		mc.options.keyDown.setDown(false);
		mc.options.keyJump.setDown(false);
		mc.options.keyShift.setDown(runter && !p.isSwimming());
		return true;
	}

	private static boolean lavaAn(ClientLevel level, BlockPos b) {
		for (Direction d : Direction.values()) {
			if (level.getFluidState(b.relative(d)).is(FluidTags.LAVA)) {
				return true;
			}
		}
		return false;
	}

	/** Der nächste Platz ohne Lava, an den man sich retten kann (null = keiner). */
	static BlockPos rettung(ClientLevel level, BlockPos fuss) {
		BlockPos beste = null;
		for (BlockPos b : BlockPos.betweenClosed(fuss.offset(-5, -1, -5), fuss.offset(5, 2, 5))) {
			if (art(level, b).typ == FREI && art(level, b.above()).typ == FREI && art(level, b.below()).typ == FEST && !level.getFluidState(b).is(FluidTags.LAVA)
					&& (beste == null || b.distSqr(fuss) + (lavaNah(level, b) ? 6 : 0) < beste.distSqr(fuss) + (lavaNah(level, beste) ? 6 : 0))) {
				beste = b.immutable();
			}
		}
		return beste;
	}

	private static boolean lavaNah(ClientLevel level, BlockPos b) {
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				if (level.getFluidState(b.offset(x, -1, z)).is(FluidTags.LAVA) || level.getFluidState(b.offset(x, 0, z)).is(FluidTags.LAVA)) {
					return true;
				}
				if (art(level, b.offset(x, -1, z)).typ == FREI && !(x == 0 && z == 0)) { // Abgrund daneben (mehr als 4 tief)?
					boolean tief = true;
					for (int t = 2; t <= 5 && tief; t++) {
						tief = art(level, b.offset(x, -t, z)).typ == FREI;
					}
					if (tief) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** Höhe, auf der er in dieser Zelle steht. */
	private static double bodenHoehe(ClientLevel level, BlockPos b) {
		VoxelShape s = level.getBlockState(b.below()).getCollisionShape(level, b.below());
		return s.isEmpty() ? b.getY() : b.getY() - 1 + s.max(Direction.Axis.Y);
	}

	/** Welche Zelle muss für diesen Schritt noch frei werden (oben zuerst)? null = alles frei. */
	private static BlockPos blockiert(ClientLevel level, BlockPos von, BlockPos nach, int dy, int weite) {
		List<BlockPos> l = new ArrayList<>(5);
		if (weite == 0) {
			l.add(dy > 0 ? von.above(2) : nach);
		} else {
			if (dy > 0) {
				l.add(von.above(2));
			}
			for (int y = Math.max(von.getY(), nach.getY()) + 1; y >= nach.getY(); y--) {
				l.add(new BlockPos(nach.getX(), y, nach.getZ()));
			}
		}
		for (BlockPos b : l) {
			int t = art(level, b).typ;
			if (t != FREI && t != WASSER) {
				return b;
			}
		}
		return null;
	}

	/** Geht es neben diesem Platz (außer da, wo er herkommt) tief hinunter oder in Lava? */
	private static boolean abgrundNeben(ClientLevel level, BlockPos von, BlockPos nach) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos b = nach.relative(d);
			if (b.getX() == von.getX() && b.getZ() == von.getZ()) {
				continue;
			}
			for (int t = 0; ; t++) {
				BlockState u = level.getBlockState(b.below(t));
				if (u.getFluidState().is(FluidTags.LAVA) || t > 4) {
					return true;
				}
				if (!u.getCollisionShape(level, b.below(t)).isEmpty() || !u.getFluidState().isEmpty()) {
					break;
				}
			}
		}
		return false;
	}

	private static Vec3 sprungZiel;
	private static int sprungAb;

	/** Ist er gerade mitten im Sprung über eine Lücke? Dann zu Ende springen, egal was sonst los ist. */
	static boolean imSprung(LocalPlayer p) {
		return sprungZiel != null && !p.onGround();
	}

	static boolean springt(Minecraft mc, LocalPlayer p) {
		if (sprungZiel == null) {
			return false;
		}
		int seit = p.tickCount - sprungAb;
		if (seit < 0 || seit > 25 || seit > 3 && (p.onGround() || p.isInWater() || p.isInLava())) {
			sprungZiel = null;
			return false;
		}
		if (p.onGround()) {
			return false; // noch nicht abgesprungen
		}
		Sicht.loslassen(mc);
		mc.options.keyUse.setDown(false);
		mc.options.keyShift.setDown(false);
		steuern(mc, p, sprungZiel);
		return true;
	}

	/**
	 * In der Luft auf den Landeblock zielen: Er rechnet aus, wo er mit seinem Schwung landet, und gibt Gas, lässt los oder bremst. Ohne das flog er
	 * über schmale Landeblöcke hinaus (in den Basaltklippen direkt in die Lava).
	 */
	static void steuern(Minecraft mc, LocalPlayer p, Vec3 ziel) {
		Vec3 v = p.getDeltaMovement(), rest = new Vec3(ziel.x - p.getX(), 0, ziel.z - p.getZ());
		double y = p.getY(), vy = v.y, weg = 0, schub = 1;
		int t = 0;
		do {
			y += vy;
			vy = (vy - 0.08) * 0.98;
			weg += schub;
			schub *= 0.91;
		} while (++t < 40 && (y > ziel.y || vy > 0));
		// Dorthin trägt ihn der Schwung von allein; der Fehler ist, was noch fehlt (oder zu viel ist)
		Vec3 fehler = rest.subtract(v.x * weg, 0, v.z * weg);
		float yaw = rest.horizontalDistance() < 0.4 ? p.getYRot() : (float) Math.toDegrees(Math.atan2(-rest.x, rest.z));
		Mensch.drehenWeich(p, yaw, gehBlick, 16F);
		double a = Math.toRadians(p.getYRot()), vor = fehler.x * -Math.sin(a) + fehler.z * Math.cos(a), rechts = -fehler.x * Math.cos(a) - fehler.z * Math.sin(a);
		mc.options.keyUp.setDown(vor > 0.1);
		mc.options.keyDown.setDown(vor < -0.1);
		mc.options.keyRight.setDown(rechts > 0.12);
		mc.options.keyLeft.setDown(rechts < -0.12);
		mc.options.keySprint.setDown(vor > 0.8 && p.getFoodData().getFoodLevel() > 6);
		if (vor < 0.3 && p.isSprinting()) {
			p.setSprinting(false);
		}
		mc.options.keyJump.setDown(false);
	}

	private static void laufe(Minecraft mc, LocalPlayer p, Vec3 punkt, boolean sprint, boolean springen) {
		laufe(mc, p, punkt, sprint, springen, null);
	}

	/** Wohin er beim Laufen schaut: ein paar Blöcke voraus auf dem Weg, nicht auf jeden einzelnen Knick. null = einfach auf den nächsten Punkt. */
	private static Vec3 vorausBlick(ClientLevel level, LocalPlayer p) {
		Vec3 blick = null, auge = p.getEyePosition();
		for (int k = i; k <= Math.min(weg.size() - 1, i + 14) && nurSchauen(level, k); k++) {
			Vec3 da = Vec3.atBottomCenterOf(weg.get(k));
			double weit = da.subtract(p.position()).horizontalDistance();
			// So weit den Weg entlang, wie er ihn sieht: Schaut er nur kurz voraus, schwenkt der Kopf bei jedem kleinen Knick
			if (weit > 3 && level.clip(new net.minecraft.world.level.ClipContext(auge, da.add(0, 1.2, 0), net.minecraft.world.level.ClipContext.Block.COLLIDER,
					net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
				break;
			}
			blick = da;
			if (weit > 8) {
				break;
			}
		}
		return blick == null || blick.subtract(p.position()).horizontalDistance() < 1.5 ? null : blick;
	}

	/** Bis dahin läuft er genau auf den Punkt zu: Er ist gerade irgendwo angestoßen. */
	private static int genauBis, stoesstAn;
	/** Wo und seit wann er gegen etwas läuft, ohne vom Fleck zu kommen. */
	private static double haengtX, haengtZ;
	private static int haengtSeit;

	private static boolean haengt() {
		var p = Minecraft.getInstance().player;
		return p != null && p.horizontalCollision && p.tickCount - haengtSeit > 16;
	}
	/** So lange drückt ihn die Strömung schon gegen eine Ecke, und bis wann er sich quer dazu ausrichtet. */
	private static int eckeTicks, eckeBis = -100000;

	/** Geht es gleich bergab, schaut man hinunter, bergauf hinauf (Grad, plus = nach unten). Auf ebenem Weg 0. */
	private static float gefaelle() {
		if (i < 0 || i >= weg.size()) {
			return 0F;
		}
		BlockPos a = weg.get(i), b = weg.get(Math.min(weg.size() - 1, i + 4));
		int hoch = b.getY() - a.getY();
		if (Math.abs(hoch) < 2) {
			return 0F; // eine einzelne Stufe: dafür bewegt keiner den Kopf
		}
		double weit = Math.max(1.5, Math.hypot(b.getX() - a.getX(), b.getZ() - a.getZ()));
		return Mth.clamp((float) Math.toDegrees(Math.atan2(-hoch, weit)) * 0.6F, -20F, 30F);
	}

	private static boolean drehtUm;

	/** Führt der Weg in diese Richtung noch mindestens zwei Blöcke weiter? */
	private static boolean wegWeiter(LocalPlayer p, Vec3 d) {
		if (i + 1 >= weg.size()) {
			return false;
		}
		Vec3 w = Vec3.atBottomCenterOf(weg.get(Math.min(weg.size() - 1, i + 3))).subtract(p.position());
		return w.horizontalDistance() > 1.8 && w.x * d.x + w.z * d.z > 0.5 * w.horizontalDistance() * d.horizontalDistance();
	}

	private static void laufe(Minecraft mc, LocalPlayer p, Vec3 punkt, boolean sprint, boolean springen, Vec3 blick) {
		// An einer Stufe, auf die er gleich springt, stößt jeder kurz an: dafür schaut er weiter nach vorn
		if (p.horizontalCollision && p.onGround() && (!springen || stoesstAn >= 4) || genauBis - p.tickCount > 100) {
			genauBis = p.tickCount + 20;
		}
		boolean genau = p.tickCount < genauBis; // an einer engen Ecke: mit W, A und D allein rutscht er daran vorbei
		Vec3 d = punkt.subtract(p.position());
		double rest = d.horizontalDistance();
		if (genau && !p.isInWater() && (!p.onGround() && punkt.y < p.getY() - 0.3 || rest < 0.5 && !p.horizontalCollision && punkt.y < p.getY() + 0.5)) {
			genau = false; // im Fallen oder fast schon da: dafür dreht sich niemand im Kreis
		}
		if (genau) {
			blick = null;
		}
		if (--blickWechsel <= 0) {
			gehBlick = (float) Mensch.zufall(3, 20);
			blickWechsel = Mensch.ticks(40, 120);
		}
		float yaw = rest < 0.05 ? p.getYRot() : (float) Math.toDegrees(Math.atan2(-d.x, d.z));
		// Geht der Weg hinter ihm weiter, dreht ein Mensch sich erst um und läuft dann los, statt rückwärts loszugehen
		boolean umdrehen = drehtUm = !brueckeRueckwaerts && rest > (drehtUm ? 0.05 : 0.3) && Math.abs(Mth.wrapDegrees(yaw - p.getYRot())) > (drehtUm ? 35F : 112F) && wegWeiter(p, d);
		if (blick == null && !genau && !umdrehen && rest < 0.9 && !springen && !p.isInWater() && !p.onClimbable()) {
			// Nur noch ein halber Schritt: dafür dreht man den Kopf nicht
			Mensch.drehenWeich(p, p.getYRot(), gehBlick, 12F);
			if (rest > 0.08) {
				Mensch.schritt(mc, p, yaw);
			} else {
				HolBot.tastenLos(mc);
			}
			mc.options.keySprint.setDown(false);
			mc.options.keyJump.setDown(false);
			Lage.rankeRunter(mc, p, punkt.y);
			return;
		}
		float schau = yaw;
		if (blick != null) {
			schau = (float) Math.toDegrees(Math.atan2(-(blick.x - p.getX()), blick.z - p.getZ()));
			if (rest > 0.9) { // nicht weiter weg vom Laufweg schauen, als A und D ausgleichen
				schau = yaw + Mth.clamp(Mth.wrapDegrees(schau - yaw), -50F, 50F);
			}
		}
		Mensch.drehenWeich(p, schau, gehBlick + gefaelle(), genau ? 18F : 13F);
		float ab = Math.abs(Mth.wrapDegrees(yaw - p.getYRot()));
		if (blick != null && rest <= 0.9 && !umdrehen) {
			Mensch.schritt(mc, p, yaw);
		} else if (rest > 0.6) {
			Mensch.laufTasten(mc, p, yaw);
		} else { // die letzten Zentimeter genau
			mc.options.keyUp.setDown(ab < 50F && rest > 0.08);
			mc.options.keyDown.setDown(false);
			mc.options.keyLeft.setDown(false);
			mc.options.keyRight.setDown(false);
		}
		mc.options.keySprint.setDown(sprint && ab < 60F && p.getFoodData().getFoodLevel() > 6);
		if (!sprint && p.isSprinting()) {
			p.setSprinting(false);
		}
		mc.options.keyJump.setDown(springen && (ab < 40F || blick != null && ab < 68F) || sprint && !springen && HolBot.sprintSprung(p, punkt, ab));
		Lage.rankeRunter(mc, p, punkt.y);
	}

	private static void tuer(Minecraft mc, LocalPlayer p, BlockPos b) {
		HolBot.tastenLos(mc);
		Vec3 punkt = Sicht.sichtPunkt(p.level(), p, b);
		if (punkt == null) {
			punkt = Vec3.atCenterOf(b);
		}
		if (Mensch.schauen(p, punkt, 18F) && schrittTicks % 12 == 5) {
			BlockHitResult h = Sicht.fadenkreuz(p);
			if (h != null) {
				HolBot.gesetztUm = System.currentTimeMillis();
				mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
				p.swing(InteractionHand.MAIN_HAND);
			}
		}
	}

	/** Bau-Block in die Hand. false = noch nicht so weit. */
	private static boolean bauBlockNehmen(LocalPlayer p) {
		if (Werkbank.bauBlock(p.getMainHandItem())) {
			return true;
		}
		return HolBot.nimm(p, Werkbank::bauBlock);
	}

	private static Stand hochbauen(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos von) {
		mc.options.keyUp.setDown(false);
		mc.options.keyDown.setDown(false); // vom letzten kleinen Schritt
		mc.options.keyLeft.setDown(false);
		mc.options.keyRight.setDown(false);
		mc.options.keySprint.setDown(false);
		if (!Werkbank.hat(p, Werkbank::bauBlock)) {
			fehltBau = true;
			return misslungen(mc, p, "keine Blöcke");
		}
		if (!bauBlockNehmen(p)) {
			return Stand.LAEUFT;
		}
		if (turmAb == null && !p.isInWater() && p.onGround() && art(level, von.below()).typ != FEST) {
			return misslungen(mc, p, "hochbauen über dem Nichts"); // er steht nur am Rand: in der Mitte wäre kein Boden
		}
		if (turmAb == null) {
			// Zuerst in die Mitte
			if (Vec3.atBottomCenterOf(von).subtract(p.position()).horizontalDistance() > 0.17 && schrittTicks < 50) {
				laufe(mc, p, Vec3.atBottomCenterOf(von), false, false);
				if (lavaNah(level, von)) { // auf einer schmalen Brücke: geduckt, sonst rutscht er über den Rand
					mc.options.keyShift.setDown(true);
				}
				return Stand.LAEUFT;
			}
			// Erst springen, wenn er wirklich steht, sonst trägt ihn der Schwung hinunter
			if (p.onGround() && p.getDeltaMovement().horizontalDistance() > 0.02 && schrittTicks < 60) {
				mc.options.keyShift.setDown(lavaNah(level, von));
				mc.options.keyJump.setDown(false);
				return Stand.LAEUFT;
			}
			turmAb = von;
		}
		mc.options.keyUp.setDown(false);
		Mensch.drehen(p, p.getYRot(), 87F, 28F);
		Mensch.halten(mc, p, Vec3.atBottomCenterOf(von)); // in der Luft über dem Block bleiben
		mc.options.keyShift.setDown(Sicht.geht(level, von.below())); // auf einer Werkbank oder Kiste: geduckt, sonst geht sie auf
		mc.options.keyJump.setDown(p.onGround() && p.getXRot() > 74F);
		if (!p.onGround() && p.getY() > von.getY() + 1.02 && level.getBlockState(von).canBeReplaced()) {
			BlockHitResult h = Sicht.fadenkreuz(p);
			if (h != null && (h.getBlockPos().relative(h.getDirection()).equals(von) || h.getBlockPos().equals(von))) {
				HolBot.gesetztUm = System.currentTimeMillis();
				mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
				p.swing(InteractionHand.MAIN_HAND);
			}
		}
		if (schrittTicks > 80) {
			return misslungen(mc, p, "hochbauen klappt nicht");
		}
		return Stand.LAEUFT;
	}

	/** Rückwärts schleichen, Blick auf die Kante hinter sich. */
	private static void rueckwaerts(Minecraft mc, LocalPlayer p, BlockPos von, BlockPos nach) {
		int dx = nach.getX() - von.getX(), dz = nach.getZ() - von.getZ();
		float yaw = (float) Math.toDegrees(Math.atan2(dx, -dz)); // zurück schauen
		Mensch.drehen(p, yaw, 79F, 26F);
		HolBot.tastenLos(mc);
		mc.options.keyShift.setDown(true);
		// Seitlich in der Spur bleiben
		Vec3 mitte = Vec3.atBottomCenterOf(nach);
		double seitlich = dx != 0 ? p.getZ() - mitte.z : p.getX() - mitte.x;
		boolean links = false, rechts = false;
		if (Math.abs(seitlich) > 0.12) {
			double anteil = dx != 0 ? dx : -dz; // er schaut zurück: links ist dann (-dz, dx)
			links = anteil * seitlich < 0;
			rechts = !links;
		}
		if (Math.abs(Mth.wrapDegrees(yaw - p.getYRot())) < 40F) {
			mc.options.keyDown.setDown(true);
			mc.options.keyLeft.setDown(links);
			mc.options.keyRight.setDown(rechts);
		}
	}

	/** Schleicht rückwärts über die Kante von {@code von} und setzt den Boden unter {@code nach} (Füße). */
	static void ueberKante(Minecraft mc, LocalPlayer p, BlockPos von, BlockPos nach) {
		if (!bauBlockNehmen(p)) {
			HolBot.tastenLos(mc);
			mc.options.keyShift.setDown(true);
			return;
		}
		rueckwaerts(mc, p, von, nach);
		BlockHitResult h = Sicht.fadenkreuz(p);
		if (h != null && h.getBlockPos().relative(h.getDirection()).equals(nach.below()) && p.tickCount % 4 == 0) {
			HolBot.gesetztUm = System.currentTimeMillis();
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
		}
	}

	private static int schnellTick = -1, langsamBis;

	/** Baut er gerade schnell? Dann passt er selbst auf die Kante auf. */
	static boolean brueckt(LocalPlayer p) {
		return schnellTick == p.tickCount;
	}

	/**
	 * Schnelles Bridgen: rückwärts laufen statt schleichen und jeden Block genau in dem Moment setzen, in dem man über die Kante sieht.
	 * Sitzt der Block nicht rechtzeitig, duckt er sich im letzten Moment. Über Lava, unter Beschuss und nach einem verschwundenen Block
	 * (geschützter Bereich, Verzögerung) baut er lieber langsam. false = hier langsam.
	 */
	private static boolean schnellBruecke(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos von, BlockPos nach) {
		if (p.hurtTime > 0) {
			langsamBis = p.tickCount + 100;
		}
		if (p.tickCount < langsamBis && langsamBis - p.tickCount < 400 || !p.onGround() || von.getY() != nach.getY() || unten(level, nach)) {
			return false;
		}
		if (!bauBlockNehmen(p)) {
			return false;
		}
		int dx = nach.getX() - von.getX(), dz = nach.getZ() - von.getZ();
		if (Math.abs(dx) + Math.abs(dz) != 1) {
			return false;
		}
		schnellTick = p.tickCount;
		boolean fest = art(level, nach.below()).typ == FEST;
		if (!fest && art(level, von.below()).typ != FEST) {
			schnellTick = -1;
			return false; // unter ihm ist gar kein fester Block: dann stimmt der Abstand zur Kante nicht, lieber schleichen
		}
		if (!fest && schrittTicks > 140) {
			return false; // sitzt nach sieben Sekunden immer noch nicht: langsam, und dann neu planen
		}
		Vec3 v = p.getDeltaMovement();
		double schritt = Math.max(0, v.x * dx + v.z * dz) + 0.1;
		// Wie weit seine Mitte schon über die Kante des letzten festen Blocks hinaus ist
		BlockPos halt = fest ? nach : von;
		double d = (p.getX() - halt.getX() - 0.5) * dx + (p.getZ() - halt.getZ() - 0.5) * dz - 0.5;
		float yaw = (float) Math.toDegrees(Math.atan2(dx, -dz));
		float pitch = (float) Math.toDegrees(Math.atan2(p.getEyeHeight() + 0.5, Mth.clamp(!fest && d > 0.01 ? d : d + schritt, 0.03, 0.4)));
		Mensch.drehen(p, yaw, pitch, 28F);
		HolBot.tastenLos(mc);
		boolean gerade = Math.abs(Mth.wrapDegrees(yaw - p.getYRot())) < 12F;
		if (!fest && d > 0.01) {
			if (Math.abs(pitch - p.getXRot()) < 5F) {
				p.setXRot(Math.min(90F, pitch));
			}
			BlockHitResult h = Sicht.fadenkreuz(p);
			if (h != null && h.getBlockPos().relative(h.getDirection()).equals(nach.below())) {
				HolBot.gesetztUm = System.currentTimeMillis();
				mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
				p.swing(InteractionHand.MAIN_HAND);
				fest = art(level, nach.below()).typ == FEST;
			}
		}
		mc.options.keyShift.setDown(!gerade || !fest && d + schritt > 0.285);
		if (Math.abs(Mth.wrapDegrees(yaw - p.getYRot())) < 40F) {
			double seitlich = dx != 0 ? p.getZ() - nach.getZ() - 0.5 : p.getX() - nach.getX() - 0.5;
			double anteil = dx != 0 ? dx : -dz;
			mc.options.keyDown.setDown(true);
			mc.options.keyLeft.setDown(Math.abs(seitlich) > 0.12 && anteil * seitlich < 0);
			mc.options.keyRight.setDown(Math.abs(seitlich) > 0.12 && anteil * seitlich > 0);
		}
		return true;
	}

	/** Lava irgendwo unter dieser Stelle (oder das Nichts)? */
	private static boolean unten(ClientLevel level, BlockPos b) {
		for (int t = 1; t < 60; t++) {
			BlockPos u = b.below(t);
			if (u.getY() < level.getMinY() || level.getFluidState(u).is(FluidTags.LAVA)) {
				return true;
			}
			if (t > 1 && !level.getBlockState(u).getCollisionShape(level, u).isEmpty() || !level.getFluidState(u).isEmpty()) {
				return false;
			}
		}
		return false;
	}

	/**
	 * Von Seelensand, Matsch, Trampelpfad … aus: Der Boden ist niedriger als ein ganzer Block, der Brückenstein würde in seinen Füßen
	 * stecken. Also an der Kante hochspringen und ihn in der Luft setzen.
	 */
	private static Stand vomNiedrigen(Minecraft mc, LocalPlayer p, BlockPos von, BlockPos nach) {
		int dx = nach.getX() - von.getX(), dz = nach.getZ() - von.getZ();
		if (Math.abs(dx) + Math.abs(dz) != 1 || schrittTicks > 200) {
			return misslungen(mc, p, "Brücke klappt nicht");
		}
		double d = (p.getX() - von.getX() - 0.5) * dx + (p.getZ() - von.getZ() - 0.5) * dz - 0.5; // so weit ist seine Mitte über der Kante
		float yaw = (float) Math.toDegrees(Math.atan2(dx, -dz));
		float pitch = (float) Math.toDegrees(Math.atan2(p.getEyeY() - nach.getY() + 0.5, Mth.clamp(d, 0.03, 0.4)));
		Mensch.drehen(p, yaw, pitch, 28F);
		HolBot.tastenLos(mc);
		mc.options.keyShift.setDown(true);
		boolean gerade = Math.abs(Mth.wrapDegrees(yaw - p.getYRot())) < 12F;
		boolean da = d > 0.05;
		if (p.onGround()) {
			mc.options.keyDown.setDown(gerade && !da);
			mc.options.keyJump.setDown(gerade && da && p.getDeltaMovement().horizontalDistance() < 0.02);
			return Stand.LAEUFT;
		}
		mc.options.keyJump.setDown(false);
		BlockHitResult h = Sicht.fadenkreuz(p);
		if (p.getY() > nach.getY() + 0.01 && h != null && h.getBlockPos().relative(h.getDirection()).equals(nach.below())) {
			HolBot.gesetztUm = System.currentTimeMillis();
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
		}
		return Stand.LAEUFT;
	}

	private static Stand bruecke(Minecraft mc, LocalPlayer p, ClientLevel level, BlockPos von, BlockPos nach) {
		if (!Werkbank.hat(p, Werkbank::bauBlock)) {
			fehltBau = true;
			return misslungen(mc, p, "keine Blöcke");
		}
		if (!bauBlockNehmen(p)) {
			HolBot.tastenLos(mc);
			mc.options.keyShift.setDown(true);
			return Stand.LAEUFT;
		}
		brueckeRueckwaerts = true;
		if (von.getY() == nach.getY() && art(level, von.below()).typ == FEST && bodenHoehe(level, von) < nach.getY() - 0.01) {
			return vomNiedrigen(mc, p, von, nach);
		}
		if (schnellBruecke(mc, p, level, von, nach)) {
			return Stand.LAEUFT;
		}
		rueckwaerts(mc, p, von, nach);
		BlockHitResult h = Sicht.fadenkreuz(p);
		if (h != null && h.getBlockPos().relative(h.getDirection()).equals(nach.below()) && schrittTicks % 3 == 0) {
			HolBot.gesetztUm = System.currentTimeMillis();
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
		}
		if (schrittTicks > 140) {
			return misslungen(mc, p, "Brücke klappt nicht");
		}
		return Stand.LAEUFT;
	}
}
