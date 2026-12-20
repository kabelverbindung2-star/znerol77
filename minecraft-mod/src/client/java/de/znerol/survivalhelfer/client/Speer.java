package de.znerol.survivalhelfer.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * Speer-Taste: wechselt auf deinen Speer (am liebsten einen mit "Ausfall"/Lunge) und nach deinem
 * eigenen Stich wieder zurück. Der Mod sticht oder schlägt nie selbst zu, das machst nur du.
 */
public final class Speer {
	private Speer() {
	}

	private static final int WARTEN_MAX = 60; // 3 Sekunden

	private static int alterSlot = -1;
	private static int warten;
	private static int nachStich = -1;

	static void tick(Minecraft mc, KeyMapping taste) {
		LocalPlayer p = mc.player;
		if (p == null || mc.getSingleplayerServer() == null) {
			while (taste.consumeClick()) {
				// auf Servern nichts tun
			}
			alterSlot = -1;
			return;
		}
		while (taste.consumeClick()) {
			if (alterSlot >= 0) {
				zurueck(p); // zweimal drücken = sofort zurück
			} else {
				nehmen(mc, p);
			}
		}
		if (alterSlot < 0) {
			return;
		}
		if (nachStich >= 0 && nachStich-- == 0) {
			zurueck(p);
			return;
		}
		if (++warten >= WARTEN_MAX || !p.getMainHandItem().is(ItemTags.SPEARS)) {
			zurueck(p);
		}
	}

	private static void nehmen(Minecraft mc, LocalPlayer p) {
		int vorher = p.getInventory().getSelectedSlot();
		Holder<Enchantment> lunge = mc.level == null ? null
				: mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(Enchantments.LUNGE).orElse(null);
		boolean ok = lunge != null && Hand.nimm(s -> s.is(ItemTags.SPEARS) && EnchantmentHelper.getItemEnchantmentLevel(lunge, s) > 0);
		if (!ok) {
			ok = Hand.nimm(s -> s.is(ItemTags.SPEARS));
		}
		if (!ok) {
			p.sendSystemMessage(Component.literal("[Helfer] Kein Speer im Inventar."));
			return;
		}
		if (Einstellungen.SPEER_ZURUECK.an() && p.getInventory().getSelectedSlot() != vorher) {
			alterSlot = vorher;
			warten = 0;
			nachStich = -1;
		}
	}

	private static void zurueck(LocalPlayer p) {
		if (alterSlot >= 0) {
			p.getInventory().setSelectedSlot(alterSlot);
		}
		alterSlot = -1;
		nachStich = -1;
	}

	/** Vom Minecraft-Mixin: du hast gerade selbst zugestochen. Kurz warten, dann zurückwechseln. */
	public static void gestochen() {
		if (alterSlot >= 0 && nachStich < 0) {
			nachStich = Mensch.ticks(3, 7);
		}
	}

	/** Für die Anzeige: ist gerade ein Speer-Wechsel aktiv? */
	static boolean aktiv() {
		return alterSlot >= 0;
	}
}
