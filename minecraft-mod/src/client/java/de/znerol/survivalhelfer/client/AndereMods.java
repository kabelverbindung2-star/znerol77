package de.znerol.survivalhelfer.client;

import com.mojang.blaze3d.platform.InputConstants;
import de.znerol.survivalhelfer.SurvivalHelfer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Damit unser Mod mit anderen Mods (Xaeros Minimap, Iris …) gut zusammenpasst. Läuft einmal nach dem Start.
 *
 * Tasten: Wenn ein anderer Mod (z. B. Xaeros Weltkarte auf M oder Iris auf K) dieselbe Taste hat wie
 * eine Hilfe von uns, würde ein Druck beides auslösen. Dann gibt unsere Hilfe die Taste ab –
 * aber nur einmal pro Hilfe und nur, solange sie noch auf unserer Standard-Taste liegt.
 */
final class AndereMods {
	/** Minecrafts eigene Tasten ("key.jump", "key.hotbar.1", "key.debug.…") zählen nicht. */
	private static final Pattern MINECRAFT = Pattern.compile("key\\.(hotbar\\.\\d|debug\\.\\w+|\\w+)");
	private static boolean geprueft;

	private AndereMods() {
	}

	/**
	 * Xaeros Minimap sitzt oben links, genau wie unsere Koordinaten-Anzeige. Steht die noch auf dem
	 * Standardplatz, rutscht sie einmal nach links in die Mitte. Im HUD-Editor kann man sie wieder verschieben.
	 */
	private static void minimapPlatz() {
		float[] pos = Einstellungen.infoPos();
		if (FabricLoader.getInstance().isModLoaded("xaerominimap") && pos[0] == 0F && pos[1] == 0F
				&& !Einstellungen.gemerkt("hud:minimap")) {
			Einstellungen.infoPos(0F, 0.5F);
			Einstellungen.merken("hud:minimap");
		}
	}

	static void pruefen(Minecraft mc) {
		if (geprueft || mc.player == null) {
			return;
		}
		geprueft = true;
		minimapPlatz();
		String eigene = "key." + SurvivalHelfer.MOD_ID + ".";
		List<Component> meldungen = new ArrayList<>();
		for (KeyMapping unsere : mc.options.keyMappings) {
			String name = unsere.getName();
			// Menü und Zoom behalten ihre Taste immer (Xaero nutzt die rechte Umschalttaste nur in seinen Fenstern).
			if (!name.startsWith(eigene) || unsere == SurvivalHelferClient.menuTaste()
					|| unsere == SurvivalHelferClient.zoomTaste() || unsere.isUnbound() || !unsere.isDefault()
					|| Einstellungen.gemerkt("taste:" + name)) {
				continue;
			}
			for (KeyMapping andere : mc.options.keyMappings) {
				String anderer = andere.getName();
				if (anderer.startsWith(eigene) || MINECRAFT.matcher(anderer).matches() || !unsere.same(andere)) {
					continue;
				}
				Component taste = unsere.getTranslatedKeyMessage();
				unsere.setKey(InputConstants.UNKNOWN);
				meldungen.add(Component.literal("[Helfer] ").withStyle(ChatFormatting.GOLD)
						.append(Component.literal("Taste ").withStyle(ChatFormatting.GRAY))
						.append(taste.copy().withStyle(ChatFormatting.YELLOW))
						.append(Component.literal(" gehört jetzt nur noch „").withStyle(ChatFormatting.GRAY))
						.append(Component.translatable(anderer).withStyle(ChatFormatting.WHITE))
						.append(Component.literal("“. „").withStyle(ChatFormatting.GRAY))
						.append(Component.translatable(name).withStyle(ChatFormatting.WHITE))
						.append(Component.literal("“ hat keine Taste mehr (im Menü per Rechtsklick neu setzen).")
								.withStyle(ChatFormatting.GRAY)));
				Einstellungen.merken("taste:" + name);
				break;
			}
		}
		if (!meldungen.isEmpty()) {
			KeyMapping.resetMapping();
			mc.options.save();
			meldungen.forEach(mc.player::sendSystemMessage);
		}
	}
}
