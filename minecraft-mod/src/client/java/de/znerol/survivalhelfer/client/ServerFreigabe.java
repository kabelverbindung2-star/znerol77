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
public class ServerFreigabe extends Screen {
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
	protected void init() {
		pb = Math.min(this.width - 16, 420);
		ph = Math.min(this.height - 16, 280);
		px = (this.width - pb) / 2;
		py = (this.height - ph) / 2;
		feld = new EditBox(this.font, px + 12, py + 46, pb - 24 - 90, 16, Component.literal("Server-Adresse"));
		feld.setMaxLength(100);
		feld.setHint(Component.literal("Server-Adresse, z. B. meinserver.de").withStyle(ChatFormatting.DARK_GRAY));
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
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		flaechen.clear();
		HelferMenu.rund(g, px - 1, py - 1, px + pb + 1, py + ph + 1, HelferMenu.RAND);
		HelferMenu.rund(g, px, py, px + pb, py + ph, HelferMenu.HINTERGRUND);
		int x0 = px + 12;
		g.text(this.font, Component.literal("Mod-Server").withStyle(ChatFormatting.BOLD), x0, py + 12, HelferMenu.TEXT);
		g.text(this.font, "Nur auf diesen Servern läuft die Mod. Deine eigene Welt geht immer.", x0, py + 27, HelferMenu.GRAU);
		knopf(g, px + pb - 12 - 84, py + 46, 84, "Hinzufügen", mx, my, this::hinzufuegen);

		int y = py + 72;
		g.text(this.font, "Erlaubt:", x0, y, HelferMenu.TEXT);
		y += 14;
		List<String> erlaubt = new ArrayList<>(Einstellungen.erlaubteServer());
		if (erlaubt.isEmpty()) {
			g.text(this.font, "noch keiner", x0 + 8, y, HelferMenu.DUNKEL);
			y += 14;
		}
		for (String a : erlaubt) {
			if (y > py + ph - 70) {
				break;
			}
			g.text(this.font, a, x0 + 8, y + 4, HelferMenu.TEXT);
			knopf(g, px + pb - 12 - 20, y, 20, "✕", mx, my, () -> Einstellungen.serverEntfernen(a));
			y += 18;
		}

		y += 6;
		g.text(this.font, "Deine gespeicherten Server (Klick = erlauben):", x0, y, HelferMenu.GRAU);
		y += 14;
		int x = x0;
		for (ServerData d : gespeichert) {
			if (Einstellungen.serverErlaubt(d.ip)) {
				continue;
			}
			String t = d.name + " (" + Einstellungen.serverAdresse(d.ip) + ")";
			int b = this.font.width(t) + 12;
			if (x + b > px + pb - 12) {
				x = x0;
				y += 20;
			}
			if (y > py + ph - 30) {
				break;
			}
			knopf(g, x, y, b, t, mx, my, () -> Einstellungen.serverErlauben(d.ip));
			x += b + 4;
		}
		g.text(this.font, "Zurück: Esc", px + pb - 12 - this.font.width("Zurück: Esc"), py + ph - 14, HelferMenu.DUNKEL);
		super.extractRenderState(g, mx, my, delta);
	}

	private void knopf(GuiGraphicsExtractor g, int x, int y, int b, String text, int mx, int my, Runnable aktion) {
		boolean drauf = mx >= x && mx < x + b && my >= y && my < y + 16;
		HelferMenu.rund(g, x, y, x + b, y + 16, drauf ? HelferMenu.KARTE_DRAUF : HelferMenu.KARTE);
		g.text(this.font, text, x + (b - this.font.width(text)) / 2, y + 4, HelferMenu.TEXT);
		flaechen.add(new Flaeche(x, y, b, 16, aktion));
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
	public void onClose() {
		this.minecraft.setScreenAndShow(zurueck);
	}
}
