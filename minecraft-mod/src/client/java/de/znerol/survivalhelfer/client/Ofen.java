package de.znerol.survivalhelfer.client;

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
		if (!Werkbank.hat(p, Ofen::schmelzbar) && !(holzkohle > 0 && Werkbank.hat(p, s -> s.is(ItemTags.LOGS)))) {
			return ende(mc, true, "Nichts zu schmelzen.");
		}
		if (!Werkbank.hat(p, Ofen::brennstoff)) {
			return ende(mc, false, "Ich habe keinen Brennstoff (Kohle, Holz oder Bretter).");
		}
		BlockPos fuss = p.blockPosition();
		double beste = 99;
		for (BlockPos b : BlockPos.betweenClosed(fuss.offset(-6, -3, -6), fuss.offset(6, 3, 6))) {
			if (p.level().getBlockState(b).is(Blocks.FURNACE) && Sicht.sichtbar(p.level(), p, b)) {
				double d = b.distToCenterSqr(p.position());
				if (d < beste) {
					beste = d;
					ofen = b.immutable();
				}
			}
		}
		if (ofen != null) {
			stufe = Stufe.OEFFNEN;
			return null;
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
				return ende(mc, false, "Hier ist kein Platz für den Ofen.");
			}
			ticks = 0;
			punkt = new Vec3(unten.getX() + Mensch.zufall(0.25, 0.75), unten.getY() + 1, unten.getZ() + Mensch.zufall(0.25, 0.75));
		}
		BlockPos ort = unten.above();
		if (p.level().getBlockState(ort).is(Blocks.FURNACE)) {
			Werkbank.SCHLECHT.clear();
			ofen = ort;
			punkt = null;
			stufe = Stufe.OEFFNEN;
			pause = Mensch.ticks(3, 8);
			ticks = 0;
			return null;
		}
		if (ticks > 20 * 4) {
			// Diese Stelle geht nicht (z. B. steht ein Tier darin): andere Stellen daneben versuchen
			Werkbank.SCHLECHT.add(unten);
			unten = null;
			if (Werkbank.SCHLECHT.size() < 4 && Werkbank.platzFuerTisch(p) != null) {
				return null;
			}
			Werkbank.SCHLECHT.clear();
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

	private static Boolean oeffnen(Minecraft mc, LocalPlayer p) {
		if (mc.gui.screen() instanceof AbstractFurnaceScreen<?>) {
			stufe = Stufe.LEGEN;
			pause = Mensch.ticks(4, 9);
			ticks = 0;
			return null;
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
				zweiKlicks(mc, p, menu, q, 0);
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
			if (!brenn.isEmpty()) {
				klick(mc, p, menu, 1, ContainerInput.QUICK_MOVE);
				return null;
			}
			return ende(mc, true, "");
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
			zweiKlicks(mc, p, menu, q, 1);
			return null;
		}
		stufe = Stufe.WARTEN;
		if (ticks > 20 * 60 * 12) {
			return ende(mc, geschmolzen > 0, "Der Ofen braucht zu lange.");
		}
		pause = Mensch.ticks(15, 30); // warten und ab und zu nachschauen
		return null;
	}

	private static void zweiKlicks(Minecraft mc, LocalPlayer p, AbstractFurnaceMenu menu, int von, int nach) {
		klick(mc, p, menu, von, ContainerInput.PICKUP);
		klick(mc, p, menu, nach, ContainerInput.PICKUP);
		pause = Mensch.ticks(5, 10);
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
