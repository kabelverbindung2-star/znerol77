package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.znerol.survivalhelfer.CraftPlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * "!hol essen": holt Essen aus allem, was da ist – reife Felder, Heu, Melonen, Beeren, Tiere, und mit Knochen zieht er selbst Weizen.
 * Backt Brot und brät Fleisch. Hört erst auf, wenn die gewünschte Menge da ist, das Inventar voll ist oder "!hol stop" kommt.
 */
final class Essen {
	static boolean an;
	/** So viel will er haben, 0 = immer weiter. */
	static int ziel;
	/** Nur Brot (und was man dafür braucht), keine Tiere. */
	static boolean nurBrot;

	private Essen() {
	}

	/** Gibt es an so einem gemerkten Ort etwas für ihn? */
	static boolean passt(String w) {
		return !w.equals(Notizen.BAMBUS) && (!w.equals(Notizen.TIERE) || !nurBrot && !Regeln.gilt(Regeln.KEINE_TIERE))
				&& (!nurBrot || w.equals(Notizen.FELD) || w.equals(Notizen.HEU));
	}

	/** Oben an der Oberfläche (oder unter einem Baum, einem Dach): Pflanzen tief in Höhlen zählen nicht. */
	static boolean oberirdisch(ClientLevel level, BlockPos b) {
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ()) <= b.getY() + 7;
	}

	/** Etwas Essbares zum Abernten? */
	static boolean pflanze(BlockState s) {
		if (nurBrot) {
			return s.is(Blocks.HAY_BLOCK) || s.is(Blocks.WHEAT) && s.getBlock() instanceof CropBlock c && c.isMaxAge(s);
		}
		return s.is(Blocks.HAY_BLOCK) || s.is(Blocks.MELON) || s.is(Blocks.SWEET_BERRY_BUSH) && s.getValue(SweetBerryBushBlock.AGE) >= 2
				|| s.getBlock() instanceof CropBlock c && c.isMaxAge(s) && !s.is(Blocks.TORCHFLOWER_CROP);
	}

	private static final Set<BlockPos> LASSEN = new HashSet<>();

	static List<BlockPos> pflanzen(LocalPlayer p) {
		return Griff.sofort(p, 4, 80, Essen::pflanze, (l, b) -> !LASSEN.contains(b) && oberirdisch(l, b));
	}

	static int hat(LocalPlayer p) {
		return Griff.zaehlen(p, s -> nurBrot ? s.is(Items.BREAD) : HolBot.istEssen(s));
	}

	private static int weizen(LocalPlayer p) {
		return Griff.zaehlen(p, s -> s.is(Items.WHEAT)) + 9 * Griff.zaehlen(p, s -> s.is(Items.HAY_BLOCK));
	}

	private static int frei(LocalPlayer p) {
		int n = 0;
		for (int i = 0; i < 36; i++) {
			n += p.getInventory().getItem(i).isEmpty() ? 1 : 0;
		}
		return n;
	}

	/** Tiere, zu denen er keinen Weg findet. */
	private static final java.util.Set<Integer> OHNE_WEG = new java.util.HashSet<>();

	/** Nah genug und zu sehen: ab hier jagt er. */
	private static boolean jagdbereit(LocalPlayer p, Entity e) {
		return p.distanceTo(e) < 20 && p.hasLineOfSight(e);
	}

	/** Das nächste Tier, das er von hier aus bemerkt. */
	private static Entity tier(LocalPlayer p) {
		if (nurBrot || Regeln.gilt(Regeln.KEINE_TIERE)) {
			return null;
		}
		return p.level().getEntities(p, p.getBoundingBox().inflate(64, 24, 64), e -> HolBot.schlachtbar(e) && !OHNE_WEG.contains(e.getId()) && Gesehen.wesen(p, e))
				.stream().min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
	}

	static void los(int menge, boolean brot) {
		an = true;
		nurBrot = brot;
		ziel = menge > 0 ? hat(Minecraft.getInstance().player) + menge : 0;
		LASSEN.clear();
		OHNE_WEG.clear();
	}

	/**
	 * Nebenbei Essen besorgen, auf dem kürzesten Weg: Brot aus dem Weizen, den er hat, Felder und Heu hier, Tiere in Sicht, ein gemerkter Ort
	 * (Dorf, Feld, Tiere). null = er weiß nichts, was sich lohnt.
	 */
	static Object[] nebenbei(Minecraft mc, LocalPlayer p, int weit, boolean jagen) {
		int brot = weizen(p) / 3;
		if (brot >= 1) {
			return new Object[] {"Brot backen", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.BREAD,
					Griff.zaehlen(p, s -> s.is(Items.BREAD)) + Math.min(16, brot))), "Brot")};
		}
		if (!pflanzen(p).isEmpty()) {
			return new Object[] {"Essen ernten", (Runnable) () -> HolBot.schrittStarten("Essen", new Ernten())};
		}
		if (jagen) {
			return new Object[] {"Essen", "jagen 2"}; // das reicht für lange, der Rest ergibt sich unterwegs
		}
		Notizen.Ort o = Notizen.naechster(mc, p, weit, w -> w.equals(Notizen.DORF) || passt(w));
		return o == null ? null : new Object[] {"Essen holen (" + o.was + ")", (Runnable) () -> HolBot.schrittStarten("Essen", new Suchen())};
	}

	static boolean planen(Minecraft mc, LocalPlayer p, List<Object[]> plan) {
		boolean nurNoch = ziel > 0 && hat(p) >= ziel;
		int weizen = weizen(p), brot = weizen / 3;
		if (nurNoch || frei(p) <= 1 && brot == 0) {
			String text = nurNoch ? "GESCHAFFT! Ich habe " + hat(p) + "x Essen dabei." : "GESCHAFFT! Mein Inventar ist voll (" + hat(p) + "x Essen).";
			plan.add(new Object[] {"Essen fertig", (Runnable) () -> HolBot.schrittStarten("Essen", new Ende(text))});
			return true;
		}
		List<BlockPos> da = pflanzen(p);
		boolean hunger = p.getFoodData().getFoodLevel() <= 10 && !Werkbank.hat(p, HolBot::istEssen);
		Object[] backen = {"Brot backen", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.BREAD,
				Griff.zaehlen(p, s -> s.is(Items.BREAD)) + Math.min(64, brot))), "Brot")};
		if (brot >= 1 && (hunger || brot >= 21 || ziel > 0 && hat(p) + brot >= ziel)) {
			plan.add(backen);
		}
		if (!da.isEmpty()) {
			plan.add(new Object[] {"Ernten", (Runnable) () -> HolBot.schrittStarten("Essen", new Ernten())});
		}
		if (brot >= 1) {
			plan.add(backen);
		}
		int roh = Griff.zaehlen(p, s -> s.is(Items.BEEF) || s.is(Items.PORKCHOP) || s.is(Items.CHICKEN) || s.is(Items.MUTTON) || s.is(Items.RABBIT)
				|| s.is(Items.POTATO));
		boolean brennstoff = Werkbank.hat(p, Ofen::brennstoff);
		boolean ofen = brennstoff && (Werkbank.hat(p, s -> s.is(Items.FURNACE))
				|| Griff.zaehlen(p, s -> s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE)) >= 8);
		if (roh >= 12 && ofen) {
			plan.add(new Object[] {"Fleisch braten", (Runnable) () -> HolBot.schmelzenMitOfen(p)});
		}
		Entity tier = tier(p);
		if (tier != null && jagdbereit(p, tier)) {
			plan.add(new Object[] {"Tiere jagen", "jagen 3"});
		}
		// Mit Knochen wächst Weizen sofort: ein Acker, ein Samen, düngen, ernten, wieder von vorne
		int knochen = Griff.zaehlen(p, s -> s.is(Items.BONE)), mehl = Griff.zaehlen(p, s -> s.is(Items.BONE_MEAL));
		if (knochen * 3 + mehl >= 4) {
			if (!Werkbank.hat(p, s -> s.is(ItemTags.HOES))) {
				plan.add(new Object[] {"Hacke", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.WOODEN_HOE, 1)), "Hacke")});
			} else {
				if (knochen > 0 && mehl < 4) {
					plan.add(new Object[] {"Knochenmehl", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.BONE_MEAL,
							Math.min(64, mehl + knochen * 3))), "Knochenmehl")});
				}
				plan.add(new Object[] {"Weizen ziehen", (Runnable) () -> HolBot.schrittStarten("Essen", new Ziehen())});
			}
		}
		if (roh >= 3 && ofen) {
			plan.add(new Object[] {"Fleisch braten", (Runnable) () -> HolBot.schmelzenMitOfen(p)});
		}
		plan.add(new Object[] {"Essen suchen", (Runnable) () -> HolBot.schrittStarten("Essen", new Suchen())});
		return true;
	}

	private record Ende(String text) implements HolBot.Schritt {
		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			return text;
		}

		@Override
		public String was() {
			return "ist fertig";
		}
	}

	/** Läuft dahin, wo es etwas gibt: gemerkte Orte zuerst, sonst in eine neue Gegend. Sieht er unterwegs etwas, ist er da. */
	private static final class Suchen implements HolBot.Schritt {
		private int ticks, versuche, tier = -1, tierSeit;
		private BlockPos tierOrt;
		private Notizen.Ort gemerkt;
		private String was = "sucht Essen";

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (++ticks > 20 * 180) {
				return "";
			}
			if (ticks % 40 == 0 && !pflanzen(p).isEmpty()) {
				Reise.stopp();
				return "";
			}
			Entity t = ticks % 20 == 0 ? tier(p) : null;
			if (t != null) {
				if (jagdbereit(p, t)) {
					Reise.stopp();
					return "";
				}
				was = "hat Tiere gesehen";
				gemerkt = null;
				if (tier != t.getId()) {
					tier = t.getId();
					tierSeit = ticks;
					tierOrt = null;
				}
				if (ticks - tierSeit > 20 * 30) { // kommt nicht hin
					OHNE_WEG.add(tier);
					tier = -1;
					Reise.stopp();
				} else if (tierOrt == null || !Reise.unterwegs() || tierOrt.distManhattan(t.blockPosition()) > 6) {
					tierOrt = t.blockPosition();
					Reise.zu(tierOrt, p.hasLineOfSight(t) ? 12 : 3);
				}
			}
			if (!Reise.unterwegs()) {
				tier = -1;
				gemerkt = Notizen.naechster(mc, p, 500, Essen::passt);
				if (gemerkt != null) {
					was = "geht zu einem gemerkten Ort (" + gemerkt.was + ")";
					Reise.zuOben(gemerkt.x, gemerkt.z, gemerkt.y, 12);
				} else {
					was = "sucht Essen";
					float w = Gemerkt.richtung(level, p, true, null);
					Vec3 z = p.position().add(Vec3.directionFromRotation(0, Float.isNaN(w) ? (float) Mensch.zufall(0, 360) : w).scale(Flug.weite(p, 120)));
					Reise.zuOben(p, (int) z.x, (int) z.z, 10);
				}
			}
			Reise.Stand s = Reise.tick(mc, p);
			if (s != Reise.Stand.LAEUFT) {
				Reise.stopp();
				if (gemerkt != null) {
					Notizen.streichen(mc, gemerkt); // war er da und ist noch nicht fertig, gibt es hier nichts mehr (oder keinen Weg)
					gemerkt = null;
				}
				if (tier >= 0) {
					OHNE_WEG.add(tier); // kein Weg, oder da und trotzdem nicht zu sehen
					tier = -1;
				} else if (s == Reise.Stand.KEIN_WEG && ++versuche >= 4) {
					return "!Gestoppt: Hier komme ich nicht weg.";
				}
			}
			return null;
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
		}

		@Override
		public String was() {
			return was;
		}
	}

	private static boolean lohnt(ItemStack s) {
		return HolBot.istEssen(s) || s.is(Items.WHEAT) || s.is(Items.HAY_BLOCK) || s.is(Items.WHEAT_SEEDS) || s.is(Items.BEETROOT_SEEDS);
	}

	/** Alles Reife in der Nähe abernten, Felder gleich neu bepflanzen, Beeren nur pflücken (der Busch bleibt). */
	private static final class Ernten implements HolBot.Schritt {
		private int ticks, dran, liegt;
		private BlockPos ziel, acker;
		private Item saat;
		private String was = "erntet";

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			int hat = hat(p) + weizen(p) / 3;
			boolean satt = p.getFoodData().getFoodLevel() > 14; // satt und in Eile: ein paar Beeren reichen, mehr findet er unterwegs
			if (++ticks > 20 * 240 || !an && ziel == null && acker == null && liegt == 0 && (hat >= 12 || Ziel.an && satt && (hat >= 6 || ticks > 20 * 30))) {
				Reise.stopp(); // nur nebenbei für unterwegs: das reicht
				return "";
			}
			if (acker != null) {
				was = "pflanzt neu";
				Item s = saat;
				if (!level.getBlockState(acker).is(Blocks.FARMLAND) || !level.getBlockState(acker.above()).isAir() || !Werkbank.hat(p, x -> x.is(s)) || ++dran > 60
						|| Griff.klicken(mc, p, acker, Direction.UP, x -> x.is(s)) == Griff.GEHT_NICHT) {
					acker = null;
					dran = 0;
				}
				return null;
			}
			if (ziel == null || !pflanze(level.getBlockState(ziel))) {
				if (ziel != null) {
					ziel = null;
					Sicht.loslassen(mc);
					Reise.stopp();
					liegt = 12;
				}
				if (liegt > 0) {
					liegt--;
					HolBot.tastenLos(mc);
					return null; // die Sachen fallen erst noch
				}
				List<BlockPos> da = pflanzen(p);
				BlockPos nah = da.isEmpty() ? null : da.get(0);
				// Auf dem Feld erst weiter ernten, solange noch etwas in Reichweite ist: die Sachen sammelt er dabei meist im Vorbeigehen ein
				if ((nah == null || nah.distToCenterSqr(p.position()) > 9) && !Griff.aufheben(mc, p, Essen::lohnt, 7)) {
					was = "sammelt auf";
					return null;
				}
				if (nah == null || frei(p) == 0 || Essen.ziel > 0 && hat(p) >= Essen.ziel) {
					return "";
				}
				ziel = nah;
				dran = 0;
			}
			BlockState s = level.getBlockState(ziel);
			was = s.is(Blocks.HAY_BLOCK) ? "holt Heu" : s.is(Blocks.MELON) ? "holt Melonen" : s.is(Blocks.SWEET_BERRY_BUSH) ? "pflückt Beeren" : "erntet";
			if (++dran > 20 * 25) {
				LASSEN.add(ziel);
				ziel = null;
				Reise.stopp();
				return null;
			}
			boolean nah = p.getEyePosition().distanceTo(Vec3.atCenterOf(ziel)) < 3.7;
			if (!nah || Reise.unterwegs() && !p.onGround() || !Sicht.sichtbar(level, p, ziel)) {
				if (!Reise.unterwegs()) {
					Reise.zu(ziel, nah ? 1.6 : 2.6);
				}
				Reise.Stand st = Reise.tick(mc, p);
				if (st == Reise.Stand.KEIN_WEG || st == Reise.Stand.DA && !Sicht.sichtbar(level, p, ziel) && dran > 60) {
					LASSEN.add(ziel);
					ziel = null;
				}
				return null;
			}
			Reise.stopp();
			HolBot.tastenLos(mc);
			if (s.is(Blocks.SWEET_BERRY_BUSH)) {
				if (Griff.klicken(mc, p, ziel, null, null) == Griff.GEHT_NICHT) {
					LASSEN.add(ziel);
					ziel = null; // sonst bleibt er davor stehen
				}
				return null;
			}
			if (s.getBlock() instanceof CropBlock) {
				acker = ziel.below();
				saat = s.is(Blocks.CARROTS) ? Items.CARROT : s.is(Blocks.POTATOES) ? Items.POTATO : s.is(Blocks.BEETROOTS) ? Items.BEETROOT_SEEDS : Items.WHEAT_SEEDS;
			}
			BlockPos b = ziel;
			int r = Sicht.durch(mc, p, b, 22F, x -> level.getBlockState(x).canBeReplaced() || level.getBlockState(x).is(BlockTags.LEAVES));
			boolean weg = level.getBlockState(b).isAir();
			if (!weg) {
				acker = null; // erst neu säen, wenn die Pflanze wirklich ab ist
				if (r == Sicht.NICHT_ZU_SEHEN || r == Sicht.IM_WEG && dran > 200) {
					LASSEN.add(b);
					ziel = null;
				}
			} else {
				dran = 0;
			}
			return null;
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
			acker = null;
		}

		@Override
		public String was() {
			return was;
		}
	}

	/** Weizen mit Knochenmehl: ein Stück Erde hacken, säen, düngen, ernten – immer auf demselben Block. */
	private static final class Ziehen implements HolBot.Schritt {
		private int ticks, dran;
		private BlockPos acker, gras;
		private String was = "zieht Weizen";
		private final Set<BlockPos> nein = new HashSet<>();

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (++ticks > 20 * 300) {
				return "";
			}
			BlockState oben = acker == null ? null : level.getBlockState(acker.above());
			boolean steht = oben != null && oben.is(Blocks.WHEAT);
			boolean reif = steht && oben.getBlock() instanceof CropBlock c && c.isMaxAge(oben);
			if (!steht && !Griff.aufheben(mc, p, Essen::lohnt, 4)) {
				was = "sammelt auf";
				return null;
			}
			if (!reif && !Werkbank.hat(p, s -> s.is(Items.BONE_MEAL))) {
				return ""; // neues Knochenmehl machen, backen oder etwas anderes
			}
			if (!steht && !Werkbank.hat(p, s -> s.is(Items.WHEAT_SEEDS))) {
				was = "sucht Samen im Gras";
				return samen(mc, p, level);
			}
			if (acker == null || !level.getBlockState(acker).is(Blocks.FARMLAND) && !hackbar(level, acker)) {
				acker = null;
				double weit = 1e9;
				for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-8, -3, -8), p.blockPosition().offset(8, 2, 8))) {
					double d = b.distToCenterSqr(p.position());
					if (d < weit && d > 1.5 && !nein.contains(b) && hackbar(level, b) && level.canSeeSky(b.above())) {
						weit = d;
						acker = b.immutable();
					}
				}
				if (acker == null) {
					return "!Gestoppt: Hier ist keine Erde für einen Acker.";
				}
				dran = 0;
			}
			if (++dran > 20 * 60) {
				nein.add(acker);
				acker = null;
				Reise.stopp();
				return null;
			}
			double d = p.getEyePosition().distanceTo(Vec3.atCenterOf(acker.above()));
			boolean drauf = p.getBoundingBox().inflate(0.05, 0.2, 0.05).intersects(new net.minecraft.world.phys.AABB(acker.above()));
			if (d > 3.4 || drauf || Reise.unterwegs()) {
				if (!Reise.unterwegs()) {
					Reise.zu(drauf ? acker.above().relative(Direction.from2DDataValue(dran / 40 & 3), 2) : acker.above(), drauf ? 0.8 : 2);
				}
				if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG && !drauf) {
					nein.add(acker);
					acker = null;
				}
				return null;
			}
			HolBot.tastenLos(mc);
			int r;
			if (reif) {
				was = "erntet";
				Sicht.durch(mc, p, acker.above(), 22F, x -> level.getBlockState(x).canBeReplaced());
				dran = Math.min(dran, 20 * 40);
				return null;
			}
			Sicht.loslassen(mc);
			if (steht) {
				was = "düngt";
				r = Griff.klicken(mc, p, acker.above(), null, s -> s.is(Items.BONE_MEAL));
				dran = r == Griff.GEKLICKT ? 0 : dran;
			} else if (!oben(level, acker).isAir()) {
				Sicht.durch(mc, p, acker.above(), 22F, x -> level.getBlockState(x).canBeReplaced());
				return null;
			} else if (level.getBlockState(acker).is(Blocks.FARMLAND)) {
				was = "sät";
				r = Griff.klicken(mc, p, acker, Direction.UP, s -> s.is(Items.WHEAT_SEEDS));
			} else {
				was = "hackt die Erde";
				r = Griff.klicken(mc, p, acker, Direction.UP, s -> s.is(ItemTags.HOES));
			}
			if (r == Griff.GEHT_NICHT) {
				nein.add(acker);
				acker = null;
			}
			return null;
		}

		private static BlockState oben(ClientLevel level, BlockPos b) {
			return level.getBlockState(b.above());
		}

		private static boolean hackbar(ClientLevel level, BlockPos b) {
			BlockState s = level.getBlockState(b), o = level.getBlockState(b.above());
			return (s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.FARMLAND)) && !Gemerkt.schutz(b) && o.getFluidState().isEmpty()
					&& (o.isAir() || o.canBeReplaced()) && !level.getBlockState(b.above(2)).blocksMotion();
		}

		private String samen(Minecraft mc, LocalPlayer p, ClientLevel level) {
			if (gras == null || !gras(level.getBlockState(gras))) {
				gras = null;
				List<BlockPos> da = Griff.sofort(p, 2, 40, Ziehen::gras, (l, b) -> !nein.contains(b) && Essen.oberirdisch(l, b));
				if (da.isEmpty()) {
					return "!Gestoppt: Hier ist kein Gras für Samen.";
				}
				gras = da.get(0);
				dran = 0;
			}
			if (++dran > 20 * 15) {
				nein.add(gras);
				gras = null;
				return null;
			}
			if (p.getEyePosition().distanceTo(Vec3.atCenterOf(gras)) > 3.6) {
				if (!Reise.unterwegs()) {
					Reise.zu(gras, 2.4);
				}
				if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
					nein.add(gras);
					gras = null;
				}
				return null;
			}
			Reise.stopp();
			HolBot.tastenLos(mc);
			if (Sicht.durch(mc, p, gras, 24F, x -> level.getBlockState(x).canBeReplaced()) == Sicht.NICHT_ZU_SEHEN) {
				nein.add(gras);
				gras = null;
			}
			return null;
		}

		private static boolean gras(BlockState s) {
			return s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN);
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
		}

		@Override
		public String was() {
			return was;
		}
	}
}
