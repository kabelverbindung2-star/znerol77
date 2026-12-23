package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * Auswahl, welche Mobs Mob-ESP, Mob-Radar und Mob-Warnung beachten.
 * Klick auf eine Kachel schaltet die Art an/aus. Esc geht zurück ins Menü.
 */
public class MobAuswahlScreen extends SaskiaScreen {
	private static final int KACHEL_H = 28;
	private static final int LUECKE = 6;

	private record Flaeche(int x, int y, int b, int h, Runnable aktion) {
		boolean drin(double mx, double my) {
			return mx >= x && mx < x + b && my >= y && my < y + h;
		}
	}

	private final List<Flaeche> flaechen = new ArrayList<>();
	private final Map<Item, ItemStack> stapel = new HashMap<>();
	private List<MobArten.Art> arten;
	private double scroll;

	private int px;
	private int py;
	private int pb;
	private int ph;
	private int iy;
	private int ih;

	public MobAuswahlScreen() {
		super(Component.literal("Mob-Auswahl"));
	}

	@Override
	protected void aufbau() {
		pb = Math.min(this.width - 16, 640);
		ph = Math.min(this.height - 16, 420);
		px = (this.width - pb) / 2;
		py = (this.height - ph) / 2;
		iy = py + 74;
		ih = py + ph - 24 - iy;
		if (arten == null) {
			arten = new ArrayList<>(MobArten.alle());
			arten.sort(Comparator.comparing(MobArten.Art::name, String.CASE_INSENSITIVE_ORDER));
		}
	}

	@Override
	protected void zeichne(GuiGraphicsExtractor g, int mx, int my, float delta) {
		flaechen.clear();
		Set<String> auswahl = Einstellungen.mobAuswahl();

		SaskiaScreen.fenster(g, px, py, pb, ph);
		Stil.rahmen(g, px, py, px + pb, py + ph, 12, HelferMenu.RAND_HELL);

		int x0 = px + 16;
		int breiteInnen = pb - 32;
		Stil.text(g, "Mob-Auswahl", x0, py + 16, 13F, true, HelferMenu.TEXT);
		String zahl = auswahl.size() + " von " + arten.size() + " gewählt";
		Stil.text(g, zahl, px + pb - 16 - Stil.breite(zahl), py + 18, HelferMenu.GRAU);

		// Schnellknöpfe
		int bx = x0;
		bx = knopf(g, bx, py + 38, "Monster", mx, my, () -> setzen(MobArten.monsterIds()));
		bx = knopf(g, bx, py + 38, "Friedliche", mx, my, () -> {
			List<String> ids = new ArrayList<>();
			for (MobArten.Art a : arten) {
				if (!a.monster()) {
					ids.add(a.id());
				}
			}
			setzen(ids);
		});
		bx = knopf(g, bx, py + 38, "Alle", mx, my, () -> {
			List<String> ids = new ArrayList<>();
			for (MobArten.Art a : arten) {
				ids.add(a.id());
			}
			setzen(ids);
		});
		bx = knopf(g, bx, py + 38, "Keine", mx, my, () -> setzen(List.of()));
		Stil.text(g, "Zurück: Esc", px + pb - 16 - Stil.breite("Zurück: Esc"), py + 47, HelferMenu.DUNKEL);

		// Kacheln
		int spalten = Math.max(1, (breiteInnen + LUECKE) / (118 + LUECKE));
		int breite = (breiteInnen - (spalten - 1) * LUECKE) / spalten;
		int zeilen = (arten.size() + spalten - 1) / spalten;
		int gesamt = zeilen * (KACHEL_H + LUECKE) - LUECKE;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, gesamt - ih)));
		int oben = iy - (int) scroll;
		boolean mausDrin = mx >= x0 && mx < x0 + breiteInnen && my >= iy && my < iy + ih;

		g.enableScissor(x0 - 2, iy - 1, x0 + breiteInnen + 3, iy + ih);
		for (int i = 0; i < arten.size(); i++) {
			MobArten.Art art = arten.get(i);
			int x = x0 + (i % spalten) * (breite + LUECKE);
			int y = oben + (i / spalten) * (KACHEL_H + LUECKE);
			if (y + KACHEL_H < iy || y > iy + ih) {
				continue;
			}
			boolean an = auswahl.contains(art.id());
			boolean drauf = mausDrin && mx >= x && mx < x + breite && my >= y && my < y + KACHEL_H;
			HelferMenu.rund(g, x, y, x + breite, y + KACHEL_H,
					drauf ? HelferMenu.KARTE_DRAUF : (an ? HelferMenu.KARTE_AN : HelferMenu.KARTE));
			Stil.rahmen(g, x, y, x + breite, y + KACHEL_H, 7, an ? Stil.deck(HelferMenu.AKZENT, 0.8F) : HelferMenu.RAND);
			g.item(stapel.computeIfAbsent(art.ei(), ItemStack::new), x + 7, y + 6);
			Stil.text(g, Stil.kurz(art.name(), breite - 38), x + 30, y + 10.5F,
					an ? HelferMenu.TEXT : HelferMenu.GRAU);

			int sichtOben = Math.max(y, iy);
			int sichtH = Math.min(y + KACHEL_H, iy + ih) - sichtOben;
			if (sichtH > 0) {
				String id = art.id();
				flaechen.add(new Flaeche(x, sichtOben, breite, sichtH, () -> umschalten(id)));
			}
		}
		g.disableScissor();

		if (gesamt > ih) {
			HelferMenu.scrollbalken(g, px + pb - 9, iy, ih, gesamt, scroll);
		}

		Stil.text(g, Stil.kurz("Gilt für Mob-ESP, Mob-Radar und Mob-Warnung.", breiteInnen),
				x0, py + ph - 15, HelferMenu.DUNKEL);

		super.zeichne(g, mx, my, delta);
	}

	private int knopf(GuiGraphicsExtractor g, int x, int y, String text, int mx, int my, Runnable aktion) {
		int b = Stil.breite(text) + 20;
		boolean drauf = mx >= x && mx < x + b && my >= y && my < y + 24;
		HelferMenu.nebenKnopf(g, x, y, b, 24, text, drauf, HelferMenu.TEXT);
		flaechen.add(new Flaeche(x, y, b, 24, aktion));
		return x + b + 6;
	}

	private static void umschalten(String id) {
		Set<String> neu = new HashSet<>(Einstellungen.mobAuswahl());
		if (!neu.remove(id)) {
			neu.add(id);
		}
		Einstellungen.mobAuswahlSetzen(neu);
	}

	private static void setzen(List<String> ids) {
		Einstellungen.mobAuswahlSetzen(ids);
	}

	@Override
	protected boolean klick(MouseButtonEvent event, boolean doppelt) {
		if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			for (int i = flaechen.size() - 1; i >= 0; i--) {
				Flaeche f = flaechen.get(i);
				if (f.drin(event.x(), event.y())) {
					this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
					f.aktion().run();
					return true;
				}
			}
		}
		return super.klick(event, doppelt);
	}

	@Override
	protected boolean rad(double x, double y, double sx, double sy) {
		scroll = Math.max(0, scroll - sy * 40);
		return true;
	}

	@Override
	public void onClose() {
		this.minecraft.setScreenAndShow(new HelferMenu());
	}
}
