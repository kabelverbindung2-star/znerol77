package de.znerol.survivalhelfer.client;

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

	private enum Stufe { SUCHEN, STELLEN, OEFFNEN, LEGEN, WARTEN }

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
	private static final int MEHR = 4;

	/** So viele Öfen lohnen sich für so viele Sachen (jede braucht 10 Sekunden). */
	static int wieViele(int sachen) {
		if (Durchspielen.nurNoetig() && sachen < 14) {
			return sachen >= 9 ? 3 : sachen >= 4 ? 2 : 1; // jede halbe Minute zählt
		}
		return sachen >= 24 ? MEHR : sachen >= 14 ? 3 : sachen >= 6 ? 2 : 1;
	}

	private static int sachen(LocalPlayer p) {
		return Griff.zaehlen(p, Ofen::schmelzbar) + holzkohle;
	}

	/** So viele Stämme soll er noch zu Holzkohle brennen (für Fackeln, ohne Kohle zu suchen). */
	static int holzkohle;

	/** Was er schmilzt: erst Eisen, dann Fleisch und Fisch. */
	static boolean schmelzbar(ItemStack s) {
		return s.is(Items.RAW_IRON) || s.is(Items.RAW_GOLD) || s.is(Items.ANCIENT_DEBRIS) || s.is(Items.BEEF) || s.is(Items.PORKCHOP) || s.is(Items.CHICKEN) || s.is(Items.MUTTON)
				|| s.is(Items.RABBIT) || s.is(Items.COD) || s.is(Items.SALMON) || s.is(Items.SAND) && Haus.an && Haus.willGlas;
	}

	static boolean brennstoff(ItemStack s) {
		return s.is(Items.COAL) || s.is(Items.CHARCOAL) || s.is(Items.COAL_BLOCK) || s.is(ItemTags.PLANKS) || s.is(ItemTags.LOGS);
	}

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
		laeuft = false;
	}

	private static Boolean ende(Minecraft mc, boolean ok, String text) {
		holzkohle = 0;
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
		};
	}

	private static Boolean suchen(Minecraft mc, LocalPlayer p) {
		OEFEN.keySet().removeIf(b -> !b.closerThan(p.blockPosition(), 16) || !p.level().getBlockState(b).is(Blocks.FURNACE));
		if (OEFEN.isEmpty() && !Werkbank.hat(p, Ofen::schmelzbar) && !(holzkohle > 0 && Werkbank.hat(p, s -> s.is(ItemTags.LOGS)))) {
			return ende(mc, true, "Nichts zu schmelzen.");
		}
		if (OEFEN.isEmpty() && !Werkbank.hat(p, Ofen::brennstoff)) {
			return ende(mc, false, "Ich habe keinen Brennstoff (Kohle, Holz oder Bretter).");
		}
		BlockPos fuss = p.blockPosition();
		int soll = wieViele(sachen(p));
		for (BlockPos b : BlockPos.betweenClosed(fuss.offset(-6, -3, -6), fuss.offset(6, 3, 6))) {
			if (p.level().getBlockState(b).is(Blocks.FURNACE) && Sicht.sichtbar(p.level(), p, b)) {
				if (OEFEN.size() < soll) {
					OEFEN.putIfAbsent(b.immutable(), 0);
				}
			}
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

	private static Boolean stellen(Minecraft mc, LocalPlayer p) {
		if (unten == null) {
			unten = Werkbank.platzFuerTisch(p);
			if (unten == null) {
				if (Werkbank.nischeGraben(mc, p)) {
					return null;
				}
				if (!OEFEN.isEmpty()) {
					return naechster(mc, p); // dann eben mit denen, die schon stehen
				}
				return ende(mc, false, "Hier ist kein Platz für den Ofen.");
			}
			ticks = 0;
			punkt = new Vec3(unten.getX() + Mensch.zufall(0.25, 0.75), unten.getY() + 1, unten.getZ() + Mensch.zufall(0.25, 0.75));
		}
		BlockPos ort = unten.above();
		if (p.level().getBlockState(ort).is(Blocks.FURNACE)) {
			Werkbank.SCHLECHT.clear();
			OEFEN.put(ort, 0);
			unten = null;
			punkt = null;
			pause = Mensch.ticks(3, 8);
			ticks = 0;
			if (OEFEN.size() < wieViele(sachen(p)) && Werkbank.hat(p, s -> s.is(Items.FURNACE))) {
				return null; // gleich den nächsten daneben
			}
			return naechster(mc, p);
		}
		if (ticks > 20 * 4) {
			// Diese Stelle geht nicht (z. B. steht ein Tier darin): andere Stellen daneben versuchen
			Werkbank.SCHLECHT.add(unten);
			unten = null;
			if (Werkbank.SCHLECHT.size() < 4 && Werkbank.platzFuerTisch(p) != null) {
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
		boolean drauf = Mensch.schauen(p, punkt, 18F);
		BlockHitResult h = Sicht.fadenkreuz(p);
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
		if (Werkbank.hat(p, Ofen::schmelzbar) || holzkohle > 0 && Werkbank.hat(p, s -> s.is(ItemTags.LOGS))) {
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
		if (ziel == null) {
			OEFEN.clear();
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

	private static Boolean oeffnen(Minecraft mc, LocalPlayer p) {
		if (mc.gui.screen() instanceof AbstractFurnaceScreen<?>) {
			stufe = Stufe.LEGEN;
			pause = Mensch.ticks(4, 9);
			ticks = 0;
			return null;
		}
		if (ofen != null && OEFEN.size() > 1 && (!p.level().getBlockState(ofen).is(Blocks.FURNACE) || ticks > 20 * 20)) {
			OEFEN.remove(ofen); // an den kommt er nicht: mit den anderen weiter
			ofen = null;
			return naechster(mc, p);
		}
		if (ofen == null || !p.level().getBlockState(ofen).is(Blocks.FURNACE) || ticks > 20 * 40) {
			return ende(mc, false, "Der Ofen ging nicht auf.");
		}
		if (p.getEyePosition().distanceTo(Vec3.atCenterOf(ofen)) > p.blockInteractionRange() - 0.3) {
			HolBot.gehe(mc, p, Vec3.atBottomCenterOf(ofen), p.horizontalCollision);
			return null;
		}
		HolBot.tastenLos(mc);
		if (punkt == null || !new AABB(ofen).inflate(0.01).contains(punkt)) {
			Vec3 sp = Sicht.sichtPunkt(p.level(), p, ofen);
			punkt = sp != null ? sp.lerp(Vec3.atCenterOf(ofen), 0.2) : Vec3.atCenterOf(ofen);
		}
		boolean drauf = Mensch.schauen(p, punkt, 18F);
		BlockHitResult h = Sicht.fadenkreuz(p);
		if (drauf && h != null && h.getBlockPos().equals(ofen)) {
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
			pause = Mensch.ticks(5, 10);
		}
		return null;
	}

	/** Im offenen Ofen: einlegen, nachlegen, herausnehmen. Ein Klick pro Pause, wie mit der Maus. */
	private static Boolean arbeiten(Minecraft mc, LocalPlayer p) {
		if (!(mc.gui.screen() instanceof AbstractFurnaceScreen<?> fenster) || !(fenster.getMenu() instanceof AbstractFurnaceMenu menu)) {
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
			Integer q = inventarSlot(menu, p, s -> s.is(Items.RAW_IRON) || s.is(Items.RAW_GOLD));
			if (q == null) {
				q = inventarSlot(menu, p, Ofen::schmelzbar);
			}
			if (q != null) {
				// Gleichmäßig auf die noch leeren Öfen verteilen
				int leer = 1;
				for (Map.Entry<BlockPos, Integer> e : OEFEN.entrySet()) {
					leer += e.getValue() == 0 && !e.getKey().equals(ofen) ? 1 : 0;
				}
				teilen(mc, p, menu, q, 0, (sachen(p) + leer - 1) / leer);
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
				q = inventarSlot(menu, p, s -> s.is(ItemTags.PLANKS));
			}
			if (q == null) {
				q = inventarSlot(menu, p, s -> s.is(ItemTags.LOGS));
			}
			if (q == null) {
				return ende(mc, geschmolzen > 0, "Mir ist der Brennstoff ausgegangen.");
			}
			ItemStack b = menu.getSlot(q).getItem();
			double jedes = b.is(Items.COAL_BLOCK) ? 80 : b.is(Items.COAL) || b.is(Items.CHARCOAL) ? 8 : 1.5;
			teilen(mc, p, menu, q, 1, OEFEN.size() > 1 ? (int) Math.ceil(ein.getCount() / jedes) : 64);
			return null;
		}
		OEFEN.put(ofen, p.tickCount + ein.getCount() * 200);
		if (OEFEN.size() > 1) {
			BlockPos hier = ofen;
			Boolean e = naechster(mc, p);
			if (e != null || !hier.equals(ofen)) {
				return e;
			}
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
		pause = Math.max(pause, Mensch.ticks(4, 9));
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
