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
 * <li>Pfeilen ausweichen: fliegt ein Pfeil auf ihn zu, macht er einen Schritt zur Seite. Spannt ein Skelett den
 * Bogen, läuft er im Zickzack.</li>
 * <li>Eingraben: Sind nachts zu viele Monster an der Oberfläche, gräbt er sich 3 Blöcke tief ein, macht über sich zu
 * und wartet bis zum Morgen. Danach macht er auf und baut sich wieder hoch.</li>
 * </ul>
 */
final class Schutz {
	private Schutz() {
	}

	private enum Stufe { RUNTER, DECKEL, WARTEN, AUF }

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
	 * Fliegt ein Pfeil auf ihn zu: seitlich weg (und springen). Spannt ein sichtbares Skelett den Bogen: Zickzack.
	 * Gibt true zurück, wenn er gerade ausweicht (dann hat er die Seitentasten gedrückt).
	 */
	static boolean ausweichen(Minecraft mc, LocalPlayer p) {
		Vec3 mitte = p.position().add(0, p.getBbHeight() * 0.5, 0);
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(24), x -> x instanceof AbstractArrow)) {
			Vec3 v = e.getDeltaMovement();
			if (v.lengthSqr() < 0.25 || e.onGround()) {
				continue; // liegt schon oder ist zu langsam
			}
			if (e instanceof AbstractArrow a && a.getOwner() == p) {
				continue;
			}
			Vec3 zuMir = mitte.subtract(e.position());
			double t = zuMir.dot(v) / v.lengthSqr(); // in wie vielen Ticks er am nächsten ist
			if (t <= 0 || t > 25) {
				continue;
			}
			Vec3 naechster = e.position().add(v.scale(t));
			if (naechster.distanceTo(mitte) > 1.6) {
				continue; // fliegt vorbei
			}
			// Zur Seite, quer zur Flugrichtung, weg von der Stelle, wo er vorbeifliegt
			Vec3 quer = new Vec3(-v.z, 0, v.x).normalize();
			if (mitte.subtract(naechster).dot(quer) < 0) {
				quer = quer.scale(-1);
			}
			seitwaerts(mc, p, quer);
			if (p.onGround() && t < 12) {
				mc.options.keyJump.setDown(true);
			}
			wich = true;
			return true;
		}
		// Ein Skelett (oder anderer Schütze) zielt gerade auf mich: Zickzack
		for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(16), x -> x instanceof Enemy
				&& x instanceof net.minecraft.world.entity.LivingEntity l && l.isUsingItem())) {
			if (!p.hasLineOfSight(e)) {
				continue;
			}
			if (--zickzack <= 0) {
				zickLinks = !zickLinks;
				zickzack = Mensch.ticks(6, 14);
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
		if (naechstes != null && da) {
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

	/** Die Seitentaste drücken, die in Richtung {@code wohin} (waagerecht) führt. */
	private static void seitwaerts(Minecraft mc, LocalPlayer p, Vec3 wohin) {
		double yaw = Math.toRadians(p.getYRot());
		Vec3 links = new Vec3(Math.cos(yaw), 0, Math.sin(yaw)); // A-Taste läuft in diese Richtung
		boolean l = wohin.dot(links) > 0;
		mc.options.keyLeft.setDown(l);
		mc.options.keyRight.setDown(!l);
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
			if (p.hasLineOfSight(e) && !(e instanceof net.minecraft.world.entity.monster.EnderMan m && !m.isCreepy())) {
				monster++;
			}
		}
		return monster >= (nacht ? 4 : 6) && lochMoeglich(p);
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
			case RUNTER -> p.isInWater() ? imWasser() : runter(mc, p);
			case DECKEL -> deckel(mc, p);
			case WARTEN -> warten(mc, p);
			case AUF -> auf(mc, p);
		};
	}

	/** Im Wasser kann man sich nicht eingraben. */
	private static Boolean imWasser() {
		laeuft = false;
		return false;
	}

	private static Boolean runter(Minecraft mc, LocalPlayer p) {
		if (p.getBlockY() <= startY - 3 && p.onGround()) {
			Sicht.loslassen(mc);
			stufe = Stufe.DECKEL;
			ticks = 0;
			pause = Mensch.ticks(4, 10);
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
		BlockPos deckel = BlockPos.containing(loch.getX(), startY - 1, loch.getZ());
		if (!p.level().getBlockState(deckel).canBeReplaced()) {
			stufe = Stufe.WARTEN;
			ticks = 0;
			HolBot.melden(lang ? "Ich habe mich eingegraben und warte." : kurz ? "Ich habe mich eingegraben und erhole mich kurz." : "Draußen sind zu viele Monster. Ich habe mich eingegraben und warte bis zum Morgen.", false);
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
			if (Mensch.schauen(p, punkt, 15F)) {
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
				&& Werkbank.hat(p, HolBot::istEssen)) {
			if (HolBot.nimm(p, HolBot::istEssen)) {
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
			if (ticks > 20 * (p.getHealth() < p.getMaxHealth() - 2 ? 75 : 0) && (ticks > 20 * 60 * 4 || ticks % 10 == 0 && obenFrei(p))) {
				stufe = Stufe.AUF;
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

	/** Kein Monster in der Nähe des Lochs? Im Dunkeln sieht man sie nicht, aber man hört sie. */
	private static boolean obenFrei(LocalPlayer p) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(9, 7, 9), x -> x instanceof Enemy && x.isAlive()
				&& !(x instanceof net.minecraft.world.entity.monster.EnderMan m && !m.isCreepy())).isEmpty();
	}

	private static Boolean auf(Minecraft mc, LocalPlayer p) {
		BlockPos deckel = BlockPos.containing(loch.getX(), startY - 1, loch.getZ());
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
