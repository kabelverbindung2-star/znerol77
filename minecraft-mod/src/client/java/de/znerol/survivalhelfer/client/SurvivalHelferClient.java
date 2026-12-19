package de.znerol.survivalhelfer.client;

import com.mojang.blaze3d.platform.InputConstants;
import de.znerol.survivalhelfer.HelferState;
import de.znerol.survivalhelfer.SurvivalHelfer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * Tasten und Anzeige. Alles funktioniert nur in deiner eigenen Welt
 * (Einzelspieler, auch wenn du sie für LAN öffnest). Auf fremden Servern
 * schaltet sich alles von selbst aus.
 */
public class SurvivalHelferClient implements ClientModInitializer {
	private static final KeyMapping.Category KATEGORIE =
			KeyMapping.Category.register(Identifier.fromNamespaceAndPath(SurvivalHelfer.MOD_ID, "main"));

	private static KeyMapping tasteXray;
	private static KeyMapping tasteHell;
	private static KeyMapping tasteFliegen;
	private static KeyMapping tasteKeinFallschaden;
	private static KeyMapping tasteAutoSprint;
	private static KeyMapping tasteInfo;

	private static boolean sprintGesetzt;

	@Override
	public void onInitializeClient() {
		tasteXray = taste("xray", GLFW.GLFW_KEY_J);
		tasteHell = taste("hell", GLFW.GLFW_KEY_H);
		tasteFliegen = taste("fliegen", GLFW.GLFW_KEY_V);
		tasteKeinFallschaden = taste("kein_fallschaden", GLFW.GLFW_KEY_M);
		tasteAutoSprint = taste("auto_sprint", GLFW.GLFW_KEY_N);
		tasteInfo = taste("info", GLFW.GLFW_KEY_K);

		ClientTickEvents.END_CLIENT_TICK.register(SurvivalHelferClient::tick);
	}

	private static KeyMapping taste(String name, int key) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key." + SurvivalHelfer.MOD_ID + "." + name, InputConstants.Type.KEYSYM, key, KATEGORIE));
	}

	private static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		boolean eigeneWelt = player != null && mc.getSingleplayerServer() != null;

		if (!eigeneWelt) {
			// Kein Spieler oder fremder Server: alles aus.
			if (HelferState.irgendwasAn()) {
				boolean warXray = HelferState.xray;
				HelferState.allesAus();
				if (warXray) {
					xrayGeaendert(mc);
				}
				stoppeSprint(mc);
			}
			HelferState.host = null;
			while (tasteXray.consumeClick() | tasteHell.consumeClick() | tasteFliegen.consumeClick()
					| tasteKeinFallschaden.consumeClick() | tasteAutoSprint.consumeClick() | tasteInfo.consumeClick()) {
				if (player != null) {
					player.sendSystemMessage(Component.literal("[Helfer] Geht nur in deiner eigenen Welt.")
							.withStyle(ChatFormatting.RED));
				}
			}
			return;
		}

		HelferState.host = player.getUUID();

		while (tasteXray.consumeClick()) {
			HelferState.xray = !HelferState.xray;
			xrayGeaendert(mc);
			melde(player, "X-Ray", HelferState.xray);
		}
		while (tasteHell.consumeClick()) {
			HelferState.fullbright = !HelferState.fullbright;
			melde(player, "Hell", HelferState.fullbright);
		}
		while (tasteFliegen.consumeClick()) {
			HelferState.fly = !HelferState.fly;
			melde(player, "Fliegen (2x Leertaste)", HelferState.fly);
		}
		while (tasteKeinFallschaden.consumeClick()) {
			HelferState.noFall = !HelferState.noFall;
			melde(player, "Kein Fallschaden", HelferState.noFall);
		}
		while (tasteAutoSprint.consumeClick()) {
			HelferState.autoSprint = !HelferState.autoSprint;
			if (!HelferState.autoSprint) {
				stoppeSprint(mc);
			}
			melde(player, "Auto-Sprint", HelferState.autoSprint);
		}
		while (tasteInfo.consumeClick()) {
			HelferState.infoAnzeige = !HelferState.infoAnzeige;
			melde(player, "Koordinaten-Anzeige", HelferState.infoAnzeige);
		}

		if (HelferState.autoSprint) {
			mc.options.keySprint.setDown(true);
			sprintGesetzt = true;
		}

		if (HelferState.infoAnzeige) {
			player.sendOverlayMessage(Component.literal(infoText(player)).withStyle(ChatFormatting.YELLOW));
		}
	}

	private static void xrayGeaendert(Minecraft mc) {
		// Ohne "smartCull" zeichnet Minecraft auch Höhlen hinter Wänden.
		mc.smartCull = !HelferState.xray;
		if (mc.level != null) {
			mc.levelExtractor.allChanged();
		}
	}

	private static void stoppeSprint(Minecraft mc) {
		if (sprintGesetzt) {
			mc.options.keySprint.setDown(false);
			sprintGesetzt = false;
		}
	}

	private static void melde(LocalPlayer player, String name, boolean an) {
		player.sendSystemMessage(Component.literal("[Helfer] " + name + ": ")
				.append(an
						? Component.literal("AN").withStyle(ChatFormatting.GREEN)
						: Component.literal("AUS").withStyle(ChatFormatting.RED)));
	}

	private static String infoText(LocalPlayer player) {
		BlockPos pos = player.blockPosition();
		String richtung = switch (player.getDirection()) {
			case NORTH -> "Norden";
			case SOUTH -> "Süden";
			case EAST -> "Osten";
			case WEST -> "Westen";
			default -> "";
		};
		StringBuilder an = new StringBuilder();
		if (HelferState.xray) an.append(" X-Ray");
		if (HelferState.fullbright) an.append(" Hell");
		if (HelferState.fly) an.append(" Fliegen");
		if (HelferState.noFall) an.append(" KeinFall");
		if (HelferState.autoSprint) an.append(" Sprint");
		return "X " + pos.getX() + "  Y " + pos.getY() + "  Z " + pos.getZ() + "  |  " + richtung
				+ (an.length() > 0 ? "  |" + an : "");
	}
}
