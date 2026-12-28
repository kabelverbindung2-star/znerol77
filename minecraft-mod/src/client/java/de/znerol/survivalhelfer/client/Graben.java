package de.znerol.survivalhelfer.client;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Graben wie ein vorsichtiger Mensch: eine Treppe schräg nach unten (nie senkrecht), auf der Zielhöhe gerade
 * Gänge (2 hoch, 1 breit). Wird Lava oder Wasser sichtbar, baut er es zu. Ist vor ihm ein Loch im Boden, baut
 * er es zu oder dreht um. Kies und Sand, die nachfallen, baut er weiter ab.
 */
final class Graben {
	private Graben() {
	}

	private static boolean strip;
	private static int zielY;
	private static Direction richtung = Direction.NORTH;
	private static BlockPos naechster;
	private static List<BlockPos> zellen = List.of();
	private static int ticks;
	private static int gang;
	private static int gaenge;
	private static boolean quer;
	private static int drehungen;
	/** Flache Schritte über Löcher hinweg (in Folge) und ob der aktuelle Schritt flach ist. */
	private static int flach;
	private static boolean flachJetzt;
	private static BlockPos zubauOrt;
	private static int zubauTicks;
	private static int zubauVersuche;
	/** Für die Anzeige. */
	static String was = "";
	/** Welches Erz er sucht (null = keins). Gesetzt vom Hol-Bot beim Erz-Graben. */
	static java.util.function.Predicate<BlockState> gespuer;

	/** Die Blöcke, mit denen er gerade eine Monstergruppe ausgesperrt hat: die gräbt er nicht gleich wieder auf. */
	private static final java.util.Set<BlockPos> MAUER = new java.util.HashSet<>();
	private static long mauerBis;

	static void mauer(BlockPos b) {
		if (System.currentTimeMillis() > mauerBis) {
			MAUER.clear();
		}
		mauerBis = System.currentTimeMillis() + 180_000;
		MAUER.add(b.immutable());
		MAUER.add(b.below());
	}

	/**
	 * In welcher Himmelsrichtung liegt im Umkreis von 24 Blöcken das meiste Erz, das er schon gesehen hat (z. B. vorhin in
	 * einer Höhle)? Verstecktes Erz zählt nicht, er spielt ohne X-Ray.
	 */
	private static Direction ahnung(Level level, BlockPos fuss) {
		if (gespuer == null) {
			return null;
		}
		int[] n = new int[4];
		var ich = net.minecraft.client.Minecraft.getInstance().player;
		Vec3 auge = ich == null ? Vec3.atCenterOf(fuss) : ich.getEyePosition();
		for (BlockPos b : BlockPos.betweenClosed(fuss.offset(-24, -4, -24), fuss.offset(24, 4, 24))) {
			if (((b.getX() + b.getY() + b.getZ()) & 1) != 0 || !gespuer.test(level.getBlockState(b))
					|| !(level instanceof net.minecraft.client.multiplayer.ClientLevel c) || !Gesehen.kennt(c, auge, b, 40)) { // nur Erz, das er wirklich gesehen hat
				continue;
			}
			int dx = b.getX() - fuss.getX();
			int dz = b.getZ() - fuss.getZ();
			Direction d = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST)
					: (dz > 0 ? Direction.SOUTH : Direction.NORTH);
			n[d.get2DDataValue()]++;
		}
		Direction beste = null;
		double bestWert = 2.5; // zu wenig Erz: kein Gefühl
		for (Direction d : Direction.Plane.HORIZONTAL) {
			double w = n[d.get2DDataValue()] + Mensch.zufall(0, 2);
			if (w > bestWert) {
				bestWert = w;
				beste = d;
			}
		}
		return beste;
	}

	/** Startet das Graben. {@code zielY}: bis zu dieser Höhe als Treppe, danach gerade Gänge (wenn {@code stripDanach}). */
	static void starten(LocalPlayer p, int hoehe) {
		zielY = hoehe;
		hoch = hoehe > p.getBlockY();
		strip = !hoch && p.getBlockY() <= zielY;
		richtung = p.getDirection();
		naechster = null;
		gang = 0;
		gaenge = 0;
		quer = false;
		drehungen = 0;
		zaehOrt = null;
		flach = 0;
		flachJetzt = false;
		zubauOrt = null;
		EGAL.clear();
		was = "";
	}

	/** Treppe nach oben (zum Ausgraben), statt nach unten. */
	private static boolean hoch;

	private static BlockPos zaehOrt;
	private static int zaehTicks;

	static boolean strip() {
		return strip;
	}

	/** Nach einer Unterbrechung (Abbauen eines Erzes, Kampf …) den Schritt neu planen. */
	static void neuPlanen() {
		naechster = null;
		zubauOrt = null;
	}

	/** Ein Tick. null = gräbt weiter, sonst ein Grund zum Aufhören. */
	static String tick(Minecraft mc, LocalPlayer p, boolean stripErlaubt) {
		Level level = p.level();
		if (!p.onGround() && !p.isInWater()) {
			boolean aufStufe = hoch && naechster != null && p.getY() > naechster.getY() - 0.3;
			HolBot.tastenLos(mc);
			if (aufStufe) {
				// Beim Hochspringen in der Luft weiter nach vorne, sonst springt er ewig vor der Stufe auf und ab
				Vec3 z = Vec3.atBottomCenterOf(naechster).subtract(p.position());
				mc.options.keyUp.setDown(z.horizontalDistance() > 0.2 && Math.abs(net.minecraft.util.Mth.wrapDegrees(
						(float) Math.toDegrees(Math.atan2(-z.x, z.z)) - p.getYRot())) < 50F);
			}
			return null; // erst landen
		}
		ticks++;
		// Nur am Zubauen und Drehen (Wasser, lauter Höhlen): nach einer Dreiviertelminute woanders weitermachen
		if (zaehOrt == null || !zaehOrt.closerThan(p.blockPosition(), 6)) {
			zaehOrt = p.blockPosition();
			zaehTicks = 0;
			GESTOPFT.clear();
			nachgelaufen = 0;
		} else if (++zaehTicks > 20 * 30) {
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("GRABEN kaum voran: naechster {} zellen {} zubau {} drehungen {} blick {}/{} ticks {}", naechster, zellen,
						zubauOrt, drehungen, p.getYRot(), p.getXRot(), ticks);
			}
			zaehOrt = null;
			return "Hier komme ich kaum voran.";
		}
		// Er schwimmt: im Wasser geht das Graben fünfmal so langsam, und Ertrunkene kommen
		schwimmTicks = p.isInWater() && !p.onGround() && level.getFluidState(p.blockPosition().below()).is(FluidTags.WATER) ? schwimmTicks + 1 : 0;
		if (nachgelaufen > 2 || schwimmTicks > 30) {
			schwimmTicks = 0;
			nachgelaufen = 0;
			GESTOPFT.clear();
			zubauOrt = null;
			return "Hier ist alles voll Wasser.";
		}
		// Zuerst gefährliche Stellen zubauen
		if (zubauOrt != null) {
			if (!offen(level, zubauOrt)) {
				zubauOrt = null;
				naechster = null;
				return null;
			}
			if (++zubauTicks > 80) {
				zubauOrt = null;
				return drehen("Ich konnte eine gefährliche Stelle nicht zubauen.");
			}
			int z = zubauen(mc, p, zubauOrt);
			if (z != 0 && nurHoehle) {
				EGAL.add(zubauOrt); // nur eine Öffnung zur Höhle, kein Loch im Boden: dann bleibt sie eben offen
				zubauOrt = null;
				return null;
			}
			if (z == 2 && !strip && naechster != null && zubauOrt.equals(naechster.below()) && flach < 30) {
				// Loch unter der nächsten Stufe, aber zu weit weg: diesen Schritt flach gehen und den Boden davor zubauen
				flach++;
				flachJetzt = true;
				zubauOrt = null;
				naechster = null;
				return null;
			}
			return z == 0 ? null : z == 1 ? drehen("Ich habe keine Blöcke zum Zubauen.")
					: drehen("An das Loch komme ich nicht ran, ich grabe woanders weiter.");
		}
		BlockPos fuss = p.blockPosition();
		if (naechster == null && hoch) {
			if (fuss.getY() >= zielY || level.canSeeSky(fuss)) {
				return "OBEN";
			}
			BlockPos vorne = fuss.relative(richtung);
			naechster = vorne.above();
			zellen = List.of(fuss.above(2), vorne.above(2), vorne.above()); // Kopf frei, dann die Stufe
			ticks = 0;
			zubauVersuche = 0;
		}
		if (naechster == null) {
			if (!strip && fuss.getY() <= zielY) {
				if (!stripErlaubt) {
					return "TIEFE";
				}
				strip = true;
				gang = 0;
				Direction a = ahnung(p.level(), fuss);
				if (a != null) {
					richtung = a;
					was = "gräbt dorthin, wo er Erz gesehen hat";
				}
			}
			BlockPos vorne = fuss.relative(richtung);
			boolean gerade = strip || flachJetzt;
			naechster = gerade ? vorne : vorne.below();
			zellen = gerade ? List.of(vorne.above(), vorne) : List.of(vorne.above(), vorne, vorne.below());
			ticks = 0;
			zubauVersuche = 0;
		}
		if (ticks > 20 * 30) {
			return drehen("Ich komme hier nicht weiter.");
		}
		// Nicht in einen geschützten Bereich oder unter das eigene Haus graben (steht er schon drin, geht er vorher hinaus)
		if (!Gemerkt.schutz(fuss) && zellen.stream().anyMatch(z -> Gemerkt.schutz(z) || Gemerkt.schutz(z.relative(richtung)))) {
			return drehen("Hier ist ein geschützter Bereich.");
		}
		if (System.currentTimeMillis() < mauerBis && zellen.stream().anyMatch(MAUER::contains)) {
			return drehen("Dahinter warten die Monster.");
		}
		// Gefahren um die offenen Zellen: Lava/Wasser daneben, Loch im Boden
		for (BlockPos z : zellen) {
			BlockState s = level.getBlockState(z);
			if (!s.getFluidState().isEmpty()) {
				return beginneZubauen(z);
			}
			if (!HolBot.frei(level, z)) {
				continue;
			}
			for (Direction d : Direction.values()) {
				BlockPos n = z.relative(d);
				if (n.equals(fuss) || n.equals(fuss.above()) || zellen.contains(n)) {
					continue;
				}
				if (level.getFluidState(n).is(FluidTags.LAVA) || level.getFluidState(n).is(FluidTags.WATER)) {
					return beginneZubauen(n);
				}
				// Noch ohne Rüstung: nicht in Höhlen hineingraben, dort warten im Dunkeln Monster
				if (vorsichtig && !hoch && d != Direction.DOWN && d != richtung.getOpposite() && !EGAL.contains(n) && hoehle(level, n, d)) {
					// Die Stelle hinter dem Loch merken (das Loch selbst mauert er gleich zu)
					BlockPos drin = n.relative(d);
					for (int i = 0; i < 6 && level.getBlockState(drin.below()).isAir(); i++) {
						drin = drin.below();
					}
					if (level instanceof net.minecraft.client.multiplayer.ClientLevel c && Hoehlen.geraeumig(c, drin)) {
						Durchspielen.hoehleGesehen(drin);
					}
					if (d == richtung) {
						return drehen("Hier sind überall Höhlen.");
					}
					String r = beginneZubauen(n);
					nurHoehle = true;
					return r;
				}
			}
		}
		// Abbauen, von oben nach unten
		for (BlockPos z : zellen) {
			if (HolBot.frei(level, z)) {
				continue;
			}
			BlockState s = level.getBlockState(z);
			if (s.getDestroySpeed(level, z) < 0) {
				return drehen("Hier ist Grundgestein.");
			}
			if (s.hasBlockEntity() || s.is(net.minecraft.world.level.block.Blocks.OBSIDIAN) || s.is(net.minecraft.world.level.block.Blocks.NETHER_PORTAL)) {
				return drehen("Das mache ich lieber nicht kaputt."); // Kisten, Öfen, Portalrahmen
			}
			was = hoch ? "gräbt sich nach oben (Höhe " + fuss.getY() + ")" : strip ? "gräbt einen Gang (Höhe " + fuss.getY() + ")"
					: "gräbt eine Treppe nach unten (Höhe " + fuss.getY() + ")";
			// Unter viel Kies oder Sand rutscht immer neuer nach: nicht alles wegschaufeln, sondern abbiegen
			if (s.getBlock() instanceof net.minecraft.world.level.block.FallingBlock) {
				// Auf der Treppe ist er schnell unter dem Kies hindurch: da nur, wenn es wirklich nicht aufhört
				if (!hoch && ++kiesTicks > (strip ? 80 : 260)) {
					kiesTicks = strip ? 0 : -400; // danach erst einmal weitergraben, nicht im Kreis drehen
					Sicht.loslassen(mc);
					if (Boolean.getBoolean("holbot.debug")) {
						de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("GRABEN Kies bei {}: abbiegen", z);
					}
					return drehen("Hier rutscht immer neuer Kies nach.");
				}
			} else if (kiesTicks > 0 && p.tickCount % 2 == 0) {
				kiesTicks--;
			}
			HolBot.tastenLos(mc);
			Sicht.wunsch = kante(z, z.getY() - naechster.getY() + (strip || flachJetzt || hoch ? 0 : -1));
			int r = Sicht.durch(mc, p, z, 18F, b -> b.distManhattan(z) <= 2
					&& level.getBlockState(b).getDestroySpeed(level, b) >= 0);
			if (r == Sicht.NICHT_ZU_SEHEN) {
				Sicht.loslassen(mc);
				return drehen("Ich sehe den Block nicht.");
			}
			return null;
		}
		// Boden unter dem nächsten Schritt
		BlockPos boden = naechster.below();
		BlockState b = level.getBlockState(boden);
		if (b.getCollisionShape(level, boden).isEmpty() || !b.getFluidState().isEmpty()) {
			Sicht.loslassen(mc);
			return beginneZubauen(boden);
		}
		// Hingehen
		Vec3 ziel = Vec3.atBottomCenterOf(naechster);
		if (hier == null || hier.subtract(p.position()).horizontalDistanceSqr() > 0.01) { // auf der Stelle hüpfen zählt nicht als Weg
			hier = p.position();
			stehtTicks = 0;
		} else if (++stehtTicks > 30) {
			// Er drückt nach vorne und kommt nicht vom Fleck: irgendetwas ist im Weg
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("GRABEN steht {} -> {} zellen {} boden {} vorne {}/{}", p.position(), naechster, zellen, b,
						level.getBlockState(naechster), level.getBlockState(naechster.above()));
			}
			hier = null;
			Sicht.loslassen(mc);
			return drehen("Hier komme ich nicht durch.");
		}
		double rest = ziel.subtract(p.position()).horizontalDistance();
		if (fuss.equals(naechster) && rest < 0.3) {
			HolBot.tastenLos(mc);
			naechster = null;
			drehungen = 0;
			if (flachJetzt) {
				flachJetzt = false; // nächster Schritt wieder nach unten
			} else {
				flach = 0;
			}
			if (strip && !quer && gang > 0 && gang % 10 == 0) {
				// Unterwegs ab und zu "nachspüren": liegt das Erz eher seitlich, dorthin abbiegen
				Direction a = ahnung(p.level(), fuss);
				if (a != null && a != richtung && a != richtung.getOpposite()) {
					richtung = a;
					gang = 0;
					return null;
				}
			}
			if (strip && ++gang >= (quer ? 4 : 40)) {
				// Am Gangende: abbiegen, ein Stück quer, dann parallel zurück (wie beim Strip-Mining)
				richtung = gaenge % 2 == 0 ? richtung.getClockWise() : richtung.getCounterClockWise();
				if (quer) {
					gaenge++;
				}
				quer = !quer;
				gang = 0;
			}
			return hoch ? null : tick(mc, p, stripErlaubt); // gleich weitergraben, nicht erst einen Moment stehen
		}
		float yaw = (float) Math.toDegrees(Math.atan2(-(ziel.x - p.getX()), ziel.z - p.getZ()));
		if (vorausgraben(mc, p, level, ziel)) {
			return null; // (hier nicht loslassen, sonst fängt das Abbauen jeden Tick von vorn an)
		}
		Sicht.loslassen(mc);
		Mensch.drehenWeich(p, yaw, strip ? 12F : 32F, 14F);
		mc.options.keyUp.setDown(rest > 0.12 && Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - p.getYRot())) < 35F);
		mc.options.keySprint.setDown(false);
		mc.options.keyJump.setDown(hoch && p.onGround() && rest > 0.2); // eine Stufe hoch: springen
		was = hoch ? "geht die Treppe hoch (Höhe " + fuss.getY() + ")" : strip ? "gräbt einen Gang (Höhe " + fuss.getY() + ")" : "geht die Treppe runter (Höhe " + fuss.getY() + ")";
		return null;
	}

	private static final java.util.Set<BlockPos> EGAL = new java.util.HashSet<>();
	private static boolean nurHoehle;
	private static Vec3 hier;
	private static int stehtTicks, kiesTicks;

	/** Höhlen lieber zumachen als hineingehen (setzt der Hol-Bot, solange er keine Rüstung hat). */
	static boolean vorsichtig;

	/** Dunkle Luft, hinter der es noch weitergeht (kein einzelnes Loch). */
	private static boolean hoehle(Level level, BlockPos n, Direction d) {
		return level.getBlockState(n).isAir() && level.getBlockState(n.relative(d)).isAir() && !level.canSeeSky(n)
				&& level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, n) < 8;
	}

	/** Was er hier schon zugebaut hat. Gräbt er es wieder auf und es läuft wieder voll (er steht selbst im Wasser), hilft nur weggehen. */
	private static final java.util.Set<BlockPos> GESTOPFT = new java.util.HashSet<>();
	private static int nachgelaufen;
	private static int schwimmTicks;

	/** Zielt nah an die Kante zum nächsten Block: Dann muss er die Maus zwischen oben und unten kaum bewegen. {@code h} = 1 oben, 0 vorne, -1 die Stufe. */
	private static Vec3 kante(BlockPos z, int h) {
		double vor = h < 0 ? 0.3 : 0.46, seite = Mensch.zufall(-0.1, 0.1);
		return new Vec3(z.getX() + 0.5 - richtung.getStepX() * vor + richtung.getStepZ() * seite,
				z.getY() + (h > 0 ? Mensch.zufall(0.1, 0.25) : h < 0 ? 0.96 : strip ? Mensch.zufall(0.75, 0.9) : Mensch.zufall(0.3, 0.6)),
				z.getZ() + 0.5 - richtung.getStepZ() * vor + richtung.getStepX() * seite);
	}

	/** Im Gehen schon den nächsten Block oben vor sich abbauen, wie ein geübter Spieler. false = hier lieber erst hingehen. */
	private static boolean vorausgraben(Minecraft mc, LocalPlayer p, Level level, Vec3 ziel) {
		if (hoch || flachJetzt || strip && gang + 1 >= (quer ? 4 : 40)) {
			return false; // dort geht es gleich um die Ecke
		}
		double seite = richtung.getAxis() == Direction.Axis.X ? ziel.z - p.getZ() : ziel.x - p.getX();
		BlockPos v = naechster.relative(richtung).above();
		BlockState s = level.getBlockState(v);
		if (Math.abs(seite) > 0.2 || HolBot.frei(level, v) || !s.getFluidState().isEmpty() || s.getDestroySpeed(level, v) < 0 || s.hasBlockEntity()
				|| s.is(net.minecraft.world.level.block.Blocks.OBSIDIAN) || s.getBlock() instanceof net.minecraft.world.level.block.FallingBlock || Gemerkt.schutz(v)
				|| Gemerkt.schutz(v.relative(richtung)) || MAUER.contains(v)) {
			return false;
		}
		for (Direction d : Direction.values()) {
			BlockPos n = v.relative(d);
			// Dahinter Wasser, Lava, etwas, das nachrutscht, oder eine Höhle: das schaut er sich erst aus der Nähe an
			if (!level.getFluidState(n).isEmpty() || level.getBlockState(n).getBlock() instanceof net.minecraft.world.level.block.FallingBlock
					|| vorsichtig && d != richtung.getOpposite() && hoehle(level, n, d)) {
				return false;
			}
		}
		HolBot.tastenLos(mc);
		Sicht.wunsch = kante(v, 1);
		if (Sicht.durch(mc, p, v, 18F, b -> false) != Sicht.LAEUFT) {
			Sicht.loslassen(mc);
			return false;
		}
		double vor = (ziel.x - p.getX()) * richtung.getStepX() + (ziel.z - p.getZ()) * richtung.getStepZ();
		mc.options.keyUp.setDown(vor > 0.1 && Math.abs(net.minecraft.util.Mth.wrapDegrees(richtung.toYRot() - p.getYRot())) < 30F);
		was = strip ? "gräbt einen Gang (Höhe " + p.getBlockY() + ")" : "geht die Treppe runter (Höhe " + p.getBlockY() + ")";
		return true;
	}

	/** Wann er zuletzt nasse Löcher gestopft hat. */
	private static final java.util.List<Integer> NASS = new java.util.ArrayList<>();

	private static String beginneZubauen(BlockPos pos) {
		if (zellen.contains(pos) && !GESTOPFT.add(pos.immutable())) {
			nachgelaufen++;
			return drehen("Hier läuft immer wieder etwas nach.");
		}
		if (++zubauVersuche > 6) {
			return drehen("Hier fließt immer wieder etwas nach.");
		}
		// Fünf nasse Löcher in einer halben Minute: Hier liegt ein ganzer See hinter dem Stein. Weg da, statt eins nach dem anderen zu stopfen
		LocalPlayer ich = Minecraft.getInstance().player;
		if (ich != null && ich.level().getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)) {
			int jetzt = ich.tickCount;
			NASS.removeIf(z -> z > jetzt || jetzt - z > 20 * 30);
			NASS.add(jetzt);
			if (NASS.size() >= 5) {
				NASS.clear();
				GESTOPFT.clear();
				return "Hier ist alles voll Wasser.";
			}
		}
		zubauOrt = pos.immutable();
		nurHoehle = false;
		zubauTicks = 0;
		was = "baut eine gefährliche Stelle zu";
		return null;
	}

	private static String drehen(String grund) {
		naechster = null;
		zubauOrt = null;
		if (++drehungen > 8) {
			return grund + " Ich höre mit dem Graben auf.";
		}
		richtung = Mensch.chance(0.5) ? richtung.getClockWise() : richtung.getCounterClockWise();
		gang = 0;
		quer = false;
		return null;
	}

	/** Luft, Wasser, Lava oder etwas ohne Hitbox (dann kann man hineinfallen oder es fließt). */
	static boolean offen(Level level, BlockPos pos) {
		BlockState s = level.getBlockState(pos);
		return s.getCollisionShape(level, pos).isEmpty() || !s.getFluidState().isEmpty();
	}

	/**
	 * Setzt einen Block an diese Stelle: Bau-Block in die Hand (Platz 8), hinschauen, Rechtsklick auf eine Seite
	 * daneben. 0 = läuft, 1 = keine Blöcke da, 2 = keine Seite in Reichweite, an die man den Block setzen kann.
	 */
	static int zubauen(Minecraft mc, LocalPlayer p, BlockPos ort) {
		HolBot.tastenLos(mc);
		int slot = Werkbank.leisteMit(p, Werkbank::bauBlock);
		if (slot < 0) {
			if (Werkbank.hat(p, Werkbank::bauBlock)) {
				Werkbank.inLeiste(p, Werkbank::bauBlock);
				return 0;
			}
			return 1;
		}
		if (!HolBot.waehle(p, slot)) {
			return 0;
		}
		// Eine feste Nachbarseite suchen, an die man den Block setzen kann
		Level level = p.level();
		BlockHitResult klick = null;
		double beste = 99;
		for (Direction d : Direction.values()) {
			BlockPos n = ort.relative(d);
			if (offen(level, n)) {
				continue;
			}
			Vec3 seite = Vec3.atCenterOf(ort).add(d.getStepX() * 0.5, d.getStepY() * 0.5, d.getStepZ() * 0.5);
			double abstand = p.getEyePosition().distanceTo(seite);
			if (abstand < beste && abstand <= p.blockInteractionRange() - 0.2) {
				beste = abstand;
				klick = new BlockHitResult(seite, d.getOpposite(), n, false);
			}
		}
		if (klick == null) {
			return 2;
		}
		if (Mensch.schauen(p, klick.getLocation(), 22F)) {
			BlockHitResult h = Sicht.fadenkreuz(p);
			// Zeigt das Fadenkreuz auf eine Seite, an der der Block an die richtige Stelle käme? Dann die nehmen.
			BlockHitResult nutzen = h != null && h.getBlockPos().relative(h.getDirection()).equals(ort) ? h : klick;
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, nutzen);
			p.swing(InteractionHand.MAIN_HAND);
		}
		return 0;
	}
}
