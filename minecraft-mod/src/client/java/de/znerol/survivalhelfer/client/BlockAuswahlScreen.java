package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import org.lwjgl.glfw.GLFW;

/** Block-ESP: Blöcke aussuchen (Suche oben, Klick schaltet an/aus, gewählte stehen vorne). Esc geht zurück. */
public class BlockAuswahlScreen extends Screen {
	private static final int KACHEL_H = 22;
	private static final int LUECKE = 4;

	private record Eintrag(String id, String name, Item item) {
	}

	private record Flaeche(int x, int y, int b, int h, Runnable aktion) {
		boolean drin(double mx, double my) {
			return mx >= x && mx < x + b && my >= y && my < y + h;
		}
	}

	private final List<Flaeche> flaechen = new ArrayList<>();
	private final Map<Item, ItemStack> stapel = new HashMap<>();
	private static List<Eintrag> alle;
	private String suche = "";
	private EditBox feld;
	private double scroll;
	private int px, py, pb, ph, iy, ih;

	public BlockAuswahlScreen() {
		super(Component.literal("Block-ESP"));
	}

	@Override
	protected void init() {
		pb = Math.min(this.width - 16, 460);
		ph = Math.min(this.height - 16, 300);
		px = (this.width - pb) / 2;
		py = (this.height - ph) / 2;
		iy = py + 54;
		ih = py + ph - 18 - iy;
		if (alle == null) {
			List<Eintrag> l = new ArrayList<>();
			for (Block b : BuiltInRegistries.BLOCK) {
				Item it = b.asItem();
				if (it == Items.AIR) {
					continue;
				}
				l.add(new Eintrag(BuiltInRegistries.BLOCK.getKey(b).getPath(), b.getName().getString(), it));
			}
			l.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
			alle = l;
		}
		feld = new EditBox(this.font, px + 12, py + 28, Math.min(200, pb - 24), 16, Component.literal("Suche"));
		feld.setHint(Component.literal("Suchen, z. B. Diamant oder diamond"));
		feld.setValue(suche);
		feld.setResponder(t -> {
			suche = t;
			scroll = 0;
		});
		this.addRenderableWidget(feld);
		this.setInitialFocus(feld);
	}

	private List<Eintrag> sichtbar() {
		Set<String> an = new HashSet<>(Einstellungen.blockEspBloecke());
		String s = suche.toLowerCase(Locale.ROOT).trim();
		List<Eintrag> vorne = new ArrayList<>(), hinten = new ArrayList<>();
		for (Eintrag e : alle) {
			if (!s.isEmpty() && !e.name().toLowerCase(Locale.ROOT).contains(s) && !e.id().contains(s.replace(' ', '_'))) {
				continue;
			}
			(an.contains(e.id()) ? vorne : hinten).add(e);
		}
		vorne.addAll(hinten);
		return vorne;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		flaechen.clear();
		Set<String> an = new HashSet<>(Einstellungen.blockEspBloecke());
		HelferMenu.rund(g, px - 1, py - 1, px + pb + 1, py + ph + 1, HelferMenu.RAND);
		HelferMenu.rund(g, px, py, px + pb, py + ph, HelferMenu.HINTERGRUND);
		int x0 = px + 12;
		int breiteInnen = pb - 24;
		g.text(this.font, Component.literal("Block-ESP: Blöcke wählen").withStyle(ChatFormatting.BOLD), x0, py + 13, HelferMenu.TEXT);
		String zahl = an.size() + " gewählt";
		g.text(this.font, zahl, px + pb - 12 - this.font.width(zahl), py + 13, HelferMenu.GRAU);
		int bx = x0 + Math.min(200, pb - 24) + 8;
		knopf(g, bx, py + 28, "Keine", mx, my, () -> setzen(List.of()));
		g.fill(x0, py + 48, x0 + breiteInnen, py + 49, HelferMenu.RAND);

		List<Eintrag> liste = sichtbar();
		int spalten = Math.max(1, (breiteInnen + LUECKE) / (130 + LUECKE));
		int breite = (breiteInnen - (spalten - 1) * LUECKE) / spalten;
		int zeilen = (liste.size() + spalten - 1) / spalten;
		int gesamt = zeilen * (KACHEL_H + LUECKE) - LUECKE;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, gesamt - ih)));
		int oben = iy - (int) scroll;
		boolean mausDrin = mx >= x0 && mx < x0 + breiteInnen && my >= iy && my < iy + ih;
		g.enableScissor(x0, iy, x0 + breiteInnen, iy + ih);
		for (int i = 0; i < liste.size(); i++) {
			Eintrag e = liste.get(i);
			int x = x0 + (i % spalten) * (breite + LUECKE);
			int y = oben + (i / spalten) * (KACHEL_H + LUECKE);
			if (y + KACHEL_H < iy || y > iy + ih) {
				continue;
			}
			boolean gewaehlt = an.contains(e.id());
			boolean drauf = mausDrin && mx >= x && mx < x + breite && my >= y && my < y + KACHEL_H;
			HelferMenu.rund(g, x, y, x + breite, y + KACHEL_H, drauf ? HelferMenu.KARTE_DRAUF : (gewaehlt ? HelferMenu.KARTE_AN : HelferMenu.KARTE));
			if (gewaehlt) {
				g.fill(x, y + 4, x + 2, y + KACHEL_H - 4, HelferMenu.AKZENT);
			}
			g.item(stapel.computeIfAbsent(e.item(), ItemStack::new), x + 4, y + 3);
			g.text(this.font, this.font.plainSubstrByWidth(e.name(), breite - 28), x + 24, y + 7, gewaehlt ? HelferMenu.TEXT : HelferMenu.GRAU);
			int sichtOben = Math.max(y, iy);
			int sichtH = Math.min(y + KACHEL_H, iy + ih) - sichtOben;
			if (sichtH > 0) {
				String id = e.id();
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
		g.text(this.font, "Gewählte Blöcke werden umrandet (durch Wände). Zurück: Esc", x0, py + ph - 13, HelferMenu.DUNKEL);
		super.extractRenderState(g, mx, my, delta);
	}

	private void knopf(GuiGraphicsExtractor g, int x, int y, String text, int mx, int my, Runnable aktion) {
		int b = this.font.width(text) + 12;
		boolean drauf = mx >= x && mx < x + b && my >= y && my < y + 16;
		HelferMenu.rund(g, x, y, x + b, y + 16, drauf ? HelferMenu.KARTE_DRAUF : HelferMenu.KARTE);
		g.text(this.font, text, x + 6, y + 4, HelferMenu.TEXT);
		flaechen.add(new Flaeche(x, y, b, 16, aktion));
	}

	private static void umschalten(String id) {
		Set<String> neu = new HashSet<>(Einstellungen.blockEspBloecke());
		if (!neu.remove(id)) {
			neu.add(id);
		}
		setzen(new ArrayList<>(neu));
	}

	private static void setzen(List<String> ids) {
		Einstellungen.blockEspBloeckeSetzen(ids);
		BlockEsp.neuSuchen();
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
