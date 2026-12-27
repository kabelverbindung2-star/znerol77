package de.znerol.survivalhelfer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapedRecipe;

/**
 * Plant, was der Hol-Bot craften muss, damit er ein Item bekommt (z. B. Stamm → Bretter → Stöcke → Werkbank →
 * Spitzhacke). Craftet selbst nichts: der Bot legt die Zutaten danach mit echten Klicks ins Raster.
 * Auf dem Server-Thread der eigenen Welt aufrufen (liest die Rezepte des Servers).
 */
public final class CraftPlan {
	private CraftPlan() {
	}

	/**
	 * Ein Craft-Schritt: {@code mal}-mal dieses Rezept. {@code felder} ist das Raster (breite × hoehe) von oben links.
	 * {@code werkbank}: braucht das 3x3-Raster.
	 */
	public record Schritt(Item ergebnis, int mal, int breite, int hoehe, List<Optional<Ingredient>> felder, boolean werkbank) {
	}

	/** {@code geschafft} = wie viele Wünsche (von vorn) mit diesen Schritten erfüllt sind. */
	public record Plan(List<Schritt> schritte, int geschafft) {
	}

	/** Ein Wunsch: so viele von diesem Item sollen am Ende da sein. */
	public record Wunsch(Item item, int anzahl) {
	}

	private static Map<Item, List<CraftingRecipe>> alle = Map.of();

	/** Plant so viele Wünsche wie möglich (von vorn), mit dem, was im Inventar ist. */
	public static Plan planen(MinecraftServer server, Map<Item, Integer> inventar, List<Wunsch> wuensche) {
		return planen(rezepte(server), inventar, wuensche);
	}

	/** Alle Crafting-Rezepte vom eingebauten Server (nur auf dem Server-Thread aufrufen). */
	public static Map<Item, List<CraftingRecipe>> rezepte(MinecraftServer server) {
		return AutoCraften.rezepte(server.getRecipeManager());
	}

	/** Die normalen Minecraft-Rezepte aus den Spieldateien (für Mehrspieler-Server). */
	public static Map<Item, List<CraftingRecipe>> rezepteAusDateien(net.minecraft.core.HolderLookup.Provider reg) {
		return AutoCraften.rezepteAusDateien(reg);
	}

	/** Item zu einem Namen (nur Items mit Rezept), oder null. */
	public static Item finden(Map<Item, List<CraftingRecipe>> rezepte, String name) {
		List<Item> l = AutoCraften.kandidaten(name, rezepte);
		return l.isEmpty() ? null : l.get(0);
	}

	public static synchronized Plan planen(Map<Item, List<CraftingRecipe>> rezepte, Map<Item, Integer> inventar, List<Wunsch> wuensche) {
		alle = rezepte;
		Map<Item, Integer> inv = new HashMap<>(inventar);
		List<Schritt> schritte = new ArrayList<>();
		int geschafft = 0;
		for (Wunsch w : wuensche) {
			Map<Item, Integer> invVorher = new HashMap<>(inv);
			int schritteVorher = schritte.size();
			if (!beschaffen(w.item(), w.anzahl(), inv, schritte, 0)) {
				inv = invVorher;
				while (schritte.size() > schritteVorher) {
					schritte.remove(schritte.size() - 1);
				}
				break;
			}
			geschafft++;
		}
		zusammenlegen(schritte);
		return new Plan(schritte, geschafft);
	}

	/** Bretter für Werkbank, Stöcke und Spitzhacke in einem Schritt statt dreimal hintereinander. Nur, wenn dafür nichts vorher gecraftet wird. */
	private static void zusammenlegen(List<Schritt> l) {
		for (int i = 0; i < l.size(); i++) {
			for (int k = l.size() - 1; k > i; k--) {
				Schritt a = l.get(i), b = l.get(k);
				if (a.ergebnis() != b.ergebnis() || a.breite() != b.breite() || a.mal() + b.mal() > 16 || !a.felder().equals(b.felder())) {
					continue;
				}
				boolean gecraftet = false;
				for (Schritt vorher : l.subList(0, k)) {
					gecraftet |= b.felder().stream().anyMatch(o -> o.isPresent() && o.get().items().anyMatch(h -> h.value() == vorher.ergebnis()));
				}
				if (!gecraftet) {
					l.set(i, new Schritt(a.ergebnis(), a.mal() + b.mal(), a.breite(), a.hoehe(), a.felder(), a.werkbank()));
					l.remove(k);
				}
			}
		}
	}

	/** Gibt es überhaupt ein Rezept für dieses Item? */
	public static boolean craftbar(MinecraftServer server, Item item) {
		return AutoCraften.rezepte(server.getRecipeManager()).containsKey(item);
	}

	/** Item zu einem Namen wie "wooden_pickaxe", "Holzspitzhacke" oder "brot" (nur Items mit Rezept), oder null. */
	public static Item finden(MinecraftServer server, String name) {
		List<Item> l = AutoCraften.kandidaten(name, AutoCraften.rezepte(server.getRecipeManager()));
		return l.isEmpty() ? null : l.get(0);
	}

	/** Sorgt dafür, dass mindestens {@code n} Stück im (gedachten) Inventar sind. */
	private static boolean beschaffen(Item item, int n, Map<Item, Integer> inv, List<Schritt> schritte, int tiefe) {
		int fehlt = n - inv.getOrDefault(item, 0);
		if (fehlt <= 0) {
			return true;
		}
		List<CraftingRecipe> rezepte = alle.get(item);
		if (rezepte == null || tiefe > 4) {
			return false;
		}
		for (CraftingRecipe r : rezepte) {
			AutoCraften.Raster raster;
			int proCraft;
			try {
				raster = AutoCraften.raster(r);
				List<ItemStack> beispiel = new ArrayList<>();
				for (Optional<Ingredient> o : raster.felder()) {
					beispiel.add(o.flatMap(ing -> ing.items().findFirst()).map(h -> new ItemStack(h.value())).orElse(ItemStack.EMPTY));
				}
				proCraft = Math.max(1, r.assemble(CraftingInput.of(raster.breite(), raster.hoehe(), beispiel)).getCount());
			} catch (RuntimeException e) {
				continue;
			}
			int mal = (fehlt + proCraft - 1) / proCraft;
			if (mal > 64) {
				continue;
			}
			int belegt = 0;
			for (Optional<Ingredient> o : raster.felder()) {
				if (o.isPresent()) {
					belegt++;
				}
			}
			boolean werkbank = r instanceof ShapedRecipe ? raster.breite() > 2 || raster.hoehe() > 2 : belegt > 4;
			Map<Item, Integer> kopie = new HashMap<>(inv);
			int schritteVorher = schritte.size();
			boolean ok = true;
			if (werkbank && kopie.getOrDefault(Items.CRAFTING_TABLE, 0) <= 0 && item != Items.CRAFTING_TABLE) {
				ok = beschaffen(Items.CRAFTING_TABLE, 1, kopie, schritte, tiefe + 1);
			}
			// Jedes Feld braucht "mal" Stück. Gleiche Zutaten (dasselbe Ingredient) werden zusammen gerechnet.
			Map<Ingredient, Integer> bedarf = new IdentityHashMap<>();
			for (Optional<Ingredient> o : raster.felder()) {
				o.ifPresent(ing -> bedarf.merge(ing, mal, Integer::sum));
			}
			for (Map.Entry<Ingredient, Integer> e : bedarf.entrySet()) {
				if (!ok) {
					break;
				}
				ok = nehmen(e.getKey(), e.getValue(), kopie, schritte, tiefe);
			}
			if (ok) {
				kopie.merge(item, mal * proCraft, Integer::sum);
				schritte.add(new Schritt(item, mal, raster.breite(), raster.hoehe(), raster.felder(), werkbank));
				inv.clear();
				inv.putAll(kopie);
				return true;
			}
			while (schritte.size() > schritteVorher) {
				schritte.remove(schritte.size() - 1);
			}
		}
		return false;
	}

	/** Nimmt {@code n} passende Items aus dem gedachten Inventar, craftet sie notfalls vorher. */
	private static boolean nehmen(Ingredient ing, int n, Map<Item, Integer> inv, List<Schritt> schritte, int tiefe) {
		int rest = n;
		// Zuerst das, was schon da ist (größter Stapel zuerst)
		List<Item> da = new ArrayList<>();
		for (Map.Entry<Item, Integer> e : inv.entrySet()) {
			if (e.getValue() > 0 && ing.test(new ItemStack(e.getKey()))) {
				da.add(e.getKey());
			}
		}
		da.sort((a, b) -> inv.get(b) - inv.get(a));
		for (Item i : da) {
			int nimm = Math.min(rest, inv.get(i));
			inv.merge(i, -nimm, Integer::sum);
			rest -= nimm;
			if (rest <= 0) {
				return true;
			}
		}
		// Sonst craften: erst Sorten probieren, von denen schon etwas da ist (z. B. Birkenbretter aus Birkenstämmen)
		List<Item> moeglich = new ArrayList<>();
		ing.items().map(Holder::value).forEach(moeglich::add);
		for (Item i : moeglich) {
			if (!alle.containsKey(i)) {
				continue;
			}
			Map<Item, Integer> kopie = new HashMap<>(inv);
			int schritteVorher = schritte.size();
			if (beschaffen(i, rest, kopie, schritte, tiefe + 1)) {
				kopie.merge(i, -rest, Integer::sum);
				inv.clear();
				inv.putAll(kopie);
				return true;
			}
			while (schritte.size() > schritteVorher) {
				schritte.remove(schritte.size() - 1);
			}
		}
		return false;
	}
}
