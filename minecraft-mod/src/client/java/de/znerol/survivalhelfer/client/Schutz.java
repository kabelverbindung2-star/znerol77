package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Selbstschutz des Hol-Bots (seit 1.24.0, ungetestet):
 * <ul>
 * <li>Spannt ein Skelett den Bogen, läuft er seitwärts.</li>
 * <li>Einmauern: angeschlagen oder ohne Waffe läuft er in eine Ecke und baut den Rest mit Blöcken zu (seit 1.61.0).</li>
 * <li>Eingraben: Sind nachts zu viele Monster an der Oberfläche, gräbt er sich 3 Blöcke tief ein, macht über sich zu
 * und wartet bis zum Morgen. Danach macht er auf und baut sich wieder hoch.</li>
 * </ul>
 */
final class Schutz {
	private Schutz() {
	}

	private enum Stufe { HIN, MAUERN, RUNTER, DECKEL, WARTEN, AUF, AUFBRECHEN, TUNNEL }

	private static boolean laeuft;
	private static Stufe stufe;
	private static BlockPos loch;
	private static int startY;
	private static int ticks;
	private static int pause;
	private static int zickzack;
	private static boolean zickLinks;
	/** Hat er im letzten Tick ausgewichen (dann die Seitentasten wieder loslassen)? */
	private static boolean wich;
	/** Basen-Suche: so lange warten, bis aufmachen() kommt (nicht nur bis zum Morgen). */
	private static boolean lang;
	private static boolean aufmachen;
	/** So viele Blöcke gräbt er sich ein (0 = das Loch ist schon tief genug, nur der Deckel fehlt). */
	private static int tiefe = 3;
	/** Unterschlupf: Weg dorthin und die Blöcke, die er selbst gesetzt hat. */
	private static java.util.List<BlockPos> hin;
	private static int hinIndex;
	private static final java.util.List<BlockPos> GESETZT = new java.util.ArrayList<>();
	private static int fitSeit;

	static int tiefe() {
		return tiefe;
	}

	private static BlockPos deckelOrt() {
		return new BlockPos(loch.getX(), startY - tiefe + 2, loch.getZ());
	}

	/** Basen-Suche: Deckel wieder aufmachen und weiter. */
	static void aufmachen() {
		aufmachen = true;
	}

	static boolean laeuft() {
		return laeuft;
	}

	static void abbrechen(Minecraft mc) {
		if (laeuft) {
			mc.options.keyAttack.setDown(false);
		}
		laeuft = false;
	}

	// ------------------------------------------------------------------ Pfeilen ausweichen

	/**
	 * Spannt ein sichtbares Skelett den Bogen, läuft er seitwärts (fliegenden Pfeilen weicht {@link Pfeile} aus).
	 * Gibt true zurück, wenn er gerade ausweicht (dann hat er die Seitentasten gedrückt).
	 */
	static boolean ausweichen(Minecraft mc, LocalPlayer p) {
		// Ein Skelett (oder anderer Schütze) zielt gerade auf mich: Zickzack
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(16), x -> x instanceof Enemy
				&& x instanceof net.minecraft.world.entity.LivingEntity l && l.isUsingItem())) {
			if (!p.hasLineOfSight(e)) {
				continue;
			}
			if (--zickzack <= 0) {
				zickLinks = !zickLinks;
				zickzack = Mensch.ticks(22, 45); // länger in eine Richtung: wer dauernd wechselt, bleibt fast stehen und wird getroffen
			}
			Vec3 links = Vec3.directionFromRotation(0, p.getYRot() - 90F);
			if (HolBot.abgrund(p, links.scale(zickLinks ? 1 : -1), 3) || !Pfeile.platzNach(p, links.scale(zickLinks ? 1 : -1))) {
				zickLinks = !zickLinks;
				if (HolBot.abgrund(p, links.scale(zickLinks ? 1 : -1), 3) || !Pfeile.platzNach(p, links.scale(zickLinks ? 1 : -1))) {
					continue; // auf beiden Seiten kein Platz
				}
			}
			mc.options.keyLeft.setDown(zickLinks);
			mc.options.keyRight.setDown(!zickLinks);
			wich = true;
			return true;
		}
		if (wich) {
			wich = false;
			mc.options.keyLeft.setDown(false);
			mc.options.keyRight.setDown(false);
		}
		return false;
	}

	private static int schildHalten;

	/**
	 * Der Schütze, der gleich losschießt (Bogen fast ganz gespannt). Steht schon jemand direkt vor ihm, hebt er den Schild trotzdem kurz: ohne
	 * Rüstung kostet jeder Pfeil von hinten in der Gruppe drei Leben. Mit guter Rüstung schlägt er lieber weiter.
	 */
	private static Entity schuetzeZielt(LocalPlayer p) {
		net.minecraft.world.entity.LivingEntity bester = null;
		boolean dran = false;
		for (net.minecraft.world.entity.LivingEntity e : p.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, p.getBoundingBox().inflate(17), x -> x instanceof Enemy && x.isAlive())) {
			double d = e.distanceTo(p);
			if (d < 3.6) {
				dran = true;
				continue;
			}
			if (e.isUsingItem() && e.getUseItem().is(net.minecraft.world.item.Items.BOW) && e.getTicksUsingItem() >= 14 && e.getTicksUsingItem() < 34
					&& (bester == null || d < bester.distanceTo(p)) && p.hasLineOfSight(e)) {
				bester = e;
			}
		}
		return dran && bester != null && (p.getArmorValue() >= 12 || bester.getTicksUsingItem() > 26) ? null : bester;
	}

	/** Wohin mit dem Schild? Er deckt die ganze vordere Hälfte: steht einer direkt vor ihm, zwischen den und den Schützen schauen. */
	private static Vec3 schildMitte(LocalPlayer p, Entity schuetze) {
		Vec3 a = schuetze.position().subtract(p.position()).multiply(1, 0, 1).normalize();
		Entity dran = p.level().getEntities(p, p.getBoundingBox().inflate(3), x -> x instanceof Enemy && x.isAlive() && x != schuetze && x.distanceTo(p) < 3.6 && p.hasLineOfSight(x)).stream()
				.min(java.util.Comparator.comparingDouble(x -> x.distanceToSqr(p))).orElse(null);
		Vec3 b = dran == null ? Vec3.ZERO : dran.position().subtract(p.position()).multiply(1, 0, 1).normalize();
		return dran == null || a.dot(b) < -0.2 ? schuetze.position().add(0, 1, 0) : p.getEyePosition().add(a.add(b).normalize().scale(4));
	}

	private static Vec3 schildBlick;
	private static int gegenschlag;

	/**
	 * Ein Geschoss fliegt auf ihn zu (Feuerball, Pfeil …): hindrehen und den Schild heben. Große Feuerbälle vom Ghast
	 * schlägt er zurück. true = er ist damit beschäftigt, alles andere wartet kurz.
	 */
	static boolean schild(Minecraft mc, LocalPlayer p) {
		if (gegenschlag > 0) {
			gegenschlag--;
		}
		boolean da = p.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD) && !p.getCooldowns().isOnCooldown(p.getOffhandItem());
		Vec3 mitte = p.position().add(0, p.getBbHeight() * 0.6, 0);
		Entity naechstes = null;
		double beste = 99;
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(18), x -> x instanceof net.minecraft.world.entity.projectile.Projectile)) {
			Vec3 v = e.getDeltaMovement();
			boolean kugel = e instanceof net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
			if (!kugel && !(e instanceof AbstractArrow) || v.lengthSqr() < 0.0025 || e.onGround()
					|| e instanceof net.minecraft.world.entity.projectile.Projectile g && g.getOwner() == p) {
				continue;
			}
			Vec3 zuMir = mitte.subtract(e.position());
			double t = zuMir.dot(v) / v.lengthSqr();
			if (t <= 0 || e.position().add(v.scale(t)).distanceTo(mitte) > 1.7 || zuMir.length() > 14) {
				continue;
			}
			if (e instanceof net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball && gegenschlag == 0) {
				Mensch.schauen(p, e.getBoundingBox().getCenter(), 40F);
				if (e.getBoundingBox().distanceToSqr(p.getEyePosition()) < 9.5) {
					mc.options.keyUse.setDown(false);
					mc.gameMode.attack(p, e);
					p.swing(InteractionHand.MAIN_HAND);
					gegenschlag = 10;
				}
				return zuMir.length() < 8;
			}
			// Ticks bis zum Einschlag (Feuerbälle werden unterwegs schneller). Der Schild wirkt erst nach 5 Ticks,
			// viel früher heben kostet nur Zeit zum Zuschlagen
			double tempo = v.length();
			double bis = kugel ? (Math.sqrt(tempo * tempo + 0.2 * zuMir.length()) - tempo) / 0.1 : zuMir.length() / tempo;
			if (bis > 10) {
				continue;
			}
			if (zuMir.length() < beste) {
				beste = zuMir.length();
				naechstes = e;
			}
		}
		if (Boolean.getBoolean("holbot.debug") && p.tickCount % 10 == 0 && (naechstes != null || schildHalten > 0)) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("SCHILD {} v={} weit={} halten={} blockt={}", naechstes, naechstes == null ? null : naechstes.getDeltaMovement(), beste, schildHalten, p.isBlocking());
		}
		// Ein Creeper zischt direkt neben ihm: Hinter dem Schild macht die Explosion gar keinen Schaden, wenn er ihn ansieht. Das geht vor Pfeilen
		net.minecraft.world.entity.monster.Creeper zischt = null;
		for (net.minecraft.world.entity.monster.Creeper c : p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.Creeper.class, p.getBoundingBox().inflate(6), x -> x.isAlive())) {
			double d = c.distanceTo(p);
			if (c.getSwelling(1F) > (d < 3 ? 0.3F : 0.55F) && d < 5.5 && p.hasLineOfSight(c) && (zischt == null || d < zischt.distanceTo(p))) {
				// Der Schild hält den Schaden ab, aber nicht den Stoß: am Abgrund lieber weglaufen, solange noch Zeit ist
				Vec3 weg = p.position().subtract(c.position()).multiply(1, 0, 1);
				if (c.getSwelling(1F) > 0.75F || weg.lengthSqr() < 0.01 || !HolBot.abgrund(p, weg.normalize(), 4)) {
					zischt = c;
				}
			}
		}
		if (zischt != null && da) {
			schildHalten = 5;
			schildBlick = zischt.position().add(0, 0.8, 0);
			if (Boolean.getBoolean("holbot.debug") && p.tickCount % 5 == 0) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("SCHILD Creeper d={} zischt={} blockt={}", String.format("%.1f", zischt.distanceTo(p)), zischt.getSwelling(1F), p.isBlocking());
			}
		} else if (naechstes == null && da && schuetzeZielt(p) instanceof Entity s) {
			// Der Pfeil ist schneller da, als der Schild oben ist: schon heben, wenn das Skelett den Bogen fast gespannt hat
			schildHalten = 5;
			schildBlick = schildMitte(p, s);
			if (Boolean.getBoolean("holbot.debug") && p.tickCount % 5 == 0) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("SCHILD vorher {} d={} blockt={}", s.getType().toShortString(), String.format("%.1f", s.distanceTo(p)), p.isBlocking());
			}
		} else if (naechstes != null && da) {
			schildHalten = 5;
			schildBlick = naechstes.position();
		}
		if (schildHalten <= 0 || !da) {
			if (schildHalten > 0) {
				mc.options.keyUse.setDown(false);
			}
			schildHalten = 0;
			return false;
		}
		schildHalten--;
		HolBot.tastenLos(mc);
		Sicht.loslassen(mc);
		if (p.isUsingItem() && p.getUsedItemHand() == InteractionHand.MAIN_HAND) {
			mc.options.keyUse.setDown(false); // erst das Essen aus der Hand nehmen
			return true;
		}
		if (HolBot.handBenutzbar(p)) {
			HolBot.nimm(p, s -> s.is(net.minecraft.tags.ItemTags.SWORDS) || s.is(net.minecraft.tags.ItemTags.PICKAXES));
		}
		Mensch.schauen(p, schildBlick, 34F);
		mc.options.keyUse.setDown(schildHalten > 0);
		return true;
	}

	// ------------------------------------------------------------------ Eingraben

	/** Nacht und viele Monster in Sicht, er steht unter freiem Himmel und hat Blöcke zum Zumachen. */
	static boolean sollEingraben(LocalPlayer p) {
		Level level = p.level();
		if (level.dimension() != Level.OVERWORLD) {
			return false; // im Nether und Ende wird es nie Morgen
		}
		long zeit = level.getOverworldClockTime() % 24000;
		boolean nacht = zeit > 12800 && zeit < 23200;
		if (!p.onGround() || p.isInWater() || !level.canSeeSky(p.blockPosition()) || !Werkbank.hat(p, Werkbank::bauBlock)) {
			return false;
		}
		int monster = 0;
		for (Entity e : level.getEntities(p, p.getBoundingBox().inflate(20), x -> x instanceof Enemy && !(x instanceof Player)
				&& x.isAlive())) {
			if (p.hasLineOfSight(e) && !(e instanceof net.minecraft.world.entity.monster.EnderMan m && !Endermen.boese(m))) {
				if (e.distanceTo(p) < 12) {
					return false; // zu spät: bis das Loch tief genug ist, schlägt der schon zu
				}
				monster++;
			}
		}
		return monster >= (nacht ? 4 : 6) && lochMoeglich(p);
	}

	/** Nacht, er ist draußen, gerade ist nichts Gefährliches in der Nähe, und er hat Essen: dann lieber im Loch auf den Morgen warten. */
	static boolean nachtAbwarten(LocalPlayer p) {
		Level level = p.level();
		if (level.dimension() != Level.OVERWORLD || laeuft()) {
			return false;
		}
		long zeit = level.getOverworldClockTime() % 24000;
		if (zeit < 13000 || zeit > 22000 || !p.onGround() || p.isInWater() || HolBot.unterErde(p) || !Werkbank.hat(p, Werkbank::bauBlock)
				|| p.getFoodData().getFoodLevel() < 14 && !Werkbank.hat(p, HolBot::istEssen)) {
			return false;
		}
		for (Entity e : level.getEntities(p, p.getBoundingBox().inflate(12), x -> x instanceof Enemy && !(x instanceof Player) && x.isAlive())) {
			if (p.hasLineOfSight(e) && !(e instanceof net.minecraft.world.entity.monster.EnderMan m && !Endermen.boese(m))) {
				return false;
			}
		}
		return lochMoeglich(p);
	}

	/** 3 Blöcke unter den Füßen: fest, nichts Fallendes, keine Lava, darunter Boden (keine Höhle). */
	static boolean lochMoeglich(LocalPlayer p) {
		Level level = p.level();
		BlockPos fuss = p.blockPosition();
		for (int dy = 1; dy <= 4; dy++) {
			BlockPos b = fuss.below(dy);
			BlockState s = level.getBlockState(b);
			if (p.isInWater() || s.isAir() || s.getBlock() instanceof FallingBlock || !s.getFluidState().isEmpty()
					|| s.getDestroySpeed(level, b) < 0 || s.getDestroySpeed(level, b) > 5) {
				return false;
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (level.getBlockState(b.relative(d)).getFluidState().is(FluidTags.LAVA)) {
					return false;
				}
			}
		}
		return true;
	}

	static void starten(LocalPlayer p) {
		starten(p, false);
	}

	private static boolean kurz;
	/** So lange läuft er auf dem Weg zur Ecke schon gegen einen Block. */
	private static int haengt;
	/** Wann er zuletzt im zugemachten Loch lieber gearbeitet als gewartet hat. */
	private static int drinGearbeitet = -100000;

	/** Er steht schon in einem Loch: nur so tief graben wie nötig, Deckel drauf. */
	static void startenKurz(LocalPlayer p, int graben) {
		starten(p, false);
		kurz = true;
		tiefe = graben;
	}

	/** In eine Ecke in der Nähe laufen und den Rest zumauern ({@code weg} beginnt, wo er steht). */
	static void startenEcke(LocalPlayer p, java.util.List<BlockPos> weg) {
		starten(p, false);
		kurz = true;
		stufe = Stufe.HIN;
		hin = weg;
		hinIndex = 0;
		haengt = 0;
		loch = weg.getLast();
		GESETZT.clear();
	}

	/** Nur zum Erholen: zumachen, essen, und wieder raus, sobald er fit ist. */
	static void startenKurz(LocalPlayer p) {
		starten(p, false);
		kurz = true;
	}

	static void starten(LocalPlayer p, boolean langWarten) {
		kurz = false;
		lang = langWarten;
		aufmachen = false;
		laeuft = true;
		tiefe = 3;
		hin = null;
		fitSeit = 0;
		tunnelZu = false;
		tunnelFrei = null;
		stufe = Stufe.RUNTER;
		loch = p.blockPosition();
		startY = p.getBlockY();
		ticks = 0;
		pause = 0;
	}

	/** null = läuft, true = fertig (oben wieder raus: jetzt hochbauen), false = abgebrochen. */
	static Boolean tick(Minecraft mc, LocalPlayer p) {
		ticks++;
		if (pause > 0) {
			pause--;
			return null;
		}
		HolBot.tastenLos(mc);
		return switch (stufe) {
			case HIN -> hin(mc, p);
			case MAUERN -> mauern(mc, p);
			case AUFBRECHEN -> aufbrechen(mc, p);
			case RUNTER -> p.isInWater() ? imWasser() : runter(mc, p);
			case DECKEL -> deckel(mc, p);
			case WARTEN -> warten(mc, p);
			case AUF -> auf(mc, p);
			case TUNNEL -> tunnel(mc, p);
		};
	}

	/** Er gräbt noch und ist höchstens einen Block tief: da kommen die Monster noch an ihn heran. */
	static boolean nochOffen(LocalPlayer p) {
		return laeuft && stufe == Stufe.RUNTER && p.getBlockY() >= startY - 1 && (!kurz || !Lage.gefangen(p));
	}

	private static boolean feindNah(LocalPlayer p, double weit) {
		return !p.level().getEntities(p, p.getBoundingBox().inflate(weit), x -> x instanceof Enemy && x.isAlive() && x.distanceTo(p) < weit && p.hasLineOfSight(x)).isEmpty();
	}

	private static Boolean aufgeben(Minecraft mc) {
		laeuft = false;
		Sicht.loslassen(mc);
		HolBot.tastenLos(mc);
		return false;
	}

	/** Zur Ecke laufen, Feld für Feld. */
	private static Boolean hin(Minecraft mc, LocalPlayer p) {
		if (ticks > 20 * 6 || feindNah(p, 1.6)) {
			return aufgeben(mc); // zu spät: doch weglaufen oder kämpfen
		}
		Vec3 ziel = Vec3.atBottomCenterOf(hin.get(hinIndex));
		double weit = ziel.subtract(p.position()).horizontalDistance();
		if (hinIndex < hin.size() - 1 && weit < 0.6) {
			hinIndex++;
			return null;
		}
		if (hinIndex == hin.size() - 1 && weit < 0.22 && p.onGround()) {
			stufe = Stufe.MAUERN;
			ticks = 0;
			return null;
		}
		HolBot.gehe(mc, p, ziel, true);
		if (weit < 0.8 && hinIndex == hin.size() - 1) {
			mc.options.keySprint.setDown(false);
		}
		// Hängt er an einem Block: hinaufspringen, wenn es eine Stufe ist, sonst nicht weiter dagegenlaufen, während das Monster kommt
		haengt = p.horizontalCollision && p.onGround() && p.getDeltaMovement().horizontalDistance() < 0.05 ? haengt + 1 : Math.max(0, haengt - 1);
		if (haengt > 2 && ziel.y > p.getY() + 0.5 && Lage.stufeVor(p, ziel.subtract(p.position()))) {
			mc.options.keyJump.setDown(true);
		}
		if (haengt > 12) {
			return aufgeben(mc);
		}
		return null;
	}

	/** Alle Lücken um sich herum zumachen, zuerst die, aus deren Richtung das nächste Monster kommt. */
	private static Boolean mauern(Minecraft mc, LocalPlayer p) {
		var level = (net.minecraft.client.multiplayer.ClientLevel) p.level();
		if (!p.blockPosition().equals(loch) && ticks > 10 || ticks > 20 * 8) {
			return aufgeben(mc);
		}
		java.util.List<BlockPos> fehlt = Lage.luecken(level, loch);
		if (fehlt.isEmpty()) {
			stufe = Stufe.WARTEN;
			ticks = 0;
			HolBot.melden("Ich habe mich eingemauert und erhole mich kurz.", false);
			return null;
		}
		Entity naechstes = level.getEntities(p, p.getBoundingBox().inflate(12), x -> x instanceof Enemy && x.isAlive()).stream()
				.min(java.util.Comparator.comparingDouble(x -> x.distanceTo(p))).orElse(null);
		BlockPos b = null;
		double wert = 1e9;
		for (BlockPos f : fehlt) {
			if (!level.getEntities(p, new net.minecraft.world.phys.AABB(f), x -> x instanceof net.minecraft.world.entity.LivingEntity).isEmpty()) {
				return aufgeben(mc); // da steht schon einer drin
			}
			int hoch = f.getY() - loch.getY();
			if (hoch == 1 && fehlt.contains(f.below()) || hoch == 2 && fehlt.size() > 1) {
				continue; // erst der untere Block, der Deckel zuletzt
			}
			double w = (naechstes == null ? 0 : naechstes.position().distanceTo(Vec3.atCenterOf(f)));
			if (w < wert) {
				wert = w;
				b = f;
			}
		}
		if (b == null) {
			return aufgeben(mc);
		}
		if (!GESETZT.contains(b)) {
			GESETZT.add(b);
		}
		boolean eilig = Griff.eilig;
		Griff.eilig = true;
		int r = Griff.setzen(mc, p, b, Werkbank::bauBlock);
		Griff.eilig = eilig;
		return r == Griff.GEHT_NICHT || r == Griff.FEHLT ? aufgeben(mc) : null;
	}

	/** Wieder hinaus: eine Seite aufmachen, die er selbst zugemauert hat. */
	private static Boolean aufbrechen(Minecraft mc, LocalPlayer p) {
		if (ticks > 20 * 20 || GESETZT.isEmpty()) {
			return aufgeben(mc);
		}
		BlockPos seite = null;
		for (BlockPos b : GESETZT) {
			if (b.getY() <= loch.getY() + 1 && !p.level().getBlockState(b).isAir()) {
				seite = seite == null || b.getY() > seite.getY() ? b : seite;
			}
		}
		if (seite == null) {
			seite = GESETZT.stream().filter(b -> !p.level().getBlockState(b).isAir()).findFirst().orElse(null);
		}
		if (seite == null) {
			return aufgeben(mc); // alles offen
		}
		BlockPos s = seite;
		HolBot.besteWerkzeug(p, p.level().getBlockState(s));
		Sicht.durch(mc, p, s, 20F, b -> b.equals(s));
		return null;
	}

	/** Im Wasser kann man sich nicht eingraben. */
	private static Boolean imWasser() {
		laeuft = false;
		return false;
	}

	private static Boolean runter(Minecraft mc, LocalPlayer p) {
		if (p.getBlockY() <= startY - tiefe && p.onGround()) {
			Sicht.loslassen(mc);
			stufe = Stufe.DECKEL;
			ticks = 0;
			pause = tiefe < 3 ? 0 : Mensch.ticks(4, 10);
			return null;
		}
		// Nach 8 s noch kein Block tiefer: hier darf man wohl nichts abbauen (Spawn-Schutz)
		if (ticks > 20 * 40 || ticks > 20 * 8 && p.getBlockY() >= startY) {
			mc.options.keyAttack.setDown(false);
			laeuft = false;
			if (ticks <= 20 * 40) {
				HolBot.melden("Hier geht kein Block kaputt (Spawn-Schutz?). Ich kann mich nicht eingraben.", false);
			}
			return false;
		}
		BlockPos unter = BlockPos.containing(loch.getX() + 0.5, p.getY() - 0.5, loch.getZ() + 0.5);
		HolBot.besteWerkzeug(p, p.level().getBlockState(unter));
		// In die Mitte des Lochs und senkrecht nach unten schauen, dann graben (Taste halten wie ein Mensch)
		Vec3 mitte = Vec3.atBottomCenterOf(loch);
		if (new Vec3(p.getX(), 0, p.getZ()).distanceTo(new Vec3(mitte.x, 0, mitte.z)) > 0.25) {
			HolBot.gehe(mc, p, mitte, false);
			mc.options.keySprint.setDown(false);
		}
		Sicht.durch(mc, p, unter, 20F, b -> b.equals(unter));
		return null;
	}

	private static Boolean deckel(Minecraft mc, LocalPlayer p) {
		BlockPos deckel = deckelOrt();
		if (!p.level().getBlockState(deckel).canBeReplaced()) {
			stufe = Stufe.WARTEN;
			ticks = 0;
			HolBot.melden(lang ? "Ich habe mich eingegraben und warte." : kurz ? "Ich habe mich eingegraben und erhole mich kurz." : "Ich habe mich eingegraben und warte bis zum Morgen.", false);
			return null;
		}
		if (ticks > 20 * 8 || !HolBot.nimm(p, Werkbank::bauBlock)) {
			if (ticks > 20 * 8) {
				laeuft = false;
				return false;
			}
			if (!Werkbank.hat(p, Werkbank::bauBlock)) {
				laeuft = false;
				return false;
			}
			return null;
		}
		// An die Innenseite einer Lochwand klicken, dann sitzt der Block genau über dem Kopf
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos wand = deckel.relative(d);
			if (p.level().getBlockState(wand).getCollisionShape(p.level(), wand).isEmpty()) {
				continue;
			}
			Direction seite = d.getOpposite();
			Vec3 punkt = Vec3.atCenterOf(wand).add(seite.getStepX() * 0.5, Mensch.zufall(-0.3, 0.3), seite.getStepZ() * 0.5);
			if (Mensch.schauen(p, punkt, kurz ? 40F : 15F)) {
				mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(punkt, seite, wand, false));
				p.swing(InteractionHand.MAIN_HAND);
				pause = Mensch.ticks(4, 8);
			}
			return null;
		}
		laeuft = false; // keine Wand zum Anklicken
		return false;
	}

	private static Boolean warten(Minecraft mc, LocalPlayer p) {
		long zeit = p.level().getOverworldClockTime() % 24000;
		boolean tag = zeit > 23500 || zeit < 12000;
		if (!lang && p.getFoodData().needsFood() && (p.getHealth() < p.getMaxHealth() || p.getFoodData().getFoodLevel() < 14)
				&& Werkbank.hat(p, HolBot.heilEssen(p))) {
			if (HolBot.nimm(p, HolBot.heilEssen(p))) {
				Sicht.essen(mc, p); // die Pause zum Essen nutzen
			}
			return null;
		}
		mc.options.keyUse.setDown(false);
		if (ticks % 80 == 0) {
			Mensch.schauen(p, Mensch.umschauPunkt(p), 4F);
		}
		if (kurz) {
			// Erst aufmachen, wenn oben keiner mehr wartet (sonst springt der Creeper mit ins Loch)
			boolean fit = p.getHealth() >= p.getMaxHealth() - 2;
			boolean heilt = p.getFoodData().getFoodLevel() >= 18 || Werkbank.hat(p, HolBot.heilEssen(p));
			fitSeit = fit ? fitSeit + 1 : 0;
			// Mit leerem Magen heilt hier nichts, Warten bringt also nichts. Aber hier drin ist er sicher: gleich das Eisen schmelzen und anziehen
			if (!fit && !heilt && hin == null && ticks > 20 * 4 && Math.abs(p.tickCount - drinGearbeitet) > 20 * 60 && HolBot.kannDrinArbeiten(mc, p)) {
				drinGearbeitet = p.tickCount;
				laeuft = false;
				HolBot.melden("Ohne Essen heile ich hier nicht. Ich mache mir hier drin erst einmal, was ich brauche.", false);
				return false;
			}
			boolean waffe = Werkbank.hat(p, s -> s.is(net.minecraft.tags.ItemTags.SWORDS) || s.is(net.minecraft.tags.ItemTags.AXES));
			// Oben warten mehrere: nicht zu ihnen hinaus, sondern unter der Erde von ihnen weg graben
			if (fit && fitSeit > 20 && ticks % 10 == 5 && !tunnelZu && HolBot.unterErde(p) && tunnelRichtung(p)) {
				stufe = Stufe.TUNNEL;
				ticks = 0;
				tunnelAb = p.blockPosition();
				HolBot.melden("Da warten noch welche auf mich. Ich grabe mich auf der anderen Seite heraus.", false);
				return null;
			}
			// Wieder gesund und bewaffnet: nicht ewig warten, sondern hinaus und kämpfen
			if (ticks > 20 * (fit ? 0 : heilt ? 75 : 20) && (ticks > 20 * 60 * (heilt ? 4 : 1) || waffe && fitSeit > 20 * 20 || ticks % 10 == 0 && obenFrei(p))) {
				stufe = hin != null ? Stufe.AUFBRECHEN : Stufe.AUF;
				ticks = 0;
			}
			return null;
		}
		// Morgen (nach mind. 30 s) oder spätestens nach 10 Minuten wieder raus; Basen-Suche: erst wenn aufmachen() kommt
		if (lang ? aufmachen : (tag && ticks > 20 * 30) || ticks > 20 * 60 * 10) {
			stufe = Stufe.AUF;
			ticks = 0;
		}
		return null;
	}

	private static Direction tunnelHin;
	private static BlockPos tunnelAb;
	/** Der Tunnel ging nicht (Wasser, Lava, zu hart): dann doch der alte Weg. */
	private static boolean tunnelZu;

	/** Wohin graben? Weg von den Monstern, die er hört, durch festen Stein. false = es wartet höchstens einer oder es geht nirgends. */
	private static boolean tunnelRichtung(LocalPlayer p) {
		Vec3 summe = Vec3.ZERO;
		int n = 0;
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(12, 8, 12), x -> x instanceof Enemy && x.isAlive()
				&& !(x instanceof net.minecraft.world.entity.monster.EnderMan m && !Endermen.boese(m)))) {
			summe = summe.add(e.position());
			n++;
		}
		if (n < 2) {
			return false;
		}
		BlockPos wo = BlockPos.containing(summe.scale(1.0 / n));
		Reise.meiden(wo, 11, 20 * 60 * 5);
		Vec3 weg = p.position().subtract(summe.scale(1.0 / n)).multiply(1, 0, 1);
		tunnelHin = null;
		double best = -1e9;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			boolean geht = true;
			for (int i = 1; i <= 2 && geht; i++) {
				geht = grabbar(p.level(), p.blockPosition().relative(d, i)) && grabbar(p.level(), p.blockPosition().relative(d, i).above());
			}
			double w = d.getStepX() * weg.x + d.getStepZ() * weg.z;
			if (geht && w > best) {
				best = w;
				tunnelHin = d;
			}
		}
		return tunnelHin != null;
	}

	/** Fester Stein oder Erde, nichts Flüssiges daneben. */
	private static boolean grabbar(Level level, BlockPos b) {
		BlockState s = level.getBlockState(b);
		if (s.isAir() || !s.getFluidState().isEmpty() || s.hasBlockEntity() || s.getBlock() instanceof FallingBlock || s.getDestroySpeed(level, b) < 0 || s.getDestroySpeed(level, b) > 5) {
			return false;
		}
		for (Direction d : Direction.values()) {
			if (!level.getFluidState(b.relative(d)).isEmpty() || d == Direction.UP && level.getBlockState(b.above()).getBlock() instanceof FallingBlock) {
				return false;
			}
		}
		return true;
	}

	/** Zwei hoch geradeaus, bis er weit genug weg ist oder in eine Höhle kommt. Hinter ihm ist alles zu, da kommt keiner nach. */
	private static Boolean tunnel(Minecraft mc, LocalPlayer p) {
		BlockPos fuss = p.blockPosition(), vor = fuss.relative(tunnelHin);
		boolean weit = fuss.distManhattan(tunnelAb) >= 14;
		boolean offen = p.level().getBlockState(vor).isAir() && p.level().getBlockState(vor.above()).isAir();
		if (weit || offen && !vor.equals(tunnelFrei) || feindNah(p, 6)) {
			return aufgeben(mc); // da: normal weiter
		}
		if (offen) {
			Sicht.loslassen(mc);
			if (ticks > 60) {
				return aufgeben(mc);
			}
			HolBot.gehe(mc, p, Vec3.atBottomCenterOf(vor), false);
			return null;
		}
		for (BlockPos b : new BlockPos[] {vor.above(), vor}) {
			if (p.level().getBlockState(b).isAir()) {
				continue;
			}
			if (!grabbar(p.level(), b) || ticks > 20 * 15) {
				Sicht.loslassen(mc);
				tunnelZu = true;
				if (fuss.distManhattan(tunnelAb) >= 5) {
					return aufgeben(mc);
				}
				stufe = Stufe.WARTEN;
				ticks = 0;
				return null;
			}
			tunnelFrei = vor;
			HolBot.besteWerkzeug(p, p.level().getBlockState(b));
			BlockPos zb = b;
			Sicht.durch(mc, p, b, 22F, x -> x.equals(zb) || x.equals(vor.above()));
			return null;
		}
		return null;
	}

	/** Diese Stelle hat er selbst freigegraben (und nicht eine Höhle gefunden). */
	private static BlockPos tunnelFrei;

	/** Kein Monster in der Nähe des Lochs? Im Dunkeln sieht man sie nicht, aber man hört sie. */
	private static boolean obenFrei(LocalPlayer p) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(9, 7, 9), x -> x instanceof Enemy && x.isAlive()
				&& !(x instanceof net.minecraft.world.entity.monster.EnderMan m && !Endermen.boese(m))).isEmpty();
	}

	private static Boolean auf(Minecraft mc, LocalPlayer p) {
		BlockPos deckel = deckelOrt();
		if (p.level().getBlockState(deckel).canBeReplaced()) {
			Sicht.loslassen(mc);
			laeuft = false;
			return true; // offen: jetzt hochbauen
		}
		if (ticks > 20 * 30) {
			mc.options.keyAttack.setDown(false);
			laeuft = false;
			return false;
		}
		Sicht.durch(mc, p, deckel, 20F, b -> b.equals(deckel));
		return null;
	}
}
