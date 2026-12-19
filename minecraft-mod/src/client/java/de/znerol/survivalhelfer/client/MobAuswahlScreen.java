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
public class MobAuswahlScreen extends Screen {
	private static final int KACHEL_H = 22;
	private static final int LUECKE = 4;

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
	protected void init() {
		pb = Math.min(this.width - 16, 460);
		ph = Math.min(this.height - 16, 300);
		px = (this.width - pb) / 2;
		py = (this.height - ph) / 2;
		iy = py + 54;
		ih = py + ph - 18 - iy;
		if (arten == null) {
			arten = new ArrayList<>(MobArten.alle());
			arten.sort(Comparator.comparing(MobArten.Art::name, String.CASE_INSENSITIVE_ORDER));
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		flaechen.clear();
		Set<String> auswahl = Einstellungen.mobAuswahl();

		HelferMenu.rund(g, px - 1, py - 1, px + pb + 1, py + ph + 1, HelferMenu.RAND);
		HelferMenu.rund(g, px, py, px + pb, py + ph, HelferMenu.HINTERGRUND);

		int x0 = px + 12;
		int breiteInnen = pb - 24;
		g.text(this.font, Component.literal("Mob-Auswahl").withStyle(ChatFormatting.BOLD), x0, py + 13, HelferMenu.TEXT);
		String zahl = auswahl.size() + " von " + arten.size() + " gewählt";
		g.text(this.font, zahl, px + pb - 12 - this.font.width(zahl), py + 13, HelferMenu.GRAU);

		// Schnellknöpfe
		int bx = x0;
		bx = knopf(g, bx, py + 28, "Monster", mx, my, () -> setzen(MobArten.monsterIds()));
		bx = knopf(g, bx, py + 28, "Friedliche", mx, my, () -> {
			List<String> ids = new ArrayList<>();
			for (MobArten.Art a : arten) {
				if (!a.monster()) {
					ids.add(a.id());
				}
			}
			setzen(ids);
		});
		bx = knopf(g, bx, py + 28, "Alle", mx, my, () -> {
			List<String> ids = new ArrayList<>();
			for (MobArten.Art a : arten) {
				ids.add(a.id());
			}
			setzen(ids);
		});
		bx = knopf(g, bx, py + 28, "Keine", mx, my, () -> setzen(List.of()));
		g.text(this.font, "Zurück: Esc", px + pb - 12 - this.font.width("Zurück: Esc"), py + 33, HelferMenu.DUNKEL);
		g.fill(x0, py + 48, x0 + breiteInnen, py + 49, HelferMenu.RAND);

		// Kacheln
		int spalten = Math.max(1, (breiteInnen + LUECKE) / (100 + LUECKE));
		int breite = (breiteInnen - (spalten - 1) * LUECKE) / spalten;
		int zeilen = (arten.size() + spalten - 1) / spalten;
		int gesamt = zeilen * (KACHEL_H + LUECKE) - LUECKE;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, gesamt - ih)));
		int oben = iy - (int) scroll;
		boolean mausDrin = mx >= x0 && mx < x0 + breiteInnen && my >= iy && my < iy + ih;

		g.enableScissor(x0, iy, x0 + breiteInnen, iy + ih);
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
			if (an) {
				g.fill(x, y + 4, x + 2, y + KACHEL_H - 4, HelferMenu.AKZENT);
			}
			g.item(stapel.computeIfAbsent(art.ei(), ItemStack::new), x + 4, y + 3);
			g.text(this.font, this.font.plainSubstrByWidth(art.name(), breite - 28), x + 24, y + 7,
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
			int sx = px + pb - 6;
			int laenge = Math.max(16, ih * ih / gesamt);
			int sy = iy + (int) ((ih - laenge) * (scroll / (gesamt - ih)));
			g.fill(sx, iy, sx + 2, iy + ih, HelferMenu.RAND);
			g.fill(sx, sy, sx + 2, sy + laenge, HelferMenu.DUNKEL);
		}

		g.text(this.font, this.font.plainSubstrByWidth("Gilt für Mob-ESP, Mob-Radar und Mob-Warnung.", breiteInnen),
				x0, py + ph - 13, HelferMenu.DUNKEL);

		super.extractRenderState(g, mx, my, delta);
	}

	private int knopf(GuiGraphicsExtractor g, int x, int y, String text, int mx, int my, Runnable aktion) {
		int b = this.font.width(text) + 12;
		boolean drauf = mx >= x && mx < x + b && my >= y && my < y + 16;
		HelferMenu.rund(g, x, y, x + b, y + 16, drauf ? HelferMenu.KARTE_DRAUF : HelferMenu.KARTE);
		g.text(this.font, text, x + 6, y + 4, HelferMenu.TEXT);
		flaechen.add(new Flaeche(x, y, b, 16, aktion));
		return x + b + 4;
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
	public boolean mouseClicked(MouseButtonEvent event, boolean doppelt) {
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
		return super.mouseClicked(event, doppelt);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sx, double sy) {
		scroll = Math.max(0, scroll - sy * 20);
		return true;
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
