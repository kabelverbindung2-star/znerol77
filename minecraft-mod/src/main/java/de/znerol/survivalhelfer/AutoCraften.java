package de.znerol.survivalhelfer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/**
 * Craftet Items direkt aus dem Inventar (ohne Werkbank), nur in der eigenen Welt.
 * Läuft auf dem Server-Thread der eigenen Welt. Nimmt nur Zutaten, die wirklich da sind,
 * und lässt verzauberte oder umbenannte Items in Ruhe.
 */
public final class AutoCraften {
	/** Höchstens so viele Items auf einmal. */
	public static final int MAX_ANZAHL = 640;

	private static RecipeManager geladenFuer;
	private static Map<Item, List<CraftingRecipe>> rezepte = Map.of();

	private AutoCraften() {
	}

	/** Ergebnis für Chat und KI. {@code anzahl} = wie viele Items gecraftet wurden. */
	public record Ergebnis(int anzahl, String text) {
	}

	/** Auf dem Server-Thread aufrufen. */
	public static Ergebnis craften(MinecraftServer server, UUID spielerId, String wunsch, int anzahl) {
		if (server.isDedicatedServer()) {
			return new Ergebnis(0, "Geht nur in deiner eigenen Welt.");
		}
		ServerPlayer spieler = server.getPlayerList().getPlayer(spielerId);
		if (spieler == null) {
			return new Ergebnis(0, "Spieler nicht gefunden.");
		}
		int gewollt = Math.max(1, Math.min(MAX_ANZAHL, anzahl));
		Map<Item, List<CraftingRecipe>> alle = rezepte(server.getRecipeManager());
		List<Item> ziele = kandidaten(wunsch, alle);
		if (ziele.isEmpty()) {
			return new Ergebnis(0, "Kein craftbares Item gefunden zu „" + wunsch + "“.");
		}
		List<CraftingRecipe> moeglich = new ArrayList<>();
		for (Item ziel : ziele) {
			moeglich.addAll(alle.get(ziel));
		}

		int gemacht = 0;
		Item gemachtesItem = null;
		while (gemacht < gewollt) {
			ItemStack neu = ItemStack.EMPTY;
			for (int i = 0; i < moeglich.size(); i++) {
				neu = einmal(spieler, moeglich.get(i));
				if (!neu.isEmpty()) {
					// Das gleiche Rezept zuerst weiter benutzen (z. B. immer das gleiche Bett)
					moeglich.add(0, moeglich.remove(i));
					break;
				}
			}
			if (neu.isEmpty()) {
				break;
			}
			gemacht += neu.getCount();
			gemachtesItem = neu.getItem();
		}

		if (gemacht == 0) {
			// Das Rezept zeigen, bei dem am wenigsten fehlt
			Fehlt beste = null;
			Item besteItem = null;
			for (Item ziel : ziele) {
				for (CraftingRecipe r : alle.get(ziel)) {
					Fehlt f = fehlt(spieler, r);
					if (beste == null || f.stueck < beste.stueck) {
						beste = f;
						besteItem = ziel;
					}
				}
			}
			return new Ergebnis(0, "Für " + name(besteItem) + " fehlt: " + beste.text + ".");
		}
		String text = "Gecraftet: " + gemacht + "× " + name(gemachtesItem) + ".";
		if (gemacht < gewollt) {
			text += " Mehr ging nicht, die Zutaten sind alle.";
		}
		return new Ergebnis(gemacht, text);
	}

	// ---------------------------------------------------------------- Rezepte und Items finden

	static synchronized Map<Item, List<CraftingRecipe>> rezepte(RecipeManager manager) {
		if (manager == geladenFuer) {
			return rezepte;
		}
		List<net.minecraft.world.item.crafting.Recipe<?>> liste = new ArrayList<>();
		for (RecipeHolder<?> holder : manager.getRecipes()) {
			liste.add(holder.value());
		}
		rezepte = karte(liste);
		geladenFuer = manager;
		return rezepte;
	}

	private static Object dateienFuer;
	private static Map<Item, List<CraftingRecipe>> dateiRezepte = Map.of();

	/**
	 * Rezepte ohne eingebauten Server (z. B. auf einem Mehrspieler-Server): die normalen Minecraft-Rezepte aus den
	 * Spieldateien. Eigene Rezepte des Servers kennt der Bot dann nicht.
	 */
	public static synchronized Map<Item, List<CraftingRecipe>> rezepteAusDateien(net.minecraft.core.HolderLookup.Provider reg) {
		if (reg == dateienFuer) {
			return dateiRezepte;
		}
		List<net.minecraft.world.item.crafting.Recipe<?>> liste = new ArrayList<>();
		var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, reg);
		java.nio.file.Path ordner = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("minecraft")
				.flatMap(m -> m.findPath("data/minecraft/recipe")).orElse(null);
		if (ordner != null) {
			try (java.util.stream.Stream<java.nio.file.Path> st = java.nio.file.Files.walk(ordner)) {
				for (java.nio.file.Path f : (Iterable<java.nio.file.Path>) st::iterator) {
					if (!f.toString().endsWith(".json")) {
						continue;
					}
					try {
						com.google.gson.JsonElement j = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(f));
						net.minecraft.world.item.crafting.Recipe.CODEC.parse(ops, j).result().ifPresent(liste::add);
					} catch (RuntimeException | java.io.IOException e) {
						// kaputtes oder unbekanntes Rezept: überspringen
					}
				}
			} catch (java.io.IOException e) {
				SurvivalHelfer.LOGGER.warn("Konnte Rezepte nicht lesen", e);
			}
		}
		dateiRezepte = karte(liste);
		dateienFuer = reg;
		return dateiRezepte;
	}

	private static Map<Item, List<CraftingRecipe>> karte(List<net.minecraft.world.item.crafting.Recipe<?>> liste) {
		Map<Item, List<CraftingRecipe>> karte = new IdentityHashMap<>();
		for (net.minecraft.world.item.crafting.Recipe<?> wert : liste) {
			if (!(wert instanceof CraftingRecipe r) || !(r instanceof ShapedRecipe || r instanceof ShapelessRecipe)) {
				continue;
			}
			try {
				Raster raster = raster(r);
				List<ItemStack> beispiel = new ArrayList<>();
				for (Optional<Ingredient> o : raster.felder) {
					beispiel.add(o.flatMap(ing -> ing.items().findFirst()).map(h -> new ItemStack(h.value())).orElse(ItemStack.EMPTY));
				}
				ItemStack ergebnis = r.assemble(CraftingInput.of(raster.breite, raster.hoehe, beispiel));
				if (!ergebnis.isEmpty()) {
					karte.computeIfAbsent(ergebnis.getItem(), k -> new ArrayList<>()).add(r);
				}
			} catch (RuntimeException e) {
				// Rezept ohne festes Ergebnis: überspringen
			}
		}
		return karte;
	}

	/** Passende Items zu einem Wort wie "iron_block", "Eisenblock", "bed" oder "Betten". */
	static List<Item> kandidaten(String wunsch, Map<Item, List<CraftingRecipe>> alle) {
		String w = wunsch.toLowerCase(Locale.ROOT).strip().replace("minecraft:", "");
		Set<String> varianten = new LinkedHashSet<>();
		varianten.add(w);
		varianten.add(w.replace(' ', '_'));
		varianten.add(w.replace("_", " "));
		for (String ende : new String[] {"en", "n", "e", "s"}) {
			if (w.length() > ende.length() + 2 && w.endsWith(ende)) {
				varianten.add(w.substring(0, w.length() - ende.length()));
			}
		}
		// Stufen: genau gleich → Wortteil → irgendwo enthalten. Die erste Stufe mit Treffern gewinnt.
		List<Item> genau = new ArrayList<>();
		List<Item> wortteil = new ArrayList<>();
		List<Item> enthalten = new ArrayList<>();
		for (Item item : alle.keySet()) {
			String id = BuiltInRegistries.ITEM.getKey(item).getPath();
			String name = name(item).toLowerCase(Locale.ROOT);
			boolean g = false;
			boolean t = false;
			boolean e = false;
			for (String v : varianten) {
				String unterstrich = v.replace(' ', '_');
				if (id.equals(unterstrich) || name.equals(v)) {
					g = true;
				} else if (id.startsWith(unterstrich + "_") || id.endsWith("_" + unterstrich)
						|| name.startsWith(v + " ") || name.endsWith(" " + v)) {
					t = true;
				} else if (v.length() >= 3 && (id.contains(unterstrich) || name.contains(v))) {
					e = true;
				}
			}
			if (g) {
				genau.add(item);
			} else if (t) {
				wortteil.add(item);
			} else if (e) {
				enthalten.add(item);
			}
		}
		List<Item> liste = !genau.isEmpty() ? genau : !wortteil.isEmpty() ? wortteil : enthalten;
		liste.sort((a, b) -> BuiltInRegistries.ITEM.getKey(a).getPath().compareTo(BuiltInRegistries.ITEM.getKey(b).getPath()));
		return liste.size() > 32 ? liste.subList(0, 32) : liste;
	}

	public static String name(Item item) {
		return item.getDefaultInstance().getHoverName().getString();
	}

	// ---------------------------------------------------------------- Einmal craften

	record Raster(int breite, int hoehe, List<Optional<Ingredient>> felder) {
	}

	static Raster raster(CraftingRecipe r) {
		if (r instanceof ShapedRecipe s) {
			return new Raster(s.getWidth(), s.getHeight(), s.getIngredients());
		}
		List<Optional<Ingredient>> felder = new ArrayList<>();
		for (Ingredient i : r.placementInfo().ingredients()) {
			felder.add(Optional.of(i));
		}
		int hoehe = Math.max(1, (felder.size() + 2) / 3);
		while (felder.size() < 3 * hoehe) {
			felder.add(Optional.empty());
		}
		return new Raster(3, hoehe, felder);
	}

	/** Darf dieses Item als Zutat benutzt werden? Verzauberte und umbenannte Sachen nicht. */
	private static boolean nutzbar(ItemStack stack) {
		return !stack.isEmpty() && !stack.isEnchanted() && !stack.has(DataComponents.CUSTOM_NAME);
	}

	/** Craftet einmal. Gibt das Ergebnis zurück, oder EMPTY wenn Zutaten fehlen. */
	private static ItemStack einmal(ServerPlayer spieler, CraftingRecipe r) {
		Inventory inv = spieler.getInventory();
		NonNullList<ItemStack> slots = inv.getNonEquipmentItems();
		int[] rest = new int[slots.size()];
		Map<Item, Integer> gesamt = new IdentityHashMap<>();
		for (int i = 0; i < slots.size(); i++) {
			ItemStack s = slots.get(i);
			if (nutzbar(s)) {
				rest[i] = s.getCount();
				gesamt.merge(s.getItem(), s.getCount(), Integer::sum);
			}
		}
		Raster raster = raster(r);
		List<ItemStack> eingabe = new ArrayList<>();
		List<Integer> genommen = new ArrayList<>();
		Map<Ingredient, Item> schonBenutzt = new HashMap<>();
		for (Optional<Ingredient> o : raster.felder) {
			if (o.isEmpty()) {
				eingabe.add(ItemStack.EMPTY);
				continue;
			}
			Ingredient ing = o.get();
			Item gleich = schonBenutzt.get(ing);
			int beste = -1;
			for (int i = 0; i < slots.size(); i++) {
				ItemStack s = slots.get(i);
				if (rest[i] <= 0 || !ing.test(s)) {
					continue;
				}
				if (gleich != null && s.is(gleich)) {
					beste = i;
					break;
				}
				if (beste < 0 || gesamt.get(s.getItem()) > gesamt.get(slots.get(beste).getItem())) {
					beste = i;
				}
			}
			if (beste < 0) {
				return ItemStack.EMPTY;
			}
			rest[beste]--;
			genommen.add(beste);
			eingabe.add(slots.get(beste).copyWithCount(1));
			schonBenutzt.putIfAbsent(ing, slots.get(beste).getItem());
		}
		CraftingInput input = CraftingInput.of(raster.breite, raster.hoehe, eingabe);
		if (!r.matches(input, spieler.level())) {
			return ItemStack.EMPTY;
		}
		ItemStack ergebnis = r.assemble(input);
		if (ergebnis.isEmpty()) {
			return ItemStack.EMPTY;
		}
		NonNullList<ItemStack> reste = r.getRemainingItems(input);
		for (int slot : genommen) {
			inv.removeItem(slot, 1);
		}
		inv.placeItemBackInInventory(ergebnis.copy());
		for (ItemStack rest2 : reste) {
			if (!rest2.isEmpty()) {
				inv.placeItemBackInInventory(rest2.copy());
			}
		}
		inv.setChanged();
		return ergebnis;
	}

	private record Fehlt(int stueck, String text) {
	}

	/** Was für ein Rezept fehlt, z. B. "Eisenbarren (9 nötig, du hast 4)". */
	private static Fehlt fehlt(ServerPlayer spieler, CraftingRecipe r) {
		int stueck = 0;
		Map<Ingredient, Integer> noetig = new LinkedHashMap<>();
		for (Optional<Ingredient> o : raster(r).felder) {
			o.ifPresent(i -> noetig.merge(i, 1, Integer::sum));
		}
		List<String> teile = new ArrayList<>();
		for (Map.Entry<Ingredient, Integer> e : noetig.entrySet()) {
			int da = 0;
			for (ItemStack s : spieler.getInventory().getNonEquipmentItems()) {
				if (nutzbar(s) && e.getKey().test(s)) {
					da += s.getCount();
				}
			}
			if (da < e.getValue()) {
				stueck += e.getValue() - da;
				List<Item> moeglich = e.getKey().items().map(h -> h.value()).toList();
				String name = moeglich.isEmpty() ? "?" : name(moeglich.get(0)) + (moeglich.size() > 1 ? " (oder ähnlich)" : "");
				teile.add(name + " (" + e.getValue() + " nötig, du hast " + da + ")");
			}
		}
		return new Fehlt(stueck, teile.isEmpty() ? "nichts erkennbar, vielleicht ist das Inventar voll" : String.join(", ", teile));
	}
}
