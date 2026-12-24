package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.EntityHitResult;

/**
 * "!hol handeln": Der Bot geht im Dorf von einem Dorfbewohner zum nächsten, verkauft, was er übrig hat (Weizen, Karotten, Stöcke …), und
 * kauft für die Smaragde, was ihm wirklich hilft: bessere Rüstung und besseres Werkzeug, Essen, Enderperlen, Pfeile.
 */
final class Handel {
	/** Was er verkauft, und wie viel davon er behält. Diamanten, Werkzeug und Bücher verkauft er nie. */
	private static final Map<Item, Integer> VERKAUFEN = new LinkedHashMap<>();

	static {
		for (Item i : new Item[] {Items.WHEAT, Items.BEETROOT, Items.PUMPKIN, Items.MELON, Items.ROTTEN_FLESH, Items.CLAY_BALL, Items.RABBIT_HIDE,
				Items.GLASS_BOTTLE, Items.INK_SAC, Items.STRING}) {
			VERKAUFEN.put(i, 0);
		}
		for (Item i : new Item[] {Items.CARROT, Items.POTATO, Items.SWEET_BERRIES, Items.BEEF, Items.MUTTON, Items.CHICKEN, Items.PORKCHOP, Items.RABBIT}) {
			VERKAUFEN.put(i, 8);
		}
		VERKAUFEN.put(Items.STICK, 12);
		VERKAUFEN.put(Items.COAL, 24);
		VERKAUFEN.put(Items.FLINT, 2);
		VERKAUFEN.put(Items.FEATHER, 8);
		VERKAUFEN.put(Items.LEATHER, 12);
		VERKAUFEN.put(Items.PAPER, 24);
		VERKAUFEN.put(Items.IRON_INGOT, 32);
		VERKAUFEN.put(Items.GOLD_INGOT, 8);
	}

	private static Runde runde;

	private Handel() {
	}

	private static int smaragde(LocalPlayer p) {
		return Griff.zaehlen(p, s -> s.is(Items.EMERALD));
	}

	/** Hat einen Beruf (also etwas zu verkaufen), ist wach und erwachsen. */
	private static boolean haendler(Villager v) {
		var beruf = v.getVillagerData().profession();
		return v.isAlive() && !v.isBaby() && !v.isSleeping() && !beruf.is(VillagerProfession.NONE) && !beruf.is(VillagerProfession.NITWIT);
	}

	static List<Villager> haendlerNah(LocalPlayer p, double weit) {
		return p.level().getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(weit, 24, weit), Handel::haendler);
	}

	/** Lohnt sich eine Runde? Mindestens einmal etwas zu verkaufen oder ein paar Smaragde. */
	static boolean lohnt(LocalPlayer p) {
		int n = smaragde(p) / 5;
		for (Map.Entry<Item, Integer> e : VERKAUFEN.entrySet()) {
			n += Math.max(0, Griff.zaehlen(p, s -> s.is(e.getKey())) - behalten(e.getKey())) / 24;
		}
		return n >= 1;
	}

	static Runde neu() {
		letzte = Minecraft.getInstance().level.getGameTime();
		return runde = new Runde();
	}

	private static long letzte = -100000;

	/** Für "!haus besser" neben einem Dorf: höchstens zweimal am Tag, und nur, wenn die Händler wach und in der Nähe sind. */
	static void planen(LocalPlayer p, List<Object[]> plan) {
		long jetzt = p.level().getGameTime();
		if ((jetzt - letzte > 12000 || jetzt < letzte) && p.level().isBrightOutside() && lohnt(p) && !haendlerNah(p, 60).isEmpty()) {
			plan.add(new Object[] {"Handeln", (Runnable) () -> HolBot.schrittStarten("Handeln", neu())});
		}
	}

	private static int behalten(Item i) {
		return Haus.an && i == Items.WHEAT ? 16 : VERKAUFEN.get(i); // zu Hause: Weizen für Brot und die Kühe
	}

	/** Verkaufen: er gibt etwas Übriges und bekommt Smaragde. */
	private static boolean verkauf(LocalPlayer p, MerchantOffer o) {
		if (o.isOutOfStock() || !o.getResult().is(Items.EMERALD) || !o.getCostB().isEmpty()) {
			return false;
		}
		Item i = o.getCostA().getItem();
		return VERKAUFEN.containsKey(i) && Griff.zaehlen(p, s -> s.is(i)) - o.getCostA().getCount() >= behalten(i);
	}

	/** Wie sehr will er das haben? 0 = gar nicht. */
	private static int wunsch(LocalPlayer p, MerchantOffer o) {
		ItemStack r = o.getResult();
		if (o.isOutOfStock() || !o.getCostA().is(Items.EMERALD) || !o.getCostB().isEmpty()) {
			return 0;
		}
		int preis = o.getCostA().getCount();
		String id = BuiltInRegistries.ITEM.getKey(r.getItem()).getPath();
		for (String e : new String[] {"_pickaxe", "_sword", "_chestplate", "_leggings", "_helmet", "_boots", "_axe"}) {
			if (id.endsWith(e)) {
				int neu = HolBot.stufeVon(r), da = HolBot.stufe(p, e);
				return neu > da && neu >= 3 && preis <= (neu >= 4 ? 40 : 14) ? 60 + neu * 5 - preis / 4 : 0;
			}
		}
		if (HolBot.istEssen(r) && Griff.zaehlen(p, HolBot::istEssen) < 16) {
			return 50;
		}
		if (r.is(Items.ENDER_PEARL) && Griff.zaehlen(p, s -> s.is(Items.ENDER_PEARL)) < 12) {
			return 40;
		}
		if (r.is(Items.ARROW) && Werkbank.hat(p, s -> s.is(Items.BOW)) && Griff.zaehlen(p, s -> s.is(ItemTags.ARROWS)) < 48) {
			return 30;
		}
		return 0;
	}

	/** Bei offenem Handelsfenster: ein Klick pro Pause. true = das Fenster gehört dem Bot. */
	static boolean fenster(Minecraft mc, LocalPlayer p) {
		Runde r = runde;
		if (r == null || r.dran == null || !(mc.gui.screen() instanceof MerchantScreen) || !(p.containerMenu instanceof MerchantMenu menu)) {
			return false;
		}
		HolBot.tastenLos(mc);
		if (--r.pause > 0) {
			return true;
		}
		r.pause = Mensch.ticks(5, 11);
		if (++r.klicks > 160) {
			r.weiter(p);
			return true;
		}
		// Gekauftes hängt noch am Mauszeiger: ablegen
		if (!menu.getCarried().isEmpty()) {
			ItemStack c = menu.getCarried();
			int platz = -1;
			for (Slot s : menu.slots) {
				if (s.container == p.getInventory() && (s.getItem().isEmpty() && platz < 0
						|| ItemStack.isSameItemSameComponents(s.getItem(), c) && s.getItem().getCount() + c.getCount() <= c.getMaxStackSize())) {
					platz = s.index;
				}
			}
			klick(mc, p, menu, platz < 0 ? -999 : platz, ContainerInput.PICKUP);
			return true;
		}
		if (menu.getOffers().isEmpty()) {
			if (++r.leer > 8) {
				r.weiter(p);
			}
			return true; // die Angebote kommen erst noch an
		}
		// Ein Angebot ist ausgewählt und die Ware liegt da: nehmen
		if (r.gewaehlt >= 0) {
			MerchantOffer o = r.gewaehlt < menu.getOffers().size() ? menu.getOffers().get(r.gewaehlt) : null;
			boolean kauf = o != null && !o.getResult().is(Items.EMERALD);
			if (o != null && menu.getSlot(2).hasItem()) {
				if (kauf) {
					ItemStack ware = menu.getSlot(2).getItem();
					r.gekauft.merge(ware.getHoverName().getString(), ware.getCount(), Integer::sum);
					klick(mc, p, menu, 2, ContainerInput.PICKUP);
				} else {
					klick(mc, p, menu, 2, ContainerInput.QUICK_MOVE); // gleich so oft, wie der Stapel reicht
					r.verkauft = true;
				}
			} else {
				r.nichtGelegt++;
			}
			r.gewaehlt = -1;
			return true;
		}
		int beste = -1, wert = 0;
		for (int i = 0; i < menu.getOffers().size() && r.nichtGelegt < 4; i++) {
			MerchantOffer o = menu.getOffers().get(i);
			if (verkauf(p, o)) {
				beste = i;
				break;
			}
			int w = wunsch(p, o);
			if (w > 0 && smaragde(p) < o.getCostA().getCount()) {
				r.spaeter.merge(r.dran.getId(), o.getCostA().getCount(), Math::min); // jetzt zu teuer: am Ende nochmal schauen
				w = 0;
			}
			if (w > wert) {
				wert = w;
				beste = i;
			}
		}
		if (beste < 0) {
			if (r.verkauft && r.nachschauen++ < 1) {
				r.pause = 50; // steigt der Dorfbewohner eine Stufe auf, hat er gleich neue Angebote
				return true;
			}
			r.weiter(p);
			return true;
		}
		r.gewaehlt = beste;
		menu.setSelectionHint(beste);
		menu.tryMoveItems(beste);
		p.connection.send(new ServerboundSelectTradePacket(beste));
		return true;
	}

	private static void klick(Minecraft mc, LocalPlayer p, MerchantMenu menu, int slot, ContainerInput art) {
		mc.gameMode.handleContainerInput(menu.containerId, slot, 0, art, p);
	}

	static final class Runde extends Durchspielen.Basis {
		private final Set<Integer> fertig = new HashSet<>();
		/** Dorfbewohner → günstigster Preis von etwas, das er dort noch kaufen möchte. */
		private final Map<Integer, Integer> spaeter = new HashMap<>();
		private final Map<String, Integer> gekauft = new LinkedHashMap<>();
		private Villager dran;
		private int zeit, pause, klicks, leer, gewaehlt, nichtGelegt, nachschauen, vorher = -1, besucht;
		private boolean verkauft;
		private BlockPos laufZiel, glocke;
		private int glockeSeit;

		/** Mit diesem fertig: Fenster zu, der Nächste. */
		private void weiter(LocalPlayer p) {
			if (dran != null) {
				fertig.add(dran.getId());
				besucht++;
			}
			dran = null;
			if (p.containerMenu != p.inventoryMenu) {
				p.closeContainer();
			}
		}

		@Override
		public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
			runde = this;
			ticks++;
			if (vorher < 0) {
				vorher = smaragde(p);
			}
			if (ticks > 20 * 60 * 8) {
				return ende(p);
			}
			if (dran == null) {
				was = "schaut nach Dorfbewohnern";
				if (pause-- > 0) {
					return null;
				}
				if (!gekauft.isEmpty()) {
					HolBot.ruestungAnziehen(mc, p); // Neues gleich anziehen
				}
				List<Villager> l = new ArrayList<>(haendlerNah(p, 64));
				if (l.isEmpty() && besucht == 0 && (ticks < 60 || zurGlocke(mc, p))) {
					return null; // die Bewohner erscheinen erst nach und nach, und im großen Dorf stehen sie eher bei der Glocke
				}
				if (l.isEmpty() && besucht == 0) {
					return level.isBrightOutside() ? "!Hier sehe ich keine Dorfbewohner mit Beruf. Zum Handeln muss ich in einem Dorf sein."
							: "!Die Dorfbewohner schlafen gerade. Handeln geht morgen früh wieder.";
				}
				int geld = smaragde(p);
				l.removeIf(v -> fertig.contains(v.getId()) && !(spaeter.getOrDefault(v.getId(), 999) <= geld));
				if (l.isEmpty()) {
					return ende(p);
				}
				dran = l.stream().min(Comparator.comparingDouble(v -> v.distanceToSqr(p))).get();
				spaeter.remove(dran.getId());
				zeit = klicks = leer = nichtGelegt = nachschauen = 0;
				gewaehlt = -1;
				verkauft = false;
				laufZiel = null;
				Reise.stopp();
			}
			was = "geht zu einem Dorfbewohner";
			if (++zeit > 20 * 45 || !haendler(dran) || dran.isRemoved()) {
				Reise.stopp();
				weiter(p);
				return null;
			}
			if (dran.distanceTo(p) > 2.7F || !p.hasLineOfSight(dran)) {
				if (!Reise.unterwegs() || laufZiel == null || laufZiel.distManhattan(dran.blockPosition()) > 3) {
					laufZiel = dran.blockPosition();
					Reise.zu(laufZiel, 1.8);
				}
				if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
					weiter(p);
				}
				return null;
			}
			Reise.stopp();
			HolBot.tastenLos(mc);
			was = "handelt";
			if (Mensch.schauen(p, dran.getEyePosition(), 30F) && --pause <= 0) {
				mc.gameMode.interact(p, dran, new EntityHitResult(dran), InteractionHand.MAIN_HAND);
				pause = 25;
				if (++leer > 4) {
					weiter(p);
				}
			}
			return null;
		}

		/** Zur Dorfglocke gehen, falls eine da ist. true = ist noch unterwegs (oder sucht noch). */
		private boolean zurGlocke(Minecraft mc, LocalPlayer p) {
			if (glocke == null) {
				List<BlockPos> g = finden(p, 1, s -> s.is(net.minecraft.world.level.block.Blocks.BELL), (w, b) -> true);
				if (g == null) {
					return true;
				}
				if (g.isEmpty()) {
					return false;
				}
				glocke = g.get(0);
				Reise.zu(glocke, 6);
			}
			was = "geht zur Dorfglocke";
			if (Reise.unterwegs() && Reise.tick(mc, p) == Reise.Stand.LAEUFT) {
				glockeSeit = ticks;
				return true;
			}
			Reise.stopp();
			return ticks - glockeSeit < 60;
		}

		private String ende(LocalPlayer p) {
			int plus = smaragde(p) - vorher;
			StringBuilder t = new StringBuilder("Ich war bei " + besucht + " Dorfbewohnern. Smaragde: " + smaragde(p) + (plus >= 0 ? " (+" : " (") + plus + ")");
			gekauft.forEach((n, z) -> t.append(t.indexOf("Gekauft") < 0 ? ". Gekauft: " : ", ").append(z).append("x ").append(n));
			runde = null;
			return t.append('.').toString();
		}

		@Override
		public void unterbrochen() {
			super.unterbrochen();
			Reise.stopp();
		}
	}
}
