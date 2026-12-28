package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Beim Durchspielen: die Kiste einer Portal-Ruine mitnehmen, die er unterwegs gesehen hat. Darin liegen Obsidian, Feuerzeug,
 * Feuerstein, Gold und oft Goldstiefel. Nur in der eigenen Einzelspieler-Welt und nur Kisten, neben denen die Ruine steht:
 * Kisten von Spielern lässt er immer in Ruhe.
 */
final class Beute extends Durchspielen.Basis {
	/** Ein Block jeder Ruine, die er gesehen hat, und die, bei denen er schon war. */
	private static final Set<BlockPos> RUINEN = new HashSet<>();
	private static final Set<BlockPos> ERLEDIGT = new HashSet<>();
	/** Hier war es keine Ruine: nicht bei jedem Blick neu nachsehen. */
	private static final Set<Long> NEIN = new HashSet<>();

	private final BlockPos ruine;
	private BlockPos ort;
	private int versuche, pause, geholt, offen;

	Beute(BlockPos ruine) {
		this.ruine = ruine;
		was = "holt die Kiste aus der Portal-Ruine";
	}

	static void vergessen() {
		RUINEN.clear();
		ERLEDIGT.clear();
		NEIN.clear();
	}

	/** Er sieht einen Block, wie es ihn in der Oberwelt fast nur an Portal-Ruinen gibt. */
	static void gesehen(ClientLevel level, BlockPos b) {
		if (!Durchspielen.an || RUINEN.size() > 40 || NEIN.contains(BlockPos.asLong(b.getX() >> 3, b.getY() >> 3, b.getZ() >> 3)) || nah(RUINEN, b) || nah(ERLEDIGT, b) || level.dimension() != Level.OVERWORLD
				|| !Minecraft.getInstance().hasSingleplayerServer()) {
			return;
		}
		if (ruine(level, b)) {
			RUINEN.add(b);
			if (Boolean.getBoolean("holbot.debug")) {
				de.znerol.survivalhelfer.SurvivalHelfer.LOGGER.info("BEUTE gesehen {}", b.toShortString());
			}
		} else {
			if (NEIN.size() > 5000) {
				NEIN.clear();
			}
			NEIN.add(BlockPos.asLong(b.getX() >> 3, b.getY() >> 3, b.getZ() >> 3));
		}
	}

	private static boolean nah(Set<BlockPos> da, BlockPos b) {
		for (BlockPos x : da) {
			if (x.closerThan(b, 24)) {
				return true;
			}
		}
		return false;
	}

	/** Bei der Ruine: die Kiste, wenn sie nicht zugeschüttet ist. */
	private BlockPos kiste(ClientLevel level) {
		for (BlockPos b : BlockPos.betweenClosed(ruine.offset(-13, -8, -13), ruine.offset(13, 10, 13))) {
			if (level.getBlockState(b).is(Blocks.CHEST) && level.getBlockState(b.above()).getCollisionShape(level, b.above()).isEmpty()) {
				return b.immutable();
			}
		}
		return null;
	}

	private String aufgeben(String text) {
		Reise.stopp();
		ERLEDIGT.add(ruine);
		RUINEN.remove(ruine);
		return text;
	}

	private static boolean ruine(ClientLevel level, BlockPos k) {
		int obsidian = 0, nether = 0;
		boolean weinend = false;
		for (BlockPos b : BlockPos.betweenClosed(k.offset(-9, -6, -9), k.offset(9, 9, 9))) {
			BlockState s = level.getBlockState(b);
			if (s.is(Blocks.NETHER_PORTAL)) {
				return false; // ein Portal, das jemand benutzt
			}
			weinend |= s.is(Blocks.CRYING_OBSIDIAN);
			obsidian += s.is(Blocks.OBSIDIAN) || s.is(Blocks.CRYING_OBSIDIAN) ? 1 : 0;
			nether += s.is(Blocks.NETHERRACK) || s.is(Blocks.MAGMA_BLOCK) ? 1 : 0;
		}
		return weinend && obsidian >= 3 && nether >= 5;
	}

	/** Die nächste Kiste, für die sich der Umweg lohnt. null = keine. */
	static BlockPos naechste(LocalPlayer p) {
		if (p.level().dimension() != Level.OVERWORLD || p.getHealth() < 10 || RUINEN.isEmpty()) {
			return null;
		}
		BlockPos beste = null;
		double best = 130;
		for (BlockPos b : RUINEN) {
			double d = Math.hypot(b.getX() - p.getX(), b.getZ() - p.getZ()) + 2.5 * Math.abs(b.getY() - p.getY());
			if (d < best) {
				best = d;
				beste = b;
			}
		}
		return beste;
	}

	@Override
	public String tick(Minecraft mc, LocalPlayer p, ClientLevel level) {
		ticks++;
		if (pause > 0) {
			pause--;
			return null;
		}
		if (p.containerMenu instanceof ChestMenu menu && HolBot.behaelterOffen(mc)) {
			return leeren(mc, p, menu);
		}
		if (offen > 0) { // das Fenster ist wieder zu
			return ende(mc, p);
		}
		if (ort == null) {
			if (ticks > 20 * 90) {
				return aufgeben("!Zu der Portal-Ruine komme ich nicht.");
			}
			if (p.blockPosition().closerThan(ruine, 9)) {
				ort = kiste(level);
				versuche = 0;
				Reise.stopp();
				return ort == null ? aufgeben("Bei der Portal-Ruine ist keine Kiste zu sehen.") : null;
			}
			if (!Reise.unterwegs()) {
				Reise.zu(ruine, 5);
			}
			if (Reise.tick(mc, p) == Reise.Stand.KEIN_WEG) {
				versuche++;
				pause = 10;
				if (versuche > 4) {
					return aufgeben("!Zu der Portal-Ruine komme ich nicht.");
				}
			}
			return null;
		}
		if (!level.isLoaded(ort) ? ticks > 20 * 90 : !level.getBlockState(ort).is(Blocks.CHEST) || ticks > 20 * 90 || versuche > 5) {
			return aufgeben("!An die Kiste der Ruine komme ich nicht.");
		}
		Vec3 punkt = p.getEyePosition().distanceTo(Vec3.atCenterOf(ort)) < 4.2 ? Sicht.sichtPunkt(level, p, ort) : null;
		if (punkt == null) {
			if (!Reise.unterwegs()) {
				Reise.zu(ort, 2.5);
			}
			Reise.Stand s = Reise.tick(mc, p);
			if (s == Reise.Stand.KEIN_WEG || s != Reise.Stand.LAEUFT && p.getEyePosition().distanceTo(Vec3.atCenterOf(ort)) < 4.2) {
				versuche++;
				pause = 10;
			}
			return null;
		}
		Reise.stopp();
		HolBot.tastenLos(mc);
		boolean drauf = Mensch.schauen(p, punkt, 22F);
		BlockHitResult h = Sicht.fadenkreuz(p);
		if (drauf && h != null && h.getBlockPos().equals(ort) && Werkbank.darfKlicken(mc, p)) {
			mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h);
			p.swing(InteractionHand.MAIN_HAND);
			pause = Mensch.ticks(8, 14);
			versuche++;
		}
		return null;
	}

	private String leeren(Minecraft mc, LocalPlayer p, ChestMenu menu) {
		if (offen++ == 0) {
			pause = Mensch.ticks(5, 10);
			return null;
		}
		boolean platz = p.getInventory().getFreeSlot() >= 0;
		List<Integer> gut = new ArrayList<>();
		for (int i = 0; i < menu.getRowCount() * 9; i++) {
			if (brauchbar(p, menu.slots.get(i).getItem())) {
				gut.add(i);
			}
		}
		if (gut.isEmpty() || !platz || offen > 60) {
			p.closeContainer();
			pause = 4;
			return null;
		}
		mc.gameMode.handleContainerInput(menu.containerId, gut.get(0), 0, ContainerInput.QUICK_MOVE, p);
		geholt++;
		pause = Mensch.ticks(2, 5);
		return null;
	}

	/** Was beim Durchspielen hilft. */
	private static boolean brauchbar(LocalPlayer p, ItemStack s) {
		if (s.isEmpty()) {
			return false;
		}
		return s.is(Items.OBSIDIAN) || s.is(Items.FLINT) || s.is(Items.FLINT_AND_STEEL) || s.is(Items.FIRE_CHARGE) || s.is(Items.IRON_NUGGET) || s.is(Items.IRON_INGOT)
				|| s.is(Items.GOLD_INGOT) || s.is(Items.GOLD_NUGGET) || s.is(Items.GOLD_BLOCK) || s.is(Items.GOLDEN_BOOTS) || s.is(Items.GOLDEN_HELMET) || s.is(Items.GOLDEN_CHESTPLATE)
				|| s.is(Items.GOLDEN_LEGGINGS) || s.is(Items.GOLDEN_SWORD) && HolBot.stufe(p, "_sword") < 1 || s.is(ItemTags.LOGS) || s.has(DataComponents.FOOD) && !s.is(Items.GLISTERING_MELON_SLICE);
	}

	private String ende(Minecraft mc, LocalPlayer p) {
		return aufgeben(geholt == 0 ? "In der Kiste der Ruine war nichts für mich." : "Kiste der Portal-Ruine geleert (" + geholt + " Sachen).");
	}

	@Override
	public void unterbrochen() {
		super.unterbrochen();
		Reise.stopp();
	}
}
