package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * Das Menü (Rechte Umschalttaste). Oben Reiter für die Bereiche,
 * darunter die Knöpfe zum An- und Ausschalten.
 */
public class HelferMenu extends Screen {
	private static final String[] REITER = {Hacks.SEHEN, Hacks.BEWEGEN, Hacks.UEBERLEBEN, "Aussehen", "Waypoints"};
	private static final String[] REITER_KURZ = {"Sehen", "Bewegen", "Überleben", "Aussehen", "Waypoints"};
	private static final int KNOPF = 20;
	private static final int ZEILE = 24;

	/** Welcher Reiter offen ist (bleibt gemerkt, solange das Spiel läuft). */
	private static int reiter = 0;

	private EditBox nameFeld;
	private String nameMerken = "";

	public HelferMenu() {
		super(Component.literal("Survival-Helfer"));
	}

	@Override
	protected void init() {
		// Reiter oben
		int reiterBreite = Math.min(84, (this.width - 20) / REITER.length);
		int reiterLinks = (this.width - reiterBreite * REITER.length) / 2;
		for (int i = 0; i < REITER.length; i++) {
			final int nummer = i;
			Component text = Component.literal(REITER_KURZ[i])
					.withStyle(i == reiter ? ChatFormatting.YELLOW : ChatFormatting.WHITE);
			Button b = Button.builder(text, x -> {
				reiter = nummer;
				neuAufbauen();
			}).bounds(reiterLinks + i * reiterBreite, 22, reiterBreite - 2, KNOPF).build();
			b.active = i != reiter;
			addRenderableWidget(b);
		}

		List<Button> knoepfe = new ArrayList<>();
		String bereich = REITER[reiter];
		if (reiter <= 2) {
			for (Hacks.Hack hack : Hacks.ALLE) {
				if (hack.kategorie().equals(bereich)) {
					knoepfe.add(Button.builder(anAus(hack.name(), hack.istAn()), b -> {
						SurvivalHelferClient.setzen(this.minecraft, hack, !hack.istAn(), false);
						neuAufbauen();
					}).build());
				}
			}
			if (reiter == 0) {
				knoepfe.add(Button.builder(wert("Zeit", Einstellungen.ZEIT_NAMEN[Einstellungen.zeit()]), b -> {
					Einstellungen.naechsteZeit();
					neuAufbauen();
				}).build());
			}
			raster(knoepfe, 54);
		} else if (reiter == 3) {
			knoepfe.add(Button.builder(wert("Sichtfeld", Einstellungen.fovName()), b -> {
				Einstellungen.naechsterFov();
				neuAufbauen();
			}).build());
			knoepfe.add(Button.builder(wert("Fadenkreuz", Einstellungen.FADENKREUZ_NAMEN[Einstellungen.fadenkreuz()]), b -> {
				Einstellungen.naechstesFadenkreuz();
				neuAufbauen();
			}).build());
			knoepfe.add(Button.builder(wert("Farbe", Einstellungen.farbName()), b -> {
				Einstellungen.naechsteFarbe();
				neuAufbauen();
			}).build());
			int y = raster(knoepfe, 54);
			hinweis(y + 6, "Zoom: Taste C gedrückt halten");
		} else {
			waypoints();
		}
	}

	/** Ordnet Knöpfe in zwei Spalten an. Gibt die y-Position unter dem letzten Knopf zurück. */
	private int raster(List<Button> knoepfe, int oben) {
		int breite = Math.min(160, (this.width - 30) / 2);
		int links = this.width / 2 - breite - 3;
		int y = oben;
		for (int i = 0; i < knoepfe.size(); i++) {
			Button b = knoepfe.get(i);
			int spalte = i % 2;
			y = oben + (i / 2) * ZEILE;
			b.setRectangle(breite, KNOPF, links + spalte * (breite + 6), y);
			addRenderableWidget(b);
		}
		return y + ZEILE;
	}

	private void waypoints() {
		int breite = Math.min(160, (this.width - 30) / 2);
		int links = this.width / 2 - breite - 3;
		int rechts = links + breite + 6;
		int y = 54;

		nameFeld = new EditBox(this.font, links, y, breite, KNOPF, Component.literal("Name"));
		nameFeld.setMaxLength(24);
		nameFeld.setHint(Component.literal("Name, z. B. Haus").withStyle(ChatFormatting.DARK_GRAY));
		nameFeld.setValue(nameMerken);
		addRenderableWidget(nameFeld);

		addRenderableWidget(Button.builder(Component.literal("Hier speichern"), b -> {
			LocalPlayer player = this.minecraft.player;
			if (player == null || this.minecraft.level == null) {
				return;
			}
			String name = nameFeld.getValue().trim();
			if (name.isEmpty()) {
				name = "Punkt " + (Waypoints.alle().size() + 1);
			}
			BlockPos pos = player.blockPosition();
			Waypoints.hinzufuegen(name, pos.getX(), pos.getY(), pos.getZ(),
					this.minecraft.level.dimension().identifier().toString());
			nameMerken = "";
			rebuildWidgets();
		}).bounds(rechts, y, breite, KNOPF).build());
		y += ZEILE + 6;

		if (Waypoints.alle().isEmpty()) {
			hinweis(y, "Noch keine Waypoints. Name eingeben und \"Hier speichern\".");
			return;
		}
		hinweis(y, "Klick auf den Namen: anzeigen an/aus. X: löschen.");
		y += 14;

		int platz = Math.max(1, (this.height - y - 4) / ZEILE) * 2;
		List<Waypoints.Punkt> punkte = List.copyOf(Waypoints.alle());
		for (int i = 0; i < punkte.size() && i < platz; i++) {
			Waypoints.Punkt p = punkte.get(i);
			int x = i % 2 == 0 ? links : rechts;
			int zy = y + (i / 2) * ZEILE;
			Component name = Component.literal(p.name + " (" + p.x + ", " + p.y + ", " + p.z + ")")
					.withStyle(p.aktiv ? ChatFormatting.AQUA : ChatFormatting.GRAY);
			addRenderableWidget(Button.builder(name, b -> {
				Waypoints.umschalten(p);
				neuAufbauen();
			}).bounds(x, zy, breite - KNOPF - 2, KNOPF).build());
			addRenderableWidget(Button.builder(Component.literal("X").withStyle(ChatFormatting.RED), b -> {
				Waypoints.entfernen(p);
				neuAufbauen();
			}).bounds(x + breite - KNOPF, zy, KNOPF, KNOPF).build());
		}
	}

	private void hinweis(int y, String text) {
		addRenderableOnly(new StringWidget(10, y, this.width - 20, 10,
				Component.literal(text).withStyle(ChatFormatting.GRAY), this.font));
	}

	private void neuAufbauen() {
		if (nameFeld != null) {
			nameMerken = nameFeld.getValue();
		}
		nameFeld = null;
		rebuildWidgets();
	}

	private static Component anAus(String name, boolean an) {
		return Component.literal(name + ": ")
				.append(an ? Component.literal("AN").withStyle(ChatFormatting.GREEN)
						: Component.literal("AUS").withStyle(ChatFormatting.RED));
	}

	private static Component wert(String name, String wert) {
		return Component.literal(name + ": ").append(Component.literal(wert).withStyle(ChatFormatting.AQUA));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(this.font, this.title, this.width / 2, 8, 0xFFFFFF55);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
