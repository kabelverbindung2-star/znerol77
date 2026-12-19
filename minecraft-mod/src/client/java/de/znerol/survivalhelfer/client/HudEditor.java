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
		infoKasten = HelferHud.block(g, this.font, infoZeilen(), info[0], info[1], 0xFFFFFF55);
		listeKasten = HelferHud.block(g, this.font, listeZeilen(), liste[0], liste[1], 0xFF55FFFF);
		float[] radar = Einstellungen.radarPos();
		radarKasten = HelferHud.block(g, this.font, radarZeilen(), radar[0], radar[1], 0xFFFFAA55);
		rahmen(g, radarKasten, ziehen == RADAR || drin(radarKasten, mouseX, mouseY));
		rahmen(g, infoKasten, ziehen == INFO || drin(infoKasten, mouseX, mouseY));
		rahmen(g, listeKasten, ziehen == LISTE || drin(listeKasten, mouseX, mouseY));

		int mitte = this.height / 2;
		g.centeredText(this.font, "HUD bearbeiten", this.width / 2, mitte - 20, 0xFFFFFFFF);
		g.centeredText(this.font, "Zieh die Anzeigen mit der Maus an ihren Platz.", this.width / 2, mitte - 6, 0xFFB8C0D0);
		g.centeredText(this.font, "R = zurücksetzen   Esc = fertig", this.width / 2, mitte + 8, 0xFF8A93A6);
	}

	private static void rahmen(GuiGraphicsExtractor g, int[] k, boolean hell) {
		g.outline(k[0] - 1, k[1] - 1, k[2] + 2, k[3] + 2, hell ? 0xFFFFFFFF : 0xFF4F7BD9);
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
		int[] kasten = ziehen == INFO ? infoKasten : (ziehen == LISTE ? listeKasten : radarKasten);
		double x = event.x() - greifX;
		double y = event.y() - greifY;
		float fx = anteil(x, this.width, kasten[2]);
		float fy = anteil(y, this.height, kasten[3]);
		if (ziehen == INFO) {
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
		this.minecraft.setScreenAndShow(new HelferMenu());
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
