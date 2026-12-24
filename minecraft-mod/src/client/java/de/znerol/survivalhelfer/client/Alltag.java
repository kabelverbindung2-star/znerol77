package de.znerol.survivalhelfer.client;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import com.mojang.blaze3d.platform.InputConstants;
import de.znerol.survivalhelfer.HelferState;
import de.znerol.survivalhelfer.client.mixin.FishingHookAccessor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Hilfen für den Alltag: Auto-Rüstung, Truhen-Leerer, Nachfüllen, Auto-Angeln, Auto-Ernte, Ader-Abbau, Inventar-Laufen,
 * Schnell-Perle, Elytra-Wechsel. Nur wo die Mod erlaubt ist (Erlaubt.hier).
 */
public final class Alltag {
	/** Truhen-Leerer: Ticks zwischen zwei Items. */
	public static final Einstellungen.Zahl TRUHE_TEMPO = new Einstellungen.Zahl("truhe_tempo", 1, 10, 2);
	public static final Einstellungen.Zahl TRUHE_ZU = new Einstellungen.Zahl("truhe_zu", 0, 1, 1);
	/** Ader-Abbau: so viele Blöcke höchstens, und ob auch Baumstämme. */
	public static final Einstellungen.Zahl ADER_MAX = new Einstellungen.Zahl("ader_max", 4, 64, 32);
	public static final Einstellungen.Zahl ADER_BAUM = new Einstellungen.Zahl("ader_baum", 0, 1, 1);

	private static final EquipmentSlot[] TEILE = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private Alltag() {
	}

	static void registrieren() {
		ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) ->
				Fangnetz.sicher("Ader-Abbau", () -> aderSuchen(Minecraft.getInstance(), pos, state)));
		ClientTickEvents.START_CLIENT_TICK.register(Fangnetz.anfang("Alltag", Alltag::tick));
	}

	private static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.gameMode == null || mc.level == null || !Erlaubt.hier(mc) || p.isSpectator() || !p.isAlive()) {
			vergessen();
			return;
		}
		invLaufen(mc);
		if (HolBot.aktiv()) {
			vergessen();
			return;
		}
		if (HelferState.truhenLeerer) {
			truhe(mc, p);
		}
		if (HelferState.nachfuellen) {
			nachfuellen(mc, p);
		}
		if (HelferState.autoRuestung && p.tickCount % 5 == 0) {
			ruestung(mc, p);
		}
		if (HelferState.autoAngeln) {
			angeln(mc, p);
		}
		if (HelferState.autoErnte) {
			ernten(mc, p);
		} else {
			PFLANZEN.clear();
		}
		if (HelferState.ankerHelfer) {
			anker(mc, p);
		}
		ader(mc, p);
	}

	private static void vergessen() {
		PFLANZEN.clear();
		ADER.clear();
		aderZiel = null;
		letztesItem = Items.AIR;
	}

	private static boolean haendeFrei(LocalPlayer p) {
		return p.containerMenu == p.inventoryMenu && p.containerMenu.getCarried().isEmpty();
	}

	private static void sagen(LocalPlayer p, String text) {
		p.sendOverlayMessage(Component.literal(text).withStyle(ChatFormatting.GOLD));
	}

	// ---------------------------------------------------------------- Inventar-Laufen

	private static boolean laufGesetzt;

	private static void invLaufen(Minecraft mc) {
		var bild = mc.gui.screen();
		boolean an = HelferState.invLaufen && !HolBot.aktiv() && (bild instanceof AbstractContainerScreen<?> || bild instanceof HelferMenu
				|| bild instanceof SpaltenMenue) && !(bild.getFocused() instanceof EditBox);
		if (!an && !laufGesetzt) {
			return;
		}
		KeyMapping[] tasten = {mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight, mc.options.keyJump, mc.options.keySprint};
		if (!an) {
			laufGesetzt = false;
			if (bild != null) { // ohne Fenster kümmert sich das Spiel selbst um die Tasten
				for (KeyMapping k : tasten) {
					k.setDown(false);
				}
			}
			return;
		}
		laufGesetzt = true;
		for (KeyMapping k : tasten) {
			InputConstants.Key taste = KeyMappingHelper.getBoundKeyOf(k);
			if (taste.getType() == InputConstants.Type.KEYSYM && taste.getValue() > 0) {
				k.setDown(InputConstants.isKeyDown(mc.getWindow(), taste.getValue()));
			}
		}
	}

	// ---------------------------------------------------------------- Auto-Rüstung

	/** Wie gut ein Teil an dieser Stelle schützt (0 = keine Rüstung). */
	static double wertung(ItemStack s, EquipmentSlot teil) {
		var passt = s.get(DataComponents.EQUIPPABLE);
		if (s.isEmpty() || passt == null || passt.slot() != teil) {
			return 0;
		}
		ItemAttributeModifiers m = s.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
		double w = m.compute(Attributes.ARMOR, 0, teil) + m.compute(Attributes.ARMOR_TOUGHNESS, 0, teil) * 0.5;
		if (w <= 0) {
			return 0;
		}
		for (var e : EnchantmentHelper.getEnchantmentsForCrafting(s).entrySet()) {
			String name = e.getKey().getRegisteredName();
			w += e.getIntValue() * (name.endsWith(":protection") ? 0.8 : name.endsWith("_protection") ? 0.4 : 0.1);
		}
		if (s.isDamageableItem() && s.getMaxDamage() - s.getDamageValue() < 10) {
			w *= 0.3; // geht gleich kaputt
		}
		return w;
	}

	private static void ruestung(Minecraft mc, LocalPlayer p) {
		if (!haendeFrei(p)) {
			return;
		}
		for (int t = 0; t < 4; t++) {
			ItemStack an = p.getItemBySlot(TEILE[t]);
			if (an.is(Items.ELYTRA) || EnchantmentHelper.has(an, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
				continue;
			}
			double best = wertung(an, TEILE[t]) + 0.05;
			int platz = -1;
			for (int i = 0; i < 36; i++) {
				ItemStack s = p.getInventory().getItem(i);
				double w = wertung(s, TEILE[t]);
				if (w > best && !EnchantmentHelper.has(s, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
					best = w;
					platz = i;
				}
			}
			if (platz >= 0) {
				anlegen(mc, p, platz, 5 + t);
				return; // eins nach dem anderen
			}
		}
	}

	/** Tauscht ein Item aus dem Inventar (0–35) mit einem Rüstungsplatz (5 Kopf … 8 Füße). */
	private static void anlegen(Minecraft mc, LocalPlayer p, int platz, int ruestung) {
		int id = p.inventoryMenu.containerId;
		if (platz < 9) {
			mc.gameMode.handleContainerInput(id, ruestung, platz, ContainerInput.SWAP, p);
			return;
		}
		mc.gameMode.handleContainerInput(id, platz, 8, ContainerInput.SWAP, p);
		mc.gameMode.handleContainerInput(id, ruestung, 8, ContainerInput.SWAP, p);
		mc.gameMode.handleContainerInput(id, platz, 8, ContainerInput.SWAP, p);
	}

	// ---------------------------------------------------------------- Einmal-Tasten

	/** Brustpanzer und Elytra tauschen. */
	static void elytraWechsel(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.gameMode == null || !Erlaubt.hier(mc) || !haendeFrei(p)) {
			return;
		}
		boolean zurueck = p.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
		int platz = -1;
		double best = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			double w = zurueck ? wertung(s, EquipmentSlot.CHEST)
					: s.is(Items.ELYTRA) && s.getMaxDamage() - s.getDamageValue() > 1 ? s.getMaxDamage() - s.getDamageValue() : 0;
			if (w > best) {
				best = w;
				platz = i;
			}
		}
		if (platz < 0) {
			sagen(p, zurueck ? "Kein Brustpanzer dabei" : "Keine heile Elytra dabei");
			return;
		}
		anlegen(mc, p, platz, 6);
		sagen(p, zurueck ? "Brustpanzer an" : "Elytra an");
	}

	/** Enderperle werfen, egal wo sie in der Leiste oder im Inventar liegt, dann zurück. */
	static void perle(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.gameMode == null || !Erlaubt.hier(mc) || p.isSpectator()) {
			return;
		}
		int platz = suchen(p, s -> s.is(Items.ENDER_PEARL));
		if (platz < 0) {
			sagen(p, "Keine Enderperle dabei");
			return;
		}
		if (p.getCooldowns().isOnCooldown(p.getInventory().getItem(platz))) {
			return;
		}
		mitItem(mc, p, platz, () -> mc.gameMode.useItem(p, InteractionHand.MAIN_HAND).consumesAction());
	}

	static int suchen(LocalPlayer p, Predicate<ItemStack> was) {
		for (int i = 0; i < 36; i++) {
			if (was.test(p.getInventory().getItem(i))) {
				return i;
			}
		}
		return -1;
	}

	/** Etwas mit dem Item an diesem Platz tun; liegt es im Inventar, wird es kurz in die Hand getauscht. */
	private static boolean mitItem(Minecraft mc, LocalPlayer p, int platz, java.util.function.BooleanSupplier was) {
		if (platz < 9) {
			return Geruest.mitSlot(p, platz, was);
		}
		if (!haendeFrei(p)) {
			return false;
		}
		int hand = p.getInventory().getSelectedSlot();
		mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, platz, hand, ContainerInput.SWAP, p);
		boolean ja = was.getAsBoolean();
		mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, platz, hand, ContainerInput.SWAP, p);
		return ja;
	}

	// ---------------------------------------------------------------- Truhen-Leerer

	private static int truheId = -1;
	private static boolean truheOk;
	private static int truhePause;
	private static int truheGeholt;

	private static void truhe(Minecraft mc, LocalPlayer p) {
		var menu = p.containerMenu;
		if (!(mc.gui.screen() instanceof AbstractContainerScreen<?>) || !(menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu)) {
			truheId = -1;
			return;
		}
		if (menu.containerId != truheId) {
			truheId = menu.containerId;
			truhePause = 4;
			truheGeholt = 0;
			// Nur echte Kisten: Auf Servern sind viele Menüs auch „Truhen“, da darf er nichts anklicken. Endertruhe zählt nicht.
			Block b = mc.hitResult instanceof BlockHitResult h ? mc.level.getBlockState(h.getBlockPos()).getBlock() : Blocks.AIR;
			truheOk = b instanceof ChestBlock || b instanceof BarrelBlock || b instanceof ShulkerBoxBlock;
		}
		if (!truheOk || --truhePause > 0 || !menu.getCarried().isEmpty()) {
			return;
		}
		int anzahl = menu.slots.size() - 36;
		for (int i = 0; i < anzahl; i++) {
			ItemStack s = menu.slots.get(i).getItem();
			if (s.isEmpty()) {
				continue;
			}
			int vorher = s.getCount();
			mc.gameMode.handleContainerInput(menu.containerId, i, 0, ContainerInput.QUICK_MOVE, p);
			if (menu.slots.get(i).getItem().getCount() == vorher) {
				continue; // passt nicht mehr rein, das nächste vielleicht schon
			}
			truheGeholt++;
			truhePause = TRUHE_TEMPO.wert();
			return;
		}
		truheOk = false; // fertig oder Inventar voll
		if (TRUHE_ZU.an() && truheGeholt > 0) {
			p.closeContainer();
		}
	}

	// ---------------------------------------------------------------- Nachfüllen

	private static int letzterSlot = -1;
	private static Item letztesItem = Items.AIR;
	private static long weggeworfen;

	private static void nachfuellen(Minecraft mc, LocalPlayer p) {
		Inventory inv = p.getInventory();
		int slot = inv.getSelectedSlot();
		ItemStack jetzt = inv.getItem(slot);
		if (mc.options.keyDrop.isDown()) {
			weggeworfen = System.currentTimeMillis();
		}
		if (slot == letzterSlot && jetzt.isEmpty() && letztesItem != Items.AIR && mc.gui.screen() == null && haendeFrei(p)
				&& System.currentTimeMillis() - weggeworfen > 600) {
			int platz = -1, best = 0;
			for (int i = 9; i < 36; i++) {
				ItemStack s = inv.getItem(i);
				if (s.is(letztesItem)) {
					int w = s.isDamageableItem() ? s.getMaxDamage() - s.getDamageValue() : s.getCount();
					if (w > best) {
						best = w;
						platz = i;
					}
				}
			}
			if (platz >= 0) {
				mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, platz, slot, ContainerInput.SWAP, p);
				jetzt = inv.getItem(slot);
			}
		}
		letzterSlot = slot;
		letztesItem = jetzt.getItem();
	}

	// ---------------------------------------------------------------- Auto-Angeln

	private static int angelWarten;
	private static boolean angelNeu;

	private static void angeln(Minecraft mc, LocalPlayer p) {
		ItemStack rute = p.getMainHandItem();
		if (!(rute.getItem() instanceof FishingRodItem) || mc.gui.screen() != null) {
			angelNeu = false;
			angelWarten = 0;
			return;
		}
		if (angelWarten > 0) {
			if (--angelWarten == 0) {
				if (rute.getMaxDamage() - rute.getDamageValue() <= 2) {
					angelNeu = false;
					sagen(p, "Auto-Angeln: Die Angel ist fast kaputt");
					return;
				}
				// erst einholen, etwas später wieder auswerfen
				if (p.fishing != null || angelNeu) {
					boolean drin = p.fishing != null;
					mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
					p.swing(InteractionHand.MAIN_HAND);
					angelNeu = drin;
					angelWarten = drin ? 12 + p.getRandom().nextInt(8) : 0;
				}
			}
			return;
		}
		if (p.fishing != null && ((FishingHookAccessor) p.fishing).survivalhelfer$beisst()) {
			angelWarten = 2 + p.getRandom().nextInt(4);
		}
	}

	// ---------------------------------------------------------------- Auto-Ernte

	/** Wo wieder gepflanzt wird: Stelle → {Item, bis wann}. */
	private static final Map<BlockPos, Item> PFLANZEN = new HashMap<>();
	private static final Map<BlockPos, Integer> PFLANZEN_BIS = new HashMap<>();

	private static Item saat(BlockState s) {
		return s.is(Blocks.WHEAT) ? Items.WHEAT_SEEDS : s.is(Blocks.CARROTS) ? Items.CARROT : s.is(Blocks.POTATOES) ? Items.POTATO
				: s.is(Blocks.BEETROOTS) ? Items.BEETROOT_SEEDS : s.is(Blocks.NETHER_WART) ? Items.NETHER_WART : null;
	}

	private static boolean reif(BlockState s) {
		return s.getBlock() instanceof CropBlock c ? c.isMaxAge(s) : s.is(Blocks.NETHER_WART) && s.getValue(NetherWartBlock.AGE) >= 3;
	}

	private static int vorrat(LocalPlayer p, Item was) {
		int n = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack s = p.getInventory().getItem(i);
			n += was != null && s.is(was) ? s.getCount() : 0;
		}
		return n;
	}

	private static void ernten(Minecraft mc, LocalPlayer p) {
		if (mc.gui.screen() != null || p.isUsingItem() || p.tickCount % 2 != 0) {
			return;
		}
		Level level = p.level();
		for (Iterator<Map.Entry<BlockPos, Item>> it = PFLANZEN.entrySet().iterator(); it.hasNext();) {
			Map.Entry<BlockPos, Item> e = it.next();
			BlockPos b = e.getKey();
			BlockState boden = level.getBlockState(b.below());
			if (!level.getBlockState(b).isAir() && !reif(level.getBlockState(b)) || PFLANZEN_BIS.getOrDefault(b, 0) < p.tickCount
					|| !(boden.is(Blocks.FARMLAND) || boden.is(Blocks.SOUL_SAND))) {
				it.remove();
				PFLANZEN_BIS.remove(b);
				continue;
			}
			int platz = suchen(p, s -> s.is(e.getValue()));
			if (platz < 0 || !level.getBlockState(b).isAir() || !p.isWithinBlockInteractionRange(b.below(), -0.3)) {
				continue;
			}
			BlockHitResult h = new BlockHitResult(Vec3.atCenterOf(b.below()).add(0, 0.44, 0), Direction.UP, b.below(), false);
			if (mitItem(mc, p, platz, () -> mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h).consumesAction())) {
				p.swing(InteractionHand.MAIN_HAND);
			}
			return;
		}
		if (mc.gameMode.isDestroying()) {
			return;
		}
		BlockPos mitte = p.blockPosition();
		BlockPos beste = null;
		double weit = 1e9;
		for (BlockPos b : BlockPos.betweenClosed(mitte.offset(-4, -1, -4), mitte.offset(4, 2, 4))) {
			if (reif(level.getBlockState(b)) && p.isWithinBlockInteractionRange(b, -0.3)) {
				double d = b.distToCenterSqr(p.position());
				// Weiter weg nur, wenn genug Samen da sind: sonst liegen die Samen dort und das Feld bleibt leer
				if (d < weit && (d < 2.6 || vorrat(p, saat(level.getBlockState(b))) > PFLANZEN.size())) {
					weit = d;
					beste = b.immutable();
				}
			}
		}
		if (beste != null) {
			Item saat = saat(level.getBlockState(beste));
			if (mc.gameMode.startDestroyBlock(beste, Direction.UP)) {
				p.swing(InteractionHand.MAIN_HAND);
			}
			if (saat != null) {
				PFLANZEN.put(beste, saat);
				PFLANZEN_BIS.put(beste, p.tickCount + 1200);
			}
		}
	}

	// ---------------------------------------------------------------- Ader-Abbau

	private static final Deque<BlockPos> ADER = new ArrayDeque<>();
	private static BlockPos aderZiel;
	private static String aderArt;
	private static int aderTicks;

	/** Gleiche Sorte: Tiefenschiefer-Erz und normales Erz gehören zusammen. Leer = keine Ader. */
	private static String art(BlockState s) {
		String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
		if (id.endsWith("_ore")) {
			return id.replace("deepslate_", "");
		}
		return id.equals("ancient_debris") || ADER_BAUM.an() && s.is(BlockTags.LOGS) ? id : "";
	}

	private static void aderSuchen(Minecraft mc, BlockPos pos, BlockState state) {
		LocalPlayer p = mc.player;
		if (!HelferState.aderAbbau || p == null || aderZiel != null || !ADER.isEmpty() || HelferState.abbau3x3 || HolBot.aktiv() || p.isCreative()
				|| !Erlaubt.hier(mc) || mc.options.keyShift.isDown()) {
			return;
		}
		String art = art(state);
		if (art.isEmpty() || !p.hasCorrectToolForDrops(state)) {
			return;
		}
		aderArt = art;
		Set<BlockPos> gesehen = new HashSet<>();
		Deque<BlockPos> offen = new ArrayDeque<>();
		offen.add(pos);
		gesehen.add(pos);
		while (!offen.isEmpty() && ADER.size() < ADER_MAX.wert()) {
			BlockPos b = offen.poll();
			for (BlockPos n : BlockPos.betweenClosed(b.offset(-1, -1, -1), b.offset(1, 1, 1))) {
				if (gesehen.contains(n) || !art(p.level().getBlockState(n)).equals(art)) {
					continue;
				}
				BlockPos f = n.immutable();
				gesehen.add(f);
				offen.add(f);
				if (ADER.size() < ADER_MAX.wert()) {
					ADER.add(f);
				}
			}
		}
	}

	private static boolean aderPasst(LocalPlayer p, BlockPos b) {
		BlockState s = p.level().getBlockState(b);
		return art(s).equals(aderArt) && p.isWithinBlockInteractionRange(b, 0) && p.hasCorrectToolForDrops(s) && !p.getMainHandItem().isEmpty();
	}

	private static void ader(Minecraft mc, LocalPlayer p) {
		if (aderZiel == null && ADER.isEmpty()) {
			return;
		}
		if (!HelferState.aderAbbau || mc.options.keyShift.isDown() || mc.gui.screen() != null) {
			ADER.clear();
			aderZiel = null;
			mc.gameMode.stopDestroyBlock();
			return;
		}
		if (aderZiel == null || !aderPasst(p, aderZiel) || ++aderTicks > 400) {
			aderZiel = null;
			aderTicks = 0;
			// der nächste, der in Reichweite ist; zu weite Blöcke bleiben stehen, bis du näher bist (oder verfallen)
			for (Iterator<BlockPos> it = ADER.iterator(); it.hasNext();) {
				BlockPos b = it.next();
				if (aderPasst(p, b)) {
					it.remove();
					aderZiel = b;
					break;
				}
				if (!art(p.level().getBlockState(b)).equals(aderArt) || b.distToCenterSqr(p.position()) > 100) {
					it.remove();
				}
			}
			if (aderZiel == null) {
				return;
			}
		}
		mc.options.keyAttack.setDown(false);
		Vec3 zu = p.getEyePosition().subtract(Vec3.atCenterOf(aderZiel));
		if (mc.gameMode.continueDestroyBlock(aderZiel, Direction.getApproximateNearest(zu.x, zu.y, zu.z))) {
			p.swing(InteractionHand.MAIN_HAND);
		}
	}

	// ---------------------------------------------------------------- Anker-Helfer

	private static int ankerPause;

	private static void anker(Minecraft mc, LocalPlayer p) {
		if (ankerPause > 0) {
			ankerPause--;
		}
		if (!mc.options.keyUse.isDown() || mc.gui.screen() != null || p.isShiftKeyDown() || p.isUsingItem()
				|| !(mc.hitResult instanceof BlockHitResult h) || h.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK
				|| p.level().dimension() == Level.NETHER) {
			return;
		}
		BlockState s = p.level().getBlockState(h.getBlockPos());
		if (!s.is(Blocks.RESPAWN_ANCHOR)) {
			return;
		}
		((de.znerol.survivalhelfer.client.mixin.MinecraftAccessor) mc).survivalhelfer$setRightClickDelay(4); // das Spiel klickt nicht selbst dazwischen
		if (ankerPause > 0) {
			return;
		}
		boolean leer = s.getValue(net.minecraft.world.level.block.RespawnAnchorBlock.CHARGE) == 0;
		int slot = -1;
		for (int i = 0; i < 9 && slot < 0; i++) {
			if (p.getInventory().getItem(i).is(Items.GLOWSTONE) == leer) {
				slot = i;
			}
		}
		if (slot < 0) {
			if (leer) {
				sagen(p, "Anker-Helfer: kein Leuchtstein in der Leiste");
			}
			return;
		}
		ankerPause = 2;
		Geruest.mitSlot(p, slot, () -> mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, h).consumesAction());
		p.swing(InteractionHand.MAIN_HAND);
	}
}
