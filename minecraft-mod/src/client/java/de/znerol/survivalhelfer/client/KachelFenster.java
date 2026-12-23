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
public class KachelFenster extends SaskiaScreen {
	private static final int ZEILE = 28;
	private static final int SPUR = 110;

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
	private List<String> beschreibung = List.of();

	public KachelFenster(HelferMenu.Kachel kachel, List<KachelOptionen.Option> optionen) {
		super(Component.literal(kachel.name()));
		this.kachel = kachel;
		this.optionen = optionen;
		Stil.vonVorn("fenster_auf");
	}

	private int zeilen() {
		return optionen.size() + (kachel.taste() != null ? 1 : 0) + 1;
	}

	@Override
	protected void aufbau() {
		pb = Math.min(this.width - 16, 400);
		beschreibung = Stil.umbrechen(kachel.text(), pb - 32, 8.5F);
		listeH = zeilen() * ZEILE;
		int kopf = 52 + beschreibung.size() * 11 + 10;
		ph = Math.min(this.height - 16, kopf + listeH + 28);
		px = (this.width - pb) / 2;
		py = (this.height - ph) / 2;
		listeY = py + kopf;
		sichtH = py + ph - 26 - listeY;
	}

	private int listeY;
	private int listeH;
	private int sichtH;
	private double scroll;

	private boolean imSicht(int y, int h) {
		return y + h > listeY && y < listeY + sichtH;
	}

	@Override
	protected void zeichne(GuiGraphicsExtractor g, int mx, int my, float delta) {
		flaechen.clear();
		spuren.clear();
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(0, (1 - Stil.weich("fenster_auf", true, 0.14F)) * 10);
		SaskiaScreen.fenster(g, px, py, pb, ph);
		Stil.rahmen(g, px, py, px + pb, py + ph, 12, HelferMenu.RAND_HELL);

		int x0 = px + 16;
		int x1 = px + pb - 16;

		// Kopf: Symbol, Name, An/Aus
		Stil.rund(g, x0, py + 14, x0 + 28, py + 42, 7, 0xFF1B1B23);
		g.item(stapel.computeIfAbsent(kachel.symbol().get(), ItemStack::new), x0 + 6, py + 20);
		if (kachel.an() != null) {
			schalter(g, x1 - 24, py + 21, "kopf", kachel.an().getAsBoolean(), mx, my, kachel.klick());
		} else if (kachel.wert() != null) {
			String wert = Stil.kurz(kachel.wert().get(), pb / 3);
			Stil.text(g, wert, x1 - Stil.breite(wert), py + 25, wertFarbe());
		}
		Stil.text(g, Stil.kurz(kachel.name(), pb * 0.55F, 13F, true), x0 + 38, py + 23, 13F, true, HelferMenu.TEXT);

		int y = py + 52;
		for (String zeile : beschreibung) {
			Stil.text(g, zeile, x0, y, 8.5F, false, HelferMenu.GRAU);
			y += 11;
		}

		scroll = Math.max(0, Math.min(scroll, listeH - sichtH));
		y = listeY - (int) scroll;
		boolean mausDrin = my >= listeY && my < listeY + sichtH;
		int lmy = mausDrin ? my : -1000; // außerhalb der Liste nichts hervorheben
		String tipp = null;
		g.enableScissor(px, listeY, px + pb, listeY + sichtH);
		for (KachelOptionen.Option o : optionen) {
			if (zeileDrauf(g, mx, lmy, x0, y, x1)) {
				tipp = o.text();
			}
			if (imSicht(y, ZEILE)) {
				Stil.text(g, Stil.kurz(o.name(), pb - 32 - (o instanceof KachelOptionen.Regler ? SPUR + 60 : 40)), x0, y + 10, HelferMenu.TEXT);
				switch (o) {
					case KachelOptionen.Regler r -> regler(g, x1, y, r, mx, lmy);
					case KachelOptionen.Schalter s -> schalter(g, x1 - 24, y + 7, o.name(), s.holen().getAsBoolean(), mx, lmy,
							() -> s.setzen().accept(!s.holen().getAsBoolean()));
					case KachelOptionen.Knopf k -> knopf(g, x1, y + 4, k.wert().get(), mx, lmy, k.klick());
				}
			}
			y += ZEILE;
		}

		KeyMapping taste = kachel.taste();
		if (taste != null) {
			if (zeileDrauf(g, mx, lmy, x0, y, x1)) {
				tipp = "Klick, dann neue Taste drücken. Entf = keine Taste, Esc = abbrechen.";
			}
			if (imSicht(y, ZEILE)) {
				Stil.text(g, "Taste", x0, y + 10, HelferMenu.TEXT);
				String text = wartetAufTaste ? "Drück eine Taste …"
						: taste.isUnbound() ? "keine" : taste.getTranslatedKeyMessage().getString();
				knopf(g, x1, y + 4, text, mx, lmy, () -> wartetAufTaste = !wartetAufTaste);
			}
			y += ZEILE;
		}

		boolean favorit = Einstellungen.angepinnt(kachel.id());
		if (zeileDrauf(g, mx, lmy, x0, y, x1)) {
			tipp = "Favoriten stehen ganz oben im Menü unter „Favoriten“.";
		}
		if (imSicht(y, ZEILE)) {
			Stil.text(g, "Favorit", x0, y + 10, HelferMenu.TEXT);
			knopf(g, x1, y + 4, favorit ? "★ Ja" : "☆ Nein", mx, lmy, () -> Einstellungen.anpinnenUmschalten(kachel.id()));
		}
		g.disableScissor();
		HelferMenu.scrollbalken(g, px + pb - 8, listeY, sichtH, listeH, scroll);

		Stil.linie(g, x0, listeY - 5, x1, HelferMenu.RAND);
		Stil.text(g, "Esc: zurück  ·  Änderungen gelten sofort", x0, py + ph - 16, Stil.KLEIN, false, HelferMenu.DUNKEL);
		super.zeichne(g, mx, my, delta);
		pose.popMatrix();

		if (tipp == null ? tippVorher != null : !tipp.equals(tippVorher)) {
			tippVorher = tipp;
			tippSeit = System.currentTimeMillis();
			Stil.vonVorn("tipp");
		}
		if (tipp != null && !tipp.isEmpty() && ziehen == null && System.currentTimeMillis() - tippSeit > 350) {
			HelferMenu.tippKasten(g, mx, my, this.width, this.height, null, Stil.umbrechen(tipp, 210, 8.5F), null,
					Stil.weich("tipp", true, 0.12F));
		}
	}

	private String tippVorher;
	private long tippSeit;

	private static int wertFarbe() {
		return Stil.mischen(HelferMenu.AKZENT2, 0xFFFFFFFF, 0.25F);
	}

	private static boolean zeileDrauf(GuiGraphicsExtractor g, int mx, int my, int x0, int y, int x1) {
		boolean drauf = mx >= x0 && mx < x1 && my >= y && my < y + ZEILE;
		if (drauf) {
			Stil.rund(g, x0 - 7, y, x1 + 7, y + ZEILE, 6, 0xFF17171E);
		}
		return drauf;
	}

	/** Schieberegler rechtsbündig bis x1, Wert links daneben. */
	private void regler(GuiGraphicsExtractor g, int x1, int y, KachelOptionen.Regler r, int mx, int my) {
		int sx = x1 - SPUR;
		float mitte = y + ZEILE / 2F;
		int spanne = Math.max(1, r.max() - r.min());
		float knopfX = sx + (float) (r.wert() - r.min()) / spanne * SPUR;
		Spur spur = new Spur(sx, y + 4, SPUR, ZEILE - 8, r);
		boolean drauf = spur.drin(mx, my) || (ziehen != null && ziehen.regler() == r);
		float d = Stil.weich("regler:" + r.name(), drauf, 0.12F);
		Stil.rund(g, sx, mitte - 2, sx + SPUR, mitte + 2, 2, 0xFF2B2B35);
		if (knopfX > sx + 1) {
			Stil.verlauf(g, sx, mitte - 2, knopfX, mitte + 2, 2, HelferMenu.AKZENT, HelferMenu.AKZENT2);
		}
		if (d > 0) {
			Stil.rund(g, knopfX - 9, mitte - 9, knopfX + 9, mitte + 9, 9, Stil.deck(HelferMenu.AKZENT2, 0.22F * d));
		}
		Stil.rund(g, knopfX - 5, mitte - 5, knopfX + 5, mitte + 5, 5, 0xFFFFFFFF);
		String wert = r.anzeige().apply(r.wert());
		Stil.text(g, wert, sx - 12 - Stil.breite(wert), y + 10, wertFarbe());
		spuren.add(spur);
	}

	private void schalter(GuiGraphicsExtractor g, int x, int y, String name, boolean an, int mx, int my, Runnable aktion) {
		boolean drauf = mx >= x && mx < x + 24 && my >= y && my < y + 13;
		Stil.schalter(g, x, y, Stil.weich("schalter:" + kachel.id() + name, an, 0.18F), drauf);
		if (aktion != null) {
			flaechen.add(new Flaeche(x - 4, y - 4, 32, 21, aktion));
		}
	}

	/** Knopf rechtsbündig bis x1. Ohne Aktion nur Text. */
	private void knopf(GuiGraphicsExtractor g, int x1, int y, String text, int mx, int my, Runnable aktion) {
		text = Stil.kurz(text, pb / 2);
		int b = Stil.breite(text) + 18;
		int x = x1 - b;
		if (aktion == null) {
			Stil.text(g, text, x1 - Stil.breite(text), y + 6, wertFarbe());
			return;
		}
		boolean drauf = mx >= x && mx < x1 && my >= y && my < y + 20;
		HelferMenu.nebenKnopf(g, x, y, b, 20, text, drauf, wartetAufTaste && text.startsWith("Drück") || text.startsWith("★")
				? HelferMenu.GOLD : HelferMenu.TEXT);
		flaechen.add(new Flaeche(x, y, b, 20, aktion));
	}

	// ------------------------------------------------------------------ Eingaben

	@Override
	protected boolean klick(MouseButtonEvent event, boolean doppelt) {
		if (event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			return super.klick(event, doppelt);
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
		return super.klick(event, doppelt);
	}

	@Override
	protected boolean ziehe(MouseButtonEvent event, double dx, double dy) {
		if (ziehen != null) {
			ziehen.setzen(event.x());
			return true;
		}
		return super.ziehe(event, dx, dy);
	}

	@Override
	protected boolean los(MouseButtonEvent event) {
		if (ziehen != null) {
			ziehen = null;
			this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 0.8F));
			return true;
		}
		return super.los(event);
	}

	/**
	 * Mausrad blättert in der Liste. Einen Regler verstellt es nur mit Strg – sonst ändert man beim Blättern aus Versehen
	 * Einstellungen.
	 */
	@Override
	protected boolean rad(double x, double y, double sx, double sy) {
		for (Spur s : spuren) {
			if (net.minecraft.client.Minecraft.getInstance().hasControlDown() && y >= s.y() && y < s.y() + s.h() && x >= px && x < px + pb) {
				s.regler().neu(s.regler().wert() + (sy > 0 ? 1 : -1));
				return true;
			}
		}
		scroll = Math.max(0, scroll - sy * 28);
		return true;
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
}
