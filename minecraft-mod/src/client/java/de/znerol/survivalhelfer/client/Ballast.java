package de.znerol.survivalhelfer.client;

import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Aufräumen unterwegs: Wird das Inventar voll, wirft der Hol-Bot Kram weg (Granit, Kies, Blumen, schlechtere Werkzeuge …),
 * damit beim Craften und Sammeln nichts verloren geht. Verzaubertes und Benanntes fasst er nie an.
 */
final class Ballast {
	private Ballast() {
	}

	/** Braucht er nie. */
	private static final Set<String> MUELL = Set.of("poisonous_potato", "rotten_flesh", "spider_eye", "pufferfish", "beetroot_seeds",
			"melon_seeds", "pumpkin_seeds", "crimson_roots", "warped_roots", "nether_sprouts", "crimson_fungus", "warped_fungus",
			"glow_ink_sac", "ink_sac", "sand", "red_sand", "calcite", "dripstone_block", "pointed_dripstone", "raw_copper", "copper_ingot",
			"soul_sand", "soul_soil", "magma_block", "basalt", "smooth_basalt", "clay_ball", "snowball", "egg", "blue_egg", "brown_egg",
			"end_stone", "stone_bricks", "cracked_stone_bricks", "mossy_stone_bricks", "mossy_cobblestone", "sandstone", "terracotta",
			"moss_block", "moss_carpet", "leaf_litter", "short_grass", "fern", "dead_bush", "kelp", "seagrass", "lily_pad", "vine",
			"glow_lichen", "sugar_cane", "cactus", "bamboo", "ominous_bottle", "nautilus_shell", "amethyst_shard", "amethyst_block", "glass_bottle",
			"nether_bricks", "nether_brick_fence", "wither_skeleton_skull", "ghast_tear", "gold_nugget", "copper_nugget", "resin_clump",
			"cinnabar", "sulfur", "potent_sulfur", "firefly_bush", "bush", "wildflowers", "pink_petals", "dandelion", "poppy", "cornflower", "azure_bluet", "oxeye_daisy");
	/** Braucht er für "!haus" (Fenster, Feld, Zaubertisch). */
	private static final Set<String> FUERS_HAUS = Set.of("leather", "lapis_lazuli", "wheat_seeds", "sugar_cane", "paper", "book", "sand", "glass");
	/** Nur, wenn es wirklich eng wird. */
	private static final Set<String> NOTFALLS = Set.of("leather", "rabbit_hide", "redstone", "quartz", "gunpowder", "bone", "lapis_lazuli",
			"feather", "wheat_seeds", "glowstone_dust", "slime_ball", "phantom_membrane", "honeycomb", "cobweb", "crossbow", "rail",
			"saddle", "name_tag", "bone_meal", "prismarine_shard", "prismarine_crystals", "wheat");
	private static final Set<String> ERSTE_STEINE = Set.of("granite", "diorite", "andesite", "tuff", "dirt", "blackstone", "netherrack");

	private static boolean laeuft;
	private static int pause;
	private static int ticks;

	static boolean laeuft() {
		return laeuft;
	}

	/** Passt das noch ins Inventar (freier Platz oder ein Stapel zum Auffüllen)? */
	static boolean platzFuer(LocalPlayer p, ItemStack neu) {
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (s.isEmpty() || ItemStack.isSameItemSameComponents(s, neu) && s.getCount() + neu.getCount() <= s.getMaxStackSize()) {
				return true;
			}
		}
		return false;
	}

	static int frei(LocalPlayer p) {
		int n = 0;
		for (int i = 0; i < 36; i++) {
			if (p.getInventory().getItem(i).isEmpty()) {
				n++;
			}
		}
		return n;
	}

	static boolean noetig(LocalPlayer p) {
		return frei(p) < 3 && p.level().getGameTime() > ruheBis && naechster(p) >= 0 && !Float.isNaN(wurfRichtung(p));
	}

	/** Danach eine Weile Ruhe, damit er nicht ständig dasselbe wegwirft und wieder aufhebt. */
	private static long ruheBis;

	/** Wohin werfen? Am liebsten hinter sich, mindestens 3 Blöcke frei. NaN = überall Wand (enger Schacht). */
	private static float wurfRichtung(LocalPlayer p) {
		steil = false;
		for (int w : new int[] {180, 135, -135, 90, -90, 45, -45, 0}) {
			net.minecraft.world.phys.Vec3 r = net.minecraft.world.phys.Vec3.directionFromRotation(0, p.getYRot() + w);
			boolean frei = true;
			for (int i = 1; i <= 3 && frei; i++) {
				frei = HolBot.frei(p.level(), net.minecraft.core.BlockPos.containing(p.getEyePosition().add(r.scale(i))));
			}
			if (frei) {
				return p.getYRot() + w;
			}
		}
		// Ganz voll und ringsum Wand: auf der Treppe schräg nach hinten oben
		if (frei(p) == 0) {
			for (int w : new int[] {180, 90, -90, 0}) {
				net.minecraft.world.phys.Vec3 r = net.minecraft.world.phys.Vec3.directionFromRotation(0, p.getYRot() + w);
				var auge = p.getEyePosition();
				if (HolBot.frei(p.level(), net.minecraft.core.BlockPos.containing(auge.add(r))) && HolBot.frei(p.level(), net.minecraft.core.BlockPos.containing(auge.add(r.scale(2)).add(0, 1, 0)))) {
					steil = true;
					return p.getYRot() + w;
				}
			}
		}
		return Float.NaN;
	}

	private static boolean steil;

	/** Fast voll und etwas Unnützes dabei: vor dem Craften aufräumen, sonst findet er keinen Platz zum Ablegen. */
	static boolean vorherAufraeumen(LocalPlayer p) {
		return frei(p) < 2 && naechster(p) >= 0 && kannWerfen(p);
	}

	/** Ist irgendwo Platz zum Wegwerfen, ohne dass es zurückprallt? */
	static boolean kannWerfen(LocalPlayer p) {
		return !Float.isNaN(wurfRichtung(p));
	}

	/** Inventar-Platz mit dem unnützesten Stapel, -1 = nichts übrig. */
	static int naechster(LocalPlayer p) {
		int beste = -1, wert = 0;
		int steine = Griff.zaehlen(p, Werkbank::bauBlock);
		for (int i = 0; i < 36; i++) {
			int w = last(p, p.getInventory().getItem(i), steine);
			if (w > wert) {
				wert = w;
				beste = i;
			}
		}
		return beste;
	}

	/** Lohnt sich Aufheben nicht? */
	static boolean kram(LocalPlayer p, ItemStack s) {
		return last(p, s, Griff.zaehlen(p, Werkbank::bauBlock) + s.getCount()) > 0;
	}

	/** 0 = behalten, sonst: je höher, desto eher weg. */
	private static int last(LocalPlayer p, ItemStack s, int steine) {
		if (s.isEmpty() || s.isEnchanted() || s.has(DataComponents.CUSTOM_NAME)) {
			return 0;
		}
		if (Stash.behalten(s)) {
			return 0;
		}
		String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		if (Haus.an && (FUERS_HAUS.contains(id) || id.endsWith("_wool") && Haus.wolleNoetig() || id.endsWith("_bed"))) {
			return 0;
		}
		if (Durchspielen.an && Durchspielen.netherit == 0 && (id.equals("snowball") || id.equals("feather")) && s.getCount() > 1) {
			return 0; // zum Schießen auf Lohen
		}
		if (MUELL.contains(id) && !(Werkbank.bauBlock(s) && steine - s.getCount() < 32) || id.endsWith("_banner") || id.endsWith("_sapling") && s.getCount() < 3 || id.endsWith("_tulip")) {
			return 100;
		}
		for (String art : new String[] {"_sword", "_pickaxe", "_axe", "_shovel", "_hoe", "_helmet", "_chestplate", "_leggings", "_boots"}) {
			if (id.endsWith(art)) {
				if (id.equals("golden_boots")) {
					return 0; // die braucht er im Nether
				}
				int besser = 0, gleich = 0;
				for (int i = 0; i < 41; i++) {
					ItemStack x = p.getInventory().getItem(i);
					if (x != s && !x.isEmpty() && BuiltInRegistries.ITEM.getKey(x.getItem()).getPath().endsWith(art)) {
						if (Werkbank.stufe(x) > Werkbank.stufe(s)) {
							besser++;
						} else if (Werkbank.stufe(x) == Werkbank.stufe(s)) {
							gleich++;
						}
					}
				}
				if (art.equals("_pickaxe") && Werkbank.stufe(s) == 2) {
					return gleich > 3 ? 40 : 0; // die aus Stein schonen die gute
				}
				return besser > 0 ? 90 : gleich > 1 ? 40 : 0;
			}
		}
		if (Werkbank.bauBlock(s)) {
			int rest = steine - s.getCount();
			return ERSTE_STEINE.contains(id) && rest >= 128 ? 80 : (id.endsWith("terracotta") || id.endsWith("sandstone")) && rest >= 32 ? 85 : rest >= 192 ? 60 : 0;
		}
		if (s.is(Items.GRAVEL)) {
			return Griff.zaehlen(p, x -> x.is(Items.FLINT)) > 0 ? 70 : 0;
		}
		if (NOTFALLS.contains(id)) {
			return 10;
		}
		return 0;
	}

	static void starten(Minecraft mc, LocalPlayer p) {
		laeuft = true;
		ticks = 0;
		pause = 0;
		HolBot.tastenLos(mc);
		Sicht.loslassen(mc);
	}

	static void abbrechen(Minecraft mc) {
		if (laeuft) {
			laeuft = false;
			if (mc.gui.screen() instanceof InventoryScreen) {
				mc.player.closeContainer();
			}
		}
	}

	/** Ein Tick; läuft, bis {@link #laeuft()} wieder false ist. */
	static void tick(Minecraft mc, LocalPlayer p) {
		HolBot.tastenLos(mc);
		if (!HolBot.platzFuerFenster(mc)) {
			return; // du schreibst gerade im Chat
		}
		ticks++;
		if (mc.gui.screen() == null) {
			if (ticks == 1) {
				richtung = wurfRichtung(p); // hinter sich werfen, sonst sammelt er es gleich wieder ein
				if (Float.isNaN(richtung)) {
					richtung = p.getYRot() + 180F;
				}
			}
			if (ticks < 25 && !Mensch.drehen(p, richtung, steil ? -35F : 15F, 24F)) {
				return;
			}
			mc.setScreenAndShow(new InventoryScreen(p));
			pause = Mensch.ticks(4, 9);
			return;
		}
		if (pause-- > 0) {
			return;
		}
		var menu = p.containerMenu;
		int i = naechster(p);
		if (!(mc.gui.screen() instanceof InventoryScreen) || i < 0 || frei(p) >= 7 || ticks > 400) {
			abbrechen(mc);
			laeuft = false;
			ruheBis = p.level().getGameTime() + 20 * 45;
			return;
		}
		for (Slot s : menu.slots) {
			if (s.container == p.getInventory() && s.getContainerSlot() == i) {
				mc.gameMode.handleContainerInput(menu.containerId, s.index, 1, ContainerInput.THROW, p);
				break;
			}
		}
		pause = Mensch.ticks(3, 7);
	}

	private static float richtung;
}
