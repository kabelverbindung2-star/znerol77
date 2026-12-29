package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import de.znerol.survivalhelfer.CraftPlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Craften wie ein Mensch: Inventar öffnen (2x2) oder eine Werkbank hinstellen und öffnen (3x3), die Zutaten mit
 * echten Klicks ins Raster legen, das Ergebnis herausnehmen, schließen und die Werkbank wieder abbauen.
 * Sortiert außerdem die Hotbar: 1 = Schwert, 2 = Axt, 3 = Spitzhacke, 8 = Blöcke, 9 = Wassereimer.
 */
final class Werkbank {
	private Werkbank() {
	}

	private static int aufheben;
	private static boolean aufhebenWeg;

	private enum Stufe { AUS, START, LEEREN, LEGEN, NEHMEN, SORTIEREN, TISCH_STELLEN, TISCH_OEFFNEN, TISCH_ABBAUEN, TISCH_AUFHEBEN }

	private static Stufe stufe = Stufe.AUS;
	private static List<CraftPlan.Schritt> schritte = List.of();
	private static int index;
	private static int pause;
	private static int ticks;
	private static int platzGemacht;
	private static boolean aufgeraeumt;
	private static int fehltSeit;
	private static int klemmt;
	private static int quelle = -1;
	private static BlockPos tisch;
	private static BlockPos tischUnten;
	private static Vec3 tischPunkt;
	private static String fehler = "";
	/** Weitere Items, die in die Hotbar sollen (z. B. Essen oder die Werkbank zum Hinstellen). */
	private static final List<Predicate<ItemStack>> EXTRA = new ArrayList<>();

	static boolean laeuft() {
		return stufe != Stufe.AUS;
	}

	static String fehler() {
		return fehler;
	}

	/** Startet das Craften dieser Schritte. */
	static void craften(List<CraftPlan.Schritt> s) {
		schritte = new ArrayList<>(s);
		index = 0;
		genommen = 0;
		tisch = gemerkte(Minecraft.getInstance().player);
		wiederbenutzt = tisch != null;
		tischPunkt = null; // von hier sieht er vielleicht eine andere Seite als vorhin
		steht = null;
		starten();
	}

	/** Hier steht noch eine Werkbank von ihm: gleich braucht er sie wieder, oder er wurde beim Craften gestört. */
	private static BlockPos steht;
	private static boolean wiederbenutzt;

	/** Seine Werkbank, wenn sie noch in Griffweite steht und er sie sieht (sonst null). */
	static BlockPos gemerkte(LocalPlayer p) {
		return p != null && steht != null && p.getEyePosition().distanceTo(Vec3.atCenterOf(steht)) < 6
				&& p.level().getBlockState(steht).is(Blocks.CRAFTING_TABLE) && Sicht.sichtbar(p.level(), p, steht) ? steht : null;
	}

	/** Sortiert die Hotbar, wenn nötig. true = es gibt etwas zu tun. */
	static boolean sortieren(LocalPlayer p) {
		return sortieren(p, false);
	}

	/** {@code tischMit}: Eine Werkbank, die er stehen gelassen hat, nimmt er dabei wieder mit. */
	static boolean sortieren(LocalPlayer p, boolean tischMit) {
		BlockPos t = tischMit ? gemerkte(p) : null;
		if (laeuft() || t == null && naechsterTausch(p, false) == null) {
			return false;
		}
		schritte = List.of();
		index = 0;
		tisch = t;
		if (t != null) {
			steht = null;
		}
		starten();
		return true;
	}

	/** Holt ein Item aus dem großen Inventar in die Hotbar (Inventar öffnen, Zahl-Taste). */
	static void inLeiste(LocalPlayer p, Predicate<ItemStack> was) {
		if (laeuft()) {
			return;
		}
		EXTRA.clear();
		EXTRA.add(was);
		schritte = List.of();
		index = 0;
		tisch = null;
		starten();
	}

	private static void starten() {
		stufe = Stufe.START;
		pause = takt(3, 8);
		ticks = 0;
		fehler = "";
		aufgeraeumt = false;
		quelle = -1;
	}

	/** Bricht ab und schließt ein offenes Fenster. Eine hingestellte Werkbank bleibt stehen. */
	static void abbrechen(Minecraft mc) {
		if (stufe == Stufe.AUS) {
			return;
		}
		stufe = Stufe.AUS;
		if (tisch != null) {
			steht = tisch; // nach der Störung an derselben weitermachen, statt eine neue zu bauen
		}
		EXTRA.clear();
		Sicht.loslassen(mc);
		if (mc.player != null && HolBot.behaelterOffen(mc)) {
			mc.player.closeContainer();
		}
	}

	private static int tischWeg;

	private static Boolean fertig(Minecraft mc, boolean ok, String text) {
		tischWeg = 0;
		stufe = Stufe.AUS;
		if (!ok && tisch != null) {
			steht = tisch;
		}
		EXTRA.clear();
		fehler = text;
		if (mc.player != null && HolBot.behaelterOffen(mc)) {
			mc.player.closeContainer();
		}
		return ok;
	}

	/** Ein Tick. null = läuft noch, true = fertig, false = ging nicht (siehe {@link #fehler()}). */
	static Boolean tick(Minecraft mc, LocalPlayer p) {
		if (!HolBot.platzFuerFenster(mc)) {
			return null; // du schreibst gerade im Chat
		}
		ticks++;
		if (Boolean.getBoolean("holbot.debug") && ticks % 400 == 399) {
			de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("WERKBANK haengt? {} {}/{} {} Maus {} quelle {} genommen {} fehlt {} klemmt {} frei {} Raster {} schritte {}", stufe, index, schritte.size(), mc.gui.screen(), p.containerMenu.getCarried(), quelle, genommen,
					fehltSeit, klemmt, Ballast.frei(p), p.containerMenu.slots.stream().limit(10).map(x -> x.getItem().toString()).toList(), schritte.stream().map(x -> name(x) + "x" + x.mal()).toList());
		}
		if (ticks > 20 * 90) {
			return fertig(mc, false, "Craften hat zu lange gedauert.");
		}
		if (pause > 0) {
			pause--;
			return null;
		}
		AbstractContainerMenu menu = p.containerMenu;
		switch (stufe) {
			case START -> {
				if (index == 0 && !aufgeraeumt && !schritte.isEmpty()) {
					aufgeraeumt = true;
					if (Ballast.vorherAufraeumen(p)) {
						if (HolBot.behaelterOffen(mc)) {
							p.closeContainer();
						}
						Ballast.starten(mc, p);
						return null;
					}
				}
				return start(mc, p);
			}
			case LEEREN -> leeren(mc, p, menu);
			case LEGEN -> {
				return legen(mc, p, menu);
			}
			case NEHMEN -> {
				return nehmen(mc, p, menu);
			}
			case SORTIEREN -> {
				if (!(mc.gui.screen() instanceof InventoryScreen)) {
					stufe = Stufe.START;
					return null;
				}
				int[] t = naechsterTausch(p, true);
				if (t == null) {
					stufe = Stufe.START;
					EXTRA.clear();
					pause = takt(3, 7);
					return null;
				}
				Integer slot = menuSlot(menu, p, t[0]);
				if (slot == null) {
					stufe = Stufe.START;
					return null;
				}
				// Wie die Zahl-Taste, während die Maus über dem Item ist
				mc.gameMode.handleContainerInput(menu.containerId, slot, t[1], ContainerInput.SWAP, p);
				pause = takt(3, 9);
			}
			case TISCH_STELLEN -> {
				return tischStellen(mc, p);
			}
			case TISCH_OEFFNEN -> {
				return tischOeffnen(mc, p);
			}
			case TISCH_ABBAUEN -> {
				if (tisch == null || !p.level().getBlockState(tisch).is(Blocks.CRAFTING_TABLE)) {
					Sicht.loslassen(mc);
					stufe = Stufe.TISCH_AUFHEBEN;
					tischWeg = 0;
					platzGemacht = 0;
					ticks = Math.min(ticks, 20 * 80);
					pause = takt(2, 6);
					return null;
				}
				if (++tischWeg > 20 * 10) {
					tischWeg = 0;
					Sicht.loslassen(mc);
					HolBot.tastenLos(mc);
					return fertig(mc, true, ""); // kostet nur vier Bretter
				}
				if (p.getEyePosition().distanceTo(Vec3.atCenterOf(tisch)) > p.blockInteractionRange() - 0.2) {
					// Strömung oder ein Stoß hat ihn weggetragen: wieder hin
					Sicht.loslassen(mc);
					HolBot.gehe(mc, p, Vec3.atBottomCenterOf(tisch), p.horizontalCollision || p.isInWater());
					return null;
				}
				HolBot.tastenLos(mc);
				if (Sicht.abbauen(mc, p, tisch, 20F) == Sicht.NICHT_ZU_SEHEN) {
					return fertig(mc, true, ""); // dann bleibt sie eben stehen
				}
			}
			case TISCH_AUFHEBEN -> {
				ItemEntity item = p.level().getEntitiesOfClass(ItemEntity.class, new AABB(p.blockPosition()).inflate(5),
						e -> e.isAlive() && e.getItem().is(Items.CRAFTING_TABLE)).stream()
						.min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
				boolean voll = item != null && !Ballast.platzFuer(p, item.getItem());
				if (voll && platzGemacht < 2 && Ballast.naechster(p) >= 0 && Ballast.kannWerfen(p)) {
					platzGemacht++;
					Ballast.starten(mc, p); // alles voll: erst Platz machen, sonst kann er sie nie aufheben
					return null;
				}
				// Immer noch voll (der Kram prallt im engen Gang zurück): die Werkbank liegen lassen, sie kostet nur vier Bretter
				if (item == null || voll || ticks > 20 * 85 || ++aufheben > 20 * 4) { // vier Sekunden reichen: länger dauert auch eine neue nicht
					aufheben = 0;
					if (aufhebenWeg) {
						aufhebenWeg = false;
						Reise.stopp();
					}
					HolBot.tastenLos(mc);
					tisch = null;
					stufe = Stufe.START;
					return null;
				}
				if (aufheben == 1) {
					aufhebenWeg = false;
				}
				if (aufhebenWeg || aufheben > 14 && p.horizontalCollision && !Reise.unterwegs()) {
					// Sie liegt in einem Loch oder hinter einer Ecke: den Weg freimachen, statt dagegen zu laufen
					if (!aufhebenWeg) {
						aufhebenWeg = true;
						Reise.zu(item.blockPosition(), 0.7);
						Reise.hoechstens(25);
					}
					if (Reise.tick(mc, p) == Reise.Stand.LAEUFT) {
						return null;
					}
					aufhebenWeg = false;
					Reise.stopp();
				}
				HolBot.gehe(mc, p, item.position(), p.horizontalCollision);
			}
			default -> {
				return fertig(mc, true, "");
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ Ablauf

	private static Boolean start(Minecraft mc, LocalPlayer p) {
		boolean inv = mc.gui.screen() instanceof InventoryScreen;
		boolean werkbankOffen = mc.gui.screen() instanceof CraftingScreen;
		if (index >= schritte.size()) {
			// Alles gecraftet: Hotbar sortieren (geht nur im Inventar), dann Werkbank wieder mitnehmen
			if (!werkbankOffen && naechsterTausch(p, true) != null) {
				if (!inv) {
					oeffneInventar(mc, p);
				} else {
					stufe = Stufe.SORTIEREN;
				}
				return null;
			}
			if (HolBot.behaelterOffen(mc)) {
				p.closeContainer();
				pause = takt(3, 8);
				return null;
			}
			if (tisch != null && HolBot.werkbankBleibt(p)) {
				steht = tisch;
				tisch = null;
				return fertig(mc, true, "");
			}
			if (tisch != null) {
				stufe = Stufe.TISCH_ABBAUEN;
				return null;
			}
			return fertig(mc, true, "");
		}
		CraftPlan.Schritt s = schritte.get(index);
		if (werkbankOffen || (inv && !s.werkbank())) {
			stufe = Stufe.LEEREN;
			return null;
		}
		if (!s.werkbank()) {
			if (HolBot.behaelterOffen(mc)) {
				p.closeContainer();
				pause = takt(2, 5);
				return null;
			}
			oeffneInventar(mc, p);
			return null;
		}
		// Braucht die Werkbank: steht schon eine?
		if (tisch != null && p.level().getBlockState(tisch).is(Blocks.CRAFTING_TABLE)) {
			if (HolBot.behaelterOffen(mc)) {
				p.closeContainer();
				pause = takt(2, 5);
				return null;
			}
			stufe = Stufe.TISCH_OEFFNEN;
			ticks = 0;
			return null;
		}
		int leiste = leisteMit(p, st -> st.is(Items.CRAFTING_TABLE));
		if (leiste < 0) {
			if (!hat(p, st -> st.is(Items.CRAFTING_TABLE))) {
				return fertig(mc, false, "Ich habe keine Werkbank.");
			}
			EXTRA.clear();
			EXTRA.add(st -> st.is(Items.CRAFTING_TABLE));
			if (inv) {
				stufe = Stufe.SORTIEREN;
			} else {
				oeffneInventar(mc, p);
			}
			return null;
		}
		if (HolBot.behaelterOffen(mc)) {
			p.closeContainer();
			pause = takt(3, 7);
			return null;
		}
		stufe = Stufe.TISCH_STELLEN;
		tischUnten = null;
		ticks = 0;
		return null;
	}

	private static void oeffneInventar(Minecraft mc, LocalPlayer p) {
		HolBot.tastenLos(mc);
		mc.setScreenAndShow(new InventoryScreen(p));
		pause = takt(4, 9); // erst kurz hinschauen
	}

	/** Raster und Maus leer machen. */
	private static void leeren(Minecraft mc, LocalPlayer p, AbstractContainerMenu menu) {
		if (!menu.getCarried().isEmpty()) {
			Integer frei = freierSlot(menu, p);
			mc.gameMode.handleContainerInput(menu.containerId, frei != null ? frei : ablage(menu, p, menu.getCarried()), 0, ContainerInput.PICKUP, p);
			pause = takt(3, 7);
			return;
		}
		int groesse = rasterGroesse(menu);
		for (int i = 1; i <= groesse * groesse; i++) {
			if (!menu.getSlot(i).getItem().isEmpty()) {
				if (++klemmt > 12) {
					mc.gameMode.handleContainerInput(menu.containerId, i, 1, ContainerInput.THROW, p); // passt nirgends mehr hin
				} else {
					mc.gameMode.handleContainerInput(menu.containerId, i, 0, ContainerInput.QUICK_MOVE, p);
				}
				pause = takt(3, 7);
				return;
			}
		}
		klemmt = 0;
		fehltSeit = 0;
		stufe = Stufe.LEGEN;
		ticks = Math.min(ticks, 20 * 60);
	}

	/** Raster-Slot → Zutat für den aktuellen Schritt. */
	private static List<Object[]> ziele(AbstractContainerMenu menu) {
		CraftPlan.Schritt s = schritte.get(index);
		int g = rasterGroesse(menu);
		List<Object[]> l = new ArrayList<>();
		if (s.breite() <= g && s.hoehe() <= g) {
			for (int r = 0; r < s.hoehe(); r++) {
				for (int c = 0; c < s.breite(); c++) {
					Optional<Ingredient> o = s.felder().get(r * s.breite() + c);
					if (o.isPresent()) {
						l.add(new Object[] {1 + r * g + c, o.get()});
					}
				}
			}
		} else {
			// Formloses Rezept im kleinen Raster: einfach der Reihe nach hineinlegen
			int k = 0;
			for (Optional<Ingredient> o : s.felder()) {
				if (o.isPresent()) {
					l.add(new Object[] {1 + k++, o.get()});
				}
			}
		}
		return l;
	}

	/** Felder, über die er so einen Stapel gleichmäßig verteilen kann, ohne dass in einem zu viel liegt. Leer = lieber einzeln. */
	private static List<Integer> verteilbar(AbstractContainerMenu menu, List<Object[]> ziele, CraftPlan.Schritt s, ItemStack stapel, int menge) {
		List<Integer> l = new ArrayList<>();
		int fehlt = Integer.MAX_VALUE;
		for (Object[] z : ziele) {
			ItemStack da = menu.getSlot((Integer) z[0]).getItem();
			int f = s.mal() - da.getCount();
			if (f > 0 && ((Ingredient) z[1]).test(stapel) && (da.isEmpty() || ItemStack.isSameItemSameComponents(stapel, da))) {
				l.add((Integer) z[0]);
				fehlt = Math.min(fehlt, f);
			}
		}
		int je = l.isEmpty() ? 0 : menge / l.size();
		return je >= 2 && je <= fehlt ? l : List.of();
	}

	/** Für welchen Schritt er schon ins Rezeptbuch geklickt hat, wie oft, und wann zuletzt. */
	private static CraftPlan.Schritt buchSchritt;
	private static int buchKlicks, buchUm;

	/**
	 * Rezeptbuch: ein Klick legt alle Zutaten hinein, wie es jeder geübte Spieler macht. true = wartet noch darauf.
	 * Kennt er das Rezept noch nicht oder antwortet der Server nicht, legt er von Hand.
	 */
	private static boolean rezeptbuch(Minecraft mc, LocalPlayer p, AbstractContainerMenu menu, CraftPlan.Schritt s, List<Object[]> ziele) {
		if (ziele.size() < 3 || s.mal() > 4 || !(menu instanceof net.minecraft.world.inventory.RecipeBookMenu)) {
			return false; // zwei Felder sind von Hand genauso schnell
		}
		if (buchSchritt != s) {
			buchSchritt = s;
			buchKlicks = 0;
			buchUm = p.tickCount;
			pause = takt(8, 16); // das Rezept im Buch suchen
			return true;
		}
		int liegt = ziele.stream().mapToInt(z -> menu.getSlot((Integer) z[0]).getItem().getCount()).min().orElse(0);
		if (liegt >= s.mal() || buchKlicks < 0) {
			return false;
		}
		if (buchKlicks > liegt) { // geklickt, es ist noch nicht angekommen
			if (p.tickCount - buchUm > 16 + 2 * netz()) {
				buchKlicks = -1;
				return false;
			}
			return true;
		}
		var inhalt = new net.minecraft.world.entity.player.StackedItemContents();
		p.getInventory().fillStackedContents(inhalt);
		var welt = net.minecraft.world.item.crafting.display.SlotDisplayContext.fromLevel(p.level());
		for (var sammlung : p.getRecipeBook().getCollections()) {
			for (var e : sammlung.getRecipes()) {
				if (e.canCraft(inhalt) && e.resultItems(welt).stream().anyMatch(x -> x.is(s.ergebnis()))) {
					mc.gameMode.handlePlaceRecipe(menu.containerId, e.id(), false);
					buchKlicks++;
					buchUm = p.tickCount;
					pause = takt(3, 6);
					return true;
				}
			}
		}
		buchKlicks = -1;
		return false;
	}

	private static Boolean legen(Minecraft mc, LocalPlayer p, AbstractContainerMenu menu) {
		if (rasterGroesse(menu) == 0) {
			stufe = Stufe.START;
			return null;
		}
		CraftPlan.Schritt s = schritte.get(index);
		List<Object[]> ziele = ziele(menu);
		ItemStack maus = menu.getCarried();
		if (maus.isEmpty() && rezeptbuch(mc, p, menu, s, ziele)) {
			return null;
		}
		if (maus.isEmpty()) {
			for (Object[] z : ziele) {
				Slot slot = menu.getSlot((Integer) z[0]);
				if (slot.getItem().getCount() >= s.mal()) {
					continue;
				}
				Ingredient ing = (Ingredient) z[1];
				Integer von = quelleFuer(menu, p, st -> ing.test(st) && (slot.getItem().isEmpty() || ItemStack.isSameItemSameComponents(st, slot.getItem())));
				if (von == null) {
					if (Boolean.getBoolean("holbot.debug") && ticks % 100 < 6) {
						StringBuilder sb = new StringBuilder();
						for (Slot x : menu.slots) {
							sb.append(x.index).append('=').append(x.getItem()).append(' ');
						}
						de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("WERKBANK fehlt fuer {} mal {} (Schritt {}/{}: {}) in {}", name(s), s.mal(), index, schritte.size(), schritte.stream().map(x -> name(x) + "x" + x.mal()).toList(), sb);
					}
					// Zwei Sorten Stein: In einem Feld passt nur eine. Dann nimmt er erst, was schon geht, und macht den Rest danach
					int schon = ziele.stream().mapToInt(x -> menu.getSlot((Integer) x[0]).getItem().getCount()).min().orElse(0);
					if (fehltSeit > 2 && schon >= 1 && schon < s.mal()) {
						schritte.set(index, new CraftPlan.Schritt(s.ergebnis(), schon, s.breite(), s.hoehe(), s.felder(), s.werkbank()));
						schritte.add(index + 1, new CraftPlan.Schritt(s.ergebnis(), s.mal() - schon, s.breite(), s.hoehe(), s.felder(), s.werkbank()));
						fehltSeit = 0;
						return null;
					}
					if (++fehltSeit > 12) { // ein paar Sekunden: dann ist sie wirklich weg, neu planen statt warten
						return fertig(mc, false, "Mir fehlt eine Zutat für " + name(s));
					}
					pause = 5; // vielleicht ist das Inventar noch nicht angekommen
					return null;
				}
				fehltSeit = 0;
				quelle = von;
				// Wäre der ganze Stapel zu viel zum Verteilen, nimmt er mit Rechtsklick nur die Hälfte
				ItemStack da = menu.getSlot(von).getItem();
				int haelfte = da.getCount() - da.getCount() / 2;
				boolean halb = verteilbar(menu, ziele, s, da, da.getCount()).isEmpty() && !verteilbar(menu, ziele, s, da, haelfte).isEmpty();
				mc.gameMode.handleContainerInput(menu.containerId, von, halb ? 1 : 0, ContainerInput.PICKUP, p);
				pause = takt(3, 8);
				return null;
			}
			stufe = Stufe.NEHMEN;
			ohneErgebnisUm = p.tickCount;
			pause = takt(3, 6);
			ticks = Math.min(ticks, 20 * 60);
			return null;
		}
		List<Integer> felder = verteilbar(menu, ziele, s, maus, maus.getCount());
		if (felder.size() == 1) {
			mc.gameMode.handleContainerInput(menu.containerId, felder.getFirst(), 0, ContainerInput.PICKUP, p);
			pause = takt(3, 6);
			return null;
		}
		if (!felder.isEmpty()) {
			// Mit gedrückter Maustaste über alle Felder ziehen: verteilt den Stapel gleichmäßig
			mc.gameMode.handleContainerInput(menu.containerId, AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, AbstractContainerMenu.getQuickcraftMask(0, 0), ContainerInput.QUICK_CRAFT, p);
			for (int f : felder) {
				mc.gameMode.handleContainerInput(menu.containerId, f, AbstractContainerMenu.getQuickcraftMask(1, 0), ContainerInput.QUICK_CRAFT, p);
			}
			mc.gameMode.handleContainerInput(menu.containerId, AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, AbstractContainerMenu.getQuickcraftMask(2, 0), ContainerInput.QUICK_CRAFT, p);
			pause = takt(4 + felder.size(), 8 + felder.size() * 2);
			return null;
		}
		for (Object[] z : ziele) {
			Slot slot = menu.getSlot((Integer) z[0]);
			Ingredient ing = (Ingredient) z[1];
			if (ing.test(maus) && slot.getItem().getCount() < s.mal()
					&& (slot.getItem().isEmpty() || ItemStack.isSameItemSameComponents(maus, slot.getItem()))) {
				// Rechtsklick: ein Stück hineinlegen
				mc.gameMode.handleContainerInput(menu.containerId, slot.index, 1, ContainerInput.PICKUP, p);
				pause = takt(3, 6);
				return null;
			}
		}
		// Rest zurücklegen
		Integer zurueck = quelle >= 0 && (menu.getSlot(quelle).getItem().isEmpty()
				|| ItemStack.isSameItemSameComponents(menu.getSlot(quelle).getItem(), maus)) ? Integer.valueOf(quelle) : freierSlot(menu, p);
		if (zurueck == null) {
			zurueck = ablage(menu, p, maus);
		}
		mc.gameMode.handleContainerInput(menu.containerId, zurueck, 0, ContainerInput.PICKUP, p);
		pause = takt(3, 8);
		return null;
	}

	/** Ergebnis ist genommen: So viele Ticks wartet er noch, bis das Raster leer ist. */
	private static int genommen;
	private static int ohneErgebnisUm = -100000;

	private static Boolean nehmen(Minecraft mc, LocalPlayer p, AbstractContainerMenu menu) {
		CraftPlan.Schritt s = schritte.get(index);
		if (genommen > 0) {
			// Hier sieht es erst so aus, als käme nur eine Portion heraus. Der Server macht gleich alle: so lange nicht zumachen
			boolean leer = true;
			for (int i = 1; i <= rasterGroesse(menu) * rasterGroesse(menu); i++) {
				leer &= menu.getSlot(i).getItem().isEmpty();
			}
			if (leer || --genommen == 0) {
				genommen = 0;
				index++;
				stufe = Stufe.START;
				pause = takt(4, 9);
			}
			return null;
		}
		ItemStack ergebnis = menu.getSlot(0).getItem();
		if (ergebnis.is(s.ergebnis())) {
			// Alles voll? Dann bliebe das Ergebnis liegen: erst einen unnützen Stapel wegwerfen
			int weg = Ballast.platzFuer(p, ergebnis) ? -1 : Ballast.naechster(p);
			for (Slot slot : menu.slots) {
				if (weg >= 0 && slot.container == p.getInventory() && slot.getContainerSlot() == weg) {
					mc.gameMode.handleContainerInput(menu.containerId, slot.index, 1, ContainerInput.THROW, p);
					pause = takt(4, 9);
					return null;
				}
			}
			if (!Ballast.platzFuer(p, ergebnis)) {
				return fertig(mc, false, "Mein Inventar ist voll, " + name(s) + " passt nicht mehr hinein."); // sonst fängt er endlos von vorn an
			}
			// Shift-Klick: nimmt alle auf einmal ins Inventar
			mc.gameMode.handleContainerInput(menu.containerId, 0, 0, ContainerInput.QUICK_MOVE, p);
			genommen = 50;
			return null;
		}
		if (ticks > 20 * 65) {
			return fertig(mc, false, "Im Raster kam kein " + name(s) + " heraus.");
		}
		if (p.tickCount < ohneErgebnisUm || p.tickCount - ohneErgebnisUm > 200) {
			ohneErgebnisUm = p.tickCount;
		} else if (p.tickCount - ohneErgebnisUm > 80 + 2 * netz()) {
			// Vier Sekunden kein Ergebnis: Der Server sieht das Raster anders als er. Fenster zu und noch einmal, statt eine Minute zu warten
			ohneErgebnisUm = -100000;
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("WERKBANK kein Ergebnis fuer {}: Fenster zu und nochmal", name(s));
			}
			p.closeContainer();
			stufe = Stufe.START;
			pause = takt(10, 20);
			return null;
		}
		pause = 2; // Ergebnis kommt vom Server ein paar Ticks später
		return null;
	}

	// ------------------------------------------------------------------ Werkbank hinstellen

	/** Wo er stand, als er sich den Platz für die Werkbank ausgesucht hat. */
	private static Vec3 tischVon = Vec3.ZERO;

	private static Boolean tischStellen(Minecraft mc, LocalPlayer p) {
		if (landTicks >= 0) {
			anLand(mc, p);
			ticks = 0;
			return null;
		}
		if (tischUnten == null) {
			tischUnten = platzFuerTisch(p);
			if (tischUnten == null) {
				if (nischeGraben(mc, p)) {
					return null;
				}
				return fertig(mc, false, "Hier ist kein Platz für die Werkbank.");
			}
			ticks = 0; // erst ab jetzt zählt die Zeit fürs Hinstellen
			anhalten(mc);
			tischPunkt = stellPunkt(p, tischUnten);
			tischVon = p.position();
		}
		if (tischVon.distanceToSqr(p.position()) > 0.6 && !p.level().getBlockState(tischUnten.above()).is(Blocks.CRAFTING_TABLE)) {
			tischUnten = null; // er steht jetzt woanders: von hier neu aussuchen
			return null;
		}
		BlockPos ort = tischUnten.above();
		if (p.level().getBlockState(ort).is(Blocks.CRAFTING_TABLE)) {
			tisch = ort;
			gestelltUm = p.tickCount;
			SCHLECHT.clear();
			stufe = Stufe.TISCH_OEFFNEN;
			pause = takt(3, 8);
			ticks = Math.min(ticks, 20 * 60);
			return null;
		}
		if (ticks > 20 * 3) {
			// Diese Stelle geht nicht: erst andere Stellen daneben versuchen
			SCHLECHT.add(tischUnten);
			tischUnten = null;
			if (SCHLECHT.size() < 3 && platzFuerTisch(p) != null) {
				return null;
			}
			SCHLECHT.clear();
			if (woanders(mc, p)) {
				ticks = 0;
				return null;
			}
			return fertig(mc, false, "Die Werkbank ließ sich nicht hinstellen.");
		}
		int leiste = leisteMit(p, st -> st.is(Items.CRAFTING_TABLE));
		if (leiste < 0 || !HolBot.waehle(p, leiste)) {
			return null;
		}
		if (falschesFenster(mc, p)) {
			return null;
		}
		if (ticks == 24) {
			tischPunkt = Vec3.atBottomCenterOf(tischUnten).add(0, 0.99, 0); // der Rand ist verdeckt: auf die Mitte zielen, die hat er vorher geprüft
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("TISCH klemmt: {} von {} trifft {}", tischUnten, p.position(), Sicht.fadenkreuz(p) == null ? null : Sicht.fadenkreuz(p).getBlockPos());
			}
		}
		boolean drauf = Mensch.schauen(p, tischPunkt, 18F);
		BlockHitResult h = Sicht.fadenkreuz(p);
		if (drauf && h != null && (ersetzt(p, h, ort) || h.getBlockPos().relative(h.getDirection()).equals(ort) && !Sicht.geht(p.level(), h.getBlockPos()))) {
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
			pause = takt(3, 6);
		} else if (drauf && h != null) {
			// Gras, Ranken oder Blumen davor: wegschlagen
			BlockPos b = h.getBlockPos();
			var s = p.level().getBlockState(b);
			if (s.getCollisionShape(p.level(), b).isEmpty() && s.getDestroySpeed(p.level(), b) >= 0 && s.getDestroySpeed(p.level(), b) < 0.1F) {
				mc.gameMode.startDestroyBlock(b, h.getDirection());
				p.swing(InteractionHand.MAIN_HAND);
				pause = takt(3, 6);
			}
		}
		return null;
	}

	/** Stellen, an denen das Hinstellen gerade nicht ging. */
	/** Hier ging das Hinstellen nicht (für Werkbank und Ofen). */
	static final java.util.Set<BlockPos> SCHLECHT = new java.util.HashSet<>();

	/** Beim Hinstellen ist aus Versehen ein Ofen oder eine Kiste aufgegangen: zumachen. */
	static boolean falschesFenster(Minecraft mc, LocalPlayer p) {
		if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>) {
			p.closeContainer();
			pause = takt(3, 6);
			return true;
		}
		return false;
	}

	private static Boolean tischOeffnen(Minecraft mc, LocalPlayer p) {
		if (mc.gui.screen() instanceof CraftingScreen) {
			stufe = Stufe.LEEREN;
			pause = takt(4, 9);
			wiederbenutzt = false;
			fensterDa(p);
			return null;
		}
		if (wiederbenutzt && ticks > 20 * 8) { // an die alte kommt er doch nicht heran: neu hinstellen
			wiederbenutzt = false;
			tisch = null;
			stufe = Stufe.START;
			return null;
		}
		if (tisch != null && !wiederbenutzt && Math.abs(p.tickCount - gestelltUm) < 80 && p.level().getBlockState(tisch).canBeReplaced()) {
			Gemerkt.verschwunden(mc, p, tisch); // gerade hingestellt und gleich wieder weg: das war der Server
			gestelltUm = -100000;
		}
		if (tisch == null || !p.level().getBlockState(tisch).is(Blocks.CRAFTING_TABLE) || ticks > 20 * 70) {
			return fertig(mc, false, "Die Werkbank ging nicht auf.");
		}
		if (p.getEyePosition().distanceTo(Vec3.atCenterOf(tisch)) > p.blockInteractionRange() - 0.3) {
			HolBot.gehe(mc, p, Vec3.atBottomCenterOf(tisch), p.horizontalCollision);
			return null;
		}
		HolBot.tastenLos(mc);
		if (tischPunkt == null || !new AABB(tisch).inflate(0.01).contains(tischPunkt)) {
			tischPunkt = Sicht.klickPunkt(p, tisch);
		}
		boolean drauf = Mensch.schauen(p, tischPunkt, 18F);
		BlockHitResult h = Sicht.fadenkreuz(p);
		if (drauf && (h == null || !h.getBlockPos().equals(tisch)) && ticks % 15 == 14) {
			tischPunkt = null; // knapp vorbei (er steht jetzt woanders): neu zielen
		}
		if (drauf && h != null && h.getBlockPos().equals(tisch) && darfKlicken(mc, p)) {
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
			pause = takt(5, 10);
		}
		return null;
	}

	private static int geklicktUm = -100000;
	private static long geklicktMs;

	/**
	 * Nach dem Rechtsklick auf Werkbank oder Ofen erst auf das Fenster warten. Bei Lag kommt es eine halbe Sekunde später: Wer so lange
	 * weiterklickt, öffnet es drei- oder viermal hintereinander, und was er im ersten hineinlegt, zählt beim Server nicht.
	 */
	static boolean darfKlicken(Minecraft mc, LocalPlayer p) {
		var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(p.getUUID());
		int warten = Math.clamp(info == null ? 0 : info.getLatency() / 50 + 15, 30, 80);
		if (p.tickCount >= geklicktUm && p.tickCount - geklicktUm < warten) {
			return false;
		}
		geklicktUm = p.tickCount;
		geklicktMs = System.currentTimeMillis();
		return true;
	}

	/** Ein Block in Reichweite, auf den man die Werkbank stellen kann (nicht da, wo man selbst steht). */
	private static BlockPos nische;
	private static int nischeTicks;

	/** Unterwegs an Land: so lange schon (-1 = nicht unterwegs). */
	private static int landTicks = -1;
	private static int woandersUm = -100000;
	private static int gestelltUm = -100000;

	/** Höchstens dreimal in der Minute ein paar Schritte weitergehen. true = ist unterwegs. */
	private static boolean woanders(Minecraft mc, LocalPlayer p) {
		if (p.tickCount - woandersUm >= 20 * 60 || p.tickCount < woandersUm) {
			woandersUm = p.tickCount;
			woandersOft = 0;
		}
		return ++woandersOft <= 3 && anLand(mc, p);
	}

	private static int woandersOft;

	/** Im Wasser geht nichts hinzustellen: erst an Land gehen. false = nichts gefunden oder angekommen und immer noch kein Platz. */
	private static boolean anLand(Minecraft mc, LocalPlayer p) {
		var level = p.level();
		if (landTicks < 0) {
			BlockPos fuss = p.blockPosition(), best = null;
			double weit = Double.MAX_VALUE;
			boolean oben = level.canSeeSky(fuss.above()); // nicht in ein Haus unter ihm
			for (BlockPos b : BlockPos.betweenClosed(fuss.offset(-20, -4, -20), fuss.offset(20, 8, 20))) {
				double d = b.distSqr(fuss);
				if (d >= weit || d < 3 || !trocken(level, b) || oben && !level.canSeeSky(b)) {
					continue;
				}
				int daneben = 0;
				for (Direction r : Direction.Plane.HORIZONTAL) {
					daneben += trocken(level, b.relative(r)) ? 1 : 0;
				}
				if (daneben >= 2) {
					weit = d;
					best = b.immutable();
				}
			}
			if (best == null) {
				return false;
			}
			Reise.zu(best, 0.8);
			landTicks = 0;
		}
		if (++landTicks < (p.isInWater() ? 20 * 45 : 20 * 20) && Reise.tick(mc, p) == Reise.Stand.LAEUFT) {
			return true;
		}
		boolean da = !p.isInWater();
		landTicks = -1;
		Reise.stopp();
		HolBot.tastenLos(mc);
		return da;
	}

	static boolean unterwegs() {
		return landTicks >= 0;
	}

	/** Er hat seinen Platz: den Weg dorthin beenden und stehen bleiben. */
	static void anhalten(Minecraft mc) {
		if (landTicks >= 0) {
			landTicks = -1;
			Reise.stopp();
		}
		HolBot.tastenLos(mc);
	}

	private static boolean trocken(net.minecraft.world.level.Level level, BlockPos b) {
		return level.getBlockState(b).getCollisionShape(level, b).isEmpty() && level.getFluidState(b).isEmpty()
				&& level.getBlockState(b.above()).getCollisionShape(level, b.above()).isEmpty() && level.getFluidState(b.above()).isEmpty()
				&& level.getBlockState(b.below()).isFaceSturdy(level, b.below(), Direction.UP);
	}

	/** Kein Platz zum Hinstellen (enger Gang, Treppe)? Dann eine kleine Nische in die Wand graben. false = geht nicht. */
	static boolean nischeGraben(Minecraft mc, LocalPlayer p) {
		var level = p.level();
		if (landTicks >= 0 || nische == null && p.isInWater()) {
			return anLand(mc, p);
		}
		if (nische == null || HolBot.frei(level, nische) || nischeTicks > 160) {
			boolean zuLange = nische != null && nischeTicks > 160;
			nische = null;
			nischeTicks = 0;
			if (zuLange) {
				Sicht.loslassen(mc);
				return false;
			}
			BlockPos fuss = p.blockPosition();
			suche:
			for (int dy = 0; dy <= 1; dy++) {
				for (int i = 0; i < (dy == 0 ? 8 : 4); i++) { // erst direkt daneben, dann schräg davor und dahinter
					Direction d = Direction.from2DDataValue(i % 4);
					BlockPos b = fuss.above(dy).relative(d);
					if (i > 3) {
						if (!HolBot.frei(level, b) && !HolBot.frei(level, fuss.relative(d.getClockWise()))) {
							continue; // dahinter sieht er nicht
						}
						b = b.relative(d.getClockWise());
					}
					if (SCHLECHT.contains(b.below()) || Sicht.geht(level, b.below())) {
						continue;
					}
					var s = level.getBlockState(b);
					if (s.isAir() || HolBot.frei(level, b) || s.hasBlockEntity() || s.getDestroySpeed(level, b) < 0 || s.getDestroySpeed(level, b) > 5
							|| !level.getBlockState(b.below()).isFaceSturdy(level, b.below(), Direction.UP)) {
						continue;
					}
					for (Direction n : Direction.values()) {
						if (!level.getFluidState(b.relative(n)).isEmpty()) {
							continue suche;
						}
					}
					nische = b;
					break suche;
				}
			}
			if (nische == null) {
				// Auf einem Dach, einer Treppe oder einem Weg: ein paar Schritte weiter geht es meistens
				return woanders(mc, p);
			}
		}
		nischeTicks++;
		HolBot.tastenLos(mc);
		BlockPos n = nische;
		if (Sicht.durch(mc, p, n, 18F, b -> b.equals(n)) != Sicht.NICHT_ZU_SEHEN) {
			if (HolBot.frei(level, n)) {
				Sicht.loslassen(mc);
				nische = null;
			}
			return true;
		}
		Sicht.loslassen(mc);
		SCHLECHT.add(n.below());
		nische = null;
		return SCHLECHT.size() < 8;
	}

	/** Liegt dort eine dünne Schneeschicht? Ein Klick darauf ersetzt sie durch den Block. */
	static boolean ersetzt(LocalPlayer p, BlockHitResult h, BlockPos ort) {
		var s = p.level().getBlockState(ort);
		return h.getBlockPos().equals(ort) && s.is(Blocks.SNOW) && s.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS) == 1;
	}

	/** Ein Punkt oben auf {@code unten}, den er wirklich sieht: nicht genau die Mitte, aber auch nicht hinter dem Ofen daneben. */
	static Vec3 stellPunkt(LocalPlayer p, BlockPos unten) {
		for (int i = 0; i < 10; i++) {
			double rand = i < 6 ? 0.25 : 0.4;
			Vec3 v = new Vec3(unten.getX() + Mensch.zufall(rand, 1 - rand), unten.getY() + 1, unten.getZ() + Mensch.zufall(rand, 1 - rand));
			BlockHitResult h = Sicht.strahl(p.level(), p, p.getEyePosition(), v.add(0, -0.01, 0), unten);
			if (h != null && (ersetzt(p, h, unten.above()) || h.getBlockPos().equals(unten) && h.getDirection() == Direction.UP)) {
				return v;
			}
		}
		return Vec3.atBottomCenterOf(unten).add(0, 0.99, 0); // die Mitte hat platzFuerTisch schon geprüft
	}

	static BlockPos platzFuerTisch(LocalPlayer p) {
		BlockPos fuss = p.blockPosition();
		Vec3 blick = p.getViewVector(1F);
		BlockPos beste = null;
		double besteWertung = Double.MAX_VALUE;
		for (BlockPos unten : BlockPos.betweenClosed(fuss.offset(-2, -2, -2), fuss.offset(2, 0, 2))) {
			BlockPos ort = unten.above();
			if (!p.level().getBlockState(ort).canBeReplaced() || !p.level().getBlockState(ort).getFluidState().isEmpty()
					// Laub gilt nicht als fest, aber hinstellen kann man darauf trotzdem
					|| !p.level().getBlockState(unten).isFaceSturdy(p.level(), unten, Direction.UP) && !p.level().getBlockState(unten).is(net.minecraft.tags.BlockTags.LEAVES)
					|| Sicht.geht(p.level(), unten) || SCHLECHT.contains(unten) || new AABB(ort).intersects(p.getBoundingBox())) {
				continue;
			}
			Vec3 oben = new Vec3(unten.getX() + 0.5, unten.getY() + 1, unten.getZ() + 0.5);
			if (p.getEyePosition().distanceTo(oben) > p.blockInteractionRange() - 0.6) {
				continue;
			}
			BlockHitResult h = Sicht.strahl(p.level(), p, p.getEyePosition(), oben.add(0, -0.01, 0), unten.immutable());
			if (h == null || !ersetzt(p, h, ort) && (!h.getBlockPos().equals(unten) || h.getDirection() != Direction.UP)) {
				continue;
			}
			// Lieber vorne als hinten
			double wertung = p.getEyePosition().distanceTo(oben) - 2 * oben.subtract(p.getEyePosition()).normalize().dot(blick);
			// Nicht direkt neben Ofen, Kiste oder Tür: sonst geht beim Hinstellen aus Versehen die auf
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (Sicht.geht(p.level(), ort.relative(d))) {
					wertung += 3;
				}
			}
			if (wertung < besteWertung) {
				besteWertung = wertung;
				beste = unten.immutable();
			}
		}
		return beste;
	}

	// ------------------------------------------------------------------ Hotbar sortieren

	/** Stufe eines Werkzeugs: Holz/Gold 1, Stein/Kupfer 2, Eisen 3, Diamant 4, Netherit 5. */
	static int stufe(ItemStack s) {
		String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		return id.startsWith("netherite") ? 5 : id.startsWith("diamond") ? 4 : id.startsWith("iron") ? 3
				: id.startsWith("stone") || id.startsWith("copper") ? 2 : 1;
	}

	static boolean bauBlock(ItemStack s) {
		return s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE) || s.is(Items.DIRT) || s.is(Items.NETHERRACK)
				|| s.is(Items.STONE) || s.is(Items.DEEPSLATE) || s.is(Items.ANDESITE) || s.is(Items.DIORITE)
				|| s.is(Items.GRANITE) || s.is(Items.TUFF) || s.is(Items.BLACKSTONE)
				// In Mesa und Wüste hat er lange nichts anderes (beim Bauen von Häusern und Stashes kann es Material sein)
				|| !Stash.an && !Haus.an && !KreativBau.laeuft() && (s.is(ItemTags.TERRACOTTA) || s.is(Items.SANDSTONE) || s.is(Items.RED_SANDSTONE));
	}

	/** Leisten-Platz (0–8) → was dahin gehört. */
	private static final int[] PLATZ = {0, 1, 2, 7, 8};

	private static Predicate<ItemStack> fuerPlatz(int platz) {
		return switch (platz) {
			case 0 -> s -> s.is(ItemTags.SWORDS);
			case 1 -> s -> s.is(ItemTags.AXES);
			case 2 -> s -> s.is(ItemTags.PICKAXES);
			case 7 -> Werkbank::bauBlock;
			default -> s -> s.is(Items.WATER_BUCKET);
		};
	}

	private static int wert(int platz, ItemStack s) {
		if (s.isEmpty() || !fuerPlatz(platz).test(s)) {
			return -1;
		}
		return platz == 7 ? s.getCount() / 8 + (s.is(Items.COBBLESTONE) ? 10 : 0) : platz == 8 ? 1 : stufe(s);
	}

	/**
	 * Nächster Tausch: {Inventar-Slot, Leisten-Platz} oder null. {@code mitExtra}: auch die Extra-Wünsche
	 * (die kommen auf einen freien Platz 4–7).
	 */
	private static int[] naechsterTausch(LocalPlayer p, boolean mitExtra) {
		Inventory inv = p.getInventory();
		for (int platz : PLATZ) {
			int jetzt = wert(platz, inv.getItem(platz));
			int besterSlot = -1;
			int besterWert = jetzt;
			for (int i = 0; i < 36; i++) {
				if (i == platz || (i < 9 && wert(i, inv.getItem(i)) >= 0 && isPlatz(i))) {
					continue; // nicht von einem anderen festen Platz wegnehmen
				}
				int w = wert(platz, inv.getItem(i));
				if (w > besterWert) {
					besterWert = w;
					besterSlot = i;
				}
			}
			if (besterSlot >= 0 && (platz != 7 || jetzt < 0)) {
				return new int[] {besterSlot, platz};
			}
		}
		if (mitExtra) {
			for (Predicate<ItemStack> was : EXTRA) {
				if (leisteMit(p, was) >= 0) {
					continue;
				}
				for (int i = 9; i < 36; i++) {
					if (!inv.getItem(i).isEmpty() && was.test(inv.getItem(i))) {
						int ziel = 6;
						for (int k = 3; k <= 6; k++) {
							if (inv.getItem(k).isEmpty()) {
								ziel = k;
								break;
							}
						}
						return new int[] {i, ziel};
					}
				}
			}
		}
		return null;
	}

	private static boolean isPlatz(int i) {
		for (int x : PLATZ) {
			if (x == i) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ Hilfen

	static int leisteMit(LocalPlayer p, Predicate<ItemStack> was) {
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
			if (!p.getInventory().getItem(i).isEmpty() && was.test(p.getInventory().getItem(i))) {
				return i;
			}
		}
		return -1;
	}

	static boolean hat(LocalPlayer p, Predicate<ItemStack> was) {
		for (int i = 0; i < 36; i++) {
			if (!p.getInventory().getItem(i).isEmpty() && was.test(p.getInventory().getItem(i))) {
				return true;
			}
		}
		return false;
	}

	/** 2 im Inventar, 3 an der Werkbank, sonst 0. */
	private static int rasterGroesse(AbstractContainerMenu menu) {
		return menu instanceof CraftingMenu ? 3 : menu instanceof InventoryMenu ? 2 : 0;
	}

	private static boolean istInventar(Slot s, LocalPlayer p) {
		return s.container == p.getInventory() && s.getContainerSlot() < 36;
	}

	/** Menü-Slot zu einem Inventar-Slot (0–35). */
	private static Integer menuSlot(AbstractContainerMenu menu, LocalPlayer p, int invSlot) {
		for (Slot s : menu.slots) {
			if (s.container == p.getInventory() && s.getContainerSlot() == invSlot) {
				return s.index;
			}
		}
		return null;
	}

	/** So viele Ticks lag das Fenster zuletzt nach dem Klick zurück (der Server rechnet gerade langsam), und wann das war. */
	private static int fensterKam, fensterUm = -100000;

	/** Das Fenster ist da: merken, wie lange es gedauert hat. */
	static void fensterDa(LocalPlayer p) {
		int n = p.tickCount - geklicktUm;
		if (n >= 0 && n < 100) {
			// Bei wenigen Bildern pro Sekunde kommt das Fenster auch ohne Lag erst mit dem nächsten Bild: Das ist keine lange Leitung
			long bild = 1000 / Math.max(1, Minecraft.getInstance().getFps());
			fensterKam = (int) Math.max(0, (System.currentTimeMillis() - geklicktMs - bild) / 50);
			fensterUm = p.tickCount;
		}
		geklicktUm = -100000;
	}

	/**
	 * So viele Ticks braucht die Antwort vom Server. Wer im Fenster schneller klickt, bekommt mittendrin den alten Stand zurück: Dann liegt
	 * alles woanders, als er denkt, und es kommt nichts heraus. Bei gutem Ping 0 bis 2, das merkt man nicht.
	 */
	static int netz() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.getConnection() == null) {
			return 0;
		}
		var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
		int n = info == null || info.getLatency() < 45 ? 0 : info.getLatency() / 50 + 2;
		int her = mc.player.tickCount - fensterUm;
		return Math.clamp(Math.max(n, her >= 0 && her < 20 * 60 && fensterKam > 4 ? fensterKam + 1 : 0), 0, 40);
	}

	/** Pause zwischen zwei Klicks. Beim Durchspielen flott, wie jemand, der es eilig hat. */
	private static int takt(int von, int bis) {
		return Math.max(netz(), HolBot.eilig() ? Mensch.ticks(Math.max(1, von / 2), Math.max(2, bis / 2)) : Mensch.ticks(von, bis));
	}

	/** Größter passender Stapel im Inventar (Menü-Slot). */
	private static Integer quelleFuer(AbstractContainerMenu menu, LocalPlayer p, Predicate<ItemStack> was) {
		Integer beste = null;
		int menge = 0;
		for (Slot s : menu.slots) {
			if (istInventar(s, p) && !s.getItem().isEmpty() && was.test(s.getItem()) && s.getItem().getCount() > menge) {
				menge = s.getItem().getCount();
				beste = s.index;
			}
		}
		return beste;
	}

	/**
	 * Alles voll und noch etwas an der Maus: auf einen gleichen Stapel, sonst mit unnützem Kram tauschen (den wirft er dann weg).
	 * Nur Kram selbst fällt auf den Boden (-999), nie die Barren.
	 */
	private static int ablage(AbstractContainerMenu menu, LocalPlayer p, ItemStack maus) {
		Integer kram = null;
		int unnuetz = Ballast.naechster(p), bau = -1, menge = 0;
		for (Slot slot : menu.slots) {
			if (!istInventar(slot, p)) {
				continue;
			}
			ItemStack st = slot.getItem();
			if (ItemStack.isSameItemSameComponents(st, maus) && st.getCount() < maus.getMaxStackSize()) {
				return slot.index;
			}
			if (slot.getContainerSlot() == unnuetz) {
				kram = slot.index;
			}
			if (bauBlock(st)) {
				bau = slot.index;
				menge++;
			}
		}
		if (kram == null && menge > 1) {
			kram = bau;
		}
		return kram == null || Ballast.kram(p, maus) || bauBlock(maus) ? -999 : kram;
	}

	private static Integer freierSlot(AbstractContainerMenu menu, LocalPlayer p) {
		Integer leiste = null;
		for (Slot s : menu.slots) {
			if (istInventar(s, p) && s.getItem().isEmpty()) {
				if (s.getContainerSlot() >= 9) {
					return s.index; // lieber ins große Inventar
				}
				if (leiste == null) {
					leiste = s.index;
				}
			}
		}
		return leiste;
	}

	private static String name(CraftPlan.Schritt s) {
		return s.ergebnis().getDefaultInstance().getHoverName().getString();
	}
}
