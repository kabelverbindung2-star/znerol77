package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Pfeile am Fadenkreuz für die ESPs (seit 1.39.0): jedes ESP zeigt auf sein nächstes Ziel, einzeln abschaltbar. */
final class Esp {
	private static final Map<String, Einstellungen.Zahl> PFEIL = new HashMap<>();
	/** ESP-Pfeile insgesamt (wird gespeichert, bleibt nach Neustart). */
	static final Einstellungen.Zahl PFEILE = new Einstellungen.Zahl("esp_pfeile", 0, 1, 1);

	private Esp() {
	}

	/** Alle ESPs mit Pfeil: id → Name (für die Liste in der Kachel „ESP-Pfeile“). */
	static final String[][] ALLE = {{"base_esp", "Base-ESP"}, {"bauwerke", "Bauwerke (Base-ESP)"}, {"truhen_esp", "Truhen-ESP"},
			{"block_esp", "Block-ESP"}, {"mob_esp", "Mob-ESP"}, {"spieler_esp", "Spieler-ESP"}, {"item_esp", "Item-ESP"},
			{"grab_spuren", "Grab-Spuren"}};

	static Einstellungen.Zahl pfeilZahl(String hack) {
		// Bauwerke: standardmäßig ohne Pfeil (sind ja keine Basen)
		return PFEIL.computeIfAbsent(hack, h -> new Einstellungen.Zahl(h + "_pfeil", 0, 1, h.equals("bauwerke") ? 0 : 1));
	}

	/** Pfeil für dieses ESP? Nur wenn „ESP-Pfeile“ (insgesamt) an ist UND der Haken bei diesem ESP gesetzt ist. */
	static boolean pfeil(String hack) {
		return PFEILE.an() && pfeilZahl(hack).an();
	}

	/** Die Haken-Liste für die Kachel „ESP-Pfeile“. */
	static java.util.List<KachelOptionen.Option> liste() {
		java.util.List<KachelOptionen.Option> l = new java.util.ArrayList<>();
		l.add(new KachelOptionen.Knopf("Alle", "Bei allen einen Haken setzen oder alle wegnehmen.", () -> {
			int an = 0;
			for (String[] e : ALLE) {
				an += pfeilZahl(e[0]).wert();
			}
			return an == ALLE.length ? "alle an" : an == 0 ? "alle aus" : an + " von " + ALLE.length;
		}, () -> {
			boolean alleAn = true;
			for (String[] e : ALLE) {
				alleAn &= pfeilZahl(e[0]).an();
			}
			for (String[] e : ALLE) {
				pfeilZahl(e[0]).setzen(alleAn ? 0 : 1);
			}
		}));
		for (String[] e : ALLE) {
			l.add(new KachelOptionen.Schalter(e[1], "Pfeil zum nächsten Ziel von " + e[1] + ".", pfeilZahl(e[0])::an,
					an -> pfeilZahl(e[0]).setzen(an ? 1 : 0)));
		}
		return l;
	}

	static KachelOptionen.Schalter schalter(String hack) {
		return new KachelOptionen.Schalter("Pfeil am Fadenkreuz", "Kleiner Pfeil um die Mitte, der zum nächsten Ziel zeigt "
				+ "(mit Entfernung). Verschwindet, wenn du direkt hinschaust.", pfeilZahl(hack)::an, an -> pfeilZahl(hack).setzen(an ? 1 : 0));
	}

	/** Pfeile für Mob-, Spieler- und Item-ESP (die anderen ESPs zeichnen ihren selbst). */
	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font, LocalPlayer p) {
		Entity mob = null, spieler = null, item = null;
		double dm = 64 * 64, ds = 256 * 256, di = Math.pow(Einstellungen.ITEM_WEITE.wert(), 2);
		boolean m = HelferState.mobEsp && pfeil("mob_esp"), s = HelferState.spielerEsp && pfeil("spieler_esp"),
				i = HelferState.itemEsp && pfeil("item_esp");
		if (!m && !s && !i) {
			return;
		}
		for (Entity e : mc.level.entitiesForRendering()) {
			if (e == p || !e.isAlive()) {
				continue;
			}
			double d = e.distanceToSqr(p);
			if (e instanceof Player) {
				if (s && d < ds && !((Player) e).isSpectator()) {
					ds = d;
					spieler = e;
				}
			} else if (e instanceof ItemEntity) {
				if (i && d < di) {
					di = d;
					item = e;
				}
			} else if (m && e instanceof LivingEntity && !(e instanceof ArmorStand) && MobArten.gewaehlt(e.getType()) && d < dm) {
				dm = d;
				mob = e;
			}
		}
		if (mob != null) {
			HelferHud.pfeil(g, mc, font, mob.getBoundingBox().getCenter(), 0xFFFF5555, mob.getName().getString() + " " + (int) Math.sqrt(dm) + "m", 1);
		}
		if (spieler != null) {
			HelferHud.pfeil(g, mc, font, spieler.getBoundingBox().getCenter(), 0xFF55FFFF, spieler.getName().getString() + " " + (int) Math.sqrt(ds) + "m", 0);
		}
		if (item != null) {
			HelferHud.pfeil(g, mc, font, item.position().add(0, 0.25, 0), 0xFFFFFF55, (int) Math.sqrt(di) + "m", 2);
		}
	}

	static Vec3 mitte(net.minecraft.core.BlockPos pos) {
		return Vec3.atCenterOf(pos);
	}
}
