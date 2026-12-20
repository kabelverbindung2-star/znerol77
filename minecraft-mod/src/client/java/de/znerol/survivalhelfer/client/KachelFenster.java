package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * Das Fenster, das ein Rechtsklick auf eine Kachel öffnet: An/Aus, die Einstellungen
 * dieser Hilfe, Taste und Favorit. Alles gilt sofort, ohne Neustart. Esc geht zurück ins Menü.
 */
public class KachelFenster extends Screen {
	private static final int ZEILE = 24;
	private static final int SPUR = 84;

	private record Flaeche(int x, int y, int b, int h, Runnable aktion) {
		boolean drin(double mx, double my) {
			return mx >= x && mx < x + b && my >= y && my < y + h;
		}
	}

	private record Spur(int x, int y, int b, int h, KachelOptionen.Regler regler) {
		boolean drin(double mx, double my) {
			return mx >= x - 3 && mx < x + b + 3 && my >= y && my < y + h;
		}

		void setzen(double mx) {
			double anteil = Math.max(0, Math.min(1, (mx - x) / b));
			regler.neu(regler.min() + (int) Math.round(anteil * (regler.max() - regler.min())));
		}
	}

	private final HelferMenu.Kachel kachel;
	private final List<KachelOptionen.Option> optionen;
	private final List<Flaeche> flaechen = new ArrayList<>();
	private final List<Spur> spuren = new ArrayList<>();
	private final Map<Item, ItemStack> stapel = new HashMap<>();
	private Spur ziehen;
	private boolean wartetAufTaste;

	private int px;
	private int py;
	private int pb;
	private int ph;
	private List<FormattedCharSequence> beschreibung = List.of();

	public KachelFenster(HelferMenu.Kachel kachel, List<KachelOptionen.Option> optionen) {
		super(Component.literal(kachel.name()));
		this.kachel = kachel;
		this.optionen = optionen;
	}

	private int zeilen() {
		return optionen.size() + (kachel.taste() != null ? 1 : 0) + 1;
	}

	@Override
	protected void init() {
		pb = Math.min(this.width - 16, 300);
		beschreibung = this.font.split(Component.literal(kachel.text()), pb - 24);
		ph = Math.min(this.height - 16, 44 + beschreibung.size() * 10 + 10 + zeilen() * ZEILE + 22);
		px = (this.width - pb) / 2;
		py = (this.height - ph) / 2;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		flaechen.clear();
		spuren.clear();
		HelferMenu.rund(g, px - 1, py - 1, px + pb + 1, py + ph + 1, HelferMenu.RAND);
		HelferMenu.rund(g, px, py, px + pb, py + ph, HelferMenu.HINTERGRUND);

		int x0 = px + 12;
		int x1 = px + pb - 12;

		// Kopf: Symbol, Name, An/Aus
		g.item(stapel.computeIfAbsent(kachel.symbol().get(), ItemStack::new), x0, py + 10);
		g.text(this.font, Component.literal(kachel.name()).withStyle(ChatFormatting.BOLD), x0 + 22, py + 15, HelferMenu.TEXT);
		if (kachel.an() != null) {
			boolean an = kachel.an().getAsBoolean();
			schalter(g, x1 - 36, py + 11, an, mx, my, kachel.klick());
		} else if (kachel.wert() != null) {
			String wert = kachel.wert().get();
			g.text(this.font, wert, x1 - this.font.width(wert), py + 15, HelferMenu.TUERKIS);
		}

		int y = py + 34;
		for (FormattedCharSequence zeile : beschreibung) {
			g.text(this.font, zeile, x0, y, HelferMenu.GRAU);
			y += 10;
		}
		y += 6;
		g.fill(x0, y, x1, y + 1, HelferMenu.RAND);
		y += 6;

		String tipp = null;
		for (KachelOptionen.Option o : optionen) {
			if (zeileDrauf(mx, my, x0, y, x1)) {
				tipp = o.text();
			}
			g.text(this.font, o.name(), x0, y + 7, HelferMenu.TEXT);
			switch (o) {
				case KachelOptionen.Regler r -> regler(g, x1, y, r, mx, my);
				case KachelOptionen.Schalter s -> schalter(g, x1 - 36, y + 3, s.holen().getAsBoolean(), mx, my,
						() -> s.setzen().accept(!s.holen().getAsBoolean()));
				case KachelOptionen.Knopf k -> knopf(g, x1, y + 2, k.wert().get(), mx, my, k.klick());
			}
			y += ZEILE;
		}

		KeyMapping taste = kachel.taste();
		if (taste != null) {
			if (zeileDrauf(mx, my, x0, y, x1)) {
				tipp = "Klick, dann neue Taste drücken. Entf = keine Taste, Esc = abbrechen.";
			}
			g.text(this.font, "Taste", x0, y + 7, HelferMenu.TEXT);
			String text = wartetAufTaste ? "Drück eine Taste …"
					: taste.isUnbound() ? "keine" : taste.getTranslatedKeyMessage().getString();
			knopf(g, x1, y + 2, text, mx, my, () -> wartetAufTaste = !wartetAufTaste);
			y += ZEILE;
		}

		boolean favorit = Einstellungen.angepinnt(kachel.id());
		if (zeileDrauf(mx, my, x0, y, x1)) {
			tipp = "Favoriten stehen ganz oben im Menü unter „Favoriten“.";
		}
		g.text(this.font, "Favorit", x0, y + 7, HelferMenu.TEXT);
		knopf(g, x1, y + 2, favorit ? "★ Ja" : "☆ Nein", mx, my, () -> Einstellungen.anpinnenUmschalten(kachel.id()));

		g.text(this.font, this.font.plainSubstrByWidth("Esc: zurück  ·  Änderungen gelten sofort", pb - 24),
				x0, py + ph - 14, HelferMenu.DUNKEL);

		if (tipp != null && ziehen == null) {
			g.setTooltipForNextFrame(this.font.split(Component.literal(tipp), 170), mx, my);
		}
		super.extractRenderState(g, mx, my, delta);
	}

	private static boolean zeileDrauf(int mx, int my, int x0, int y, int x1) {
		return mx >= x0 && mx < x1 && my >= y && my < y + ZEILE - 2;
	}

	/** Schieberegler rechtsbündig bis x1, Wert links daneben. */
	private void regler(GuiGraphicsExtractor g, int x1, int y, KachelOptionen.Regler r, int mx, int my) {
		int sx = x1 - SPUR;
		int mitte = y + 10;
		int spanne = Math.max(1, r.max() - r.min());
		int knopfX = sx + (int) Math.round((double) (r.wert() - r.min()) / spanne * SPUR);
		Spur spur = new Spur(sx, y + 2, SPUR, 16, r);
		boolean drauf = spur.drin(mx, my) || ziehen == spur || (ziehen != null && ziehen.regler() == r);
		g.fill(sx, mitte - 1, sx + SPUR, mitte + 1, HelferMenu.RAND);
		g.fill(sx, mitte - 1, knopfX, mitte + 1, HelferMenu.AKZENT);
		HelferMenu.rund(g, knopfX - 3, mitte - 6, knopfX + 4, mitte + 6, drauf ? 0xFFFFFFFF : HelferMenu.TEXT);
		String wert = r.anzeige().apply(r.wert());
		g.text(this.font, wert, sx - 10 - this.font.width(wert), y + 7, HelferMenu.TUERKIS);
		spuren.add(spur);
	}

	private void schalter(GuiGraphicsExtractor g, int x, int y, boolean an, int mx, int my, Runnable aktion) {
		boolean drauf = mx >= x && mx < x + 36 && my >= y && my < y + 14;
		HelferMenu.rund(g, x, y, x + 36, y + 14, an ? (drauf ? 0xFF5B9BFF : HelferMenu.AKZENT) : (drauf ? HelferMenu.KARTE_DRAUF : HelferMenu.KARTE));
		g.centeredText(this.font, an ? "AN" : "AUS", x + 18, y + 3, an ? 0xFFFFFFFF : HelferMenu.GRAU);
		if (aktion != null) {
			flaechen.add(new Flaeche(x, y, 36, 14, aktion));
		}
	}

	/** Knopf rechtsbündig bis x1. Ohne Aktion nur Text. */
	private void knopf(GuiGraphicsExtractor g, int x1, int y, String text, int mx, int my, Runnable aktion) {
		text = this.font.plainSubstrByWidth(text, pb / 2);
		int b = this.font.width(text) + 14;
		int x = x1 - b;
		if (aktion == null) {
			g.text(this.font, text, x1 - this.font.width(text), y + 5, HelferMenu.TUERKIS);
			return;
		}
		boolean drauf = mx >= x && mx < x1 && my >= y && my < y + 18;
		HelferMenu.rund(g, x, y, x1, y + 18, drauf ? HelferMenu.KARTE_DRAUF : HelferMenu.KARTE);
		g.text(this.font, text, x + 7, y + 5, wartetAufTaste && text.startsWith("Drück") ? HelferMenu.GOLD : HelferMenu.TEXT);
		flaechen.add(new Flaeche(x, y, b, 18, aktion));
	}

	// ------------------------------------------------------------------ Eingaben

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doppelt) {
		if (event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			return super.mouseClicked(event, doppelt);
		}
		for (Spur s : spuren) {
			if (s.drin(event.x(), event.y())) {
				ziehen = s;
				s.setzen(event.x());
				return true;
			}
		}
		for (int i = flaechen.size() - 1; i >= 0; i--) {
			Flaeche f = flaechen.get(i);
			if (f.drin(event.x(), event.y())) {
				this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
				f.aktion().run();
				return true;
			}
		}
		// Klick neben das Fenster: zurück ins Menü
		if (event.x() < px || event.x() >= px + pb || event.y() < py || event.y() >= py + ph) {
			onClose();
			return true;
		}
		return super.mouseClicked(event, doppelt);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (ziehen != null) {
			ziehen.setzen(event.x());
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (ziehen != null) {
			ziehen = null;
			this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 0.8F));
			return true;
		}
		return super.mouseReleased(event);
	}

	/** Mausrad über einem Regler: einen Schritt weiter. */
	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		for (Spur s : spuren) {
			if (y >= s.y() && y < s.y() + s.h() && x >= px && x < px + pb) {
				s.regler().neu(s.regler().wert() + (sy > 0 ? 1 : -1));
				return true;
			}
		}
		return super.mouseScrolled(x, y, sx, sy);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		KeyMapping taste = kachel.taste();
		if (wartetAufTaste && taste != null) {
			wartetAufTaste = false;
			if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
				return true;
			}
			InputConstants.Key neu = event.key() == GLFW.GLFW_KEY_DELETE || event.key() == GLFW.GLFW_KEY_BACKSPACE
					? InputConstants.UNKNOWN : InputConstants.getKey(event);
			taste.setKey(neu);
			KeyMapping.resetMapping();
			this.minecraft.options.save();
			return true;
		}
		KeyMapping menu = SurvivalHelferClient.menuTaste();
		if (menu != null && menu.matches(event)) {
			this.minecraft.gui.setScreen(null);
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		this.minecraft.setScreenAndShow(new HelferMenu());
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
