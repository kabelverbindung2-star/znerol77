package de.znerol.survivalhelfer.client;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexConsumer;
import de.znerol.survivalhelfer.SurvivalHelfer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2f;

/**
 * Das Aussehen vom Saskia Client: glatte Schrift (Inter, wie im Launcher), runde Ecken, Schatten, Verläufe, weiche
 * Übergänge. Alles wird in echten Bildschirm-Pixeln gezeichnet, darum ist es bei jeder GUI-Größe scharf.
 * Schriftgröße {@link #NORMAL} ist so hoch wie die normale Minecraft-Schrift.
 */
final class Stil {
	static final float NORMAL = 9.6F;
	static final float KLEIN = 8F;
	static final float TITEL = 15F;

	/** Größter und kleinster Eck-Radius, für den es Bilder gibt (echte Pixel). */
	private static final int MAX_RADIUS = 48;
	private static final int SCHATTEN = 32;

	/** Größe vom Menü (echte Pixel je Einheit), 0 = gerade kein Menü (dann gilt die GUI-Größe). */
	static float menue;

	private static final Map<String, Identifier> BILDER = new HashMap<>();
	private static final Map<Integer, Style> SCHRIFTEN = new HashMap<>();

	private Stil() {
	}

	private static int gui() {
		return Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
	}

	private static float skala() {
		return menue > 0 ? menue : gui();
	}

	// ---------------------------------------------------------------- Schrift

	private static Style schrift(int px, boolean fett) {
		int p = Math.max(8, Math.min(44, px));
		return SCHRIFTEN.computeIfAbsent(fett ? -p : p, k -> Style.EMPTY.withFont(new FontDescription.Resource(
				Identifier.fromNamespaceAndPath(SurvivalHelfer.MOD_ID, (fett ? "b" : "m") + p))));
	}

	/** Kann die glatte Schrift alle Zeichen? Sonst (z. B. Chinesisch, Emojis) die normale Minecraft-Schrift. */
	private static boolean kann(String s) {
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c < 0x180 || c >= 0x370 && c < 0x460 || c >= 0x2010 && c <= 0x2026 || "‹›₀₁₂₃₄⁰¹²³⁴⁺⁻€™←↑→↓−■▲▼◆●★☆♥❤✓✗".indexOf(c) >= 0) {
				continue;
			}
			return false;
		}
		return true;
	}

	/** Breite in Einheiten (Menü oder GUI). */
	static int breite(String s) {
		return (int) Math.ceil(breite(s, NORMAL, false));
	}

	static int breite(Component c) {
		return (int) Math.ceil(breite(c.getString(), NORMAL, c.getStyle().isBold()));
	}

	static float breite(String s, float groesse, boolean fett) {
		Font font = Minecraft.getInstance().font;
		if (!kann(s)) {
			return font.width(s) * groesse / NORMAL;
		}
		float k = skala();
		int px = Math.max(8, Math.min(44, Math.round(groesse * k)));
		return font.width(Component.literal(s).withStyle(schrift(px, fett))) / k;
	}

	/** Kürzt auf eine Breite, mit „…“ am Ende. */
	static String kurz(String s, int breite) {
		return kurz(s, breite, NORMAL, false);
	}

	static String kurz(String s, float breite, float groesse, boolean fett) {
		if (breite(s, groesse, fett) <= breite) {
			return s;
		}
		int von = 0, bis = s.length();
		while (von < bis) {
			int m = (von + bis + 1) / 2;
			if (breite(s.substring(0, m).stripTrailing() + "…", groesse, fett) <= breite) {
				von = m;
			} else {
				bis = m - 1;
			}
		}
		return von == 0 ? "" : s.substring(0, von).stripTrailing() + "…";
	}

	/** Bricht Text in Zeilen um. */
	static java.util.List<String> umbrechen(String text, float breite, float groesse) {
		java.util.List<String> zeilen = new java.util.ArrayList<>();
		for (String absatz : text.split("\n")) {
			StringBuilder z = new StringBuilder();
			for (String wort : absatz.split(" ")) {
				if (!z.isEmpty() && breite(z + " " + wort, groesse, false) > breite) {
					zeilen.add(z.toString());
					z.setLength(0);
				}
				z.append(z.isEmpty() ? "" : " ").append(wort);
			}
			zeilen.add(z.toString());
		}
		return zeilen;
	}

	static void text(GuiGraphicsExtractor g, String s, float x, float y, int farbe) {
		text(g, s, x, y, NORMAL, false, farbe);
	}

	static void text(GuiGraphicsExtractor g, Component c, float x, float y, int farbe) {
		text(g, c.getString(), x, y, NORMAL, c.getStyle().isBold(), farbe);
	}

	static void mitte(GuiGraphicsExtractor g, String s, float x, float y, int farbe) {
		mitte(g, s, x, y, NORMAL, false, farbe);
	}

	static void mitte(GuiGraphicsExtractor g, Component c, float x, float y, int farbe) {
		mitte(g, c.getString(), x, y, NORMAL, c.getStyle().isBold(), farbe);
	}

	static void mitte(GuiGraphicsExtractor g, String s, float x, float y, float groesse, boolean fett, int farbe) {
		text(g, s, x - breite(s, groesse, fett) / 2, y, groesse, fett, farbe);
	}

	/** y = Oberkante der Großbuchstaben (wie bei der Minecraft-Schrift). Im HUD mit feinem Schatten. */
	static void text(GuiGraphicsExtractor g, String s, float x, float y, float groesse, boolean fett, int farbe) {
		if ((farbe >>> 24) < 8 || s.isEmpty()) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		var pose = g.pose();
		if (!kann(s) || pose.m01() != 0 || pose.m10() != 0) {
			pose.pushMatrix();
			pose.translate(x, y);
			pose.scale(groesse / NORMAL, groesse / NORMAL);
			g.text(font, s, 0, 0, farbe, menue <= 0);
			pose.popMatrix();
			return;
		}
		int gui = gui();
		float k = pose.m00() * gui;
		int px = Math.max(8, Math.min(44, Math.round(groesse * k)));
		// Grundlinie: Großbuchstaben sind 0,727 der Schriftgröße hoch
		int bx = Math.round((pose.m00() * x + pose.m20()) * gui);
		int by = Math.round((pose.m11() * y + pose.m21()) * gui + px * 0.727F);
		Component c = Component.literal(s).withStyle(schrift(px, fett));
		pose.pushMatrix();
		pose.identity().scale(1F / gui, 1F / gui);
		if (menue <= 0) {
			int v = Math.max(1, Math.round(px / 14F));
			g.text(font, c, bx + v, by - 7 + v, (farbe >>> 24) * 3 / 4 << 24, false);
		}
		g.text(font, c, bx, by - 7, farbe, false);
		pose.popMatrix();
	}

	// ---------------------------------------------------------------- Flächen

	/** Rechnet auf echte Pixel um: {x1, y1, x2, y2, Faktor*1000}. */
	private static int[] echt(GuiGraphicsExtractor g, float x1, float y1, float x2, float y2) {
		Matrix3x2f m = g.pose();
		int gui = gui();
		return new int[] {Math.round((m.m00() * x1 + m.m20()) * gui), Math.round((m.m11() * y1 + m.m21()) * gui),
				Math.round((m.m00() * x2 + m.m20()) * gui), Math.round((m.m11() * y2 + m.m21()) * gui),
				Math.round(m.m00() * gui * 1000)};
	}

	/** Runde Fläche in einer Farbe. */
	static void rund(GuiGraphicsExtractor g, float x1, float y1, float x2, float y2, float radius, int farbe) {
		verlauf(g, x1, y1, x2, y2, radius, farbe, farbe);
	}

	/** Runde Fläche mit Farbverlauf von links nach rechts. */
	static void verlauf(GuiGraphicsExtractor g, float x1, float y1, float x2, float y2, float radius, int links, int rechts) {
		int[] e = echt(g, x1, y1, x2, y2);
		int b = e[2] - e[0], h = e[3] - e[1];
		if (b <= 0 || h <= 0) {
			return;
		}
		int r = Math.min(MAX_RADIUS, Math.min(Math.round(radius * e[4] / 1000F), Math.min(b, h) / 2));
		form(g, kreis(Math.max(1, r)), e, r, 0.5F, 0.5F, links, rechts, true);
	}

	/** Dünner runder Rahmen (innen an der Kante). */
	static void rahmen(GuiGraphicsExtractor g, float x1, float y1, float x2, float y2, float radius, int farbe) {
		int[] e = echt(g, x1, y1, x2, y2);
		int b = e[2] - e[0], h = e[3] - e[1];
		if (b <= 2 || h <= 2) {
			return;
		}
		int s = Math.max(1, Math.round(e[4] / 1800F));
		int r = Math.max(1, Math.min(MAX_RADIUS, Math.min(Math.round(radius * e[4] / 1000F), Math.min(b, h) / 2)));
		form(g, ring(r, s), e, r, 0.5F, 0.5F, farbe, farbe, false);
	}

	/** Weicher Schatten um ein Rechteck herum ({@code weite} Einheiten breit). Auch als Leuchten in einer Farbe. */
	static void schatten(GuiGraphicsExtractor g, float x1, float y1, float x2, float y2, float weite, int farbe) {
		int[] e = echt(g, x1 - weite, y1 - weite, x2 + weite, y2 + weite);
		int w = Math.min(Math.round(2 * weite * e[4] / 1000F), Math.min(e[2] - e[0], e[3] - e[1]) / 2);
		if (w > 0) {
			form(g, schattenBild(), e, w, SCHATTEN / (2F * SCHATTEN + 2), (SCHATTEN + 2) / (2F * SCHATTEN + 2), farbe, farbe, true);
		}
	}

	/**
	 * Zeichnet ein Bild in neun Teilen (Ecken bleiben, Mitte wird gestreckt) als ein einziges Teil. Minecraft rundet
	 * die Grenzen von halben GUI-Pixeln ab und vertauscht dann manchmal die Reihenfolge; hier wird aufgerundet.
	 */
	private static void form(GuiGraphicsExtractor g, Identifier bild, int[] e, int r, float u1, float u2, int links, int rechts,
			boolean mitte) {
		float f = 1F / gui();
		ScreenRectangle schnitt = g.scissorStack.peek();
		int x0 = Mth.floor(e[0] * f), y0 = Mth.floor(e[1] * f);
		ScreenRectangle grenzen = new ScreenRectangle(x0, y0, Mth.ceil(e[2] * f) - x0, Mth.ceil(e[3] * f) - y0);
		if (schnitt != null) {
			grenzen = grenzen.intersection(schnitt);
		}
		if (grenzen == null) {
			return;
		}
		TextureSetup textur = TextureSetup.singleTexture(Minecraft.getInstance().getTextureManager().getTexture(bild).getTextureView(),
				RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
		g.guiRenderState.addGuiElement(new Form(textur, new float[] {e[0] * f, (e[0] + r) * f, (e[2] - r) * f, e[2] * f},
				new float[] {e[1] * f, (e[1] + r) * f, (e[3] - r) * f, e[3] * f}, new float[] {0, u1, u2, 1}, links, rechts, mitte,
				schnitt, grenzen));
	}

	private record Form(TextureSetup textureSetup, float[] xs, float[] ys, float[] uv, int links, int rechts, boolean mitte,
			ScreenRectangle scissorArea, ScreenRectangle bounds) implements GuiElementRenderState {
		private static final Matrix3x2f GERADE = new Matrix3x2f();

		@Override
		public RenderPipeline pipeline() {
			return RenderPipelines.GUI_TEXTURED;
		}

		@Override
		public void buildVertices(VertexConsumer v) {
			for (int i = 0; i < 3; i++) {
				for (int j = 0; j < 3; j++) {
					if (xs[i + 1] > xs[i] && ys[j + 1] > ys[j] && (mitte || i != 1 || j != 1)) {
						ecke(v, i, j);
						ecke(v, i, j + 1);
						ecke(v, i + 1, j + 1);
						ecke(v, i + 1, j);
					}
				}
			}
		}

		private void ecke(VertexConsumer v, int i, int j) {
			int farbe = links == rechts ? links : mischen(links, rechts, (xs[i] - xs[0]) / (xs[3] - xs[0]));
			v.addVertexWith2DPose(GERADE, xs[i], ys[j]).setUv(uv[i], uv[j]).setColor(farbe);
		}
	}

	/** Meldung in einem runden dunklen Kasten, Mitte bei x, Oberkante bei y. Gibt die Höhe zurück. */
	static float meldung(GuiGraphicsExtractor g, String titel, String zeile, float x, float y, int farbe) {
		float b = Math.max(breite(titel, 11, true), zeile == null ? 0 : breite(zeile, KLEIN, false)) + 20;
		float h = zeile == null ? 20 : 31;
		schatten(g, x - b / 2, y + 2, x + b / 2, y + h + 2, 8, 0x80000000);
		rund(g, x - b / 2, y, x + b / 2, y + h, 7, 0xE0101014);
		rahmen(g, x - b / 2, y, x + b / 2, y + h, 7, deck(farbe, 0.7F));
		mitte(g, titel, x, y + 6, 11, true, farbe);
		if (zeile != null) {
			mitte(g, zeile, x, y + 19, KLEIN, false, 0xFFC8C8D0);
		}
		return h;
	}

	/** Ein eigenes Bild (z. B. der Pie-Chart), geglättet. */
	static void bild(GuiGraphicsExtractor g, Identifier bild, float x1, float y1, float x2, float y2) {
		form(g, bild, echt(g, x1, y1, x2, y2), 0, 0, 1, 0xFFFFFFFF, 0xFFFFFFFF, true);
	}

	/** Dasselbe Bild eingefärbt. */
	static void bild(GuiGraphicsExtractor g, Identifier bild, float x1, float y1, float x2, float y2, int farbe) {
		form(g, bild, echt(g, x1, y1, x2, y2), 0, 0, 1, farbe, farbe, true);
	}

	/** Haarlinie waagerecht, immer gleich dünn. */
	static void linie(GuiGraphicsExtractor g, float x1, float y, float x2, int farbe) {
		int[] e = echt(g, x1, y, x2, y);
		e[3] = e[1] + Math.max(1, Math.round(e[4] / 1800F));
		form(g, kreis(1), e, 0, 0.5F, 0.5F, farbe, farbe, true);
	}

	/** Schalter (24 x 13). {@code t}: 0 = aus, 1 = an, dazwischen auf dem Weg. */
	static void schalter(GuiGraphicsExtractor g, float x, float y, float t, boolean drauf) {
		int aus = drauf ? 0xFF3A3A46 : 0xFF2B2B35;
		verlauf(g, x, y, x + 24, y + 13, 6.5F, mischen(aus, HelferMenu.AKZENT, t), mischen(aus, HelferMenu.AKZENT2, t));
		float kx = x + 2 + 11 * t;
		rund(g, kx, y + 2, kx + 9, y + 11, 4.5F, mischen(0xFFA1A1AA, 0xFFFFFFFF, t));
	}

	/** Lupe, gezeichnet (gibt es in der Schrift nicht). */
	static void lupe(GuiGraphicsExtractor g, float x, float y, int farbe) {
		rahmen(g, x, y, x + 6.5F, y + 6.5F, 3.25F, farbe);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x + 5.6F, y + 5.2F);
		pose.rotate((float) Math.toRadians(45));
		g.fill(0, 0, 4, 1, farbe);
		pose.popMatrix();
	}

	/** Kreuz zum Löschen, Mitte bei x/y. */
	static void kreuz(GuiGraphicsExtractor g, float x, float y, int farbe) {
		var pose = g.pose();
		for (int w = 45; w <= 135; w += 90) {
			pose.pushMatrix();
			pose.translate(x, y);
			pose.rotate((float) Math.toRadians(w));
			pose.translate(0, -0.5F);
			g.fill(-4, 0, 4, 1, farbe);
			pose.popMatrix();
		}
	}

	// ---------------------------------------------------------------- Farben und Bewegung

	static int mischen(int a, int b, float t) {
		float n = Math.max(0, Math.min(1, t));
		int o = 0;
		for (int s = 0; s <= 24; s += 8) {
			o |= Math.round((a >>> s & 255) * (1 - n) + (b >>> s & 255) * n) << s;
		}
		return o;
	}

	/** Farbe mit anderer Deckkraft (0–1). */
	static int deck(int farbe, float t) {
		return farbe & 0xFFFFFF | Math.round((farbe >>> 24) * Math.max(0, Math.min(1, t))) << 24;
	}

	private static final Map<String, float[]> BEWEGUNG = new HashMap<>();
	private static long bildZeit = System.nanoTime();
	private static float vergangen;

	/** Einmal pro Bild aufrufen: misst die Zeit für die weichen Übergänge. */
	static void neuesBild() {
		long jetzt = System.nanoTime();
		vergangen = Math.min(0.1F, (jetzt - bildZeit) / 1e9F);
		bildZeit = jetzt;
	}

	/** Geht weich von 0 nach 1 (an) und zurück (aus), gemerkt unter einem Namen. */
	static float weich(String name, boolean an, float sekunden) {
		float ziel = an ? 1 : 0;
		float[] w = BEWEGUNG.computeIfAbsent(name, n -> new float[] {ziel});
		float schritt = vergangen / sekunden;
		w[0] = w[0] < ziel ? Math.min(ziel, w[0] + schritt) : Math.max(ziel, w[0] - schritt);
		return w[0] * w[0] * (3 - 2 * w[0]);
	}

	/** Neu anfangen (z. B. wenn ein Fenster aufgeht). */
	static void vonVorn(String name) {
		BEWEGUNG.put(name, new float[] {0});
	}

	// ---------------------------------------------------------------- Bilder für Ecken und Schatten

	private interface Deckung {
		double bei(double x, double y);
	}

	private static Identifier bild(String name, int groesse, Deckung d) {
		return BILDER.computeIfAbsent(name, n -> {
			NativeImage b = new NativeImage(groesse, groesse, false);
			for (int x = 0; x < groesse; x++) {
				for (int y = 0; y < groesse; y++) {
					double a = Math.max(0, Math.min(1, d.bei(x + 0.5, y + 0.5)));
					b.setPixel(x, y, (int) Math.round(a * 255) << 24 | 0xFFFFFF);
				}
			}
			Identifier id = Identifier.fromNamespaceAndPath(SurvivalHelfer.MOD_ID, "stil/" + n);
			Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "stil " + n, b));
			return id;
		});
	}

	private static Identifier kreis(int r) {
		return bild("kreis" + r, 2 * r, (x, y) -> r - Math.hypot(x - r, y - r) + 0.5);
	}

	private static Identifier ring(int r, int s) {
		return bild("ring" + r + "_" + s, 2 * r, (x, y) -> {
			double a = Math.hypot(x - r, y - r);
			return Math.min(r - a + 0.5, a - (r - s) + 0.5);
		});
	}

	private static Identifier schattenBild() {
		double m = SCHATTEN + 1;
		return bild("schatten", 2 * SCHATTEN + 2, (x, y) -> {
			double dx = Math.max(0, Math.abs(x - m) - 1), dy = Math.max(0, Math.abs(y - m) - 1);
			double t = Math.max(0, 1 - Math.hypot(dx, dy) / SCHATTEN);
			return t * t * (3 - 2 * t);
		});
	}
}
