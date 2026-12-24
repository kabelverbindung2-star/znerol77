package de.znerol.survivalhelfer.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Grundlage für alle Fenster vom Saskia Client. Sie haben eine eigene, feinere Größe, egal welche GUI-Größe eingestellt
 * ist: {@code width}/{@code height} und alle Maus-Werte sind schon umgerechnet.
 */
abstract class SaskiaScreen extends Screen {
	/** Echte Pixel je Einheit. */
	private float k = 1;

	SaskiaScreen(Component titel) {
		super(titel);
	}

	protected abstract void aufbau();

	@Override
	protected final void init() {
		var fenster = this.minecraft.getWindow();
		// Full HD: 1,75-fach; kleine Fenster nie unter 1 (sonst unlesbar)
		k = Math.max(1F, Math.min(fenster.getWidth() / 1097F, fenster.getHeight() / 617F));
		this.width = Math.round(fenster.getWidth() / k);
		this.height = Math.round(fenster.getHeight() / k);
		HelferMenu.farbenAnwenden();
		Stil.menue = k;
		try {
			aufbau();
		} finally {
			Stil.menue = 0;
		}
	}

	private double um(double wert) {
		return wert * this.minecraft.getWindow().getGuiScale() / k;
	}

	private MouseButtonEvent um(MouseButtonEvent e) {
		return new MouseButtonEvent(um(e.x()), um(e.y()), e.buttonInfo());
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
		extractBlurredBackground(g);
		g.fill(0, 0, g.guiWidth() + 1, g.guiHeight() + 1, 0x90050508);
	}

	@Override
	public final void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		Stil.neuesBild();
		float s = k / this.minecraft.getWindow().getGuiScale();
		g.pose().pushMatrix();
		g.pose().scale(s, s);
		Stil.menue = k;
		try {
			zeichne(g, (int) um(mx), (int) um(my), delta);
		} finally {
			Stil.menue = 0;
			g.pose().popMatrix();
		}
	}

	protected void zeichne(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
	}

	/** Fenster-Grund mit Schatten und feinem Rand. */
	static void fenster(GuiGraphicsExtractor g, int px, int py, int pb, int ph) {
		Stil.schatten(g, px, py + 6, px + pb, py + ph + 6, 26, 0xB0000000);
		Stil.rund(g, px, py, px + pb, py + ph, 12, HelferMenu.HINTERGRUND);
	}

	@Override
	public final boolean mouseClicked(MouseButtonEvent e, boolean doppelt) {
		return klick(um(e), doppelt);
	}

	protected boolean klick(MouseButtonEvent e, boolean doppelt) {
		return super.mouseClicked(e, doppelt);
	}

	@Override
	public final boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		return ziehe(um(e), um(dx), um(dy));
	}

	protected boolean ziehe(MouseButtonEvent e, double dx, double dy) {
		return super.mouseDragged(e, dx, dy);
	}

	@Override
	public final boolean mouseReleased(MouseButtonEvent e) {
		return los(um(e));
	}

	protected boolean los(MouseButtonEvent e) {
		return super.mouseReleased(e);
	}

	@Override
	public final boolean mouseScrolled(double x, double y, double sx, double sy) {
		return rad(um(x), um(y), sx, sy);
	}

	protected boolean rad(double x, double y, double sx, double sy) {
		return super.mouseScrolled(x, y, sx, sy);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Eingabefeld in der glatten Schrift, mit eigenem Kasten. */
	static final class Feld extends EditBox {
		private final String platzhalter;

		Feld(Font font, int x, int y, int b, int h, String platzhalter) {
			super(font, x, y, b, h, Component.literal(platzhalter));
			this.platzhalter = platzhalter;
			setBordered(false);
		}

		@Override
		public void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
			int x = getX(), y = getY(), b = getWidth(), h = getHeight();
			float t = Stil.weich("feld" + platzhalter, isFocused(), 0.12F);
			boolean reiter = HelferMenu.ANSICHT.wert() == 2;
			Stil.rund(g, x, y, x + b, y + h, 7, reiter ? 0xFF1B1D1A : 0xFF15151C);
			Stil.rahmen(g, x, y, x + b, y + h, 7, Stil.mischen(reiter ? 0xFF2D302C : 0xFF2B2B35, HelferMenu.AKZENT, t));
			String s = getValue();
			float ty = y + (h - 7) / 2F;
			if (s.isEmpty()) {
				Stil.text(g, Stil.kurz(platzhalter, b - 14), x + 8, ty, HelferMenu.DUNKEL);
			}
			int cursor = Math.min(getCursorPosition(), s.length());
			int von = 0; // langer Text: so weit schieben, dass man den Cursor sieht
			while (von < cursor && Stil.breite(s.substring(von, cursor)) > b - 18) {
				von++;
			}
			String rest = s.substring(von);
			while (!rest.isEmpty() && Stil.breite(rest) > b - 14) {
				rest = rest.substring(0, rest.length() - 1);
			}
			String markiert = getHighlighted();
			if (isFocused() && !markiert.isEmpty()) {
				int start = s.startsWith(markiert, cursor) ? cursor : Math.max(0, cursor - markiert.length());
				float a = x + 8 + Stil.breite(s.substring(Math.min(von, start), Math.max(von, start)), Stil.NORMAL, false);
				Stil.rund(g, a, ty - 2, Math.min(x + b - 5, a + Stil.breite(markiert, Stil.NORMAL, false)), ty + 10, 2,
						Stil.deck(HelferMenu.AKZENT, 0.5F));
			}
			Stil.text(g, rest, x + 8, ty, HelferMenu.TEXT);
			if (isFocused() && System.currentTimeMillis() / 500 % 2 == 0) {
				float cx = x + 8 + Stil.breite(s.substring(von, cursor), Stil.NORMAL, false);
				Stil.rund(g, cx, ty - 2, cx + 1, ty + 9, 0, HelferMenu.TEXT);
			}
		}
	}
}
