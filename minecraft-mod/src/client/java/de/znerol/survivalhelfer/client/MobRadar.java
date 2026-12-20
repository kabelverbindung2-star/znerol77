package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.znerol.survivalhelfer.HelferState;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;

/**
 * Mob-Radar und Mob-Warnung: findet die ausgewählten Mobs in der Nähe,
 * zeigt sie als Liste mit Pfeilen ums Fadenkreuz und warnt, wenn einer zu nah kommt.
 * Die Kamera bewegt sich dabei nie von selbst.
 */
public final class MobRadar {
	private static final int NAH = 0xFFFF5555;
	private static final int NORMAL = 0xFFFFAA55;

	private static List<LivingEntity> nah = List.of();
	private static Set<Integer> gewarnt = new HashSet<>();

	private MobRadar() {
	}

	/** Jeden Tick (nur in der eigenen Welt). */
	public static void tick(Minecraft mc, LocalPlayer player) {
		boolean skriptWill = Skripte.hatEreignis("mob_nah");
		if (!HelferState.mobRadar && !HelferState.mobWarnung && !skriptWill) {
			nah = List.of();
			gewarnt.clear();
			return;
		}
		if (player.tickCount % 4 != 0 || mc.level == null) {
			return;
		}

		// Suchen bis zur Radar-Weite, aber mindestens etwas über den Warn-Abstand hinaus
		double weite = Math.max(Einstellungen.RADAR_WEITE.wert(), Einstellungen.warnAbstand() + 4);
		List<LivingEntity> gefunden = new ArrayList<>(mc.level.getEntitiesOfClass(LivingEntity.class,
				player.getBoundingBox().inflate(weite),
				e -> e != player && e.isAlive() && !(e instanceof ArmorStand) && !(e instanceof Player)
						&& e.distanceTo(player) <= weite && MobArten.gewaehlt(e.getType())));
		gefunden.sort(Comparator.comparingDouble(e -> e.distanceTo(player)));
		nah = gefunden;

		// Warnung, wenn ein Mob neu in den Warn-Abstand kommt. Er gilt als "schon gewarnt",
		// bis er wieder 2 Blöcke weiter weg ist (sonst piept es ständig an der Grenze).
		double grenze = Einstellungen.warnAbstand();
		Set<Integer> jetzt = new HashSet<>();
		for (LivingEntity e : gefunden) {
			// Gerundet wie in der Liste, damit "6 m" bei 6 m Warn-Abstand auch warnt
			double abstand = e.distanceTo(player);
			long meter = Math.round(abstand);
			if (meter <= grenze) {
				jetzt.add(e.getId());
				if (!gewarnt.contains(e.getId())) {
					warnen(mc, player, e, abstand);
				}
			} else if (meter <= grenze + 2 && gewarnt.contains(e.getId())) {
				jetzt.add(e.getId());
			}
		}
		gewarnt = jetzt;
	}

	private static void warnen(Minecraft mc, LocalPlayer player, LivingEntity e, double abstand) {
		String name = e.getType().getDescription().getString();
		int meter = (int) Math.round(abstand);
		if (HelferState.mobWarnung) {
			String seite = HelferHud.seite(player.getYRot(), e.getX() - player.getX(), e.getZ() - player.getZ());
			player.sendOverlayMessage(Component.literal("⚠ " + name + " in der Nähe! " + meter + " m, " + seite)
					.withStyle(ChatFormatting.RED));
			if (Einstellungen.WARN_TON.an()) {
				mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 1.0F));
			}
		}
		Skripte.mobNah(MobArten.id(e.getType()), meter);
	}

	/** Wie viele der nahen Mobs das Radar zeigt (Reichweite und Zeilen aus den Einstellungen). */
	private static int anzahl(LocalPlayer player) {
		int max = Math.min(nah.size(), Einstellungen.RADAR_ZEILEN.wert());
		int weite = Einstellungen.RADAR_WEITE.wert();
		int i = 0;
		while (i < max && nah.get(i).distanceTo(player) <= weite) {
			i++;
		}
		return i;
	}

	/** Die Zeilen für die Liste (auch für den HUD-Editor). */
	public static List<String> zeilen(LocalPlayer player) {
		List<String> zeilen = new ArrayList<>();
		for (int i = 0, n = anzahl(player); i < n; i++) {
			LivingEntity e = nah.get(i);
			double dx = e.getX() - player.getX();
			double dz = e.getZ() - player.getZ();
			zeilen.add(e.getType().getDescription().getString() + ": " + (int) Math.round(e.distanceTo(player))
					+ " m, " + HelferHud.seite(player.getYRot(), dx, dz));
		}
		return zeilen;
	}

	/** Liste und Pfeile zeichnen. */
	public static void zeichnen(GuiGraphicsExtractor g, Font font, LocalPlayer player) {
		if (!HelferState.mobRadar || anzahl(player) == 0) {
			return;
		}
		float[] pos = Einstellungen.radarPos();
		HelferHud.block(g, font, zeilen(player), pos[0], pos[1], NORMAL);

		// Pfeile ums Fadenkreuz: oben = vor dir, rechts = rechts von dir
		int cx = g.guiWidth() / 2;
		int cy = g.guiHeight() / 2;
		double grenze = Einstellungen.warnAbstand();
		for (int i = 0, n = anzahl(player); i < n; i++) {
			LivingEntity e = nah.get(i);
			double dx = e.getX() - player.getX();
			double dz = e.getZ() - player.getZ();
			float zielYaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
			float winkel = Mth.wrapDegrees(zielYaw - player.getYRot());
			int farbe = Math.round(e.distanceTo(player)) <= grenze ? NAH : NORMAL;
			g.pose().pushMatrix();
			g.pose().translate(cx + 0.5F, cy + 0.5F);
			g.pose().rotate(winkel * Mth.DEG_TO_RAD);
			g.fill(-1, -30, 1, -29, farbe);
			g.fill(-2, -29, 2, -28, farbe);
			g.fill(-3, -28, 3, -27, farbe);
			g.fill(-4, -27, 4, -26, farbe);
			g.pose().popMatrix();
		}
	}
}
