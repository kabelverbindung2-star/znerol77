package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import de.znerol.survivalhelfer.CraftPlan;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * "!haus zaubern" (seit 1.58.0): Zaubertisch besorgen (Leder, Zuckerrohr, Diamanten, Obsidian), ins Haus stellen und die gute
 * Ausrüstung verzaubern. Bücherregale für die starken Verzauberungen baut {@code !haus besser} in die Wand (Haus.REGALE).
 */
final class Zaubern {
	private Zaubern() {
	}

	/** In dieser Reihenfolge verzaubert er, von jedem nur das beste Stück. */
	private static final List<String> TEILE = List.of("_pickaxe", "_sword", "_chestplate", "_leggings", "_helmet", "_boots", "_axe", "bow");
	private static final EquipmentSlot[] AN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private static int hat(LocalPlayer p, Predicate<ItemStack> was) {
		return Griff.zaehlen(p, was);
	}

	// ------------------------------------------------------------------ Planen

	/** Noch ohne Zauber und gut genug (ab Eisen)? */
	private static boolean lohnt(ItemStack s) {
		return !s.isEmpty() && s.isEnchantable() && !s.isEnchanted() && teil(s) >= 0 && (s.is(Items.BOW) || HolBot.stufeVon(s) >= 3);
	}

	private static int teil(ItemStack s) {
		String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		for (int i = 0; i < TEILE.size(); i++) {
			String t = TEILE.get(i);
			if (t.startsWith("_") ? id.endsWith(t) : id.equals(t)) {
				return i;
			}
		}
		return -1;
	}

	/** Alles, was noch einen Zauber braucht: von jeder Art das beste Stück, außer ein mindestens so gutes hat schon einen. */
	static List<ItemStack> offen(LocalPlayer p) {
		List<ItemStack> alle = new ArrayList<>(), l = new ArrayList<>();
		for (int i = 0; i < 36; i++) {
			alle.add(p.getInventory().getItem(i));
		}
		for (EquipmentSlot s : AN) {
			alle.add(p.getItemBySlot(s));
		}
		for (int t = 0; t < TEILE.size(); t++) {
			ItemStack best = null;
			int fertig = -1;
			for (ItemStack s : alle) {
				if (s.isEmpty() || teil(s) != t) {
					continue;
				}
				if (s.isEnchanted()) {
					fertig = Math.max(fertig, HolBot.stufeVon(s));
				} else if (lohnt(s) && (best == null || HolBot.stufeVon(s) > HolBot.stufeVon(best))) {
					best = s;
				}
			}
			if (best != null && HolBot.stufeVon(best) > fertig) {
				l.add(best);
			}
		}
		return l;
	}

	static boolean tischDa(BlockState s) {
		return s.is(Blocks.ENCHANTING_TABLE);
	}

	/** false = erst die normale Ausrüstung (Eisenspitzhacke) besorgen. */
	static boolean planen(Minecraft mc, LocalPlayer p, boolean steht, BlockPos tisch, List<Object[]> plan) {
		Haus.nurKuehe = false;
		int picke = HolBot.stufe(p, "_pickaxe");
		if (!steht && hat(p, s -> s.is(Items.ENCHANTING_TABLE)) == 0) {
			int leder = hat(p, s -> s.is(Items.LEATHER)), rohr = hat(p, s -> s.is(Items.SUGAR_CANE)), papier = hat(p, s -> s.is(Items.PAPER));
			boolean buch = hat(p, s -> s.is(Items.BOOK)) > 0;
			int obsidian = hat(p, s -> s.is(Items.OBSIDIAN)), dia = hat(p, s -> s.is(Items.DIAMOND));
			int braucht = 2 + (picke < 4 && obsidian < 4 ? 3 : 0);
			if (picke < 3) {
				return false;
			}
			if (!buch && papier + rohr < 3) {
				plan.add(new Object[] {"Zuckerrohr für das Buch", (Runnable) () -> HolBot.schrittStarten("Zuckerrohr", new Rohr(3 - papier))});
			}
			if (!buch && leder < 1) {
				plan.add(new Object[] {"Kühe für Leder", (Runnable) () -> {
					Haus.nurKuehe = true;
					HolBot.jagenStarten(2);
				}});
			}
			if (dia < braucht) {
				plan.add(new Object[] {"Diamanten für den Zaubertisch (" + dia + "/" + braucht + ")", "diamanten " + (braucht - dia)});
			} else if (obsidian < 4 && picke < 4) {
				plan.add(new Object[] {"Diamantspitzhacke (für Obsidian)", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.DIAMOND_PICKAXE, 1)), "Diamantspitzhacke")});
			} else if (obsidian < 4) {
				if (hat(p, s -> s.is(Items.WATER_BUCKET)) == 0) {
					if (hat(p, s -> s.is(Items.BUCKET)) == 0 && hat(p, s -> s.is(Items.IRON_INGOT)) < 3) {
						if (hat(p, s -> s.is(Items.RAW_IRON)) + hat(p, s -> s.is(Items.IRON_INGOT)) >= 3) {
							plan.add(new Object[] {"Eisen schmelzen", (Runnable) () -> HolBot.schmelzenMitOfen(p)});
						} else {
							plan.add(new Object[] {"Eisen für einen Eimer", "eisen 3"});
						}
					} else {
						plan.add(new Object[] {"Eimer füllen", (Runnable) () -> HolBot.schrittStarten("Wassereimer", new Durchspielen.WasserHolen())});
					}
				}
				plan.add(new Object[] {"Obsidian für den Zaubertisch", (Runnable) () -> HolBot.schrittStarten("Obsidian", new Durchspielen.Obsidian(4))});
			} else if (buch || leder > 0 && papier + rohr >= 3) {
				plan.add(new Object[] {"Zaubertisch", (Runnable) () -> HolBot.herstellen(List.of(new CraftPlan.Wunsch(Items.ENCHANTING_TABLE, 1)), "Zaubertisch")});
			}
			return true;
		}
		List<ItemStack> offen = offen(p);
		if (offen.isEmpty()) {
			return true;
		}
		int lapis = hat(p, s -> s.is(Items.LAPIS_LAZULI));
		if (lapis < Math.min(3, offen.size())) {
			plan.add(new Object[] {"Lapislazuli", "lapis 2"});
			if (lapis == 0) {
				return true;
			}
		}
		if (p.experienceLevel < 1) {
			plan.add(new Object[] {"Erfahrung sammeln", "kohle 16"});
		} else if (steht && zuTeuer <= p.experienceLevel) {
			plan.add(new Object[] {"Verzaubern", (Runnable) () -> HolBot.schrittStarten("Verzaubern", new Amt(tisch))});
		}
		return true;
	}

	/** So viele Level kostet das Billigste, was er sich zuletzt nicht leisten konnte (0 = nichts). */
	static int zuTeuer;
	static int verzaubert;

	// ------------------------------------------------------------------ Zuckerrohr

	/** Zuckerrohr abbauen; das unterste Stück bleibt stehen, dann wächst es nach. */
	static HolBot.Schritt rohr(int genug) {
		return new Rohr(genug);
	}

	private static final class Rohr extends Durchspielen.Basis {
		private final int genug;
		private final Set<BlockPos> schlecht = new HashSet<>();
		private BlockPos rohr;
		private int dran;

		Rohr(int genug) {
			this.genug = genug;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			ticks++;
			int n = hat(p, s -> s.is(Items.SUGAR_CANE));
			was = "holt Zuckerrohr (" + n + "/" + genug + ")";
			if (n >= genug) {
				Sicht.loslassen(mc);
				Reise.stopp();
				return "Genug Zuckerrohr.";
			}
			if (ticks > 20 * 60 * 10) {
				return "!Hier finde ich kein Zuckerrohr.";
			}
			if (rohr != null && !level.getBlockState(rohr).is(Blocks.SUGAR_CANE)) {
				rohr = null;
				Sicht.loslassen(mc);
			}
			if (rohr == null) {
				if (!Griff.aufheben(mc, p, s -> s.is(Items.SUGAR_CANE), 7)) {
					return null;
				}
				List<BlockPos> l = nebenbei(p, 40, 60, s -> s.is(Blocks.SUGAR_CANE), (w, b) -> w.getBlockState(b.below()).is(Blocks.SUGAR_CANE) && !w.getBlockState(b.below(2)).is(Blocks.SUGAR_CANE));
				if (l != null) {
					l.removeAll(schlecht);
					if (!l.isEmpty()) {
						rohr = l.get(0);
						dran = 0;
						Reise.zu(rohr, 2.6);
						return null;
					}
				}
				return weiterziehen(mc, p, 90) ? null : "!Ich komme hier nicht weiter.";
			}
			BlockPos b = rohr;
			if (++dran > 20 * 60) {
				schlecht.add(b);
				rohr = null;
				Reise.stopp();
				return null;
			}
			if (Reise.unterwegs()) {
				if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
					schlecht.add(b);
					rohr = null;
				}
				return null;
			}
			HolBot.tastenLos(mc);
			if (Sicht.durch(mc, p, b, 24F, x -> level.getBlockState(x).is(Blocks.SUGAR_CANE)) == Sicht.NICHT_ZU_SEHEN) {
				schlecht.add(b);
				rohr = null;
			}
			return null;
		}
	}

	// ------------------------------------------------------------------ Verzaubern

	private static Amt amt;
	private static long ausgezogen;

	/** Zieht er die Rüstung gerade selbst zum Verzaubern aus? (Dann ist sie nicht kaputt.) */
	static boolean ziehtAus() {
		return System.currentTimeMillis() - ausgezogen < 60_000;
	}

	/** Zum Tisch gehen und ihn öffnen. Das Fenster bedient {@link #fenster}, denn solange eins offen ist, ruhen die Schritte. */
	private static final class Amt implements HolBot.Schritt {
		private final BlockPos tisch;
		private int ticks, versuche, zeit, pause, leer;
		private int anzahl;
		private boolean fertig;
		private final Set<Integer> lassen = new HashSet<>();

		Amt(BlockPos tisch) {
			this.tisch = tisch;
			amt = this;
			zuTeuer = 0;
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			amt = this;
			if (++ticks > 20 * 60 * 2 || versuche > 5) {
				return anzahl > 0 ? text() : "!Ich komme nicht an den Zaubertisch.";
			}
			if (fertig) {
				HolBot.ruestungAnziehen(mc, p);
				return anzahl > 0 ? text() : zuTeuer > 0 ? "!Mir fehlen Level zum Verzaubern (ich brauche mindestens " + zuTeuer + ")." : "!Das Verzaubern ging nicht.";
			}
			if (p.getEyePosition().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(tisch)) > 3.4) {
				if (!Reise.unterwegs()) {
					Reise.zu(tisch, 2.2);
				}
				if (Reise.tick(mc, p) != Reise.Stand.LAEUFT) {
					versuche++;
					Reise.stopp();
				}
				return null;
			}
			Reise.stopp();
			// Rüstung ausziehen, sonst kann er sie nicht hineinlegen
			if (ausziehen(mc, p)) {
				return null;
			}
			int r = Griff.klicken(mc, p, tisch, null, null);
			if (r == Griff.GEKLICKT) {
				pause = Mensch.ticks(6, 12);
			} else if (r == Griff.GEHT_NICHT) {
				versuche++;
			}
			return null;
		}

		private String text() {
			return anzahl + (anzahl == 1 ? " Sache ist" : " Sachen sind") + " verzaubert.";
		}

		private boolean ausziehen(Minecraft mc, LocalPlayer p) {
			if (pause-- > 0) {
				return true;
			}
			for (int k = 0; k < 4; k++) {
				ItemStack an = p.getItemBySlot(AN[k]);
				if (lohnt(an) && p.getInventory().getFreeSlot() >= 0 && !lassen.contains(BuiltInRegistries.ITEM.getId(an.getItem()))) {
					ausgezogen = System.currentTimeMillis();
					mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, 5 + k, 0, ContainerInput.QUICK_MOVE, p);
					pause = Mensch.ticks(3, 7);
					return true;
				}
			}
			return false;
		}

		@Override
		public void unterbrochen() {
			Reise.stopp();
		}

		@Override
		public String was() {
			return "verzaubert die Ausrüstung";
		}
	}

	/** Bei offenem Zaubertisch: ein Klick pro Pause, wie mit der Maus. true = das Fenster gehört dem Bot. */
	static boolean fenster(Minecraft mc, LocalPlayer p) {
		Amt a = amt;
		if (a == null || a.fertig || !(mc.gui.screen() instanceof EnchantmentScreen f) || !(f.getMenu() instanceof EnchantmentMenu menu)) {
			return false;
		}
		HolBot.tastenLos(mc);
		if (--a.pause > 0) {
			return true;
		}
		a.pause = Mensch.ticks(5, 11);
		if (++a.zeit > 400) {
			return ende(a, p);
		}
		ItemStack drin = menu.getSlot(0).getItem();
		if (!menu.getCarried().isEmpty()) {
			Integer frei = platz(menu, p, ItemStack::isEmpty);
			klick(mc, p, menu, frei != null ? frei : 0, ContainerInput.PICKUP);
			return true;
		}
		if (drin.isEmpty()) {
			a.leer = 0;
			Integer q = null;
			for (int t = 0; t < TEILE.size() && q == null; t++) {
				int teil = t, beste = -1, fertig = -1;
				for (Slot s : menu.slots) {
					ItemStack st = s.getItem();
					if (s.container != p.getInventory() || st.isEmpty() || teil(st) != teil) {
						continue;
					}
					if (st.isEnchanted()) {
						fertig = Math.max(fertig, HolBot.stufeVon(st));
					} else if (lohnt(st) && HolBot.stufeVon(st) > beste && !a.lassen.contains(BuiltInRegistries.ITEM.getId(st.getItem()))) {
						beste = HolBot.stufeVon(st);
						q = s.index;
					}
				}
				if (beste <= fertig) {
					q = null;
				}
			}
			if (q == null || menu.getGoldCount() == 0 && platz(menu, p, s -> s.is(Items.LAPIS_LAZULI)) == null) {
				return ende(a, p);
			}
			klick(mc, p, menu, q, ContainerInput.QUICK_MOVE);
			return true;
		}
		if (drin.isEnchanted()) {
			a.anzahl++;
			verzaubert++;
			klick(mc, p, menu, 0, ContainerInput.QUICK_MOVE);
			return true;
		}
		Integer lapis = platz(menu, p, s -> s.is(Items.LAPIS_LAZULI));
		if (menu.getGoldCount() < 3 && lapis != null) {
			klick(mc, p, menu, lapis, ContainerInput.QUICK_MOVE);
			return true;
		}
		// Das Beste, was Level und Lapis hergeben
		int billig = 0;
		for (int i = 2; i >= 0; i--) {
			int kosten = menu.costs[i];
			if (kosten <= 0) {
				continue;
			}
			billig = kosten;
			if (p.experienceLevel >= Math.max(kosten, i + 1) && menu.getGoldCount() >= i + 1) {
				if (menu.clickMenuButton(p, i)) {
					mc.gameMode.handleInventoryButtonClick(menu.containerId, i);
				}
				a.pause = Mensch.ticks(14, 24);
				if (++a.leer > 6) {
					weglegen(mc, p, menu, a, drin);
				}
				return true;
			}
		}
		// Kosten kommen vom Server ein paar Ticks später
		if (++a.leer > 6) {
			if (billig > 0) {
				zuTeuer = zuTeuer == 0 ? billig : Math.min(zuTeuer, billig);
			}
			weglegen(mc, p, menu, a, drin);
		}
		return true;
	}

	private static void weglegen(Minecraft mc, LocalPlayer p, EnchantmentMenu menu, Amt a, ItemStack drin) {
		a.lassen.add(BuiltInRegistries.ITEM.getId(drin.getItem()));
		klick(mc, p, menu, 0, ContainerInput.QUICK_MOVE);
	}

	private static boolean ende(Amt a, LocalPlayer p) {
		a.fertig = true;
		p.closeContainer(); // Lapis und Teile kommen von selbst zurück ins Inventar
		return true;
	}

	private static void klick(Minecraft mc, LocalPlayer p, EnchantmentMenu menu, int slot, ContainerInput art) {
		mc.gameMode.handleContainerInput(menu.containerId, slot, 0, art, p);
	}

	private static Integer platz(EnchantmentMenu menu, LocalPlayer p, Predicate<ItemStack> was) {
		for (Slot s : menu.slots) {
			if (s.container == p.getInventory() && was.test(s.getItem())) {
				return s.index;
			}
		}
		return null;
	}
}
