package de.znerol.survivalhelfer.client;

import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

/** Hilfen rund um die Hand: ein Item aus Leiste oder Inventar in die Hand nehmen. */
final class Hand {
	private Hand() {
	}

	/** Nimmt das erste passende Item in die Hand. Aus dem großen Inventar wird es in den gewählten Slot getauscht. */
	static boolean nimm(Predicate<ItemStack> passt) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || mc.gameMode == null) {
			return false;
		}
		Inventory inv = p.getInventory();
		if (passt.test(inv.getSelectedItem())) {
			return true;
		}
		for (int i = 0; i < Inventory.SELECTION_SIZE; i++) {
			if (!inv.getItem(i).isEmpty() && passt.test(inv.getItem(i))) {
				inv.setSelectedSlot(i);
				return true;
			}
		}
		// Wie die Zahl-Taste im Inventar: geht nur, wenn kein anderes Fenster (Truhe …) offen ist
		if (p.containerMenu != p.inventoryMenu) {
			return false;
		}
		for (int i = Inventory.SELECTION_SIZE; i < 36; i++) {
			if (!inv.getItem(i).isEmpty() && passt.test(inv.getItem(i))) {
				mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, i, inv.getSelectedSlot(), ContainerInput.SWAP, p);
				return true;
			}
		}
		return false;
	}
}
