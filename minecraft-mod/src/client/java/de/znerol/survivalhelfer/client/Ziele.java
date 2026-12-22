package de.znerol.survivalhelfer.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

/**
 * Wen ein Kampf-Hilfe angreift (seit 1.37.0), für jede Hilfe einzeln einstellbar: Spieler, feindliche Mobs
 * (Zombie, Skelett …), friedliche Mobs (Kuh, Schwein, Dorfbewohner …). Standard: Spieler und feindliche Mobs.
 * Eigene zahme Tiere werden nie angegriffen.
 */
final class Ziele {
	private static final Map<String, Einstellungen.Zahl> ZAHLEN = new HashMap<>();

	private Ziele() {
	}

	static Einstellungen.Zahl zahl(String hack, String art) {
		return ZAHLEN.computeIfAbsent(hack + "_ziel_" + art, n -> new Einstellungen.Zahl(n, 0, 1, art.equals("tiere") ? 0 : 1));
	}

	static boolean passt(String hack, LocalPlayer p, LivingEntity e) {
		return grund(hack, p, e) == null;
	}

	/** Warum dieses Wesen kein Ziel ist (für die Status-Anzeige), oder null, wenn es passt. */
	static String grund(String hack, LocalPlayer p, LivingEntity e) {
		if (e == p || !e.isAlive() || e instanceof ArmorStand) {
			return "kein Gegner";
		}
		if (e.isInvulnerable()) {
			return "unverwundbar";
		}
		if (e instanceof Player s) {
			if (!zahl(hack, "spieler").an()) {
				return "Ziel Spieler ist aus";
			}
			if (s.isCreative() || s.isSpectator()) {
				return "Kreativ/Zuschauer";
			}
			if (verbuendet(p, s)) {
				return "dein Team";
			}
			return null;
		}
		if (e instanceof Enemy) {
			return zahl(hack, "feinde").an() ? null : "Ziel feindliche Mobs ist aus";
		}
		if (e instanceof OwnableEntity o && o.getOwner() == p) {
			return "dein zahmes Tier";
		}
		return zahl(hack, "tiere").an() ? null : "Ziel friedliche Mobs ist aus";
	}

	/**
	 * Wirklich im selben Team? Viele Server stecken ALLE Spieler in ein Team (z. B. damit man nicht zusammenstößt oder
	 * für die Tab-Liste). Das zählt nur, wenn das Team Schläge untereinander verbietet.
	 */
	static boolean verbuendet(LocalPlayer p, Player s) {
		net.minecraft.world.scores.PlayerTeam team = p.getTeam();
		return team != null && team == s.getTeam() && !team.isAllowFriendlyFire();
	}

	/** Die drei Schalter für das Rechtsklick-Fenster. */
	static List<KachelOptionen.Option> schalter(String hack) {
		return List.of(
				new KachelOptionen.Schalter("Spieler", "Andere Spieler (nicht im Kreativ-/Zuschauermodus, nicht im eigenen Team).",
						zahl(hack, "spieler")::an, an -> zahl(hack, "spieler").setzen(an ? 1 : 0)),
				new KachelOptionen.Schalter("Feindliche Mobs", "Zombie, Skelett, Creeper, Spinne …",
						zahl(hack, "feinde")::an, an -> zahl(hack, "feinde").setzen(an ? 1 : 0)),
				new KachelOptionen.Schalter("Friedliche Mobs", "Kuh, Schwein, Schaf, Dorfbewohner … (deine zahmen Tiere nie).",
						zahl(hack, "tiere")::an, an -> zahl(hack, "tiere").setzen(an ? 1 : 0)));
	}
}
