package de.znerol.survivalhelfer.client;

import java.util.Comparator;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Endermen sicher jagen: ein Dach aus 3×3 Blöcken, zwei Blöcke über dem Boden. Endermen sind fast drei Blöcke hoch und passen nicht darunter.
 * In der Mitte erreichen sie ihn nicht, er sie mit dem Schwert aber schon.
 */
final class EnderDach {
	/** Erst die Säule in der Ecke, dann im Kreis herum (über jeder Zelle hält das Dach am Stück davor), zuletzt die Mitte. */
	private static final int[][] KREIS = {{0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}, {1, 0}, {0, 0}};
	static final int BLOECKE = 11;

	private static BlockPos mitte;
	private static boolean fertig;
	private static int sieht, schritt, dran, leer, leerSeit, bauZeit, klick;
	private static long zuletzt;
	/** So lange nicht wieder von selbst darunter: der wütende Enderman steckt irgendwo fest und kommt nicht. */
	private static long ruheBis;

	private EnderDach() {
	}

	/** Hier (in der Mitte) soll eins hin. */
	static void bauen(LocalPlayer p) {
		mitte = p.blockPosition();
		fertig = false;
		schritt = 0;
		dran = 0;
		leer = 0;
		leerSeit = 0;
		bauZeit = 0;
	}

	/** Fertige Dächer und wann er dort zuletzt fertig war. */
	private static final java.util.Map<BlockPos, Long> DAECHER = new java.util.LinkedHashMap<>();

	/** Das nächste Dach, das noch ganz ist und das er so lange (Ticks) nicht mehr benutzt hat. */
	static BlockPos nahes(LocalPlayer p, double weite, long ruhe) {
		ClientLevel level = (ClientLevel) p.level();
		BlockPos beste = null;
		for (var d : DAECHER.entrySet()) {
			BlockPos b = d.getKey();
			if (!b.closerThan(p.blockPosition(), weite) || Math.abs(b.getY() - p.getY()) > 4 || ruhe > 0 && level.getGameTime() - d.getValue() < ruhe
					|| beste != null && beste.distSqr(p.blockPosition()) <= b.distSqr(p.blockPosition())) {
				continue;
			}
			boolean ganz = frei(level, b) && frei(level, b.above()) && !frei(level, b.below());
			for (int[] k : KREIS) {
				ganz &= !frei(level, b.offset(k[0], 2, k[1]));
			}
			if (ganz) {
				beste = b;
			}
		}
		return beste;
	}

	/** Ein fertiges Dach wieder benutzen. */
	static void nutzen(BlockPos b) {
		mitte = b;
		fertig = true;
		schritt = KREIS.length;
		leer = 0;
		leerSeit = 0;
	}

	static boolean steht() {
		return mitte != null && fertig;
	}

	/**
	 * Ein Platz für das Dach: 3x3 eben und frei, drumherum an genug Stellen Platz für einen Enderman (3 hoch), und nirgends
	 * in der Nähe ein Abgrund. Büsche und Pilze stören nicht.
	 */
	static BlockPos stelle(ClientLevel level, BlockPos um, int weite, java.util.function.Predicate<BlockPos> passt) {
		BlockPos beste = null;
		double best = 1e9;
		for (BlockPos b : BlockPos.betweenClosed(um.offset(-weite, -4, -weite), um.offset(weite, 4, weite))) {
			double k = b.distSqr(um) + 4 * Math.abs(b.getY() - um.getY());
			if (k >= best || frei(level, b.below())) {
				continue;
			}
			boolean gut = true;
			for (int x = -1; x <= 1 && gut; x++) {
				for (int z = -1; z <= 1 && gut; z++) {
					BlockPos n = b.offset(x, 0, z);
					gut = frei(level, n) && frei(level, n.above()) && level.getFluidState(n).isEmpty() && (x == 0 && z == 0 || frei(level, n.above(2)) || x != 0 && z != 0)
							&& level.getBlockState(n.below()).isFaceSturdy(level, n.below(), net.minecraft.core.Direction.UP);
				}
			}
			int platz = 0;
			for (int x = -2; x <= 2 && gut; x++) {
				for (int z = -2; z <= 2; z++) {
					if (Math.abs(x) < 2 && Math.abs(z) < 2) {
						continue;
					}
					BlockPos n = b.offset(x, 0, z);
					if (frei(level, n) && frei(level, n.above()) && frei(level, n.above(2)) && !frei(level, n.below())) {
						platz++;
					}
				}
			}
			if (gut && platz >= 6 && passt.test(b) && HolBot.ohneAbgrund(level, b, 3)) {
				best = k;
				beste = b.immutable();
			}
		}
		return beste;
	}

	private static boolean frei(ClientLevel level, BlockPos b) {
		return level.getBlockState(b).getCollisionShape(level, b).isEmpty();
	}

	private static List<EnderMan> boese(LocalPlayer p, double weite) {
		return p.level().getEntitiesOfClass(EnderMan.class, p.getBoundingBox().inflate(weite, 8, weite), e -> e.isAlive() && e.isCreepy());
	}

	private static void hin(Minecraft mc, LocalPlayer p, Vec3 ziel) {
		float zur = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(p.getX() - ziel.x, ziel.z - p.getZ())) - p.getYRot());
		mc.options.keyUp.setDown(Math.abs(zur) < 67);
		mc.options.keyDown.setDown(Math.abs(zur) > 113);
		mc.options.keyRight.setDown(zur > 23 && zur < 157);
		mc.options.keyLeft.setDown(zur < -23 && zur > -157);
		mc.options.keySprint.setDown(false);
		p.setSprinting(false);
	}

	/** Steuert ihn beim Bauen und unter dem Dach. false = gerade nichts zu tun (kein Dach, oder ein normaler Kampf geht vor). */
	static boolean tick(Minecraft mc, LocalPlayer p, NetherSchritte.Perlen perlen) {
		ClientLevel level = (ClientLevel) p.level();
		if (mitte == null) {
			// Wütender Enderman und ein altes Dach in der Nähe: schnell darunter
			BlockPos alt = p.onGround() && (level.getGameTime() > ruheBis || p.hurtTime > 0) && !boese(p, 12).isEmpty() ? nahes(p, 13, 0) : null;
			if (alt == null) {
				return false;
			}
			nutzen(alt);
		}
		if (level.getGameTime() - zuletzt > 200 && zuletzt > 0 && !p.blockPosition().closerThan(mitte, 12) || p.getY() < mitte.getY() - 3 || !p.blockPosition().closerThan(mitte, 24)) {
			ende("weg");
			zuletzt = 0;
			return false;
		}
		zuletzt = level.getGameTime();
		List<EnderMan> boese = boese(p, 20);
		if (!fertig) {
			if (p.hurtTime > 0 && !boese.isEmpty() && schritt < 7) {
				ende("angegriffen"); // zu spät: normal kämpfen
				return false;
			}
			return dachBauen(mc, p, level);
		}
		Vec3 m = Vec3.atBottomCenterOf(mitte);
		Vec3 d = m.subtract(p.position());
		Entity nah = p.level().getEntities(p, p.getBoundingBox().inflate(5, 3, 5), e -> e instanceof net.minecraft.world.entity.monster.Enemy && e.isAlive()
				&& (!(e instanceof EnderMan x) || x.isCreepy()) && !(e instanceof net.minecraft.world.entity.monster.zombie.ZombifiedPiglin))
				.stream().min(Comparator.comparingDouble(e -> Math.sqrt(e.getBoundingBox().distanceToSqr(p.getEyePosition())))).orElse(null);
		// Perlen holen, solange kein böser Enderman in der Nähe ist
		ItemEntity perle = level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(9, 3, 9), e -> e.getItem().is(Items.ENDER_PEARL) && !e.isInLava())
				.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
		if (perle != null && boese.isEmpty() && p.getHealth() >= 10 && leerSeit < 20 * 12) {
			leerSeit++;
			was = "holt die Enderperle";
			mc.options.keyUse.setDown(false);
			mc.options.keyShift.setDown(false);
			mc.options.keyJump.setDown(p.horizontalCollision && p.onGround());
			HolBot.renne(mc, p, perle.position(), p.horizontalCollision);
			return true;
		}
		if (perle == null) {
			leerSeit = 0;
		}
		boolean satt = !(p.getFoodData().needsFood() && (p.getHealth() < 17 || p.getFoodData().getFoodLevel() < 15));
		if (boese.isEmpty() && perle == null && nah == null && satt && p.getHealth() >= 15 && hinaus(mc, p, level, perlen)) {
			return true;
		}
		if (!boese.isEmpty() && d.horizontalDistance() > 0.6) {
			zurueck(mc, p, level, m, boese);
			return true;
		}
		Reise.stopp();
		HolBot.tastenLos(mc);
		mc.options.keyJump.setDown(false);
		if (d.horizontalDistance() > 0.13) {
			if (d.horizontalDistance() > 2.5) {
				HolBot.renne(mc, p, m, p.horizontalCollision);
				return true;
			}
			hin(mc, p, m);
			mc.options.keyShift.setDown(d.horizontalDistance() < 0.6 && p.onGround());
			mc.options.keyJump.setDown(p.horizontalCollision && p.onGround() && p.getY() < m.y - 0.4);
		} else {
			mc.options.keyShift.setDown(false);
		}
		double weit = nah == null ? 99 : Math.sqrt(nah.getBoundingBox().distanceToSqr(p.getEyePosition()));
		if (nah != null && weit <= p.entityInteractionRange() - 0.05) {
			leer = 0;
			mc.options.keyUse.setDown(false);
			was = "kämpft unter dem Dach gegen " + nah.getName().getString();
			BotKampf.waffe(p, nah);
			var k = nah.getBoundingBox().deflate(0.08);
			Vec3 auge = p.getEyePosition();
			// Nicht in die Augen: tiefer zielen, da ist auch das Dach nicht im Weg
			Vec3 punkt = new Vec3(Mth.clamp(auge.x, k.minX, k.maxX), Math.min(auge.y - 0.15, k.minY + (k.maxY - k.minY) * 0.55), Mth.clamp(auge.z, k.minZ, k.maxZ));
			boolean drauf = Mensch.schauen(p, punkt, 30F);
			if (drauf && p.getAttackStrengthScale(0.5F) >= 0.95F && --klick <= 0) {
				klick = Mensch.ticks(0, 2);
				mc.gameMode.attack(p, nah);
				p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
			}
			return true;
		}
		boolean hunger = p.getFoodData().needsFood() && (p.getHealth() < 17 || p.getFoodData().getFoodLevel() < 15);
		if ((hunger || p.isUsingItem() && HolBot.istEssen(p.getUseItem())) && HolBot.nimm(p, HolBot::istEssen)) {
			was = "isst unter dem Dach";
			Sicht.essen(mc, p);
			return true;
		}
		mc.options.keyUse.setDown(false);
		if (!boese.isEmpty()) {
			// Solange man sie ansieht, bleiben sie stehen: auf den Boden schauen, dann kommen sie
			leer++;
			was = "wartet unter dem Dach auf den Enderman";
			EnderMan e = boese.stream().min(Comparator.comparingDouble(x -> x.distanceToSqr(p))).orElseThrow();
			float yaw = (float) Math.toDegrees(Math.atan2(p.getX() - e.getX(), e.getZ() - p.getZ()));
			Mensch.drehen(p, yaw, 55F, 14F);
			// Sieht er ihn nicht einmal, steckt er irgendwo fest: nicht lange warten
			sieht = p.hasLineOfSight(e) || p.hurtTime > 0 ? 0 : sieht + 1;
			if (leer < 20 * 25 && sieht < 20 * 6) {
				return true;
			}
			ruheBis = level.getGameTime() + 20 * 40;
			sieht = 0;
			perlen.aufgeben(e);
			perlen.lassen(e);
			ende("kommt nicht her");
			return false;
		}
		if (p.getHealth() < 13 && Werkbank.hat(p, HolBot::istEssen)) {
			was = "erholt sich unter dem Dach";
			return true;
		}
		heim = false;
		Entity locken = boese.isEmpty() ? perlen.locken(p) : null;
		if (locken != null) {
			leer = 0;
			was = "schaut dem Enderman in die Augen";
			Mensch.starren(p, locken.getEyePosition(), 16F);
			return true;
		}
		if (Boolean.getBoolean("holbot.debug") && leer % 40 == 0) {
			for (EnderMan e : level.getEntitiesOfClass(EnderMan.class, p.getBoundingBox().inflate(40, 20, 40))) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("DACH da: {} d={} sieht={} boese={}", e.blockPosition(), (int) e.distanceTo(p), p.hasLineOfSight(e), e.isCreepy());
			}
		}
		if (++leer > 20 * (perlen.ruhiger(p, 26) == null ? 5 : 12)) {
			ende("keiner mehr"); // hier kommt keiner mehr: weiter
			return false;
		}
		was = "wartet unter dem Dach auf Endermen";
		if (leer % 40 == 1) {
			schau = Mensch.umschauPunkt(p);
		}
		if (schau != null) {
			Mensch.schauen(p, schau, 6F);
		}
		return true;
	}

	private static EnderMan holen;
	private static int holZeit;
	/** Wo er zuletzt stand, während er einen holt, und wie lange schon. */
	private static Vec3 holOrt;
	private static int holSteht;

	/** Ruhige Endermen anlocken: hinschauen, und wenn er keinen sieht, ein Stück hinausgehen. */
	private static boolean hinaus(Minecraft mc, LocalPlayer p, ClientLevel level, NetherSchritte.Perlen perlen) {
		Entity l = perlen.locken(p);
		if (l != null) {
			leer = 0;
			Reise.stopp();
			heim = false;
			HolBot.tastenLos(mc);
			mc.options.keyJump.setDown(false);
			was = "schaut dem Enderman in die Augen";
			Mensch.starren(p, l.getEyePosition(), 16F);
			return true;
		}
		if (++leer < 20) {
			return false;
		}
		EnderMan z = perlen.ruhiger(p, 22);
		if (z == null) {
			return false;
		}
		// Bei einem bleiben: sonst wechselt er zwischen zweien hin und her und kommt nirgends an
		if (holen != null && holen != z && holen.isAlive() && holen.level() == level && holen.distanceTo(p) < 24 && !holen.isCreepy()
				&& !perlen.aufgegeben(holen)) {
			z = holen;
		}
		if (z != holen) {
			holen = z;
			holZeit = 0;
			Reise.stopp();
		}
		if (holOrt == null || holOrt.distanceTo(p.position()) > 2) {
			holOrt = p.position();
			holSteht = 0;
		}
		if (++holSteht > 20 * 5) { // kommt nicht vom Fleck: da geht es nicht hin
			holSteht = 0;
			perlen.aufgeben(z);
			holen = null;
			Reise.stopp();
			return false;
		}
		if (++holZeit > 20 * 15 || !p.blockPosition().closerThan(mitte, 15)) {
			perlen.aufgeben(z);
			Reise.stopp();
			return false;
		}
		if (!Reise.unterwegs()) {
			Reise.zu(z.blockPosition(), 4);
			Reise.hoechstens(40);
			Reise.nurLaufen();
		}
		heim = false;
		was = "geht einen Enderman holen";
		if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
			perlen.aufgeben(z);
		}
		return true;
	}

	/** Zurück unter das Dach. Solange man einen Enderman ansieht, bleibt er stehen: also rückwärts, wenn der Weg eben ist. */
	private static void zurueck(Minecraft mc, LocalPlayer p, ClientLevel level, Vec3 m, List<EnderMan> boese) {
		was = "lockt den Enderman unter das Dach";
		mc.options.keyUse.setDown(false);
		EnderMan e = boese.stream().min(Comparator.comparingDouble(x -> x.distanceToSqr(p))).orElseThrow();
		if (eben(level, p.position(), m)) {
			Reise.stopp();
			HolBot.tastenLos(mc);
			mc.options.keyShift.setDown(false);
			mc.options.keyJump.setDown(false);
			if (e.distanceTo(p) < 15 && p.hasLineOfSight(e)) {
				Mensch.starren(p, e.getEyePosition(), 25F);
				hin(mc, p, m);
			} else {
				HolBot.renne(mc, p, m, false);
			}
			return;
		}
		if (!Reise.unterwegs() || !heim) {
			Reise.zu(mitte, 0.4);
			Reise.hoechstens(40);
		}
		heim = true;
		Reise.tick(mc, p);
	}

	private static boolean heim;

	/** Geradeaus ebener, freier Boden? */
	private static boolean eben(ClientLevel level, Vec3 von, Vec3 nach) {
		if (Math.abs(von.y - nach.y) > 0.3) {
			return false;
		}
		Vec3 r = nach.subtract(von);
		double l = r.horizontalDistance();
		for (double t = 0; t <= l; t += 0.4) {
			BlockPos b = BlockPos.containing(von.x + r.x * t / l, nach.y + 0.1, von.z + r.z * t / l);
			if (!frei(level, b) || !frei(level, b.above()) || frei(level, b.below()) || !level.getFluidState(b).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	private static Vec3 schau;
	/** Was er gerade tut, für die Anzeige. */
	static String was = "";

	private static void ende(String grund) {
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("DACH ende: {} schritt={} zeit={}", grund, schritt, bauZeit);
		}
		if (fertig && mitte != null) {
			DAECHER.computeIfPresent(mitte, (b, t) -> zuletzt);
		}
		mitte = null;
	}

	private static boolean dachBauen(Minecraft mc, LocalPlayer p, ClientLevel level) {
		was = "baut ein Dach gegen Endermen";
		if (++bauZeit > 20 * (schritt == 0 ? 10 : 40) || !Werkbank.hat(p, Werkbank::bauBlock)) {
			ende("dauert");
			return false;
		}
		mc.options.keyUse.setDown(false);
		// Säule in der Ecke, gebaut von der ersten Zelle des Kreises aus
		BlockPos ecke = mitte.offset(1, 0, 1), block = null;
		for (int h = -1; h <= 2 && block == null; h++) { // -1: hat er sich hier hochgegraben, fehlt der Boden unter der Säule
			if (frei(level, ecke.above(h))) {
				block = ecke.above(h);
			}
		}
		BlockPos zelle;
		if (block != null) {
			zelle = mitte.offset(0, 0, 1);
		} else {
			while (schritt < KREIS.length && !frei(level, mitte.offset(KREIS[schritt][0], 2, KREIS[schritt][1]))) {
				schritt++;
				dran = 0;
			}
			if (schritt >= KREIS.length) {
				fertig = true;
				DAECHER.put(mitte.immutable(), level.getGameTime());
				if (Boolean.getBoolean("holbot.debug")) {
					de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("DACH fertig {} nach {}", mitte, bauZeit);
				}
				leer = 0;
				return true;
			}
			zelle = mitte.offset(KREIS[schritt][0], 0, KREIS[schritt][1]);
			block = zelle.above(2);
		}
		Vec3 da = Vec3.atBottomCenterOf(zelle).subtract(p.position());
		if (da.horizontalDistance() > 0.28 && ++dran < 60) {
			HolBot.tastenLos(mc);
			hin(mc, p, Vec3.atBottomCenterOf(zelle));
			return true;
		}
		Griff.eilig = true;
		int r = Griff.setzen(mc, p, block, Werkbank::bauBlock);
		Griff.eilig = false;
		if (block.getY() == mitte.getY() + 2 && block.getX() == ecke.getX() && block.getZ() == ecke.getZ()) {
			mc.options.keyJump.setDown(true); // oben auf die Säule: das sieht er nur im Sprung
		}
		if (r == Griff.GEHT_NICHT && ++dran > 90) {
			ende("geht nicht " + block);
			return false;
		}
		return true;
	}
}
