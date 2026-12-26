package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.CraftPlan;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Nachts ist es draußen gefährlich, und der Bot verliert dort nur Leben und Zeit. Mit Bett (oder drei gleichen Wollen) gräbt er sich ein
 * kleines Zimmer unter der Erde, macht zu, schläft bis zum Morgen und nimmt das Bett wieder mit.
 */
final class Nachtlager extends Durchspielen.Basis {
	/** So tief unter dem Boden: Monster stören den Schlaf bis 8 Blöcke daneben und 5 darüber oder darunter. */
	private static final int TIEFE = 7;

	private BlockPos platz;
	private BlockPos bett;
	private Direction richtung;
	private int klicks, versuche, seit;
	private long zuletzt;
	private boolean aufgewacht;
	private String ergebnis;

	/** Ist es Nacht, ist er allein in der Welt (sonst müssten alle schlafen), und hat er ein Bett oder Wolle dafür? */
	static boolean lohnt(Minecraft mc, LocalPlayer p) {
		if (p.level().dimension() != Level.OVERWORLD || HolBot.gesperrt(mc, "Schlafen") || mc.getConnection() == null
				|| mc.getConnection().getOnlinePlayers().size() > 1 || HolBot.unterErde(p) || p.isInWater() || Fernwaffe.nutztNacht(p)) {
			return false;
		}
		long zeit = p.level().getOverworldClockTime() % 24000;
		return zeit > 12600 && zeit < 21500 && (Werkbank.hat(p, Nachtlager::istBett) || wolle(p) != null && Griff.zaehlen(p, s -> s.is(ItemTags.LOGS)) * 4
				+ Griff.zaehlen(p, s -> s.is(ItemTags.PLANKS)) >= 3);
	}

	/** Hat er weder ein Bett noch genug Wolle dafür? (Nur wenn Schlafen etwas bringt: allein in der Welt.) */
	static boolean willWolle(LocalPlayer p) {
		var netz = Minecraft.getInstance().getConnection();
		return netz != null && netz.getOnlinePlayers().size() <= 1 && !Werkbank.hat(p, Nachtlager::istBett) && wolle(p) == null;
	}

	/** Sieht er tagsüber Schafe und hat noch kein Bett? Dann holt er sich die Wolle gleich, bevor es dunkel wird. */
	static boolean schafe(LocalPlayer p) {
		return p.level().dimension() == Level.OVERWORLD && p.level().isBrightOutside() && !HolBot.unterErde(p) && willWolle(p)
				&& p.level().getEntities(p, p.getBoundingBox().inflate(40, 16, 40), e -> e.getType() == net.minecraft.world.entity.EntityTypes.SHEEP
						&& HolBot.schlachtbar(e) && Gesehen.wesen(p, e, 60)).size() >= 2;
	}

	/** Hängt Bett und Schlafen an den Plan; true = das ist jetzt dran. */
	static boolean planen(Minecraft mc, LocalPlayer p, List<Object[]> plan) {
		if (!lohnt(mc, p)) {
			return false;
		}
		if (!Werkbank.hat(p, Nachtlager::istBett)) {
			Item b = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(BuiltInRegistries.ITEM.getKey(wolle(p)).getPath().replace("_wool", "_bed")));
			plan.add(new Object[] {"Bett", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(b, 1)), "Bett")});
		} else {
			Durchspielen.schritt(plan, "Schlafen", Nachtlager::new);
		}
		return true;
	}

	private static boolean istBett(ItemStack s) {
		return s.is(ItemTags.BEDS);
	}

	/** Eine Farbe, von der er mindestens drei hat. */
	private static Item wolle(LocalPlayer p) {
		Map<Item, Integer> farben = new HashMap<>();
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (s.is(ItemTags.WOOL) && farben.merge(s.getItem(), s.getCount(), Integer::sum) >= 3) {
				return s.getItem();
			}
		}
		return null;
	}

	@Override
	public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
		// Solange er im Bett liegt (das Schlaf-Fenster ist offen), ruht der Bot: daran merkt er, dass er geschlafen hat
		boolean geruht = klicks > 0 && p.tickCount - zuletzt > 60;
		zuletzt = p.tickCount;
		if (p.isSleeping()) {
			return null;
		}
		if (++ticks > 20 * 240) {
			return "!Schlafen dauert zu lange.";
		}
		long zeit = level.getOverworldClockTime() % 24000;
		boolean nacht = zeit > 12500 && zeit < 23500;
		if (geruht || klicks > 0 && !nacht) {
			aufgewacht = true;
			ergebnis = nacht ? "!Die Nacht ging nicht vorbei." : "Ausgeschlafen.";
		}
		if (aufgewacht) {
			return einpacken(mc, p, level);
		}
		was = "macht sich ein Nachtlager";
		if (platz == null) {
			int oben = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getBlockX(), p.getBlockZ());
			Direction d = trocken(level, p);
			// Schräg nach unten, dann hat er gleich eine Treppe zurück
			platz = new BlockPos(p.getBlockX(), Math.min(oben, p.getBlockY()) - TIEFE, p.getBlockZ()).relative(d, 3 + versuche * 6);
			Reise.zu(platz, 0.4);
			Reise.hoechstens(60);
		}
		if (Reise.unterwegs()) {
			if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
				Reise.stopp();
				return woanders();
			}
			return null;
		}
		if (!p.blockPosition().equals(platz)) {
			if (!p.blockPosition().closerThan(platz, 1.5) || ++seit > 100) {
				return woanders();
			}
			platz = p.blockPosition();
		}
		if (bett == null) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos a = platz.relative(d), b = platz.relative(d, 2);
				if (fest(level, a) && fest(level, b) && fest(level, a.above()) && fest(level, b.above()) && fest(level, a.below())
						&& (richtung == null || d == p.getDirection())) { // am liebsten geradeaus
					richtung = d;
				}
			}
			if (richtung == null) {
				return woanders();
			}
			bett = platz.relative(richtung);
			seit = ticks;
		}
		// 1. Alles zu: hinter ihm, neben ihm und über ihm
		for (int h = 0; h < 2; h++) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos b = platz.relative(d).above(h);
				if (d != richtung && level.getBlockState(b).canBeReplaced() && zu(mc, p, b)) {
					return null;
				}
			}
		}
		if (level.getBlockState(platz.above(2)).canBeReplaced() && zu(mc, p, platz.above(2))) {
			return null;
		}
		// 2. Platz für das Bett
		BlockState s = level.getBlockState(bett);
		if (!s.is(BlockTags.BEDS)) {
			// Auch über dem Kopfende muss frei sein, sonst ist das Bett blockiert
			for (BlockPos b : new BlockPos[] {bett.above(), bett, bett.relative(richtung).above(), bett.relative(richtung)}) {
				if (!level.getBlockState(b).canBeReplaced()) {
					if (Sicht.abbauen(mc, p, b, 22F) == Sicht.IM_WEG && Sicht.imWeg != null) {
						Sicht.abbauen(mc, p, Sicht.imWeg, 22F);
					}
					return ticks - seit > 20 * 60 ? woanders() : null;
				}
			}
			Sicht.loslassen(mc);
			// 3. Bett hinstellen: es zeigt dorthin, wohin er schaut
			Griff.setzen(mc, p, bett, Nachtlager::istBett);
			return ticks - seit > 20 * 60 ? woanders() : null;
		}
		was = "geht schlafen";
		if (klicks > 8) {
			aufgewacht = true;
			ergebnis = "!Schlafen geht gerade nicht (sind Monster in der Nähe?).";
			return null;
		}
		if (Griff.klicken(mc, p, bett, null, null) == Griff.GEKLICKT) {
			klicks++;
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("SCHLAF Klick {} Bett {} Zeit {} Monster {} geduckt {}", klicks, bett, zeit,
						level.getEntities(p, new net.minecraft.world.phys.AABB(bett).inflate(8, 5, 8), e -> e instanceof net.minecraft.world.entity.monster.Enemy).stream()
								.map(e -> e.getType().toShortString() + "@" + e.blockPosition().toShortString()).toList(), p.isShiftKeyDown());
			}
		}
		return null;
	}

	/** Dahin, wo am wenigsten Wasser zu sehen ist: durch einen See zu graben dauert ewig. Bei Gleichstand geradeaus. */
	private static Direction trocken(ClientLevel level, LocalPlayer p) {
		Direction beste = p.getDirection();
		int wenig = Integer.MAX_VALUE;
		for (Direction d : new Direction[] {p.getDirection(), p.getDirection().getClockWise(), p.getDirection().getCounterClockWise(), p.getDirection().getOpposite()}) {
			int n = 0;
			for (int weit = 0; weit <= 9; weit++) {
				for (int seite = -2; seite <= 2; seite++) {
					for (int hoch = -2; hoch <= 1; hoch++) {
						BlockPos b = p.blockPosition().relative(d, weit).relative(d.getClockWise(), seite).above(hoch);
						n += level.getFluidState(b).isEmpty() ? 0 : 1;
					}
				}
			}
			if (n < wenig) {
				wenig = n;
				beste = d;
			}
		}
		return beste;
	}

	/** true = damit ist er noch beschäftigt. */
	private boolean zu(Minecraft mc, LocalPlayer p, BlockPos b) {
		if (ticks - seit > 20 * 25) {
			return false; // geht nicht: dann eben mit Loch
		}
		return Griff.setzen(mc, p, b, Werkbank::bauBlock) != Griff.FEHLT;
	}

	private static boolean fest(ClientLevel level, BlockPos b) {
		return level.getBlockState(b).isSolidRender() && level.getFluidState(b).isEmpty() && !level.getBlockState(b).hasBlockEntity();
	}

	private String woanders() {
		Reise.stopp();
		platz = null;
		bett = null;
		richtung = null;
		seit = 0;
		return ++versuche >= 3 ? "!Hier finde ich keinen guten Platz zum Schlafen." : null;
	}

	/** Bett wieder mitnehmen. */
	private String einpacken(Minecraft mc, LocalPlayer p, ClientLevel level) {
		was = "packt das Bett ein";
		if (level.getBlockState(bett).is(BlockTags.BEDS)) {
			Sicht.abbauen(mc, p, bett, 22F);
			return null;
		}
		Sicht.loslassen(mc);
		if (!Griff.aufheben(mc, p, Nachtlager::istBett, 5)) {
			return null;
		}
		return ergebnis;
	}

	@Override
	public void unterbrochen() {
		super.unterbrochen();
		Reise.stopp();
	}
}
