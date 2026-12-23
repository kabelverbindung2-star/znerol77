package de.znerol.survivalhelfer.client;

import java.util.Arrays;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3x2f;

/**
 * Glatte Linien und Flächen in der Welt (ESP-Kästen, Wege, Strahlen, Pfeile). Alles aus einem Bild kommt in ein
 * einziges Zeichen-Teil, das unter allen Schildern liegt – das ist schnell, auch bei vielen Kästen. Glatte Kanten
 * entstehen dadurch, dass jede Linie einen einen Pixel breiten, durchsichtig werdenden Rand hat.
 */
final class Leinwand {
	private static final double NAH = 0.1;
	private static final int[][] KANTEN = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
	/** Die 6 Seiten (Ecken im Kreis) in der Reihenfolge -x, +x, -y, +y, -z, +z. */
	private static final int[][] SEITEN = {{0, 2, 6, 4}, {1, 3, 7, 5}, {0, 1, 5, 4}, {2, 3, 7, 6}, {0, 1, 3, 2}, {4, 5, 7, 6}};

	private static Bild jetzt;
	private static float rand = 1;
	private static double breite, hoehe, skala;
	private static double cx, cy, cz, fx, fy, fz, rx, rz, ux, uy, uz;

	private Leinwand() {
	}

	/** Alle Vierecke von einem Bild: je Ecke x, y und Farbe. */
	private static final class Bild implements GuiElementRenderState {
		private static final Matrix3x2f GERADE = new Matrix3x2f();
		private static int groesse = 4096;
		private float[] orte = new float[groesse * 2];
		private int[] farben = new int[groesse];
		private int n;
		private final ScreenRectangle grenzen;

		Bild(ScreenRectangle grenzen) {
			this.grenzen = grenzen;
			ecke(0, 0, 0); // nie ganz leer, das mag Minecraft nicht
			ecke(0, 1, 0);
			ecke(1, 1, 0);
			ecke(1, 0, 0);
		}

		void ecke(double x, double y, int farbe) {
			if (n == farben.length) {
				farben = Arrays.copyOf(farben, n * 2);
				orte = Arrays.copyOf(orte, n * 4);
				groesse = Math.min(farben.length, 65536);
			}
			orte[n * 2] = (float) x;
			orte[n * 2 + 1] = (float) y;
			farben[n++] = farbe;
		}

		@Override
		public void buildVertices(VertexConsumer v) {
			for (int i = 0; i < n; i++) {
				v.addVertexWith2DPose(GERADE, orte[i * 2], orte[i * 2 + 1]).setColor(farben[i]);
			}
		}

		@Override
		public RenderPipeline pipeline() {
			return RenderPipelines.GUI;
		}

		@Override
		public TextureSetup textureSetup() {
			return TextureSetup.noTexture();
		}

		@Override
		public ScreenRectangle scissorArea() {
			return null;
		}

		@Override
		public ScreenRectangle bounds() {
			return grenzen;
		}
	}

	/** Am Anfang von jedem Bild: neue Leinwand anlegen und die Kamera merken. */
	static void anfang(GuiGraphicsExtractor g, Minecraft mc) {
		jetzt = new Bild(new ScreenRectangle(0, 0, g.guiWidth(), g.guiHeight()));
		g.guiRenderState.addGuiElement(jetzt);
		rand = 1F / Math.max(1, mc.getWindow().getGuiScale());
		Camera k = mc.gameRenderer.mainCamera();
		breite = g.guiWidth();
		hoehe = g.guiHeight();
		skala = hoehe / 2 / Math.tan(Math.toRadians(k.getFov()) / 2);
		cx = k.position().x;
		cy = k.position().y;
		cz = k.position().z;
		double yaw = Math.toRadians(k.yRot()), pitch = Math.toRadians(k.xRot());
		fx = -Math.sin(yaw) * Math.cos(pitch);
		fy = -Math.sin(pitch);
		fz = Math.cos(yaw) * Math.cos(pitch);
		rx = -Math.cos(yaw);
		rz = -Math.sin(yaw);
		ux = -rz * fy;
		uy = rz * fx - rx * fz;
		uz = rx * fy;
	}

	// ---------------------------------------------------------------- Bildschirm

	/** Viereck mit Farbe je Ecke. Dreht die Reihenfolge, wenn es andersherum läuft (sonst unsichtbar). */
	private static void viereck(double x0, double y0, int f0, double x1, double y1, int f1, double x2, double y2, int f2, double x3, double y3,
			int f3) {
		if (jetzt == null) {
			return;
		}
		double flaeche = (x2 - x0) * (y3 - y1) - (x3 - x1) * (y2 - y0);
		if (flaeche <= 0) {
			jetzt.ecke(x0, y0, f0);
			jetzt.ecke(x1, y1, f1);
			jetzt.ecke(x2, y2, f2);
			jetzt.ecke(x3, y3, f3);
		} else {
			jetzt.ecke(x0, y0, f0);
			jetzt.ecke(x3, y3, f3);
			jetzt.ecke(x2, y2, f2);
			jetzt.ecke(x1, y1, f1);
		}
	}

	/** Glatte Linie, {@code dicke} in GUI-Pixeln, Farbe von Anfang nach Ende. */
	static void linie(double x0, double y0, double x1, double y1, double dicke, int f0, int f1) {
		if (Math.max(x0, x1) < -20 || Math.max(y0, y1) < -20 || Math.min(x0, x1) > breite + 20 || Math.min(y0, y1) > hoehe + 20) {
			return;
		}
		double dx = x1 - x0, dy = y1 - y0;
		double l = Math.hypot(dx, dy);
		if (l < 0.01) {
			return;
		}
		double nx = -dy / l, ny = dx / l;
		double i = Math.max(0, dicke / 2 - rand / 2), a = dicke / 2 + rand / 2;
		int k0 = f0 & 0xFFFFFF, k1 = f1 & 0xFFFFFF;
		viereck(x0 + nx * a, y0 + ny * a, k0, x0 + nx * i, y0 + ny * i, f0, x1 + nx * i, y1 + ny * i, f1, x1 + nx * a, y1 + ny * a, k1);
		if (i > 0) {
			viereck(x0 + nx * i, y0 + ny * i, f0, x0 - nx * i, y0 - ny * i, f0, x1 - nx * i, y1 - ny * i, f1, x1 + nx * i, y1 + ny * i, f1);
		}
		viereck(x0 - nx * a, y0 - ny * a, k0, x0 - nx * i, y0 - ny * i, f0, x1 - nx * i, y1 - ny * i, f1, x1 - nx * a, y1 - ny * a, k1);
	}

	/** Weiches Leuchten entlang einer Linie: in der Mitte die Farbe, nach außen durchsichtig. */
	static void leuchten(double x0, double y0, double x1, double y1, double breite0, double breite1, int f0, int f1) {
		double dx = x1 - x0, dy = y1 - y0;
		double l = Math.hypot(dx, dy);
		if (l < 0.01) {
			return;
		}
		double nx = -dy / l, ny = dx / l;
		int k0 = f0 & 0xFFFFFF, k1 = f1 & 0xFFFFFF;
		for (int s = -1; s <= 1; s += 2) {
			viereck(x0, y0, f0, x1, y1, f1, x1 + nx * breite1 * s, y1 + ny * breite1 * s, k1, x0 + nx * breite0 * s, y0 + ny * breite0 * s, k0);
		}
	}

	/** Runder weicher Fleck (Leuchten am Boden, Punkt). {@code hart}: Anteil, der voll gefüllt ist. */
	static void fleck(double x, double y, double rBreit, double rHoch, double hart, int farbe) {
		int n = 24, k = farbe & 0xFFFFFF;
		for (int i = 0; i < n; i++) {
			double a = 2 * Math.PI * i / n, b = 2 * Math.PI * (i + 1) / n;
			double ax = Math.cos(a) * rBreit, ay = Math.sin(a) * rHoch, bx = Math.cos(b) * rBreit, by = Math.sin(b) * rHoch;
			viereck(x, y, farbe, x, y, farbe, x + ax * hart, y + ay * hart, farbe, x + bx * hart, y + by * hart, farbe);
			viereck(x + ax * hart, y + ay * hart, farbe, x + ax, y + ay, k, x + bx, y + by, k, x + bx * hart, y + by * hart, farbe);
		}
	}

	/** Gefülltes Vieleck (nach außen gewölbt) mit glattem Rand. Orte: x0, y0, x1, y1 … */
	static void vieleck(double[] p, int n, int farbe) {
		for (int i = 1; i + 1 < n; i++) {
			viereck(p[0], p[1], farbe, p[i * 2], p[i * 2 + 1], farbe, p[i * 2 + 2], p[i * 2 + 3], farbe, p[i * 2 + 2], p[i * 2 + 3], farbe);
		}
	}

	/** Raute als Zeichen für „hier“. */
	static void raute(double x, double y, double r, int farbe) {
		double[] aussen = {x, y - r - 1, x + r + 1, y, x, y + r + 1, x - r - 1, y};
		vieleck(aussen, 4, Stil.deck(0xFF08080C, (farbe >>> 24) / 255F * 0.8F));
		double[] innen = {x, y - r, x + r, y, x, y + r, x - r, y};
		vieleck(innen, 4, farbe);
		for (int i = 0; i < 4; i++) {
			int j = (i + 1) % 4;
			linie(innen[i * 2], innen[i * 2 + 1], innen[j * 2], innen[j * 2 + 1], rand, farbe, farbe);
		}
	}

	/** Pfeilspitze (wie bei einer Navigation) mit dunklem Rand, zeigt in Richtung {@code winkel}. */
	static void pfeilspitze(double x, double y, double winkel, double g, int farbe) {
		double c = Math.cos(winkel), s = Math.sin(winkel);
		double[] f = {1, 0, -0.75, 0.78, -0.38, 0, -0.75, -0.78}; // Spitze, unten, Kerbe, oben
		double[] p = new double[8];
		for (int i = 0; i < 4; i++) {
			p[i * 2] = x + (f[i * 2] * c - f[i * 2 + 1] * s) * g;
			p[i * 2 + 1] = y + (f[i * 2] * s + f[i * 2 + 1] * c) * g;
		}
		float t = (farbe >>> 24) / 255F;
		for (int i = 0; i < 4; i++) {
			int j = (i + 1) % 4;
			linie(p[i * 2], p[i * 2 + 1], p[j * 2], p[j * 2 + 1], 2.2, Stil.deck(0xFF08080C, 0.75F * t), Stil.deck(0xFF08080C, 0.75F * t));
		}
		int hell = Stil.mischen(farbe, farbe | 0xFFFFFF, 0.35F), dunkel = Stil.mischen(farbe, farbe & 0xFF000000, 0.2F);
		viereck(p[0], p[1], hell, p[6], p[7], hell, p[4], p[5], hell, p[4], p[5], hell);
		viereck(p[0], p[1], dunkel, p[4], p[5], dunkel, p[2], p[3], dunkel, p[2], p[3], dunkel);
		linie(p[0], p[1], p[6], p[7], rand, hell, hell);
		linie(p[6], p[7], p[4], p[5], rand, hell, hell);
		linie(p[0], p[1], p[2], p[3], rand, dunkel, dunkel);
		linie(p[2], p[3], p[4], p[5], rand, dunkel, dunkel);
	}

	// ---------------------------------------------------------------- Welt

	/** Ort in der Welt → {rechts, oben, vorne} aus Sicht der Kamera. */
	private static double[] blick(double x, double y, double z) {
		double vx = x - cx, vy = y - cy, vz = z - cz;
		return new double[] {vx * rx + vz * rz, vx * ux + vy * uy + vz * uz, vx * fx + vy * fy + vz * fz};
	}

	private static double sx(double[] b) {
		return breite / 2 + b[0] / b[2] * skala;
	}

	private static double sy(double[] b) {
		return hoehe / 2 - b[1] / b[2] * skala;
	}

	private static double[] schnitt(double[] a, double[] b) {
		double t = (NAH - a[2]) / (b[2] - a[2]);
		return new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, NAH};
	}

	/** Linie zwischen zwei Orten der Welt (wird abgeschnitten, was hinter dir liegt). */
	static void linie3(Vec3 a, Vec3 b, double dicke, int f0, int f1) {
		kante(blick(a.x, a.y, a.z), blick(b.x, b.y, b.z), dicke, f0, f1);
	}

	private static void kante(double[] a, double[] b, double dicke, int f0, int f1) {
		if (a[2] < NAH && b[2] < NAH) {
			return;
		}
		if (a[2] < NAH) {
			a = schnitt(a, b);
		} else if (b[2] < NAH) {
			b = schnitt(b, a);
		}
		linie(sx(a), sy(a), sx(b), sy(b), dicke, f0, f1);
	}

	/**
	 * Kasten in der Welt: zugewandte Seiten zart gefüllt, vordere Kanten kräftig, hintere schwach. {@code ecken}: Kanten
	 * nur an den Ecken (für Mobs und Spieler). Weit weg wird daraus eine kleine Raute, damit man es noch sieht.
	 */
	static void kasten(AABB k, int farbe, boolean ecken) {
		double mx = (k.minX + k.maxX) / 2, my = (k.minY + k.maxY) / 2, mz = (k.minZ + k.maxZ) / 2;
		double weit = Math.sqrt((mx - cx) * (mx - cx) + (my - cy) * (my - cy) + (mz - cz) * (mz - cz));
		double[] m = blick(mx, my, mz);
		double r = Math.max(k.getXsize(), Math.max(k.getYsize(), k.getZsize()));
		if (m[2] < -r) {
			return; // ganz hinter dir
		}
		// Übersicht „einfach“: Blöcke sind blass, bis du hinschaust
		float blick = ecken || !HelferHud.einfach() || m[2] <= 0 ? 1 : HelferHud.fokus(sx(m), sy(m));
		if (blick < 1) {
			farbe = Stil.deck(farbe, 0.3F + 0.7F * blick);
		}
		if (m[2] > 1 && r / m[2] * skala < 5) {
			raute(sx(m), sy(m), blick < 0.5F ? 1.4 : 2, farbe);
			return;
		}
		double[][] p = new double[8][];
		for (int i = 0; i < 8; i++) {
			p[i] = blick((i & 1) == 0 ? k.minX : k.maxX, (i & 2) == 0 ? k.minY : k.maxY, (i & 4) == 0 ? k.minZ : k.maxZ);
		}
		boolean[] vorne = {cx < k.minX, cx > k.maxX, cy < k.minY, cy > k.maxY, cz < k.minZ, cz > k.maxZ};
		float nah = (float) Math.min(1, Math.max(0, (weit - 0.8) / 3)); // steht man davor, soll es nicht die Sicht verdecken
		float grund = ecken ? 0.10F : 0.20F * blick;
		boolean[] sichtbar = new boolean[12];
		for (int s = 0; s < 6; s++) {
			if (!vorne[s]) {
				continue;
			}
			float hell = s == 3 ? 1.35F : s < 2 ? 0.8F : 1F;
			flaeche(p, SEITEN[s], Stil.deck(farbe, grund * hell * (0.35F + 0.65F * nah)));
			for (int e = 0; e < 12; e++) {
				boolean a = false, b = false;
				for (int c : SEITEN[s]) {
					a |= c == KANTEN[e][0];
					b |= c == KANTEN[e][1];
				}
				sichtbar[e] |= a && b;
			}
		}
		double dicke = Math.max(0.65, Math.min(1.5, 9 / Math.max(weit, 1)));
		int hell = Stil.mischen(farbe, farbe | 0xFFFFFF, 0.18F);
		for (int e = 0; e < 12; e++) {
			double[] a = p[KANTEN[e][0]], b = p[KANTEN[e][1]];
			if (!sichtbar[e]) {
				if (!ecken && blick > 0.5F) {
					kante(a, b, dicke * 0.7, Stil.deck(farbe, 0.25F), Stil.deck(farbe, 0.25F));
				}
				continue;
			}
			if (ecken) {
				for (int s = 0; s < 2; s++) {
					double[] von = s == 0 ? a : b, zu = s == 0 ? b : a;
					double[] bis = {von[0] + (zu[0] - von[0]) * 0.27, von[1] + (zu[1] - von[1]) * 0.27, von[2] + (zu[2] - von[2]) * 0.27};
					kante(von, bis, dicke * 1.3 + 0.9, 0x70000000, 0x70000000);
					kante(von, bis, dicke * 1.3, hell, hell);
				}
			} else {
				if (blick > 0.5F) {
					kante(a, b, dicke + 0.9, 0x60000000, 0x60000000);
				}
				kante(a, b, dicke, hell, hell);
			}
		}
	}

	/** Zielscheibe flach auf einer Fläche: Ring, zarte Füllung und Punkt in der Mitte. */
	static void ring(Vec3 mitte, net.minecraft.core.Direction seite, double r, int farbe) {
		Vec3 n = Vec3.atLowerCornerOf(seite.getUnitVec3i());
		Vec3 a = seite.getAxis() == net.minecraft.core.Direction.Axis.Y ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0), b = n.cross(a);
		Vec3 m = mitte.add(n.scale(0.02));
		int teile = 28;
		double[] innen = new double[24], ganz = new double[teile * 2];
		boolean vorne = true;
		Vec3 vorher = null;
		for (int i = 0; i <= teile; i++) {
			double w = 2 * Math.PI * i / teile;
			Vec3 o = m.add(a.scale(Math.cos(w) * r)).add(b.scale(Math.sin(w) * r));
			if (vorher != null) {
				linie3(vorher, o, 2.6, 0x70000000, 0x70000000);
				linie3(vorher, o, 1.5, farbe, farbe);
			}
			vorher = o;
			if (i < teile) {
				double[] s = blick(o.x, o.y, o.z);
				vorne &= s[2] > NAH;
				ganz[i * 2] = sx(s);
				ganz[i * 2 + 1] = sy(s);
			}
		}
		for (int i = 0; i < 12; i++) {
			double w = 2 * Math.PI * i / 12;
			Vec3 o = m.add(a.scale(Math.cos(w) * r * 0.22)).add(b.scale(Math.sin(w) * r * 0.22));
			double[] s = blick(o.x, o.y, o.z);
			innen[i * 2] = sx(s);
			innen[i * 2 + 1] = sy(s);
		}
		if (vorne) {
			vieleck(ganz, teile, Stil.deck(farbe, 0.22F));
			vieleck(innen, 12, farbe);
		}
	}

	/** Eine Seite vom Kasten füllen; was hinter der Kamera liegt, wird abgeschnitten. */
	private static void flaeche(double[][] p, int[] seite, int farbe) {
		double[] aus = new double[12];
		int n = 0;
		for (int i = 0; i < 4; i++) {
			double[] a = p[seite[i]], b = p[seite[(i + 1) % 4]];
			if (a[2] >= NAH) {
				aus[n * 2] = sx(a);
				aus[n++ * 2 + 1] = sy(a);
			}
			if (a[2] >= NAH != b[2] >= NAH) {
				double[] c = schnitt(a, b);
				aus[n * 2] = sx(c);
				aus[n++ * 2 + 1] = sy(c);
			}
		}
		if (n >= 3) {
			vieleck(aus, n, farbe);
		}
	}

	/** Lichtstrahl nach oben, oben immer durchsichtiger, mit hellem Kern und Schein am Boden. */
	static void strahl(Vec3 unten, double hoch, double dick, int farbe) {
		double[] a = blick(unten.x, unten.y, unten.z), b = blick(unten.x, unten.y + hoch, unten.z);
		if (a[2] < 0.6 || b[2] < 0.6) {
			return;
		}
		double w = Math.max(1.2, dick / a[2] * skala), w2 = Math.max(0.8, dick / b[2] * skala);
		double x0 = sx(a), y0 = sy(a), x1 = sx(b), y1 = sy(b);
		leuchten(x0, y0, x1, y1, w * 2.4, w2 * 1.6, Stil.deck(farbe, 0.32F), farbe & 0xFFFFFF);
		leuchten(x0, y0, x1, y1, w * 0.8, w2 * 0.4, Stil.deck(farbe, 0.75F), farbe & 0xFFFFFF);
		int kern = Stil.mischen(farbe, 0xFFFFFFFF, 0.75F);
		leuchten(x0, y0, x0 + (x1 - x0) * 0.7, y0 + (y1 - y0) * 0.7, w * 0.3, w2 * 0.15, Stil.deck(kern, 0.9F), kern & 0xFFFFFF);
		// Schein am Boden: flach, je steiler man schaut, desto runder
		double flach = Math.max(0.18, Math.min(1, Math.abs(cy - unten.y) / Math.max(1, a[2])));
		fleck(x0, y0, w * 4.5, w * 4.5 * flach, 0.15, Stil.deck(farbe, 0.35F));
	}
}
