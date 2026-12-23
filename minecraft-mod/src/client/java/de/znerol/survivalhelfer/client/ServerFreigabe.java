package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/**
 * Liste der Server, auf denen die Mod laufen darf. Oben ein Feld für die Adresse (z. B. "meinserver.de" oder
 * "192.168.0.5:25566"), darunter die erlaubten Server (Klick auf ✕ entfernt) und deine gespeicherten Server zum
 * schnellen Hinzufügen.
 */
public class ServerFreigabe extends SaskiaScreen {
	private record Flaeche(int x, int y, int b, int h, Runnable aktion) {
		boolean drin(double mx, double my) {
			return mx >= x && mx < x + b && my >= y && my < y + h;
		}
	}

	private final Screen zurueck;
	private final List<Flaeche> flaechen = new ArrayList<>();
	private final List<ServerData> gespeichert = new ArrayList<>();
	private EditBox feld;
	private int px;
	private int py;
	private int pb;
	private int ph;

	public ServerFreigabe(Screen zurueck) {
		super(Component.literal("Mod-Server"));
		this.zurueck = zurueck;
	}

	@Override
	protected void aufbau() {
		pb = Math.min(this.width - 16, 500);
		ph = Math.min(this.height - 16, 360);
		px = (this.width - pb) / 2;
		py = (this.height - ph) / 2;
		feld = new Feld(this.font, px + 16, py + 54, pb - 32 - 102, 24, "Server-Adresse, z. B. meinserver.de");
		feld.setMaxLength(100);
		addRenderableWidget(feld);
		setInitialFocus(feld);
		gespeichert.clear();
		try {
			ServerList liste = new ServerList(this.minecraft);
			liste.load();
			for (int i = 0; i < liste.size(); i++) {
				gespeichert.add(liste.get(i));
			}
		} catch (RuntimeException e) {
			// Keine gespeicherten Server: dann nur das Feld
		}
	}

	private void hinzufuegen() {
		if (!feld.getValue().isBlank()) {
			Einstellungen.serverErlauben(feld.getValue());
			feld.setValue("");
		}
	}

	@Override
	protected void zeichne(GuiGraphicsExtractor g, int mx, int my, float delta) {
		flaechen.clear();
		SaskiaScreen.fenster(g, px, py, pb, ph);
		Stil.rahmen(g, px, py, px + pb, py + ph, 12, HelferMenu.RAND_HELL);
		int x0 = px + 16;
		Stil.text(g, "Mod-Server", x0, py + 16, 13F, true, HelferMenu.TEXT);
		Stil.text(g, "Nur auf diesen Servern läuft die Mod. Deine eigene Welt geht immer.", x0, py + 35, HelferMenu.GRAU);
		int hx = px + pb - 16 - 94;
		HelferMenu.hauptKnopf(g, hx, py + 54, 94, 24, "Hinzufügen", mx >= hx && mx < hx + 94 && my >= py + 54 && my < py + 78);
		flaechen.add(new Flaeche(hx, py + 54, 94, 24, this::hinzufuegen));

		int y = py + 94;
		Stil.text(g, "Erlaubt:", x0, y, HelferMenu.TEXT);
		y += 14;
		List<String> erlaubt = new ArrayList<>(Einstellungen.erlaubteServer());
		if (erlaubt.isEmpty()) {
			Stil.text(g, "noch keiner", x0 + 8, y, HelferMenu.DUNKEL);
			y += 14;
		}
		for (String a : erlaubt) {
			if (y > py + ph - 90) {
				break;
			}
			int kx = px + pb - 16 - 24;
			boolean weg = mx >= kx && mx < kx + 20 && my >= y + 2 && my < y + 22;
			Stil.rund(g, x0, y, px + pb - 16, y + 24, 7, HelferMenu.KARTE);
			Stil.rahmen(g, x0, y, px + pb - 16, y + 24, 7, HelferMenu.RAND);
			Stil.rund(g, x0 + 10, y + 9.5F, x0 + 15, y + 14.5F, 2.5F, HelferMenu.GRUEN);
			Stil.text(g, a, x0 + 22, y + 8.5F, HelferMenu.TEXT);
			if (weg) {
				Stil.rund(g, kx, y + 2, kx + 20, y + 22, 6, 0xFF4A1F24);
			}
			Stil.kreuz(g, kx + 10, y + 12, weg ? HelferMenu.ROT : HelferMenu.DUNKEL);
			flaechen.add(new Flaeche(kx, y + 2, 20, 20, () -> Einstellungen.serverEntfernen(a)));
			y += 28;
		}

		y += 6;
		if (gespeichert.stream().anyMatch(d -> !Einstellungen.serverErlaubt(d.ip))) {
			Stil.text(g, "Deine gespeicherten Server (Klick = erlauben):", x0, y, HelferMenu.GRAU);
		}
		y += 16;
		int x = x0;
		for (ServerData d : gespeichert) {
			if (Einstellungen.serverErlaubt(d.ip)) {
				continue;
			}
			String t = d.name + " (" + Einstellungen.serverAdresse(d.ip) + ")";
			int b = Stil.breite(t) + 18;
			if (x + b > px + pb - 16) {
				x = x0;
				y += 26;
			}
			if (y > py + ph - 42) {
				break;
			}
			knopf(g, x, y, b, t, mx, my, () -> Einstellungen.serverErlauben(d.ip));
			x += b + 6;
		}
		Stil.text(g, "Zurück: Esc", px + pb - 16 - Stil.breite("Zurück: Esc"), py + ph - 16, HelferMenu.DUNKEL);
		super.zeichne(g, mx, my, delta);
	}

	private void knopf(GuiGraphicsExtractor g, int x, int y, int b, String text, int mx, int my, Runnable aktion) {
		boolean drauf = mx >= x && mx < x + b && my >= y && my < y + 20;
		HelferMenu.nebenKnopf(g, x, y, b, 20, text, drauf, HelferMenu.TEXT);
		flaechen.add(new Flaeche(x, y, b, 20, aktion));
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if ((event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) && feld.isFocused()) {
			hinzufuegen();
			return true;
		}
		return super.keyPressed(event);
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
	public void onClose() {
		this.minecraft.setScreenAndShow(zurueck);
	}
}
