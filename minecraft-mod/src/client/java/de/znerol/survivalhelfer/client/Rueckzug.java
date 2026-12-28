package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Rückzug in der Höhle: Kommen mehrere Monster auf einmal, bleibt er nicht im offenen Raum stehen, sondern läuft früh den Weg zurück,
 * den er gekommen ist, am liebsten in einen engen Gang. Dort kommen sie einzeln, oder er mauert zu.
 */
final class Rueckzug {
	private Rueckzug() {
	}

	/** Wo er zuletzt gelaufen ist, alle drei Blöcke ein Punkt. */
	private static final List<BlockPos> SPUR = new ArrayList<>();
	private static final List<Boolean> ENG = new ArrayList<>();
	private static Level welt;
	private static BlockPos ziel, herd;
	private static int seit, pauseBis;

	/** Bei jedem Tick des Bots: merkt sich den Weg. */
	static void spur(LocalPlayer p) {
		if (p.level() != welt) {
			welt = p.level();
			vergessen();
		}
		if (ziel != null || !p.onGround() || p.isInWater()) {
			return;
		}
		BlockPos hier = p.blockPosition();
		if (!SPUR.isEmpty()) {
			double weit = SPUR.getLast().distSqr(hier);
			if (weit < 9) {
				return;
			}
			if (weit > 144) {
				vergessen(); // teleportiert oder tief gefallen: der Weg zurück fehlt
			}
		}
		SPUR.add(hier);
		ENG.add(Mauer.eng(p));
		if (SPUR.size() > 40) {
			SPUR.removeFirst();
			ENG.removeFirst();
		}
	}

	private static void vergessen() {
		SPUR.clear();
		ENG.clear();
		ziel = null;
		pauseBis = 0;
	}

	static boolean laeuft() {
		return ziel != null;
	}

	private static List<Entity> gegner(LocalPlayer p, double weite) {
		return p.level().getEntities(p, p.getBoundingBox().inflate(weite, 6, weite), e -> e instanceof Enemy && e.isAlive()
				&& !(e instanceof net.minecraft.world.entity.monster.EnderMan) && (HolBot.kaempfbar(e) || e instanceof Creeper) && p.hasLineOfSight(e));
	}

	/** Sind es zu viele für ihn, um sie im offenen Raum zu bekämpfen? */
	private static boolean zuViele(LocalPlayer p) {
		if (p.level().dimension() != Level.OVERWORLD || p.level().canSeeSky(p.blockPosition()) || p.getArmorValue() >= 12 || p.isInWater() || !p.onGround()
				|| p.getFoodData().getFoodLevel() <= 6 || Mauer.eng(p) || Lage.gefangen(p)) {
			return false;
		}
		List<Entity> da = gegner(p, 12);
		if (da.size() < 3 || da.stream().noneMatch(e -> e.distanceTo(p) < 9)) {
			return false;
		}
		return da.size() >= 4 || p.getHealth() <= 16 || da.stream().anyMatch(HolBot::schiesst);
	}

	/** Der Punkt auf dem eigenen Weg, zu dem er zurückläuft (oder null). */
	private static BlockPos punkt(LocalPlayer p) {
		List<Entity> da = gegner(p, 16);
		BlockPos vorher = p.blockPosition(), weit = null;
		double strecke = 0;
		for (int k = SPUR.size() - 1; k >= 0 && strecke < 36; k--) {
			BlockPos b = SPUR.get(k);
			double stueck = Math.sqrt(b.distSqr(vorher));
			strecke += stueck;
			if (stueck > 7 || b.getY() - vorher.getY() > 1 && b.getY() - vorher.getY() > Math.hypot(b.getX() - vorher.getX(), b.getZ() - vorher.getZ()) + 0.5) {
				return weit; // hier ist er heruntergesprungen: da kommt er im Laufen nicht wieder hinauf
			}
			vorher = b;
			Vec3 mitte = Vec3.atBottomCenterOf(b);
			for (Entity e : da) {
				if (e.position().distanceTo(mitte) < (strecke < 6 ? 1.5 : 3)) {
					return weit; // da steht schon eins im Weg
				}
			}
			if (strecke < 8) {
				continue;
			}
			double nah = da.stream().mapToDouble(e -> e.position().distanceTo(mitte)).min().orElse(99);
			if (nah < 7) {
				continue;
			}
			if (ENG.get(k)) {
				return b; // enger Gang: besser geht es nicht
			}
			if (weit == null && strecke >= 14) {
				weit = b;
			}
		}
		return weit;
	}

	/** true = läuft gerade zurück. */
	static boolean tick(Minecraft mc, LocalPlayer p) {
		if (ziel == null) {
			if (p.tickCount < pauseBis && pauseBis - p.tickCount <= 200 || p.tickCount % 2 != 0 || !zuViele(p)) {
				return false;
			}
			ziel = punkt(p);
			if (ziel == null) {
				pauseBis = p.tickCount + 40;
				return false;
			}
			seit = p.tickCount;
			Vec3 summe = Vec3.ZERO;
			List<Entity> da = gegner(p, 12);
			for (Entity e : da) {
				summe = summe.add(e.position());
			}
			Sicht.loslassen(mc);
			HolBot.tastenLos(mc);
			HolBot.melden("Das sind " + da.size() + " auf einmal. Ich gehe zurück, dahin, wo sie einzeln kommen.", false);
			Reise.zu(ziel, 1.2);
			Reise.nurLaufen();
			herd = BlockPos.containing(summe.scale(1.0 / Math.max(1, da.size())));
		}
		int her = p.tickCount - seit;
		List<Entity> nah = gegner(p, 7);
		if (her < 0 || her > 200 || nah.size() == 1 && nah.getFirst().distanceTo(p) < 3 && !(nah.getFirst() instanceof Creeper) || her > 60 && gegner(p, 14).isEmpty()) {
			return ende(mc, p, 60); // nur noch einer ist ihm nachgekommen: den schafft er
		}
		if (Reise.tick(mc, p) != Reise.Stand.LAEUFT || Reise.nurTeilweg()) { // kommt er nicht ganz hin, führt das Stück oft mitten durch sie hindurch
			return ende(mc, p, 100);
		}
		return true;
	}

	private static BlockPos gruppe;
	private static long gruppeUm;
	private static int gruppeMal;

	/**
	 * Vor dieser Gruppe ist er gerade gewichen. Beim zweiten Mal in kurzer Zeit gilt auch das Erz dahinter als gesperrt: sonst liefe er minutenlang
	 * hin, zurück und wieder hin.
	 */
	static void gruppeMeiden(BlockPos mitte) {
		long jetzt = System.currentTimeMillis();
		if (gruppe != null && jetzt - gruppeUm < 2500 && gruppe.closerThan(mitte, 10)) {
			return; // noch dasselbe Mal
		}
		gruppeMal = gruppe != null && jetzt - gruppeUm < 60_000 && gruppe.closerThan(mitte, 10) ? gruppeMal + 1 : 1;
		gruppe = mitte.immutable();
		gruppeUm = jetzt;
		Reise.meiden(mitte, gruppeMal >= 2 ? 18 : 9, 20 * 60 * 3);
		if (gruppeMal == 2) {
			HolBot.melden("An denen komme ich hier nicht vorbei. Ich suche woanders weiter.", false);
		}
	}

	private static boolean ende(Minecraft mc, LocalPlayer p, int pause) {
		Reise.stopp();
		HolBot.tastenLos(mc);
		gruppeMeiden(herd); // danach nicht gleich wieder mitten hinein
		ziel = null;
		pauseBis = p.tickCount + pause;
		return false;
	}
}
