package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import de.znerol.survivalhelfer.client.mixin.MinecraftAccessor;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** Kleine Hacks: Fast-Use, Wetter-Melder, Auto-Schleichen, Auto-Reconnect. */
public final class Sonstiges {
	private static boolean regen;
	private static boolean gewitter;
	private static boolean schleichGesetzt;
	private static ServerData letzterServer;

	private Sonstiges() {
	}

	static void registrieren() {
		// Auto-Reconnect: Fliegst du raus, verbindet der Mod nach 5 Sekunden neu (nur zu einem Mod-Server)
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (!(screen instanceof DisconnectedScreen) || !HelferState.autoReconnect || letzterServer == null) {
				return;
			}
			ServerData server = letzterServer;
			int[] ticks = {100};
			ScreenEvents.afterTick(screen).register(s -> {
				if (--ticks[0] == 0 && mc.gui.screen() == s) {
					ConnectScreen.startConnecting(new JoinMultiplayerScreen(new TitleScreen()), mc,
							ServerAddress.parseString(server.ip), server, false, null);
				}
			});
			ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> {
				if (!Sauber.an()) {
					Stil.mitte(g, "Auto-Reconnect in " + Math.max(0, ticks[0] / 20 + 1) + " s …", w / 2, 12, 0xFF55FFFF);
				}
			});
		});
	}

	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		boolean erlaubt = p != null && Erlaubt.hier(mc);
		if (erlaubt && mc.getCurrentServer() != null) {
			letzterServer = mc.getCurrentServer();
		}
		if (schleichGesetzt && !(erlaubt && HelferState.autoSchleichen)) {
			mc.options.keyShift.setDown(false);
			schleichGesetzt = false;
		}
		if (!erlaubt) {
			return;
		}
		if (HelferState.autoSchleichen && mc.gui.screen() == null) {
			mc.options.keyShift.setDown(true);
			schleichGesetzt = true;
		}
		if (HelferState.fastUse && mc.options.keyUse.isDown()) {
			((MinecraftAccessor) mc).survivalhelfer$setRightClickDelay(0);
		}
		boolean r = mc.level.isRaining();
		boolean g = mc.level.isThundering();
		if (HelferState.wetterMelder) {
			if (g && !gewitter) {
				melden(p, "Gewitter fängt an!", ChatFormatting.GOLD);
			} else if (r && !regen) {
				melden(p, "Es fängt an zu regnen.", ChatFormatting.AQUA);
			} else if (!r && regen) {
				melden(p, "Der Regen hört auf.", ChatFormatting.YELLOW);
			}
		}
		regen = r;
		gewitter = g;
	}

	private static void melden(LocalPlayer p, String text, ChatFormatting farbe) {
		p.sendSystemMessage(Component.literal("[Wetter] " + text).withStyle(farbe));
	}
}
