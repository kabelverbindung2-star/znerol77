package de.znerol.survivalhelfer.client;

import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * HUD bearbeiten: die Koordinaten-Anzeige, die Liste der aktiven Hilfen und das Mob-Radar
 * mit der Maus verschieben. Esc = fertig, R = zurücksetzen.
 */
public class HudEditor extends Screen {
	private static final int INFO = 0;
	private static final int LISTE = 1;
	private static final int RADAR = 2;

	/** Ab hier: die Anzeigen aus HudMehr. */
	private static final int MEHR = 10;
	private final int[][] mehrKasten = new int[HudMehr.TEILE.size()][];

	private int ziehen = -1;
	private double greifX;
	private double greifY;
	private int[] infoKasten = new int[4];
	private int[] listeKasten = new int[4];
	private int[] radarKasten = new int[4];

	public HudEditor() {
		super(Component.literal("HUD bearbeiten"));
	}

	private List<String> infoZeilen() {
		if (this.minecraft.player != null && this.minecraft.level != null) {
			return HelferHud.infoZeilen(this.minecraft.player, this.minecraft.level.dimension().identifier().toString());
		}
		return List.of("X 0  Y 64  Z 0", "Richtung: Norden");
	}

	private static List<String> listeZeilen() {
		List<String> zeilen = HelferHud.listeZeilen();
		return zeilen.isEmpty() ? List.of("Aktive Hilfen", "(Beispiel)") : zeilen;
	}

	private List<String> radarZeilen() {
		List<String> zeilen = this.minecraft.player != null ? MobRadar.zeilen(this.minecraft.player) : List.of();
		return zeilen.isEmpty() ? List.of("Mob-Radar (Beispiel)", "Zombie: 8 m, links", "Creeper: 12 m, hinter dir") : zeilen;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// Kein Unschärfe-Effekt: man soll sehen, wo die Anzeigen im Spiel stehen.
		g.fill(0, 0, this.width, this.height, 0x50000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);

		float[] info = Einstellungen.infoPos();
		float[] liste = Einstellungen.listePos();
		infoKasten = HelferHud.block(g, this.font, infoZeilen(), info[0], info[1], 0xFFF4F4F5);
		listeKasten = HelferHud.block(g, this.font, listeZeilen(), liste[0], liste[1], 0);
		float[] radar = Einstellungen.radarPos();
		radarKasten = HelferHud.block(g, this.font, radarZeilen(), radar[0], radar[1], 0xFFFFAA55);
		rahmen(g, radarKasten, ziehen == RADAR || drin(radarKasten, mouseX, mouseY));
		rahmen(g, infoKasten, ziehen == INFO || drin(infoKasten, mouseX, mouseY));
		rahmen(g, listeKasten, ziehen == LISTE || drin(listeKasten, mouseX, mouseY));

		for (int i = 0; i < HudMehr.TEILE.size(); i++) {
			HudMehr.Teil t = HudMehr.TEILE.get(i);
			mehrKasten[i] = null;
			if (t.an().an() && this.minecraft.player != null) {
				int[] k = t.kasten(this.width, this.height);
				t.malen().malen(g, this.minecraft, this.minecraft.player, k[0], k[1], true);
				mehrKasten[i] = k;
				rahmen(g, k, ziehen == MEHR + i || drin(k, mouseX, mouseY));
			}
		}

		float mx = this.width / 2F, my = this.height * 0.78F;
		Stil.schatten(g, mx - 115, my - 26, mx + 115, my + 30, 14, 0xA0000000);
		Stil.rund(g, mx - 115, my - 28, mx + 115, my + 28, 8, 0xF00E0E13);
		Stil.rahmen(g, mx - 115, my - 28, mx + 115, my + 28, 8, HelferMenu.RAND_HELL);
		Stil.mitte(g, "HUD bearbeiten", mx, my - 19, 12F, true, HelferMenu.TEXT);
		Stil.mitte(g, "Zieh die Anzeigen mit der Maus an ihren Platz.", mx, my - 2, 8.5F, false, HelferMenu.GRAU_HELL);
		Stil.mitte(g, "R: zurücksetzen  ·  Esc: fertig", mx, my + 13, 8F, false, HelferMenu.GRAU);
	}

	private static void rahmen(GuiGraphicsExtractor g, int[] k, boolean hell) {
		Stil.rahmen(g, k[0] - 3, k[1] - 3, k[0] + k[2] + 3, k[1] + k[3] + 3, 5, hell ? 0xFFFFFFFF : HelferMenu.AKZENT);
	}

	private static boolean drin(int[] k, double x, double y) {
		return x >= k[0] - 1 && x < k[0] + k[2] + 1 && y >= k[1] - 1 && y < k[1] + k[3] + 1;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doppelt) {
		if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			// Was zuletzt gezeichnet wurde, liegt oben, also zuerst prüfen
			int[] kasten = null;
			if (drin(radarKasten, event.x(), event.y())) {
				ziehen = RADAR;
				kasten = radarKasten;
			} else if (drin(listeKasten, event.x(), event.y())) {
				ziehen = LISTE;
				kasten = listeKasten;
			} else if (drin(infoKasten, event.x(), event.y())) {
				ziehen = INFO;
				kasten = infoKasten;
			}
			for (int i = 0; i < mehrKasten.length; i++) {
				if (mehrKasten[i] != null && drin(mehrKasten[i], event.x(), event.y())) {
					ziehen = MEHR + i;
					kasten = mehrKasten[i];
				}
			}
			if (kasten != null) {
				greifX = event.x() - kasten[0];
				greifY = event.y() - kasten[1];
				return true;
			}
		}
		return super.mouseClicked(event, doppelt);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (ziehen < 0) {
			return super.mouseDragged(event, dx, dy);
		}
		int[] kasten = ziehen >= MEHR ? mehrKasten[ziehen - MEHR] : ziehen == INFO ? infoKasten : (ziehen == LISTE ? listeKasten : radarKasten);
		double x = event.x() - greifX;
		double y = event.y() - greifY;
		float fx = anteil(x, this.width, kasten[2]);
		float fy = anteil(y, this.height, kasten[3]);
		if (ziehen >= MEHR) {
			HudMehr.Teil t = HudMehr.TEILE.get(ziehen - MEHR);
			t.x().setzen(Math.round(fx * 1000));
			t.y().setzen(Math.round(fy * 1000));
		} else if (ziehen == INFO) {
			Einstellungen.infoPos(fx, fy);
		} else if (ziehen == LISTE) {
			Einstellungen.listePos(fx, fy);
		} else {
			Einstellungen.radarPos(fx, fy);
		}
		return true;
	}

	/** Rechnet eine Position in einen Wert von 0 bis 1 um (passend zu HelferHud.ecke). */
	private static float anteil(double pos, int bild, int groesse) {
		int platz = bild - 4 - groesse;
		return platz <= 0 ? 0F : (float) ((pos - 2) / platz);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (ziehen >= 0) {
			ziehen = -1;
			Einstellungen.speichern();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == GLFW.GLFW_KEY_R) {
			Einstellungen.hudZuruecksetzen();
			Einstellungen.speichern();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		Einstellungen.speichern();
		this.minecraft.setScreenAndShow(HelferMenu.neu());
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
