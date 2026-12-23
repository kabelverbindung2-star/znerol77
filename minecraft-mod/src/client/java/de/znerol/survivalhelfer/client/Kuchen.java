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
 * Pie-Chart: winzig in einer Ecke, dieselben Dinge wie in der F3-Pie-Chart von Minecraft (Kisten, Endertruhen, Shulker,
 * Spawner, Trichter …). Zählt alle paar Sekunden neu. Liest nur, was dein Spiel schon geladen hat.
 */
final class Kuchen {
	private static final int[] FARBEN = {0xFFFF5555, 0xFF55AAFF, 0xFFFFCC33, 0xFF55DD55, 0xFFCC66FF, 0xFFFF9944, 0xFF44DDDD, 0xFF999999};

	private record Stueck(String name, int anzahl, double wert, int farbe) {
	}

	private static List<Stueck> stuecke = List.of();
	private static long naechstes;
	private Kuchen() {
	}

	/** Was in der F3-Pie-Chart unter "blockEntities" steht, auf Deutsch. Der Rest (Schilder, Glocken …) ist uninteressant. */
	private static String name(net.minecraft.world.level.block.entity.BlockEntity be) {
		return switch (net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()).getPath()) {
			case "chest" -> "Kisten";
			case "trapped_chest" -> "Redstone-Kisten";
			case "ender_chest" -> "Endertruhen";
			case "barrel" -> "Fässer";
			case "shulker_box" -> "Shulker";
			case "mob_spawner", "trial_spawner" -> "Spawner";
			case "vault" -> "Tresore";
			case "hopper" -> "Trichter";
			case "beacon" -> "Leuchtfeuer";
			case "enchanting_table" -> "Zaubertische";
			case "brewing_stand" -> "Braustände";
			case "furnace", "blast_furnace", "smoker" -> "Öfen";
			case "dispenser", "dropper", "crafter" -> "Werfer/Crafter";
			case "banner" -> "Banner";
			case "copper_golem_statue" -> null;
			default -> null;
		};
	}

	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		ClientLevel level = mc.level;
		if (!HelferState.kuchen || p == null || level == null || !Erlaubt.hier(mc)) {
			return;
		}
		long jetzt = System.currentTimeMillis();
		if (jetzt < naechstes) {
			return;
		}
		naechstes = jetzt + Einstellungen.KUCHEN_SEKUNDEN.wert() * 1000L;
		int weite = Einstellungen.KUCHEN_WEITE.wert();
		int cx = p.blockPosition().getX() >> 4, cz = p.blockPosition().getZ() >> 4;
		Map<String, Integer> summe = new HashMap<>();
		for (int x = cx - weite; x <= cx + weite; x++) {
			for (int z = cz - weite; z <= cz + weite; z++) {
				LevelChunk chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
				if (chunk == null) {
					continue;
				}
				for (net.minecraft.world.level.block.entity.BlockEntity be : chunk.getBlockEntities().values()) {
					String n = name(be);
					if (n != null) {
						summe.merge(n, 1, Integer::sum);
					}
				}
			}
		}
		List<Map.Entry<String, Integer>> l = new ArrayList<>(summe.entrySet());
		l.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
		List<Stueck> neu = new ArrayList<>();
		for (int i = 0; i < Math.min(6, l.size()); i++) {
			neu.add(new Stueck(l.get(i).getKey(), l.get(i).getValue(), l.get(i).getValue(), FARBEN[i]));
		}
		if (!neu.equals(stuecke)) {
			stuecke = neu;
		}
	}

	/** Klein und ohne Kasten: ein Ring, daneben Zahl und Name. Ist nichts da, steht da auch nichts. */
	static void zeichnen(GuiGraphicsExtractor g, Minecraft mc, Font font) {
		if (!HelferState.kuchen || mc.player == null || stuecke.isEmpty()) {
			return;
		}
		int ring = 18, zeile = 8;
		float breite = 0;
		for (Stueck s : stuecke) {
			breite = Math.max(breite, Stil.breite(s.anzahl() + " " + s.name(), 7F, false));
		}
		int hoehe = Math.max(ring, stuecke.size() * zeile);
		int ecke = Einstellungen.KUCHEN_ECKE.wert();
		boolean rechts = ecke <= 1;
		float x = rechts ? g.guiWidth() - 5 - ring : 5;
		int y0 = ecke == 0 || ecke == 2 ? 6 : g.guiHeight() - hoehe - 6;
		float tx = rechts ? x - 4 - breite : x + ring + 4;
		HelferHud.besetzt((int) Math.min(x, tx) - 2, y0 - 2, (int) Math.max(x + ring, tx + breite) + 2, y0 + hoehe + 2);
		if (gemalt != stuecke) {
			gemalt = stuecke;
			malen();
		}
		float ry = y0 + (hoehe - ring) / 2F;
		Stil.bild(g, BILD, x, ry, x + ring, ry + ring);
		float y = y0 + (hoehe - stuecke.size() * zeile) / 2F + 1;
		for (Stueck s : stuecke) {
			String zahl = String.valueOf(s.anzahl());
			String text = " " + s.name();
			float bz = Stil.breite(zahl, 7F, true);
			float nx = rechts ? x - 4 - bz - Stil.breite(text, 7F, false) : tx;
			Stil.text(g, zahl, nx, y, 7F, true, s.farbe());
			Stil.text(g, text, nx + bz, y, 7F, false, 0xE0FFFFFF);
			y += zeile;
		}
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
