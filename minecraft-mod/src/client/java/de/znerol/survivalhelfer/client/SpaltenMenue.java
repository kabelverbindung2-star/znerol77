package de.znerol.survivalhelfer.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Zweite Ansicht vom Menü: alle Bereiche nebeneinander als Spalten, jeder Hack eine Zeile. So sieht man alles auf einmal.
 * Linksklick: an/aus. Rechtsklick: Einstellungen. Köpfe mit der Maus ziehen: Spalten verschieben.
 */
final class SpaltenMenue extends SaskiaScreen {
	private static final int BREITE = 126, KOPF = 24, ZEILE = 17, LUECKE = 8;
	private static final String[] BEREICHE = {"KAMPF", "BEWEGEN", "UEBERLEBEN", "SEHEN", "AUSSEHEN"};
	private static final Map<String, Double> ROLLEN = new HashMap<>();
	private static final Map<String, Boolean> ZU = new HashMap<>();
	/** Verschobene Spalten (Abstand zur normalen Stelle), bis zum Spielende. */
	private static final Map<String, float[]> VERSCHOBEN = new HashMap<>();

	private record Spalte(String id, float x, float y, float b, float h, float inhalt) {
	}

	private final HelferMenu quelle = new HelferMenu();
	private final List<Spalte> spalten = new ArrayList<>();
	private EditBoxHalter suche;
	private String ziehen;
	private double griffX, griffY;
	private boolean gezogen;
	private HelferMenu.Kachel tipp;
	private String tippVorher = "";
	private long tippSeit;

	/** Nur damit das Feld einen Namen hat. */
	private record EditBoxHalter(Feld feld) {
	}

	SpaltenMenue() {
		super(Component.literal("Saskia Client"));
		Stil.vonVorn("spalten_auf");
	}

	/** Suchfeld nicht von selbst auswählen, sonst schließt die Menü-Taste das Menü nicht. */
	@Override
	protected void setInitialFocus() {
	}

	@Override
	protected void aufbau() {
		String alt = suche == null ? "" : suche.feld().getValue();
		Feld f = new Feld(this.font, this.width / 2 - 85, 12, 170, 22, "Suchen …");
		f.setMaxLength(30);
		f.setValue(alt);
		addRenderableWidget(f);
		suche = new EditBoxHalter(f);
	}

	private float startX(int i) {
		float gesamt = BEREICHE.length * BREITE + (BEREICHE.length - 1) * LUECKE;
		return Math.max(4, (this.width - gesamt) / 2F) + i * (breite() + LUECKE);
	}

	/** In kleinen Fenstern werden die Spalten schmaler. */
	private float breite() {
		return Math.min(BREITE, (this.width - 8 - (BEREICHE.length - 1) * LUECKE) / (float) BEREICHE.length);
	}

	@Override
	protected void zeichne(GuiGraphicsExtractor g, int mx, int my, float delta) {
		float auf = Stil.weich("spalten_auf", true, 0.18F);
		String wort = suche.feld().getValue().trim().toLowerCase(Locale.ROOT);
		List<HelferMenu.Kachel> alle = quelle.kachelnMitAnpassung();
		spalten.clear();
		tipp = null;
		for (int i = 0; i < BEREICHE.length; i++) {
			String id = BEREICHE[i];
			List<HelferMenu.Kachel> liste = new ArrayList<>();
			for (HelferMenu.Kachel k : alle) {
				if (k.bereich().equals(id) && !MenueAnpassung.versteckt(k.id())
						&& (wort.isEmpty() || (k.name() + " " + k.text()).toLowerCase(Locale.ROOT).contains(wort))) {
					liste.add(k);
				}
			}
			spalte(g, i, id, liste, mx, my, (1 - auf) * (10 + i * 5));
		}
		super.zeichne(g, mx, my, delta);
		Stil.lupe(g, suche.feld().getX() + suche.feld().getWidth() - 17, 20, HelferMenu.GRAU);
		dock(g, mx, my);
		String hinweis = "Linksklick: an/aus  ·  Rechtsklick: Einstellungen  ·  Kopf ziehen: verschieben  ·  Tab: Ansicht wechseln";
		Stil.mitte(g, hinweis, this.width / 2F, this.height - 12, 7.5F, false, HelferMenu.GRAU);
		tippZeigen(g, mx, my);
	}

	private static final String[][] DOCK = {{"FAVORITEN", "Favoriten"}, {"SKRIPTE", "Skripte"}, {"KI", "KI"}, {"WAYPOINTS", "Waypoints"}, {"MODS", "Mods"}, {"HUD", "HUD bearbeiten"}};
	private int dockDrauf = -1;

	/** Kleine Leiste unten: die Bereiche, die es nur in der Karten-Ansicht gibt. */
	private void dock(GuiGraphicsExtractor g, int mx, int my) {
		dockDrauf = -1;
		float gesamt = 8;
		for (String[] d : DOCK) {
			gesamt += Stil.breite(d[1], 8.5F, true) + 18;
		}
		float x = (this.width - gesamt) / 2F, y = this.height - 40;
		Stil.schatten(g, x, y + 3, x + gesamt, y + 25, 12, 0xA0000000);
		Stil.rund(g, x, y, x + gesamt, y + 22, 9, HelferMenu.HINTERGRUND);
		Stil.rahmen(g, x, y, x + gesamt, y + 22, 9, HelferMenu.RAND_HELL);
		float tx = x + 4;
		for (int i = 0; i < DOCK.length; i++) {
			float b = Stil.breite(DOCK[i][1], 8.5F, true) + 18;
			boolean drauf = mx >= tx && mx < tx + b && my >= y && my < y + 22;
			if (drauf) {
				dockDrauf = i;
			}
			float t = Stil.weich("dock:" + i, drauf, 0.1F);
			if (t > 0) {
				Stil.verlauf(g, tx, y + 3, tx + b, y + 19, 6, Stil.deck(HelferMenu.AKZENT, 0.6F * t), Stil.deck(HelferMenu.AKZENT2, 0.3F * t));
			}
			Stil.mitte(g, DOCK[i][1], tx + b / 2, y + 7.5F, 8.5F, true, Stil.mischen(HelferMenu.GRAU_HELL, 0xFFFFFFFF, t));
			tx += b;
		}
	}

	private void spalte(GuiGraphicsExtractor g, int i, String id, List<HelferMenu.Kachel> liste, int mx, int my, float tiefer) {
		float[] weg = VERSCHOBEN.getOrDefault(id, new float[2]);
		float b = breite(), x = startX(i) + weg[0], y = 44 + weg[1] + tiefer;
		boolean zu = ZU.getOrDefault(id, false);
		float inhalt = liste.size() * ZEILE + 6;
		float platz = Math.max(ZEILE * 3, this.height - 48 - y - KOPF);
		float h = zu ? 0 : Math.min(inhalt, platz);
		double rollen = Math.max(0, Math.min(ROLLEN.getOrDefault(id, 0.0), inhalt - h));
		ROLLEN.put(id, rollen);
		spalten.add(new Spalte(id, x, y, b, h, inhalt));

		Stil.schatten(g, x, y + 4, x + b, y + KOPF + h + 4, 16, 0xA0000000);
		Stil.rund(g, x, y, x + b, y + KOPF + h, 9, HelferMenu.HINTERGRUND);
		Stil.verlauf(g, x, y, x + b, y + KOPF, 9, Stil.deck(HelferMenu.AKZENT, 0.55F), Stil.deck(HelferMenu.AKZENT2, 0.25F));
		Stil.rahmen(g, x, y, x + b, y + KOPF + h, 9, HelferMenu.RAND_HELL);
		int an = 0;
		for (HelferMenu.Kachel k : liste) {
			an += k.an() != null && k.an().getAsBoolean() ? 1 : 0;
		}
		Stil.text(g, HelferMenu.bereichName(id), x + 10, y + 8, 10F, true, 0xFFFFFFFF);
		String zahl = zu ? "+" : an + "/" + liste.size();
		Stil.text(g, zahl, x + b - 9 - Stil.breite(zahl, 7.5F, true), y + 9, 7.5F, true, 0xC0FFFFFF);
		if (h <= 0) {
			return;
		}
		boolean drin = mx >= x && mx < x + b && my >= y + KOPF && my < y + KOPF + h;
		g.enableScissor((int) x, (int) (y + KOPF), (int) Math.ceil(x + b), (int) (y + KOPF + h));
		float zy = y + KOPF + 3 - (float) rollen;
		for (HelferMenu.Kachel k : liste) {
			if (zy + ZEILE > y + KOPF && zy < y + KOPF + h) {
				boolean drauf = drin && my >= zy && my < zy + ZEILE;
				if (drauf) {
					tipp = k;
				}
				zeile(g, k, x, zy, b, drauf);
			}
			zy += ZEILE;
		}
		g.disableScissor();
		if (inhalt > h + 1) {
			float bh = h * h / inhalt, by = y + KOPF + (float) (rollen / (inhalt - h)) * (h - bh);
			Stil.rund(g, x + b - 3, by, x + b - 1.2F, by + bh, 1, 0x60FFFFFF);
		}
	}

	private void zeile(GuiGraphicsExtractor g, HelferMenu.Kachel k, float x, float y, float b, boolean drauf) {
		boolean an = k.an() != null && k.an().getAsBoolean();
		float a = Stil.weich("karte_an:" + k.id(), an, 0.15F), d = Stil.weich("zeile_drauf:" + k.id(), drauf, 0.08F);
		float x1 = x + 4, x2 = x + b - 5, y2 = y + ZEILE - 1;
		if (d > 0) {
			Stil.rund(g, x1, y, x2, y2, 5, Stil.deck(0xFF2A2A36, d));
		}
		if (a > 0) {
			Stil.verlauf(g, x1, y, x2, y2, 5, Stil.deck(HelferMenu.AKZENT, 0.42F * a), Stil.deck(HelferMenu.AKZENT2, 0.08F * a));
			Stil.rund(g, x1, y + 4, x1 + 2, y2 - 4, 1, Stil.deck(HelferMenu.AKZENT2, a));
		}
		String wert = k.wert() == null ? "" : Stil.kurz(k.wert().get(), b * 0.45F, 7F, false);
		if (wert.isEmpty() && k.taste() != null && !k.taste().isUnbound()) {
			wert = Stil.kurz(k.taste().getTranslatedKeyMessage().getString(), b * 0.3F, 7F, false);
		}
		float w = wert.isEmpty() ? 0 : Stil.breite(wert, 7F, false) + 4;
		Stil.text(g, Stil.kurz(k.name(), b - 20 - w, 8.8F, an), x + 10, y + 4.6F, 8.8F, an, Stil.mischen(Stil.mischen(HelferMenu.GRAU_HELL, HelferMenu.TEXT, d), 0xFFFFFFFF, a));
		if (w > 0) {
			Stil.text(g, wert, x2 - w, y + 5.4F, 7F, false, Stil.mischen(HelferMenu.GRAU, HelferMenu.AKZENT2, k.wert() != null ? 0.6F : 0));
		}
	}

	private void tippZeigen(GuiGraphicsExtractor g, int mx, int my) {
		String jetzt = tipp == null ? "" : tipp.id();
		if (!jetzt.equals(tippVorher)) {
			tippVorher = jetzt;
			tippSeit = System.currentTimeMillis();
			Stil.vonVorn("tipp");
		}
		if (tipp == null || ziehen != null || System.currentTimeMillis() - tippSeit < 350) {
			return;
		}
		String taste = tipp.taste() != null && !tipp.taste().isUnbound() ? tipp.taste().getTranslatedKeyMessage().getString() : null;
		HelferMenu.tippKasten(g, mx, my, this.width, this.height, tipp.name(), Stil.umbrechen(tipp.text(), 200, 8.5F), taste,
				Stil.weich("tipp", true, 0.12F));
	}

	@Override
	protected boolean klick(MouseButtonEvent e, boolean doppelt) {
		if (super.klick(e, doppelt)) {
			return true;
		}
		setFocused(null);
		if (dockDrauf >= 0 && e.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			if (DOCK[dockDrauf][0].equals("HUD")) {
				this.minecraft.setScreenAndShow(new HudEditor());
			} else {
				HelferMenu.oeffnen(this.minecraft, DOCK[dockDrauf][0]);
			}
			return true;
		}
		if (tipp != null) {
			if (e.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT && tipp.klick() != null) {
				net.minecraft.client.gui.components.AbstractWidget.playButtonClickSound(this.minecraft.getSoundManager());
				tipp.klick().run();
				return true;
			}
			if (e.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
				quelle.einstellungen(tipp);
				return true;
			}
		}
		for (int i = spalten.size() - 1; i >= 0; i--) {
			Spalte s = spalten.get(i);
			if (e.x() >= s.x() && e.x() < s.x() + s.b() && e.y() >= s.y() && e.y() < s.y() + KOPF) {
				ziehen = s.id();
				gezogen = false;
				griffX = e.x();
				griffY = e.y();
				return true;
			}
		}
		return false;
	}

	@Override
	protected boolean ziehe(MouseButtonEvent e, double dx, double dy) {
		if (ziehen == null) {
			return super.ziehe(e, dx, dy);
		}
		if (!gezogen && Math.hypot(e.x() - griffX, e.y() - griffY) < 3) {
			return true;
		}
		gezogen = true;
		float[] v = VERSCHOBEN.computeIfAbsent(ziehen, k -> new float[2]);
		v[0] += (float) (e.x() - griffX);
		v[1] = Math.max(-40, v[1] + (float) (e.y() - griffY));
		griffX = e.x();
		griffY = e.y();
		return true;
	}

	@Override
	protected boolean los(MouseButtonEvent e) {
		if (ziehen != null) {
			if (!gezogen) {
				ZU.merge(ziehen, true, (a, b) -> !a); // nur geklickt: ein- oder ausklappen
			}
			ziehen = null;
			return true;
		}
		return super.los(e);
	}

	@Override
	protected boolean rad(double x, double y, double sx, double sy) {
		for (Spalte s : spalten) {
			if (x >= s.x() && x < s.x() + s.b() && y >= s.y() && y < s.y() + KOPF + s.h()) {
				ROLLEN.merge(s.id(), -sy * ZEILE * 2, Double::sum);
				return true;
			}
		}
		return super.rad(x, y, sx, sy);
	}

	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent e) {
		if (e.key() == GLFW.GLFW_KEY_TAB) {
			HelferMenu.ansichtWechseln(this.minecraft);
			return true;
		}
		var menue = SurvivalHelferClient.menuTaste();
		if (menue != null && menue.matches(e) && !suche.feld().isFocused()) {
			onClose();
			return true;
		}
		return super.keyPressed(e);
	}
}
