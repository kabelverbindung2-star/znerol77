package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Pie-Chart (seit 1.41.0): Tortendiagramm im HUD, was Auffälliges in der Nähe ist (Kisten, Shulker, Endertruhen,
 * Kolben, Rahmen, Obsidian, Kupfer …) und darunter eine Einschätzung (BASE! / Base? / Kann sein / Bauwerk / nichts).
 * Zählt alle paar Sekunden neu (einstellbar). Liest nur, was dein Spiel schon geladen hat.
 */
final class Kuchen {
	private static final int[] FARBEN = {0xFFFF5555, 0xFF55AAFF, 0xFFFFCC33, 0xFF55DD55, 0xFFCC66FF, 0xFFFF9944, 0xFF44DDDD, 0xFF999999};

	private record Stueck(String name, int anzahl, double wert, int farbe) {
	}

	private static List<Stueck> stuecke = List.of();
	private static String urteil = "zählt …";
	private static int urteilFarbe = 0xFFAAAAAA;
	private static long naechstes;
	// laufende Zählung
	private static List<long[]> warteschlange = new ArrayList<>();
	private static Map<String, Integer> summe;
	private static double punkte;
	private static double stark;
	private static Map<String, Integer> bauwerke;

	private Kuchen() {
	}

	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		ClientLevel level = mc.level;
		if (!HelferState.kuchen || p == null || level == null || !Erlaubt.hier(mc)) {
			return;
		}
		long jetzt = System.currentTimeMillis();
		if (warteschlange.isEmpty() && summe == null && jetzt >= naechstes) {
			// neue Runde
			int weite = Einstellungen.KUCHEN_WEITE.wert();
			int cx = p.blockPosition().getX() >> 4, cz = p.blockPosition().getZ() >> 4;
			for (int x = cx - weite; x <= cx + weite; x++) {
				for (int z = cz - weite; z <= cz + weite; z++) {
					warteschlange.add(new long[] {x, z});
				}
			}
			summe = new HashMap<>();
			bauwerke = new HashMap<>();
			punkte = 0;
			stark = 0;
		}
		if (summe == null) {
			return;
		}
		for (int i = 0; i < 6 && !warteschlange.isEmpty(); i++) {
			long[] k = warteschlange.remove(warteschlange.size() - 1);
			LevelChunk chunk = level.getChunkSource().getChunk((int) k[0], (int) k[1], ChunkStatus.FULL, false);
			if (chunk == null) {
				continue;
			}
			BaseEsp.Stat s = BaseEsp.statistik(level, chunk);
			if (s == null) {
				continue;
			}
			s.dinge().forEach((n, c) -> summe.merge(n, c, Integer::sum));
			punkte += Math.max(0, s.punkte());
			stark += Math.max(0, s.stark());
			if (s.bauwerk() != null) {
				bauwerke.merge(s.bauwerk(), 1, Integer::sum);
			}
		}
		if (warteschlange.isEmpty()) {
			fertig(mc);
			summe = null;
			naechstes = System.currentTimeMillis() + Einstellungen.KUCHEN_SEKUNDEN.wert() * 1000L;
		}
	}

	private static void fertig(Minecraft mc) {
		List<Map.Entry<String, Integer>> l = new ArrayList<>(summe.entrySet());
		l.removeIf(e -> e.getValue() <= 0);
		l.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
		List<Stueck> neu = new ArrayList<>();
		int rest = 0;
		for (int i = 0; i < l.size(); i++) {
			Map.Entry<String, Integer> e = l.get(i);
			if (i < 7) {
				// Wurzel: damit 3 Endertruhen neben 2000 Netherrack noch zu sehen sind
				neu.add(new Stueck(e.getKey(), e.getValue(), Math.sqrt(e.getValue()), FARBEN[i]));
			} else {
				rest += e.getValue();
			}
		}
		if (rest > 0) {
			neu.add(new Stueck("Rest", rest, Math.sqrt(rest), FARBEN[7]));
		}
		stuecke = neu;
		int schwelle = Einstellungen.BASE_PUNKTE.wert();
		String bauwerk = bauwerke.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
		boolean nether = mc.level.dimension() == net.minecraft.world.level.Level.NETHER;
		boolean end = mc.level.dimension() == net.minecraft.world.level.Level.END;
		if (stark >= schwelle) {
			urteil = "BASE! (" + (int) stark + " sichere Punkte)";
			urteilFarbe = 0xFFFF5555;
		} else if (bauwerk != null) {
			urteil = "Wohl: " + bauwerk + (punkte >= schwelle ? " (keine Base)" : "");
			urteilFarbe = 0xFFBBBBBB;
		} else if (punkte >= schwelle) {
			urteil = "Base? (" + (int) punkte + " Punkte)";
			urteilFarbe = 0xFFFFAA00;
		} else if (punkte >= schwelle / 3.0) {
			urteil = "Kann sein (" + (int) punkte + " Punkte)";
			urteilFarbe = 0xFFFFFF55;
		} else {
			urteil = (nether ? "Nether: " : end ? "End: " : "") + "nichts Besonderes";
			urteilFarbe = 0xFF888888;
		}
	}

	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font) {
		if (!HelferState.kuchen || mc.player == null) {
			return;
		}
		int r = 26;
		int breite = 150;
		int hoehe = 2 * r + 14 + Math.max(0, stuecke.size() * 10 - 2 * r) + 12;
		int ecke = Einstellungen.KUCHEN_ECKE.wert();
		int x0 = ecke == 0 || ecke == 1 ? g.guiWidth() - breite - 6 : 6;
		int y0 = ecke == 0 || ecke == 2 ? 6 + (ecke == 0 ? 40 : 0) : g.guiHeight() - hoehe - (ecke == 1 ? 40 : 60);
		g.fill(x0 - 3, y0 - 3, x0 + breite + 3, y0 + hoehe + 3, 0x88000000);
		long rest = Math.max(0, (naechstes - System.currentTimeMillis()) / 1000);
		g.text(font, "Pie-Chart" + (summe != null ? " (zählt …)" : " (neu in " + rest + " s)"), x0, y0, 0xFFFFFFFF);
		int mx = x0 + r, my = y0 + 12 + r;
		double gesamt = 0;
		for (Stueck s : stuecke) {
			gesamt += s.wert();
		}
		if (gesamt > 0) {
			// Kuchen Zeile für Zeile: gleiche Farbe am Stück füllen
			for (int dy = -r; dy <= r; dy++) {
				int halb = (int) Math.sqrt(r * r - dy * dy);
				int start = -halb;
				int farbeVorher = 0;
				for (int dx = -halb; dx <= halb + 1; dx++) {
					int farbe = 0;
					if (dx <= halb) {
						double w = (Math.atan2(dx, -dy) + 2 * Math.PI) % (2 * Math.PI) / (2 * Math.PI) * gesamt;
						for (Stueck s : stuecke) {
							w -= s.wert();
							if (w <= 0) {
								farbe = s.farbe();
								break;
							}
						}
					}
					if (farbe != farbeVorher) {
						if (farbeVorher != 0) {
							g.fill(mx + start, my + dy, mx + dx, my + dy + 1, farbeVorher);
						}
						start = dx;
						farbeVorher = farbe;
					}
				}
			}
		} else {
			g.text(font, "nichts", mx - 12, my - 4, 0xFF888888);
		}
		// Legende rechts
		int ly = y0 + 12;
		for (Stueck s : stuecke) {
			g.fill(x0 + 2 * r + 6, ly + 1, x0 + 2 * r + 12, ly + 7, s.farbe());
			g.text(font, font.plainSubstrByWidth(s.anzahl() + "x " + s.name(), breite - 2 * r - 14), x0 + 2 * r + 15, ly, 0xFFDDDDDD);
			ly += 10;
		}
		g.text(font, font.plainSubstrByWidth(urteil, breite), x0, y0 + hoehe - 10, urteilFarbe);
	}
}
