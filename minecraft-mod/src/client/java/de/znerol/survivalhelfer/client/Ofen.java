package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.CraftPlan;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractFurnaceScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Schmelzen wie ein Mensch (seit 1.23.0): Ofen in der Nähe suchen oder hinstellen, öffnen, Rohes Eisen (danach rohes
 * Fleisch) und Brennstoff hineinlegen, warten und die Barren herausnehmen. Übrigen Brennstoff nimmt er wieder mit.
 * Bei vielen Sachen stellt er mehrere Öfen hin und verteilt alles: dann steht er nicht minutenlang herum.
 */
final class Ofen {
	private Ofen() {
	}

	private enum Stufe { SUCHEN, STELLEN, OEFFNEN, LEGEN, WARTEN, MITNEHMEN }

	private static boolean laeuft;
	private static Stufe stufe;
	private static BlockPos ofen;
	private static BlockPos unten;
	private static Vec3 punkt;
	private static int ticks;
	private static int pause;
	private static int geschmolzen;
	private static String fehler = "";

	/** Die Öfen, in denen gerade etwas von ihm liegt oder liegen soll: Stelle → fertig um (Spieler-Ticks), 0 = leer. */
	private static final Map<BlockPos, Integer> OEFEN = new LinkedHashMap<>();
	private static final int MEHR = 6;
	/** Alle Öfen, die er hier hingestellt oder benutzt hat: dahin geht er zurück, statt einen neuen zu bauen. */
	private static final java.util.Set<BlockPos> KENNT = new java.util.LinkedHashSet<>();
	/** Nur die, die er selbst hingestellt hat: die nimmt er am Ende wieder mit. */
	private static final java.util.Set<BlockPos> SEINE = new java.util.LinkedHashSet<>();
	private static Object welt;
	/** So oft ging das Fenster zu, ohne dass er fertig war. */
	private static int wiederAuf;

	/** Andere Welt oder andere Dimension: die alten Stellen gelten nicht mehr. */
	private static void weltPruefen(LocalPlayer p) {
		if (welt != p.level()) {
			welt = p.level();
			vergessen();
		}
	}

	/** Ist der Ofen noch da? Zu weit weg, um es zu sehen: dann glaubt er es. */
	private static boolean nochDa(LocalPlayer p, BlockPos b) {
		return !p.level().hasChunkAt(b) || p.level().getBlockState(b).is(Blocks.FURNACE);
	}

	/** Liegt noch etwas von ihm in einem Ofen, zu dem er zurückgehen kann? */
	static boolean etwasDrin(LocalPlayer p) {
		weltPruefen(p);
		return OEFEN.entrySet().stream().anyMatch(e -> e.getValue() != 0 && e.getKey().closerThan(p.blockPosition(), 120) && nochDa(p, e.getKey()));
	}

	/** So lange (Ticks) muss es noch dauern, damit sich Weggehen lohnt. */
	private static final int NEBENHER = 20 * 25;
	/** So viele Sachen liegen noch in den Öfen, während er woanders gräbt (sonst 0): die muss er nicht noch einmal suchen. */
	static int imFeuer;
	private static int holUm;
	/** Er ist gerade vom Ofen weg, um nebenher weiterzugraben. */
	static boolean nebenher;

	/** Muss er jetzt los, damit er ungefähr ankommt, wenn alles fertig ist? (Ein Block Weg dauert etwa sechs Ticks.) */
	static boolean zurueck(LocalPlayer p) {
		double weit = 0;
		for (Map.Entry<BlockPos, Integer> e : OEFEN.entrySet()) {
			if (e.getValue() != 0) {
				weit = Math.max(weit, Math.sqrt(e.getKey().distSqr(p.blockPosition())));
			}
		}
		return holUm - p.tickCount <= weit * 6 || holUm - p.tickCount > 20 * 60 * 12; // das Zweite: neu geboren, die Zeit gilt nicht mehr
	}

	/** Kennt er in der Nähe schon einen Ofen? */
	static int bekannte(LocalPlayer p) {
		weltPruefen(p);
		KENNT.removeIf(b -> !nochDa(p, b));
		return (int) KENNT.stream().filter(b -> b.closerThan(p.blockPosition(), 32)).count();
	}

	/** Den Ofen, an den er nicht mehr herankommt, vergessen. */
	static void vergessen() {
		OEFEN.clear();
		imFeuer = 0;
		nebenher = false;
		KENNT.clear();
		SEINE.clear();
	}

	/** So viele Öfen lohnen sich für so viele Sachen (jede braucht 10 Sekunden). */
	static int wieViele(int sachen) {
		// Ein Ofen mehr kostet etwa fünf Sekunden (Stein, bauen, hinstellen, wieder einpacken), jede Sache darin zehn Sekunden Warten
		return Math.clamp(Math.round(Math.sqrt(1.6 * sachen)), 1, MEHR);
	}

	/** Mit einem einzigen Stück Kohle brennt nur ein Ofen: mehr hinzustellen kostet dann nur Zeit. */
	static int wieViele(LocalPlayer p) {
		int stuecke = Griff.zaehlen(p, Ofen::brennstoff) + 3 * Griff.zaehlen(p, s -> s.is(ItemTags.LOGS)) + holzkohle;
		return Math.min(wieViele(sachen(p)), Math.max(1, stuecke));
	}

	static int sachen(LocalPlayer p) {
		int eisen = Griff.zaehlen(p, s -> s.is(Items.RAW_IRON));
		return Griff.zaehlen(p, Ofen::jetztSchmelzen) - (eisenRest > 0 ? eisen : 0) + Math.min(eisen, eisenRest) + holzkohle;
	}

	/** So viel Rohes Eisen legt er noch ein. Für den ersten Schild reicht eins: der Rest kommt später mit dem anderen zusammen dran. */
	static int eisenRest = Integer.MAX_VALUE;

	private static boolean jetztSchmelzen(ItemStack s) {
		return schmelzbar(s) && (eisenRest > 0 || !s.is(Items.RAW_IRON)) && !(nurSchild && s.has(net.minecraft.core.component.DataComponents.FOOD));
	}

	/** Nur schnell ein Eisen für den ersten Schild, und satt ist er auch: das Fleisch brät er später mit dem übrigen Eisen zusammen. */
	private static boolean nurSchild;

	static void nurFuerSchild(LocalPlayer p, int rest, boolean schild) {
		eisenRest = rest;
		nurSchild = schild && p.getFoodData().getFoodLevel() >= 12;
	}

	/** So viele Stämme soll er noch zu Holzkohle brennen (für Fackeln, ohne Kohle zu suchen). */
	static int holzkohle;

	/** Was er schmilzt: erst Eisen, dann Fleisch und Fisch. */
	static boolean schmelzbar(ItemStack s) {
		return s.is(Items.RAW_IRON) || s.is(Items.RAW_GOLD) || s.is(Items.ANCIENT_DEBRIS) || s.is(Items.BEEF) || s.is(Items.PORKCHOP) || s.is(Items.CHICKEN) || s.is(Items.MUTTON)
				|| s.is(Items.RABBIT) || s.is(Items.COD) || s.is(Items.SALMON) || s.is(Items.SAND) && Haus.an && Haus.willGlas;
	}

	static boolean brennstoff(ItemStack s) {
		return s.is(Items.COAL) || s.is(Items.CHARCOAL) || s.is(Items.COAL_BLOCK) || s.is(ItemTags.PLANKS) || s.is(ItemTags.LOGS)
				|| rest(s) && Werkbank.hat(net.minecraft.client.Minecraft.getInstance().player, x -> x.is(Items.RAW_IRON));
	}

	/** Was zur Not auch brennt: altes Holzwerkzeug, wenn er längst besseres hat, und Stöcke, wenn er kein Werkzeug mehr bauen muss. */
	private static boolean rest(ItemStack s) {
		LocalPlayer p = net.minecraft.client.Minecraft.getInstance().player;
		if (p == null || Haus.an || Stash.an || Durchspielen.an) {
			return false;
		}
		if (s.is(Items.WOODEN_PICKAXE) || s.is(Items.WOODEN_AXE) || s.is(Items.WOODEN_SHOVEL) || s.is(Items.WOODEN_HOE)) {
			return HolBot.stufe(p, "_pickaxe") >= 2;
		}
		if (s.is(Items.WOODEN_SWORD)) {
			return HolBot.stufe(p, "_sword") >= 2;
		}
		if (s.is(ItemTags.SAPLINGS) || s.is(ItemTags.WOODEN_FENCES) || s.is(ItemTags.WOODEN_STAIRS) || s.is(ItemTags.WOODEN_SLABS)
				|| s.is(ItemTags.WOODEN_PRESSURE_PLATES) || s.is(ItemTags.WOODEN_BUTTONS)) {
			return Ziel.an && p.level().fuelValues().isFuel(s); // Netherholz brennt nicht. Unterwegs aufgelesen: für die Rüstung braucht er das nicht, es brennt aber
		}
		return s.is(Items.STICK) && Ziel.an && HolBot.stufe(p, "_pickaxe") >= 2 && !Ziel.brauche(Items.IRON_SWORD) && !Ziel.brauche(Items.IRON_AXE)
				&& !(Ziel.brauche(Items.IRON_PICKAXE) && HolBot.stufe(p, "_pickaxe") < 3);
	}

	/** Für so viele Sachen reicht ein Stück von diesem Rest. */
	private static double restWert(ItemStack s) {
		return s.is(Items.STICK) || s.is(ItemTags.SAPLINGS) || s.is(ItemTags.WOODEN_BUTTONS) ? 0.5 : s.is(ItemTags.WOODEN_SLABS) ? 0.75
				: s.is(ItemTags.WOODEN_FENCES) || s.is(ItemTags.WOODEN_STAIRS) || s.is(ItemTags.WOODEN_PRESSURE_PLATES) ? 1.5 : 1;
	}

	/** Für so viele Sachen reicht das Feuer. Stämme zählen als Bretter: die macht er vorher daraus, das brennt viermal so lange. */
	static double feuer(LocalPlayer p) {
		return 8 * Griff.zaehlen(p, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL)) + 80 * Griff.zaehlen(p, s -> s.is(Items.COAL_BLOCK))
				+ 1.5 * Griff.zaehlen(p, s -> s.is(ItemTags.PLANKS)) + 6 * Griff.zaehlen(p, s -> s.is(ItemTags.LOGS))
				+ 0.5 * Griff.zaehlen(p, s -> rest(s) && restWert(s) == 0.5) + 0.75 * Griff.zaehlen(p, s -> rest(s) && restWert(s) == 0.75)
				+ Griff.zaehlen(p, s -> rest(s) && restWert(s) == 1) + 1.5 * Griff.zaehlen(p, s -> rest(s) && restWert(s) == 1.5);
	}

	/** Aus welchen Stämmen er vorher noch Bretter machen soll (oder null, wenn es ohne reicht). */
	static CraftPlan.Wunsch bretter(LocalPlayer p) {
		double fehlt = Griff.zaehlen(p, Ofen::schmelzbar) - (feuer(p) - 6 * Griff.zaehlen(p, s -> s.is(ItemTags.LOGS)));
		if (fehlt <= 0 || holzkohle > 0) {
			return null;
		}
		ItemStack art = ItemStack.EMPTY;
		int viel = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (s.is(ItemTags.LOGS)) {
				int n = Griff.zaehlen(p, x -> x.is(s.getItem()));
				if (n > viel) {
					viel = n;
					art = s;
				}
			}
		}
		net.minecraft.world.item.Item b = viel == 0 ? null : Haus.bretter(art.getItem());
		return b == null ? null : new CraftPlan.Wunsch(b, Griff.zaehlen(p, x -> x.is(b)) + 4 * Math.min(viel, (int) Math.ceil(fehlt / 6)));
	}

	/** Kein Feuer mehr: das Rohe hat er wieder herausgenommen. */
	private static boolean ohneFeuer;

	static boolean laeuft() {
		return laeuft;
	}

	static String fehler() {
		return fehler;
	}

	static int geschmolzen() {
		return geschmolzen;
	}

	static void starten() {
		laeuft = true;
		ohneFeuer = false;
		nebenher = false;
		imFeuer = 0;
		wiederAuf = 0;
		stufe = Stufe.SUCHEN;
		Werkbank.SCHLECHT.clear();
		ofen = null;
		unten = null;
		punkt = null;
		ticks = 0;
		pause = 0;
		OEFEN.values().removeIf(v -> v == 0); // was nach einer Störung noch in einem Ofen liegt, holt er sich
		geschmolzen = 0;
		fehler = "";
	}

	static void abbrechen(Minecraft mc) {
		if (laeuft && mc.player != null && mc.gui.screen() instanceof AbstractFurnaceScreen<?>) {
			mc.player.closeContainer();
		}
		if (laeuft && laufend) {
			Reise.stopp();
		}
		laufend = false;
		laeuft = false;
	}

	private static Boolean ende(Minecraft mc, boolean ok, String text) {
		holzkohle = 0;
		eisenRest = Integer.MAX_VALUE;
		nurSchild = false;
		if (mc.player != null && mc.gui.screen() instanceof AbstractFurnaceScreen<?>) {
			mc.player.closeContainer();
		}
		laeuft = false;
		fehler = text;
		return ok;
	}

	/** null = läuft noch, true = fertig, false = ging nicht ({@link #fehler()}). */
	static Boolean tick(Minecraft mc, LocalPlayer p) {
		if (!HolBot.platzFuerFenster(mc)) {
			return null; // du schreibst gerade im Chat
		}
		ticks++;
		if (pause > 0) {
			pause--;
			return null;
		}
		return switch (stufe) {
			case SUCHEN -> suchen(mc, p);
			case STELLEN -> stellen(mc, p);
			case OEFFNEN -> oeffnen(mc, p);
			case LEGEN, WARTEN -> arbeiten(mc, p);
			case MITNEHMEN -> mitnehmen(mc, p);
		};
	}

	private static Boolean suchen(Minecraft mc, LocalPlayer p) {
		weltPruefen(p);
		OEFEN.entrySet().removeIf(e -> !e.getKey().closerThan(p.blockPosition(), e.getValue() == 0 ? 32 : 120) || !nochDa(p, e.getKey()));
		if (OEFEN.isEmpty() && !Werkbank.hat(p, Ofen::jetztSchmelzen) && !(holzkohle > 0 && Werkbank.hat(p, s -> s.is(ItemTags.LOGS)))) {
			return ende(mc, true, "Nichts zu schmelzen.");
		}
		if (OEFEN.isEmpty() && !Werkbank.hat(p, Ofen::brennstoff)) {
			return ende(mc, false, "Ich habe keinen Brennstoff (Kohle, Holz oder Bretter).");
		}
		BlockPos fuss = p.blockPosition();
		int soll = wieViele(p);
		for (BlockPos b : BlockPos.betweenClosed(fuss.offset(-6, -3, -6), fuss.offset(6, 3, 6))) {
			if (p.level().getBlockState(b).is(Blocks.FURNACE) && Sicht.sichtbar(p.level(), p, b)) {
				if (OEFEN.size() < soll) {
					OEFEN.putIfAbsent(b.immutable(), 0);
				}
			}
		}
		if (OEFEN.isEmpty() && !Werkbank.hat(p, s -> s.is(Items.FURNACE)) && bekannte(p) > 0) {
			KENNT.stream().filter(b -> b.closerThan(fuss, 32)).forEach(b -> OEFEN.putIfAbsent(b, 0)); // vorhin hier hingestellt
		}
		if (OEFEN.size() >= soll || !OEFEN.isEmpty() && !Werkbank.hat(p, s -> s.is(Items.FURNACE))) {
			return naechster(mc, p);
		}
		if (!Werkbank.hat(p, s -> s.is(Items.FURNACE))) {
			return ende(mc, false, "Ich habe keinen Ofen.");
		}
		stufe = Stufe.STELLEN;
		ticks = 0;
		return null;
	}

	/** Wo er stand, als er sich den Platz für den Ofen ausgesucht hat. */
	private static Vec3 gewaehltVon = Vec3.ZERO;

	private static Boolean stellen(Minecraft mc, LocalPlayer p) {
		if (unten == null) {
			unten = Werkbank.unterwegs() && (!p.onGround() || p.isInWater()) ? null : Werkbank.platzFuerTisch(p); // mitten im Sprung nicht
			if (unten == null) {
				if (OEFEN.size() < 4 && Werkbank.nischeGraben(mc, p)) { // für den fünften läuft er nicht extra woanders hin
					return null;
				}
				if (!OEFEN.isEmpty()) {
					return naechster(mc, p); // dann eben mit denen, die schon stehen
				}
				return ende(mc, false, "Hier ist kein Platz für den Ofen.");
			}
			ticks = 0;
			Werkbank.anhalten(mc); // unterwegs doch einen Platz gesehen: erst stehen bleiben, sonst läuft er beim Zielen blind weiter
			punkt = Werkbank.stellPunkt(p, unten);
			gewaehltVon = p.position();
		}
		if (gewaehltVon.distanceToSqr(p.position()) > 0.6 && !p.level().getBlockState(unten.above()).is(Blocks.FURNACE)) {
			unten = null; // er steht jetzt woanders (heruntergesprungen, verschoben): von hier neu aussuchen
			return null;
		}
		BlockPos ort = unten.above();
		if (p.level().getBlockState(ort).is(Blocks.FURNACE)) {
			Werkbank.SCHLECHT.clear();
			OEFEN.put(ort, 0);
			KENNT.add(ort);
			if (Haus.an ? !Haus.moebelPlatz(p, ort) : !Stash.an) {
				SEINE.add(ort);
			}
			unten = null;
			punkt = null;
			pause = Mensch.ticks(3, 8);
			ticks = 0;
			if (OEFEN.size() < wieViele(p) && Werkbank.hat(p, s -> s.is(Items.FURNACE))) {
				return null; // gleich den nächsten daneben
			}
			return naechster(mc, p);
		}
		if (ticks > 50) {
			// Diese Stelle geht nicht (z. B. steht ein Tier darin): andere Stellen daneben versuchen
			Werkbank.SCHLECHT.add(unten);
			unten = null;
			if (Werkbank.SCHLECHT.size() < 4 && (OEFEN.isEmpty() || Werkbank.platzFuerTisch(p) != null)) { // beim ersten notfalls eine Nische graben
				return null;
			}
			Werkbank.SCHLECHT.clear();
			if (!OEFEN.isEmpty()) {
				return naechster(mc, p);
			}
			return ende(mc, false, "Der Ofen ließ sich nicht hinstellen.");
		}
		if (!HolBot.nimm(p, s -> s.is(Items.FURNACE))) {
			return null;
		}
		if (Werkbank.falschesFenster(mc, p)) {
			return null;
		}
		if (ticks == 24) {
			punkt = Vec3.atBottomCenterOf(unten).add(0, 0.99, 0); // er wurde verschoben oder der Rand ist verdeckt: auf die Mitte
		}
		boolean drauf = Mensch.schauen(p, punkt, 18F);
		BlockHitResult h = Sicht.fadenkreuz(p);
		if (ticks % 20 == 19 && Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("OFEN stellt {} punkt {} von {} drauf={} kreuz={} {} stehen={} schlecht={}", ort, punkt, p.position(), drauf,
					h == null ? null : h.getBlockPos(), h == null ? null : h.getDirection(), OEFEN.size(), Werkbank.SCHLECHT);
		}
		if (drauf && h != null && (Werkbank.ersetzt(p, h, ort) || h.getBlockPos().relative(h.getDirection()).equals(ort) && !Sicht.geht(p.level(), h.getBlockPos()))) {
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
			pause = Mensch.ticks(3, 6);
		}
		return null;
	}

	/** Zum nächsten Ofen: erst alle leeren füllen, dann zu dem, der zuerst fertig ist. Bleibt er am selben, bleibt das Fenster offen. */
	private static Boolean naechster(Minecraft mc, LocalPlayer p) {
		BlockPos ziel = null;
		if (Werkbank.hat(p, Ofen::jetztSchmelzen) || holzkohle > 0 && Werkbank.hat(p, s -> s.is(ItemTags.LOGS))) {
			for (Map.Entry<BlockPos, Integer> e : OEFEN.entrySet()) {
				if (e.getValue() == 0 && (ziel == null || e.getKey().equals(ofen))) {
					ziel = e.getKey();
				}
			}
		}
		if (ziel == null) {
			for (Map.Entry<BlockPos, Integer> e : OEFEN.entrySet()) {
				if (e.getValue() != 0 && (ziel == null || e.getValue() < OEFEN.get(ziel))) {
					ziel = e.getKey();
				}
			}
		}
		if (Boolean.getBoolean("holbot.debug")) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("OFEN naechster {} von {} jetzt={} roh={} von {}", ziel, OEFEN, p.tickCount, sachen(p), StackWalker.getInstance().walk(w -> w.skip(1).findFirst().map(x -> x.getMethodName() + ":" + x.getLineNumber()).orElse("")));
		}
		if (ziel == null) {
			OEFEN.clear();
			// Alles herausgeholt: Ofen abbauen und mitnehmen, dann ist er aus dem Gedächtnis
			if (!SEINE.isEmpty() && HolBot.stufe(p, "_pickaxe") >= 1) {
				if (mc.gui.screen() instanceof AbstractFurnaceScreen<?>) {
					p.closeContainer();
				}
				stufe = Stufe.MITNEHMEN;
				holt = schonGeholt = null;
				imWegTicks = 0;
				ofen = null;
				ticks = 0;
				pause = Mensch.ticks(3, 8);
				return null;
			}
			return ende(mc, true, "");
		}
		if (!ziel.equals(ofen) || !(mc.gui.screen() instanceof AbstractFurnaceScreen<?>)) {
			if (mc.gui.screen() instanceof AbstractFurnaceScreen<?>) {
				p.closeContainer();
			}
			ofen = ziel;
			punkt = null;
			stufe = Stufe.OEFFNEN;
			ticks = 0;
			pause = Mensch.ticks(3, 8);
		}
		return null;
	}

	/** Zu diesem Ofen läuft er gerade ein Stück, um ihn abzubauen. */
	private static BlockPos holt, schonGeholt;
	private static int imWegTicks;

	private static Boolean mitnehmen(Minecraft mc, LocalPlayer p) {
		if (holt != null) { // von da sah er ihn nicht: ein Stück näher heran
			if (SEINE.contains(holt) && p.level().getBlockState(holt).is(Blocks.FURNACE) && ticks < 20 * 30 && Reise.tick(mc, p) == Reise.Stand.LAEUFT) {
				return null;
			}
			Reise.stopp();
			HolBot.tastenLos(mc);
			holt = null;
		}
		SEINE.removeIf(b -> !b.closerThan(p.blockPosition(), 8) || !p.level().getBlockState(b).is(Blocks.FURNACE));
		KENNT.removeIf(b -> !nochDa(p, b));
		BlockPos b = SEINE.stream().min(java.util.Comparator.comparingDouble(x -> x.distSqr(p.blockPosition()))).orElse(null);
		if (b == null || ticks > 20 * 30) {
			Sicht.loslassen(mc);
			SEINE.clear();
			if (ticks > 20 * 40 || Griff.aufheben(mc, p, s -> s.is(Items.FURNACE), 5)) {
				HolBot.tastenLos(mc);
				return ende(mc, true, "");
			}
			return null;
		}
		if (p.getEyePosition().distanceTo(Vec3.atCenterOf(b)) > p.blockInteractionRange() - 0.2) {
			HolBot.gehe(mc, p, Vec3.atBottomCenterOf(b), p.horizontalCollision);
			return null;
		}
		HolBot.tastenLos(mc);
		int r = Sicht.abbauen(mc, p, b, 20F);
		imWegTicks = r == Sicht.IM_WEG ? imWegTicks + 1 : 0;
		if (imWegTicks > 6 && !b.equals(schonGeholt)) {
			imWegTicks = 0;
			Sicht.loslassen(mc);
			holt = schonGeholt = b;
			Reise.zu(b, 1.6);
			return null;
		}
		if (r == Sicht.NICHT_ZU_SEHEN || imWegTicks > 20) {
			imWegTicks = 0;
			SEINE.remove(b); // dann bleibt er stehen, kostet nur acht Steine
		}
		return null;
	}

	/** Geht gerade mit dem Wegfinder zu einem Ofen zurück. */
	private static boolean laufend;

	/** Was macht er gerade? */
	static String was() {
		return laufend ? "geht zu seinem Ofen zurück" : "schmilzt im Ofen";
	}

	/** So oft ist er schon näher herangegangen, weil er den Ofen nicht sehen konnte. */
	private static int verdecktZahl;
	/** So lange zielt er schon auf den Ofen, trifft aber einen Block davor. */
	private static int davor;

	private static Boolean oeffnen(Minecraft mc, LocalPlayer p) {
		if (mc.gui.screen() instanceof AbstractFurnaceScreen<?>) {
			if (ofen != null) {
				KENNT.add(ofen);
			}
			stufe = Stufe.LEGEN;
			verdecktZahl = 0;
			Werkbank.fensterDa(p);
			pause = Mensch.ticks(4, 9);
			ticks = 0;
			return null;
		}
		if (ofen != null && OEFEN.size() > 1 && (!nochDa(p, ofen) || !laufend && ticks > 20 * 20)) {
			OEFEN.remove(ofen); // an den kommt er nicht: mit den anderen weiter
			ofen = null;
			return naechster(mc, p);
		}
		if (ofen == null || !nochDa(p, ofen) || ticks > (laufend ? 20 * 120 : 20 * 40)) {
			OEFEN.remove(ofen);
			KENNT.remove(ofen);
			verdecktZahl = 0;
			return ende(mc, false, "Der Ofen ging nicht auf.");
		}
		// Weggegangen (Kampf, oder du hast ihn bewegt): mit dem richtigen Wegfinder zurück
		boolean nah = p.getEyePosition().distanceTo(Vec3.atCenterOf(ofen)) <= p.blockInteractionRange() - 0.3;
		boolean verdeckt = nah && ticks < 20 * 30 && (ticks > 15 && !Sicht.sichtbar(p.level(), p, ofen) || davor > 12); // steht z. B. eine Etage höher um die Ecke
		if (laufend || verdeckt || !nah && (p.getEyePosition().distanceTo(Vec3.atCenterOf(ofen)) > 6 || !Sicht.sichtbar(p.level(), p, ofen)
				|| ticks > 40 && ticks < 20 * 30)) { // steht vor einem Absatz: geradeaus geht es nicht
			if (!laufend || !Reise.unterwegs()) {
				laufend = true;
				davor = 0;
				verdecktZahl += verdeckt ? 1 : 0;
				Reise.zu(ofen, verdeckt ? 1.6 : 3);
			}
			Reise.Stand s = Reise.tick(mc, p);
			if (s == Reise.Stand.LAEUFT) {
				return null;
			}
			Reise.stopp();
			laufend = false;
			ticks = s == Reise.Stand.DA && verdecktZahl < 4 ? 0 : 20 * 30; // kein Weg: noch ein Versuch geradeaus, dann gibt er auf
			return null;
		}
		if (!nah) {
			HolBot.gehe(mc, p, Vec3.atBottomCenterOf(ofen), p.horizontalCollision);
			return null;
		}
		HolBot.tastenLos(mc);
		if (punkt == null || !new AABB(ofen).inflate(0.01).contains(punkt)) {
			punkt = Sicht.klickPunkt(p, ofen);
		}
		boolean drauf = Mensch.schauen(p, punkt, 18F);
		BlockHitResult h = Sicht.fadenkreuz(p);
		davor = drauf && h != null && !h.getBlockPos().equals(ofen) ? davor + 1 : 0;
		if (drauf && (h == null || !h.getBlockPos().equals(ofen)) && ticks % 30 == 29) {
			punkt = null; // knapp vorbei (er wurde verschoben): neu zielen
		}
		if (drauf && h != null && h.getBlockPos().equals(ofen) && Werkbank.darfKlicken(mc, p)) {
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
			pause = Mensch.ticks(5, 10);
		}
		return null;
	}

	/** Im offenen Ofen: einlegen, nachlegen, herausnehmen. Ein Klick pro Pause, wie mit der Maus. */
	private static Boolean arbeiten(Minecraft mc, LocalPlayer p) {
		if (!(mc.gui.screen() instanceof AbstractFurnaceScreen<?> fenster) || !(fenster.getMenu() instanceof AbstractFurnaceMenu menu)) {
			if (ofen != null && ++wiederAuf <= 12) { // du hast es zugemacht oder ihn weggeschoben: wieder hingehen
				stufe = Stufe.OEFFNEN;
				punkt = null;
				ticks = 0;
				return null;
			}
			return ende(mc, false, "Das Ofen-Fenster ist zu.");
		}
		if (!menu.getCarried().isEmpty()) {
			Integer frei = inventarSlot(menu, p, ItemStack::isEmpty);
			klick(mc, p, menu, frei != null ? frei : 0, ContainerInput.PICKUP);
			return null;
		}
		ItemStack ein = menu.getSlot(0).getItem();
		ItemStack brenn = menu.getSlot(1).getItem();
		ItemStack aus = menu.getSlot(2).getItem();
		if (!aus.isEmpty() && !Ballast.platzFuer(p, aus)) {
			// Inventar voll: unnütze Steine aus dem Fenster werfen (Strg+Q), sonst wartet er ewig auf das fertige Eisen
			if (platzMachen(mc, p, menu)) {
				return null;
			}
			return ende(mc, false, "Mein Inventar ist voll.");
		}
		if (!aus.isEmpty()) {
			geschmolzen += aus.getCount();
			klick(mc, p, menu, 2, ContainerInput.QUICK_MOVE); // Ergebnis ins Inventar
			return null;
		}
		if (ein.isEmpty()) {
			if (ohneFeuer && brenn.isEmpty() && !menu.isLit()) {
				OEFEN.remove(ofen);
				if (OEFEN.values().stream().allMatch(v -> v == 0)) {
					OEFEN.clear();
				}
				return naechster(mc, p);
			}
			Integer q = inventarSlot(menu, p, s -> s.is(Items.RAW_IRON) && eisenRest > 0 || s.is(Items.RAW_GOLD));
			if (q == null) {
				q = inventarSlot(menu, p, Ofen::jetztSchmelzen);
			}
			if (q != null) {
				// Gleichmäßig auf die noch leeren Öfen verteilen
				int leer = 1;
				for (Map.Entry<BlockPos, Integer> e : OEFEN.entrySet()) {
					leer += e.getValue() <= p.tickCount + 60 && !e.getKey().equals(ofen) ? 1 : 0; // auch die, die gerade fertig sind
				}
				int n = (sachen(p) + leer - 1) / leer;
				if (menu.getSlot(q).getItem().is(Items.RAW_IRON) && eisenRest < Integer.MAX_VALUE) {
					n = Math.min(n, eisenRest);
					eisenRest -= Math.min(n, menu.getSlot(q).getItem().getCount());
				}
				teilen(mc, p, menu, q, 0, n);
				return null;
			}
			q = holzkohle > 0 ? inventarSlot(menu, p, s -> s.is(ItemTags.LOGS)) : null;
			if (q != null) {
				// Nur ein paar Stämme hineinlegen (Rechtsklick), den Rest zurück ins Inventar
				klick(mc, p, menu, q, ContainerInput.PICKUP);
				for (int n = Math.min(holzkohle, menu.getCarried().getCount()); n > 0; n--) {
					mc.gameMode.handleContainerInput(menu.containerId, 0, 1, ContainerInput.PICKUP, p);
					holzkohle--;
				}
				if (!menu.getCarried().isEmpty()) {
					klick(mc, p, menu, q, ContainerInput.PICKUP);
				}
				pause = Mensch.ticks(8, 16);
				return null;
			}
			// Alles geschmolzen: Brennstoff wieder mitnehmen und zumachen
			if (!brenn.isEmpty() && (Ballast.platzFuer(p, brenn) || platzMachen(mc, p, menu))) {
				if (!Ballast.platzFuer(p, brenn)) {
					return null; // der Wurf braucht einen Moment
				}
				klick(mc, p, menu, 1, ContainerInput.QUICK_MOVE);
				return null;
			}
			OEFEN.remove(ofen);
			return naechster(mc, p);
		}
		if (brenn.isEmpty() && !menu.isLit()) {
			Integer q = inventarSlot(menu, p, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL) || s.is(Items.COAL_BLOCK));
			if (q == null) {
				int viel = 0; // der größte Stapel zuerst
				for (int i = 0; i < 36; i++) {
					ItemStack s = p.getInventory().getItem(i);
					viel = s.is(ItemTags.PLANKS) ? Math.max(viel, s.getCount()) : viel;
				}
				int n = viel;
				q = n == 0 ? null : inventarSlot(menu, p, s -> s.is(ItemTags.PLANKS) && s.getCount() == n);
			}
			if (q == null) {
				q = inventarSlot(menu, p, s -> s.is(ItemTags.LOGS));
			}
			if (q == null) {
				q = inventarSlot(menu, p, Ofen::rest);
			}
			if (q == null) {
				// Nichts im Ofen liegen lassen: herausnehmen, erst mit den anderen Öfen fertig werden, dann Brennstoff holen
				if (Ballast.platzFuer(p, ein)) {
					klick(mc, p, menu, 0, ContainerInput.QUICK_MOVE);
					ohneFeuer = true;
					return null;
				}
				return ende(mc, geschmolzen > 0, "Mir ist der Brennstoff ausgegangen.");
			}
			ohneFeuer = false;
			ItemStack b = menu.getSlot(q).getItem();
			double jedes = b.is(Items.COAL_BLOCK) ? 80 : b.is(Items.COAL) || b.is(Items.CHARCOAL) ? 8 : rest(b) ? restWert(b) : 1.5;
			int braucht = OEFEN.size() > 1 ? (int) Math.ceil(ein.getCount() / jedes) : 64;
			nachlegen = OEFEN.size() > 1 ? Math.max(0, braucht - b.getCount()) : 0;
			nachlegenIn = ofen;
			teilen(mc, p, menu, q, 1, braucht);
			return null;
		}
		if (nachlegen > 0 && ofen.equals(nachlegenIn)) {
			// Der erste Stapel war zu klein (ein einzelnes Brett): gleich noch vom selben dazu, sonst geht das Feuer mittendrin aus
			Integer q = brenn.isEmpty() ? null : inventarSlot(menu, p, s -> ItemStack.isSameItemSameComponents(s, brenn));
			if (q != null) {
				int da = menu.getSlot(q).getItem().getCount(), n = nachlegen;
				nachlegen = Math.max(0, nachlegen - da);
				teilen(mc, p, menu, q, 1, n);
				return null;
			}
			nachlegen = 0;
		}
		// Was gerade darin liegt, ist schon ein Stück weit fertig: sonst schätzt er zu lang und schaut dauernd in alle Öfen
		OEFEN.put(ofen, p.tickCount + (int) ((ein.getCount() - Math.clamp(menu.getBurnProgress(), 0F, 1F)) * 200));
		if (OEFEN.size() > 1) {
			BlockPos hier = ofen;
			Boolean e = naechster(mc, p);
			if (e != null || !hier.equals(ofen)) {
				return e;
			}
		}
		int um = OEFEN.values().stream().max(Integer::compare).orElse(0);
		if (um - p.tickCount >= NEBENHER) {
			imFeuer = 0;
			for (int v : OEFEN.values()) {
				imFeuer += Math.max(0, (v - p.tickCount + 199) / 200);
			}
			if (HolBot.nebenherGraben(mc, p)) {
				// Eine Minute in den Ofen zu starren bringt nichts: weitergraben und zurückkommen, wenn alles fertig ist
				holUm = um;
				nebenher = true;
				return ende(mc, true, "Die Öfen laufen.");
			}
			imFeuer = 0;
		}
		stufe = Stufe.WARTEN;
		if (ticks > 20 * 60 * 12) {
			return ende(mc, geschmolzen > 0, "Der Ofen braucht zu lange.");
		}
		pause = Mensch.ticks(15, 30); // warten und ab und zu nachschauen
		return null;
	}

	/** Wirft den unnützesten Stapel weg. false = es gibt nichts Unnützes. */
	private static boolean platzMachen(Minecraft mc, LocalPlayer p, AbstractFurnaceMenu menu) {
		int weg = Ballast.naechster(p);
		if (weg < 0) {
			return false;
		}
		for (Slot s : menu.slots) {
			if (s.container == p.getInventory() && s.getContainerSlot() == weg) {
				mc.gameMode.handleContainerInput(menu.containerId, s.index, 1, ContainerInput.THROW, p);
				break;
			}
		}
		pause = Mensch.ticks(5, 10);
		return true;
	}

	/** So viel Brennstoff fehlt in diesem Ofen noch. */
	private static int nachlegen;
	private static BlockPos nachlegenIn;

	/** Von einem Stapel {@code n} Stück hineinlegen (Rechtsklicks), der Rest geht zurück. */
	private static void teilen(Minecraft mc, LocalPlayer p, AbstractFurnaceMenu menu, int von, int nach, int n) {
		int da = menu.getSlot(von).getItem().getCount();
		klick(mc, p, menu, von, ContainerInput.PICKUP);
		if (n >= da) {
			klick(mc, p, menu, nach, ContainerInput.PICKUP);
		} else {
			for (int i = 0; i < n; i++) {
				mc.gameMode.handleContainerInput(menu.containerId, nach, 1, ContainerInput.PICKUP, p);
			}
			klick(mc, p, menu, von, ContainerInput.PICKUP);
		}
		pause = Mensch.ticks(5, 10) + Math.min(n, da) / 3;
	}

	private static void klick(Minecraft mc, LocalPlayer p, AbstractFurnaceMenu menu, int slot, ContainerInput art) {
		mc.gameMode.handleContainerInput(menu.containerId, slot, 0, art, p);
		pause = Math.max(pause, Math.max(Werkbank.netz(), Mensch.ticks(4, 9)));
	}

	private static Integer inventarSlot(AbstractFurnaceMenu menu, LocalPlayer p, Predicate<ItemStack> was) {
		for (int i = 3; i < menu.slots.size(); i++) {
			Slot s = menu.slots.get(i);
			if (s.container == p.getInventory() && was.test(s.getItem())) {
				return i;
			}
		}
		return null;
	}
}
