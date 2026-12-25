package de.znerol.survivalhelfer.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/** Merkt sich Netherportale, durch die man geht, auch wenn man selbst spielt. So findet der Bot später den Rückweg. */
final class PortalMerker {
	private static ResourceKey<Level> welt;
	/** Zuletzt in dieser Welt in einem Portal gestanden (Fußblock). */
	private static BlockPos tor;
	private static int torAlter, suchen;

	private PortalMerker() {
	}

	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			if (mc.getConnection() == null) {
				welt = null; // Welt verlassen
				tor = null;
				suchen = 0;
			}
			return;
		}
		if (!Erlaubt.hier(mc)) {
			return;
		}
		ClientLevel level = mc.level;
		ResourceKey<Level> jetzt = level.dimension();
		if (welt != null && welt != jetzt) {
			// Gerade gewechselt: auf der alten Seite stand er eben noch im Portal
			if (tor != null && torAlter < 60 && (welt == Level.NETHER || jetzt == Level.NETHER)) {
				merken(mc, welt, tor);
				suchen = 200;
			}
			tor = null;
		}
		welt = jetzt;
		if (level.getBlockState(p.blockPosition()).is(Blocks.NETHER_PORTAL)) {
			BlockPos b = p.blockPosition();
			while (level.getBlockState(b.below()).is(Blocks.NETHER_PORTAL)) {
				b = b.below();
			}
			tor = b.immutable();
			torAlter = 0;
			if (suchen > 0) {
				merken(mc, jetzt, tor);
				suchen = 0;
			}
		} else {
			torAlter++;
			if (suchen > 0) {
				suchen--;
			}
		}
	}

	private static void merken(Minecraft mc, ResourceKey<Level> wo, BlockPos b) {
		Durchspielen.Merk m = Durchspielen.merk(mc);
		if (wo == Level.NETHER) {
			m.portalNether = Durchspielen.ort(b);
		} else if (wo == Level.OVERWORLD) {
			m.portalOben = Durchspielen.ort(b);
		} else {
			return;
		}
		Durchspielen.speichern();
	}
}
