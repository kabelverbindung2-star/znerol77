package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Die Schritte im Nether: durchs Portal gehen, Festung und Lohen, Enderperlen. */
final class NetherSchritte {
	private NetherSchritte() {
	}

	/** Zum gemerkten (oder einem gesehenen) Netherportal gehen und hineinstellen, bis die Welt wechselt. */
	static final class DurchPortal extends Durchspielen.Basis {
		private final boolean hin;
		private BlockPos portal;
		/** Nur ausgerechnet: hier ungefähr müsste es stehen. */
		private int[] vermutung;
		private int drin;
		private int versuche;

		private final Fernblick blick = new Fernblick();
		private int[] blickZiel;
		private Vec3 blickAb;
		/** Im Offenen kam er nicht näher: erst wieder zu Fuß suchen, wenn es nur noch so weit ist. */
		private double nurGeradeBis = 1e9;

		/** Weit weg (im Offenen ist er drei- bis viermal so schnell wie im Tunnel) oder der Weg bräuchte eine sehr lange Brücke: erst einmal zu Fuß in die Richtung, wo Boden zu sehen ist. */
		private boolean obenHerum(LocalPlayer p, int x, int z) {
			double rest = Math.hypot(x - p.getX(), z - p.getZ());
			if (rest > nurGeradeBis || p.level().dimension() != Level.NETHER || rest < 90) {
				return false;
			}
			nurGeradeBis = 1e9;
			blickZiel = new int[] {x, z};
			blickAb = p.position();
			return true;
		}

		private boolean weit(LocalPlayer p, int x, int z) {
			return Math.hypot(x - p.getX(), z - p.getZ()) > 160 && obenHerum(p, x, z);
		}

		private final EndSchritte.Abstieg abstieg = new EndSchritte.Abstieg();
		private boolean absteigen;

		private static boolean unterWasser(ClientLevel level, BlockPos b) {
			int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, b.getX(), b.getZ());
			return level.hasChunk(b.getX() >> 4, b.getZ() >> 4) && !level.getFluidState(new BlockPos(b.getX(), y - 1, b.getZ())).isEmpty();
		}

		DurchPortal(boolean hin) {
			this.hin = hin;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			Durchspielen.Merk m = Durchspielen.merk(mc);
			boolean nether = level.dimension() == Level.NETHER;
			if (nether == hin) {
				// Angekommen: das Portal hier merken
				was = "schaut sich um";
				HolBot.tastenLos(mc);
				List<BlockPos> l = finden(p, 1, s -> s.is(Blocks.NETHER_PORTAL), null);
				if (l == null) {
					return null;
				}
				if (!l.isEmpty()) {
					if (nether) {
						m.portalNether = Durchspielen.ort(l.get(0));
					} else {
						m.portalOben = Durchspielen.ort(l.get(0));
					}
					Durchspielen.speichern();
				}
				return nether ? "Ich bin im Nether." : "Ich bin wieder in der Oberwelt.";
			}
			if (ticks > 20 * 60 * 20) {
				return "!Ich komme nicht zum Portal.";
			}
			if (blickAb != null) {
				// Zu Fuß durchs offene Gelände, statt eine Riesenbrücke zu bauen. Ist er ein Stück weiter, plant er wieder richtig
				was = "sucht einen Weg zum Portal";
				blick.tick(mc, p, blickZiel[0], blickZiel[1]);
				double rest = Math.hypot(blickZiel[0] - p.getX(), blickZiel[1] - p.getZ());
				if (blick.haengt()) {
					nurGeradeBis = rest - 120;
				} else if (rest > 60 && Math.hypot(blickZiel[0] - blickAb.x, blickZiel[1] - blickAb.z) - rest < 90) {
					return null;
				}
				blickAb = null;
				Reise.stopp();
				return null;
			}
			if (portal == null || !level.getBlockState(portal).is(Blocks.NETHER_PORTAL)) {
				List<BlockPos> l = nebenbei(p, portal == null && vermutung == null ? 0 : 60, 1, s -> s.is(Blocks.NETHER_PORTAL),
						(w, b) -> !w.getBlockState(b.below()).is(Blocks.NETHER_PORTAL));
				if (l != null && !l.isEmpty()) {
					portal = l.get(0);
					Reise.stopp();
				} else if (l != null) {
					BlockPos alt = Durchspielen.ort(nether ? m.portalNether : m.portalOben);
					if (alt == null) {
						// Nur die andere Seite ist bekannt: die Stelle ausrechnen (acht Blöcke oben sind einer im Nether) und dort suchen
						BlockPos drueben = Durchspielen.ort(nether ? m.portalOben : m.portalNether);
						if (drueben == null) {
							return "!Ich weiß nicht, wo ein Portal ist.";
						}
						int x = nether ? Math.floorDiv(drueben.getX(), 8) : drueben.getX() * 8, z = nether ? Math.floorDiv(drueben.getZ(), 8) : drueben.getZ() * 8;
						if (Mth.square(p.getX() - x) + Mth.square(p.getZ() - z) < 24 * 24) {
							return "!Hier müsste das Portal sein, aber ich sehe keins.";
						}
						vermutung = new int[] {x, z};
						return null;
					}
					if (p.blockPosition().closerThan(alt, 24)) {
						// Es steht nicht mehr (z. B. von einem Ghast ausgeblasen)
						if (nether) {
							m.portalNether = null;
						} else {
							m.portalOben = null;
						}
						Durchspielen.speichern();
						return "!Das Portal ist aus oder weg.";
					}
					portal = alt;
				} else if (portal == null && vermutung != null) {
					was = "geht dorthin, wo das Portal sein müsste";
					if (!Reise.unterwegs()) {
						if (weit(p, vermutung[0], vermutung[1])) {
							return null;
						}
						Reise.zuXZ(vermutung[0], vermutung[1], 12);
						if (nether && !HolBot.gesperrt(mc, "Blöcke für die Brücke")) {
							Reise.vorratPruefen();
						}
					}
					Reise.Stand st = Reise.tick(mc, p);
					if (st == Reise.Stand.KEIN_WEG && Reise.brauchtBloecke > 0) {
						if (Reise.brauchtBloecke > 60 && obenHerum(p, vermutung[0], vermutung[1])) {
							return null;
						}
						return bloecke();
					}
					if (st == Reise.Stand.KEIN_WEG && ++versuche > 4) {
						return "!Ich finde keinen Weg zum Portal.";
					}
					return null;
				} else if (portal == null) {
					HolBot.tastenLos(mc);
					was = "sucht das Portal";
					return null;
				}
			}
			double d = Vec3.atBottomCenterOf(portal).subtract(p.position()).horizontalDistance();
			if (level.getBlockState(p.blockPosition()).is(Blocks.NETHER_PORTAL)) {
				Reise.stopp();
				HolBot.tastenLos(mc);
				mc.options.keyJump.setDown(false);
				was = "wartet im Portal";
				if (++drin > 20 * 20) {
					return "!Das Portal bringt mich nicht hinüber.";
				}
				return null;
			}
			// Nur von vorne oder hinten kommt man hinein, an den Seiten steht der Rahmen
			BlockState tor = level.getBlockState(portal);
			boolean laengsZ = tor.is(Blocks.NETHER_PORTAL)
					&& tor.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS) == Direction.Axis.Z;
			double daneben = Math.abs(laengsZ ? p.getZ() - portal.getZ() - 0.5 : p.getX() - portal.getX() - 0.5);
			if (d < 2.6 && daneben < 0.75 && Math.abs(p.getY() - portal.getY()) < 2) {
				Reise.stopp();
				was = "geht ins Portal";
				Vec3 z = Vec3.atBottomCenterOf(portal);
				HolBot.gehe(mc, p, z, p.horizontalCollision || portal.getY() > p.getY() + 0.5 && d < 1.5);
				if (ticks % 100 == 0 && ++versuche > 4) {
					return "!Ich komme nicht ins Portal hinein.";
				}
				return null;
			}
			if (level.dimension() == Level.OVERWORLD && (abstieg.taucht() || p.getY() - portal.getY() > 14 && d < 150 && (absteigen || p.isInWater() || unterWasser(level, portal)))) {
				// Das Portal steht tief unter einem See oder dem Meer: vom Ufer aus hinunter, sonst läuft der Schacht voll
				if (!absteigen) {
					absteigen = true;
					Reise.stopp();
				}
				was = "gräbt sich zum Portal hinunter";
				if (abstieg.tick(mc, p, level, portal) && ++versuche > 6) {
					return "!Ich finde keinen Weg zum Portal.";
				}
				return null;
			}
			was = "geht zum Portal";
			if (!Reise.unterwegs()) {
				if (weit(p, portal.getX(), portal.getZ())) {
					return null;
				}
				if (d < 40 && tor.is(Blocks.NETHER_PORTAL)) {
					boolean plus = (laengsZ ? p.getX() > portal.getX() + 0.5 : p.getZ() > portal.getZ() + 0.5) == (versuche % 2 == 0);
					Direction seite = laengsZ ? plus ? Direction.EAST : Direction.WEST : plus ? Direction.SOUTH : Direction.NORTH;
					Reise.zu(portal.relative(seite), 0.6);
				} else if (d > 120 && level.dimension() == Level.OVERWORLD) {
					// Weit weg: erst auf dem Boden hin. Liegt das Portal hoch oben, baut er sich sonst gleich am Start hoch und eine riesige Brücke
					Reise.zuXZ(portal.getX(), portal.getZ(), 60);
				} else {
					Reise.zu(portal, 6);
				}
				if (nether && !HolBot.gesperrt(mc, "Blöcke für die Brücke")) {
					Reise.vorratPruefen();
				}
			}
			Reise.Stand st = Reise.tick(mc, p);
			if (st == Reise.Stand.KEIN_WEG && Reise.brauchtBloecke > 0) {
				if (Reise.brauchtBloecke > 60 && obenHerum(p, portal.getX(), portal.getZ())) {
					return null;
				}
				return bloecke();
			}
			if (st == Reise.Stand.KEIN_WEG && ++versuche > 4) {
				return "!Ich finde keinen Weg zum Portal.";
			}
			return null;
		}

		@Override
		public void unterbrochen() {
			super.unterbrochen();
			drin = 0;
		}
	}

	/** Der Weg braucht mehr Blöcke, als er hat: der Plan holt sie zuerst. */
	private static String bloecke() {
		Durchspielen.bloeckeZiel = Reise.brauchtBloecke;
		return "Für die Brücke brauche ich " + Reise.brauchtBloecke + " Blöcke, die hole ich zuerst.";
	}

	/** Nächste Mitte eines Nether-Gebiets (in jedem steht eine Festung oder Bastion), in dem er noch nicht war. */
	private static int[] naechstesGebiet(Durchspielen.Merk m, LocalPlayer p) {
		int gx = Math.floorDiv(p.getBlockX(), 432), gz = Math.floorDiv(p.getBlockZ(), 432);
		int[] beste = null;
		double best = 1e18;
		for (int x = gx - 4; x <= gx + 4; x++) {
			for (int z = gz - 4; z <= gz + 4; z++) {
				int fx = x, fz = z;
				if (m.gebiete.stream().anyMatch(a -> a[0] == fx && a[1] == fz)) {
					continue;
				}
				double d = Mth.square(x * 432 + 184 - p.getX()) + Mth.square(z * 432 + 184 - p.getZ());
				if (d < best) {
					best = d;
					beste = new int[] {x, z};
				}
			}
		}
		return beste;
	}

	/** Läuft die Gebiete ab. false = nichts mehr übrig. */
	private static boolean gebieteAblaufen(Minecraft mc, LocalPlayer p, Durchspielen.Merk m, int[][] jetzt, Fernblick blick) {
		if (jetzt[0] == null) {
			jetzt[0] = naechstesGebiet(m, p);
			if (jetzt[0] == null) {
				return false;
			}
		}
		gebietSpur(p);
		int mx = jetzt[0][0] * 432 + 184, mz = jetzt[0][1] * 432 + 184;
		// Von der Mitte aus sieht er nicht alles: Die Festung kann bis zu 180 Blöcke daneben anfangen. Darum erst noch die Ecken, in denen er nicht war.
		if (ecke == null || ecke[0] != jetzt[0][0] || ecke[1] != jetzt[0][1]) {
			ecke = new int[] {jetzt[0][0], jetzt[0][1], mx, mz, 0};
		}
		boolean bastion = ticksBastion++ % 100 == 0 && !Griff.sofort(p, 5, 6, s -> s.is(net.minecraft.world.level.block.Blocks.POLISHED_BLACKSTONE_BRICKS)
				|| s.is(net.minecraft.world.level.block.Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS), (w, b) -> Math.floorDiv(b.getX(), 432) == ecke[0]
						&& Math.floorDiv(b.getZ(), 432) == ecke[1]).isEmpty();
		if (bastion) {
			HolBot.melden("Hier steht eine Bastion, dann ist die Festung in einem anderen Gebiet.", false);
		}
		boolean haengt = blick.haengt();
		if (bastion || haengt || Math.hypot(ecke[2] - p.getX(), ecke[3] - p.getZ()) < 48) {
			int[] naechste = null;
			double best = 1e9;
			for (int e = 0; e < 4 && !bastion && ecke[4] < 4; e++) {
				int ex = mx + ((e & 1) == 0 ? -110 : 110), ez = mz + ((e & 2) == 0 ? -110 : 110);
				double d = Math.hypot(ex - p.getX(), ez - p.getZ());
				if (d < best && SPUR.stream().noneMatch(a -> Math.hypot(a[0] - ex, a[1] - ez) < 105)) {
					best = d;
					naechste = new int[] {ex, ez};
				}
			}
			if (naechste != null) {
				if (haengt) {
					SPUR.add(new int[] {ecke[2], ecke[3]}); // da kommt er nicht hin
				}
				ecke = new int[] {ecke[0], ecke[1], naechste[0], naechste[1], ecke[4] + 1};
				return true;
			}
			m.gebiete.add(jetzt[0]);
			Durchspielen.speichern();
			jetzt[0] = null;
			ecke = null;
			return true;
		}
		blick.tick(mc, p, ecke[2], ecke[3]);
		return true;
	}

	/** Wo er bei der Suche schon war (alle 30 Blöcke), und wohin im Gebiet er gerade läuft: {Gebiet x, z, Ziel x, z, Ecken bisher}. */
	private static final List<int[]> SPUR = new java.util.ArrayList<>();
	private static int[] ecke;
	private static int ticksBastion;

	private static void gebietSpur(LocalPlayer p) {
		int[] l = SPUR.isEmpty() ? null : SPUR.get(SPUR.size() - 1);
		if (l == null || Math.hypot(l[0] - p.getX(), l[1] - p.getZ()) > 30) {
			SPUR.add(new int[] {p.getBlockX(), p.getBlockZ()});
			if (SPUR.size() > 300) {
				SPUR.remove(0);
			}
		}
	}

	/** Festung suchen, zum Lohen-Spawner gehen und Lohen töten, bis genug Ruten da sind. */
	static final class Lohen extends Durchspielen.Basis {
		private final int[][] gebiet = new int[1][];
		private final Fernblick blick = new Fernblick();
		private BlockPos spawner;
		private BlockPos ziegel;
		private boolean zurLohe;
		private int rueckkehr, umsehen;
		private int nestVersuche, nestWarten;
		private boolean nestNeu;

		/** Die Mitte der Stellen, an denen er Lohen gesehen hat. */
		private static BlockPos nest(Durchspielen.Merk m) {
			if (m.lohen.isEmpty()) {
				return null;
			}
			int x = 0, y = 0, z = 0;
			for (int[] o : m.lohen) {
				x += o[0];
				y += o[1];
				z += o[2];
			}
			int n = m.lohen.size();
			return new BlockPos(x / n, y / n, z / n);
		}
		private int leer;

		private static boolean warDa(Durchspielen.Merk m, BlockPos b) {
			return m.festungTeile.stream().anyMatch(x -> Durchspielen.ort(x).closerThan(b, 13));
		}

		private static void abhaken(Durchspielen.Merk m, BlockPos b) {
			m.festungTeile.add(Durchspielen.ort(b));
			if (m.festungTeile.size() > 200) {
				m.festungTeile.remove(0);
			}
			m.festung = Durchspielen.ort(b);
			Durchspielen.speichern();
		}

		private static int fehlen(LocalPlayer p) {
			int hab = Durchspielen.hat(p, Items.BLAZE_ROD) * 2 + Durchspielen.hat(p, Items.BLAZE_POWDER) + Durchspielen.hat(p, Items.ENDER_EYE);
			return Durchspielen.augenZiel() - hab;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			Durchspielen.Merk m = Durchspielen.merk(mc);
			if (Boolean.getBoolean("holbot.debug") && ticks % 200 == 0) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("REISE Ruten {} ticks {}", Durchspielen.hat(p, Items.BLAZE_ROD), ticks);
			}
			if (fehlen(p) <= 0) {
				return "Genug Lohenruten.";
			}
			if (ticks > 20 * 60 * 60) {
				return "!Die Suche nach Lohen dauert zu lange.";
			}
			if (ticks % 40 == 0 && Durchspielen.hungert(p)) {
				return "!Mein Essen ist alle, ich hole erst neues.";
			}
			// Bei den Lohen heilt er sich mit Essen: gehen, bevor es ganz alle ist
			if (ticks % 40 == 20 && Durchspielen.essen(p) <= 3 && p.getHealth() >= 13 && p.level().dimension() == Level.NETHER) {
				if (fehlen(p) == 1) {
					m.sparsam = true;
					Durchspielen.speichern();
					return "Genug Lohenruten, das Essen wird knapp.";
				}
				Durchspielen.essenHolen = true;
				return "!Das Essen wird knapp, ich hole erst neues.";
			}
			if (!(Stellung.steht(p) && !ruteDraussen(p)) && !Griff.aufheben(mc, p, s -> s.is(Items.BLAZE_ROD), 14)) {
				was = "holt eine Lohenrute";
				return null;
			}
			if (spawner == null && m.spawner != null && p.blockPosition().closerThan(Durchspielen.ort(m.spawner), 900)) { // weiter weg: hier eine neue Festung suchen geht schneller
				spawner = Durchspielen.ort(m.spawner);
			}
			if (spawner != null) {
				double d = Math.sqrt(p.blockPosition().distSqr(spawner));
				if (d < 40 && !level.getBlockState(spawner).is(Blocks.SPAWNER)) {
					spawner = null;
					m.spawner = null;
					Durchspielen.speichern();
					return null;
				}
				BlockPos deckung = d < 34 && ticks > ohneDeckungBis && Griff.zaehlen(p, Werkbank::bauBlock) >= 6 ? Stellung.platz(level, spawner) : null;
				if ((deckung == null || Stellung.istDraussen()) && d > (Stellung.istDraussen() && ohneLohe > 20 * 8 ? 18 : 8)) {
					was = "geht zum Lohen-Spawner (" + (int) d + " m)";
					if (!Reise.unterwegs()) {
						Reise.zu(spawner, 5);
					}
					if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG && ++leer > 5) {
						return "!Ich komme nicht zum Lohen-Spawner.";
					}
					return null;
				}
				if (deckung != null && Stellung.istDraussen()) {
					// Ausfall: zur nächsten Lohe hin (kämpfen übernimmt der Bot, sobald er sie sieht)
					Entity e = Stellung.naechste(p, ohneLohe > 20 * 8);
					ohneLohe = e == null || e.distanceTo(p) > 8 ? ohneLohe + 1 : 0;
					if (e == null && !Stellung.rein()) {
						was = "hält Ausschau nach Lohen";
						HolBot.tastenLos(mc);
						return null;
					}
					if (e != null && !Stellung.rein()) {
						was = "stürmt hinaus";
						if (!Reise.unterwegs() || lohenOrt == null || !lohenOrt.closerThan(e.blockPosition(), 3)) {
							lohenOrt = e.blockPosition();
							Reise.zu(lohenOrt, 2);
							Reise.nurLaufen();
							Reise.hoechstens(ohneLohe > 20 * 8 ? 90 : 40);
						}
						if (Reise.tick(mc, p) == Reise.Stand.LAEUFT) {
							return null;
						}
					}
				}
				if (deckung != null && !Stellung.steht(p) && Stellung.rein()) {
					was = "geht in Deckung";
					if (Stellung.fastDa(mc, p)) {
						return null;
					}
					if (!Reise.unterwegs()) {
						Reise.zu(Stellung.zugang(level), 0.4);
						Reise.hoechstens(90);
					}
					if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
						ohneDeckungBis = ticks + 20 * 30;
					}
					return null;
				}
				Reise.stopp();
				HolBot.tastenLos(mc);
				was = "wartet auf Lohen (" + Durchspielen.hat(p, Items.BLAZE_ROD) + "/" + (Durchspielen.augenZiel() + 1) / 2 + " Ruten)";
				Entity lohe = level.getEntities(p, p.getBoundingBox().inflate(20), e -> e instanceof Blaze && e.isAlive() && Gesehen.wesen(p, e)).stream()
						.min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
				if (lohe != null) {
					Mensch.schauen(p, lohe.getEyePosition(), 8F);
				} else if (ticks % 60 == 0) {
					umschauen = Mensch.umschauPunkt(p);
				} else if (umschauen != null) {
					Mensch.schauen(p, umschauen, 4F);
				}
				return null;
			}
			// Noch kein Spawner: Festung suchen
			BlockPos bild = ticks % 5 == 0 ? Gesehen.spawnerImBild(p, level) : null;
			if (bild != null && ziegelNah(level, bild)) {
				spawner = bild;
				m.spawner = Durchspielen.ort(bild);
				Durchspielen.speichern();
				Reise.stopp();
				HolBot.melden("Ich habe einen Lohen-Spawner gefunden!", false);
				return null;
			}
			List<BlockPos> l = nebenbei(p, 60, 400, s -> s.is(Blocks.NETHER_BRICKS) || s.is(Blocks.SPAWNER),
					(w, b) -> w.getBlockState(b).is(Blocks.SPAWNER) ? ziegelNah(w, b) : (b.getX() & 3) == 0 && (b.getZ() & 3) == 0 && begehbar(w, b));
			if (l != null && !l.isEmpty()) {
				for (BlockPos b : l) {
					if (level.getBlockState(b).is(Blocks.SPAWNER)) {
						spawner = b;
						m.spawner = Durchspielen.ort(b);
						Durchspielen.speichern();
						Reise.stopp();
						HolBot.melden("Ich habe einen Lohen-Spawner gefunden!", false);
						return null;
					}
				}
				if (ziegel == null && l.size() >= 4) {
					teilWaehlen(p, level, m, l);
				}
			}
			// Lohen kommen aus dem Spawner: Wo eine fliegt, ist er nicht weit
			Entity spur = zurLohe || ticks % 20 != 0 ? null : level.getEntities(p, p.getBoundingBox().inflate(48, 24, 48), e -> e instanceof Blaze && e.isAlive() && Gesehen.wesen(p, e)).stream()
					.filter(e -> !warDa(m, e.blockPosition())).min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
			if (spur != null) {
				zurLohe = true;
				rueckkehr = 0;
				BlockPos b = spur.blockPosition();
				for (int i = 0; i < 8 && level.getBlockState(b.below()).getCollisionShape(level, b.below()).isEmpty(); i++) {
					b = b.below();
				}
				HolBot.melden("Da fliegt eine Lohe, der Spawner ist bestimmt in der Nähe.", false);
				ziegel = b;
				Reise.zu(ziegel, 5);
			}
			if (ziegel != null) {
				was = zurLohe ? "geht dahin, wo die Lohe herkommt" : "sucht in der Festung den Spawner";
				if (Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
					abhaken(m, ziegel);
					ziegel = null;
					zurLohe = false;
					umsehen = 36;
				}
				return null;
			}
			if (umsehen > 0) { // einmal rundherum schauen: Wo geht es weiter, wo ist die Plattform mit dem Spawner?
				umsehen--;
				was = "schaut sich in der Festung um";
				Reise.stopp();
				HolBot.tastenLos(mc);
				Mensch.drehen(p, p.getYRot() + 14, umsehen > 18 ? -12F : 12F, 14F);
				if (umsehen == 0) {
					suche = null; // die große Suche läuft noch mit dem Blick von vorhin
					teilWaehlen(p, level, m, Griff.sofort(p, 4, 900, s -> s.is(Blocks.NETHER_BRICKS),
							(w, b) -> (b.getX() & 3) == 0 && (b.getZ() & 3) == 0 && begehbar(w, b)));
				}
				return null;
			}
			// Hier irgendwo flogen Lohen: rundherum nachsehen und ihnen auflauern, bevor er eine neue Festung sucht
			BlockPos nest = nest(m);
			if (nest != null && nestVersuche < 7 && nest.closerThan(p.blockPosition(), 900)) {
				if (nestVersuche == 0 && !nestNeu) {
					nestNeu = true;
					m.festungTeile.removeIf(x -> Durchspielen.ort(x).closerThan(nest, 30)); // mit frischem Blick noch einmal
				}
				if (nestWarten > 0) {
					nestWarten--;
					was = "wartet, ob hier wieder Lohen auftauchen";
					Reise.stopp();
					HolBot.tastenLos(mc);
					Mensch.drehen(p, p.getYRot() + 4, nestWarten % 80 > 40 ? -14F : 8F, 8F);
					if (nestWarten == 0) {
						umsehen = 36;
					}
					return null;
				}
				was = "geht dahin, wo er Lohen gesehen hat";
				if (!Reise.unterwegs()) {
					BlockPos z = nest.offset(nestVersuche == 0 ? 0 : (int) (Math.random() * 25) - 12, nestVersuche % 3 == 2 ? 4 : 0, nestVersuche == 0 ? 0 : (int) (Math.random() * 25) - 12);
					Reise.zu(z, 6);
					Reise.hoechstens(400);
				}
				if (Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
					nestVersuche++;
					nestWarten = 20 * 6;
				}
				return null;
			}
			if (nest != null && nestVersuche >= 7) {
				m.lohen.clear();
				Durchspielen.speichern();
			}
			// Er war schon einmal in einer Festung: wieder dorthin, statt eine neue zu suchen
			if (m.festung != null && rueckkehr < 3) {
				BlockPos f = Durchspielen.ort(m.festung);
				double weit = Math.sqrt(f.distSqr(p.blockPosition()));
				if (weit < 900) {
					was = "geht zurück zur Festung (" + (int) weit + " m)";
					if (!Reise.unterwegs()) {
						Reise.zu(f, 4);
					}
					if (Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
						umsehen = 36;
						if (++rueckkehr >= 3) { // hier gibt es nichts Neues mehr zu sehen: eine andere Festung suchen
							m.festung = null;
							Durchspielen.speichern();
						} else if (rueckkehr == 2 && m.festungTeile.size() > 2) {
							m.festung = m.festungTeile.get((int) (Math.random() * m.festungTeile.size())); // von einer anderen Stelle aus schauen
						}
					}
					return null;
				}
			}
			was = "sucht eine Netherfestung";
			return gebieteAblaufen(mc, p, m, gebiet, blick) ? null : "!Ich habe überall gesucht und keine Festung gefunden.";
		}

		private Vec3 umschauen;
		private int ohneDeckungBis;
		private BlockPos lohenOrt;
		private int ohneLohe;
		private int hinZeit;
		private Entity beute;
		private int beuteZeit;
		private final java.util.Map<Integer, Integer> zuSchwer = new java.util.HashMap<>();

		/** Lohen kommen nicht von selbst näher: zu der hinlaufen, die am leichtesten zu erreichen ist. */
		private boolean sturm(Minecraft mc, LocalPlayer p) {
			if (beute != null && (!beute.isAlive() || beute.isRemoved() || Math.abs(beute.getY() - p.getY()) > 6)) {
				beute = null;
			}
			if (beute != null && ++beuteZeit > 20 * 7) {
				zuSchwer.put(beute.getId(), ticks + 20 * 10);
				beute = null;
			}
			for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(3), x -> x instanceof Blaze && x.isAlive())) {
				if (e.distanceTo(p) < 3.2F && p.hasLineOfSight(e)) {
					Reise.stopp();
					return false; // nah genug: zuschlagen
				}
			}
			if (beute == null) {
				beute = p.level().getEntities(p, p.getBoundingBox().inflate(16, 5, 16), x -> x instanceof Blaze && x.isAlive() && Stellung.nah(x) && Stellung.um(p, x, 3.5) <= 1 && zuSchwer.getOrDefault(x.getId(), 0) < ticks)
						.stream().min(Comparator.comparingDouble(x -> x.distanceTo(p) + 3 * Math.abs(x.getY() - p.getY()))).orElse(null);
				beuteZeit = 0;
				lohenOrt = null;
				if (beute == null) {
					return false;
				}
			}
			BlockPos b = beute.blockPosition();
			for (int i = 0; i < 4 && p.level().getBlockState(b.below()).getCollisionShape(p.level(), b.below()).isEmpty(); i++) {
				b = b.below(); // der Boden unter ihr
			}
			// Nicht hinunterspringen: Der Rückweg müsste mitten im Feuer gebaut werden. Und nicht weiter, wenn es schon weh tut
			if (Stellung.zuTief(b) || p.getHealth() < 13) {
				zuSchwer.put(beute.getId(), ticks + 20 * 6);
				beute = null;
				lohenOrt = null;
				Reise.stopp();
				return false;
			}
			if (!Reise.unterwegs() || lohenOrt == null || !lohenOrt.closerThan(b, 2.5)) {
				lohenOrt = b;
				Reise.zu(b, 1.6);
				Reise.nurLaufen();
				Reise.hoechstens(35);
			}
			was = "stürmt auf eine Lohe zu";
			if (Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
				lohenOrt = null;
				beuteZeit += 30;
				return false;
			}
			return true;
		}

		private static boolean ruteNah(LocalPlayer p) {
			return !p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(4, 1.5, 4),
					e -> e.getItem().is(Items.BLAZE_ROD) && !e.isInLava()).isEmpty();
		}

		private static boolean ruteDraussen(LocalPlayer p) {
			return !p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(14, 7, 14),
					e -> e.getItem().is(Items.BLAZE_ROD) && !e.isInLava()).isEmpty();
		}

		@Override
		public boolean vorrang(Minecraft mc, LocalPlayer p) {
			if (spawner == null || fehlen(p) <= 0 || p.level().dimension() != net.minecraft.world.level.Level.NETHER) {
				return false;
			}
			if (Stellung.steht(p)) {
				hinZeit = 0;
				return Stellung.tick(mc, p, ruteDraussen(p));
			}
			boolean zurueck = Stellung.hin(p);
			// Bei einem Ausfall liegt eine Rute gleich nebenan: mitnehmen, bevor er weiterkämpft
			if (!zurueck && Stellung.sammelt(p)) {
				was = "sammelt die Lohenruten ein";
				if (Stellung.imVorbeigehen(mc, p)) {
					return true;
				}
				if (Stellung.zurRute(mc, p) || !Griff.aufheben(mc, p, s -> s.is(Items.BLAZE_ROD), 18)) {
					return true;
				}
			}
			if (!zurueck && p.getHealth() > 9 && ruteNah(p) && !Griff.aufheben(mc, p, s -> s.is(Items.BLAZE_ROD), 5)) {
				was = "holt eine Lohenrute";
				return true;
			}
			if (zurueck && hinZeit < 20 * 12) {
				hinZeit++;
				was = "läuft zurück in die Deckung";
				if (Stellung.imVorbeigehen(mc, p)) {
					was = "schlägt sich in die Deckung durch";
					return true;
				}
				if (Stellung.fastDa(mc, p)) {
					return true;
				}
				BlockPos d = Stellung.platz((ClientLevel) p.level(), spawner);
				if (!Reise.unterwegs()) {
					Reise.zu(Stellung.zugang((ClientLevel) p.level()), 0.4);
					Reise.hoechstens(120);
				}
				if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
					hinZeit = 9999;
				}
				return true;
			}
			if (!zurueck && Stellung.istDraussen() && BotKampf.ohneSchlag(p) > 40 && sturm(mc, p)) {
				return true;
			}
			if (hinZeit > 0) {
				hinZeit = Math.max(0, hinZeit - (hinZeit > 300 ? 9000 : 1));
			}
			return false;
		}

		/** Welchen Teil der Festung als Nächstes? Gänge und Brücken ablaufen, nicht an Mauern und Pfeilern graben. Der Spawner steht oben auf einer Plattform. */
		private void teilWaehlen(LocalPlayer p, ClientLevel level, Durchspielen.Merk m, List<BlockPos> l) {
			BlockPos nest = nest(m);
			ziegel = l.stream().filter(b -> begehbar(level, b) && !warDa(m, b)).min(Comparator.comparingDouble(b -> Math.sqrt(b.distToCenterSqr(p.position()))
					+ (nest == null ? 0 : 0.8 * Math.sqrt(b.distSqr(nest)))
					+ (b.getY() + 1 > p.getY() ? 1 : 3) * Math.abs(b.getY() + 1 - p.getY()))).orElse(null);
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("FEST {} Stellen, {} neu, nächste {}", l.size(), l.stream().filter(b -> !warDa(m, b)).count(), ziegel);
			}
			if (ziegel != null) {
				rueckkehr = 0;
				Reise.stopp();
				if (m.festungTeile.isEmpty()) {
					HolBot.melden("Da ist eine Netherfestung. Ich suche den Lohen-Spawner.", false);
				}
				Reise.zu(ziegel.above(), 4);
			}
		}

		private static boolean begehbar(ClientLevel w, BlockPos b) {
			return w.getBlockState(b.above()).getCollisionShape(w, b.above()).isEmpty() && w.getBlockState(b.above(2)).getCollisionShape(w, b.above(2)).isEmpty();
		}

		private static boolean ziegelNah(ClientLevel w, BlockPos b) {
			for (BlockPos x : BlockPos.betweenClosed(b.offset(-3, -3, -3), b.offset(3, 1, 3))) {
				if (w.getBlockState(x).is(Blocks.NETHER_BRICKS)) {
					return true;
				}
			}
			return false;
		}

		@Override
		public void unterbrochen() {
			super.unterbrochen();
			ziegel = null;
		}
	}

	/** Endermen suchen (am besten im Wirrwald), ansehen, damit sie herkommen, und besiegen. */
	static final class Perlen extends Durchspielen.Basis {
		private final Fernblick blick = new Fernblick();
		private BlockPos wald;
		private Entity ziel;
		private int zielSeit;
		private final List<BlockPos> besucht = new ArrayList<>();
		private final java.util.Set<Integer> lassen = new java.util.HashSet<>();
		/** Ließen sich vom Turm oder Dach aus nicht anlocken. */
		private final java.util.Set<Integer> stur = new java.util.HashSet<>();
		private BlockPos turm;
		private BlockPos zielOrt;
		/** Hier stand er schon auf einem Turm: den nächsten woanders bauen. */
		private final List<BlockPos> tuerme = new ArrayList<>();
		private Entity gelockt;
		private int lockZeit;

		@Override
		public boolean vorrang(Minecraft mc, LocalPlayer p) {
			if (!EnderDach.tick(mc, p, this)) {
				return false;
			}
			was = EnderDach.was;
			return true;
		}

		/** Stehen hier Zombie-Piglins so nah, dass sie in den Kampf geraten würden? */
		private static boolean piglins(ClientLevel level, BlockPos b) {
			return !level.getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.ZombifiedPiglin.class, new net.minecraft.world.phys.AABB(b).inflate(6, 3, 6)).isEmpty();
		}

		/** Vom Turm aus: der nächste ruhige Enderman, den er sehen kann. Reagiert einer lange nicht, nimmt er einen anderen. */
		Entity locken(LocalPlayer p) {
			if (Durchspielen.hat(p, Items.ENDER_PEARL) + Durchspielen.hat(p, Items.ENDER_EYE) >= Durchspielen.augenZiel()
					|| liegtPerle(p)) {
				return null;
			}
			if (gelockt == null || !gelockt.isAlive() || gelockt.distanceTo(p) > LOCKWEITE || !p.hasLineOfSight(gelockt)) {
				gelockt = p.level().getEntities(p, p.getBoundingBox().inflate(LOCKWEITE - 4, 24, LOCKWEITE - 4), e -> e instanceof EnderMan && e.isAlive()
						&& !stur.contains(e.getId()) && p.hasLineOfSight(e)).stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
				lockZeit = 0;
			} else if (++lockZeit > 20 * 10) {
				stur.add(gelockt.getId());
				gelockt = null;
			}
			return gelockt;
		}

		/** Der nächste ruhige Enderman, auch wenn er ihn gerade nicht sieht. */
		EnderMan ruhiger(LocalPlayer p, double weite) {
			return p.level().getEntitiesOfClass(EnderMan.class, p.getBoundingBox().inflate(weite, 8, weite), e -> e.isAlive() && !e.isCreepy() && Gesehen.wesen(p, e)
					&& !stur.contains(e.getId())).stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
		}

		/** So weit weg darf ein Enderman sein, den er durch Anschauen herlockt (sie merken es bis 64 Blöcke). */
		private static final double LOCKWEITE = 44;
		private int wildSeit, vergeblich;

		/** Sieht man ihn von diesem Platz aus, auch wenn darüber ein Dach ist? */
		private static boolean vonHier(LocalPlayer p, BlockPos platz, Entity e) {
			Vec3 auge = Vec3.atBottomCenterOf(platz).add(0, p.getEyeHeight(), 0), ziel = e.getEyePosition(), d = ziel.subtract(auge);
			return d.y < d.horizontalDistance() * 0.18 && p.level().clip(new net.minecraft.world.level.ClipContext(auge, ziel, net.minecraft.world.level.ClipContext.Block.COLLIDER,
					net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
		}

		/** Grob, wie mühsam es dorthin ist: Hoch und runter kostet im Wirrwald viel Zeit. */
		private static double umweg(LocalPlayer p, BlockPos b) {
			return Math.hypot(b.getX() - p.getX(), b.getZ() - p.getZ()) + 3 * Math.abs(b.getY() - p.getY());
		}

		/** Schild, gutes Schwert und genug Leben: dann schlägt er einen Enderman im offenen Kampf, ohne viel abzubekommen. */
		private static boolean stark(LocalPlayer p) {
			return p.getOffhandItem().is(Items.SHIELD) && p.getHealth() >= 12 && (Werkbank.hat(p, s -> s.is(Items.IRON_SWORD) || s.is(Items.DIAMOND_SWORD) || s.is(Items.NETHERITE_SWORD)));
		}

		private void sagen(String was, LocalPlayer p) {
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("PERLEN {}: {} d={} sieht={} hp={}", was, ziel == null ? null : ziel.blockPosition(),
						ziel == null ? -1 : (int) ziel.distanceTo(p), ziel != null && p.hasLineOfSight(ziel), p.getHealth());
			}
		}

		void aufgeben(Entity e) {
			stur.add(e.getId());
		}

		/** Diesen eine Weile nicht mehr suchen. */
		void lassen(Entity e) {
			lassen.add(e.getId());
		}

		boolean aufgegeben(Entity e) {
			return stur.contains(e.getId());
		}

		/** Lohnt es sich, oben auf Endermen zu warten? */
		boolean wartet(LocalPlayer p) {
			return Durchspielen.hat(p, Items.ENDER_PEARL) + Durchspielen.hat(p, Items.ENDER_EYE) < Durchspielen.augenZiel() && !liegtPerle(p)
					&& !p.level().getEntitiesOfClass(EnderMan.class, p.getBoundingBox().inflate(40, 20, 40), e -> Gesehen.wesen(p, e)).isEmpty();
		}

		private static boolean liegtPerle(LocalPlayer p) {
			return !p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(12),
					e -> e.getItem().is(Items.ENDER_PEARL)).isEmpty();
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			int hab = Durchspielen.hat(p, Items.ENDER_PEARL) + Durchspielen.hat(p, Items.ENDER_EYE);
			if (hab >= Durchspielen.augenZiel()) {
				return "Genug Enderperlen.";
			}
			if (ticks > 20 * 60 * 60) {
				return "!Enderperlen sammeln dauert zu lange.";
			}
			if (ticks % 40 == 0 && Durchspielen.hungert(p)) {
				return "!Mein Essen ist alle, ich hole erst neues.";
			}
			if (!Griff.aufheben(mc, p, s -> s.is(Items.ENDER_PEARL), 16)) {
				was = "holt eine Enderperle";
				return null;
			}
			if (ziel == null || !ziel.isAlive() || ziel.distanceTo(p) > 60) {
				ziel = p.getHealth() < 16 ? null : level.getEntities(p, p.getBoundingBox().inflate(48, 24, 48), e -> e instanceof EnderMan && e.isAlive() && Gesehen.wesen(p, e)
						&& !lassen.contains(e.getId())).stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
				zielSeit = ticks;
				if (ziel != null) {
					Reise.stopp();
				}
			}
			if (ziel != null) {
				if (ticks - zielSeit > 20 * 40) {
					sagen("zu lange", p);
					lassen.add(ziel.getId());
					ziel = null;
					Reise.stopp();
					return null;
				}
				was = "sammelt Enderperlen (" + hab + "/" + Durchspielen.augenZiel() + ")";
				// Endermen merken den Blick auch von weitem und teleportieren sich dann her: nicht hinlaufen. Das Dach muss nur da stehen,
				// wo man ihn von darunter sieht
				boolean wild = ((EnderMan) ziel).isCreepy();
				wildSeit = wild ? wildSeit + 1 : 0;
				boolean ruhig = p.hasLineOfSight(ziel) && (!wild || ziel.distanceTo(p) > 8 && p.hurtTime == 0 && wildSeit < 40);
				Entity z = ziel;
				// Erst auf einen kleinen Turm an einer flachen Stelle: da oben kommen Endermen nicht an ihn heran
				BlockPos altes = turm == null && ruhig && ziel.distanceTo(p) < LOCKWEITE ? EnderDach.nahes(p, 14, 20 * 60) : null;
				if (altes != null && !vonHier(p, altes, z)) {
					altes = null;
				}
				if (altes != null) {
					turm = altes;
					Reise.zu(turm, 0.4);
					Reise.hoechstens(40);
					zielSeit = ticks;
				} else if (turm == null && ruhig && ziel.distanceTo(p) < LOCKWEITE && Griff.zaehlen(p, Werkbank::bauBlock) >= 6
						&& tuerme.stream().noneMatch(x -> x.closerThan(p.blockPosition(), 14))) {
					turm = EnderDach.stelle(level, p.blockPosition(), 12, b -> vonHier(p, b, z) && !piglins(level, b));
					if (turm == null && ziel.distanceTo(p) < 26 && !stark(p)) {
						// Sieht man ihn von keinem guten Platz aus, tritt er eben kurz unter dem Dach heraus und lockt ihn
						turm = EnderDach.stelle(level, p.blockPosition(), 12, b -> true);
					}
					if (turm != null) {
						Reise.zu(turm, 0.4);
						Reise.hoechstens(70);
						zielSeit = ticks;
					}
				}
				if (turm != null) {
					Reise.Stand st = Reise.unterwegs() ? Reise.tick(mc, p) : Reise.Stand.DA;
					if (st == Reise.Stand.LAEUFT) {
						return null;
					}
					tuerme.add(turm);
					boolean da = st == Reise.Stand.DA && p.blockPosition().closerThan(turm, 1.2);
					sagen(da ? "am Bauplatz" : "Bauplatz nicht erreicht", p);
					turm = null;
					if (da) {
						if (EnderDach.nahes(p, 2, 0) != null) {
							EnderDach.nutzen(EnderDach.nahes(p, 2, 0));
						} else if (stark(p)) {
							tuerme.add(p.blockPosition()); // mit Schild und Schwert schafft er einen einzelnen ohne Dach: gleich hier anlocken
						} else if (Griff.zaehlen(p, Werkbank::bauBlock) >= EnderDach.BLOECKE) {
							EnderDach.bauen(p);
						} else {
							HolBot.turmBauen(mc, p, 4);
						}
					}
					return null;
				}
				if (ziel.distanceTo(p) > LOCKWEITE || !p.hasLineOfSight(ziel) || wildSeit > 20 * 6) { // wütend, kommt aber nicht her: hingehen
					// Nur neu planen, wenn er weit weg gelaufen ist (sonst fängt er beim Graben immer wieder von vorn an)
					if (!Reise.unterwegs() || zielOrt == null || !zielOrt.closerThan(ziel.blockPosition(), 9)) {
						zielOrt = ziel.blockPosition();
						Reise.zu(zielOrt, wildSeit == 0 && (p.hasLineOfSight(ziel) || ziel.distanceTo(p) > 14) ? 8 : 2.5);
						Reise.hoechstens(75); // keine langen Brücken über Lava, nur um einen Enderman zu holen
						Reise.nurLaufen();
					}
					Reise.Stand st = Reise.tick(mc, p);
					// Ganz nah, aber durch die Wand nicht zu sehen (oder er kommt einfach nicht): nicht ewig danebenstehen
					vergeblich = st == Reise.Stand.LAEUFT ? 0 : vergeblich + 1;
					if (st == Reise.Stand.KEIN_WEG || vergeblich > 40) {
						sagen(vergeblich > 40 ? "nah, kommt aber nicht" : "kein Weg", p);
						vergeblich = 0;
						lassen.add(ziel.getId());
						ziel = null;
					}
					return null;
				}
				Reise.stopp();
				HolBot.tastenLos(mc);
				if (wild) {
					// Schon wütend: Solange man ihn ansieht, bleibt er stehen. Also nach unten schauen, dann kommt er
					was = "lässt den Enderman kommen";
					HolBot.nimm(p, st -> st.is(net.minecraft.tags.ItemTags.SWORDS));
					Vec3 d = ziel.position().subtract(p.position());
					Mensch.drehen(p, (float) Math.toDegrees(Math.atan2(-d.x, d.z)), 60F, 20F);
					return null;
				}
				// Ohne Turm nur, wenn er fit ist, es ein einzelner ist und neben ihm kein Abgrund und keine Lava ist
				if (p.getHealth() < (stark(p) ? 14 : 17) || !HolBot.ohneAbgrund(level, p.blockPosition(), stark(p) ? 2 : 3)
						|| level.getEntities(p, p.getBoundingBox().inflate(14), e -> e instanceof EnderMan && Gesehen.wesen(p, e)).size() > (stark(p) ? 3 : 1)) {
					sagen("ohne Turm zu gefährlich", p);
					lassen.add(ziel.getId());
					ziel = null;
					return null;
				}
				if (piglins(level, p.blockPosition())) { // ein Treffer daneben, und die ganze Gruppe ist wütend
					sagen("Piglins daneben", p);
					lassen.add(ziel.getId());
					ziel = null;
					return null;
				}
				// In die Augen schauen: er wird wütend und kommt. Den Kampf macht dann der Bot.
				Mensch.starren(p, ziel.getEyePosition(), 20F);
				return null;
			}
			List<BlockPos> l = nebenbei(p, 80, 200, s -> s.is(Blocks.WARPED_NYLIUM), (w, b) -> (b.getX() & 7) == 0 && (b.getZ() & 7) == 0 && w.getBlockState(b.above()).isAir());
			if (l != null && l.size() >= 4) {
				if (wald == null) {
					// Am liebsten dorthin, wo es eben ist (Platz für ein Dach, kein Abgrund) und wo er nicht erst hochklettern muss
					List<BlockPos> neu = l.stream().filter(b -> besucht.stream().noneMatch(x -> x.closerThan(b, 24)))
							.filter(b -> umweg(p, b) < 75).sorted(java.util.Comparator.comparingDouble(b -> umweg(p, b))).limit(12).toList();
					wald = neu.stream().filter(b -> EnderDach.stelle(level, b.above(), 5, x -> true) != null).findFirst()
							.orElse(neu.isEmpty() ? null : neu.get(0));
					if (wald == null) {
						besucht.clear(); // alles abgelaufen: nochmal von vorn, Endermen kommen nach
					} else {
						Reise.stopp();
						Reise.zu(wald, 4);
					}
				}
			}
			if (wald != null) {
				was = "sucht Endermen im Wirrwald (" + hab + "/" + Durchspielen.augenZiel() + " Perlen)";
				if (!Reise.unterwegs()) {
					Reise.zu(wald, 4);
				}
				if (Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
					besucht.add(wald);
					wald = null;
					lassen.clear(); // von hier aus kommt er vielleicht doch zu ihnen
					stur.clear();
				}
				return null;
			}
			was = "sucht Endermen (" + hab + "/" + Durchspielen.augenZiel() + " Perlen)";
			blick.erkunden(mc, p);
			return null;
		}
	}
}
