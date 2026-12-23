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
public class BlockAuswahlScreen extends SaskiaScreen {
	private static final int KACHEL_H = 28;
	private static final int LUECKE = 6;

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
	protected void aufbau() {
		pb = Math.min(this.width - 16, 640);
		ph = Math.min(this.height - 16, 420);
		px = (this.width - pb) / 2;
		py = (this.height - ph) / 2;
		iy = py + 74;
		ih = py + ph - 24 - iy;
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
		feld = new Feld(this.font, px + 16, py + 38, Math.min(260, pb - 32), 24, "Suchen, z. B. Diamant oder diamond");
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
	protected void zeichne(GuiGraphicsExtractor g, int mx, int my, float delta) {
		flaechen.clear();
		Set<String> an = new HashSet<>(Einstellungen.blockEspBloecke());
		SaskiaScreen.fenster(g, px, py, pb, ph);
		Stil.rahmen(g, px, py, px + pb, py + ph, 12, HelferMenu.RAND_HELL);
		int x0 = px + 16;
		int breiteInnen = pb - 32;
		Stil.text(g, "Block-ESP: Blöcke wählen", x0, py + 16, 13F, true, HelferMenu.TEXT);
		String zahl = an.size() + " gewählt";
		Stil.text(g, zahl, px + pb - 16 - Stil.breite(zahl), py + 18, HelferMenu.GRAU);
		int bx = x0 + Math.min(260, pb - 32) + 8;
		knopf(g, bx, py + 38, "Keine", mx, my, () -> setzen(List.of()));

		List<Eintrag> liste = sichtbar();
		int spalten = Math.max(1, (breiteInnen + LUECKE) / (145 + LUECKE));
		int breite = (breiteInnen - (spalten - 1) * LUECKE) / spalten;
		int zeilen = (liste.size() + spalten - 1) / spalten;
		int gesamt = zeilen * (KACHEL_H + LUECKE) - LUECKE;
		scroll = Math.max(0, Math.min(scroll, Math.max(0, gesamt - ih)));
		int oben = iy - (int) scroll;
		boolean mausDrin = mx >= x0 && mx < x0 + breiteInnen && my >= iy && my < iy + ih;
		g.enableScissor(x0 - 2, iy - 1, x0 + breiteInnen + 3, iy + ih);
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
			Stil.rahmen(g, x, y, x + breite, y + KACHEL_H, 7, gewaehlt ? Stil.deck(HelferMenu.AKZENT, 0.8F) : HelferMenu.RAND);
			g.item(stapel.computeIfAbsent(e.item(), ItemStack::new), x + 7, y + 6);
			Stil.text(g, Stil.kurz(e.name(), breite - 38), x + 30, y + 10.5F, gewaehlt ? HelferMenu.TEXT : HelferMenu.GRAU);
			int sichtOben = Math.max(y, iy);
			int sichtH = Math.min(y + KACHEL_H, iy + ih) - sichtOben;
			if (sichtH > 0) {
				String id = e.id();
				flaechen.add(new Flaeche(x, sichtOben, breite, sichtH, () -> umschalten(id)));
			}
		}
		g.disableScissor();
		if (gesamt > ih) {
			HelferMenu.scrollbalken(g, px + pb - 9, iy, ih, gesamt, scroll);
		}
		Stil.text(g, "Gewählte Blöcke werden umrandet (durch Wände). Zurück: Esc", x0, py + ph - 15, HelferMenu.DUNKEL);
		super.zeichne(g, mx, my, delta);
	}

	private void knopf(GuiGraphicsExtractor g, int x, int y, String text, int mx, int my, Runnable aktion) {
		int b = Stil.breite(text) + 20;
		boolean drauf = mx >= x && mx < x + b && my >= y && my < y + 24;
		HelferMenu.nebenKnopf(g, x, y, b, 24, text, drauf, HelferMenu.TEXT);
		flaechen.add(new Flaeche(x, y, b, 24, aktion));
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
