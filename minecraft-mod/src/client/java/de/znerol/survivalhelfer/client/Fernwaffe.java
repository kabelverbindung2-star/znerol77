package de.znerol.survivalhelfer.client;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.znerol.survivalhelfer.CraftPlan;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Vor dem Nether etwas zum Schießen besorgen: Aus der Lohen-Falle trifft er damit Lohen, an die das Schwert nicht herankommt
 * ({@link Stellung}). Bogen und Pfeile (mit Abstand am besten), notfalls Schneebälle (3 Schaden bei Lohen).
 */
final class Fernwaffe {
	private static final int PFEILE = 32, BAELLE = 80;
	private static int versuche, huehner, kies;

	private Fernwaffe() {
	}

	static void neuerLauf() {
		versuche = 0;
		huehner = 0;
		kies = 0;
	}

	private static int hat(LocalPlayer p, net.minecraft.world.item.Item i) {
		return Griff.zaehlen(p, s -> s.is(i));
	}

	private static int pfeile(LocalPlayer p) {
		return Griff.zaehlen(p, s -> s.is(ItemTags.ARROWS));
	}

	static boolean bereit(LocalPlayer p) {
		return hat(p, Items.BOW) > 0 && pfeile(p) >= PFEILE - 4;
	}

	/** Hängt den nächsten Schritt an; true = es gibt noch etwas zu besorgen, der Rest wartet. */
	static boolean planen(LocalPlayer p, List<Object[]> plan) {
		if (bereit(p) || versuche > 14) {
			return false;
		}
		int n = plan.size();
		boolean bogen = hat(p, Items.BOW) > 0, faden = hat(p, Items.STRING) >= 3, nacht = !p.level().isBrightOutside();
		int federn = hat(p, Items.FEATHER), feuerzeug = hat(p, Items.FLINT_AND_STEEL) == 0 && Durchspielen.merk(net.minecraft.client.Minecraft.getInstance()).portalOben == null ? 1 : 0, // ein Feuerstein bleibt für das Portal
				stein = Math.max(0, hat(p, Items.FLINT) - feuerzeug), fehlen = (PFEILE - pfeile(p) + 3) / 4;
		if (!bogen && faden) {
			dazu(plan, "Bogen", () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.BOW, 1)), "Bogen"));
		} else if (fehlen > 0 && Math.min(federn, stein) >= Math.min(fehlen, 5)) {
			int neu = Math.min(fehlen, Math.min(federn, stein)) * 4;
			dazu(plan, "Pfeile", () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.ARROW, hat(p, Items.ARROW) + neu)), "Pfeile"));
		} else if (nacht && !(bogen && federn >= Math.min(fehlen, 5) && kies < 3)) { // mit Bogen und Federn fehlt nur noch Kies
			dazu(plan, "Faden und Pfeile (Spinnen, Skelette)", () -> HolBot.monsterStarten(5));
		} else if (fehlen > 0 && federn < Math.min(fehlen, 5) && huehner < 3) {
			huehner++;
			dazu(plan, "Federn für Pfeile (Hühner)", () -> HolBot.huehnerStarten(Math.min(4, fehlen - federn)));
		} else if (fehlen > 0 && federn > 0 && kies < 3 && stein < Math.min(fehlen, federn)) {
			kies++;
			dazu(plan, "Feuerstein für Pfeile", () -> HolBot.schrittStarten("Feuerstein für Pfeile", new Durchspielen.Feuerstein(Math.min(fehlen, federn) + feuerzeug)));
		} else if (hat(p, Items.SNOWBALL) < BAELLE - 16 && schnee(p) >= 24) {
			dazu(plan, "Schneebälle für die Lohen", () -> HolBot.schrittStarten("Schneebälle für die Lohen", new Schneebaelle()));
		}
		return plan.size() > n;
	}

	private static void dazu(List<Object[]> plan, String name, Runnable los) {
		if (Tempo.lassen(name)) {
			return; // hat vorhin schon zu lange gedauert
		}
		plan.add(new Object[] {name, (Runnable) () -> {
			versuche++;
			los.run();
		}});
	}

	/** Kurz vor dem Portal, es fehlt noch der Faden, und bald ist Nacht: Das Warten lohnt sich. */
	static boolean warten(LocalPlayer p) {
		long zeit = p.level().getOverworldClockTime() % 24000;
		return !bereit(p) && versuche <= 14 && p.level().isBrightOutside() && zeit > 7000;
	}

	/** Ihm fehlt noch der Faden für den Bogen, und er ist gut gerüstet: Spinnen gibt es nur nachts, dann nicht schlafen. */
	static boolean brauchtNacht(LocalPlayer p) {
		return versuche <= 14 && hat(p, Items.BOW) == 0 && hat(p, Items.STRING) < 3 && hat(p, Items.BLAZE_ROD) + hat(p, Items.ENDER_EYE) < 6
				&& HolBot.stufe(p, "_chestplate") >= 3 && HolBot.stufe(p, "_leggings") >= 3 && HolBot.stufe(p, "_sword") >= 3 && HolBot.stufe(p, "_pickaxe") >= 4;
	}

	/** Bleibt er jetzt dafür wach? Nur gesund und satt, sonst ist Schlafen oder Eingraben klüger. */
	static boolean nutztNacht(LocalPlayer p) {
		return brauchtNacht(p) && p.getHealth() >= 14 && Griff.zaehlen(p, HolBot::istEssen) >= 8;
	}

	/** Wie viele Säulen mit Schnee obenauf sind in der Nähe? */
	private static int schnee(LocalPlayer p) {
		ClientLevel level = (ClientLevel) p.level();
		int n = 0;
		for (int x = -40; x <= 40; x += 2) {
			for (int z = -40; z <= 40; z += 2) {
				BlockPos b = oben(level, p.getBlockX() + x, p.getBlockZ() + z);
				n += b != null && Math.abs(b.getY() - p.getBlockY()) < 16 ? 1 : 0;
			}
		}
		return n;
	}

	private static boolean istSchnee(BlockState s) {
		return s.is(Blocks.SNOW) || s.is(Blocks.SNOW_BLOCK);
	}

	private static BlockPos oben(ClientLevel level, int x, int z) {
		if (!level.hasChunk(x >> 4, z >> 4)) {
			return null;
		}
		int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
		for (int i = 0; i >= -1; i--) {
			BlockPos b = new BlockPos(x, y + i, z);
			if (istSchnee(level.getBlockState(b))) {
				return b;
			}
		}
		return null;
	}

	/** Mit der Schaufel Schnee abbauen und die Schneebälle einsammeln. */
	static final class Schneebaelle extends Durchspielen.Basis {
		private BlockPos dran;
		private int warte;
		private final Set<BlockPos> geht_nicht = new HashSet<>();

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			int hab = hat(p, Items.SNOWBALL);
			if (hab >= BAELLE) {
				return "Ich habe " + hab + " Schneebälle.";
			}
			if (ticks > 20 * 60 * 5) {
				return hab > 0 ? "Ich habe " + hab + " Schneebälle." : "!Mit dem Schnee klappt es nicht.";
			}
			if (!Werkbank.hat(p, s -> s.is(ItemTags.SHOVELS))) {
				return "!Für Schneebälle fehlt mir eine Schaufel.";
			}
			was = "sammelt Schneebälle (" + hab + "/" + BAELLE + ")";
			if (dran == null || !istSchnee(level.getBlockState(dran)) || geht_nicht.contains(dran)) {
				dran = null;
				warte = 0;
				double nah = 1e9;
				for (int r = 0; r <= 40 && dran == null; r += 8) {
					for (int x = -r - 8; x <= r + 8; x++) {
						for (int z = -r - 8; z <= r + 8; z++) {
							if (Math.max(Math.abs(x), Math.abs(z)) < r) {
								continue;
							}
							BlockPos b = oben(level, p.getBlockX() + x, p.getBlockZ() + z);
							double d = b == null ? 1e9 : Vec3.atCenterOf(b).distanceToSqr(p.getEyePosition());
							if (d < nah && !geht_nicht.contains(b)) {
								nah = d;
								dran = b;
							}
						}
					}
				}
				if (dran == null) {
					return hab >= 24 ? "Ich habe " + hab + " Schneebälle." : "!Hier liegt kein Schnee mehr.";
				}
			}
			if (++warte > 20 * 15) {
				geht_nicht.add(dran);
				Reise.stopp();
				return null;
			}
			if (Reise.unterwegs() || p.getEyePosition().distanceTo(Vec3.atCenterOf(dran)) > 4) {
				// Alle paar Blöcke liegen Schneebälle herum: beim Weitergehen sammelt er sie ein
				if (!Reise.unterwegs()) {
					Reise.zu(dran, 1.5);
				}
				if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
					geht_nicht.add(dran);
				}
				return null;
			}
			if (ticks % 200 > 150 && !Griff.aufheben(mc, p, s -> s.is(Items.SNOWBALL), 5)) {
				return null;
			}
			HolBot.tastenLos(mc);
			if (HolBot.nimm(p, s -> s.is(ItemTags.SHOVELS)) && Sicht.abbauen(mc, p, dran, 28F) == Sicht.NICHT_ZU_SEHEN) {
				geht_nicht.add(dran);
			}
			return null;
		}

		@Override
		public void unterbrochen() {
			super.unterbrochen();
			Reise.stopp();
			dran = null;
		}
	}

	/** In der Oberwelt warten, bis es dunkel wird und Spinnen und Skelette kommen. */
	static final class Abend extends Durchspielen.Basis {
		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			was = "wartet auf die Nacht (Faden und Pfeile)";
			HolBot.tastenLos(mc);
			return !level.isBrightOutside() || ++ticks > 20 * 60 * 6 ? "Es wird dunkel." : null;
		}
	}
}
