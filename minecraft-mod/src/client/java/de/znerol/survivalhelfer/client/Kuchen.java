package de.znerol.survivalhelfer.client;

import de.znerol.survivalhelfer.HelferState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.mojang.blaze3d.platform.NativeImage;
import de.znerol.survivalhelfer.SurvivalHelfer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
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
		int breite = 154;
		int hoehe = 14 + Math.max(2 * r, stuecke.size() * 10) + 15;
		int ecke = Einstellungen.KUCHEN_ECKE.wert();
		int x0 = ecke == 0 || ecke == 1 ? g.guiWidth() - breite - 10 : 10;
		int y0 = ecke == 0 || ecke == 2 ? 10 + (ecke == 0 ? 40 : 0) : g.guiHeight() - hoehe - (ecke == 1 ? 40 : 60);
		HelferHud.besetzt(x0 - 6, y0 - 6, x0 + breite + 6, y0 + hoehe + 3);
		Stil.rund(g, x0 - 6, y0 - 6, x0 + breite + 6, y0 + hoehe + 3, 6, 0xD0101014);
		Stil.rahmen(g, x0 - 6, y0 - 6, x0 + breite + 6, y0 + hoehe + 3, 6, HelferMenu.RAND_HELL);
		long rest = Math.max(0, (naechstes - System.currentTimeMillis()) / 1000);
		Stil.text(g, "Pie-Chart", x0, y0, Stil.NORMAL, true, 0xFFFFFFFF);
		String zeit = summe != null ? "zählt …" : "neu in " + rest + " s";
		Stil.text(g, zeit, x0 + breite - Stil.breite(zeit, 7.5F, false), y0 + 1.5F, 7.5F, false, HelferMenu.GRAU);
		int ky = y0 + 14 + Math.max(0, stuecke.size() * 10 - 2 * r) / 2;
		if (stuecke.isEmpty()) {
			Stil.mitte(g, "nichts", x0 + r, ky + r - 4, 0xFF888888);
		} else {
			if (gemalt != stuecke) {
				gemalt = stuecke;
				malen();
			}
			Stil.bild(g, BILD, x0, ky, x0 + 2 * r, ky + 2 * r);
		}
		// Legende rechts
		float ly = y0 + 14 + Math.max(0, 2 * r - stuecke.size() * 10) / 2F;
		for (Stueck s : stuecke) {
			Stil.rund(g, x0 + 2 * r + 9, ly + 1, x0 + 2 * r + 15, ly + 7, 3, s.farbe());
			String zahl = s.anzahl() + "×";
			Stil.text(g, zahl, x0 + 2 * r + 19, ly + 0.5F, 8.5F, true, 0xFFFFFFFF);
			float nx = x0 + 2 * r + 22 + Stil.breite(zahl, 8.5F, true);
			Stil.text(g, Stil.kurz(s.name(), x0 + breite - nx, 8.5F, false), nx, ly + 0.5F, 8.5F, false, 0xFFDDDDDD);
			ly += 10;
		}
		Stil.text(g, Stil.kurz(urteil, breite, 8.5F, true), x0, y0 + hoehe - 8, 8.5F, true, urteilFarbe);
	}

	private static final Identifier BILD = Identifier.fromNamespaceAndPath(SurvivalHelfer.MOD_ID, "stil/pie");
	private static final int KANTE = 192;
	private static List<Stueck> gemalt;
	private static DynamicTexture textur;

	/** Malt den Ring einmal neu, wenn sich die Zahlen ändern (glatte Kanten durch 3x3 Punkte je Pixel). */
	private static void malen() {
		if (textur == null) {
			textur = new DynamicTexture(() -> "pie", new NativeImage(KANTE, KANTE, false));
			Minecraft.getInstance().getTextureManager().register(BILD, textur);
		}
		double gesamt = 0;
		for (Stueck s : stuecke) {
			gesamt += s.wert();
		}
		double m = KANTE / 2.0;
		for (int x = 0; x < KANTE; x++) {
			for (int y = 0; y < KANTE; y++) {
				int n = 0, rot = 0, gruen = 0, blau = 0;
				for (int p = 0; p < 9; p++) {
					double dx = x + (p % 3 + 0.5) / 3 - m, dy = y + (p / 3 + 0.5) / 3 - m;
					double a = Math.hypot(dx, dy);
					if (a > m || a < m * 0.52) {
						continue;
					}
					double w = (Math.atan2(dx, -dy) + 2 * Math.PI) % (2 * Math.PI) / (2 * Math.PI) * gesamt;
					int f = stuecke.getLast().farbe();
					for (Stueck s : stuecke) {
						w -= s.wert();
						if (w <= 0) {
							f = s.farbe();
							break;
						}
					}
					n++;
					rot += f >> 16 & 255;
					gruen += f >> 8 & 255;
					blau += f & 255;
				}
				textur.getPixels().setPixel(x, y, n == 0 ? 0 : 255 * n / 9 << 24 | rot / n << 16 | gruen / n << 8 | blau / n);
			}
		}
		textur.upload();
	}
}
